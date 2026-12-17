package com.voyagerfiles.data.index

import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.util.StorageVolumeInfo
import java.util.Date
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IndexedFileSelectionTest {
    @get:Rule val temporary = TemporaryFolder()
    private val selection = IndexedFileSelection()
    private val index = StorageCategoryIndex()

    @Test fun refreshDropsReplacedAndMissingFilesButKeepsUnchangedFiles() = runBlocking {
        val root = temporary.newFolder()
        val replaced = root.resolve("trip.txt").apply { writeText("first") }
        val removed = root.resolve("gone.txt").apply { writeText("gone") }
        val kept = root.resolve("keep.txt").apply { writeText("keep") }
        val volumes = listOf(StorageVolumeInfo("fixture", root.path, true, false, StorageVolumeInfo.STATE_MOUNTED))
        suspend fun refresh() = index.search(".txt", volumes, false) { true }.last().files
        selection.selectAll(refresh())
        assertTrue(removed.delete())
        assertTrue(replaced.delete())
        replaced.writeText("different bytes")
        val refreshed = refresh()
        assertEquals(2, refreshed.size)
        selection.retainCurrent(refreshed)
        assertEquals(setOf(kept.canonicalPath), selection.selected.value.keys)
        selection.toggle(refreshed.single { it.name == kept.name })
        assertTrue(selection.selected.value.isEmpty())
    }

    @Test fun changedTimestampDropsSameSizeFile() {
        val file = FileItem("a", "/shared/a", false, 4, Date(1))
        selection.toggle(file)
        selection.retainCurrent(listOf(file.copy(lastModified = Date(2))))
        assertTrue(selection.selected.value.isEmpty())
    }

    @Test fun folderCannotBecomeAnActionTarget() {
        val folder = FileItem("photos", "/shared/photos", true)
        selection.toggle(folder)
        assertTrue(selection.selected.value.isEmpty())
        selection.selectAll(listOf(folder, folder.copy(path = "/shared/photos/trip", isDirectory = false)))
        assertEquals(setOf("/shared/photos/trip"), selection.selected.value.keys)
        selection.clear()
        assertTrue(selection.selected.value.isEmpty())
    }
}
