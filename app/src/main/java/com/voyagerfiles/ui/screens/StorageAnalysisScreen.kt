package com.voyagerfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voyagerfiles.R
import com.voyagerfiles.app.VoyagerApp
import com.voyagerfiles.data.analysis.StorageReview
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.data.index.IndexedFileSelection
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.ui.components.DeleteChoiceDialog
import com.voyagerfiles.ui.components.DeleteChoiceDialogModel
import com.voyagerfiles.ui.components.FileListItem
import com.voyagerfiles.ui.components.FilePreviewStrip
import com.voyagerfiles.ui.text.resolve
import com.voyagerfiles.util.FileUtils
import com.voyagerfiles.viewmodel.DeleteMode
import com.voyagerfiles.viewmodel.ANALYSIS_REFRESH_INTERVAL_MS
import com.voyagerfiles.viewmodel.DuplicateViewModel
import com.voyagerfiles.viewmodel.FileBrowserViewModel
import com.voyagerfiles.viewmodel.OperationState
import com.voyagerfiles.viewmodel.StorageAnalysisViewModel
import java.io.File
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalysisScreen(
    browser: FileBrowserViewModel,
    showHidden: Boolean,
    hasAllFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onNavigateToTrash: () -> Unit = {},
    analysisViewModel: StorageAnalysisViewModel = (LocalContext.current.applicationContext as VoyagerApp).storageAnalysisViewModel,
    duplicates: DuplicateViewModel = viewModel(),
) {
    val state by analysisViewModel.state.collectAsState()
    val operationResult by browser.lastOperationResult.collectAsState()
    val operation by browser.operationState.collectAsState()
    val message by browser.snackbarMessage.collectAsState()
    val trash by browser.trashState.collectAsState()
    val duplicateState by duplicates.state.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var section by rememberSaveable { mutableStateOf("overview") }
    val selection = remember { IndexedFileSelection() }
    val selected by selection.selected.collectAsState()
    var deleteFiles by remember { mutableStateOf(emptyList<FileItem>()) }
    var showMenu by remember { mutableStateOf(false) }
    val overviewListState = rememberLazyListState()
    val reviewListState = rememberLazyListState()
    val busy = operation is OperationState.Running
    val refresh = {
        selection.clear()
        deleteFiles = emptyList()
        duplicates.clearScan(keepRemoval = true)
        browser.refreshTrash()
        analysisViewModel.refresh(showHidden, hasAllFilesAccess)
    }
    LaunchedEffect(lifecycle, analysisViewModel, duplicates, showHidden, hasAllFilesAccess) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                browser.refreshTrash()
                while (isActive) {
                    analysisViewModel.refresh(showHidden, hasAllFilesAccess, force = false)
                    delay(ANALYSIS_REFRESH_INTERVAL_MS)
                }
            } finally {
                duplicates.cancelScan()
                analysisViewModel.cancel()
            }
        }
    }
    LaunchedEffect(operationResult) {
        if (operationResult != null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            analysisViewModel.consumeOperationResult(checkNotNull(operationResult))) refresh()
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it.resolve(context.resources)); browser.clearSnackbar() }
    }
    var directoryTotals by remember(state.analysis) { mutableStateOf<List<FileItem>?>(null) }
    LaunchedEffect(section, state.analysis) {
        if (section == "directories") {
            directoryTotals = withContext(Dispatchers.Default) { state.analysis.largestDirectories() }
        }
    }
    val loadingDirectories = section == "directories" && directoryTotals == null
    val status = state.index.status
    val ready = status in setOf(CategoryScanStatus.COMPLETE, CategoryScanStatus.PARTIAL, CategoryScanStatus.LIMITED) ||
        (status == CategoryScanStatus.SCANNING && state.analysis.files.isNotEmpty())
    LaunchedEffect(lifecycle, section, status, state.analysis.files, duplicates) {
        if (section != "duplicates" || !ready) {
            duplicates.cancelScan()
        } else if (status != CategoryScanStatus.SCANNING) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                duplicates.scanIndexed(state.analysis.files, analysisViewModel::hasPermission, force = false,
                    sourceLimited = status == CategoryScanStatus.LIMITED)
            }
        }
    }
    LaunchedEffect(section) {
        selection.clear()
        if (section != "overview") reviewListState.scrollToItem(0)
    }
    BackHandler(section != "overview" && !duplicateState.removing) { section = "overview" }
    BackHandler(selected.isNotEmpty()) { selection.clear() }
    if (section == "duplicates" && ready) {
        DuplicatesScreen("", { section = "overview" }, duplicates,
            onScan = { duplicates.scanIndexed(state.analysis.files, analysisViewModel::hasPermission,
                sourceLimited = status == CategoryScanStatus.LIMITED) },
            sourceIndex = state.index, showHidden = showHidden)
        return
    }
    fun validated(files: List<FileItem>, action: () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) {
            if (analysisViewModel.validate(files)) action()
            else {
                deleteFiles = emptyList()
                analysisViewModel.refresh(showHidden, hasAllFilesAccess)
                snackbar.showSnackbar(context.getString(R.string.category_stale_file))
            }
        }
    }
    fun open(file: FileItem, containingFolder: Boolean = false) {
        validated(listOf(file)) {
            if (file.isDirectory) onOpenFolder(file.path)
            else if (containingFolder) File(file.path).parent?.let(onOpenFolder)
            else FileUtils.openFile(context, file).onFailure {
                scope.launch(Dispatchers.Main.immediate) { snackbar.showSnackbar(context.getString(R.string.browser_file_open_failed)) }
            }
        }
    }
    fun toggle(file: FileItem) {
        if (shouldPerformSelectionHaptic(selected.keys, file.path)) {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        selection.toggle(file)
    }
    fun remove(mode: DeleteMode) {
        val files = deleteFiles
        deleteFiles = emptyList()
        validated(files) { browser.deleteIndexedFiles(files, mode) }
    }
    val review = StorageReview.entries.firstOrNull { it.name == section }
    val title = when (section) {
        "files" -> R.string.analysis_largest_files
        "directories" -> R.string.analysis_largest_directories
        else -> review?.labelRes ?: R.string.analysis_title
    }
    val files = when (section) {
        "files" -> state.analysis.largeFiles
        "directories" -> directoryTotals.orEmpty()
        else -> review?.let { state.analysis.reviews[it].orEmpty() }.orEmpty()
    }
    LaunchedEffect(files, status) {
        if (status != CategoryScanStatus.SCANNING) {
            selection.retainCurrent(files)
            if (deleteFiles.any { selection.selected.value[it.path] != it }) deleteFiles = emptyList()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (selected.isEmpty()) stringResource(title)
                        else pluralStringResource(R.plurals.items_selected, selected.size, selected.size))
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selected.isNotEmpty()) selection.clear()
                        else if (section == "overview") onNavigateBack()
                        else section = "overview"
                    }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.content_desc_back)) }
                },
                actions = {
                    if (section != "overview" && section != "directories") {
                        IconButton(enabled = !busy && files.isNotEmpty(), onClick = { selection.selectAll(files) }) {
                            Icon(Icons.Filled.SelectAll, stringResource(R.string.action_select_all_visible))
                        }
                    }
                    if (selected.isNotEmpty()) {
                        IconButton(enabled = !busy && ready, onClick = { deleteFiles = selected.values.toList() }) {
                            Icon(Icons.Filled.Delete, stringResource(R.string.action_delete))
                        }
                    } else {
                        IconButton(onClick = refresh) { Icon(Icons.Filled.Refresh, stringResource(R.string.content_desc_refresh)) }
                        if (section == "overview") {
                            IconButton(onClick = { showMenu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.content_desc_more)) }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.analysis_largest_directories)) },
                                    enabled = ready, onClick = { section = "directories"; showMenu = false })
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).testTag("storage-analysis-results"),
            state = if (section == "overview") overviewListState else reviewListState,
        ) {
            if (status == CategoryScanStatus.SCANNING || busy || loadingDirectories) {
                item(key = "loading") {
                    Column(Modifier.fillMaxWidth()) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (status == CategoryScanStatus.SCANNING) {
                            Text(stringResource(R.string.analysis_calculating, state.index.coverage.sumOf { it.filesExamined }),
                                Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (status in setOf(CategoryScanStatus.DENIED, CategoryScanStatus.FAILED, CategoryScanStatus.CANCELLED, CategoryScanStatus.UNAVAILABLE)) {
                item(key = "error") {
                    Column(Modifier.padding(24.dp)) {
                        Text(stringResource(status.labelRes))
                        TextButton(onClick = if (status == CategoryScanStatus.DENIED) onRequestAllFilesAccess else refresh) {
                            Text(stringResource(if (status == CategoryScanStatus.DENIED) R.string.permission_grant_full_access else R.string.content_desc_refresh))
                        }
                    }
                }
            }
            if (section == "overview") {
                items(state.volumes, key = { "volume:${it.volume.path}" }) { volume ->
                    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(volume.volume.description, style = MaterialTheme.typography.titleLarge)
                        if (volume.storage.total > 0) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.analysis_percent_used, NumberFormat.getPercentInstance().format(volume.storage.usedPercentage)),
                                    style = MaterialTheme.typography.headlineLarge)
                                Text(stringResource(R.string.analysis_usage, FileItem.formatFileSize(volume.storage.used), FileItem.formatFileSize(volume.storage.total)),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            LinearProgressIndicator(progress = { volume.storage.usedPercentage.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(18.dp))
                        } else Text(stringResource(R.string.storage_unavailable))
                    }
                }
                if (ready) {
                    item(key = "actions") {
                        Column(Modifier.testTag("storage-analysis-ready")) {
                            HorizontalDivider(Modifier.padding(horizontal = 24.dp))
                            StorageAction(Icons.AutoMirrored.Filled.InsertDriveFile, stringResource(R.string.analysis_largest_files),
                                FileItem.formatFileSize(state.analysis.largeFiles.sumOf { it.size })) { section = "files" }
                            StorageAction(Icons.Filled.ContentCopy, stringResource(R.string.analysis_duplicates),
                                duplicateState.result?.takeIf { duplicates.coversIndex(state.analysis.files) }?.let { scan ->
                                    FileItem.formatFileSize(scan.groups.sumOf { it.files.first().size * (it.files.size - 1) })
                                }) {
                                section = "duplicates"
                            }
                            StorageAction(Icons.Filled.DeleteOutline, stringResource(R.string.home_trash),
                                if (trash.isLoading || trash.error != null) null else pluralStringResource(R.plurals.items_count, trash.entries.size, trash.entries.size), onNavigateToTrash)
                        }
                    }
                    items(StorageReview.entries, key = { it.name }) { category ->
                        val entries = state.analysis.reviews[category].orEmpty()
                        if (entries.isNotEmpty()) {
                            StorageReviewCard(stringResource(category.labelRes), entries,
                                onOpen = { open(it) }, onReview = { section = category.name })
                        }
                    }
                    if (state.analysis.files.isEmpty()) item(key = "empty") {
                        Text(stringResource(R.string.analysis_empty), Modifier.padding(24.dp))
                    }
                    if (status == CategoryScanStatus.LIMITED || state.index.coverage.any { it.inaccessibleEntries > 0 || it.status == CategoryScanStatus.UNAVAILABLE }) {
                        item(key = "incomplete") {
                            Text(stringResource(R.string.analysis_incomplete), Modifier.padding(24.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            } else if (ready) {
                if (files.isEmpty() && !loadingDirectories) item(key = "empty") {
                    Text(stringResource(R.string.analysis_empty), Modifier.padding(24.dp))
                }
                items(files, key = { it.path }) { file ->
                    Column {
                        FileListItem(file, selected[file.path] == file, selected.isNotEmpty(),
                            onClick = { if (selected.isNotEmpty()) toggle(file) else open(file) },
                            onLongClick = { if (!file.isDirectory) toggle(file) },
                            trailingContent = if (selected.isEmpty()) {
                                {
                                    IconButton(onClick = { open(file, true) }) {
                                        Icon(Icons.Filled.FolderOpen, stringResource(R.string.content_desc_open_location_named, file.path))
                                    }
                                }
                            } else null,
                        )
                        if (file.isDirectory) Text(file.formattedSize, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge)
                        HorizontalDivider(Modifier.padding(start = 72.dp, end = 16.dp))
                    }
                }
            }
        }
    }
    if (deleteFiles.isNotEmpty()) {
        DeleteChoiceDialog(DeleteChoiceDialogModel.local(deleteFiles.size, deleteFiles.first().name),
            onDismiss = { deleteFiles = emptyList() },
            onMoveToTrash = { remove(DeleteMode.TRASH) }, onDeletePermanently = { remove(DeleteMode.PERMANENT) })
    }
}

@Composable
private fun StorageAction(icon: ImageVector, title: String, value: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        value?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun StorageReviewCard(title: String, files: List<FileItem>, onOpen: (FileItem) -> Unit, onReview: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp).testTag("storage-review:$title"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(FileItem.formatFileSize(files.sumOf { it.size }), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        }
        FilePreviewStrip(files, onOpen)
        Button(onClick = onReview, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.analysis_review_files))
        }
    }
}
