package com.termux.app

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Manages the in-app language preference via AppCompatDelegate.setApplicationLocales().
 */
object AntigravityLocaleHelper {
    const val PREFS_NAME = "antigravity_prefs"
    const val KEY_APP_LOCALE = "app_locale"
    const val LOCALE_SYSTEM = ""
    const val LOCALE_EN = "en"
    const val LOCALE_FA = "fa"
    const val LOCALE_RU = "ru"
    const val LOCALE_ZH_CN = "zh-CN"
    const val LOCALE_AR = "ar"
    const val LOCALE_ES = "es"
    const val LOCALE_TR = "tr"
    const val LOCALE_HE = "he"
    const val LOCALE_HI = "hi"

    fun normalizeTag(tag: String?): String = when (tag?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT)) {
        "en" -> LOCALE_EN
        "fa" -> LOCALE_FA
        "ru" -> LOCALE_RU
        "zh-cn", "zh-hans", "zh" -> LOCALE_ZH_CN
        "ar" -> LOCALE_AR
        "es" -> LOCALE_ES
        "tr" -> LOCALE_TR
        "he", "iw" -> LOCALE_HE
        "hi" -> LOCALE_HI
        else -> LOCALE_SYSTEM
    }

    fun getSelectedLanguage(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_APP_LOCALE)) {
            return normalizeTag(prefs.getString(KEY_APP_LOCALE, LOCALE_SYSTEM))
        }
        return if (AntigravityJsBridge.isPersianUiEnabled(prefs)) LOCALE_FA else LOCALE_SYSTEM
    }

    fun setSelectedLanguage(context: Context, tag: String) {
        val normalized = normalizeTag(tag)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LOCALE, normalized)
            .apply()
        applyLocaleTag(normalized)
    }

    fun applySavedLocale(context: Context) {
        applyLocaleTag(getSelectedLanguage(context))
    }

    internal fun buildLocaleList(tag: String): LocaleListCompat =
        if (tag.isBlank()) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(tag)

    private fun applyLocaleTag(tag: String) {
        val target = buildLocaleList(normalizeTag(tag))
        if (AppCompatDelegate.getApplicationLocales() != target) {
            AppCompatDelegate.setApplicationLocales(target)
        }
    }
}
