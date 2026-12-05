package com.voyagerfiles.data.recents

import android.app.Application
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import androidx.test.core.app.ApplicationProvider
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.data.index.StorageCategoryIndex
import com.voyagerfiles.util.StorageVolumeInfo
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class RecentFilesAndroidTest {
    @Test fun indexedSharedFilesRespectScopeAndRemoval() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager())
        val app = ApplicationProvider.getApplicationContext<Application>()
        val root = File(Environment.getExternalStorageDirectory(), "VoyagerRecentsTest-${System.nanoTime()}").apply { mkdirs() }
        val files = listOf(File(root, "recent.txt").apply { writeText("recent") },
            File(root, "older.txt").apply { writeText("older"); setLastModified(System.currentTimeMillis() - 172_800_000) })
        val volume = StorageVolumeInfo("Recents fixture", root.canonicalPath, true, false, StorageVolumeInfo.STATE_MOUNTED)
        try {
            val latch = CountDownLatch(files.size)
            MediaScannerConnection.scanFile(app, files.map { it.path }.toTypedArray(), null) { _, _ -> latch.countDown() }
            assertTrue("MediaStore did not finish indexing fixtures", latch.await(30, TimeUnit.SECONDS))
            val batches = mutableListOf<List<String>>()
            val result = loadRecentFiles(app.contentResolver, listOf(volume), false, { true },
                onBatch = { batch -> batches += batch.map { it.path } })
            assertEquals(listOf(files.first().canonicalPath), batches.first())
            assertEquals(CategoryScanStatus.COMPLETE, result.status)
            assertEquals(files.map { it.canonicalPath }, result.files.map { it.path })
            val snapshot = result.files.first()
            assertTrue(files.first().delete())
            assertFalse(StorageCategoryIndex().isCurrent(snapshot, listOf(volume)) { true })
            assertEquals(listOf(files.last().canonicalPath),
                loadRecentFiles(app.contentResolver, listOf(volume), false, { true }).files.map { it.path })
            assertEquals(CategoryScanStatus.DENIED,
                loadRecentFiles(app.contentResolver, listOf(volume), false, { false }).status)
            val limited = loadRecentFiles(app.contentResolver, listOf(volume), false, { true }, limit = 1)
            assertEquals(1, limited.files.size)
        } finally {
            root.deleteRecursively()
            MediaScannerConnection.scanFile(app, files.map { it.path }.toTypedArray(), null, null)
        }
    }
}
