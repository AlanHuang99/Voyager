package com.voyagerfiles.data.index

import com.voyagerfiles.data.model.FileItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Keep the metadata selected by the user across index refreshes. Folder totals omit excluded descendants. */
internal class IndexedFileSelection {
    private val snapshots = MutableStateFlow<Map<String, FileItem>>(emptyMap())
    val selected = snapshots.asStateFlow()

    fun clear() { snapshots.value = emptyMap() }

    fun selectAll(files: List<FileItem>) {
        snapshots.value = files.filterNot { it.isDirectory }.associateBy { it.path }
    }

    fun toggle(file: FileItem) {
        if (file.isDirectory) return
        val current = snapshots.value
        snapshots.value = if (current[file.path] == file) current - file.path else current + (file.path to file)
    }

    fun retainCurrent(files: List<FileItem>) {
        val current = snapshots.value
        if (current.isNotEmpty()) snapshots.value = files.filter { current[it.path] == it }.associateBy { it.path }
    }
}
