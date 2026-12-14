package com.termux.app

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Optional zero-dependency Shizuku (`rish`) integration for 1-tap silent APK upgrades
 * and elevated ADB shell operations without requiring root access.
 */
object ShizukuHelper {

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    fun isShizukuAppInstalled(context: Context): Boolean {
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun findRishBinary(): File? {
        val candidates = listOf(
            File(AntigravityEngine.HOME_DIR, ".local/bin/rish"),
            File(AntigravityEngine.PREFIX_DIR, "bin/rish"),
            File(AntigravityEngine.BRIDGE_DIR, "rish"),
            File("/data/local/tmp/rish")
        )
        return candidates.firstOrNull { it.isFile && it.canExecute() }
    }

    fun isRishAvailable(context: Context): Boolean {
        return isShizukuAppInstalled(context) && findRishBinary() != null
    }

    internal fun buildSilentInstallShellCommand(apkSizeBytes: Long): String {
        require(apkSizeBytes > 0L) { "APK size must be positive" }
        return "pm install -r -S $apkSizeBytes"
    }

    /**
     * Streams [apkFile] into `pm install -r -S <size>` via Shizuku's `rish` shell so
     * in-app updates complete in 1 tap without leaving app cache or triggering SELinux denials.
     */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.O)
    suspend fun installApkSilently(context: Context, apkFile: File): Result<String> = withContext(Dispatchers.IO) {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Invalid APK file"))
        }
        val rish = findRishBinary()
            ?: return@withContext Result.failure(IllegalStateException("Shizuku rish binary not found"))

        val pmCmd = buildSilentInstallShellCommand(apkFile.length())
        var proc: Process? = null
        try {
            val pb = ProcessBuilder(rish.absolutePath, "-c", pmCmd).apply {
                directory(File(AntigravityEngine.HOME_DIR).takeIf { it.isDirectory } ?: apkFile.parentFile)
                environment().putAll(AntigravityEngine.buildTermuxEnv())
                environment()["RISH_APPLICATION_ID"] = context.packageName
                redirectErrorStream(true)
            }
            proc = pb.start()
            apkFile.inputStream().use { input ->
                proc.outputStream.use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                    }
                    output.flush()
                }
            }
            val outputText = proc.inputStream.bufferedReader().use { it.readText().trim() }
            val finished = proc.waitFor(90L, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return@withContext Result.failure(IllegalStateException("Shizuku install timed out"))
            }
            val code = proc.exitValue()
            if (code == 0 && outputText.contains("Success", ignoreCase = true)) {
                Result.success(outputText)
            } else {
                Result.failure(
                    IllegalStateException(
                        outputText.ifBlank { "Shizuku pm install exited with code $code" }
                    )
                )
            }
        } catch (e: Exception) {
            runCatching { proc?.destroyForcibly() }
            Result.failure(e)
        }
    }
}
