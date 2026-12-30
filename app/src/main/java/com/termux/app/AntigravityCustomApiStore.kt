package com.termux.app

import android.content.Context
import android.system.Os
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.UUID

enum class CustomApiType(val slug: String, val displayName: String) {
    OPENAI_COMPATIBLE("openai", "OpenAI-Compatible"),
    GEMINI_NATIVE("gemini", "Gemini Native API"),
    ANTHROPIC_NATIVE("anthropic", "Anthropic Native");

    companion object {
        fun fromSlug(slug: String?): CustomApiType =
            entries.firstOrNull { it.slug.equals(slug?.trim(), ignoreCase = true) } ?: OPENAI_COMPATIBLE
    }
}

data class CustomApiPreset(
    val id: String,
    val name: String,
    val apiType: CustomApiType,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val apiKeyOptional: Boolean = false
)

data class CustomApiProfile(
    val id: String,
    val name: String,
    val apiType: CustomApiType,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val fastModelId: String = "",
    val maxOutputTokens: Int = 16384,
    val sendTools: Boolean = true,
    val addedAt: Long = System.currentTimeMillis()
)

data class CustomApiTestResult(
    val ok: Boolean,
    val latencyMs: Long,
    val message: String,
    val modelCount: Int = 0
)

/**
 * Encrypted storage, provider presets, live model discovery, and `settings.json`
 * synchronization for Custom API / BYOK mode (OpenAI, OpenRouter, 9Router, OpenCode,
 * DeepSeek, Groq, xAI, Ollama, Anthropic, Google AI Studio, or any custom endpoint).
 * Runs Antigravity Hub cleanly without requiring a Google Account.
 */
object AntigravityCustomApiStore {

    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_ENABLED = "agy_custom_api_enabled"
    private const val KEY_ACTIVE_ID = "agy_custom_api_active_id"
    private const val KEY_PROFILES_ENC = "agy_custom_api_profiles_enc"
    private const val KEYSTORE_ALIAS = "antigravity_custom_api_v1"
    private const val MAX_PROFILES = 24
    const val BRIDGE_PORT = 4402
    const val BYOK_TOKEN_PREFIX = "ya29.agy-byok-"

    val PRESETS: List<CustomApiPreset> = listOf(
        CustomApiPreset("openai", "OpenAI", CustomApiType.OPENAI_COMPATIBLE, "https://api.openai.com/v1", "gpt-6.3-astra"),
        CustomApiPreset("openrouter", "OpenRouter", CustomApiType.OPENAI_COMPATIBLE, "https://openrouter.ai/api/v1", "anthropic/claude-sonnet-5-6"),
        CustomApiPreset("9router", "9Router", CustomApiType.OPENAI_COMPATIBLE, "http://127.0.0.1:20128/v1", "claude-opus-5-6", apiKeyOptional = true),
        CustomApiPreset("opencode", "OpenCode", CustomApiType.OPENAI_COMPATIBLE, "https://opencode.ai/zen/v1", "big-pickle", apiKeyOptional = true),
        CustomApiPreset("groq", "Groq", CustomApiType.OPENAI_COMPATIBLE, "https://api.groq.com/openai/v1", "openai/gpt-oss-120b"),
        CustomApiPreset("deepseek", "DeepSeek", CustomApiType.OPENAI_COMPATIBLE, "https://api.deepseek.com/v1", "deepseek-reasoner"),
        CustomApiPreset("xai", "xAI (Grok)", CustomApiType.OPENAI_COMPATIBLE, "https://api.x.ai/v1", "grok-4"),
        CustomApiPreset("ollama", "Ollama (Local)", CustomApiType.OPENAI_COMPATIBLE, "http://127.0.0.1:11434/v1", "qwen3-coder:30b", apiKeyOptional = true),
        CustomApiPreset("gemini", "Google AI Studio", CustomApiType.GEMINI_NATIVE, "https://generativelanguage.googleapis.com", "gemini-4-hydrogen"),
        CustomApiPreset("anthropic", "Anthropic", CustomApiType.ANTHROPIC_NATIVE, "https://api.anthropic.com/v1", "claude-sonnet-5-6"),
        CustomApiPreset("custom_openai", "Custom OpenAI", CustomApiType.OPENAI_COMPATIBLE, "", "", apiKeyOptional = true),
        CustomApiPreset("custom_gemini", "Custom Gemini", CustomApiType.GEMINI_NATIVE, "", "", apiKeyOptional = false)
    )

    @Volatile
    private var cachedCipher: CredentialCipher? = null

    private fun getCipher(context: Context): CredentialCipher {
        cachedCipher?.let { return it }
        synchronized(this) {
            cachedCipher?.let { return it }
            val fallbackDir = androidx.core.content.ContextCompat.getNoBackupFilesDir(context.applicationContext)
                ?: context.applicationContext.filesDir
            val created = ResilientCredentialCipher(
                fallbackKeyDir = fallbackDir,
                keyAlias = KEYSTORE_ALIAS
            )
            cachedCipher = created
            return created
        }
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
        syncAgySettingsFile(context)
        syncAgyAuthTokens(context)
    }

    fun isActiveAndConfigured(context: Context): Boolean =
        isEnabled(context) && getActiveProfile(context) != null

    fun getActiveProfileId(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_ID, null)?.takeIf { it.isNotBlank() }

    fun setActiveProfileId(context: Context, id: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (id.isNullOrBlank()) remove(KEY_ACTIVE_ID) else putString(KEY_ACTIVE_ID, id)
            }
            .apply()
    }

    fun normalizeBaseUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.trim() ?: return null
        if (host.isEmpty() || host.contains(' ')) return null
        return withScheme.trimEnd('/')
    }

    fun listProfiles(context: Context): List<CustomApiProfile> {
        val encoded = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILES_ENC, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        val json = runCatching {
            val cipherBytes = Base64.decode(encoded, Base64.NO_WRAP)
            val plain = getCipher(context).decrypt(cipherBytes).getOrNull() ?: return emptyList()
            String(plain, Charsets.UTF_8)
        }.getOrNull() ?: return emptyList()
        return parseProfilesJson(json)
    }

    fun getActiveProfile(context: Context): CustomApiProfile? {
        val all = listProfiles(context)
        if (all.isEmpty()) return null
        val id = getActiveProfileId(context)
        return all.firstOrNull { it.id == id } ?: all.first()
    }

    fun saveProfile(context: Context, profile: CustomApiProfile): Result<CustomApiProfile> {
        val cleanUrl = normalizeBaseUrl(profile.baseUrl)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// endpoint URL"))
        val cleanModel = profile.modelId.trim()
        if (cleanModel.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a model ID (e.g. claude-opus-5-6, gpt-6.3-astra, gemini-4-hydrogen)"))
        }
        val cleanName = profile.name.trim().ifEmpty {
            runCatching { URI(cleanUrl).host?.removePrefix("www.") }.getOrNull() ?: profile.apiType.displayName
        }
        val normalized = profile.copy(
            id = profile.id.ifBlank { UUID.randomUUID().toString() },
            name = cleanName,
            baseUrl = cleanUrl,
            apiKey = profile.apiKey.trim(),
            modelId = cleanModel,
            fastModelId = profile.fastModelId.trim(),
            maxOutputTokens = profile.maxOutputTokens.coerceIn(1024, 131072)
        )
        val existing = listProfiles(context)
        val updated = (listOf(normalized) + existing.filterNot { it.id == normalized.id }).take(MAX_PROFILES)
        if (!persistProfiles(context, updated)) {
            return Result.failure(IllegalStateException("Failed to persist encrypted API profile"))
        }
        setActiveProfileId(context, normalized.id)
        return Result.success(normalized)
    }

    fun updateActiveProfileModel(context: Context, newModelId: String): CustomApiProfile? {
        val clean = newModelId.trim()
        if (clean.isEmpty()) return null
        val active = getActiveProfile(context) ?: return null
        if (active.modelId == clean) return active
        return saveProfile(context, active.copy(modelId = clean)).getOrNull()
    }

    fun removeProfile(context: Context, id: String): Boolean {
        val existing = listProfiles(context)
        val kept = existing.filterNot { it.id == id }
        if (kept.size == existing.size) return false
        persistProfiles(context, kept)
        if (getActiveProfileId(context) == id) {
            setActiveProfileId(context, kept.firstOrNull()?.id)
        }
        if (kept.isEmpty() && isEnabled(context)) {
            setEnabled(context, false)
        }
        return true
    }

    private fun parseProfilesJson(raw: String): List<CustomApiProfile> {
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<CustomApiProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val baseUrl = o.optString("baseUrl").trim()
                val modelId = o.optString("modelId").trim()
                if (id.isEmpty() || baseUrl.isEmpty() || modelId.isEmpty()) continue
                list.add(
                    CustomApiProfile(
                        id = id,
                        name = o.optString("name", "Custom API").ifBlank { "Custom API" },
                        apiType = CustomApiType.fromSlug(o.optString("apiType")),
                        baseUrl = baseUrl,
                        apiKey = o.optString("apiKey", ""),
                        modelId = modelId,
                        fastModelId = o.optString("fastModelId", ""),
                        maxOutputTokens = o.optInt("maxOutputTokens", 16384),
                        sendTools = o.optBoolean("sendTools", true),
                        addedAt = o.optLong("addedAt", 0L)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun persistProfiles(context: Context, profiles: List<CustomApiProfile>): Boolean {
        val arr = JSONArray()
        for (p in profiles.take(MAX_PROFILES)) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("apiType", p.apiType.slug)
                    .put("baseUrl", p.baseUrl)
                    .put("apiKey", p.apiKey)
                    .put("modelId", p.modelId)
                    .put("fastModelId", p.fastModelId)
                    .put("maxOutputTokens", p.maxOutputTokens)
                    .put("sendTools", p.sendTools)
                    .put("addedAt", p.addedAt)
            )
        }
        val encrypted = getCipher(context).encrypt(arr.toString().toByteArray(Charsets.UTF_8))
            .getOrElse { return false }
        val encoded = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_PROFILES_ENC, encoded).apply()
        return true
    }

    /**
     * Ensures `~/.gemini/antigravity-cli/settings.json` does NOT have legacy `"modelProvider": "gemini"`
     * set — setting `modelProvider: "gemini"` forces `agy --hub` into `AUTH_MODE_GEMINI_API_KEY`, which
     * returns an empty `GetUserStatus` (`{}`) and breaks the Hub UI. Real Antigravity Hub Custom API Mode
     * runs natively via `CLOUD_CODE_URL` + `USER_INFO_OVERRIDE_URL` + synthetic local OAuth token.
     */
    fun syncAgySettingsFile(context: Context, homeDir: File = File(AntigravityEngine.HOME_DIR)) {
        runCatching {
            val cfgDir = File(homeDir, ".gemini/antigravity-cli")
            val settingsFile = File(cfgDir, "settings.json")
            if (!settingsFile.isFile) return@runCatching
            val root = runCatching { JSONObject(settingsFile.readText(Charsets.UTF_8)) }.getOrNull() ?: return@runCatching
            val currentProvider = root.optString("modelProvider", "")
            if (root.has("modelProvider") && currentProvider == "gemini") {
                root.remove("modelProvider")
                val tmp = File(cfgDir, "settings.json.tmp")
                tmp.writeText(root.toString(2), Charsets.UTF_8)
                runCatching { Os.chmod(tmp.absolutePath, 0b110000000) }
                if (!tmp.renameTo(settingsFile)) {
                    settingsFile.writeText(root.toString(2), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    /**
     * Safely provisions a local synthetic OAuth token (expiry 2099) across all `agy` token paths
     * when Custom API Mode is active so `agy --hub` boots with zero Google account and routes
     * Cloud Code calls to `CLOUD_CODE_URL`.
     * Any existing real Google OAuth tokens are backed up to `~/.agy_bridge/saved_google_oauth/`
     * and automatically restored when Custom API Mode is disabled.
     */
    fun syncAgyAuthTokens(
        context: Context,
        homeDir: File = File(AntigravityEngine.HOME_DIR),
        bridgeToken: String? = null
    ) {
        runCatching {
            val active = isActiveAndConfigured(context)
            val tokenFiles = listOf(
                File(homeDir, ".gemini/antigravity-cli/antigravity-oauth-token"),
                File(homeDir, ".gemini/antigravity-cli/antigravity-oauth-token-unified"),
                File(homeDir, ".gemini/jetski-standalone-oauth-token"),
                File(homeDir, ".gemini/jetski-standalone-oauth-token-unified")
            )
            val backupDir = File(homeDir, ".agy_bridge/saved_google_oauth")

            fun isSynthetic(f: File): Boolean =
                f.isFile && runCatching { f.readText(Charsets.UTF_8).contains(BYOK_TOKEN_PREFIX) }.getOrDefault(false)

            fun writeAtomic0600(target: File, content: String) {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(content, Charsets.UTF_8)
                runCatching { Os.chmod(tmp.absolutePath, 0b110000000) }
                if (!tmp.renameTo(target)) {
                    target.writeText(content, Charsets.UTF_8)
                    runCatching { Os.chmod(target.absolutePath, 0b110000000) }
                    tmp.delete()
                }
            }

            if (active) {
                val bridgeTok = bridgeToken ?: AntigravityEngine.getOrCreateBridgeToken()
                val syntheticJson = JSONObject()
                    .put("access_token", "$BYOK_TOKEN_PREFIX$bridgeTok")
                    .put("token_type", "Bearer")
                    .put("refresh_token", "1//agy-byok-local")
                    .put("expiry", "2099-12-31T23:59:59Z")
                    .toString()
                for (tf in tokenFiles) {
                    if (tf.isFile && !isSynthetic(tf)) {
                        backupDir.mkdirs()
                        runCatching { Os.chmod(backupDir.absolutePath, 0b111000000) }
                        val backupFile = File(backupDir, tf.name)
                        writeAtomic0600(backupFile, tf.readText(Charsets.UTF_8))
                    }
                    writeAtomic0600(tf, syntheticJson)
                }
            } else {
                for (tf in tokenFiles) {
                    val backupFile = File(backupDir, tf.name)
                    if (backupFile.isFile) {
                        val restored = runCatching { backupFile.readText(Charsets.UTF_8) }.getOrNull()
                        if (!restored.isNullOrBlank()) {
                            writeAtomic0600(tf, restored)
                        }
                        runCatching { backupFile.delete() }
                    } else if (isSynthetic(tf)) {
                        runCatching { tf.delete() }
                    }
                }
            }
        }
    }

    fun applyHubEnvOverrides(context: Context?, env: MutableMap<String, String>) {
        // Never set GEMINI_API_KEY / GOOGLE_GEMINI_BASE_URL on agy --hub so it never enters
        // AUTH_MODE_GEMINI_API_KEY (which returns empty GetUserStatus).
        env.remove("GEMINI_API_KEY")
        env.remove("GOOGLE_GEMINI_BASE_URL")
        env.remove("GEMINI_BASE_URL")
        if (context != null && isActiveAndConfigured(context)) {
            val bridgeUrl = "http://127.0.0.1:$BRIDGE_PORT"
            env["CLOUD_CODE_URL"] = bridgeUrl
            env["USER_INFO_OVERRIDE_URL"] = "$bridgeUrl/userinfo"
            val existingNoProxy = env["NO_PROXY"].orEmpty().trim()
            val mergedNoProxy = if (existingNoProxy.isEmpty()) {
                "localhost,127.0.0.1,::1"
            } else if (!existingNoProxy.contains("127.0.0.1")) {
                "$existingNoProxy,localhost,127.0.0.1,::1"
            } else {
                existingNoProxy
            }
            env["NO_PROXY"] = mergedNoProxy
            env["no_proxy"] = mergedNoProxy
        } else {
            env.remove("CLOUD_CODE_URL")
            env.remove("USER_INFO_OVERRIDE_URL")
        }
    }

    fun buildModelsEndpointUrl(apiType: CustomApiType, baseUrl: String): String {
        val clean = baseUrl.trimEnd('/')
        return when (apiType) {
            CustomApiType.OPENAI_COMPATIBLE -> {
                if (clean.endsWith("/models", ignoreCase = true)) clean
                else if (clean.endsWith("/chat/completions", ignoreCase = true)) clean.removeSuffix("/chat/completions") + "/models"
                else "$clean/models"
            }
            CustomApiType.GEMINI_NATIVE -> {
                if (clean.contains("/v1beta") || clean.contains("/v1")) "$clean/models"
                else "$clean/v1beta/models"
            }
            CustomApiType.ANTHROPIC_NATIVE -> {
                if (clean.endsWith("/v1")) "$clean/models" else "$clean/v1/models"
            }
        }
    }

    suspend fun fetchAvailableModels(
        context: Context,
        apiType: CustomApiType,
        rawBaseUrl: String,
        apiKey: String,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 15_000
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeBaseUrl(rawBaseUrl)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid endpoint URL"))
        val urlStr = buildModelsEndpointUrl(apiType, baseUrl)
        var conn: HttpURLConnection? = null
        try {
            val proxy = if (isLoopbackUrl(urlStr)) java.net.Proxy.NO_PROXY else AntigravityProxyManager.getJavaNetProxy(context)
            conn = (URL(urlStr).openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "AntigravityAndroid/CustomAPI")
                val key = apiKey.trim()
                when (apiType) {
                    CustomApiType.OPENAI_COMPATIBLE -> {
                        if (key.isNotEmpty()) setRequestProperty("Authorization", "Bearer $key")
                    }
                    CustomApiType.GEMINI_NATIVE -> {
                        if (key.isNotEmpty()) setRequestProperty("x-goog-api-key", key)
                    }
                    CustomApiType.ANTHROPIC_NATIVE -> {
                        if (key.isNotEmpty()) setRequestProperty("x-api-key", key)
                        setRequestProperty("anthropic-version", "2023-06-01")
                    }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("HTTP $code: ${body.take(180)}"))
            }
            val parsed = parseModelsListResponse(apiType, body)
            if (parsed.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Endpoint returned 0 models"))
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseModelsListResponse(apiType: CustomApiType, body: String): List<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val item = arr.opt(i)
                    when (item) {
                        is String -> item.trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
                        is JSONObject -> (item.optString("id").ifBlank { item.optString("name") })
                            .removePrefix("models/").trim().takeIf { it.isNotEmpty() }?.let { out.add(it) }
                    }
                }
                return@runCatching
            }
            val root = JSONObject(trimmed)
            val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawId = when (apiType) {
                    CustomApiType.GEMINI_NATIVE -> obj.optString("name").ifBlank { obj.optString("id") }
                    else -> obj.optString("id").ifBlank { obj.optString("name") }
                }.removePrefix("models/").trim()
                if (rawId.isNotEmpty()) out.add(rawId)
            }
        }
        return out.sorted()
    }

    suspend fun testConnection(context: Context, profile: CustomApiProfile): CustomApiTestResult =
        withContext(Dispatchers.IO) {
            val startNs = System.nanoTime()
            val res = fetchAvailableModels(context, profile.apiType, profile.baseUrl, profile.apiKey)
            val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            res.fold(
                onSuccess = { models ->
                    val foundSelected = models.any { it.equals(profile.modelId, ignoreCase = true) }
                    val note = if (foundSelected) {
                        "${models.size} models · ${ms}ms · '${profile.modelId}' verified"
                    } else {
                        "${models.size} models · ${ms}ms"
                    }
                    CustomApiTestResult(ok = true, latencyMs = ms, message = note, modelCount = models.size)
                },
                onFailure = { err ->
                    CustomApiTestResult(ok = false, latencyMs = ms, message = err.message ?: "Connection failed")
                }
            )
        }

    internal fun isLoopbackUrl(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase(Locale.US)?.trim('[', ']') }.getOrNull() ?: return false
        return host == "127.0.0.1" || host == "localhost" || host == "::1"
    }
}
