package com.voyagerfiles.duplicates

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelStore
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import com.voyagerfiles.ui.screens.Screen
import com.voyagerfiles.viewmodel.TransferOperationController
import androidx.test.core.app.ApplicationProvider
import com.voyagerfiles.ui.screens.DuplicatesScreen
import com.voyagerfiles.viewmodel.DuplicateViewModel
import com.voyagerfiles.data.local.PreferencesManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DuplicatesScreenTest {
    @get:Rule val compose = createComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val root = File(app.cacheDir, "duplicates-${UUID.randomUUID()}").apply { mkdirs() }
    private val viewModels = ViewModelStore()
    private val prefs = PreferencesManager(app)
    private lateinit var originalExclusions: Set<String>
    @Before fun preservePreferences() {
        originalExclusions = runBlocking { prefs.duplicateExclusionKeywords.first() }
    }
    @After fun cleanup() {
        compose.runOnIdle { viewModels.clear() }
        runBlocking { prefs.setDuplicateExclusionKeywords(originalExclusions) }
        root.deleteRecursively()
    }

    @Test fun explicitSelectionKeepsOneCopyAndPermanentRemovalRechecksIt() {
        val a = root.resolve("a.txt").apply { writeText("same") }
        val b = root.resolve("b.txt").apply { writeText("same") }
        root.resolve("different.txt").writeText("diff")
        val vm = DuplicateViewModel(app)
        viewModels.put("duplicates", vm)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, vm) } }
        compose.onNodeWithText("Remove selected (0)").assertIsNotEnabled()
        compose.onNodeWithText("Scan folder").performClick()
        compose.waitUntil(10_000) { vm.state.value.result != null }
        assertTrue(vm.state.value.selected.isEmpty())
        compose.onNodeWithText("b.txt").performClick()
        compose.onNodeWithText("a.txt").performClick()
        assertEquals(setOf(b.canonicalPath), vm.state.value.selected)
        compose.onNodeWithText("Remove selected (1)").performClick()
        compose.onNodeWithText("Delete permanently").performClick()
        compose.waitUntil(10_000) { !vm.state.value.removing && !b.exists() }
        assertEquals("same", a.readText())
        assertEquals("diff", root.resolve("different.txt").readText())
        assertTrue(vm.state.value.result!!.groups.isEmpty())
    }

    @Test fun missingKeeperPreventsRemovalOnTheDevice() {
        val a = root.resolve("a.txt").apply { writeText("same") }
        val b = root.resolve("b.txt").apply { writeText("same") }
        val vm = DuplicateViewModel(app)
        viewModels.put("duplicates", vm)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, vm) } }
        compose.onNodeWithText("Scan folder").performClick()
        compose.waitUntil(10_000) { vm.state.value.result != null }
        compose.onNodeWithText("b.txt").performClick()
        a.delete()
        compose.onNodeWithText("Remove selected (1)").performClick()
        compose.onNodeWithText("Delete permanently").performClick()
        compose.waitUntil(10_000) { !vm.state.value.removing && vm.state.value.removalMessage != null }
        val failure = vm.state.value.removalMessage
        compose.runOnIdle {
            vm.clearScan(keepRemoval = true)
            vm.scanIndexed(emptyList(), { true }, force = false)
        }
        compose.waitUntil(10_000) { vm.state.value.result != null }
        assertEquals(failure, vm.state.value.removalMessage)
        assertEquals("same", b.readText())
        assertTrue(vm.state.value.selected.isEmpty())
    }

    @Test fun pathWithSpacesAndPlusRoundTripsThroughNavigationAndSystemBackRefreshes() {
        val folder = root.resolve("My Files+more").apply { mkdirs() }
        var returned = false
        var receivedPath: String? = null
        compose.setContent {
            val nav = rememberNavController()
            MaterialTheme {
                NavHost(navController = nav, startDestination = "start") {
                    composable("start") {
                        Text("Browser fixture")
                        LaunchedEffect(Unit) { if (!returned) nav.navigate(Screen.Duplicates.createRoute(folder.path)) }
                    }
                    composable(Screen.Duplicates.route, arguments = listOf(navArgument("path") { type = NavType.StringType })) { entry ->
                        receivedPath = entry.arguments!!.getString("path")!!
                        DuplicatesScreen(receivedPath!!, { returned = true; nav.popBackStack() })
                    }
                }
            }
        }
        compose.waitUntil(5_000) { receivedPath != null }
        assertEquals(folder.path, receivedPath)
        compose.onNodeWithText("Scan folder").assertExists()
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil(5_000) { returned }
        compose.onNodeWithText("Browser fixture").assertExists()
    }

    @Test fun foregroundStartFailureAllowsBackAndRetryWithoutRemovingFiles() {
        val a = root.resolve("a.txt").apply { writeText("same") }
        val b = root.resolve("b.txt").apply { writeText("same") }
        val vm = DuplicateViewModel(app, TransferOperationController(startForeground = { error("Foreground start failed") }))
        viewModels.put("duplicates", vm)
        var returned = false
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, { returned = true }, vm) } }
        compose.onNodeWithText("Scan folder").performClick()
        compose.waitUntil(10_000) { vm.state.value.result != null }
        compose.onNodeWithText("b.txt").performClick()
        compose.onNodeWithText("Remove selected (1)").performClick()
        compose.onNodeWithText("Delete permanently").performClick()
        compose.waitUntil(5_000) { vm.state.value.removalMessage != null }
        compose.onNodeWithText("Foreground start failed").assertExists()
        assertFalse(vm.state.value.removing)
        assertEquals("same", a.readText())
        assertEquals("same", b.readText())
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil(5_000) { returned }
    }

    @Test fun folderExclusionsPersistAndClearResultsBeforeTheNextScan() {
        root.resolve("a.txt").writeText("same")
        root.resolve("b.txt").writeText("same")
        root.resolve("backup-2026").apply { mkdirs(); resolve("copy.txt").writeText("same") }
        runBlocking { prefs.setDuplicateExclusionKeywords(emptySet()) }
        val vm = DuplicateViewModel(app)
        viewModels.put("duplicates", vm)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, vm) } }
        compose.onNodeWithText("Scan folder").performClick()
        compose.waitUntil(10_000) { vm.state.value.result != null }
        assertEquals(3, vm.state.value.result!!.filesExamined)
        compose.onNodeWithText("Exclude folders").performClick()
        compose.onNodeWithText("Folder names containing (comma-separated)").performTextReplacement(" backup , ")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntil(5_000) { vm.excludedDirectoryKeywords.value == setOf("backup") && vm.state.value.result == null }
        val restored = DuplicateViewModel(app)
        viewModels.put("restored", restored)
        compose.runOnIdle { restored.scan(root.path) }
        compose.waitUntil(10_000) { restored.state.value.result != null }
        assertEquals(2, restored.state.value.result!!.filesExamined)
        assertEquals(1, restored.state.value.result!!.excludedDirectories)
        assertEquals(setOf("a.txt", "b.txt"), restored.state.value.result!!.groups.single().files.map { File(it.path).name }.toSet())
    }

    @Test fun exclusionSaveClearsSelectionImmediatelyAndSurvivesCallerCancellation() {
        root.resolve("a.txt").writeText("same")
        root.resolve("b.txt").writeText("same")
        val vm = DuplicateViewModel(app)
        viewModels.put("duplicates", vm)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, vm) } }
        compose.onNodeWithText("Scan folder").performClick()
        compose.waitUntil(10_000) { vm.state.value.result != null }
        compose.onNodeWithText("b.txt").performClick()
        assertTrue(vm.state.value.selected.isNotEmpty())
        compose.runOnIdle {
            val caller = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            caller.launch { vm.setExcludedDirectoryKeywords(setOf("backup")) }
            try {
                assertNull("An exclusion edit must invalidate old results before saving", vm.state.value.result)
                assertTrue(vm.state.value.selected.isEmpty())
            } finally {
                caller.cancel()
            }
        }
        compose.waitUntil(5_000) { vm.excludedDirectoryKeywords.value == setOf("backup") }
        assertNull(vm.state.value.result)
        assertTrue(vm.state.value.selected.isEmpty())
    }

    @Test fun scanStartedImmediatelyAfterSaveUsesTheNewExclusions() {
        root.resolve("a.txt").writeText("same")
        root.resolve("b.txt").writeText("same")
        root.resolve("backup").apply { mkdirs(); resolve("copy.txt").writeText("same") }
        runBlocking { prefs.setDuplicateExclusionKeywords(emptySet()) }
        val vm = DuplicateViewModel(app)
        viewModels.put("duplicates", vm)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, vm) } }
        compose.runOnIdle {
            vm.setExcludedDirectoryKeywords(setOf("backup"))
            vm.scan(root.path)
        }
        compose.waitUntil(10_000) { vm.state.value.result != null }
        assertEquals(2, vm.state.value.result!!.filesExamined)
        assertEquals(1, vm.state.value.result!!.excludedDirectories)
    }

    @Test fun acceptedExclusionSavesSurviveLeavingTheScreen() {
        runBlocking { prefs.setDuplicateExclusionKeywords(emptySet()) }
        val vm = DuplicateViewModel(app)
        viewModels.put("duplicates", vm)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, vm) } }
        compose.runOnIdle {
            vm.setExcludedDirectoryKeywords(setOf("backup"))
            vm.setExcludedDirectoryKeywords(setOf("archive"))
            viewModels.clear()
        }
        runBlocking {
            val confirmDownloads = prefs.confirmRemoteDownloads.first()
            prefs.setConfirmRemoteDownloads(confirmDownloads)
        }
        assertEquals(setOf("archive"), runBlocking { prefs.duplicateExclusionKeywords.first() })
    }

    @Test fun aNewScreenScanReadsAcceptedExclusionsFromThePreviousScreen() {
        root.resolve("a.txt").writeText("same")
        root.resolve("b.txt").writeText("same")
        root.resolve("backup").apply { mkdirs(); resolve("copy.txt").writeText("same") }
        runBlocking { prefs.setDuplicateExclusionKeywords(emptySet()) }
        val previous = DuplicateViewModel(app)
        viewModels.put("previous", previous)
        compose.setContent { MaterialTheme { DuplicatesScreen(root.path, {}, previous) } }
        lateinit var restored: DuplicateViewModel
        compose.runOnIdle {
            previous.setExcludedDirectoryKeywords(setOf("backup"))
            viewModels.clear()
            restored = DuplicateViewModel(app)
            viewModels.put("restored", restored)
            restored.scan(root.path)
        }
        compose.waitUntil(10_000) { restored.state.value.result != null }
        assertEquals(2, restored.state.value.result!!.filesExamined)
        assertEquals(1, restored.state.value.result!!.excludedDirectories)
    }
}
