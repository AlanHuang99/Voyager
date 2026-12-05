package com.voyagerfiles.data.analysis

import com.voyagerfiles.data.duplicates.DuplicateScanner
import com.voyagerfiles.data.index.StorageCategoryIndex
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.util.StorageVolumeInfo
import java.io.File
import java.nio.file.Files
import java.util.Date
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.last
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IndexedDuplicatesTest {
    @get:Rule val temp = TemporaryFolder()
    private fun snapshot(file: File) = FileItem(file.name, file.path, false, file.length(), Date(file.lastModified()))

    @Test fun onlyMatchingSizesAreHashedAndUnindexedFilesAreNotTraversed() = runBlocking {
        val root = temp.newFolder()
        val a = root.resolve("a.txt").apply { writeText("same") }
        val b = root.resolve("b.txt").apply { writeText("same") }
        val different = root.resolve("different.txt").apply { writeText("diff") }
        val unique = root.resolve("unique.txt").apply { writeText("only one file of this size") }
        root.resolve("unindexed.txt").writeText("same")
        val hashed = mutableListOf<String>()
        val result = DuplicateScanner().scanIndexed(listOf(a, b, different, unique).map(::snapshot)) {
            it.hashingPath?.let(hashed::add)
        }
        assertEquals(setOf(a.path, b.path), result.groups.single().files.map { it.path }.toSet())
        assertEquals(setOf(a.path, b.path, different.path), hashed.toSet())
        assertEquals(4, result.filesExamined)
        assertEquals(64, result.groups.single().hash.length)
    }

    @Test fun staleCandidatesAndLinksDoNotBecomeDuplicates() = runBlocking {
        val root = temp.newFolder()
        val a = root.resolve("a").apply { writeText("same") }
        val b = root.resolve("b").apply { writeText("same") }
        val snapshots = listOf(a, b).map(::snapshot)
        b.writeText("changed size")
        val result = DuplicateScanner().scanIndexed(snapshots)
        assertTrue(result.groups.isEmpty())
        assertEquals(1, result.changed)
        b.delete()
        Files.createSymbolicLink(b.toPath(), a.toPath())
        assertTrue(DuplicateScanner().scanIndexed(snapshots).groups.isEmpty())
    }

    @Test fun oneTraversalFeedsAllSummariesAndDuplicatesAndExcludesTrash() = runBlocking {
        val root = temp.newFolder()
        root.resolve("a").apply { mkdir(); resolve("file.txt").writeText("same") }
        root.resolve("b").apply { mkdir(); resolve("file.txt").writeText("same") }
        root.resolve(".VoyagerTrash").apply { mkdir(); resolve("deleted.txt").writeText("same") }
        val volume = StorageVolumeInfo("fixture", root.path, true, false, StorageVolumeInfo.STATE_MOUNTED)
        val snapshot = StorageCategoryIndex().scanAll(listOf(volume, volume), true) { true }.last()
        assertEquals(2, snapshot.files.count { !it.isDirectory })
        val analysis = summarizeStorage(snapshot.files)
        assertEquals(8L, analysis.files.sumOf { it.size })
        assertEquals(listOf(4L, 4L), analysis.largestDirectories().map { it.size })
        assertEquals(2, DuplicateScanner().scanIndexed(analysis.files).groups.single().files.size)
    }

    @Test fun cancellationStopsHashingBeforePublishingResults() = runBlocking {
        val root = temp.newFolder()
        val a = root.resolve("a").apply { writeText("same") }
        val b = root.resolve("b").apply { writeText("same") }
        var completed = false
        val job = launch {
            DuplicateScanner().scanIndexed(listOf(a, b).map(::snapshot)) { cancel() }
            completed = true
        }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(completed)
    }
}
