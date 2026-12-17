package com.voyagerfiles.data.index

import com.voyagerfiles.data.repository.LocalTrashManager
import com.voyagerfiles.data.repository.removeIndexedFile
import com.voyagerfiles.util.StorageVolumeInfo
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IndexedRemovalTest {
    @get:Rule val temporary = TemporaryFolder()
    private val root get() = temporary.root.canonicalFile
    private val index = StorageCategoryIndex()
    private val volumes get() = listOf(StorageVolumeInfo("fixture", root.path, true, false, StorageVolumeInfo.STATE_MOUNTED))
    private suspend fun scan() = index.search(".txt", volumes, false) { true }.last().files
    private fun swapForDirectory(file: File): File {
        check(file.renameTo(root.resolve("saved")))
        check(file.mkdir())
        return file.resolve(".hidden").apply { writeText("keep") }
    }

    @Test fun equalLengthAndTimestampDoNotIdentifyAReplacement() = runBlocking {
        val file = root.resolve("a.txt").apply { writeText("first") }
        val original = scan().single()
        val selection = IndexedFileSelection().apply { toggle(original) }
        val replacement = root.resolve("new").apply { writeText("other") }
        val modified = Files.getLastModifiedTime(file.toPath())
        Files.setLastModifiedTime(replacement.toPath(), modified)
        Files.move(replacement.toPath(), file.toPath(), REPLACE_EXISTING)
        assertEquals(modified, Files.getLastModifiedTime(file.toPath()))
        assertNotEquals(original.localIdentity?.key, Files.readAttributes(file.toPath(), BasicFileAttributes::class.java).fileKey()?.toString())
        selection.retainCurrent(scan())
        assertTrue(selection.selected.value.isEmpty())
        assertFalse(index.isCurrent(original, volumes) { true })
        assertTrue(removeIndexedFile(original, null).isFailure)
        assertEquals("other", file.readText())
    }

    @Test fun laterBatchItemCannotRemoveAnUnselectedFolder() = runBlocking {
        val first = root.resolve("a.txt").apply { writeText("first") }
        val second = root.resolve("b.txt").apply { writeText("second") }
        val files = scan()
        assertTrue(files.all { index.isCurrent(it, volumes) { true } })
        removeIndexedFile(files.first(), null).getOrThrow()
        assertFalse(first.exists())
        val hidden = swapForDirectory(second)
        assertTrue(removeIndexedFile(files.last(), null).isFailure)
        assertEquals("keep", hidden.readText())
    }

    @Test fun trashRechecksAfterPreparingTheEntry() = runBlocking {
        val file = root.resolve("a.txt").apply { writeText("selected") }
        val original = scan().single()
        lateinit var hidden: File
        val trash = LocalTrashManager(listOf(root), clock = {
            hidden = swapForDirectory(file)
            System.currentTimeMillis()
        })
        assertTrue(removeIndexedFile(original, trash).isFailure)
        assertEquals("keep", hidden.readText())
        assertTrue(trash.listEntries().isEmpty())
    }

    @Test fun unchangedFileCanBeTrashedAndRestored() = runBlocking {
        val file = root.resolve("a.txt").apply { writeText("selected") }
        val trash = LocalTrashManager(listOf(root))
        removeIndexedFile(scan().single(), trash).getOrThrow()
        assertFalse(file.exists())
        trash.restore(trash.listEntries().single()).getOrThrow()
        assertEquals("selected", file.readText())
    }
}
