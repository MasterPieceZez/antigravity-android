package com.termux.app

import android.content.Context
import android.net.Uri
import android.os.Build
import android.system.Os
import android.util.Base64
import androidx.core.content.ContextCompat
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.termux.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream

data class BulkImportResult(
    val addedCount: Int,
    val skippedInfoCount: Int,
    val detectedInfoBanner: String?,
    val firstAdded: ProxyProfile?
)

/**
 * Manages the optional in-app Xray-core local proxy (SOCKS5 127.0.0.1:20808, HTTP 127.0.0.1:20809),
 * encrypted V2Ray profile & multi-subscription storage, per-scope routing preferences,
 * anti-censorship options (TLS Fragment / Bypass IR), real-delay HTTP testing, live failover,
 * and WebView proxy override.
 * Runs entirely in-app without VpnService so it never conflicts with system VPN apps.
 */
object AntigravityProxyManager {

    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_ENABLED = "agy_proxy_enabled"
    private const val KEY_ACTIVE_PROFILE_ID = "agy_proxy_active_id"
    private const val KEY_PROFILES_ENC = "agy_proxy_profiles_enc"
    private const val KEY_SUBS_ENC = "agy_proxy_subs_enc"
    private const val KEY_SCOPE_HUB = "agy_proxy_scope_hub"
    private const val KEY_SCOPE_DOWNLOADS = "agy_proxy_scope_downloads"
    private const val KEY_SCOPE_WEBVIEW = "agy_proxy_scope_webview"
    private const val KEY_SCOPE_TERMINAL = "agy_proxy_scope_terminal"
    private const val KEY_LAST_SUB_URL = "agy_proxy_last_sub_url"
    private const val KEY_TLS_FRAGMENT = "agy_proxy_tls_fragment"
    private const val KEY_BYPASS_IRAN = "agy_proxy_bypass_iran"
    private const val KEY_BYPASS_LAN = "agy_proxy_bypass_lan"
    private const val KEY_AUTO_FAILOVER = "agy_proxy_auto_failover"
    private const val KEY_QUOTA_BANNER = "agy_proxy_quota_banner"

    private const val KEYSTORE_ALIAS = "antigravity_proxy_profiles_v1"
    private const val MAX_PROFILES = 80
    private const val MAX_SUBSCRIPTIONS = 12
    private const val MAX_SUBSCRIPTION_BYTES = 2 * 1024 * 1024
    private const val REAL_DELAY_BASE_PORT = 20900

    const val SOCKS_PORT = V2RayConfigBuilder.DEFAULT_SOCKS_PORT
    const val LATENCY_UNREACHABLE = -2L
    const val HTTP_PORT = V2RayConfigBuilder.DEFAULT_HTTP_PORT

    val PROXY_DIR: String = "${AntigravityEngine.HOME_DIR}/.agy_proxy"
    val XRAY_BIN: String = "$PROXY_DIR/xray"
    val CONFIG_FILE: String = "$PROXY_DIR/config.json"
    val XRAY_LOG: String = "$PROXY_DIR/xray.log"
    val PID_FILE: String = "$PROXY_DIR/xray.pid"
    val VERSION_FILE: String = "$PROXY_DIR/version"

    private val activeProcess = AtomicReference<Process?>(null)
    private val lifecycleMutex = Mutex()
    private val watchdogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchdogJob: Job? = null
    @Volatile
    private var failoverListener: ((ProxyProfile) -> Unit)? = null
    @Volatile
    private var cachedCipher: CredentialCipher? = null

    private fun getCipher(context: Context): CredentialCipher {
        cachedCipher?.let { return it }
        synchronized(this) {
            cachedCipher?.let { return it }
            val created = ResilientCredentialCipher(
                fallbackKeyDir = context.applicationContext.noBackupFilesDir,
                keyAlias = KEYSTORE_ALIAS
            )
            cachedCipher = created
            return created
        }
    }

    fun getLastSubscriptionUrl(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_SUB_URL, "")
            ?.trim()
            .orEmpty()

    fun setLastSubscriptionUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_SUB_URL, url.trim())
            .apply()
    }

    fun getQuotaBanner(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_QUOTA_BANNER, "")
            ?.trim()
            .orEmpty()

    fun setQuotaBanner(context: Context, banner: String?) {
        val clean = banner?.trim().orEmpty()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (clean.isEmpty()) remove(KEY_QUOTA_BANNER)
                else putString(KEY_QUOTA_BANNER, clean.take(180))
            }
            .apply()
    }

    fun getAdvancedOptions(context: Context): ProxyAdvancedOptions {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ProxyAdvancedOptions(
            tlsFragmentEnabled = prefs.getBoolean(KEY_TLS_FRAGMENT, false),
            bypassIranEnabled = prefs.getBoolean(KEY_BYPASS_IRAN, false),
            bypassLanEnabled = prefs.getBoolean(KEY_BYPASS_LAN, true)
        )
    }

    fun setAdvancedOptions(context: Context, options: ProxyAdvancedOptions) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TLS_FRAGMENT, options.tlsFragmentEnabled)
            .putBoolean(KEY_BYPASS_IRAN, options.bypassIranEnabled)
            .putBoolean(KEY_BYPASS_LAN, options.bypassLanEnabled)
            .apply()
    }

    fun isAutoFailoverEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_FAILOVER, true)

    fun setAutoFailoverEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_FAILOVER, enabled)
            .apply()
    }

    fun setFailoverListener(listener: ((ProxyProfile) -> Unit)?) {
        failoverListener = listener
    }

    fun startFailoverWatchdog(context: Context) {
        val appCtx = context.applicationContext
        if (watchdogJob?.isActive == true) return
        watchdogJob = watchdogScope.launch {
            var consecutiveFailures = 0
            while (isActive) {
                delay(45_000L)
                if (!isEnabled(appCtx) || !isAutoFailoverEnabled(appCtx) || !isRunning()) {
                    consecutiveFailures = 0
                    continue
                }
                val ping = testLatencyMs(timeoutMs = 5_000)
                if (ping.isSuccess) {
                    consecutiveFailures = 0
                    continue
                }
                consecutiveFailures++
                if (consecutiveFailures < 2) continue
                consecutiveFailures = 0
                val all = listProfiles(appCtx)
                val currentId = getActiveProfileId(appCtx)
                if (all.size <= 1) continue
                val fastest = testAllProfilesRealDelayAndPickFastest(appCtx, timeoutMs = 4_000, excludeId = currentId)
                    ?: continue
                val started = start(appCtx, fastest)
                if (started.isSuccess) {
                    failoverListener?.invoke(fastest)
                }
            }
        }
    }

    fun stopFailoverWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    // ---- Preferences & Routing Scopes ----

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun getActiveProfileId(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_PROFILE_ID, null)
            ?.takeIf { it.isNotBlank() }

    fun setActiveProfileId(context: Context, id: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (id.isNullOrBlank()) remove(KEY_ACTIVE_PROFILE_ID)
                else putString(KEY_ACTIVE_PROFILE_ID, id)
            }
            .apply()
    }

    fun getRoutingScope(context: Context): ProxyRoutingScope {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ProxyRoutingScope(
            hubEnabled = prefs.getBoolean(KEY_SCOPE_HUB, true),
            downloadsEnabled = prefs.getBoolean(KEY_SCOPE_DOWNLOADS, true),
            webViewEnabled = prefs.getBoolean(KEY_SCOPE_WEBVIEW, true),
            terminalEnabled = prefs.getBoolean(KEY_SCOPE_TERMINAL, false)
        )
    }

    fun setRoutingScope(context: Context, scope: ProxyRoutingScope) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SCOPE_HUB, scope.hubEnabled)
            .putBoolean(KEY_SCOPE_DOWNLOADS, scope.downloadsEnabled)
            .putBoolean(KEY_SCOPE_WEBVIEW, scope.webViewEnabled)
            .putBoolean(KEY_SCOPE_TERMINAL, scope.terminalEnabled)
            .apply()
    }

    fun shouldProxyHub(context: Context): Boolean =
        isEnabled(context) && getRoutingScope(context).hubEnabled && isRunning()

    fun shouldProxyDownloads(context: Context): Boolean =
        isEnabled(context) && getRoutingScope(context).downloadsEnabled && isRunning()

    fun shouldProxyWebView(context: Context): Boolean =
        isEnabled(context) && getRoutingScope(context).webViewEnabled && isRunning()

    fun shouldProxyTerminal(context: Context): Boolean =
        isEnabled(context) && getRoutingScope(context).terminalEnabled && isRunning()

    fun getJavaNetProxy(context: Context?): Proxy {
        if (context == null) return Proxy.NO_PROXY
        return if (shouldProxyDownloads(context)) {
            Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", HTTP_PORT))
        } else {
            Proxy.NO_PROXY
        }
    }

    fun applyHubEnvOverrides(context: Context?, env: MutableMap<String, String>) {
        if (context != null && shouldProxyHub(context)) {
            env.putAll(V2RayConfigBuilder.buildProxyEnvVars(HTTP_PORT, SOCKS_PORT))
        } else {
            for (k in V2RayConfigBuilder.PROXY_ENV_KEYS) env.remove(k)
        }
    }

    fun applyDownloadsEnvOverrides(context: Context?, env: MutableMap<String, String>) {
        if (context != null && shouldProxyDownloads(context)) {
            env.putAll(V2RayConfigBuilder.buildProxyEnvVars(HTTP_PORT, SOCKS_PORT))
        } else {
            for (k in V2RayConfigBuilder.PROXY_ENV_KEYS) env.remove(k)
        }
    }

    fun applyTerminalEnvOverrides(context: Context?, env: MutableMap<String, String>) {
        if (context != null && shouldProxyTerminal(context)) {
            env.putAll(V2RayConfigBuilder.buildProxyEnvVars(HTTP_PORT, SOCKS_PORT))
        } else {
            for (k in V2RayConfigBuilder.PROXY_ENV_KEYS) env.remove(k)
        }
    }

    // ---- Encrypted Profile Store ----

    fun listProfiles(context: Context): List<ProxyProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = prefs.getString(KEY_PROFILES_ENC, null)?.takeIf { it.isNotBlank() }
            ?: return emptyList()
        val json = runCatching {
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plain = getCipher(context).decrypt(cipherBytes).getOrNull() ?: return emptyList()
            String(plain, Charsets.UTF_8)
        }.getOrNull() ?: return emptyList()
        return parseProfilesJson(json)
    }

    fun getActiveProfile(context: Context): ProxyProfile? {
        val profiles = listProfiles(context)
        if (profiles.isEmpty()) return null
        val activeId = getActiveProfileId(context)
        return profiles.firstOrNull { it.id == activeId } ?: profiles.first()
    }

    fun addProfileFromRaw(
        context: Context,
        raw: String,
        overrideName: String? = null
    ): Result<ProxyProfile> {
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(raw).getOrElse {
            return Result.failure(it)
        }
        val cleanName = overrideName?.trim()?.takeIf { it.isNotEmpty() } ?: parsed.name
        val profile = ProxyProfile(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            protocol = parsed.protocol,
            rawConfig = raw.trim(),
            server = parsed.server,
            port = parsed.port,
            lastLatencyMs = -1L,
            addedAt = System.currentTimeMillis()
        )
        val existing = listProfiles(context)
        val updated = (listOf(profile) + existing.filterNot { it.rawConfig == profile.rawConfig })
            .take(MAX_PROFILES)
        if (!persistProfiles(context, updated)) {
            return Result.failure(IllegalStateException("Failed to persist encrypted proxy profile"))
        }
        if (getActiveProfileId(context).isNullOrBlank()) {
            setActiveProfileId(context, profile.id)
        }
        return Result.success(profile)
    }

    fun removeProfile(context: Context, id: String): Boolean {
        val existing = listProfiles(context)
        val filtered = existing.filterNot { it.id == id }
        if (filtered.size == existing.size) return false
        persistProfiles(context, filtered)
        if (getActiveProfileId(context) == id) {
            setActiveProfileId(context, filtered.firstOrNull()?.id)
        }
        return true
    }

    fun renameProfile(context: Context, id: String, newName: String): Boolean {
        val clean = newName.trim()
        if (clean.isEmpty()) return false
        val existing = listProfiles(context)
        var changed = false
        val updated = existing.map {
            if (it.id == id) {
                changed = true
                it.copy(name = clean)
            } else it
        }
        if (changed) persistProfiles(context, updated)
        return changed
    }

    fun removeUnreachableProfiles(context: Context): Int {
        val existing = listProfiles(context)
        val kept = existing.filterNot { it.lastLatencyMs == LATENCY_UNREACHABLE }
        val removed = existing.size - kept.size
        if (removed > 0) {
            persistProfiles(context, kept)
            val activeId = getActiveProfileId(context)
            if (activeId != null && kept.none { it.id == activeId }) {
                setActiveProfileId(context, kept.firstOrNull()?.id)
            }
        }
        return removed
    }

    fun updateProfileRawConfig(context: Context, id: String, newRaw: String): Result<ProxyProfile> {
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(newRaw).getOrElse {
            return Result.failure(it)
        }
        val existing = listProfiles(context)
        var updatedProfile: ProxyProfile? = null
        val updated = existing.map { p ->
            if (p.id == id) {
                p.copy(
                    name = parsed.name,
                    protocol = parsed.protocol,
                    rawConfig = newRaw.trim(),
                    server = parsed.server,
                    port = parsed.port,
                    lastLatencyMs = -1L
                ).also { updatedProfile = it }
            } else p
        }
        val resultProfile = updatedProfile ?: return Result.failure(IllegalArgumentException("Profile not found"))
        if (!persistProfiles(context, updated)) {
            return Result.failure(IllegalStateException("Failed to persist encrypted proxy profile"))
        }
        return Result.success(resultProfile)
    }

    /**
     * Parses and imports one or many proxy configs from pasted/shared text (plain multi-line,
     * Base64-encoded lists, mixed Persian/emoji blocks with quota headers, or raw Xray JSON).
     * Automatically skips Marzban/3x-ui dummy quota info nodes and captures their text into the quota banner.
     */
    fun addProfilesFromBulkText(
        context: Context,
        raw: String,
        subscriptionId: String? = null
    ): Result<BulkImportResult> {
        val extracted = V2RayConfigBuilder.extractBulkProxyInputs(raw)
        if (extracted.links.isEmpty()) {
            return Result.failure(
                IllegalArgumentException("No valid V2Ray/Xray configs found. Paste vless://, vmess://, trojan://, ss://, Base64 list, or Xray JSON.")
            )
        }

        val now = System.currentTimeMillis()
        val parsedProfiles = ArrayList<ProxyProfile>(extracted.links.size.coerceAtMost(MAX_PROFILES))
        val seenRaw = HashSet<String>()
        var skippedInfoCount = 0
        val infoLines = mutableListOf<String>()
        extracted.infoBanner?.let { infoLines.add(it) }

        for (link in extracted.links) {
            val trimmed = link.trim()
            if (!seenRaw.add(trimmed)) continue
            val parsed = V2RayConfigBuilder.parseShareLinkOrJson(trimmed).getOrNull() ?: continue
            if (V2RayConfigBuilder.isDummyInfoNode(parsed)) {
                skippedInfoCount++
                if (parsed.name.isNotBlank()) infoLines.add(parsed.name.trim())
                continue
            }
            if (parsedProfiles.size < MAX_PROFILES) {
                parsedProfiles.add(
                    ProxyProfile(
                        id = UUID.randomUUID().toString(),
                        name = parsed.name,
                        protocol = parsed.protocol,
                        rawConfig = trimmed,
                        server = parsed.server,
                        port = parsed.port,
                        lastLatencyMs = -1L,
                        addedAt = now,
                        subscriptionId = subscriptionId
                    )
                )
            }
        }

        val banner = infoLines.distinct().take(2).joinToString(" · ").take(180).ifBlank { null }
        if (banner != null) {
            setQuotaBanner(context, banner)
        }

        if (parsedProfiles.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    if (skippedInfoCount > 0) "Only subscription info/status lines were found (no connectable proxy nodes)"
                    else "Failed to parse any valid proxy config"
                )
            )
        }

        val existing = listProfiles(context)
        val filteredExisting = existing.filterNot { ex ->
            ex.rawConfig in seenRaw || (subscriptionId != null && ex.subscriptionId == subscriptionId)
        }
        val merged = (parsedProfiles + filteredExisting).take(MAX_PROFILES)
        if (!persistProfiles(context, merged)) {
            return Result.failure(IllegalStateException("Failed to persist encrypted proxy profiles"))
        }
        val activeId = getActiveProfileId(context)
        if (activeId.isNullOrBlank() || merged.none { it.id == activeId }) {
            setActiveProfileId(context, parsedProfiles.first().id)
        }
        return Result.success(
            BulkImportResult(
                addedCount = parsedProfiles.size,
                skippedInfoCount = skippedInfoCount,
                detectedInfoBanner = banner,
                firstAdded = parsedProfiles.firstOrNull()
            )
        )
    }

    fun extractShareableProxyInputs(text: String): List<String> =
        V2RayConfigBuilder.extractBulkProxyInputs(text).links

    fun updateProfileLatency(context: Context, id: String, latencyMs: Long) {
        val existing = listProfiles(context)
        val updated = existing.map { if (it.id == id) it.copy(lastLatencyMs = latencyMs) else it }
        persistProfiles(context, updated)
    }

    private fun parseProfilesJson(raw: String): List<ProxyProfile> {
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<ProxyProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val rawConfig = obj.optString("rawConfig").trim()
                if (id.isEmpty() || rawConfig.isEmpty()) continue
                list.add(
                    ProxyProfile(
                        id = id,
                        name = obj.optString("name", "Proxy").ifBlank { "Proxy" },
                        protocol = obj.optString("protocol", "vless").ifBlank { "vless" },
                        rawConfig = rawConfig,
                        server = obj.optString("server", ""),
                        port = obj.optInt("port", 0),
                        lastLatencyMs = obj.optLong("lastLatencyMs", -1L),
                        addedAt = obj.optLong("addedAt", 0L),
                        subscriptionId = obj.optString("subscriptionId").takeIf { it.isNotBlank() }
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun persistProfiles(context: Context, profiles: List<ProxyProfile>): Boolean {
        val arr = JSONArray()
        for (p in profiles.take(MAX_PROFILES)) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("protocol", p.protocol)
                    put("rawConfig", p.rawConfig)
                    put("server", p.server)
                    put("port", p.port)
                    put("lastLatencyMs", p.lastLatencyMs)
                    put("addedAt", p.addedAt)
                    if (!p.subscriptionId.isNullOrBlank()) put("subscriptionId", p.subscriptionId)
                }
            )
        }
        val plain = arr.toString().toByteArray(Charsets.UTF_8)
        val encrypted = getCipher(context).encrypt(plain).getOrElse { return false }
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES_ENC, encoded)
            .apply()
        return true
    }

    // ---- Encrypted Multi-Subscription Store ----

    fun listSubscriptions(context: Context): List<ProxySubscription> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = prefs.getString(KEY_SUBS_ENC, null)?.takeIf { it.isNotBlank() }
            ?: return emptyList()
        val json = runCatching {
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plain = getCipher(context).decrypt(cipherBytes).getOrNull() ?: return emptyList()
            String(plain, Charsets.UTF_8)
        }.getOrNull() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val out = ArrayList<ProxySubscription>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val url = o.optString("url").trim()
                if (id.isEmpty() || url.isEmpty()) continue
                out.add(
                    ProxySubscription(
                        id = id,
                        name = o.optString("name").ifBlank { guessSubscriptionName(url) },
                        url = url,
                        lastUpdatedAt = o.optLong("lastUpdatedAt", 0L),
                        nodeCount = o.optInt("nodeCount", 0),
                        uploadBytes = o.optLong("uploadBytes", -1L),
                        downloadBytes = o.optLong("downloadBytes", -1L),
                        totalBytes = o.optLong("totalBytes", -1L),
                        expireEpochSec = o.optLong("expireEpochSec", -1L),
                        infoText = o.optString("infoText", "")
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun persistSubscriptions(context: Context, subs: List<ProxySubscription>): Boolean {
        val arr = JSONArray()
        for (s in subs.take(MAX_SUBSCRIPTIONS)) {
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("url", s.url)
                    put("lastUpdatedAt", s.lastUpdatedAt)
                    put("nodeCount", s.nodeCount)
                    put("uploadBytes", s.uploadBytes)
                    put("downloadBytes", s.downloadBytes)
                    put("totalBytes", s.totalBytes)
                    put("expireEpochSec", s.expireEpochSec)
                    put("infoText", s.infoText)
                }
            )
        }
        val plain = arr.toString().toByteArray(Charsets.UTF_8)
        val encrypted = getCipher(context).encrypt(plain).getOrElse { return false }
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SUBS_ENC, encoded)
            .apply()
        return true
    }

    private fun guessSubscriptionName(url: String): String =
        runCatching { URI(url.trim()).host?.removePrefix("www.")?.takeIf { it.isNotBlank() } }.getOrNull()
            ?: "Subscription"

    fun removeSubscription(context: Context, subId: String, deleteNodes: Boolean = true): Boolean {
        val existing = listSubscriptions(context)
        val kept = existing.filterNot { it.id == subId }
        if (kept.size == existing.size) return false
        persistSubscriptions(context, kept)
        if (deleteNodes) {
            val profiles = listProfiles(context)
            val keptProfiles = profiles.filterNot { it.subscriptionId == subId }
            if (keptProfiles.size != profiles.size) {
                persistProfiles(context, keptProfiles)
                val activeId = getActiveProfileId(context)
                if (activeId != null && keptProfiles.none { it.id == activeId }) {
                    setActiveProfileId(context, keptProfiles.firstOrNull()?.id)
                }
            }
        }
        return true
    }

    fun renameSubscription(context: Context, subId: String, newName: String): Boolean {
        val clean = newName.trim()
        if (clean.isEmpty()) return false
        val existing = listSubscriptions(context)
        var changed = false
        val updated = existing.map {
            if (it.id == subId) {
                changed = true
                it.copy(name = clean)
            } else it
        }
        if (changed) persistSubscriptions(context, updated)
        return changed
    }

    suspend fun refreshAllSubscriptions(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        val subs = listSubscriptions(context)
        if (subs.isEmpty()) {
            val legacy = getLastSubscriptionUrl(context)
            if (legacy.isNotEmpty()) {
                return@withContext importSubscription(context, legacy)
            }
            return@withContext Result.failure(IllegalStateException("No saved subscriptions"))
        }
        var totalImported = 0
        var lastErr: Throwable? = null
        for (sub in subs) {
            val res = importSubscription(context, sub.url, customName = sub.name, existingSubId = sub.id)
            res.onSuccess { totalImported += it }.onFailure { lastErr = it }
        }
        if (totalImported > 0) Result.success(totalImported)
        else Result.failure(lastErr ?: IllegalStateException("Failed to refresh subscriptions"))
    }

    fun exportPortableProfiles(context: Context, outFile: File): Int {
        val profiles = listProfiles(context)
        if (profiles.isEmpty()) return 0
        val arr = JSONArray()
        for (p in profiles.take(MAX_PROFILES)) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("protocol", p.protocol)
                    put("rawConfig", p.rawConfig)
                    put("server", p.server)
                    put("port", p.port)
                    put("lastLatencyMs", p.lastLatencyMs)
                    put("addedAt", p.addedAt)
                }
            )
        }
        val payload = JSONObject()
            .put("activeId", getActiveProfileId(context) ?: "")
            .put("lastSubUrl", getLastSubscriptionUrl(context))
            .put("profiles", arr)
            .toString()
        outFile.parentFile?.mkdirs()
        runCatching { outFile.writeText("") }
        runCatching { Os.chmod(outFile.absolutePath, 0b110000000) }
        outFile.writeText(payload)
        runCatching { Os.chmod(outFile.absolutePath, 0b110000000) }
        return profiles.size
    }

    fun importPortableProfiles(context: Context, inFile: File): Int {
        if (!inFile.isFile) return 0
        val root = runCatching { JSONObject(inFile.readText()) }.getOrNull() ?: return 0
        val arr = root.optJSONArray("profiles") ?: return 0
        val imported = parseProfilesJson(arr.toString())
        if (imported.isEmpty()) return 0
        val existing = listProfiles(context)
        val merged = (imported + existing.filterNot { ex -> imported.any { it.rawConfig == ex.rawConfig } })
            .take(MAX_PROFILES)
        persistProfiles(context, merged)
        val activeId = root.optString("activeId").trim()
        if (activeId.isNotEmpty() && merged.any { it.id == activeId }) {
            setActiveProfileId(context, activeId)
        } else if (getActiveProfileId(context).isNullOrBlank()) {
            setActiveProfileId(context, merged.firstOrNull()?.id)
        }
        val subUrl = root.optString("lastSubUrl").trim()
        if (subUrl.isNotEmpty() && getLastSubscriptionUrl(context).isEmpty()) {
            setLastSubscriptionUrl(context, subUrl)
        }
        return imported.size
    }

    @JvmOverloads
    suspend fun importSubscription(
        context: Context,
        subUrl: String,
        customName: String? = null,
        existingSubId: String? = null
    ): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val cleanUrl = subUrl.trim()
                val uri = URI(cleanUrl)
                require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) {
                    "Subscription URL must start with https:// or http://"
                }
                val conn = (URL(cleanUrl).openConnection(getJavaNetProxy(context)) as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "v2rayNG/1.9.10 AntigravityAndroid/Xray")
                }
                var userInfoHeader: String? = null
                var profileTitleHeader: String? = null
                val body = try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IllegalStateException("Subscription returned HTTP $code")
                    }
                    userInfoHeader = conn.getHeaderField("subscription-userinfo")
                        ?: conn.getHeaderField("Subscription-Userinfo")
                    profileTitleHeader = conn.getHeaderField("profile-title")
                        ?: conn.getHeaderField("Profile-Title")
                    readStreamCapped(conn.inputStream, MAX_SUBSCRIPTION_BYTES)
                } finally {
                    conn.disconnect()
                }

                val existingSubs = listSubscriptions(context)
                val matchedSub = existingSubs.firstOrNull {
                    (existingSubId != null && it.id == existingSubId) || it.url == cleanUrl
                }
                val subId = matchedSub?.id ?: UUID.randomUUID().toString()

                val bulkRes = addProfilesFromBulkText(context, body, subscriptionId = subId)
                    .getOrElse { throw it }

                val userInfo = V2RayConfigBuilder.parseSubscriptionUserinfo(userInfoHeader)
                val decodedHeaderTitle = profileTitleHeader?.trim()?.let { rawTitle ->
                    if (rawTitle.startsWith("base64:", ignoreCase = true)) {
                        runCatching {
                            String(Base64.decode(rawTitle.substring(7).trim(), Base64.DEFAULT), Charsets.UTF_8).trim()
                        }.getOrNull()
                    } else rawTitle
                }?.takeIf { it.isNotBlank() }

                val resolvedName = customName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: matchedSub?.name
                    ?: decodedHeaderTitle
                    ?: guessSubscriptionName(cleanUrl)

                val updatedSub = ProxySubscription(
                    id = subId,
                    name = resolvedName,
                    url = cleanUrl,
                    lastUpdatedAt = System.currentTimeMillis(),
                    nodeCount = bulkRes.addedCount,
                    uploadBytes = userInfo?.uploadBytes ?: (matchedSub?.uploadBytes ?: -1L),
                    downloadBytes = userInfo?.downloadBytes ?: (matchedSub?.downloadBytes ?: -1L),
                    totalBytes = userInfo?.totalBytes ?: (matchedSub?.totalBytes ?: -1L),
                    expireEpochSec = userInfo?.expireEpochSec ?: (matchedSub?.expireEpochSec ?: -1L),
                    infoText = bulkRes.detectedInfoBanner ?: matchedSub?.infoText.orEmpty()
                )
                val updatedList = (listOf(updatedSub) + existingSubs.filterNot { it.id == subId })
                    .take(MAX_SUBSCRIPTIONS)
                persistSubscriptions(context, updatedList)
                setLastSubscriptionUrl(context, cleanUrl)
                Result.success(bulkRes.addedCount)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ---- Xray-core Binary Management ----

    fun isCoreInstalled(): Boolean {
        val f = File(XRAY_BIN)
        return f.isFile && f.length() > 100_000L
    }

    fun getInstalledCoreVersion(): String? {
        val vf = File(VERSION_FILE)
        return runCatching { vf.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() } }
            .getOrNull()
    }

    private fun isAllowedDownloadUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        return host == "github.com" ||
            host == "api.github.com" ||
            host == "objects.githubusercontent.com" ||
            host == "release-assets.githubusercontent.com" ||
            host == "github-releases.githubusercontent.com"
    }

    private fun openSafeConnection(startUrl: String, proxy: Proxy, maxRedirects: Int = 5): HttpURLConnection {
        var current = startUrl
        for (hop in 0..maxRedirects) {
            if (!isAllowedDownloadUrl(current)) {
                throw SecurityException("Untrusted Xray download host: $current")
            }
            val conn = (URL(current).openConnection(proxy) as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 30_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AntigravityAndroid/XrayDownloader")
            }
            val code = conn.responseCode
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                current = URL(URL(current), loc).toString()
                continue
            }
            return conn
        }
        throw IllegalStateException("Too many redirects while downloading Xray-core")
    }

    suspend fun downloadAndInstallCore(
        context: Context,
        onProgress: (percent: Int, status: String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val assetName = V2RayConfigBuilder.selectXrayAssetName(Build.SUPPORTED_ABIS)
            ?: return@withContext Result.failure(
                IllegalStateException("Unsupported CPU architecture: ${Build.SUPPORTED_ABIS.joinToString()}")
            )
        val proxy = getJavaNetProxy(context)
        val dir = File(PROXY_DIR).apply { mkdirs() }
        val tmpZip = File(dir, "$assetName.part")
        val tmpBin = File(dir, "xray.tmp")
        val finalBin = File(XRAY_BIN)
        try {
            onProgress(5, context.getString(R.string.agy_prog_xray_checking))
            val tag = fetchLatestXrayTag(proxy) ?: V2RayConfigBuilder.FALLBACK_XRAY_VERSION
            val baseUrl = "https://github.com/XTLS/Xray-core/releases/download/$tag/$assetName"
            val dgstUrl = "$baseUrl.dgst"

            onProgress(10, context.getString(R.string.agy_prog_xray_checksum, tag))
            val dgstText = openSafeConnection(dgstUrl, proxy).let { conn ->
                try {
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("Checksum download failed (HTTP ${conn.responseCode})")
                    }
                    conn.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    conn.disconnect()
                }
            }
            val expectedSha = V2RayConfigBuilder.parseDgstSha256(dgstText)
                ?: throw IllegalStateException("Could not parse SHA2-256 from Xray .dgst file")

            onProgress(15, context.getString(R.string.agy_prog_xray_downloading, tag))
            val digest = MessageDigest.getInstance("SHA-256")
            openSafeConnection(baseUrl, proxy).let { conn ->
                try {
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("Xray-core download failed (HTTP ${conn.responseCode})")
                    }
                    val total = conn.contentLengthLong
                    var readTotal = 0L
                    var lastPct = -1
                    val buf = ByteArray(16 * 1024)
                    conn.inputStream.use { ins ->
                        FileOutputStream(tmpZip).use { out ->
                            while (true) {
                                val n = ins.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                digest.update(buf, 0, n)
                                readTotal += n
                                if (total > 0) {
                                    val pct = (15 + (readTotal * 70 / total)).toInt().coerceIn(15, 85)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        onProgress(pct, context.getString(R.string.agy_prog_xray_downloading_pct, tag, pct))
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }

            onProgress(88, context.getString(R.string.agy_prog_xray_verifying))
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                throw SecurityException("Xray-core SHA-256 mismatch!")
            }

            onProgress(92, context.getString(R.string.agy_prog_xray_extracting))
            if (!extractXrayAssetsFromZip(tmpZip, tmpBin, dir)) {
                throw IllegalStateException("Archive did not contain an 'xray' binary")
            }
            runCatching { Os.chmod(tmpBin.absolutePath, 0b111101101) } // 0755
            lifecycleMutex.withLock {
                stopInternal()
                if (finalBin.exists()) finalBin.delete()
                if (!tmpBin.renameTo(finalBin)) {
                    tmpBin.copyTo(finalBin, overwrite = true)
                    tmpBin.delete()
                }
                runCatching { Os.chmod(finalBin.absolutePath, 0b111101101) } // 0755
                File(VERSION_FILE).writeText(tag)
            }
            applyWebViewProxy(context)
            onProgress(100, context.getString(R.string.agy_prog_xray_installed, tag))
            Result.success(tag)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { tmpZip.delete() }
            runCatching { tmpBin.delete() }
        }
    }

    suspend fun importCoreFromUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            val dir = File(PROXY_DIR).apply { mkdirs() }
            val tmpInput = File(dir, "xray_import.tmp")
            val tmpBin = File(dir, "xray.tmp")
            val finalBin = File(XRAY_BIN)
            try {
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    FileOutputStream(tmpInput).use { out -> ins.copyTo(out) }
                } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected file"))

                val header = ByteArray(4)
                tmpInput.inputStream().use { it.read(header) }
                val isZip = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
                val isElf = header[0] == 0x7F.toByte() && header[1] == 0x45.toByte() &&
                    header[2] == 0x4C.toByte() && header[3] == 0x46.toByte()

                when {
                    isZip -> {
                        if (!extractXrayAssetsFromZip(tmpInput, tmpBin, dir)) {
                            throw IllegalStateException("ZIP archive does not contain an 'xray' binary")
                        }
                    }
                    isElf -> {
                        tmpInput.copyTo(tmpBin, overwrite = true)
                    }
                    else -> throw IllegalArgumentException("Select an xray ELF binary or Xray-android-*.zip archive")
                }

                runCatching { Os.chmod(tmpBin.absolutePath, 0b111101101) } // 0755
                val versionLine = probeBinaryVersion(tmpBin)
                    ?: throw IllegalStateException("Imported binary failed to run 'version' check")

                val shortVer = versionLine.substringAfter("Xray ", versionLine).substringBefore(" ").trim()
                    .ifBlank { "local" }
                lifecycleMutex.withLock {
                    stopInternal()
                    if (finalBin.exists()) finalBin.delete()
                    if (!tmpBin.renameTo(finalBin)) {
                        tmpBin.copyTo(finalBin, overwrite = true)
                        tmpBin.delete()
                    }
                    runCatching { Os.chmod(finalBin.absolutePath, 0b111101101) }
                    File(VERSION_FILE).writeText(shortVer)
                }
                applyWebViewProxy(context)
                Result.success(shortVer)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { tmpInput.delete() }
                runCatching { tmpBin.delete() }
            }
        }

    private fun fetchLatestXrayTag(proxy: Proxy): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://api.github.com/repos/XTLS/Xray-core/releases/latest")
                .openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "AntigravityAndroid/XrayDownloader")
            }
            if (conn.responseCode !in 200..299) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            json.optString("tag_name").trim().takeIf { it.startsWith("v") }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun readStreamCapped(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        stream.use { ins ->
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IllegalStateException("Subscription response exceeded ${maxBytes / (1024 * 1024)} MB limit")
                }
                out.write(buf, 0, n)
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun extractXrayAssetsFromZip(zipFile: File, outBin: File, assetDir: File): Boolean {
        var foundBin = false
        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) continue
                val baseName = File(entry.name.replace('\\', '/')).name
                when (baseName) {
                    "xray" -> {
                        FileOutputStream(outBin).use { out -> zis.copyTo(out) }
                        foundBin = outBin.length() > 100_000L
                    }
                    "geoip.dat", "geosite.dat" -> {
                        val target = File(assetDir, baseName)
                        val tmp = File(assetDir, "$baseName.tmp")
                        runCatching {
                            FileOutputStream(tmp).use { out -> zis.copyTo(out) }
                            if (tmp.length() > 0L) {
                                if (target.exists()) target.delete()
                                if (!tmp.renameTo(target)) {
                                    tmp.copyTo(target, overwrite = true)
                                    tmp.delete()
                                }
                            } else {
                                tmp.delete()
                            }
                        }
                    }
                }
            }
        }
        return foundBin
    }

    private fun probeBinaryVersion(bin: File): String? = runCatching {
        val pb = ProcessBuilder(bin.absolutePath, "version")
        pb.redirectErrorStream(true)
        val p = pb.start()
        val firstLineRef = AtomicReference<String?>(null)
        val reader = Thread {
            runCatching {
                p.inputStream.bufferedReader().use { br ->
                    firstLineRef.set(br.readLine())
                    while (br.readLine() != null) {
                        // Drain remaining lines so child never blocks on a full pipe.
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        val finished = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            p.waitFor(5, TimeUnit.SECONDS)
        } else {
            val deadline = System.currentTimeMillis() + 5_000L
            var done = false
            while (System.currentTimeMillis() < deadline) {
                if (!isProcessAlive(p)) {
                    done = true
                    break
                }
                Thread.sleep(50L)
            }
            done
        }
        if (!finished) {
            p.stopIfRunning()
            reader.join(500L)
            return@runCatching null
        }
        reader.join(1_000L)
        if (p.exitValue() == 0) firstLineRef.get() else null
    }.getOrNull()

    // ---- Runtime Process Lifecycle ----

    private fun isProcessAlive(proc: Process): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            proc.isAlive
        } else {
            try {
                proc.exitValue()
                false
            } catch (_: IllegalThreadStateException) {
                true
            }
        }
    }

    fun isRunning(): Boolean {
        val proc = activeProcess.get()
        if (proc != null) {
            if (isProcessAlive(proc)) return true
            activeProcess.compareAndSet(proc, null)
        }
        val recordedPid = runCatching {
            File(PID_FILE).takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull()
        }.getOrNull() ?: return false
        if (recordedPid <= 1) return false
        val cmdline = runCatching {
            File("/proc/$recordedPid/cmdline").readBytes().toString(Charsets.UTF_8)
        }.getOrDefault("")
        return cmdline.contains("xray")
    }

    private fun isPortListening(port: Int, timeoutMs: Int = 200): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun start(context: Context, profile: ProxyProfile? = getActiveProfile(context)): Result<Unit> =
        withContext(Dispatchers.IO) {
            lifecycleMutex.withLock {
                if (!isCoreInstalled()) {
                    return@withLock Result.failure(IllegalStateException("Xray-core is not installed yet"))
                }
                val target = profile ?: return@withLock Result.failure(
                    IllegalStateException("No proxy profile configured")
                )
                val advOptions = getAdvancedOptions(context)
                val fullJson = V2RayConfigBuilder.buildFullXrayConfigJson(
                    rawConfig = target.rawConfig,
                    socksPort = SOCKS_PORT,
                    httpPort = HTTP_PORT,
                    options = advOptions,
                    assetDir = File(PROXY_DIR)
                ).getOrElse { return@withLock Result.failure(it) }

                stopInternal()

                val dir = File(PROXY_DIR).apply { mkdirs() }
                val cfgFile = File(CONFIG_FILE)
                runCatching { cfgFile.writeText("") }
                runCatching { Os.chmod(cfgFile.absolutePath, 0b110000000) } // 0600 before writing secrets
                cfgFile.writeText(fullJson)
                runCatching { Os.chmod(cfgFile.absolutePath, 0b110000000) }

                val logFile = File(XRAY_LOG)
                runCatching { logFile.writeText("") }
                runCatching { Os.chmod(logFile.absolutePath, 0b110000000) }

                try {
                    val pb = ProcessBuilder(XRAY_BIN, "run", "-c", CONFIG_FILE)
                    pb.directory(dir)
                    pb.environment()["XRAY_LOCATION_ASSET"] = PROXY_DIR
                    pb.environment()["GOMEMLIMIT"] = "48MiB"
                    pb.environment()["GOGC"] = "50"
                    pb.redirectErrorStream(true)
                    pb.redirectOutput(logFile)
                    val proc = pb.start()
                    activeProcess.set(proc)
                    val pid = extractUnixPid(proc)
                    if (pid > 0) {
                        runCatching { File(PID_FILE).writeText(pid.toString()) }
                    }

                    // Wait up to 3.5s for local HTTP inbound to bind.
                    var ready = false
                    var elapsed = 0
                    while (elapsed < 35) {
                        if (!isProcessAlive(proc)) {
                            val errTail = runCatching {
                                AntigravityLogRedactor.redact(readFileTail(logFile, 16 * 1024).lines().takeLast(4).joinToString(" | "))
                            }.getOrDefault("")
                            activeProcess.compareAndSet(proc, null)
                            val err = IllegalStateException(
                                if (errTail.isNotBlank()) "Xray exited: $errTail"
                                else "Xray exited unexpectedly"
                            )
                            BugReportManager.recordNonFatal("proxy", err.message ?: "Xray exited", err, context)
                            return@withLock Result.failure(err)
                        }
                        if (isPortListening(HTTP_PORT, 150)) {
                            ready = true
                            break
                        }
                        delay(100)
                        elapsed++
                    }
                    if (!ready) {
                        stopInternal()
                        val err = IllegalStateException("Xray local port timed out")
                        BugReportManager.recordNonFatal("proxy", err.message ?: "Xray local port timed out", err, context)
                        return@withLock Result.failure(err)
                    }
                    setActiveProfileId(context, target.id)
                    applyWebViewProxy(context)
                    startFailoverWatchdog(context)
                    Result.success(Unit)
                } catch (e: CancellationException) {
                    stopInternal()
                    throw e
                } catch (e: Exception) {
                    stopInternal()
                    Result.failure(e)
                }
            }
        }

    /**
     * Starts Xray with the active profile; if startup fails and other saved profiles exist,
     * automatically probes all profiles and fails over to the fastest reachable node.
     */
    suspend fun startWithFailover(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        val active = getActiveProfile(context)
            ?: return@withContext Result.failure(IllegalStateException("No proxy profile configured"))
        val first = start(context, active)
        if (first.isSuccess) return@withContext first
        val all = listProfiles(context)
        if (all.size <= 1) return@withContext first
        val fastest = testAllProfilesRealDelayAndPickFastest(context, excludeId = active.id)
            ?: return@withContext first
        start(context, fastest)
    }

    fun readXrayLogTail(maxBytes: Int = 16 * 1024): String =
        readFileTail(File(XRAY_LOG), maxBytes)

    internal fun readFileTail(file: File, maxBytes: Int): String {
        if (!file.isFile) return ""
        return runCatching {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                if (len <= 0L) return@use ""
                val start = (len - maxBytes.toLong()).coerceAtLeast(0L)
                raf.seek(start)
                val buf = ByteArray((len - start).toInt())
                raf.readFully(buf)
                String(buf, Charsets.UTF_8)
            }
        }.getOrDefault("")
    }

    fun stop(context: Context) {
        stopFailoverWatchdog()
        stopInternal()
        applyWebViewProxy(context)
    }

    private fun extractUnixPid(proc: Process): Int {
        return runCatching {
            val f = proc.javaClass.getDeclaredField("pid")
            f.isAccessible = true
            (f.get(proc) as? Number)?.toInt() ?: -1
        }.getOrDefault(-1)
    }

    private fun stopInternal() {
        val proc = activeProcess.getAndSet(null)
        if (proc != null) {
            proc.stopIfRunning()
        }
        val pidFile = File(PID_FILE)
        val recordedPid = runCatching { pidFile.takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() }.getOrNull()
        runCatching { pidFile.delete() }
        if (recordedPid != null && recordedPid > 1) {
            val cmdline = runCatching {
                File("/proc/$recordedPid/cmdline").readBytes().toString(Charsets.UTF_8)
            }.getOrDefault("")
            if (cmdline.contains("xray")) {
                runCatching { Os.kill(recordedPid, 15) }
                var stillAlive = true
                for (i in 0 until 3) {
                    runCatching { Thread.sleep(50L) }
                    if (!File("/proc/$recordedPid").exists()) {
                        stillAlive = false
                        break
                    }
                }
                if (stillAlive) {
                    runCatching { Os.kill(recordedPid, 9) }
                }
            }
        }
    }

    suspend fun testLatencyMs(timeoutMs: Int = 5_000): Result<Long> = withContext(Dispatchers.IO) {
        if (!isRunning()) {
            return@withContext Result.failure(IllegalStateException("Proxy is not running"))
        }
        var conn: HttpURLConnection? = null
        try {
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", HTTP_PORT))
            val startNs = System.nanoTime()
            conn = (URL("https://www.gstatic.com/generate_204").openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AntigravityAndroid/Ping")
            }
            val code = conn.responseCode
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            if (code in 200..399) {
                Result.success(elapsedMs.coerceAtLeast(1L))
            } else {
                Result.failure(IllegalStateException("HTTP $code"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Tests real end-to-end HTTP delay (`generate_204`) through a single ephemeral Xray-core
     * multi-inbound instance for every saved node concurrently, sorts by real latency,
     * persists results, and returns the fastest reachable profile.
     * Falls back cleanly to TCP connect ping if Xray-core is not installed or fails to bind.
     */
    suspend fun testAllProfilesRealDelayAndPickFastest(
        context: Context,
        timeoutMs: Int = 4_500,
        excludeId: String? = null
    ): ProxyProfile? = withContext(Dispatchers.IO) {
        val profiles = listProfiles(context)
        if (profiles.isEmpty()) return@withContext null
        if (!isCoreInstalled()) {
            return@withContext testAllProfilesLatencyAndPickFastest(context, timeoutMs.coerceAtMost(3_000), excludeId)
        }
        val testable = profiles.take(40)
        val advOptions = getAdvancedOptions(context)
        val (cfgJson, portById) = V2RayConfigBuilder.buildMultiNodeLatencyConfigJson(
            profiles = testable,
            basePort = REAL_DELAY_BASE_PORT,
            options = advOptions
        )
        if (portById.isEmpty()) {
            return@withContext testAllProfilesLatencyAndPickFastest(context, timeoutMs.coerceAtMost(3_000), excludeId)
        }
        val dir = File(PROXY_DIR).apply { mkdirs() }
        val testCfg = File(dir, "latency_test.json")
        var proc: Process? = null
        try {
            runCatching { testCfg.writeText("") }
            runCatching { Os.chmod(testCfg.absolutePath, 0b110000000) }
            testCfg.writeText(cfgJson)
            val pb = ProcessBuilder(XRAY_BIN, "run", "-c", testCfg.absolutePath)
            pb.directory(dir)
            pb.environment()["XRAY_LOCATION_ASSET"] = PROXY_DIR
            pb.environment()["GOMEMLIMIT"] = "48MiB"
            pb.environment()["GOGC"] = "50"
            pb.redirectErrorStream(true)
            pb.redirectOutput(ProcessBuilder.Redirect.to(File("/dev/null")))
            proc = pb.start()

            val firstPort = portById.values.first()
            var ready = false
            for (i in 0 until 25) {
                if (!isProcessAlive(proc)) break
                if (isPortListening(firstPort, 120)) {
                    ready = true
                    break
                }
                delay(100)
            }
            if (!ready) {
                proc.stopIfRunning()
                return@withContext testAllProfilesLatencyAndPickFastest(context, timeoutMs.coerceAtMost(3_000), excludeId)
            }

            val gate = Semaphore(8)
            val latencyById = coroutineScope {
                portById.entries.map { (id, port) ->
                    async {
                        gate.withPermit {
                            id to probeHttpViaLocalPort(port, timeoutMs)
                        }
                    }
                }.awaitAll().toMap()
            }
            val latest = listProfiles(context)
            val merged = latest.map { p ->
                val measured = latencyById[p.id]
                if (measured != null) p.copy(lastLatencyMs = measured) else p
            }
            val sorted = merged.sortedWith(
                compareBy<ProxyProfile>(
                    {
                        when {
                            it.lastLatencyMs > 0L -> 0
                            it.lastLatencyMs == LATENCY_UNREACHABLE -> 2
                            else -> 1
                        }
                    },
                    { if (it.lastLatencyMs > 0L) it.lastLatencyMs else Long.MAX_VALUE }
                )
            )
            persistProfiles(context, sorted)
            sorted.filter { it.lastLatencyMs > 0L && it.id != excludeId }
                .minByOrNull { it.lastLatencyMs }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            testAllProfilesLatencyAndPickFastest(context, timeoutMs.coerceAtMost(3_000), excludeId)
        } finally {
            proc?.stopIfRunning()
            runCatching { testCfg.delete() }
        }
    }

    private fun probeHttpViaLocalPort(localHttpPort: Int, timeoutMs: Int): Long {
        var conn: HttpURLConnection? = null
        return try {
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localHttpPort))
            val startNs = System.nanoTime()
            conn = (URL("https://www.gstatic.com/generate_204").openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("User-Agent", "AntigravityAndroid/RealPing")
            }
            val code = conn.responseCode
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            if (code in 200..399) elapsedMs.coerceAtLeast(1L) else LATENCY_UNREACHABLE
        } catch (_: Exception) {
            LATENCY_UNREACHABLE
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Concurrently TCP-probes all saved proxy profiles, persists each profile's latency,
     * and returns the fastest reachable profile (or null if none responded).
     */
    suspend fun testAllProfilesLatencyAndPickFastest(
        context: Context,
        timeoutMs: Int = 3_000,
        excludeId: String? = null
    ): ProxyProfile? = withContext(Dispatchers.IO) {
        val profiles = listProfiles(context)
        if (profiles.isEmpty()) return@withContext null
        val gate = Semaphore(6)
        val measured = coroutineScope {
            profiles.map { profile ->
                async {
                    gate.withPermit {
                        val ms = probeTcpLatencyMs(profile.server, profile.port, timeoutMs)
                        profile.copy(lastLatencyMs = ms)
                    }
                }
            }.awaitAll()
        }
        val latencyById = measured.associate { it.id to it.lastLatencyMs }
        val latest = listProfiles(context)
        val merged = (if (latest.isNotEmpty()) latest else measured).map { p ->
            val probed = latencyById[p.id]
            if (probed != null) p.copy(lastLatencyMs = probed) else p
        }
        val sorted = merged.sortedWith(
            compareBy<ProxyProfile>(
                {
                    when {
                        it.lastLatencyMs > 0L -> 0
                        it.lastLatencyMs == LATENCY_UNREACHABLE -> 2
                        else -> 1
                    }
                },
                { if (it.lastLatencyMs > 0L) it.lastLatencyMs else Long.MAX_VALUE }
            )
        )
        persistProfiles(context, sorted)
        sorted.filter { it.lastLatencyMs > 0L && it.id != excludeId }
            .minByOrNull { it.lastLatencyMs }
    }

    private fun probeTcpLatencyMs(host: String, port: Int, timeoutMs: Int): Long {
        if (host.isBlank() || host == "custom" || port !in 1..65535) return -1L
        return try {
            val startNs = System.nanoTime()
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
            }
            ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: Exception) {
            LATENCY_UNREACHABLE
        }
    }

    fun applyWebViewProxy(context: Context) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val executor = ContextCompat.getMainExecutor(context)
        val controller = ProxyController.getInstance()
        if (shouldProxyWebView(context)) {
            val config = ProxyConfig.Builder()
                .addProxyRule("127.0.0.1:$HTTP_PORT")
                .addBypassRule("<-loopback>")
                .addBypassRule("localhost")
                .addBypassRule("127.0.0.1")
                .addBypassRule("[::1]")
                .addBypassRule("10.0.0.0/8")
                .addBypassRule("172.16.0.0/12")
                .addBypassRule("192.168.0.0/16")
                .build()
            runCatching { controller.setProxyOverride(config, executor) {} }
        } else {
            runCatching { controller.clearProxyOverride(executor) {} }
        }
    }
}
