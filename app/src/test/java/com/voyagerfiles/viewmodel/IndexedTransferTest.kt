package com.voyagerfiles.viewmodel

import com.voyagerfiles.data.archive.ArchiveExtractionReport
import com.voyagerfiles.data.index.StorageCategoryIndex
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.data.repository.IndexedFileSource
import com.voyagerfiles.data.repository.LocalFileProvider
import com.voyagerfiles.util.StorageVolumeInfo
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IndexedTransferTest {
    @get:Rule val temporary = TemporaryFolder()
    private val root get() = temporary.root.canonicalFile
    private suspend fun source(): IndexedFileSource {
        val volumes = listOf(StorageVolumeInfo("fixture", root.path, true, false, StorageVolumeInfo.STATE_MOUNTED))
        return IndexedFileSource(StorageCategoryIndex().search(".txt", volumes, false) { true }.last().files)
    }

    @Test fun pasteNeverMovesOrCopiesAReplacement() = runBlocking {
        val original = root.resolve("a.txt").apply { writeText("original") }
        val selected = source()
        val dest = temporary.newFolder("empty")
        val local = LocalFileProvider()
        val other = root.resolve("b.txt").apply { writeText("unrelated") }
        local.rename(original.path, "saved").getOrThrow()
        local.rename(other.path, original.name).getOrThrow()
        assertTrue(FileOperationCoordinator.movePath(selected, local, original.path, dest.path).isFailure)
        assertTrue(FileOperationCoordinator.copyPath(selected, local, original.path, dest.path).isFailure)
        assertEquals("unrelated", original.readText())
        assertEquals("original", root.resolve("saved").readText())
        assertTrue(dest.listFiles()!!.isEmpty())
    }

    @Test fun cutDoesNotDeleteReplacementAfterCopy() = runBlocking {
        val file = root.resolve("a.txt").apply { writeText("original") }
        val dest = temporary.newFolder("empty")
        val hidden = file.resolve(".hidden")
        val result = FileOperationCoordinator.movePath(source(), LocalFileProvider(), file.path, dest.path) {
            if (file.isFile) {
                check(file.renameTo(root.resolve("saved")))
                check(file.mkdir())
                hidden.writeText("keep")
            }
        }
        assertTrue(result.isFailure)
        assertEquals("original", dest.resolve("a.txt").readText())
        assertEquals("keep", hidden.readText())
    }

    @Test fun unchangedCutMovesTheFile() = runBlocking {
        val file = root.resolve("a.txt").apply { writeText("original") }
        val dest = temporary.newFolder("empty")
        FileOperationCoordinator.movePath(source(), LocalFileProvider(), file.path, dest.path).getOrThrow()
        assertFalse(file.exists())
        assertEquals("original", dest.resolve("a.txt").readText())
    }

    @Test fun partialArchiveCleanupRequiresTheOriginalProvider() {
        val local = LocalFileProvider()
        val report = ArchiveExtractionReport(FileItem("folder", root.path, true), 1, 1, 2,
            emptyList(), emptyList(), complete = false, origin = WeakReference(local))
        assertTrue(report.canRemoveFrom(local))
        assertFalse(report.canRemoveFrom(LocalFileProvider()))
        assertFalse(report.copy(complete = true).canRemoveFrom(local))
    }
}
