package com.termux.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class RemoteHubProfile(
    val id: String,
    val name: String,
    val url: String,
    val lastUsedAt: Long = 0L
)

/**
 * Persists named Remote / Custom Hub endpoint profiles in SharedPreferences.
 */
object RemoteHubProfileStore {
    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_PROFILES_JSON = "remote_hub_profiles_json"
    private const val MAX_PROFILES = 20

    fun listProfiles(context: Context): List<RemoteHubProfile> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILES_JSON, null)
        return parseProfilesJson(raw)
    }

    fun saveProfile(
        context: Context,
        name: String,
        url: String,
        nowMs: Long = System.currentTimeMillis()
    ): RemoteHubProfile? {
        val normalized = AntigravityEngine.normalizeCustomHubUrl(url) ?: return null
        val existing = listProfiles(context)
        val (saved, updated) = upsertProfile(existing, name, normalized, nowMs)
        persist(context, updated)
        return saved
    }

    fun removeProfile(context: Context, id: String): Boolean {
        val existing = listProfiles(context)
        val filtered = existing.filterNot { it.id == id }
        if (filtered.size == existing.size) return false
        persist(context, filtered)
        return true
    }

    fun updateProfile(
        context: Context,
        id: String,
        name: String,
        url: String
    ): RemoteHubProfile? {
        val normalized = AntigravityEngine.normalizeCustomHubUrl(url) ?: return null
        val existing = listProfiles(context)
        val idx = existing.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val cleanName = name.trim().ifBlank {
            AntigravityEngine.extractOrigin(normalized)
                ?.removePrefix("https://")
                ?.removePrefix("http://")
                ?: normalized
        }
        val edited = existing[idx].copy(name = cleanName, url = normalized)
        val updated = existing.mapIndexed { i, p -> if (i == idx) edited else p }
            .filterIndexed { i, p -> i == idx || !p.url.equals(normalized, ignoreCase = true) }
        persist(context, updated)
        return edited
    }

    internal fun upsertProfile(
        existing: List<RemoteHubProfile>,
        name: String,
        normalizedUrl: String,
        nowMs: Long
    ): Pair<RemoteHubProfile, List<RemoteHubProfile>> {
        val cleanName = name.trim().ifBlank {
            AntigravityEngine.extractOrigin(normalizedUrl)
                ?.removePrefix("https://")
                ?.removePrefix("http://")
                ?: normalizedUrl
        }
        val match = existing.firstOrNull { it.url.equals(normalizedUrl, ignoreCase = true) }
        val saved = RemoteHubProfile(
            id = match?.id ?: UUID.randomUUID().toString(),
            name = cleanName,
            url = normalizedUrl,
            lastUsedAt = nowMs
        )
        val updated = (listOf(saved) + existing.filterNot { it.id == saved.id || it.url.equals(normalizedUrl, ignoreCase = true) })
            .sortedByDescending { it.lastUsedAt }
            .take(MAX_PROFILES)
        return saved to updated
    }

    internal fun parseProfilesJson(raw: String?): List<RemoteHubProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<RemoteHubProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                val url = obj.optString("url").trim()
                val lastUsedAt = obj.optLong("lastUsedAt", 0L)
                if (id.isNotEmpty() && url.isNotEmpty()) {
                    list.add(RemoteHubProfile(id = id, name = name.ifEmpty { url }, url = url, lastUsedAt = lastUsedAt))
                }
            }
            list.sortedByDescending { it.lastUsedAt }
        }.getOrDefault(emptyList())
    }

    internal fun serializeProfilesJson(profiles: List<RemoteHubProfile>): String {
        val arr = JSONArray()
        for (p in profiles.take(MAX_PROFILES)) {
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("url", p.url)
                    put("lastUsedAt", p.lastUsedAt)
                }
            )
        }
        return arr.toString()
    }

    private fun persist(context: Context, profiles: List<RemoteHubProfile>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES_JSON, serializeProfilesJson(profiles))
            .apply()
    }
}
