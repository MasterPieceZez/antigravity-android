package com.termux.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class QuickSnippet(
    val id: String,
    val title: String,
    val body: String,
    val builtIn: Boolean = false
)

/**
 * Stores reusable Prompt Snippets (for 1-tap insertion into Hub chat composer)
 * and Terminal Command Snippets (for Terminal 2.0).
 */
object SnippetStore {

    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_TERMINAL_SNIPPETS = "agy_terminal_snippets_v1"
    private const val KEY_PROMPT_SNIPPETS = "agy_prompt_snippets_v1"

    val DEFAULT_TERMINAL_SNIPPETS: List<QuickSnippet> = listOf(
        QuickSnippet("def_git_st", "git status", "git status\n", builtIn = true),
        QuickSnippet("def_git_diff", "git diff", "git diff --stat\n", builtIn = true),
        QuickSnippet("def_agy_ver", "agy --version", "agy --version\n", builtIn = true),
        QuickSnippet("def_ls", "ls -la", "ls -la\n", builtIn = true),
        QuickSnippet("def_pkg_up", "pkg upgrade", "pkg update && pkg upgrade -y\n", builtIn = true),
        QuickSnippet("def_disk", "df -h", "df -h\n", builtIn = true)
    )

    val DEFAULT_PROMPT_SNIPPETS: List<QuickSnippet> = listOf(
        QuickSnippet("def_p_fix", "Fix & explain bug", "Find the root cause of this bug, fix it cleanly, and explain what went wrong.", builtIn = true),
        QuickSnippet("def_p_fa", "Explain in Persian", "این کد/موضوع را به فارسی ساده و مرحله‌به‌مرحله توضیح بده:", builtIn = true),
        QuickSnippet("def_p_review", "Code review", "Review these changes for bugs, edge cases, performance issues, and security risks.", builtIn = true),
        QuickSnippet("def_p_refactor", "Refactor cleanly", "Refactor this code for readability and maintainability without changing behavior.", builtIn = true)
    )

    fun listTerminalSnippets(context: Context): List<QuickSnippet> =
        readCustom(context, KEY_TERMINAL_SNIPPETS) + DEFAULT_TERMINAL_SNIPPETS

    fun addTerminalSnippet(context: Context, title: String, command: String): QuickSnippet? {
        val t = title.trim()
        val c = command.trim()
        if (t.isEmpty() || c.isEmpty()) return null
        val item = QuickSnippet(UUID.randomUUID().toString(), t, c, builtIn = false)
        val cur = readCustom(context, KEY_TERMINAL_SNIPPETS)
        saveCustom(context, KEY_TERMINAL_SNIPPETS, listOf(item) + cur.take(29))
        return item
    }

    fun removeTerminalSnippet(context: Context, id: String): Boolean {
        val cur = readCustom(context, KEY_TERMINAL_SNIPPETS)
        val kept = cur.filterNot { it.id == id }
        if (kept.size == cur.size) return false
        saveCustom(context, KEY_TERMINAL_SNIPPETS, kept)
        return true
    }

    fun listPromptSnippets(context: Context): List<QuickSnippet> =
        readCustom(context, KEY_PROMPT_SNIPPETS) + DEFAULT_PROMPT_SNIPPETS

    fun addPromptSnippet(context: Context, title: String, prompt: String): QuickSnippet? {
        val t = title.trim()
        val p = prompt.trim()
        if (t.isEmpty() || p.isEmpty()) return null
        val item = QuickSnippet(UUID.randomUUID().toString(), t, p, builtIn = false)
        val cur = readCustom(context, KEY_PROMPT_SNIPPETS)
        saveCustom(context, KEY_PROMPT_SNIPPETS, listOf(item) + cur.take(29))
        return item
    }

    fun removePromptSnippet(context: Context, id: String): Boolean {
        val cur = readCustom(context, KEY_PROMPT_SNIPPETS)
        val kept = cur.filterNot { it.id == id }
        if (kept.size == cur.size) return false
        saveCustom(context, KEY_PROMPT_SNIPPETS, kept)
        return true
    }

    private fun readCustom(context: Context, key: String): List<QuickSnippet> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<QuickSnippet>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val title = o.optString("title").trim()
                val body = o.optString("body")
                if (id.isNotEmpty() && title.isNotEmpty() && body.isNotEmpty()) {
                    list.add(QuickSnippet(id, title, body, builtIn = false))
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun saveCustom(context: Context, key: String, items: List<QuickSnippet>) {
        val arr = JSONArray()
        for (it in items) {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("body", it.body)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(key, arr.toString()).apply()
    }
}
