package com.termux.app

import android.content.Context
import android.os.Debug
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File

data class ResourceSnapshot(
    val appPssMb: Int,
    val hubRssMb: Int?,
    val cliVersion: String?,
    val wakeLockActive: Boolean,
    val activeEndpoint: String
)

/**
 * Lightweight live resource monitor for Control Center (app/WebView PSS, agy Hub RSS,
 * cached CLI version, wake-lock state, and active Hub endpoint).
 */
object AntigravityResourceMonitor {

    private val VM_RSS_REGEX = Regex("""VmRSS:\s+(\d+)\s+kB""")
    private val SEMVER_REGEX = Regex("""\bv?(\d+\.\d+\.\d+(?:[-+][A-Za-z0-9._-]+)?)\b""")

    @Volatile
    private var cachedCliVersion: String? = null

    fun invalidateCliVersionCache() {
        cachedCliVersion = null
    }

    internal fun parseVersionOutput(rawOutput: String): String? {
        val cleanLines = rawOutput.lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.isNotEmpty() &&
                    !line.startsWith("ERROR:", ignoreCase = true) &&
                    !line.startsWith("WARNING:", ignoreCase = true) &&
                    !line.startsWith("WARN:", ignoreCase = true) &&
                    !line.startsWith("E0") &&
                    !line.startsWith("W0")
            }
            .toList()
        if (cleanLines.isEmpty()) return null
        val versionLine = cleanLines.firstOrNull { SEMVER_REGEX.containsMatchIn(it) }
            ?: cleanLines.firstOrNull()
        return versionLine?.take(32)?.takeIf { it.isNotEmpty() }
    }

    internal fun parseVmRssKb(procStatusText: String): Int? {
        val m = VM_RSS_REGEX.find(procStatusText) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    suspend fun capture(context: Context, wakeLockActive: Boolean): ResourceSnapshot = withContext(Dispatchers.IO) {
        val mi = Debug.MemoryInfo()
        Debug.getMemoryInfo(mi)
        val appPssMb = (mi.totalPss / 1024).coerceAtLeast(0)

        val hubRssMb = readHubRssMb()
        val cliVer = readCliVersionIfInstalled()
        val customUrl = AntigravityEngine.getCustomHubUrl(context)
        val endpoint = when {
            customUrl != null -> AntigravityEngine.extractOrigin(customUrl)?.removePrefix("https://")?.removePrefix("http://") ?: customUrl
            AntigravityCustomApiStore.isActiveAndConfigured(context) -> "127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT} (BYOK)"
            else -> "localhost:${AntigravityEngine.HUB_PORT}"
        }

        ResourceSnapshot(
            appPssMb = appPssMb,
            hubRssMb = hubRssMb,
            cliVersion = cliVer,
            wakeLockActive = wakeLockActive,
            activeEndpoint = endpoint
        )
    }

    private fun readHubRssMb(): Int? {
        val pidFile = File("${AntigravityEngine.BRIDGE_DIR}/hub.pid")
        if (!pidFile.isFile) return null
        val pid = runCatching { pidFile.readText().trim().toIntOrNull() }.getOrNull() ?: return null
        val statusFile = File("/proc/$pid/status")
        if (!statusFile.isFile) return null
        val text = runCatching { statusFile.readText() }.getOrNull() ?: return null
        val kb = parseVmRssKb(text) ?: return null
        return kb / 1024
    }

    private suspend fun readCliVersionIfInstalled(): String? {
        cachedCliVersion?.let { return it }
        if (!AntigravityEngine.isAgyInstalled()) return null
        val ver = try {
            val pb = ProcessBuilder(AntigravityEngine.AGY_BIN, "--version").apply {
                environment().putAll(AntigravityEngine.buildTermuxEnv())
                redirectErrorStream(true)
            }
            readVersionOutput(pb.start())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (ver != null) {
            cachedCliVersion = ver
        }
        return ver
    }

    internal suspend fun readVersionOutput(proc: Process, timeoutMs: Long = 2_000L): String? {
        try {
            proc.outputStream.close()
            // --version is a short response. Wait before reading so a stalled
            // process cannot block on readText() before the timeout starts.
            val exit = withTimeoutOrNull(timeoutMs) {
                runInterruptible(Dispatchers.IO) { proc.waitFor() }
            }
            if (exit != 0) return null
            val input = proc.inputStream
            val buf = ByteArray(input.available().coerceAtMost(512))
            if (buf.isEmpty()) return null
            val n = input.read(buf)
            if (n <= 0) return null
            return parseVersionOutput(String(buf, 0, n, Charsets.UTF_8))
        } finally {
            proc.stopIfRunning()
            runCatching { proc.inputStream.close() }
            runCatching { proc.errorStream.close() }
        }
    }
}
