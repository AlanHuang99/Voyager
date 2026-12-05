package com.voyagerfiles.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voyagerfiles.R
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.ui.components.FilePreviewStrip
import com.voyagerfiles.util.FileUtils
import com.voyagerfiles.viewmodel.RecentFilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun RecentFilesHomeCard(
    showHidden: Boolean,
    hasAllFilesAccess: Boolean,
    onNavigate: () -> Unit,
    onSelectFile: (FileItem) -> Unit = {},
    recentViewModel: RecentFilesViewModel = viewModel(key = "home-recents"),
) {
    val state by recentViewModel.state.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var openFailed by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle, showHidden, hasAllFilesAccess) {
        fun refresh() = recentViewModel.refresh(showHidden, hasAllFilesAccess, limit = 4)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> refresh()
                Lifecycle.Event.ON_STOP -> recentViewModel.cancel()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) refresh()
        onDispose {
            lifecycle.removeObserver(observer)
            recentViewModel.cancel()
        }
    }
    Card(
        onClick = onNavigate,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.recents_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
            }
            if (state.files.isNotEmpty()) {
                FilePreviewStrip(state.files, onOpen = { file ->
                    scope.launch(Dispatchers.Main.immediate) {
                        if (recentViewModel.validate(listOf(file))) {
                            openFailed = FileUtils.openFile(context, file).isFailure
                        } else {
                            recentViewModel.refresh(showHidden, hasAllFilesAccess, limit = 4)
                        }
                    }
                }, onLongClick = { file ->
                    scope.launch(Dispatchers.Main.immediate) {
                        if (recentViewModel.validate(listOf(file))) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSelectFile(file)
                        } else recentViewModel.refresh(showHidden, hasAllFilesAccess, limit = 4)
                    }
                })
            } else if (state.status == CategoryScanStatus.COMPLETE) {
                Text(stringResource(R.string.recents_empty), style = MaterialTheme.typography.bodyMedium)
            }
            if (openFailed) Text(stringResource(R.string.browser_file_open_failed), style = MaterialTheme.typography.bodySmall)
        }
    }
}
