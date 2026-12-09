package com.termux.app

import android.content.Context
import android.os.Debug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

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

    @Volatile
    private var cachedCliVersion: String? = null

    fun invalidateCliVersionCache() {
        cachedCliVersion = null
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
        val endpoint = if (customUrl != null) {
            AntigravityEngine.extractOrigin(customUrl)?.removePrefix("https://")?.removePrefix("http://") ?: customUrl
        } else {
            "localhost:${AntigravityEngine.HUB_PORT}"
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

    private fun readCliVersionIfInstalled(): String? {
        cachedCliVersion?.let { return it }
        if (!AntigravityEngine.isAgyInstalled()) return null
        val ver = runCatching {
            val pb = ProcessBuilder(AntigravityEngine.AGY_BIN, "--version").apply {
                environment().putAll(AntigravityEngine.buildTermuxEnv())
                redirectErrorStream(true)
            }
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().use { it.readText().trim() }
            if (proc.waitFor(2, TimeUnit.SECONDS) && proc.exitValue() == 0) {
                out.lineSequence().firstOrNull()?.trim()?.take(32)?.takeIf { it.isNotEmpty() }
            } else {
                runCatching { proc.destroyForcibly() }
                null
            }
        }.getOrNull()
        if (ver != null) {
            cachedCliVersion = ver
        }
        return ver
    }
}
