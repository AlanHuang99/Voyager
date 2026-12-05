package com.voyagerfiles.data.analysis

import com.voyagerfiles.R
import com.voyagerfiles.data.model.FileItem
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class StorageReview(val labelRes: Int) {
    OLD_MEDIA(R.string.analysis_old_media),
    ARCHIVES(R.string.analysis_archives),
    INSTALLERS(R.string.analysis_installers),
    OLD_DOWNLOADS(R.string.analysis_old_downloads),
}

data class StorageAnalysis(
    val files: List<FileItem> = emptyList(),
    private val directories: List<FileItem> = emptyList(),
    val reviews: Map<StorageReview, List<FileItem>> = emptyMap(),
) {
    val largeFiles: List<FileItem> = files.filter { it.size >= 100L * 1024 * 1024 }
    private var directoryTotals: List<FileItem>? = null

    /** Compute once per snapshot, only when Largest folders is opened. Nested totals overlap. */
    suspend fun largestDirectories(): List<FileItem> {
        directoryTotals?.let { return it }
        val sizes = directories.associate { it.path to 0L }.toMutableMap()
        for (file in files) {
            currentCoroutineContext().ensureActive()
            val parent = File(file.path).parent
            if (parent in sizes) sizes[checkNotNull(parent)] = sizes.getValue(parent) + file.size
        }
        // Children contribute to their parent once, after their own children have contributed.
        for (directory in directories.sortedByDescending { it.path.length }) {
            currentCoroutineContext().ensureActive()
            val parent = File(directory.path).parent
            if (parent in sizes) sizes[checkNotNull(parent)] = sizes.getValue(parent) + sizes.getValue(directory.path)
        }
        return directories.map { it.copy(size = sizes.getValue(it.path)) }
            .sortedWith(compareByDescending<FileItem> { it.size }.thenBy { it.path })
            .also { directoryTotals = it }
    }
}

suspend fun summarizeStorage(entries: List<FileItem>, now: Long = System.currentTimeMillis()): StorageAnalysis {
    val directories = entries.filter { it.isDirectory }
    val files = entries.filterNot { it.isDirectory }.sortedWith(compareByDescending<FileItem> { it.size }.thenBy { it.path })
    val reviews = StorageReview.entries.associateWith { review ->
        files.filter { file ->
            currentCoroutineContext().ensureActive()
            when (review) {
                StorageReview.OLD_MEDIA -> file.lastModified.time < now - TimeUnit.DAYS.toMillis(90) &&
                    (file.isImage || file.isVideo || file.isAudio)
                StorageReview.ARCHIVES -> file.isArchive
                StorageReview.INSTALLERS -> file.isApk
                StorageReview.OLD_DOWNLOADS -> file.lastModified.time < now - TimeUnit.DAYS.toMillis(30) &&
                    File(file.path).parentFile?.toPath()?.any { part ->
                        part.toString().equals("Download", ignoreCase = true) || part.toString().equals("Downloads", ignoreCase = true)
                    } == true
            }
        }
    }
    return StorageAnalysis(files, directories, reviews)
}
