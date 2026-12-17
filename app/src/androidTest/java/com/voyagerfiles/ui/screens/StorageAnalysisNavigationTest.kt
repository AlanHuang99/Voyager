package com.voyagerfiles.ui.screens

import android.graphics.Bitmap
import android.os.Environment
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.app.MainActivity
import com.voyagerfiles.app.VoyagerApp
import com.voyagerfiles.data.local.PreferencesManager
import com.voyagerfiles.data.model.HomeLayout
import com.voyagerfiles.data.model.HomeSection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class StorageAnalysisNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun analysisNavigatesToFoldersAndDuplicateRemovalRefreshesTheSnapshot() {
        assumeTrue(Environment.isExternalStorageManager())
        val id = UUID.randomUUID().toString()
        val root = File(Environment.getExternalStorageDirectory(), "Download/VoyagerAnalysisUI-$id").apply { mkdirs() }
        val a = root.resolve("analysis-original-$id.txt").apply { writeText("duplicate fixture $id") }
        val b = root.resolve("analysis-copy-$id.txt").apply { writeText(a.readText()) }
        val large = root.resolve("Device backup-$id.bin").apply {
            RandomAccessFile(this, "rw").use { it.setLength(128L * 1024 * 1024) }
        }
        val archive = root.resolve("Holiday photos-$id.zip").apply { writeText("archive fixture") }
        root.resolve("Voyager.apk").writeText("installer fixture")
        root.resolve("Summer photo.png").apply {
            outputStream().use { output ->
                Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF4DB6AC.toInt()) }
                    .compress(Bitmap.CompressFormat.PNG, 100, output)
            }
            setLastModified(System.currentTimeMillis() - 91L * 24 * 60 * 60 * 1000)
        }
        val browser = (compose.activity.application as VoyagerApp).browserViewModel
        val preferences = PreferencesManager(compose.activity)
        val previousLayout = runBlocking { preferences.homeLayout.first() }
        try {
            compose.runOnIdle { browser.clearSnackbar() }
            runBlocking {
                preferences.setHomeLayout(
                    HomeLayout.fromPersisted("STORAGE_ANALYSIS,${previousLayout.persistedOrder}", previousLayout.persistedHidden)
                        .withVisibility(HomeSection.STORAGE_ANALYSIS, visible = true),
                )
            }
            compose.waitUntil(10_000) { browser.homeLayout.value?.visibleSections?.firstOrNull() == HomeSection.STORAGE_ANALYSIS }
            compose.onNodeWithText("Manage storage").assertIsDisplayed()
            compose.runOnIdle { browser.setHomeSectionVisible(HomeSection.STORAGE_ANALYSIS, false) }
            compose.waitUntil(10_000) { HomeSection.STORAGE_ANALYSIS in browser.homeLayout.value!!.hiddenSections }
            compose.onNodeWithText("Manage storage").assertDoesNotExist()
            compose.runOnIdle { browser.setHomeSectionVisible(HomeSection.STORAGE_ANALYSIS, true) }
            compose.waitUntil(10_000) { HomeSection.STORAGE_ANALYSIS in browser.homeLayout.value!!.visibleSections }
            val model = (compose.activity.application as VoyagerApp).storageAnalysisViewModel
            compose.runOnIdle { model.refresh(browser.browseState.value.showHidden, true) }
            compose.waitUntil(30_000) {
                model.state.value.index.status in setOf(CategoryScanStatus.COMPLETE, CategoryScanStatus.PARTIAL, CategoryScanStatus.LIMITED) &&
                    model.state.value.analysis.files.any { it.path == a.canonicalPath }
            }
            compose.onNodeWithText("Manage storage").performScrollTo().performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodesWithTag("storage-analysis-ready").fetchSemanticsNodes().isNotEmpty()
            }

            compose.onNodeWithContentDescription("More").performClick()
            compose.onNodeWithText("Largest folders").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("storage-analysis-results")))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasText(root.name))
            compose.onNodeWithText(root.name).performTouchInput { longClick() }
            compose.onNodeWithContentDescription("Select all visible").assertDoesNotExist()
            compose.onNodeWithContentDescription("Delete").assertDoesNotExist()
            compose.onNodeWithText("Largest folders").assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").performClick()

            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasText("Large files"))
            compose.onNodeWithText("Large files").performClick()
            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasText(large.name))
            compose.onNodeWithContentDescription("Open folder for ${large.canonicalPath}").performClick()
            compose.waitUntil(10_000) { browser.browseState.value.currentPath == root.canonicalPath && !browser.browseState.value.isLoading }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodesWithTag("storage-analysis-ready").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasText("Duplicate files"))
            compose.onNodeWithText("Duplicate files").performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodesWithText("Keep at least one copy in each group. Nothing is selected automatically.").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("duplicate-results").performScrollToNode(hasText(b.name))
            compose.onNodeWithText(b.name).performClick()
            compose.onNodeWithTag("duplicate-results").performScrollToNode(hasText("Remove selected (1)"))
            compose.onNodeWithText("Remove selected (1)").performClick()
            assertTrue(b.exists())
            compose.onNodeWithText("Delete permanently").performClick()
            compose.waitUntil(10_000) { !b.exists() }
            assertTrue(a.exists())
            compose.waitUntil(30_000) { compose.onAllNodesWithText(b.name).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitUntil(30_000) { compose.onAllNodesWithTag("storage-analysis-ready").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasTestTag("storage-review:Compressed files"))
            compose.onNode(hasText("Review files") and hasAnyAncestor(hasTestTag("storage-review:Compressed files")))
                .performScrollTo().performClick()
            compose.onNodeWithContentDescription("Select all visible").assertIsDisplayed()
            compose.onNodeWithText(archive.name).performTouchInput { longClick() }
            compose.onNodeWithContentDescription("Delete").performClick()
            assertTrue(archive.exists())
            compose.onNodeWithText("Delete permanently").performClick()
            compose.waitUntil(10_000) { !archive.exists() }
            assertTrue(large.exists())
        } finally {
            runBlocking { preferences.setHomeLayout(previousLayout) }
            root.deleteRecursively()
        }
    }

    @Test fun resumingHomeDoesNotStartStorageAnalysis() {
        assumeTrue(Environment.isExternalStorageManager())
        val app = compose.activity.application as VoyagerApp
        val model = app.storageAnalysisViewModel
        compose.runOnIdle { model.refresh(app.browserViewModel.browseState.value.showHidden, false) }
        val before = model.state.value
        assertEquals(CategoryScanStatus.DENIED, before.index.status)
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.runOnIdle { assertSame(before, model.state.value) }
    }

    @Test fun cachedAnalysisSurvivesBackgroundingAndActivityRecreation() {
        assumeTrue(Environment.isExternalStorageManager())
        val app = compose.activity.application as VoyagerApp
        val model = app.storageAnalysisViewModel
        val preferences = PreferencesManager(compose.activity)
        val previousLayout = runBlocking { preferences.homeLayout.first() }
        try {
            runBlocking { preferences.setHomeLayout(previousLayout.withVisibility(HomeSection.STORAGE_ANALYSIS, true)) }
            compose.waitUntil(10_000) { HomeSection.STORAGE_ANALYSIS in app.browserViewModel.homeLayout.value?.visibleSections.orEmpty() }
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Manage storage"))
            compose.onNodeWithText("Manage storage").performClick()
            compose.waitUntil(30_000) {
                model.state.value.index.status in setOf(CategoryScanStatus.COMPLETE, CategoryScanStatus.PARTIAL, CategoryScanStatus.LIMITED)
            }
            val snapshot = model.state.value
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertSame(snapshot.analysis, model.state.value.analysis)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            assertSame(snapshot.analysis, model.state.value.analysis)
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            assertSame(model, app.storageAnalysisViewModel)
            assertSame(snapshot.analysis, model.state.value.analysis)
            assertEquals(snapshot.index.status, model.state.value.index.status)
        } finally {
            runBlocking { preferences.setHomeLayout(previousLayout) }
        }
    }
}
