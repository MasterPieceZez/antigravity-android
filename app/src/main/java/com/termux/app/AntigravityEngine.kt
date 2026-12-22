package com.termux.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import android.system.Os
import android.system.OsConstants
import com.termux.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class AntigravityHealth(
    val engineReady: Boolean,
    val bridgeReady: Boolean,
    val agyInstalled: Boolean,
    val hubReady: Boolean,
    val hubUrl: String?,
    val autoUpdateDisabled: Boolean = true
)

data class UpdateReleaseInfo(
    val tagName: String,
    val releaseUrl: String,
    val downloadApkUrl: String?,
    val isLiteApk: Boolean = false,
    val apkFileName: String? = null,
    val checksumsUrl: String? = null,
    val releaseName: String = "",
    val releaseBody: String = ""
)

data class PublicAnnouncement(
    val id: String,
    val title: String,
    val titleFa: String = "",
    val message: String,
    val messageFa: String = "",
    val minVersion: String = "",
    val maxVersion: String = "",
    val url: String = "",
    val urgent: Boolean = false,
    val active: Boolean = true
)

data class PendingNotification(
    val title: String,
    val body: String
)

object AntigravityEngine {
    private const val DEFAULT_FILES_DIR = "/data/data/com.agy.os/files"
    @Volatile
    var FILES_DIR: String = DEFAULT_FILES_DIR
        private set

    val PREFIX_DIR: String get() = "$FILES_DIR/usr"
    val HOME_DIR: String get() = "$FILES_DIR/home"
    val BRIDGE_DIR: String get() = "$HOME_DIR/.agy_bridge"
    val AGY_BIN: String get() = "$HOME_DIR/.local/bin/agy"
    val AGY_VA39_BIN: String get() = "$PREFIX_DIR/bin/agy.va39"
    val GLIBC_DIR: String get() = "$PREFIX_DIR/glibc"
    val GLIBC_LOADER: String get() = "$GLIBC_DIR/lib/ld-linux-aarch64.so.1"
    val GLIBC_PATCH_MARKER: String get() = "$GLIBC_DIR/.agy_patched_v244"
    internal const val TERMUX_GLIBC_DEB_URL =
        "https://packages-cf.termux.dev/apt/termux-glibc/pool/stable/g/glibc/glibc_2.44_aarch64.deb"
    internal const val TERMUX_GLIBC_DEB_SHA256 =
        "5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6"
    internal const val WALLENTX_AGY_RELEASE_URL =
        "https://github.com/wallentx/antigravity-cli-termux/releases/latest/download/antigravity-termux-standalone.tar.gz"
    // 132-byte static AArch64 ELF that executes exit(42) to verify real 64-bit kernel support.
    internal const val AARCH64_EXIT42_PROBE_HEX =
        "7f454c460201010000000000000000000200b700010000007800400000000000" +
        "4000000000000000000000000000000000000000400038000100000000000000" +
        "0100000005000000000000000000000000004000000000000000400000000000" +
        "840000000000000084000000000000000000010000000000400580d2a80b80d2010000d4"
    private const val MIN_HYBRID_INSTALL_FREE_BYTES = 600L * 1024L * 1024L
    private val BYTES_COM_TERMUX = "com.termux".toByteArray(Charsets.US_ASCII)
    private val BYTES_COM_AGY_OS = "com.agy.os".toByteArray(Charsets.US_ASCII)
    private const val PREFS_ENGINE = "antigravity_prefs"
    private const val KEY_REGION_BYPASS = "region_eligibility_bypass"
    private const val KEY_CUSTOM_HUB_URL = "custom_hub_url"
    private const val KEY_EXPOSE_HUB_LAN = "expose_hub_lan"
    private const val KEY_BETA_UPDATE_CHANNEL = "beta_update_channel"

    enum class HubProbeResult {
        REACHABLE,
        ORIGIN_BLOCKED,
        UNREACHABLE
    }
    @Volatile
    var activeCustomHubOrigin: String? = null
        private set
    private val BYTES_INELIGIBLE = "ineligible".toByteArray(Charsets.US_ASCII)
    private val BYTES_INEXIGIBLE = "inexigible".toByteArray(Charsets.US_ASCII)
    val AGY_LOG: String get() = "$BRIDGE_DIR/agy.log"
    val INSTALL_LOG: String get() = "$BRIDGE_DIR/install.log"
    val HUB_URL_FILE: String get() = "$BRIDGE_DIR/hub.url"
    val HUB_PID_FILE: String get() = "$BRIDGE_DIR/hub.pid"
    val NOTIFY_FILE: String get() = "$BRIDGE_DIR/pending_notify.json"
    val PENDING_OPEN_URL_FILE: String get() = "$BRIDGE_DIR/pending_open_url"
    val TOKEN_FILE: String get() = "$BRIDGE_DIR/bridge.token"
    val BASH_BIN: String get() = "$PREFIX_DIR/bin/bash"
    const val HUB_PORT = 4400
    const val BRIDGE_PORT = 4401
    const val REMOTE_CONTROL_URL = "https://antigravity.google.com/"
    private val GOOGLE_AUTH_WEBVIEW_HOSTS = setOf(
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "gds.google.com",
        "ogs.google.com"
    )

    fun initPaths(context: Context) {
        val dir = context.filesDir?.absolutePath
        if (!dir.isNullOrBlank()) {
            FILES_DIR = dir
        }
    }

    private val startMutex = Mutex()
    private val restartMutex = Mutex()
    private val provisionLock = Any()
    private val tokenLock = Any()
    private val installInProgress = AtomicBoolean(false)
    private val activeInstallProcess = AtomicReference<Process?>(null)
    private val activeInstallPgid = AtomicInteger(-1)
    private val hubTransitionCount = AtomicInteger(0)
    @Volatile
    private var assetsProvisioned = false
    private const val MIN_INSTALL_FREE_BYTES = 150L * 1024L * 1024L
    @Volatile
    private var cachedBridgeToken: String? = null
    @Volatile
    private var cachedHubListening: Boolean = false
    @Volatile
    private var cachedHubUrlValue: String? = null
    @Volatile
    private var cachedHubUrlPath: String? = null
    @Volatile
    private var cachedHubUrlMtime: Long = 0L
    private val HUB_URL_REGEX = Regex("https?://(?:localhost|127\\.0\\.0\\.1):4400/#t=[A-Za-z0-9._-]+")
    private val HUB_BASE_URL_REGEX = Regex("https?://(?:localhost|127\\.0\\.0\\.1):4400(?:/[^\\s\"'<>]*)?")
    private val OAUTH_URL_REGEX = Regex("https://accounts\\.google\\.com/[^\\s\"'<>]+")
    @Volatile
    var externalUrlHandlerActive: Boolean = false


    fun isBootstrapReady(): Boolean = File(BASH_BIN).exists()

    /**
     * Validates and normalizes a user-supplied custom/remote Hub URL (e.g. `192.168.1.10:4400`,
     * `http://localhost:8080`, `https://hub.example.com`). Returns null if blank or invalid.
     */
    fun normalizeCustomHubUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val hasScheme = trimmed.contains("://")
        if (!hasScheme && trimmed.contains(":") &&
            !Regex("^[A-Za-z0-9._\\-\\[\\]]+:\\d{1,5}(/.*)?$").matches(trimmed)
        ) {
            return null
        }
        val withScheme = if (hasScheme) trimmed else "http://$trimmed"
        val uri = runCatching { java.net.URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(java.util.Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.trim()?.lowercase(java.util.Locale.US) ?: return null
        if (host.isEmpty() || host.contains(" ")) return null
        if (uri.port != -1 && (uri.port < 1 || uri.port > 65535)) return null
        return withScheme
    }

    fun extractOrigin(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(java.util.Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(java.util.Locale.US) ?: return null
        val port = uri.port
        val defaultPort = if (scheme == "https") 443 else 80
        return if (port == -1 || port == defaultPort) {
            "$scheme://$host"
        } else {
            "$scheme://$host:$port"
        }
    }

    fun getCustomHubUrl(context: Context): String? {
        val raw = context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_HUB_URL, null)
        return normalizeCustomHubUrl(raw)
    }

    fun syncCustomHubOrigin(context: Context): String? {
        val url = getCustomHubUrl(context)
        activeCustomHubOrigin = extractOrigin(url)
        return url
    }

    fun setCustomHubUrl(context: Context, rawUrl: String?): String? {
        val normalized = normalizeCustomHubUrl(rawUrl)
        val editor = context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE).edit()
        if (normalized == null) {
            editor.remove(KEY_CUSTOM_HUB_URL)
        } else {
            editor.putString(KEY_CUSTOM_HUB_URL, normalized)
        }
        editor.apply()
        activeCustomHubOrigin = extractOrigin(normalized)
        return normalized
    }

    fun isCustomHubMode(context: Context): Boolean = getCustomHubUrl(context) != null

    fun isRemoteControlUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(java.util.Locale.US) ?: return false
        if (scheme != "https") return false
        val host = uri.host?.trim()?.lowercase(java.util.Locale.US)?.trimEnd('.') ?: return false
        if (host.isEmpty() || host.contains(" ")) return false
        return host == "antigravity.google.com" ||
            host.endsWith(".antigravity.google.com") ||
            host == "antigravity.google" ||
            host.endsWith(".antigravity.google")
    }

    fun isRemoteControlMode(context: Context): Boolean = isRemoteControlUrl(getCustomHubUrl(context))

    fun isCleartextRemoteHub(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(java.util.Locale.US) ?: return false
        if (scheme != "http") return false
        val host = uri.host?.trim()?.lowercase(java.util.Locale.US)?.trim('[', ']') ?: return false
        return host != "localhost" && host != "127.0.0.1" && host != "::1"
    }

    fun isGoogleAuthWebViewUrl(url: String?): Boolean {
        if (isRemoteControlUrl(url)) return true
        if (url.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(java.util.Locale.US) ?: return false
        if (scheme != "https") return false
        val host = uri.host?.trim()?.lowercase(java.util.Locale.US)?.trimEnd('.') ?: return false
        if (host.isEmpty() || host.contains(" ")) return false
        return host in GOOGLE_AUTH_WEBVIEW_HOSTS
    }

    fun getAllowedHubOrigins(context: Context): Set<String> {
        val origins = LinkedHashSet<String>()
        origins.add("http://localhost:$HUB_PORT")
        origins.add("http://127.0.0.1:$HUB_PORT")
        extractOrigin(getCustomHubUrl(context))?.let { origins.add(it) }
        return origins
    }

    fun isExposeHubLanEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .getBoolean(KEY_EXPOSE_HUB_LAN, false)

    fun setExposeHubLanEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_EXPOSE_HUB_LAN, enabled)
            .apply()
    }

    fun hasHubAuthToken(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
        val fragment = uri.rawFragment ?: return false
        return fragment.split('&').any { part ->
            val idx = part.indexOf('=')
            idx > 0 && part.substring(0, idx) == "t" && part.substring(idx + 1).isNotBlank()
        }
    }

    private const val REMOTE_PROBE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    @JvmStatic
    fun buildWebViewUserAgent(baseUa: String, useBrowserUa: Boolean): String {
        if (!useBrowserUa) return baseUa
        return baseUa.replace("; wv)", ")").replace("Version/4.0 ", "")
    }

    suspend fun probeHubEndpoint(url: String, timeoutMs: Int = 2500): HubProbeResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        val baseReachable = try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", REMOTE_PROBE_USER_AGENT)
            }
            conn.responseCode in 100..599
        } catch (_: javax.net.ssl.SSLException) {
            // A self-signed or custom-CA HTTPS endpoint is reachable over TCP/TLS;
            // let WebView's onReceivedSslError dialog handle explicit user approval.
            !isRemoteControlUrl(url)
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
        if (!baseReachable) return@withContext HubProbeResult.UNREACHABLE

        if (isRemoteControlUrl(url)) return@withContext HubProbeResult.REACHABLE

        val origin = extractOrigin(url) ?: return@withContext HubProbeResult.REACHABLE
        var corsConn: HttpURLConnection? = null
        try {
            corsConn = (URL("$origin/exa.language_server_pb.LanguageServerService/Heartbeat")
                .openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                requestMethod = "OPTIONS"
                setRequestProperty("Origin", origin)
                setRequestProperty("User-Agent", REMOTE_PROBE_USER_AGENT)
            }
            val code = corsConn.responseCode
            val allowOrigin = corsConn.getHeaderField("Access-Control-Allow-Origin")
            val wwwAuth = corsConn.getHeaderField("WWW-Authenticate")
            if ((code == 401 || code == 403) && allowOrigin.isNullOrBlank() && wwwAuth.isNullOrBlank()) {
                return@withContext HubProbeResult.ORIGIN_BLOCKED
            }
        } catch (_: Exception) {
            // Non-fatal: fall back to base reachability if OPTIONS probe fails
        } finally {
            corsConn?.disconnect()
        }
        HubProbeResult.REACHABLE
    }

    suspend fun probeHubUrl(url: String, timeoutMs: Int = 2500): Boolean =
        probeHubEndpoint(url, timeoutMs) == HubProbeResult.REACHABLE

    fun isAgyInstalled(): Boolean = File(AGY_BIN).let { it.isFile && it.length() > 0 }

    @JvmStatic
    fun isInstallRunning(): Boolean = installInProgress.get()

    fun cancelInstall() {
        val pgid = activeInstallPgid.getAndSet(-1)
        if (pgid > 1) {
            runCatching { Os.kill(-pgid, 15) }
            runCatching { Os.kill(-pgid, 9) }
        }
        activeInstallProcess.getAndSet(null)?.stopIfRunning()
    }

    @JvmStatic
    fun isHubTransitionInProgress(): Boolean = hubTransitionCount.get() > 0

    @JvmStatic
    fun isHubListeningCached(): Boolean = cachedHubListening

    @JvmStatic
    fun setHubListeningCached(listening: Boolean) {
        cachedHubListening = listening
    }

    @JvmStatic
    fun isHubPortListening(): Boolean = isPortOpen(HUB_PORT).also { cachedHubListening = it }

    internal fun isHybridArm7Abi(supportedAbis: Array<String>): Boolean {
        val primary = supportedAbis.firstOrNull()?.lowercase(java.util.Locale.US) ?: return false
        return primary == "armeabi-v7a" || primary == "armv7l" || primary == "armv8l"
    }

    internal fun decodeAarch64ProbeBytes(): ByteArray {
        val hex = AARCH64_EXIT42_PROBE_HEX
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    internal fun isAarch64KernelCapable(): Boolean {
        val tmpDir = File("$PREFIX_DIR/tmp").apply { mkdirs() }
        val pid = runCatching { Os.getpid() }.getOrDefault(0)
        val probe = File(tmpDir, "agy_a64_probe_$pid")
        return try {
            probe.writeBytes(decodeAarch64ProbeBytes())
            probe.setExecutable(true, false)
            runCatching { Os.chmod(probe.absolutePath, 0b111101101) }
            val pb = ProcessBuilder(probe.absolutePath)
            pb.environment().remove("LD_PRELOAD")
            pb.environment().remove("LD_LIBRARY_PATH")
            pb.redirectErrorStream(true)
            val proc = pb.start()
            runCatching { proc.inputStream.readBytes() }
            proc.waitFor() == 42
        } catch (_: Exception) {
            false
        } finally {
            runCatching { probe.delete() }
        }
    }

    internal fun buildHybridAgyLauncherScript(): String = """
        #!/data/data/com.agy.os/files/usr/bin/sh
        # Native AArch64 launcher for Antigravity CLI (64-bit kernel / 32-bit ROM)
        PREFIX="${'$'}{PREFIX:-/data/data/com.agy.os/files/usr}"
        if [ "${'$'}{_AGY_CLEAN:-0}" != "1" ]; then
          unset LD_PRELOAD LD_LIBRARY_PATH
          export _AGY_CLEAN=1
          exec "${'$'}PREFIX/bin/sh" "${'$'}0" "${'$'}@"
        fi
        unset _AGY_CLEAN LD_PRELOAD LD_LIBRARY_PATH
        export GODEBUG=netdns=cgo
        if [ -f "${'$'}PREFIX/etc/tls/cert.pem" ]; then
          export SSL_CERT_FILE="${'$'}PREFIX/etc/tls/cert.pem"
        fi
        exec "${'$'}PREFIX/glibc/lib/ld-linux-aarch64.so.1" \
          --library-path "${'$'}PREFIX/glibc/lib" \
          "${'$'}PREFIX/bin/agy.va39" "${'$'}@"
    """.trimIndent() + "\n"

    internal fun patchGlibcPaths(glibcRoot: File): Int {
        if (!glibcRoot.isDirectory) return 0
        var count = 0
        glibcRoot.walkTopDown().forEach { f ->
            if (!f.isFile || isSymbolicLink(f)) return@forEach
            if (replaceSameLengthInFile(f, BYTES_COM_TERMUX, BYTES_COM_AGY_OS)) {
                count++
            }
        }
        return count
    }

    fun isDeviceAbiSupportedByAgy(): Boolean {
        val primary = Build.SUPPORTED_ABIS.firstOrNull()?.lowercase(java.util.Locale.US) ?: return true
        return primary == "arm64-v8a" || primary == "x86_64" || isHybridArm7Abi(Build.SUPPORTED_ABIS)
    }

    fun buildTermuxEnv(): Map<String, String> {
        val env = LinkedHashMap<String, String>()
        env["PREFIX"] = PREFIX_DIR
        env["HOME"] = HOME_DIR
        env["PATH"] = "$HOME_DIR/.local/bin:$PREFIX_DIR/bin:/system/bin:/system/xbin"
        env["TMPDIR"] = "$PREFIX_DIR/tmp"
        env["TERM"] = "xterm-256color"
        env["LANG"] = "en_US.UTF-8"
        env["AGY_ENABLE_HUB"] = "1"
        env["AGY_CLI_DISABLE_AUTO_UPDATE"] = "1"
        env["BROWSER"] = "$HOME_DIR/.local/bin/xdg-open"
        val termuxExec = File("$PREFIX_DIR/lib/libtermux-exec.so")
        if (termuxExec.isFile) {
            env["LD_PRELOAD"] = termuxExec.absolutePath
        }
        return env
    }

    fun getOrCreateBridgeToken(): String {
        cachedBridgeToken?.let { return it }
        synchronized(tokenLock) {
            cachedBridgeToken?.let { return it }
            val tokenFile = File(TOKEN_FILE)
            if (tokenFile.isFile) {
                val existing = runCatching { tokenFile.readText().trim() }.getOrNull()
                if (!existing.isNullOrEmpty() && existing.length >= 32) {
                    runCatching { Os.chmod(tokenFile.absolutePath, 0b110000000) } // 0600
                    cachedBridgeToken = existing
                    return existing
                }
            }
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            val token = bytes.joinToString("") { "%02x".format(it) }
            tokenFile.parentFile?.mkdirs()
            val tmpFile = File(tokenFile.parentFile, "${tokenFile.name}.tmp")
            tmpFile.writeText("")
            runCatching { Os.chmod(tmpFile.absolutePath, 0b110000000) } // 0600 before writing secret
            tmpFile.writeText(token)
            runCatching { Os.chmod(tmpFile.absolutePath, 0b110000000) }
            if (!tmpFile.renameTo(tokenFile)) {
                tokenFile.writeText(token)
                runCatching { Os.chmod(tokenFile.absolutePath, 0b110000000) }
                tmpFile.delete()
            }
            cachedBridgeToken = token
            return token
        }
    }

    fun provisionBridgeAssets(context: Context) {
        synchronized(provisionLock) {
            val bridgeDir = File(BRIDGE_DIR)
            if (!bridgeDir.exists()) bridgeDir.mkdirs()

            getOrCreateBridgeToken()

            val tmpDir = File("$PREFIX_DIR/tmp")
            if (!tmpDir.exists()) tmpDir.mkdirs()

            val storageDir = File("$HOME_DIR/storage")
            if (!storageDir.exists()) storageDir.mkdirs()
            val sharedLink = File(storageDir, "shared")
            val sharedLinkExists = runCatching { Os.lstat(sharedLink.absolutePath); true }.getOrDefault(false)
            if (!sharedLinkExists) {
                runCatching { Os.symlink("/storage/emulated/0", sharedLink.absolutePath) }
            }

            ensureDefaultPermissionPreset()

            val localBinDir = File("$HOME_DIR/.local/bin")
            if (!localBinDir.exists()) localBinDir.mkdirs()
            val xdgOut = File(localBinDir, "xdg-open")
            val xdgTmp = File(localBinDir, "xdg-open.tmp")
            runCatching {
                context.assets.open("agy_bridge/xdg-open").use { input ->
                    FileOutputStream(xdgTmp).use { output -> input.copyTo(output) }
                }
                xdgTmp.setReadable(true, false)
                xdgTmp.setExecutable(true, false)
                runCatching { Os.chmod(xdgTmp.absolutePath, 0b111101101) } // 0755
                if (!xdgTmp.renameTo(xdgOut)) {
                    xdgTmp.copyTo(xdgOut, overwrite = true)
                    xdgTmp.delete()
                    runCatching { Os.chmod(xdgOut.absolutePath, 0b111101101) }
                }
            }

            val assetFiles = listOf("start_hub.sh", "dpkg_wrap.sh")
            for (name in assetFiles) {
                val outFile = File(bridgeDir, name)
                val tmpFile = File(bridgeDir, "$name.tmp")
                context.assets.open("agy_bridge/$name").use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output)
                    }
                }
                tmpFile.setReadable(true, false)
                tmpFile.setExecutable(true, false)
                runCatching { Os.chmod(tmpFile.absolutePath, 0b111101101) } // 0755
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                    runCatching { Os.chmod(outFile.absolutePath, 0b111101101) }
                }
            }

            val patchSo = File(context.applicationInfo.nativeLibraryDir, "libagy_patch.so")
            val patchLink = File(bridgeDir, "agy_patch")
            if (patchSo.isFile) {
                runCatching {
                    val tmpLink = File(bridgeDir, "agy_patch.tmp")
                    runCatching { Os.remove(tmpLink.absolutePath) }
                    Os.symlink(patchSo.absolutePath, tmpLink.absolutePath)
                    if (!tmpLink.renameTo(patchLink)) {
                        runCatching { Os.remove(patchLink.absolutePath) }
                        Os.symlink(patchSo.absolutePath, patchLink.absolutePath)
                        runCatching { Os.remove(tmpLink.absolutePath) }
                    }
                }
                if (!patchLink.exists() || !patchLink.canExecute()) {
                    runCatching {
                        val tmpCopy = File(bridgeDir, "agy_patch.bin.tmp")
                        patchSo.copyTo(tmpCopy, overwrite = true)
                        tmpCopy.setReadable(true, false)
                        tmpCopy.setExecutable(true, false)
                        runCatching { Os.chmod(tmpCopy.absolutePath, 0b111101101) } // 0755
                        runCatching { Os.remove(patchLink.absolutePath) }
                        if (!tmpCopy.renameTo(patchLink)) {
                            tmpCopy.copyTo(patchLink, overwrite = true)
                            tmpCopy.delete()
                            runCatching { Os.chmod(patchLink.absolutePath, 0b111101101) }
                        }
                    }
                }
            }

            val aptConfDir = File("$PREFIX_DIR/etc/apt/apt.conf.d")
            if (File("$PREFIX_DIR/etc/apt").isDirectory) {
                aptConfDir.mkdirs()
                val dpkgWrap = File(bridgeDir, "dpkg_wrap.sh").absolutePath
                File(aptConfDir, "99agy-dpkg").writeText("Dir::Bin::dpkg \"$dpkgWrap\";\n")
            }

            val dpkgBin = File("$PREFIX_DIR/bin/dpkg")
            val dpkgReal = File("$PREFIX_DIR/bin/dpkg.real")
            val dpkgWrapFile = File(bridgeDir, "dpkg_wrap.sh")
            if (dpkgWrapFile.exists() && dpkgBin.exists()) {
                val target = runCatching { Os.readlink(dpkgBin.absolutePath) }.getOrNull()
                if (target != dpkgWrapFile.absolutePath) {
                    runCatching {
                        if (target == null) {
                            // Real binary (initial install or overwritten by `apt upgrade dpkg`)
                            if (dpkgReal.exists()) dpkgReal.delete()
                            if (dpkgBin.renameTo(dpkgReal)) {
                                try {
                                    Os.symlink(dpkgWrapFile.absolutePath, dpkgBin.absolutePath)
                                } catch (e: Exception) {
                                    runCatching { dpkgReal.renameTo(dpkgBin) }
                                    throw e
                                }
                            }
                        } else {
                            dpkgBin.delete()
                            Os.symlink(dpkgWrapFile.absolutePath, dpkgBin.absolutePath)
                        }
                    }
                }
            }
            assetsProvisioned = true
        }
    }

    fun isPortOpen(port: Int, timeoutMs: Int = 300): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }


    fun isHubHttpReady(timeoutMs: Int = 1000): Boolean {
        return try {
            val conn = URL("http://127.0.0.1:$HUB_PORT/").openConnection() as HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "GET"
            conn.instanceFollowRedirects = false
            val code = conn.responseCode
            conn.disconnect()
            val ready = code in 100..499
            cachedHubListening = ready
            ready
        } catch (_: Exception) {
            cachedHubListening = false
            false
        }
    }

    fun compareSemver(a: String, b: String): Int {
        val (pa, preA) = parseSemver(a)
        val (pb, preB) = parseSemver(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        if (preA == null && preB == null) return 0
        if (preA == null) return 1
        if (preB == null) return -1
        val partsA = preA.split(".")
        val partsB = preB.split(".")
        for (i in 0 until maxOf(partsA.size, partsB.size)) {
            if (i >= partsA.size) return -1
            if (i >= partsB.size) return 1
            val sa = partsA[i]
            val sb = partsB[i]
            val na = sa.toIntOrNull()
            val nb = sb.toIntOrNull()
            val cmp = when {
                na != null && nb != null -> na.compareTo(nb)
                na != null -> -1
                nb != null -> 1
                else -> sa.compareTo(sb)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    private fun parseSemver(ver: String): Pair<List<Int>, String?> {
        val cleaned = ver.trim().removePrefix("v").removePrefix("V").substringBefore("+")
        if (cleaned.isBlank()) return emptyList<Int>() to null
        val dashIdx = cleaned.indexOf('-')
        val core = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val pre = if (dashIdx >= 0 && dashIdx + 1 < cleaned.length) cleaned.substring(dashIdx + 1) else null
        val nums = if (core.isBlank()) emptyList() else core.split(".").map { it.toIntOrNull() ?: 0 }
        return nums to pre
    }

    fun isNewerVersion(candidateTag: String, currentTag: String): Boolean {
        if (candidateTag.isBlank()) return false
        return compareSemver(candidateTag, currentTag) > 0
    }

    fun ensureDefaultPermissionPreset(homeDir: File = File(HOME_DIR)): Boolean {
        return runCatching {
            val configDir = File(homeDir, ".gemini/config")
            if (!configDir.exists()) configDir.mkdirs()
            val configFile = File(configDir, "config.json")
            // Stable 1.2.0 fix: seed the Turbo preset ONLY on a true fresh
            // install (no config file exists yet). An existing config means
            // this is an upgrade / already-provisioned install; a user who
            // never chose a preset must not have one silently imposed.
            if (configFile.isFile) {
                return@runCatching false
            }
            val root = if (configFile.isFile) {
                val raw = configFile.readText(Charsets.UTF_8).trim()
                if (raw.isEmpty()) JSONObject() else JSONObject(raw)
            } else {
                JSONObject()
            }
            val existingSettings = root.optJSONObject("userSettings")
            if (existingSettings != null) {
                val existingPreset = existingSettings.optString("permissionPreset", "").trim()
                val hasPreset = existingPreset.isNotEmpty() && existingPreset != "AGENT_PERMISSION_PRESET_UNSPECIFIED"
                val hasAutoExec = existingSettings.optString("autoExecutionPolicy", "").trim().isNotEmpty()
                val hasMigrated = existingSettings.optBoolean("permissionGrantsV2Migrated", false)
                if (hasPreset || hasAutoExec || hasMigrated) {
                    return@runCatching false
                }
            }
            val userSettings = existingSettings ?: JSONObject()
            userSettings.put("permissionPreset", "AGENT_PERMISSION_PRESET_TURBO")
            if (!userSettings.has("autoExecutionPolicy")) {
                userSettings.put("autoExecutionPolicy", "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER")
            }
            if (!userSettings.has("browserJsExecutionPolicy")) {
                userSettings.put("browserJsExecutionPolicy", "BROWSER_JS_EXECUTION_POLICY_TURBO")
            }
            if (!userSettings.has("nonWorkspaceFileAccessPolicy")) {
                userSettings.put("nonWorkspaceFileAccessPolicy", "AGENT_SETTING_POLICY_ALLOW")
            }
            if (!userSettings.has("enableTerminalSandbox")) {
                userSettings.put("enableTerminalSandbox", false)
            }
            userSettings.put("permissionGrantsV2Migrated", true)
            root.put("userSettings", userSettings)

            val tmpFile = File(configDir, "${configFile.name}.tmp")
            tmpFile.writeText(root.toString(2) + "\n", Charsets.UTF_8)
            runCatching { Os.chmod(tmpFile.absolutePath, 0b110000000) } // 0600
            if (!tmpFile.renameTo(configFile)) {
                configFile.writeText(root.toString(2) + "\n", Charsets.UTF_8)
                runCatching { Os.chmod(configFile.absolutePath, 0b110000000) }
                tmpFile.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun formatReleaseNotes(body: String?, maxChars: Int = 1200): String {
        val cleaned = body.orEmpty()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        if (cleaned.length <= maxChars) return cleaned
        return cleaned.take(maxChars.coerceAtLeast(1)).trimEnd() + "…"
    }

    private fun parseReleaseJson(json: JSONObject): UpdateReleaseInfo {
        val tag = json.optString("tag_name", "").trim()
        val htmlUrl = json.optString("html_url", "https://github.com/MasterPieceZez/antigravity-android/releases")
        val releaseName = json.optString("name", "").trim()
        val releaseBody = json.optString("body", "").trim()
        val primaryAbi = safeSupportedAbis().firstOrNull() ?: "arm64-v8a"
        var universalLiteUrl: String? = null
        var universalLiteName: String? = null
        var abiLiteUrl: String? = null
        var abiLiteName: String? = null
        var abiStandaloneUrl: String? = null
        var abiStandaloneName: String? = null
        var universalStandaloneUrl: String? = null
        var universalStandaloneName: String? = null
        var checksumsUrl: String? = null
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name", "")
                val dlUrl = a.optString("browser_download_url", "").ifBlank { null } ?: continue
                if (name.equals("SHA256SUMS.txt", ignoreCase = true)) {
                    checksumsUrl = dlUrl
                    continue
                }
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val lower = name.lowercase()
                when {
                    lower.contains("universal") && lower.contains("lite") -> {
                        universalLiteUrl = dlUrl
                        universalLiteName = name
                    }
                    lower.contains(primaryAbi.lowercase()) && lower.contains("lite") -> {
                        abiLiteUrl = dlUrl
                        abiLiteName = name
                    }
                    lower.contains(primaryAbi.lowercase()) -> {
                        abiStandaloneUrl = dlUrl
                        abiStandaloneName = name
                    }
                    lower.contains("universal") -> {
                        universalStandaloneUrl = dlUrl
                        universalStandaloneName = name
                    }
                }
            }
        }
        val bestLite = universalLiteUrl ?: abiLiteUrl
        val bestApk = bestLite ?: abiStandaloneUrl ?: universalStandaloneUrl
        val bestName = when (bestApk) {
            universalLiteUrl -> universalLiteName
            abiLiteUrl -> abiLiteName
            abiStandaloneUrl -> abiStandaloneName
            universalStandaloneUrl -> universalStandaloneName
            else -> null
        }
        return UpdateReleaseInfo(
            tagName = tag,
            releaseUrl = htmlUrl,
            downloadApkUrl = bestApk,
            isLiteApk = bestLite != null,
            apkFileName = bestName,
            checksumsUrl = checksumsUrl,
            releaseName = releaseName,
            releaseBody = releaseBody
        )
    }

    fun isBetaUpdateChannelEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .getBoolean(KEY_BETA_UPDATE_CHANNEL, false)
    }

    fun setBetaUpdateChannelEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BETA_UPDATE_CHANNEL, enabled)
            .apply()
    }

    internal fun selectBestReleaseFromArray(
        releasesArray: JSONArray,
        includePrereleases: Boolean
    ): UpdateReleaseInfo? {
        var best: UpdateReleaseInfo? = null
        for (i in 0 until releasesArray.length()) {
            val obj = releasesArray.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            if (!includePrereleases && obj.optBoolean("prerelease", false)) continue
            val candidate = parseReleaseJson(obj)
            if (candidate.tagName.isBlank()) continue
            if (best == null || compareSemver(candidate.tagName, best.tagName) > 0) {
                best = candidate
            }
        }
        return best
    }

    suspend fun checkLatestRelease(
        context: Context? = null,
        includePrereleases: Boolean = context?.let { isBetaUpdateChannelEnabled(it) } ?: false
    ): Result<UpdateReleaseInfo> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val prefs = context?.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            val etagKey = if (includePrereleases) "release_beta_etag" else "release_etag"
            val cacheKey = if (includePrereleases) "release_beta_cached_json" else "release_cached_json"
            val endpoint = if (includePrereleases) {
                "https://api.github.com/repos/MasterPieceZez/antigravity-android/releases?per_page=10"
            } else {
                "https://api.github.com/repos/MasterPieceZez/antigravity-android/releases/latest"
            }
            val cachedEtag = prefs?.getString(etagKey, null)?.trim()
            val cachedJson = prefs?.getString(cacheKey, null)?.trim()
            conn = URL(endpoint).openConnection(AntigravityProxyManager.getJavaNetProxy(context)) as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 8000
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "AntigravityAndroid/${BuildConfig.VERSION_NAME}")
            if (!cachedEtag.isNullOrBlank() && !cachedJson.isNullOrBlank()) {
                conn.setRequestProperty("If-None-Match", cachedEtag)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && !cachedJson.isNullOrBlank()) {
                val cachedInfo = if (includePrereleases) {
                    selectBestReleaseFromArray(JSONArray(cachedJson), includePrereleases = true)
                } else {
                    parseReleaseJson(JSONObject(cachedJson))
                }
                if (cachedInfo != null) {
                    return@withContext Result.success(cachedInfo)
                }
            }
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code"))
            }
            val bodyText = conn.inputStream.bufferedReader().readText()
            val info = if (includePrereleases) {
                selectBestReleaseFromArray(JSONArray(bodyText), includePrereleases = true)
                    ?: return@withContext Result.failure(IllegalStateException("No matching release found"))
            } else {
                parseReleaseJson(JSONObject(bodyText))
            }
            if (prefs != null) {
                val newEtag = conn.getHeaderField("ETag")?.trim()
                prefs.edit().apply {
                    if (!newEtag.isNullOrBlank()) putString(etagKey, newEtag) else remove(etagKey)
                    putString(cacheKey, bodyText)
                }.apply()
            }
            Result.success(info)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun safeSupportedAbis(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            runCatching { Build.SUPPORTED_ABIS?.toList().orEmpty() }.getOrDefault(emptyList())
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(Build.CPU_ABI?.takeIf { it.isNotBlank() })
        }
    }

    fun buildDiagnosticsReport(context: Context, snapshot: ResourceSnapshot? = null): String {
        val customHub = getCustomHubUrl(context)
        val hubMode = when {
            customHub == null -> "local"
            isRemoteControlUrl(customHub) -> "google-remote-control"
            else -> "custom-remote (${extractOrigin(customHub) ?: "redacted"})"
        }
        val appRamMb = snapshot?.appPssMb
        val hubRssMb = snapshot?.hubRssMb
        val cliVer = snapshot?.cliVersion ?: "unknown"
        val abis = safeSupportedAbis().joinToString(", ").ifBlank { "unknown" }
        val lockMethod = AntigravityLockStore.getLockMethod(context).prefValue
        val relockSec = AntigravityLockStore.getRelockTimeoutSeconds(context)
        val recentsPrivacy = AntigravityLockStore.isRecentsPrivacyEnabled(context)
        val idleSleepMins = AntigravityBackgroundController.getIdleSleepMinutes(context)
        val betaChannel = isBetaUpdateChannelEnabled(context)
        val agyLog = readLogTail(65536).lineSequence().toList().takeLast(120).joinToString("\n")
        val installLog = readInstallLogTail(16384).lineSequence().toList().takeLast(40).joinToString("\n")

        val raw = buildString {
            appendLine("=== Antigravity for Android Diagnostics ===")
            appendLine("App Version: v${BuildConfig.VERSION_NAME} (code=${BuildConfig.VERSION_CODE}, lite=${BuildConfig.AGY_LITE_UPDATE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("ABIs: $abis")
            appendLine("Hub Mode: $hubMode")
            appendLine("Hub Port Open: ${isPortOpen(HUB_PORT, 150)} • CLI Installed: ${isAgyInstalled()} • CLI Version: $cliVer")
            appendLine(
                "App PSS: ${appRamMb?.let { "${it} MB" } ?: "n/a"} • Hub RSS: ${hubRssMb?.let { "${it} MB" } ?: "n/a"} • " +
                    "Idle Sleep: ${idleSleepMins}m • App Lock: $lockMethod (${relockSec}s, recentsPrivacy=$recentsPrivacy) • Beta Channel: $betaChannel"
            )
            appendLine()
            appendLine("=== agy.log (last 120 lines) ===")
            appendLine(agyLog.ifBlank { "(empty)" })
            if (installLog.isNotBlank()) {
                appendLine()
                appendLine("=== install.log (last 40 lines) ===")
                appendLine(installLog)
            }
        }
        return AntigravityLogRedactor.redact(raw)
    }

    fun isAnnouncementApplicable(ann: PublicAnnouncement, currentVersion: String): Boolean {
        if (!ann.active || ann.id.isBlank() || ann.message.isBlank()) return false
        if (ann.minVersion.isNotBlank() && compareSemver(currentVersion, ann.minVersion) < 0) return false
        if (ann.maxVersion.isNotBlank() && compareSemver(currentVersion, ann.maxVersion) > 0) return false
        return true
    }

    private fun parseAnnouncementJson(json: JSONObject): PublicAnnouncement {
        val rawUrl = json.optString("url", "").trim()
        val safeUrl = if (rawUrl.startsWith("https://", ignoreCase = true)) rawUrl else ""
        return PublicAnnouncement(
            id = json.optString("id", "").trim(),
            title = json.optString("title", "").trim(),
            titleFa = json.optString("title_fa", "").trim(),
            message = json.optString("message", "").trim(),
            messageFa = json.optString("message_fa", "").trim(),
            minVersion = json.optString("min_version", "").trim(),
            maxVersion = json.optString("max_version", "").trim(),
            url = safeUrl,
            urgent = json.optBoolean("urgent", false),
            active = json.optBoolean("active", false)
        )
    }

    suspend fun checkPublicAnnouncement(context: Context? = null): Result<PublicAnnouncement?> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val prefs = context?.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            val cachedEtag = prefs?.getString("announcement_etag", null)?.trim()
            val cachedJson = prefs?.getString("announcement_cached_json", null)?.trim()
            conn = URL("https://raw.githubusercontent.com/MasterPieceZez/antigravity-android/main/announcement.json")
                .openConnection(AntigravityProxyManager.getJavaNetProxy(context)) as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 8000
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.setRequestProperty("User-Agent", "AntigravityAndroid/${BuildConfig.VERSION_NAME}")
            if (!cachedEtag.isNullOrBlank() && !cachedJson.isNullOrBlank()) {
                conn.setRequestProperty("If-None-Match", cachedEtag)
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_MODIFIED && !cachedJson.isNullOrBlank()) {
                val ann = parseAnnouncementJson(JSONObject(cachedJson))
                return@withContext Result.success(if (ann.active) ann else null)
            }
            if (code == 404) {
                return@withContext Result.success(null)
            }
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code"))
            }
            val bodyText = conn.inputStream.bufferedReader().readText()
            val ann = parseAnnouncementJson(JSONObject(bodyText))
            if (prefs != null) {
                val newEtag = conn.getHeaderField("ETag")?.trim()
                prefs.edit().apply {
                    if (!newEtag.isNullOrBlank()) putString("announcement_etag", newEtag) else remove("announcement_etag")
                    putString("announcement_cached_json", bodyText)
                }.apply()
            }
            Result.success(if (ann.active) ann else null)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun parseHubUrlFromText(text: String): String? {
        return HUB_URL_REGEX.findAll(text).lastOrNull()?.value
            ?.replace("127.0.0.1:4400", "localhost:4400")
    }

    fun readInstallLogTail(maxBytes: Int = 16384): String {
        val logFile = File(INSTALL_LOG)
        if (!logFile.isFile) return ""
        return try {
            RandomAccessFile(logFile, "r").use { raf ->
                val len = raf.length()
                val start = (len - maxBytes.toLong()).coerceAtLeast(0L)
                val toRead = (len - start).toInt()
                raf.seek(start)
                val buf = ByteArray(toRead)
                raf.readFully(buf)
                String(buf, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun readLogTail(maxBytes: Int = 65536): String {
        val logFile = File(AGY_LOG)
        if (!logFile.isFile) return ""
        return try {
            RandomAccessFile(logFile, "r").use { raf ->
                val len = raf.length()
                val start = (len - maxBytes.toLong()).coerceAtLeast(0L)
                val toRead = (len - start).toInt()
                raf.seek(start)
                val buf = ByteArray(toRead)
                raf.readFully(buf)
                String(buf, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun readLogHead(maxBytes: Int = 32768): String {
        val logFile = File(AGY_LOG)
        if (!logFile.isFile) return ""
        return try {
            RandomAccessFile(logFile, "r").use { raf ->
                val toRead = minOf(raf.length(), maxBytes.toLong()).toInt()
                val buf = ByteArray(toRead)
                raf.readFully(buf)
                String(buf, Charsets.UTF_8)
            }
        } catch (_: Exception) {
            ""
        }
    }

    fun parseHubUrlFromLog(): String? {
        val urlFile = File(HUB_URL_FILE)
        val urlPath = urlFile.absolutePath
        if (urlFile.isFile) {
            val mtime = urlFile.lastModified()
            val memUrl = cachedHubUrlValue
            if (memUrl != null && cachedHubUrlPath == urlPath && mtime > 0L && mtime == cachedHubUrlMtime) {
                return memUrl
            }
            val persisted = runCatching { urlFile.readText().trim() }.getOrNull()
            val valid = persisted?.let { parseHubUrlFromText(it) }
            if (valid != null) {
                cachedHubUrlValue = valid
                cachedHubUrlPath = urlPath
                cachedHubUrlMtime = mtime
                return valid
            }
        }
        val tail = readLogTail(65536)
        val fromTail = if (tail.isNotEmpty()) parseHubUrlFromText(tail) else null
        val resolved = fromTail ?: run {
            val head = readLogHead(32768)
            if (head.isNotEmpty()) parseHubUrlFromText(head) else null
        }
        if (resolved != null) {
            persistHubUrl(resolved)
        }
        return resolved
    }

    private fun persistHubUrl(url: String) {
        runCatching {
            val file = File(HUB_URL_FILE)
            file.parentFile?.mkdirs()
            file.writeText(url)
            Os.chmod(file.absolutePath, 0b110000000) // 0600
            cachedHubUrlValue = url
            cachedHubUrlPath = file.absolutePath
            cachedHubUrlMtime = file.lastModified()
        }
    }

    fun invalidateHubUrlCache() {
        cachedHubUrlValue = null
        cachedHubUrlPath = null
        cachedHubUrlMtime = 0L
    }

    fun consumePendingNotification(): PendingNotification? {
        val file = File(NOTIFY_FILE)
        if (!file.isFile) return null
        return try {
            val raw = file.readText()
            file.delete()
            val json = JSONObject(raw)
            PendingNotification(
                title = json.optString("title", "Antigravity").ifBlank { "Antigravity" },
                body = json.optString("body", "Agent task finished").ifBlank { "Agent task finished" }
            )
        } catch (_: Exception) {
            runCatching { file.delete() }
            null
        }
    }

    suspend fun startHubAndBridge(
        context: Context,
        forceProvision: Boolean = false,
        forceRestart: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (!isBootstrapReady()) return@withContext
        hubTransitionCount.incrementAndGet()
        try {
            startMutex.withLock {
                if (forceProvision || !assetsProvisioned || !File("$BRIDGE_DIR/start_hub.sh").isFile) {
                    provisionBridgeAssets(context)
                }
                // Already-provisioned installs intentionally do NOT re-seed
                // the permission preset here (see ensureDefaultPermissionPreset:
                // fresh installs only).
                val pb = ProcessBuilder(BASH_BIN, "$BRIDGE_DIR/start_hub.sh")
                pb.directory(File(HOME_DIR))
                pb.environment().putAll(buildTermuxEnv())
                AntigravityProxyManager.applyHubEnvOverrides(context, pb.environment())
                if (isExposeHubLanEnabled(context)) {
                    pb.environment()["ANTIGRAVITY_CDE"] = "true"
                }
                if (forceRestart) {
                    pb.environment()["AGY_FORCE_RESTART"] = "1"
                }
                pb.redirectErrorStream(true)
                runCatching {
                    val proc = pb.start()
                    proc.outputStream.close()
                    proc.inputStream.bufferedReader().use { it.readText() }
                    proc.waitFor()
                }
            }
        } finally {
            hubTransitionCount.decrementAndGet()
            AntigravityBackgroundController.wakeMonitor()
        }
    }

    suspend fun getHealth(): AntigravityHealth = withContext(Dispatchers.IO) {
        val engineReady = isBootstrapReady()
        val bridgeReady = isPortOpen(BRIDGE_PORT)
        if (bridgeReady) {
            val remote = fetchBridgeHealth()
            if (remote != null) return@withContext remote.copy(engineReady = engineReady)
        }
        val agyInstalled = isAgyInstalled()
        val hubUrl = parseHubUrlFromLog()
        val hubReady = hubUrl != null && isPortOpen(HUB_PORT)
        AntigravityHealth(
            engineReady = engineReady,
            bridgeReady = bridgeReady,
            agyInstalled = agyInstalled,
            hubReady = hubReady,
            hubUrl = hubUrl,
            autoUpdateDisabled = true
        )
    }

    private fun fetchBridgeHealth(): AntigravityHealth? {
        var conn: HttpURLConnection? = null
        return try {
            val token = getOrCreateBridgeToken()
            conn = URL("http://127.0.0.1:$BRIDGE_PORT/health").openConnection() as HttpURLConnection
            conn.connectTimeout = 800
            conn.readTimeout = 1000
            conn.requestMethod = "GET"
            conn.setRequestProperty("X-Bridge-Token", token)
            if (conn.responseCode == 200) {
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val rawUrl = if (json.isNull("hub_url")) null else json.optString("hub_url", "").ifBlank { null }
                AntigravityHealth(
                    engineReady = true,
                    bridgeReady = json.optBoolean("bridge", true),
                    agyInstalled = json.optBoolean("agy_installed", isAgyInstalled()),
                    hubReady = json.optBoolean("hub_ready", false),
                    hubUrl = rawUrl,
                    autoUpdateDisabled = json.optBoolean("auto_update_disabled", true)
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun parseAnyHubUrlFromLog(): String? {
        val tail = readLogTail(65536)
        val fromTail = if (tail.isNotEmpty()) HUB_BASE_URL_REGEX.findAll(tail).lastOrNull()?.value else null
        val resolved = fromTail ?: run {
            val head = readLogHead(32768)
            if (head.isNotEmpty()) HUB_BASE_URL_REGEX.findAll(head).lastOrNull()?.value else null
        }
        return resolved?.replace("127.0.0.1:4400", "localhost:4400")
    }

    fun consumePendingOpenUrl(): String? {
        val file = File(PENDING_OPEN_URL_FILE)
        if (!file.isFile) return null
        return try {
            val raw = file.readText().trim()
            file.delete()
            if (raw.startsWith("http://") || raw.startsWith("https://")) raw else null
        } catch (_: Exception) {
            runCatching { file.delete() }
            null
        }
    }

    fun parseOAuthUrlFromLog(): String? {
        val tail = readLogTail(32768)
        if (tail.isEmpty()) return null
        return OAUTH_URL_REGEX.findAll(tail).lastOrNull()?.value
    }

    suspend fun pollForHubUrl(
        timeoutMs: Long = 20000L,
        onExternalUrl: ((String) -> Unit)? = null
    ): String? = withContext(Dispatchers.IO) {
        var deadline = System.currentTimeMillis() + timeoutMs
        var httpReadyWithoutTokenSince = 0L
        var lastOpenedOAuthUrl: String? = null
        val initialLogOAuth = parseOAuthUrlFromLog()
        if (onExternalUrl != null) externalUrlHandlerActive = true
        try {
            while (System.currentTimeMillis() < deadline) {
                if (onExternalUrl != null) {
                    val pendingUrl = consumePendingOpenUrl()
                    val logOAuth = if (pendingUrl == null) parseOAuthUrlFromLog()?.takeIf { it != initialLogOAuth } else null
                    val oauthUrl = pendingUrl ?: logOAuth
                    if (oauthUrl != null && oauthUrl != lastOpenedOAuthUrl && !AntigravityFileHelper.isTrustedHubUri(oauthUrl)) {
                        lastOpenedOAuthUrl = oauthUrl
                        // Give user up to 3 minutes to complete Google OAuth in Chrome
                        deadline = maxOf(deadline, System.currentTimeMillis() + 180_000L)
                        runCatching { onExternalUrl(oauthUrl) }
                    }
                }
                val url = parseHubUrlFromLog()
                val httpReady = isHubHttpReady()
                if (url != null && httpReady) {
                    return@withContext url
                }
                if (httpReady) {
                    val now = System.currentTimeMillis()
                    if (httpReadyWithoutTokenSince == 0L) {
                        httpReadyWithoutTokenSince = now
                    } else if (now - httpReadyWithoutTokenSince >= 4000L) {
                        return@withContext parseAnyHubUrlFromLog() ?: "http://localhost:$HUB_PORT/"
                    }
                } else {
                    httpReadyWithoutTokenSince = 0L
                }
                delay(150L)
            }
            val fallback = parseHubUrlFromLog()
            if (fallback != null && isHubHttpReady()) {
                fallback
            } else if (isHubHttpReady()) {
                parseAnyHubUrlFromLog() ?: "http://localhost:$HUB_PORT/"
            } else {
                null
            }
        } finally {
            if (onExternalUrl != null) externalUrlHandlerActive = false
        }
    }

    suspend fun restartHub(
        context: Context,
        skipStop: Boolean = false,
        onExternalUrl: ((String) -> Unit)? = null
    ): String? = withContext(Dispatchers.IO) {
        hubTransitionCount.incrementAndGet()
        try {
            restartMutex.withLock {
                if (!skipStop || isPortOpen(HUB_PORT, 50) || isHubProcessAlive()) {
                    stopBackgroundProcessesSuspend()
                }
                if (isPortOpen(HUB_PORT, 50) || isHubProcessAlive()) {
                    delay(200L)
                }
                runCatching { File(HUB_URL_FILE).delete() }
                runCatching { File(PENDING_OPEN_URL_FILE).delete() }
                File(AGY_LOG).apply {
                    parentFile?.mkdirs()
                    writeText("")
                }
                startHubAndBridge(context, forceProvision = false, forceRestart = true)
                pollForHubUrl(35000L, onExternalUrl = onExternalUrl)
            }
        } finally {
            hubTransitionCount.decrementAndGet()
            AntigravityBackgroundController.wakeMonitor()
        }
    }


    fun hasInternetConnection(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        @Suppress("DEPRECATION")
        return cm.activeNetworkInfo?.isConnected == true
    }

    fun isNetworkErrorOutput(output: String?): Boolean {
        if (output.isNullOrBlank()) return false
        val lower = output.lowercase()
        return lower.contains("could not resolve host") ||
            lower.contains("temporary failure in name resolution") ||
            lower.contains("name or service not known") ||
            lower.contains("failed to connect") ||
            lower.contains("network is unreachable") ||
            lower.contains("no route to host") ||
            lower.contains("connection timed out") ||
            lower.contains("operation timed out") ||
            lower.contains("connection reset by peer") ||
            lower.contains("ssl connect error") ||
            lower.contains("curl: (6)") ||
            lower.contains("curl: (7)") ||
            lower.contains("curl: (28)") ||
            lower.contains("curl: (35)") ||
            lower.contains("curl: (56)") ||
            lower.contains("could not fetch") ||
            lower.contains("unable to fetch some archives") ||
            lower.contains("failed to fetch")
    }

    suspend fun installAntigravityCli(
        context: Context,
        onStatus: (percent: Int, message: String) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!installInProgress.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("Installation is already in progress"))
        }
        try {
            if (!isBootstrapReady()) {
                return@withContext Result.failure(IllegalStateException("Embedded Linux bootstrap is not ready"))
            }
            if (!isDeviceAbiSupportedByAgy()) {
                val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
                return@withContext Result.failure(
                    IllegalStateException("Unsupported device ABI ($abi). Google Antigravity CLI requires a 64-bit arm64-v8a or x86_64 Android device.")
                )
            }
            initPaths(context)
            if (!hasInternetConnection(context)) {
                return@withContext Result.failure(
                    IllegalStateException("No internet connection. Please connect to Wi-Fi or mobile data and try again.")
                )
            }
            val hybridArm7 = isHybridArm7Abi(Build.SUPPORTED_ABIS)
            if (hybridArm7 && !isAarch64KernelCapable()) {
                val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "armeabi-v7a"
                return@withContext Result.failure(
                    IllegalStateException(
                        "Unsupported device ($abi with a 32-bit kernel). This experimental arm7 build requires a 64-bit AArch64 kernel running a 32-bit ROM (e.g. Galaxy A13 / Helio G80)."
                    )
                )
            }
            val minFreeBytes = if (hybridArm7) MIN_HYBRID_INSTALL_FREE_BYTES else MIN_INSTALL_FREE_BYTES
            val availBytes = runCatching { StatFs(FILES_DIR).availableBytes }.getOrDefault(Long.MAX_VALUE)
            if (availBytes < minFreeBytes) {
                val availMb = availBytes / (1024.0 * 1024.0)
                val reqMb = minFreeBytes / (1024L * 1024L)
                return@withContext Result.failure(
                    IllegalStateException(String.format(java.util.Locale.US, "Not enough free internal storage (%.0f MB free, need >= %d MB)", availMb, reqMb))
                )
            }
            provisionBridgeAssets(context)
            val script = if (hybridArm7) {
                val needGlibc = !File(GLIBC_LOADER).isFile || !File(GLIBC_PATCH_MARKER).isFile
                if (needGlibc) {
                    onStatus(8, "Installing 64-bit glibc runtime (arm7 hybrid)...")
                    val glibcScript = """
                        set -e
                        export DEBIAN_FRONTEND=noninteractive
                        export APT_LISTCHANGES_FRONTEND=none
                        WORK="${'$'}TMPDIR/agy_glibc_setup"
                        rm -rf "${'$'}WORK"
                        mkdir -p "${'$'}WORK/ext" "${'$'}PREFIX/glibc"
                        trap 'rm -rf "${'$'}WORK"' EXIT
                        if ! command -v curl >/dev/null 2>&1 || ! command -v dpkg-deb >/dev/null 2>&1 || ! command -v sha256sum >/dev/null 2>&1 || [ ! -s "${'$'}PREFIX/etc/tls/cert.pem" ] || [ ! -r "${'$'}PREFIX/etc/resolv.conf" ]; then
                            dpkg --configure -a >/dev/null 2>&1 || true
                            apt-get update -y
                            apt-get install -y -o Dpkg::Options::="--force-confdef" -o Dpkg::Options::="--force-confold" curl dpkg coreutils xz-utils tar ca-certificates resolv-conf
                        fi
                        curl -fsSL --proto '=https' --tlsv1.2 --connect-timeout 15 --max-time 180 --retry 3 -o "${'$'}WORK/glibc.deb" "$TERMUX_GLIBC_DEB_URL"
                        echo "$TERMUX_GLIBC_DEB_SHA256  ${'$'}WORK/glibc.deb" | sha256sum -c -
                        dpkg-deb -x "${'$'}WORK/glibc.deb" "${'$'}WORK/ext"
                        rm -rf "${'$'}PREFIX/glibc"
                        mv "${'$'}WORK/ext/data/data/com.termux/files/usr/glibc" "${'$'}PREFIX/glibc"
                        rm -rf "${'$'}PREFIX/glibc/include" "${'$'}PREFIX/glibc/share/i18n" "${'$'}PREFIX/glibc/share/locale"
                        mkdir -p "${'$'}PREFIX/glibc/etc"
                        ln -sf "${'$'}PREFIX/etc/resolv.conf" "${'$'}PREFIX/glibc/etc/resolv.conf"
                        printf "hosts: files dns\n" > "${'$'}PREFIX/glibc/etc/nsswitch.conf"
                        printf "order hosts,bind\n" > "${'$'}PREFIX/glibc/etc/host.conf"
                        printf "127.0.0.1 localhost\n::1 localhost ip6-localhost\n" > "${'$'}PREFIX/glibc/etc/hosts"
                        chmod 0755 "${'$'}PREFIX/glibc/lib/ld-linux-aarch64.so.1"
                    """.trimIndent()
                    val gpb = ProcessBuilder(BASH_BIN, "-c", glibcScript).apply {
                        directory(File(HOME_DIR))
                        environment().putAll(buildTermuxEnv())
                        AntigravityProxyManager.applyDownloadsEnvOverrides(context, environment())
                        redirectErrorStream(true)
                    }
                    val gProc = gpb.start()
                    activeInstallProcess.set(gProc)
                    gProc.outputStream.close()
                    val gTail = gProc.inputStream.bufferedReader().readLines().takeLast(6).joinToString(" | ").take(240)
                    val gCode = gProc.waitFor()
                    if (gCode != 0 || !File(GLIBC_LOADER).isFile) {
                        return@withContext Result.failure(
                            IllegalStateException("Failed to install 64-bit glibc runtime (exit $gCode): $gTail")
                        )
                    }
                    onStatus(14, "Configuring glibc paths for com.agy.os...")
                    patchGlibcPaths(File(GLIBC_DIR))
                    runCatching { File(GLIBC_PATCH_MARKER).writeText("2.44\n") }
                }
                onStatus(15, "Downloading Antigravity CLI (VA39 arm7 hybrid)...")
                val launcher = buildHybridAgyLauncherScript()
                """
                set -e
                INSTALL_LOG="${'$'}HOME/.agy_bridge/install.log"
                WORK="${'$'}TMPDIR/agy_arm7_upd"
                CURL_WRAP_DIR="${'$'}TMPDIR/agy_curl_wrap"
                mkdir -p "${'$'}HOME/.agy_bridge" "${'$'}HOME/.local/bin" "${'$'}PREFIX/bin" "${'$'}WORK"
                trap 'rm -rf "${'$'}WORK" "${'$'}CURL_WRAP_DIR"' EXIT
                REAL_CURL=$(command -v curl || true)
                if [ -n "${'$'}REAL_CURL" ]; then
                    mkdir -p "${'$'}CURL_WRAP_DIR"
                    cat > "${'$'}CURL_WRAP_DIR/curl" <<'CEOF'
#!$PREFIX_DIR/bin/bash
HAS_OUT=0
ARGS=()
for a in "${'$'}@"; do
    case "${'$'}a" in
        -o|-O|--output|--output=*) HAS_OUT=1 ;;
    esac
done
if [ "${'$'}HAS_OUT" -eq 1 ]; then
    for a in "${'$'}@"; do
        case "${'$'}a" in
            -s|--silent|-#|--progress-bar) ;;
            -fsSL|-fSLs|-sSL|-sL) ARGS+=("-fL") ;;
            *) ARGS+=("${'$'}a") ;;
        esac
    done
    exec "$PREFIX_DIR/bin/curl" --progress-meter "${'$'}{ARGS[@]}"
else
    exec "$PREFIX_DIR/bin/curl" "${'$'}@"
fi
CEOF
                    chmod 0755 "${'$'}CURL_WRAP_DIR/curl"
                    export PATH="${'$'}CURL_WRAP_DIR:${'$'}PATH"
                fi
                curl -fL --proto '=https' --tlsv1.2 --connect-timeout 15 --max-time 600 --retry 3 -o "${'$'}WORK/pkg.tar.gz" "$WALLENTX_AGY_RELEASE_URL"
                tar -xzf "${'$'}WORK/pkg.tar.gz" -C "${'$'}WORK" agy.va39
                chmod 0755 "${'$'}WORK/agy.va39"
                if [ -f "${'$'}PREFIX/bin/agy.va39" ]; then
                    cp -f "${'$'}PREFIX/bin/agy.va39" "${'$'}PREFIX/bin/agy.va39.bak"
                fi
                mv -f "${'$'}WORK/agy.va39" "${'$'}PREFIX/bin/agy.va39"
                cat > "${'$'}HOME/.local/bin/agy" <<'LEOF'
$launcher
LEOF
                chmod 0755 "${'$'}HOME/.local/bin/agy"
                ln -sf "${'$'}HOME/.local/bin/agy" "${'$'}PREFIX/bin/agy"
                set +e
                VER=$("${'$'}HOME/.local/bin/agy" --version 2>&1)
                VRC=$?
                set -e
                if [ "${'$'}VRC" -ne 0 ]; then
                    if [ -f "${'$'}PREFIX/bin/agy.va39.bak" ]; then
                        mv -f "${'$'}PREFIX/bin/agy.va39.bak" "${'$'}PREFIX/bin/agy.va39"
                    fi
                    if [ "${'$'}VRC" -eq 132 ]; then
                        echo "This CPU lacks ARMv8.1 LSE atomics required by Antigravity CLI (SIGILL)." >&2
                    else
                        echo "Hybrid agy --version verification failed (exit ${'$'}VRC): ${'$'}VER" >&2
                    fi
                    exit "${'$'}VRC"
                fi
                rm -f "${'$'}PREFIX/bin/agy.va39.bak"
                if command -v sha256sum >/dev/null 2>&1; then
                    BIN_HASH=$(sha256sum "${'$'}PREFIX/bin/agy.va39" | awk '{print $1}')
                    printf '[%s] agy.va39 sha256=%s ver=%s\n' "$(date -Iseconds 2>/dev/null || date)" "${'$'}BIN_HASH" "${'$'}VER" >> "${'$'}INSTALL_LOG"
                fi
                """.trimIndent()
            } else {
                onStatus(10, "Downloading Antigravity CLI installer...")
                """
                set -e
                export DEBIAN_FRONTEND=noninteractive
                export APT_LISTCHANGES_FRONTEND=none
                INSTALL_SH="${'$'}TMPDIR/agy_install.sh"
                INSTALL_LOG="${'$'}HOME/.agy_bridge/install.log"
                CURL_WRAP_DIR="${'$'}TMPDIR/agy_curl_wrap"
                mkdir -p "${'$'}HOME/.agy_bridge"
                trap 'rm -rf "${'$'}INSTALL_SH" "${'$'}CURL_WRAP_DIR"' EXIT
                fetch_installer() {
                    curl -fsSL --proto '=https' --tlsv1.2 --connect-timeout 15 --max-time "${'$'}1" --retry 3 --retry-all-errors -o "${'$'}INSTALL_SH" https://antigravity.google/cli/install.sh 2>/dev/null || \
                    curl -fsSL --proto '=https' --tlsv1.2 --connect-timeout 15 --max-time "${'$'}1" --retry 3 -o "${'$'}INSTALL_SH" https://antigravity.google/cli/install.sh
                }
                if ! command -v curl >/dev/null 2>&1 || ! fetch_installer 60; then
                    dpkg --configure -a >/dev/null 2>&1 || true
                    apt-get update -y
                    apt-get install -y -o Dpkg::Options::="--force-confdef" -o Dpkg::Options::="--force-confold" curl libcurl libngtcp2 libnghttp3 libnghttp2 libssh2 openssl zlib ca-certificates
                    fetch_installer 180
                fi
                if [ ! -s "${'$'}INSTALL_SH" ] || ! head -n 1 "${'$'}INSTALL_SH" | grep -q '^#!'; then
                    echo "Downloaded installer script failed basic sanity check" >&2
                    exit 1
                fi
                if command -v sha256sum >/dev/null 2>&1; then
                    SH_HASH=$(sha256sum "${'$'}INSTALL_SH" | awk '{print $1}')
                    printf '[%s] install.sh sha256=%s\n' "$(date -Iseconds 2>/dev/null || date)" "${'$'}SH_HASH" >> "${'$'}INSTALL_LOG"
                fi
                REAL_CURL=$(command -v curl || true)
                if [ -n "${'$'}REAL_CURL" ]; then
                    mkdir -p "${'$'}CURL_WRAP_DIR"
                    cat > "${'$'}CURL_WRAP_DIR/curl" <<EOF
#!${'$'}PREFIX/bin/bash
HAS_OUT=0
ARGS=()
for a in "\${'$'}@"; do
    case "\${'$'}a" in
        -o|-O|--output|--output=*) HAS_OUT=1 ;;
    esac
done
if [ "\${'$'}HAS_OUT" -eq 1 ]; then
    for a in "\${'$'}@"; do
        case "\${'$'}a" in
            -s|--silent|-#|--progress-bar) ;;
            -fsSL|-fSLs|-sSL|-sL) ARGS+=("-fL") ;;
            *) ARGS+=("\${'$'}a") ;;
        esac
    done
    exec "${'$'}REAL_CURL" --progress-meter "\${'$'}{ARGS[@]}"
else
    exec "${'$'}REAL_CURL" "\${'$'}@"
fi
EOF
                    chmod 0755 "${'$'}CURL_WRAP_DIR/curl"
                    export PATH="${'$'}CURL_WRAP_DIR:${'$'}PATH"
                fi
                bash "${'$'}INSTALL_SH"
                if [ -f "${'$'}HOME/.local/bin/agy" ] && command -v sha256sum >/dev/null 2>&1; then
                    BIN_HASH=$(sha256sum "${'$'}HOME/.local/bin/agy" | awk '{print $1}')
                    printf '[%s] agy sha256=%s\n' "$(date -Iseconds 2>/dev/null || date)" "${'$'}BIN_HASH" >> "${'$'}INSTALL_LOG"
                fi
                """.trimIndent()
            }
            val setsidBin = File("$PREFIX_DIR/bin/setsid")
            val wrappedScript = "echo \"__AGY_INSTALL_PID__=$$\"\n$script"
            val pb = if (setsidBin.isFile) {
                ProcessBuilder(setsidBin.absolutePath, BASH_BIN, "-c", wrappedScript)
            } else {
                ProcessBuilder(BASH_BIN, "-c", wrappedScript)
            }
            pb.directory(File(HOME_DIR))
            pb.environment().putAll(buildTermuxEnv())
            AntigravityProxyManager.applyDownloadsEnvOverrides(context, pb.environment())
            pb.redirectErrorStream(true)
            val proc = pb.start()
            activeInstallProcess.set(proc)
            proc.outputStream.close()
            var step = 15
            var lastProgressEmitMs = 0L
            var lastReportedPct = -1
            val recentLines = ArrayDeque<String>(12)
            val installLogFile = File(INSTALL_LOG).apply { parentFile?.mkdirs() }
            val logWriter = runCatching { installLogFile.bufferedWriter() }.getOrNull()
            try {
                val reader = proc.inputStream.bufferedReader()
                val lineBuf = StringBuilder()
                fun handleSegment(raw: String, isProgressCr: Boolean) {
                    val trimmed = raw.trim()
                    if (trimmed.isEmpty()) return
                    if (trimmed.startsWith("__AGY_INSTALL_PID__=")) {
                        trimmed.substringAfter("__AGY_INSTALL_PID__=").toIntOrNull()?.let { pid ->
                            if (setsidBin.isFile) activeInstallPgid.set(pid)
                        }
                        return
                    }
                    val curlProgress = parseCurlProgressLine(trimmed)
                    if (curlProgress != null) {
                        val (dlPct, speed) = curlProgress
                        val now = System.currentTimeMillis()
                        if (dlPct != lastReportedPct || now - lastProgressEmitMs >= 150L) {
                            lastReportedPct = dlPct
                            lastProgressEmitMs = now
                            val mappedStep = (15 + (dlPct * 75) / 100).coerceIn(15, 90)
                            step = mappedStep
                            val msg = if (speed.isNotEmpty()) {
                                "Downloading Antigravity CLI... $dlPct% ($speed)"
                            } else {
                                "Downloading Antigravity CLI... $dlPct%"
                            }
                            onStatus(mappedStep, msg)
                        }
                        return
                    }
                    if (!isProgressCr) {
                        runCatching {
                            logWriter?.write(raw)
                            logWriter?.newLine()
                        }
                        if (recentLines.size >= 10) recentLines.removeFirst()
                        recentLines.addLast(trimmed)
                        step = (step + 1).coerceAtMost(92)
                        onStatus(step, trimmed.take(90))
                    }
                }
                while (true) {
                    val ch = reader.read()
                    if (ch == -1) {
                        if (lineBuf.isNotEmpty()) {
                            handleSegment(lineBuf.toString(), isProgressCr = false)
                        }
                        break
                    }
                    if (ch == '\r'.code || ch == '\n'.code) {
                        if (lineBuf.isNotEmpty()) {
                            handleSegment(lineBuf.toString(), isProgressCr = (ch == '\r'.code))
                            lineBuf.setLength(0)
                        }
                    } else if (lineBuf.length < 1024) {
                        lineBuf.append(ch.toChar())
                    }
                }
            } finally {
                runCatching { logWriter?.flush() }
                runCatching { logWriter?.close() }
            }
            val code = proc.waitFor()
            if (code == 0 && isAgyInstalled()) {
                provisionBridgeAssets(context)
                if (isRegionBypassEnabled(context)) {
                    applyRegionEligibilityPatch(true)
                }
                onStatus(100, "Antigravity CLI installed!")
                Result.success(Unit)
            } else {
                val combinedTail = recentLines.joinToString("\n")
                if (!hasInternetConnection(context) || isNetworkErrorOutput(combinedTail)) {
                    Result.failure(
                        IllegalStateException("No internet connection (or unstable network). Please check your connection and try again.")
                    )
                } else {
                    val tailErr = recentLines.takeLast(4).joinToString(" | ").take(240)
                    val detail = if (tailErr.isNotBlank()) "Installer exited with code $code: $tailErr" else "Installer exited with code $code"
                    Result.failure(IllegalStateException(detail))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            val pgid = activeInstallPgid.getAndSet(-1)
            if (pgid > 1) {
                runCatching { Os.kill(-pgid, 15) }
                runCatching { Os.kill(-pgid, 9) }
            }
            activeInstallProcess.getAndSet(null)?.stopIfRunning()
            installInProgress.set(false)
        }
    }

    private fun isPidAntigravityHub(pid: Int): Boolean {
        val selfPid = runCatching { Os.getpid() }.getOrDefault(-1)
        if (pid <= 1 || pid == selfPid) return false
        val cmdline = runCatching {
            File("/proc/$pid/cmdline").readBytes().toString(Charsets.UTF_8).replace('\u0000', ' ')
        }.getOrNull().orEmpty()
        val exeTarget = runCatching { Os.readlink("/proc/$pid/exe") }.getOrNull().orEmpty()
        if (cmdline.contains("bridge_server.py")) return true
        if ((cmdline.contains("--hub") || cmdline.contains("hub-port=4400")) &&
            (cmdline.contains("agy") || exeTarget.endsWith("/agy") || exeTarget.contains("/.local/"))
        ) {
            return true
        }
        return exeTarget == AGY_BIN
    }

    private fun findMatchingHubPidsInProc(): List<Int> {
        val procDir = File("/proc")
        val entries = procDir.listFiles() ?: return emptyList()
        val matched = ArrayList<Int>()
        for (entry in entries) {
            val pid = entry.name.toIntOrNull() ?: continue
            if (isPidAntigravityHub(pid)) {
                matched.add(pid)
            }
        }
        return matched
    }

    private fun sendInitialStopSignals(): Pair<Int?, File> {
        cachedHubListening = false
        runCatching { File(HUB_URL_FILE).delete() }
        val pidFile = File(HUB_PID_FILE)
        val recordedPid = runCatching { pidFile.takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() }.getOrNull()
        runCatching { pidFile.delete() }
        if (recordedPid != null && isPidAntigravityHub(recordedPid)) {
            runCatching { Os.kill(-recordedPid, 15) } // SIGTERM process group
            runCatching { Os.kill(recordedPid, 15) } // SIGTERM
        }
        for (pid in findMatchingHubPidsInProc()) {
            runCatching { Os.kill(-pid, 15) }
            runCatching { Os.kill(pid, 15) }
        }
        val pkill = File("$PREFIX_DIR/bin/pkill")
        val env = buildTermuxEnv()
        if (pkill.isFile) {
            for (pattern in listOf("agy.*--hub", "hub-port=4400", "bridge_server.py")) {
                runCatching {
                    val pb = ProcessBuilder(pkill.absolutePath, "-f", pattern)
                    pb.environment().putAll(env)
                    pb.start().waitFor()
                }
            }
        }
        return recordedPid to pkill
    }

    private fun isHubProcessAlive(): Boolean = findMatchingHubPidsInProc().isNotEmpty()

    private fun forceKillHubIfListening(recordedPid: Int?, pkill: File) {
        if (isPortOpen(HUB_PORT, 100) || isHubProcessAlive()) {
            if (recordedPid != null && isPidAntigravityHub(recordedPid)) {
                runCatching { Os.kill(-recordedPid, 9) } // SIGKILL process group
                runCatching { Os.kill(recordedPid, 9) } // SIGKILL
            }
            for (pid in findMatchingHubPidsInProc()) {
                runCatching { Os.kill(-pid, 9) }
                runCatching { Os.kill(pid, 9) }
            }
            if (pkill.isFile) {
                val env = buildTermuxEnv()
                for (pattern in listOf("agy.*--hub", "hub-port=4400")) {
                    runCatching {
                        val pb = ProcessBuilder(pkill.absolutePath, "-9", "-f", pattern)
                        pb.environment().putAll(env)
                        pb.start().waitFor()
                    }
                }
            }
        }
        cachedHubListening = false
        invalidateHubUrlCache()
    }

    suspend fun stopBackgroundProcessesSuspend() = withContext(Dispatchers.IO) {
        val (recordedPid, pkill) = sendInitialStopSignals()
        val deadline = System.currentTimeMillis() + 900L
        while (System.currentTimeMillis() < deadline && (isPortOpen(HUB_PORT, 50) || isHubProcessAlive())) {
            delay(50L)
        }
        forceKillHubIfListening(recordedPid, pkill)
        val killDeadline = System.currentTimeMillis() + 800L
        while (System.currentTimeMillis() < killDeadline && (isPortOpen(HUB_PORT, 50) || isHubProcessAlive())) {
            delay(50L)
        }
        cachedHubListening = false
        invalidateHubUrlCache()
    }

    internal fun formatCurlSpeed(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "0" || trimmed == "--:--:--") return ""
        val suffix = trimmed.last()
        val numStr = if (suffix.isLetter()) trimmed.dropLast(1) else trimmed
        val value = numStr.toDoubleOrNull() ?: return ""
        if (value <= 0.0) return ""
        return when (suffix.lowercaseChar()) {
            'k' -> if (value >= 1000.0) {
                String.format(java.util.Locale.US, "%.1f MB/s", value / 1024.0)
            } else {
                String.format(java.util.Locale.US, "%.0f KB/s", value)
            }
            'm' -> String.format(java.util.Locale.US, "%.1f MB/s", value)
            'g' -> String.format(java.util.Locale.US, "%.2f GB/s", value)
            else -> when {
                value >= 1024.0 * 1024.0 -> String.format(java.util.Locale.US, "%.1f MB/s", value / (1024.0 * 1024.0))
                value >= 1024.0 -> String.format(java.util.Locale.US, "%.0f KB/s", value / 1024.0)
                else -> String.format(java.util.Locale.US, "%.0f B/s", value)
            }
        }
    }

    internal fun parseCurlProgressLine(line: String): Pair<Int, String>? {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 12) return null
        val pct = parts[0].toIntOrNull() ?: return null
        val recvPct = parts[2].toIntOrNull() ?: return null
        if (pct !in 0..100 || recvPct !in 0..100) return null
        if (!parts[9].contains(':')) return null
        val speed = formatCurlSpeed(parts[11]).ifEmpty { formatCurlSpeed(parts[6]) }
        return pct to speed
    }

    fun isRegionBypassEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .getBoolean(KEY_REGION_BYPASS, false)
    }

    fun setRegionBypassEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_ENGINE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REGION_BYPASS, enabled)
            .apply()
    }

    private fun isSymbolicLink(file: File): Boolean {
        return runCatching {
            OsConstants.S_ISLNK(Os.lstat(file.absolutePath).st_mode)
        }.getOrDefault(false)
    }

    private fun findRegionPatchTargets(): List<File> {
        val targets = LinkedHashMap<String, File>()
        for (candidate in listOf(File(AGY_BIN), File(AGY_VA39_BIN))) {
            if (candidate.isFile && candidate.length() > 4096L && !isSymbolicLink(candidate)) {
                val canon = runCatching { candidate.canonicalPath }.getOrDefault(candidate.absolutePath)
                targets.putIfAbsent(canon, candidate)
            }
        }
        for (base in listOf("$HOME_DIR/.local", "$HOME_DIR/.antigravity")) {
            val dir = File(base)
            if (!dir.isDirectory) continue
            dir.walkTopDown().maxDepth(5).forEach { f ->
                if (f.isFile && f.length() > 4096L && !isSymbolicLink(f) &&
                    (f.name == "agy" || f.name.startsWith("language_server"))
                ) {
                    val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
                    targets.putIfAbsent(canon, f)
                }
            }
        }
        return targets.values.toList()
    }

    private fun indexOfBytes(haystack: ByteArray, length: Int, needle: ByteArray, start: Int = 0): Int {
        val limit = length - needle.size
        var i = start
        while (i <= limit) {
            var match = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
            i++
        }
        return -1
    }

    private fun readFullChunk(input: java.io.InputStream, buf: ByteArray, offset: Int, maxLen: Int): Int {
        var total = 0
        while (total < maxLen) {
            val n = input.read(buf, offset + total, maxLen - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    internal fun replaceSameLengthInFile(file: File, from: ByteArray, to: ByteArray): Boolean {
        if (!file.isFile || from.size != to.size || from.isEmpty()) return false
        val chunkSize = 1024 * 1024
        val overlap = from.size - 1
        val buf = ByteArray(chunkSize + overlap)
        var found = false

        file.inputStream().use { input ->
            var carry = 0
            while (true) {
                val read = readFullChunk(input, buf, carry, chunkSize)
                if (read <= 0) break
                val total = carry + read
                if (indexOfBytes(buf, total, from) >= 0) {
                    found = true
                    break
                }
                if (read < chunkSize) break
                if (total >= overlap) {
                    System.arraycopy(buf, total - overlap, buf, 0, overlap)
                    carry = overlap
                } else {
                    carry = total
                }
            }
        }
        if (!found) return false

        val pid = runCatching { Os.getpid() }.getOrDefault(0)
        val tmp = File(file.parentFile, "${file.name}.agypatch.$pid.tmp")
        var patched = false
        try {
            val origMode = runCatching { Os.stat(file.absolutePath).st_mode and 0b111111111111 }.getOrDefault(0b111101101)
            file.inputStream().use { input ->
                tmp.outputStream().use { output ->
                    var carry = 0
                    while (true) {
                        val read = readFullChunk(input, buf, carry, chunkSize)
                        if (read <= 0) break
                        val total = carry + read
                        var pos = 0
                        while (pos <= total - from.size) {
                            val idx = indexOfBytes(buf, total, from, pos)
                            if (idx < 0) break
                            System.arraycopy(to, 0, buf, idx, to.size)
                            patched = true
                            pos = idx + to.size
                        }
                        val emitLen = if (read < chunkSize) total else (total - overlap).coerceAtLeast(0)
                        if (emitLen > 0) {
                            output.write(buf, 0, emitLen)
                        }
                        val rem = total - emitLen
                        if (rem > 0) {
                            System.arraycopy(buf, emitLen, buf, 0, rem)
                        }
                        carry = rem
                    }
                    if (carry > 0) {
                        output.write(buf, 0, carry)
                    }
                    output.flush()
                }
            }
            runCatching { Os.chmod(tmp.absolutePath, origMode) }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                return false
            }
            return patched
        } catch (_: Exception) {
            runCatching { tmp.delete() }
            return false
        }
    }

    suspend fun applyRegionEligibilityPatch(enable: Boolean): Boolean = withContext(Dispatchers.IO) {
        val from = if (enable) BYTES_INELIGIBLE else BYTES_INEXIGIBLE
        val to = if (enable) BYTES_INEXIGIBLE else BYTES_INELIGIBLE
        var anyPatched = false
        for (target in findRegionPatchTargets()) {
            if (replaceSameLengthInFile(target, from, to)) {
                anyPatched = true
            }
        }
        anyPatched
    }

    @JvmStatic
    fun stopBackgroundProcesses() {
        val (recordedPid, pkill) = sendInitialStopSignals()
        val deadline = System.currentTimeMillis() + 2500L
        while (System.currentTimeMillis() < deadline && (isPortOpen(HUB_PORT, 100) || isHubProcessAlive())) {
            Thread.sleep(100)
        }
        forceKillHubIfListening(recordedPid, pkill)
        val killDeadline = System.currentTimeMillis() + 1000L
        while (System.currentTimeMillis() < killDeadline && (isPortOpen(HUB_PORT, 100) || isHubProcessAlive())) {
            Thread.sleep(100)
        }
        cachedHubListening = false
        AntigravityBackgroundController.wakeMonitor()
    }
}
