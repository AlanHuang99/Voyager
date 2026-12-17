package com.voyagerfiles.ui.screens

import android.os.Environment
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.voyagerfiles.app.VoyagerApp
import com.voyagerfiles.data.index.CategoryScanStatus
import com.voyagerfiles.viewmodel.StorageAnalysisViewModel
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class StorageAnalysisSelectionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reviewSelectionVibratesOnceUntilSelectionIsCleared() {
        assumeTrue(Environment.isExternalStorageManager())
        val app = ApplicationProvider.getApplicationContext<VoyagerApp>()
        val model = StorageAnalysisViewModel(app)
        val root = File(Environment.getExternalStorageDirectory(), "Download/VoyagerSelection-${UUID.randomUUID()}")
        val events = mutableListOf<HapticFeedbackType>()
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                events += hapticFeedbackType
            }
        }
        root.mkdirs()
        val first = root.resolve("first-${root.name}.zip").apply { writeText("first") }
        val second = root.resolve("second-${root.name}.zip").apply { writeText("second") }
        fun archiveRow(file: File): SemanticsNodeInteraction {
            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasText(file.name))
            return compose.onNodeWithText(file.name).performScrollTo()
        }
        try {
            compose.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalHapticFeedback provides haptics) {
                        StorageAnalysisScreen(app.browserViewModel, false, true, {}, {}, {}, analysisViewModel = model)
                    }
                }
            }
            compose.waitUntil(30_000) {
                model.state.value.index.status in setOf(CategoryScanStatus.COMPLETE, CategoryScanStatus.PARTIAL) &&
                    model.state.value.analysis.files.any { it.path == first.canonicalPath }
            }
            compose.onNodeWithTag("storage-analysis-results").performScrollToNode(hasTestTag("storage-review:Compressed files"))
            compose.onNode(hasText("Review files") and hasAnyAncestor(hasTestTag("storage-review:Compressed files")))
                .performScrollTo().performClick()
            archiveRow(first).performTouchInput { longClick() }
            compose.onNodeWithText("1 selected").assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(HapticFeedbackType.LongPress), events) }
            archiveRow(second).performClick()
            compose.onNodeWithText("2 selected").assertIsDisplayed()
            archiveRow(first).performClick()
            archiveRow(second).performClick()
            compose.onNodeWithText("Compressed files").assertIsDisplayed()
            compose.runOnIdle { assertEquals(listOf(HapticFeedbackType.LongPress), events) }
            archiveRow(second).performTouchInput { longClick() }
            compose.onNodeWithText("1 selected").assertIsDisplayed()
            compose.runOnIdle {
                assertEquals(listOf(HapticFeedbackType.LongPress, HapticFeedbackType.LongPress), events)
            }
        } finally {
            compose.runOnIdle { model.cancel() }
            root.deleteRecursively()
        }
    }
}
