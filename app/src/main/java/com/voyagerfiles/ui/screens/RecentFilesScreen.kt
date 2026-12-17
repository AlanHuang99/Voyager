package com.voyagerfiles.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voyagerfiles.R
import com.voyagerfiles.audio.AudioToneInstaller
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.data.model.LocalFileVisibility
import com.voyagerfiles.data.model.ViewMode
import com.voyagerfiles.data.recents.RecentPeriod
import com.voyagerfiles.data.recents.filterRecentFiles
import com.voyagerfiles.data.recents.recentPeriod
import com.voyagerfiles.ui.components.ArchiveNameDialog
import com.voyagerfiles.ui.components.AudioToneMenuItems
import com.voyagerfiles.ui.components.DeleteChoiceDialog
import com.voyagerfiles.ui.components.DeleteChoiceDialogModel
import com.voyagerfiles.ui.components.FileDetailsSheet
import com.voyagerfiles.ui.components.FileGridItem
import com.voyagerfiles.ui.components.FileListItem
import com.voyagerfiles.ui.components.RenameDialog
import com.voyagerfiles.ui.components.rememberAudioToneAction
import com.voyagerfiles.ui.text.resolve
import com.voyagerfiles.util.FileUtils
import com.voyagerfiles.util.ShareIntentPlan
import com.voyagerfiles.viewmodel.DeleteMode
import com.voyagerfiles.viewmodel.FileBrowserViewModel
import com.voyagerfiles.viewmodel.OperationState
import com.voyagerfiles.viewmodel.RecentFilesViewModel
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentFilesScreen(
    browser: FileBrowserViewModel,
    showHidden: Boolean,
    hasAllFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
    recentViewModel: RecentFilesViewModel = viewModel(),
) {
    val state by recentViewModel.state.collectAsState()
    val browseState by browser.browseState.collectAsState()
    val grid = browseState.viewMode == ViewMode.GRID
    val haptic = LocalHapticFeedback.current
    val operation by browser.operationState.collectAsState()
    val operationResult by browser.lastOperationResult.collectAsState()
    val message by browser.snackbarMessage.collectAsState()
    val lifecycle = LocalLifecycleOwner.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val selection = recentViewModel.selection
    val selected by selection.selected.collectAsState()
    var renameFile by remember { mutableStateOf<FileItem?>(null) }
    var detailsFile by remember { mutableStateOf<FileItem?>(null) }
    var archiveFiles by remember { mutableStateOf(emptyList<FileItem>()) }
    var archiveName by remember { mutableStateOf("") }
    var showViewMenu by remember { mutableStateOf(false) }
    var deleteFiles by remember { mutableStateOf(emptyList<FileItem>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val resultsState = rememberLazyListState()
    val visibleFiles = remember(state.files, query, folder) { filterRecentFiles(state.files, query, folder) }
    val folders = remember(state.files) { state.files.mapNotNull { File(it.path).parent }.distinct() }
    val busy = operation is OperationState.Running
    val refresh = {
        selection.clear()
        deleteFiles = emptyList()
        recentViewModel.refresh(showHidden, hasAllFilesAccess)
    }
    DisposableEffect(lifecycle, showHidden, hasAllFilesAccess) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> recentViewModel.refresh(showHidden, hasAllFilesAccess)
                Lifecycle.Event.ON_STOP -> recentViewModel.cancel()
                else -> Unit
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        if (lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !hasAllFilesAccess) recentViewModel.refresh(showHidden, hasAllFilesAccess)
        onDispose { lifecycle.lifecycle.removeObserver(observer); recentViewModel.cancel() }
    }
    LaunchedEffect(operationResult) {
        if (operationResult != null && lifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) recentViewModel.refresh(showHidden, hasAllFilesAccess)
    }
    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it.resolve(context.resources)); browser.clearSnackbar() }
    }
    LaunchedEffect(state.files, state.status) {
        if (state.status in setOf(CategoryScanStatus.DENIED, CategoryScanStatus.UNAVAILABLE, CategoryScanStatus.FAILED)) {
            selection.clear()
            deleteFiles = emptyList()
        } else if (state.status in setOf(CategoryScanStatus.COMPLETE, CategoryScanStatus.PARTIAL, CategoryScanStatus.LIMITED)) {
            selection.retainCurrent(visibleFiles)
            if (deleteFiles.any { selection.selected.value[it.path] != it }) deleteFiles = emptyList()
        }
    }
    BackHandler(searching && selected.isEmpty()) {
        searching = false
        query = ""
        focusManager.clearFocus()
    }
    BackHandler(selected.isNotEmpty()) { selection.clear() }

    fun validated(files: List<FileItem>, action: () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) {
            if (recentViewModel.validate(files)) action()
            else {
                deleteFiles = emptyList()
                recentViewModel.refresh(showHidden, hasAllFilesAccess)
                snackbar.showSnackbar(context.getString(R.string.category_stale_file))
            }
        }
    }
    val selectedFiles = selected.values.toList()
    val selectionReady = !busy && selected.isNotEmpty() && visibleFiles.count { selected[it.path] == it } == selected.size
    fun toggle(file: FileItem) {
        if (shouldPerformSelectionHaptic(selected.keys, file.path)) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        selection.toggle(file)
    }
    val selectionModel = SelectionToolbarModel.forState(false, selectedFiles.size,
        ShareIntentPlan.forFiles(selectedFiles) != null, selectedFiles.singleOrNull()?.let(::canOpenWith) == true)
    val archiveActions = BrowserArchiveActions.forSelection(selectedFiles)
    val defaultArchiveName = stringResource(R.string.browser_archive_default_name)
    val setAudioTone = rememberAudioToneAction({ request, tone ->
        // Settings may return after the selected file changed or disappeared.
        val snapshot = selection.selected.value[request.path]
        if (snapshot == null) {
            scope.launch { snackbar.showSnackbar(context.getString(R.string.category_stale_file)) }
        } else {
            validated(listOf(snapshot)) { browser.setAudioTone(snapshot, tone) }
        }
    }) {
        scope.launch { snackbar.showSnackbar(context.getString(R.string.audio_tone_permission)) }
    }
    fun selectionAction(action: SelectionToolbarAction) {
        if (!selectionReady) return
        when (action) {
            SelectionToolbarAction.SELECT_ALL -> selection.selectAll(visibleFiles)
            SelectionToolbarAction.DELETE -> deleteFiles = selectedFiles
            SelectionToolbarAction.RENAME -> renameFile = selectedFiles.singleOrNull()
            SelectionToolbarAction.DETAILS -> detailsFile = selectedFiles.singleOrNull()
            SelectionToolbarAction.DOWNLOAD -> Unit
            else -> validated(selectedFiles) {
                when (action) {
                    SelectionToolbarAction.COPY -> { browser.copyIndexedToClipboard(selectedFiles, cut = false); selection.clear() }
                    SelectionToolbarAction.CUT -> {
                        val parent = File(selectedFiles.first().path).parent
                        browser.copyIndexedToClipboard(selectedFiles, cut = true)
                        selection.clear()
                        parent?.let(onOpenFolder)
                    }
                    SelectionToolbarAction.SHARE -> FileUtils.shareFiles(context, selectedFiles).fold(
                        onSuccess = { selection.clear() },
                        onFailure = { scope.launch { snackbar.showSnackbar(context.getString(R.string.browser_share_failed)) } })
                    SelectionToolbarAction.OPEN_WITH -> selectedFiles.singleOrNull()?.let { file ->
                        FileUtils.openFileWith(context, file).fold(
                            onSuccess = { selection.clear() },
                            onFailure = { scope.launch { snackbar.showSnackbar(context.getString(R.string.browser_file_open_failed)) } })
                    }
                    else -> Unit
                }
            }
        }
    }
    fun open(file: FileItem) {
        validated(listOf(file)) {
            FileUtils.openFile(context, file).onFailure {
                scope.launch { snackbar.showSnackbar(context.getString(R.string.browser_file_open_failed)) }
            }
        }
    }
    fun remove(mode: DeleteMode) {
        val files = deleteFiles
        deleteFiles = emptyList()
        validated(files) {
            browser.deleteIndexedFiles(files, mode)
            selection.clear()
        }
    }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val grouped = remember(visibleFiles, today, zone) { visibleFiles.groupBy { recentPeriod(it.lastModified, today, zone) } }
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            if (selected.isNotEmpty()) {
                FileSelectionToolbar(selected.size, selectionModel, selectionReady, { selection.clear() }, ::selectionAction) { closeMenu ->
                    selectedFiles.singleOrNull()?.takeIf(AudioToneInstaller::isSupported)?.let { file ->
                        AudioToneMenuItems(file) { item, tone -> closeMenu(); validated(listOf(item)) { setAudioTone(item, tone) } }
                    }
                    if (BrowserArchiveAction.COMPRESS_TO_ZIP in archiveActions) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.dialog_compress_zip)) },
                            leadingIcon = { Icon(Icons.Filled.Archive, null) }, onClick = {
                                closeMenu()
                                archiveName = BrowserArchiveActions.defaultZipName(selectedFiles,
                                    state.files.mapTo(mutableSetOf()) { it.name }, defaultArchiveName)
                                archiveFiles = selectedFiles
                            })
                    }
                    if (BrowserArchiveAction.EXTRACT_HERE in archiveActions || BrowserArchiveAction.EXTRACTION_UNSUPPORTED in archiveActions) {
                        val supported = BrowserArchiveAction.EXTRACT_HERE in archiveActions
                        DropdownMenuItem(text = {
                            Column {
                                Text(stringResource(R.string.action_extract_here))
                                BrowserArchiveActions.unsupportedExtractionReason(selectedFiles)?.resolve(context.resources)?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }, leadingIcon = { Icon(Icons.Filled.FolderOpen, null) }, enabled = supported,
                            onClick = { closeMenu(); validated(selectedFiles) { browser.extractLocalArchive(selectedFiles.single()); selection.clear() } })
                    }
                    selectedFiles.singleOrNull()?.takeIf { LocalFileVisibility.targetName(it) != null }?.let { file ->
                        val hidden = file.name.startsWith('.')
                        DropdownMenuItem(text = { Text(stringResource(if (hidden) R.string.action_unhide else R.string.action_hide)) },
                            leadingIcon = { Icon(if (hidden) Icons.Filled.Visibility else Icons.Filled.VisibilityOff, null) },
                            onClick = { closeMenu(); validated(listOf(file)) {
                                browser.renameIndexedFile(file, checkNotNull(LocalFileVisibility.targetName(file)))
                                selection.clear()
                            } })
                    }
                }
            } else {
                LargeTopAppBar(
                    scrollBehavior = scrollBehavior,
                    title = { Text(stringResource(R.string.recents_title)) },
                    navigationIcon = {
                        IconButton(onClick = { onNavigateBack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.content_desc_back))
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { showViewMenu = true }) {
                                Icon(when (browseState.viewMode) {
                                    ViewMode.GRID -> Icons.Filled.GridView
                                    ViewMode.COMPACT -> Icons.Filled.ViewAgenda
                                    ViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                                }, stringResource(R.string.content_desc_view_options_current, stringResource(browseState.viewMode.labelRes)))
                            }
                            DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                                ViewMode.entries.forEach { mode ->
                                    DropdownMenuItem(text = { Text(stringResource(mode.labelRes)) },
                                        onClick = { browser.setViewMode(mode); showViewMenu = false })
                                }
                            }
                        }
                        IconButton(onClick = {
                            searching = !searching
                            if (searching) {
                                scrollBehavior.state.heightOffset = scrollBehavior.state.heightOffsetLimit
                                resultsState.requestScrollToItem(0)
                            } else {
                                query = ""
                                focusManager.clearFocus()
                            }
                        }) { Icon(Icons.Filled.Search, stringResource(R.string.action_search)) }
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.content_desc_more))
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.content_desc_refresh)) },
                                onClick = { showMenu = false; refresh() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_select_all_visible)) },
                                enabled = visibleFiles.isNotEmpty(),
                                onClick = { selection.selectAll(visibleFiles); showMenu = false },
                            )
                        }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val gridColumns = ((maxWidth - 8.dp) / 108.dp).toInt().coerceAtLeast(1)
            LazyColumn(Modifier.fillMaxSize().testTag("recent-files-results"), state = resultsState) {
                if (searching && selected.isEmpty()) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it; selection.clear() },
                            placeholder = { Text(stringResource(R.string.recents_search)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("recent-search"),
                        )
                    }
                }
                if (selected.isEmpty()) item(key = "folders") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "all") {
                            FilterChip(selected = folder == null, onClick = { folder = null; selection.clear() },
                                label = { Text(stringResource(R.string.filter_all)) })
                        }
                        items(folders, key = { it }) { path ->
                            FilterChip(selected = folder == path, onClick = { folder = path; selection.clear() },
                                label = { Text(File(path).name, Modifier.widthIn(max = 140.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                    }
                }
                if (state.status == CategoryScanStatus.SCANNING || busy) {
                    item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                }
                if (state.status in setOf(CategoryScanStatus.DENIED, CategoryScanStatus.FAILED, CategoryScanStatus.UNAVAILABLE)) {
                    item(key = "error") {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(state.status.labelRes))
                            TextButton(onClick = if (state.status == CategoryScanStatus.DENIED) onRequestAllFilesAccess else refresh) {
                                Text(stringResource(if (state.status == CategoryScanStatus.DENIED) R.string.permission_grant_full_access else R.string.content_desc_refresh))
                            }
                        }
                    }
                } else if (state.status != CategoryScanStatus.SCANNING && visibleFiles.isEmpty()) {
                    item(key = "empty") {
                        Text(stringResource(if (query.isNotBlank() || folder != null) R.string.browser_no_matching_files else R.string.recents_empty), Modifier.padding(24.dp))
                    }
                }
                RecentPeriod.entries.forEach { period ->
                    grouped[period]?.let { files ->
                        item(key = period.name) {
                            val label = when (period) {
                                RecentPeriod.TODAY -> R.string.recents_today
                                RecentPeriod.YESTERDAY -> R.string.recents_yesterday
                                RecentPeriod.THIS_WEEK -> R.string.recents_this_week
                                RecentPeriod.OLDER -> R.string.recents_older
                            }
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(16.dp))
                                HorizontalDivider(Modifier.weight(1f))
                            }
                        }
                        if (grid) {
                            items(files.chunked(gridColumns), key = { "grid:${it.first().path}" }) { row ->
                                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEach { file ->
                                        FileGridItem(file, selected[file.path] == file, selected.isNotEmpty(),
                                            onClick = { if (selected.isNotEmpty()) toggle(file) else open(file) },
                                            onLongClick = { toggle(file) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(gridColumns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        } else {
                            items(files, key = { it.path }) { file ->
                                Column {
                                    FileListItem(
                                        file, selected[file.path] == file, selected.isNotEmpty(),
                                        onClick = { if (selected.isNotEmpty()) toggle(file) else open(file) },
                                        onLongClick = { toggle(file) },
                                        compact = browseState.viewMode == ViewMode.COMPACT,
                                        trailingContent = if (selected.isEmpty()) {
                                            {
                                                IconButton(enabled = !busy, onClick = {
                                                    validated(listOf(file)) { File(file.path).parent?.let(onOpenFolder) }
                                                }) {
                                                    Icon(Icons.Filled.FolderOpen, stringResource(R.string.content_desc_open_location_named, file.path))
                                                }
                                            }
                                        } else null,
                                    )
                                    HorizontalDivider(Modifier.padding(start = 72.dp, end = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    renameFile?.let { file ->
        RenameDialog(currentName = file.name, onDismiss = { renameFile = null }, onRename = { name ->
            renameFile = null
            validated(listOf(file)) { browser.renameIndexedFile(file, name); selection.clear() }
        })
    }
    detailsFile?.let { FileDetailsSheet(it) { detailsFile = null } }
    if (archiveFiles.isNotEmpty()) {
        val targets = archiveFiles
        ArchiveNameDialog(initialName = archiveName, onDismiss = { archiveFiles = emptyList() }, onCreate = { name ->
            archiveFiles = emptyList()
            validated(targets) { browser.createZip(targets.map { it.path }, name, localItems = targets); selection.clear() }
        })
    }
    if (deleteFiles.isNotEmpty()) {
        DeleteChoiceDialog(DeleteChoiceDialogModel.local(deleteFiles.size, deleteFiles.first().name),
            onDismiss = { deleteFiles = emptyList() },
            onMoveToTrash = { remove(DeleteMode.TRASH) }, onDeletePermanently = { remove(DeleteMode.PERMANENT) })
    }
}
