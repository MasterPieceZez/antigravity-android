package com.termux.app

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowStatFs
import java.io.File
import java.io.IOException

class BackupReliabilityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun fullRestoreWithoutLocalReplacesHomeInEitherOrder() {
        for (usrFirst in listOf(false, true)) {
            val root = temp.newFolder()
            File(root, "home").mkdir()
            File(root, "home/stale.txt").writeText("old")
            val staging = object : File(temp.newFolder().path) {
                override fun listFiles() = if (usrFirst) {
                    arrayOf(File(this, "usr"), File(this, "home"))
                } else {
                    arrayOf(File(this, "home"), File(this, "usr"))
                }
            }
            File(staging, "usr").mkdir()
            File(staging, "home").mkdir()
            File(staging, "home/project.txt").writeText("restored")
            BackupRestoreEngine.swapStagedDirs(root, staging).getOrThrow()
            assertTrue(File(root, "usr").isDirectory)
            assertEquals("restored", File(root, "home/project.txt").readText())
            assertFalse("usrFirst=$usrFirst", File(root, "home/stale.txt").exists())
        }
    }

    @Test
    fun duplicateBackupRetainsDiscoverableExtension() {
        val dir = temp.newFolder()
        File(dir, "backup.tar.zst").writeText("first")
        val second = AntigravityFileHelper.uniqueFile(dir, "backup.tar.zst")
        assertEquals("backup (1).tar.zst", second.name)
    }

    @Test
    fun workspaceEstimateSkipsTheSameProjectTreesAsTar() {
        val root = temp.newFolder()
        val home = File(root, "home").apply { mkdir() }
        for (path in listOf(".local", ".agents", ".agy_bridge", "project/build",
            "project/node_modules", "project/sub/.venv", "project/.gradle")) {
            val folder = File(home, path).apply { mkdirs() }
            File(folder, "item").writeBytes(ByteArray(100))
        }
        File(home, "project/main.kt").writeText("code")
        File(home, "project/build.gradle").writeText("more")
        val targets = listOf("./home")
        assertEquals(8L, BackupRestoreEngine.estimateBackupSourceBytes(root, targets, BackupMode.CONFIG_PROJECTS))
        assertEquals(708L, BackupRestoreEngine.estimateBackupSourceBytes(root, targets, BackupMode.FULL))
    }
}

@RunWith(RobolectricTestRunner::class)
class BackupImportTest {
    private fun contextWithSpace(): Context {
        val context = RuntimeEnvironment.getApplication()
        ShadowStatFs.registerStats(context.cacheDir.absolutePath, 1_000_000, 999_999, 999_999)
        return context
    }

    @Test
    fun providerErrorReturnsFailureAndAllowsRetry() = runBlocking {
        val context = contextWithSpace()
        repeat(2) {
            val result = BackupRestoreEngine.restoreFromInputStream(
                context, { throw IOException("Provider offline") }, "backup.tar.zst"
            ) { _, _ -> }
            assertEquals("Provider offline", result.exceptionOrNull()?.message)
            assertFalse(BackupRestoreEngine.isBusy())
            assertNull(BackupRestoreEngine.progressFlow.value)
            assertFalse(File(context.cacheDir, "import_backup.tar.zst").exists())
        }
    }

    @Test
    fun failedReadCleansPartialCopyAndLimitsProgressEvents() = runBlocking {
        val context = contextWithSpace()
        val source = object : java.io.InputStream() {
            var chunks = 0
            var closed = false
            override fun read(): Int = error("Expected a buffered read")
            override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                if (chunks++ >= 512) throw IOException("Interrupted read")
                buffer[off] = 1
                return 1
            }
            override fun close() { closed = true }
        }
        val start = System.nanoTime()
        var reports = 0
        val result = BackupRestoreEngine.restoreFromInputStream(context, { source }, "test.tar.zst") { _, _ ->
            reports++
        }
        val elapsed = System.nanoTime() - start
        assertEquals("Interrupted read", result.exceptionOrNull()?.message)
        assertTrue(source.closed)
        assertTrue(reports >= 1 && reports <= 1 + elapsed / 150_000_000L)
        assertFalse(File(context.cacheDir, "import_backup.tar.zst").exists())
        assertFalse(BackupRestoreEngine.isBusy())
        assertNull(BackupRestoreEngine.progressFlow.value)
    }

    @Test
    fun rejectedBackupDoesNotClearAnotherOperationsProgress() = runBlocking {
        val context = contextWithSpace()
        var checked = false
        BackupRestoreEngine.restoreFromInputStream(
            context,
            {
                val progress = BackupRestoreEngine.progressFlow.value
                assertEquals(2, progress?.first)
                val result = runBlocking {
                    BackupRestoreEngine.createBackup(context, BackupMode.FULL) { _, _ -> }
                }
                assertTrue(result.isFailure)
                assertEquals(progress, BackupRestoreEngine.progressFlow.value)
                checked = true
                null
            },
            "backup.tar.zst"
        ) { _, _ -> }
        assertTrue(checked)
        assertNull(BackupRestoreEngine.progressFlow.value)
    }
}
