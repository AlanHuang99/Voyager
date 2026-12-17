package com.voyagerfiles.ui.screens

import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Environment
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso.pressBack
import com.voyagerfiles.app.MainActivity
import com.voyagerfiles.app.VoyagerApp
import com.voyagerfiles.data.local.PreferencesManager
import com.voyagerfiles.data.model.HomeLayout
import com.voyagerfiles.data.model.HomeSection
import com.voyagerfiles.data.model.ViewMode
import com.voyagerfiles.viewmodel.ClipboardOperation
import com.voyagerfiles.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class RecentFilesNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun recentSelectionUsesClipboardAndDeleteAndFolderNavigationReturnsToRecents() {
        assumeTrue(Environment.isExternalStorageManager())
        val root = File(Environment.getExternalStorageDirectory(), "VoyagerRecentUI-${UUID.randomUUID()}").apply { mkdirs() }
        val file = root.resolve("Trip notes-${root.name}.txt").apply { writeText("recent fixture") }
        val camera = root.resolve("Camera-${root.name}").apply { mkdir() }
        val photo = camera.resolve("Sunset-${root.name}.png").apply {
            outputStream().use { output ->
                Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFFFB74D.toInt()) }
                    .compress(Bitmap.CompressFormat.PNG, 100, output)
            }
        }
        val audio = root.resolve("Weekend mix.mp3").apply { writeText("audio fixture") }
        val archive = root.resolve("Photos.zip").apply { writeText("archive fixture") }
        val fixtures = listOf(file, photo, audio, archive)
        fixtures.forEachIndexed { index, item -> item.setLastModified(System.currentTimeMillis() - index * 60_000L) }
        val browser = (compose.activity.application as VoyagerApp).browserViewModel
        val preferences = PreferencesManager(compose.activity)
        val previousLayout = runBlocking { preferences.homeLayout.first() }
        try {
            runBlocking {
                preferences.setHomeLayout(
                    HomeLayout.fromPersisted("RECENT_FILES,${previousLayout.persistedOrder}", previousLayout.persistedHidden)
                        .withVisibility(HomeSection.RECENT_FILES, visible = true),
                )
            }
            compose.waitUntil(10_000) { browser.homeLayout.value?.visibleSections?.firstOrNull() == HomeSection.RECENT_FILES }
            compose.onNodeWithText("Recent files").assertIsDisplayed()
            compose.runOnIdle { browser.setHomeSectionVisible(HomeSection.RECENT_FILES, false) }
            compose.waitUntil(10_000) { HomeSection.RECENT_FILES in browser.homeLayout.value!!.hiddenSections }
            compose.onNodeWithText("Recent files").assertDoesNotExist()
            compose.runOnIdle { browser.setHomeSectionVisible(HomeSection.RECENT_FILES, true) }
            compose.waitUntil(10_000) { HomeSection.RECENT_FILES in browser.homeLayout.value!!.visibleSections }
            val indexed = CountDownLatch(fixtures.size)
            MediaScannerConnection.scanFile(compose.activity, fixtures.map { it.path }.toTypedArray(), null) { _, _ -> indexed.countDown() }
            assertTrue(indexed.await(30, TimeUnit.SECONDS))
            compose.activityRule.scenario.recreate()
            compose.waitUntil(30_000) { compose.onAllNodesWithText(file.name).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("file-preview:${file.canonicalPath}").assertIsDisplayed()

            compose.runOnIdle { browser.setViewMode(ViewMode.LIST) }
            compose.onNodeWithTag("file-preview:${file.canonicalPath}").performTouchInput { longClick() }
            compose.waitUntil(30_000) { compose.onAllNodesWithText("1 selected").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Rename").assertIsDisplayed()
            compose.onNodeWithContentDescription("Share").assertIsDisplayed()
            compose.onNodeWithContentDescription("Delete").assertIsDisplayed()

            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("1 selected").assertIsDisplayed()
            compose.onNodeWithText(photo.name).performClick()
            compose.onNodeWithText("2 selected").assertIsDisplayed()
            compose.onNodeWithContentDescription("Copy").assertIsDisplayed()
            compose.onNodeWithContentDescription("Rename").assertDoesNotExist()
            compose.onNodeWithText(photo.name).performClick()
            compose.onNodeWithContentDescription("More selection actions").performClick()
            compose.onNodeWithText("Cut").assertIsDisplayed()
            compose.onNodeWithText("Select all visible").assertIsDisplayed()
            compose.onNodeWithText("Details").assertIsDisplayed()
            compose.onNodeWithText("Open with").assertIsDisplayed()
            compose.onNodeWithText("Details").performClick()
            compose.waitForIdle()
            pressBack()
            compose.onNodeWithContentDescription("Clear selection").performClick()
            compose.waitUntil(30_000) { compose.onAllNodesWithText(file.name).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Today").assertIsDisplayed()

            compose.onNodeWithTag("recent-files-results").performScrollToIndex(0)
            val folders = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("recent-files-results")))
            folders.performScrollToNode(hasText(camera.name))
            compose.onNodeWithText(camera.name).performClick()
            compose.onNodeWithText(file.name).assertDoesNotExist()
            compose.onNodeWithText(photo.name).assertIsDisplayed()
            folders.performScrollToIndex(0)
            compose.onNodeWithText("All").performClick()
            compose.onNodeWithTag("recent-files-results").performScrollToIndex(2)
            compose.onNodeWithContentDescription("Search").performClick()
            compose.onNodeWithTag("recent-search").assertIsDisplayed().performTextInput("missing-file")
            compose.onNodeWithText("No matching files").assertIsDisplayed()
            compose.onNodeWithTag("recent-search").performTextClearance()
            compose.onNodeWithTag("recent-search").performTextInput("TRIP")
            compose.onNodeWithText(file.name).assertIsDisplayed()
            compose.onNodeWithText(photo.name).assertDoesNotExist()
            compose.onNodeWithTag("recent-search").performTextClearance()
            compose.onNodeWithContentDescription("Search").performClick()
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.content_desc_view_options_current, "List")).performClick()
            compose.onNodeWithText("Grid").performClick()
            compose.onNodeWithText(file.name).assertIsDisplayed()
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.content_desc_view_options_current, "Grid")).performClick()
            compose.onNodeWithText("Compact list").performClick()
            compose.runOnIdle { assertEquals(ViewMode.COMPACT, browser.browseState.value.viewMode) }
            compose.onNodeWithContentDescription(compose.activity.getString(R.string.content_desc_view_options_current, "Compact list")).performClick()
            compose.onNodeWithText("List").performClick()
            compose.onNodeWithText(file.name).performTouchInput { longClick() }
            compose.onNodeWithContentDescription("More selection actions").performClick()
            compose.onNodeWithText("Copy").performClick()
            compose.waitUntil(10_000) { browser.clipboardPaths.value == listOf(file.canonicalPath) }
            compose.onNodeWithContentDescription("Open folder for ${file.canonicalPath}").performClick()
            compose.waitUntil(10_000) { browser.browseState.value.currentPath == root.canonicalPath && !browser.browseState.value.isLoading }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitForIdle()
            compose.waitUntil(30_000) { compose.onAllNodesWithText(file.name).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("recent-files-results").performScrollToNode(hasText(photo.name))
            compose.onNodeWithText(photo.name).performTouchInput { longClick() }
            compose.onNodeWithContentDescription("More selection actions").performClick()
            compose.onNodeWithText("Cut").performClick()
            compose.waitUntil(10_000) {
                browser.browseState.value.currentPath == camera.canonicalPath && !browser.browseState.value.isLoading &&
                    browser.clipboardPaths.value == listOf(photo.canonicalPath)
            }
            compose.runOnIdle { assertEquals(ClipboardOperation.CUT, browser.clipboardOperation.value) }
            compose.onNodeWithText("1 item (cut)").assertIsDisplayed()
            compose.onNodeWithContentDescription("Paste here").assertIsDisplayed()
            compose.onNodeWithText("Cancel").assertIsDisplayed()

            assertTrue(photo.exists())
            compose.onNodeWithText("Cancel").performClick()
            compose.waitUntil(10_000) { browser.clipboardPaths.value.isEmpty() }
            compose.onNodeWithContentDescription("Paste here").assertDoesNotExist()
            assertTrue(photo.exists())
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitUntil(30_000) { compose.onAllNodesWithText(file.name).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("recent-files-results").performScrollToNode(hasText(file.name))
            compose.onNodeWithText(file.name).performTouchInput { longClick() }
            compose.onNodeWithContentDescription("Delete").performClick()
            assertTrue(file.exists())
            compose.onNodeWithText("Delete permanently").performClick()
            compose.waitUntil(10_000) { !file.exists() }
            compose.waitUntil(30_000) { compose.onAllNodesWithText(file.name).fetchSemanticsNodes().isEmpty() }
        } finally {
            runBlocking { preferences.setHomeLayout(previousLayout) }
            compose.waitForIdle()
            compose.runOnIdle { browser.clearClipboard() }
            root.deleteRecursively()
            MediaScannerConnection.scanFile(compose.activity, fixtures.map { it.path }.toTypedArray(), null, null)
        }
    }
}
