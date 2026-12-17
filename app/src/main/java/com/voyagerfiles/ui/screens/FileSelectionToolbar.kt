package com.voyagerfiles.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.voyagerfiles.R

/** Shared selection controls for folder browsing and indexed file lists. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileSelectionToolbar(
    count: Int,
    model: SelectionToolbarModel,
    enabled: Boolean,
    onClear: () -> Unit,
    onAction: (SelectionToolbarAction) -> Unit,
    extraMenuItems: @Composable (closeMenu: () -> Unit) -> Unit = {},
) {
    var menu by remember(enabled) { mutableStateOf(false) }
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.items_selected, count, count)) },
        navigationIcon = {
            IconButton(onClick = onClear) {
                Icon(Icons.Filled.Close, stringResource(R.string.content_desc_clear_selection))
            }
        },
        actions = {
            // Keep the browser's established action order.
            listOf(SelectionToolbarAction.COPY, SelectionToolbarAction.CUT, SelectionToolbarAction.RENAME,
                SelectionToolbarAction.SHARE, SelectionToolbarAction.DELETE).filter { it in model.primaryActions }.forEach { action ->
                IconButton(enabled = enabled, onClick = { onAction(action) }) { SelectionActionIcon(action, stringResource(actionDescription(action))) }
            }
            Box {
                IconButton(enabled = enabled, onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.content_desc_more_selection_actions))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    extraMenuItems { menu = false }
                    model.overflowActions.forEach { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(actionLabel(action))) },
                            leadingIcon = { SelectionActionIcon(action, null) },
                            enabled = enabled,
                            onClick = { menu = false; onAction(action) },
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    )
}

@StringRes
private fun actionDescription(action: SelectionToolbarAction): Int = when (action) {
    SelectionToolbarAction.COPY -> R.string.content_desc_copy
    SelectionToolbarAction.CUT -> R.string.content_desc_cut
    SelectionToolbarAction.RENAME -> R.string.content_desc_rename
    SelectionToolbarAction.SHARE -> R.string.content_desc_share
    SelectionToolbarAction.DELETE -> R.string.content_desc_delete
    else -> actionLabel(action)
}

@StringRes
private fun actionLabel(action: SelectionToolbarAction): Int = when (action) {
    SelectionToolbarAction.COPY -> R.string.action_copy
    SelectionToolbarAction.CUT -> R.string.action_cut
    SelectionToolbarAction.RENAME -> R.string.action_rename
    SelectionToolbarAction.SHARE -> R.string.action_share
    SelectionToolbarAction.DELETE -> R.string.action_delete
    SelectionToolbarAction.SELECT_ALL -> R.string.action_select_all_visible
    SelectionToolbarAction.DOWNLOAD -> R.string.action_download
    SelectionToolbarAction.DETAILS -> R.string.details_title
    SelectionToolbarAction.OPEN_WITH -> R.string.action_open_with
}

@Composable
private fun SelectionActionIcon(action: SelectionToolbarAction, contentDescription: String?) {
    val icon = when (action) {
        SelectionToolbarAction.COPY -> Icons.Filled.ContentCopy
        SelectionToolbarAction.CUT -> Icons.Filled.ContentCut
        SelectionToolbarAction.RENAME -> Icons.Filled.DriveFileRenameOutline
        SelectionToolbarAction.SHARE -> Icons.Filled.Share
        SelectionToolbarAction.DELETE -> Icons.Filled.Delete
        SelectionToolbarAction.SELECT_ALL -> Icons.Filled.SelectAll
        SelectionToolbarAction.DOWNLOAD -> Icons.Filled.Download
        SelectionToolbarAction.DETAILS -> Icons.Filled.Info
        SelectionToolbarAction.OPEN_WITH -> Icons.AutoMirrored.Filled.OpenInNew
    }
    Icon(icon, contentDescription)
}

data class SelectionToolbarModel(
    val primaryActions: List<SelectionToolbarAction>,
    val overflowActions: List<SelectionToolbarAction>,
) {
    companion object {
        fun forState(
            isRemote: Boolean,
            selectionCount: Int,
            canShare: Boolean,
            canOpenWith: Boolean = false,
        ): SelectionToolbarModel {
            val isSingle = selectionCount == 1
            val primaryActions = when {
                isSingle && canShare -> listOf(
                    SelectionToolbarAction.SHARE,
                    SelectionToolbarAction.RENAME,
                    SelectionToolbarAction.DELETE,
                )
                isSingle -> listOf(
                    SelectionToolbarAction.COPY,
                    SelectionToolbarAction.RENAME,
                    SelectionToolbarAction.DELETE,
                )
                canShare -> listOf(
                    SelectionToolbarAction.COPY,
                    SelectionToolbarAction.SHARE,
                    SelectionToolbarAction.DELETE,
                )
                else -> listOf(
                    SelectionToolbarAction.COPY,
                    SelectionToolbarAction.DELETE,
                )
            }
            return SelectionToolbarModel(
                primaryActions = primaryActions,
                overflowActions = buildList {
                    if (SelectionToolbarAction.COPY !in primaryActions) {
                        add(SelectionToolbarAction.COPY)
                    }
                    add(SelectionToolbarAction.CUT)
                    add(SelectionToolbarAction.SELECT_ALL)
                    if (isRemote) add(SelectionToolbarAction.DOWNLOAD)
                    if (isSingle) add(SelectionToolbarAction.DETAILS)
                    if (canOpenWith) add(SelectionToolbarAction.OPEN_WITH)
                },
            )
        }
    }
}

enum class SelectionToolbarAction {
    COPY,
    CUT,
    DELETE,
    SELECT_ALL,
    DOWNLOAD,
    RENAME,
    SHARE,
    DETAILS,
    OPEN_WITH,
}
