package com.voyagerfiles.data.analysis

import com.voyagerfiles.data.model.FileItem
import kotlinx.coroutines.runBlocking
import java.util.Date
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class StorageAnalysisTest {
    @Test fun directoryTotalsIncludeNestedFilesAndEmptyDirectories() = runBlocking {
        val result = summarizeStorage(listOf(
            FileItem("a", "/shared/a", true),
            FileItem("nested", "/shared/a/nested", true),
            FileItem("empty", "/shared/empty", true),
            FileItem("photo.JPG", "/shared/a/photo.JPG", false, 40),
            FileItem("video.mp4", "/shared/a/nested/video.mp4", false, 80),
            FileItem("notes.txt", "/shared/notes.txt", false, 10),
            FileItem("payload.bin", "/shared/payload.bin", false, 5),
            FileItem("backup.zip", "/shared/backup.zip", false, 20),
        ))
        assertEquals(listOf(80L, 40L, 20L, 10L, 5L), result.files.map { it.size })
        val directories = result.largestDirectories()
        assertSame(directories, result.largestDirectories())
        assertEquals(120L, directories.first { it.path == "/shared/a" }.size)
        assertEquals(80L, directories.first { it.path == "/shared/a/nested" }.size)
        assertEquals(0L, directories.first { it.path == "/shared/empty" }.size)
    }

    @Test fun directoryTotalsUseOnlyTheirSnapshotAndDoNotBridgeMissingParents() = runBlocking {
        val parent = FileItem("a", "/shared/a", true)
        val empty = FileItem("empty", "/shared/empty", true)
        val nested = FileItem("nested", "/shared/a/missing/nested", true)
        val file = FileItem("file", "/shared/a/missing/nested/file", false, 10)
        val partial = summarizeStorage(listOf(parent, empty, nested, file))
        assertEquals(listOf(10L, 0L, 0L), partial.largestDirectories().map { it.size })
        val replacement = summarizeStorage(listOf(parent, empty, nested, file.copy(size = 20)))
        assertEquals(20L, replacement.largestDirectories().first().size)
        assertEquals(10L, partial.largestDirectories().first().size)
    }

    @Test fun emptySnapshotDoesNotInventUsedStorage() = runBlocking {
        val result = summarizeStorage(emptyList())
        assertTrue(result.files.isEmpty())
        assertTrue(result.largestDirectories().isEmpty())
    }

    @Test fun reviewGroupsUseAgeLocationAndSizeWithoutChangingFileTotals() = runBlocking {
        val now = TimeUnit.DAYS.toMillis(1_000)
        fun item(name: String, path: String, days: Long, size: Long = 1) =
            FileItem(name, path, false, size, Date(now - TimeUnit.DAYS.toMillis(days)))
        val oldMedia = item("old.jpg", "/shared/Camera/old.jpg", 91)
        val recentMedia = item("new.jpg", "/shared/Camera/new.jpg", 90)
        val archive = item("backup.zip", "/shared/Download/nested/backup.zip", 31)
        val recentDownload = item("recent.txt", "/shared/Download/recent.txt", 30)
        val installer = item("app.apk", "/shared/app.apk", 1)
        val large = item("large.bin", "/shared/large.bin", 1, 100L * 1024 * 1024)
        val belowThreshold = item("small.bin", "/shared/small.bin", 1, large.size - 1)
        val files = listOf(oldMedia, recentMedia, archive, recentDownload, installer, large, belowThreshold)
        val result = summarizeStorage(files, now)
        assertEquals(listOf(oldMedia), result.reviews[StorageReview.OLD_MEDIA])
        assertEquals(listOf(archive), result.reviews[StorageReview.ARCHIVES])
        assertEquals(listOf(archive), result.reviews[StorageReview.OLD_DOWNLOADS])
        assertEquals(listOf(installer), result.reviews[StorageReview.INSTALLERS])
        assertEquals(listOf(large), result.largeFiles)
        assertEquals(files.toSet(), result.files.toSet())
    }
}
