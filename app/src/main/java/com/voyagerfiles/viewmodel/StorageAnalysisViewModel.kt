package com.voyagerfiles.viewmodel

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voyagerfiles.data.analysis.StorageAnalysis
import com.voyagerfiles.data.analysis.summarizeStorage
import com.voyagerfiles.data.index.CategoryIndexState
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.data.index.StorageCategoryIndex
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.util.FileUtils
import com.voyagerfiles.util.StorageInfo
import com.voyagerfiles.util.StorageVolumeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AnalyzedVolume(val volume: StorageVolumeInfo, val storage: StorageInfo)
data class StorageAnalysisState(
    val index: CategoryIndexState = CategoryIndexState(),
    val analysis: StorageAnalysis = StorageAnalysis(),
    val volumes: List<AnalyzedVolume> = emptyList(),
)

class StorageAnalysisViewModel(application: Application) : AndroidViewModel(application) {
    private val mutableState = MutableStateFlow(StorageAnalysisState())
    val state = mutableState.asStateFlow()
    private val index = StorageCategoryIndex()
    private var job: Job? = null
    private var lastShowHidden: Boolean? = null
    private var foregroundJob: Job? = null
    private var cached: StorageAnalysisState? = null
    private var updatedAt = 0L
    private var lastOperation: OperationResult? = null

    fun consumeOperationResult(result: OperationResult): Boolean {
        if (result === lastOperation) return false
        lastOperation = result
        return true
    }

    fun start(showHidden: Flow<Boolean>) {
        if (foregroundJob?.isActive == true) return
        foregroundJob = viewModelScope.launch {
            showHidden.collectLatest { hidden ->
                while (isActive) {
                    refresh(hidden, hasPermission(), force = false)
                    delay(60_000)
                }
            }
        }
    }

    fun stop() {
        foregroundJob?.cancel()
        foregroundJob = null
        cancel()
    }

    fun hasPermission(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(getApplication(), Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    fun refresh(showHidden: Boolean, accessGranted: Boolean, force: Boolean = true) {
        val allowed = accessGranted && hasPermission()
        if (!force && allowed && lastShowHidden == showHidden &&
            (job?.isActive == true || (cached != null && SystemClock.elapsedRealtime() - updatedAt < 60_000))) return
        job?.cancel()
        if (!allowed || lastShowHidden != showHidden) cached = null
        val previous = if (lastShowHidden == showHidden) state.value else StorageAnalysisState()
        lastShowHidden = showHidden
        mutableState.value = if (allowed) {
            previous.copy(index = previous.index.copy(status = CategoryScanStatus.SCANNING, coverage = emptyList()))
        } else StorageAnalysisState(index = CategoryIndexState(status = CategoryScanStatus.DENIED))
        if (state.value.index.status == CategoryScanStatus.DENIED) return
        job = viewModelScope.launch {
            try {
                val volumes = withContext(Dispatchers.IO) { FileUtils.getStorageVolumes(getApplication()) }
                val usage = withContext(Dispatchers.IO) {
                    volumes.filter { it.isAvailable }.distinctBy { it.path }.map {
                        AnalyzedVolume(it, FileUtils.getStorageInfo(checkNotNull(it.path)))
                    }
                }
                mutableState.update { it.copy(volumes = usage) }
                var summarizedFiles: List<FileItem> = emptyList()
                index.scanAll(volumes, showHidden, includePartialFiles = cached == null,
                    hasPermission = ::hasPermission).collect { snapshot ->
                    val analysis = if (snapshot.status != CategoryScanStatus.SCANNING ||
                        (cached == null && snapshot.files !== summarizedFiles && snapshot.files.isNotEmpty())) {
                        summarizedFiles = snapshot.files
                        withContext(Dispatchers.Default) { summarizeStorage(snapshot.files) }
                    } else state.value.analysis
                    if (hasPermission()) {
                        val next = state.value.copy(index = snapshot, analysis = analysis)
                        if (snapshot.status in setOf(CategoryScanStatus.COMPLETE, CategoryScanStatus.PARTIAL, CategoryScanStatus.LIMITED)) {
                            cached = next
                            updatedAt = SystemClock.elapsedRealtime()
                        }
                        mutableState.value = next
                    } else {
                        cached = null
                        mutableState.value = StorageAnalysisState(index = CategoryIndexState(status = CategoryScanStatus.DENIED))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (!hasPermission()) {
                    cached = null
                    mutableState.value = StorageAnalysisState(index = CategoryIndexState(status = CategoryScanStatus.DENIED))
                } else mutableState.value = cached ?: state.value.copy(index = state.value.index.copy(status = CategoryScanStatus.FAILED))
            }
        }
    }

    fun cancel() {
        job?.cancel()
        if (cached != null) {
            mutableState.value = checkNotNull(cached)
        } else if (state.value.index.status == CategoryScanStatus.SCANNING) {
            mutableState.update { state ->
                state.copy(index = state.index.copy(status = CategoryScanStatus.CANCELLED, files = emptyList(),
                    coverage = state.index.coverage.map {
                        if (it.status in setOf(CategoryScanStatus.SCANNING, CategoryScanStatus.PENDING)) it.copy(status = CategoryScanStatus.CANCELLED) else it
                    }))
            }
        }
    }

    suspend fun validate(file: FileItem): Boolean = withContext(Dispatchers.IO) {
        index.isCurrent(file, FileUtils.getStorageVolumes(getApplication()), ::hasPermission)
    }
}
