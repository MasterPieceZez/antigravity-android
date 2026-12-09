package com.termux.app

import android.content.ComponentCallbacks2
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AntigravityV124Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun memoryHelper_lowRamAndTrimThresholdsAreCorrect() {
        assertFalse(AntigravityMemoryHelper.isLowRamDevice(isAndroidLowRam = false, totalMemBytes = 0L))
        assertTrue(AntigravityMemoryHelper.isLowRamDevice(isAndroidLowRam = false, totalMemBytes = 2L * 1024L * 1024L * 1024L))
        assertTrue(AntigravityMemoryHelper.isLowRamDevice(isAndroidLowRam = false, totalMemBytes = 3L * 1024L * 1024L * 1024L))
        assertFalse(AntigravityMemoryHelper.isLowRamDevice(isAndroidLowRam = false, totalMemBytes = 4L * 1024L * 1024L * 1024L))
        assertTrue(AntigravityMemoryHelper.isLowRamDevice(isAndroidLowRam = true, totalMemBytes = 8L * 1024L * 1024L * 1024L))

        // Free memory on RUNNING_LOW (10), RUNNING_CRITICAL (15), UI_HIDDEN (20), BACKGROUND (40), MODERATE (60), COMPLETE (80)
        assertTrue(AntigravityMemoryHelper.shouldFreeWebViewMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(AntigravityMemoryHelper.shouldFreeWebViewMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertTrue(AntigravityMemoryHelper.shouldFreeWebViewMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(AntigravityMemoryHelper.shouldFreeWebViewMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertFalse(AntigravityMemoryHelper.shouldFreeWebViewMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))

        // Clear cache ONLY on RUNNING_CRITICAL (15) or >= MODERATE (60), NEVER on UI_HIDDEN (20) or BACKGROUND (40)
        assertFalse(AntigravityMemoryHelper.shouldClearWebViewCache(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertTrue(AntigravityMemoryHelper.shouldClearWebViewCache(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
        assertFalse(AntigravityMemoryHelper.shouldClearWebViewCache(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertFalse(AntigravityMemoryHelper.shouldClearWebViewCache(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
        assertTrue(AntigravityMemoryHelper.shouldClearWebViewCache(ComponentCallbacks2.TRIM_MEMORY_MODERATE))
        assertTrue(AntigravityMemoryHelper.shouldClearWebViewCache(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
    }

    @Test
    fun jsBridge_loadsResourceScriptsWithConsolidatedObserverAndBusySignal() {
        val bridge = AntigravityJsBridge.AGENT_BRIDGE_JS
        assertTrue(bridge.contains("sharedObs"))
        assertTrue(bridge.contains("requestIdleCallback"))
        assertTrue(bridge.contains("agent_busy"))
        assertTrue(bridge.contains("__agyNotifyHostResume"))
        assertTrue(bridge.contains("visibilitychange"))

        val bidi = AntigravityJsBridge.buildPersianBidiJs(enableBidi = true, enablePersianUi = true)
        assertTrue(bidi.contains("var enableBidi = true;"))
        assertTrue(bidi.contains("var enablePersianUi = true;"))
        assertTrue(bidi.contains("queueMutations"))
        assertTrue(bidi.contains("requestAnimationFrame"))
        assertTrue(bidi.contains(AntigravityJsBridge.VAZIRMATN_ASSET_URL))
        assertTrue(bidi.contains(AntigravityJsBridge.FA_DICT_ASSET_URL))
    }

    @Test
    fun backgroundController_idleSleepTriggersOnlyWhenAppropriate() {
        val timeout = AntigravityBackgroundController.IDLE_SLEEP_TIMEOUT_MS
        val t0 = 1_000_000L

        assertFalse(AntigravityBackgroundController.shouldTriggerIdleSleep(false, false, false, false, true, t0 + timeout, t0))
        assertFalse(AntigravityBackgroundController.shouldTriggerIdleSleep(true, true, false, false, true, t0 + timeout, t0))
        assertFalse(AntigravityBackgroundController.shouldTriggerIdleSleep(true, false, true, false, true, t0 + timeout, t0))
        assertFalse(AntigravityBackgroundController.shouldTriggerIdleSleep(true, false, false, true, true, t0 + timeout, t0))
        assertFalse(AntigravityBackgroundController.shouldTriggerIdleSleep(true, false, false, false, false, t0 + timeout, t0))
        assertFalse(AntigravityBackgroundController.shouldTriggerIdleSleep(true, false, false, false, true, t0 + timeout - 1L, t0))
        assertTrue(AntigravityBackgroundController.shouldTriggerIdleSleep(true, false, false, false, true, t0 + timeout, t0))
    }

    @Test
    fun engine_isCleartextRemoteHub_distinguishesLoopbackAndHttps() {
        assertFalse(AntigravityEngine.isCleartextRemoteHub("http://localhost:4400/#t=abc"))
        assertFalse(AntigravityEngine.isCleartextRemoteHub("http://127.0.0.1:4400/"))
        assertFalse(AntigravityEngine.isCleartextRemoteHub("https://hub.example.com/#t=abc"))
        assertFalse(AntigravityEngine.isCleartextRemoteHub(null))
        assertTrue(AntigravityEngine.isCleartextRemoteHub("http://192.168.1.50:4400/#t=abc"))
        assertTrue(AntigravityEngine.isCleartextRemoteHub("http://100.64.1.2:4400/"))
    }

    @Test
    fun remoteHubProfileStore_roundTripDedupeAndSorting() {
        val (p1, list1) = RemoteHubProfileStore.upsertProfile(emptyList(), "Home PC", "http://192.168.1.10:4400/#t=1", 100L)
        val (p2, list2) = RemoteHubProfileStore.upsertProfile(list1, "Work", "https://work.example.com/#t=2", 200L)
        assertEquals(2, list2.size)
        assertEquals(p2.id, list2.first().id)

        // Upserting same URL updates existing profile instead of duplicating
        val (p1Updated, list3) = RemoteHubProfileStore.upsertProfile(list2, "Home Updated", "http://192.168.1.10:4400/#t=1", 300L)
        assertEquals(p1.id, p1Updated.id)
        assertEquals(2, list3.size)
        assertEquals("Home Updated", list3.first().name)

        val json = RemoteHubProfileStore.serializeProfilesJson(list3)
        val parsed = RemoteHubProfileStore.parseProfilesJson(json)
        assertEquals(2, parsed.size)
        assertEquals("Home Updated", parsed[0].name)
        assertEquals("Work", parsed[1].name)
    }

    @Test
    fun swapStagedDirs_workspaceOnlyPreservesEnvironmentAndProjects() {
        val filesRoot = tempFolder.newFolder("files_root_ws")
        val existingUsr = File(filesRoot, "usr").apply { mkdirs() }
        File(existingUsr, "bin_keep").writeText("keep-usr")
        val existingHome = File(filesRoot, "home").apply { mkdirs() }
        File(existingHome, ".local/bin").apply { mkdirs() }
        File(existingHome, ".local/bin/agy").writeText("keep-agy")
        File(existingHome, ".agy_bridge").apply { mkdirs() }
        File(existingHome, ".agy_bridge/bridge.token").writeText("secret")
        File(existingHome, "my_project").apply { mkdirs() }
        File(existingHome, "my_project/old.txt").writeText("old")

        val staging = tempFolder.newFolder("staging_ws")
        File(staging, "home/my_project").apply { mkdirs() }
        File(staging, "home/my_project/restored.txt").writeText("new")
        File(staging, "home/.gitconfig").writeText("[user]\nname=Test\n")

        val res = BackupRestoreEngine.swapStagedDirs(filesRoot, staging)
        assertTrue(res.isSuccess)
        assertTrue(File(filesRoot, "usr/bin_keep").isFile)
        assertEquals("keep-agy", File(filesRoot, "home/.local/bin/agy").readText())
        assertEquals("secret", File(filesRoot, "home/.agy_bridge/bridge.token").readText())
        assertEquals("new", File(filesRoot, "home/my_project/restored.txt").readText())
        assertTrue(File(filesRoot, "home/.gitconfig").isFile)
    }

    @Test
    fun keyboardHandler_resolvesShortcutsAndRespectsTerminalFocus() {
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.OPEN_CONTROLS,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_K, true, false, false, false)
        )
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.RELOAD_UI,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_R, true, false, false, false)
        )
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.ZOOM_IN,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_EQUALS, true, false, false, false)
        )
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.ZOOM_OUT,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_MINUS, true, false, false, false)
        )
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.ZOOM_RESET,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_0, true, false, false, false)
        )
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.TOGGLE_TERMINAL,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_GRAVE, true, false, false, false)
        )

        // When terminal is open, only Ctrl+` is intercepted
        assertEquals(
            AntigravityKeyboardHandler.ShortcutAction.TOGGLE_TERMINAL,
            AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_GRAVE, true, false, false, true)
        )
        assertNull(AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_K, true, false, false, true))

        // Unmodified or Alt/Shift combos return null
        assertNull(AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_K, false, false, false, false))
        assertNull(AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_K, true, true, false, false))
        assertNull(AntigravityKeyboardHandler.resolveShortcut(KeyEvent.KEYCODE_K, true, false, true, false))
    }

    @Test
    fun resourceMonitor_parsesVmRssFromProcStatus() {
        val sample = """
            Name:   agy
            State:  S (sleeping)
            VmPeak:   210400 kB
            VmRSS:     65536 kB
            Threads: 12
        """.trimIndent()
        assertEquals(65536, AntigravityResourceMonitor.parseVmRssKb(sample))
        assertNull(AntigravityResourceMonitor.parseVmRssKb("Name: agy\nThreads: 1"))
    }

    @Test
    fun backupRestoreEngine_reminderDueLogic() {
        val day = 24L * 60L * 60L * 1000L
        assertTrue(BackupRestoreEngine.isBackupReminderDue(nowMs = 10 * day, lastBackupMs = 0L, lastPromptMs = 0L))
        assertFalse(BackupRestoreEngine.isBackupReminderDue(nowMs = 10 * day, lastBackupMs = 8 * day, lastPromptMs = 0L))
        assertTrue(BackupRestoreEngine.isBackupReminderDue(nowMs = 10 * day, lastBackupMs = 2 * day, lastPromptMs = 0L))
        assertFalse(BackupRestoreEngine.isBackupReminderDue(nowMs = 10 * day, lastBackupMs = 2 * day, lastPromptMs = 10 * day - 1000L))
    }
}
