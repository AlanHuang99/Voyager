package com.voyagerfiles.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.voyagerfiles.data.model.FileItem
import com.voyagerfiles.data.model.LocalFileIdentity
import com.voyagerfiles.ui.text.resolve
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FileRowOperationsTest {
    private val viewModelStore = ViewModelStore()
    private lateinit var root: File

    @Before
    fun setUp() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        root = File(application.cacheDir, "file-row-operations-test").apply {
            deleteRecursively()
            mkdirs()
            resolve("target.txt").writeText("target")
            resolve("selected.txt").writeText("selected")
        }.toPath().toRealPath().toFile()
    }

    @After
    fun tearDown() {
        runBlocking { withContext(Dispatchers.Main) { viewModelStore.clear() } }
        root.deleteRecursively()
    }

    @Test
    fun copyByPathPreservesAnotherSelection() = runBlocking {
        val viewModel = openRoot()
        withContext(Dispatchers.Main) {
            viewModel.toggleSelection(root.resolve("selected.txt").absolutePath)
            viewModel.copyToClipboard(listOf(root.resolve("target.txt").absolutePath), clearSelectionAfter = false)
        }

        assertEquals(setOf(root.resolve("selected.txt").absolutePath), viewModel.browseState.value.selectedFiles)
        assertEquals(listOf(root.resolve("target.txt").absolutePath), viewModel.clipboardPaths.value)
        assertEquals(ClipboardOperation.COPY, viewModel.clipboardOperation.value)
    }

    @Test
    fun cutByPathPreservesAnotherSelection() = runBlocking {
        val viewModel = openRoot()
        withContext(Dispatchers.Main) {
            viewModel.toggleSelection(root.resolve("selected.txt").absolutePath)
            viewModel.cutToClipboard(listOf(root.resolve("target.txt").absolutePath), clearSelectionAfter = false)
        }

        assertEquals(setOf(root.resolve("selected.txt").absolutePath), viewModel.browseState.value.selectedFiles)
        assertEquals(listOf(root.resolve("target.txt").absolutePath), viewModel.clipboardPaths.value)
        assertEquals(ClipboardOperation.CUT, viewModel.clipboardOperation.value)
        assertEquals("target", root.resolve("target.txt").readText())
    }

    @Test
    fun selectionCopyStillClearsTheSelection() = runBlocking {
        val viewModel = openRoot()
        val selectedPath = root.resolve("selected.txt").absolutePath
        withContext(Dispatchers.Main) {
            viewModel.toggleSelection(selectedPath)
            viewModel.copyToClipboard(listOf(selectedPath))
        }

        assertEquals(emptySet<String>(), viewModel.browseState.value.selectedFiles)
        assertEquals(listOf(selectedPath), viewModel.clipboardPaths.value)
    }

    @Test
    fun selectionCutStillClearsTheSelection() = runBlocking {
        val viewModel = openRoot()
        val selectedPath = root.resolve("selected.txt").absolutePath
        withContext(Dispatchers.Main) {
            viewModel.toggleSelection(selectedPath)
            viewModel.cutToClipboard(listOf(selectedPath))
        }

        assertEquals(emptySet<String>(), viewModel.browseState.value.selectedFiles)
        assertEquals(listOf(selectedPath), viewModel.clipboardPaths.value)
        assertEquals(ClipboardOperation.CUT, viewModel.clipboardOperation.value)
    }

    private fun snapshot(file: File) = FileItem(file.name, file.path, false, file.length(), Date(file.lastModified()),
        localIdentity = LocalFileIdentity(Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)))

    @Test
    fun indexedPasteRejectsAnUnrelatedFileAndMovesTheOriginalOnReselection() = runBlocking {
        val browser = openRoot()
        val a = root.resolve("target.txt")
        val b = root.resolve("selected.txt")
        val saved = root.resolve("saved.txt")
        val destination = root.resolve("empty").apply { check(mkdir()) }
        val selected = snapshot(a)
        withContext(Dispatchers.Main) { browser.copyIndexedToClipboard(listOf(selected), cut = true) }
        check(a.renameTo(saved))
        check(b.renameTo(a))
        withContext(Dispatchers.Main) { browser.navigateTo(destination.path) }
        withTimeout(10_000) {
            while (browser.browseState.value.currentPath != destination.path || browser.browseState.value.isLoading) delay(25)
        }
        withContext(Dispatchers.Main) { browser.paste() }
        browser.awaitOutcome(OperationOutcome.FAILED)
        assertEquals("selected", a.readText())
        assertEquals("target", saved.readText())
        assertEquals(0, destination.listFiles()!!.size)
        val reselected = snapshot(saved)
        withContext(Dispatchers.Main) { browser.copyIndexedToClipboard(listOf(reselected), cut = true) }
        withContext(Dispatchers.Main) { browser.paste() }
        browser.awaitOutcome()
        assertEquals("target", destination.resolve(saved.name).readText())
        assertEquals(false, saved.exists())
    }

    @Test
    fun indexedLocalRenameAndArchivesUseTheirOwnFolder() = runBlocking {
        val viewModel = openRoot()
        val folder = root.resolve("snapshot").apply { mkdir() }
        val original = folder.resolve("target.txt").apply { writeText("indexed local file") }
        val renamed = folder.resolve("renamed.txt")
        withContext(Dispatchers.Main) { viewModel.renameIndexedFile(snapshot(original), renamed.name) }
        viewModel.awaitOutcome()
        check(renamed.isFile)
        val archive = folder.resolve("local.zip")
        withContext(Dispatchers.Main) {
            viewModel.createZip(listOf(renamed.path), archive.name, localItems = listOf(snapshot(renamed)))
        }
        viewModel.awaitOutcome()
        check(archive.isFile)
        withContext(Dispatchers.Main) { viewModel.extractLocalArchive(snapshot(archive)) }
        val extracted = folder.resolve("local_extracted/renamed.txt")
        viewModel.awaitOutcome()
        check(extracted.isFile)
        assertEquals("indexed local file", extracted.readText())
        assertEquals("target", root.resolve("target.txt").readText())
        assertEquals(root.path, viewModel.browseState.value.currentPath)
    }

    private suspend fun FileBrowserViewModel.awaitOutcome(expected: OperationOutcome = OperationOutcome.COMPLETED) {
        withTimeout(10_000) {
            while (operationState.value is OperationState.Running || lastOperationResult.value == null) delay(25)
        }
        val message = snackbarMessage.value?.resolve(getApplication<Application>().resources)
        assertEquals(message, expected, lastOperationResult.value?.outcome)
    }

    private suspend fun openRoot(): FileBrowserViewModel {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = withContext(Dispatchers.Main) {
            FileBrowserViewModel(application).also {
                viewModelStore.put("browser", it)
                it.openLocalRoot(root.absolutePath)
            }
        }
        withTimeout(10_000) {
            while (viewModel.browseState.value.currentPath != root.absolutePath ||
                viewModel.browseState.value.isLoading || viewModel.browseState.value.files.size != 2
            ) {
                delay(25)
            }
        }
        return viewModel
    }
}
