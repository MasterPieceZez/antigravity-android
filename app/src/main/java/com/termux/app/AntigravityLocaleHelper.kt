package com.termux.app

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Manages the unified in-app and Hub language preference across both Android resources
 * (via AppCompatDelegate + Configuration context wrapping) and the Antigravity Hub WebView.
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

    @JvmStatic
    fun normalizeTag(tag: String?): String = when (tag?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT)) {
        "en", "en-us", "en-gb" -> LOCALE_EN
        "fa", "fa-ir" -> LOCALE_FA
        "ru", "ru-ru" -> LOCALE_RU
        "zh-cn", "zh-hans", "zh-hans-cn", "zh" -> LOCALE_ZH_CN
        "ar", "ar-sa", "ar-eg", "ar-ae" -> LOCALE_AR
        "es", "es-es", "es-mx", "es-419" -> LOCALE_ES
        "tr", "tr-tr" -> LOCALE_TR
        "he", "he-il", "iw", "iw-il" -> LOCALE_HE
        "hi", "hi-in" -> LOCALE_HI
        else -> {
            val base = tag?.trim()?.replace('_', '-')?.substringBefore('-')?.lowercase(Locale.ROOT)
            when (base) {
                "en" -> LOCALE_EN
                "fa" -> LOCALE_FA
                "ru" -> LOCALE_RU
                "zh" -> LOCALE_ZH_CN
                "ar" -> LOCALE_AR
                "es" -> LOCALE_ES
                "tr" -> LOCALE_TR
                "he", "iw" -> LOCALE_HE
                "hi" -> LOCALE_HI
                else -> LOCALE_SYSTEM
            }
        }
    }

    @JvmStatic
    fun isRtlLanguage(tag: String?): Boolean = when (normalizeTag(tag)) {
        LOCALE_FA, LOCALE_AR, LOCALE_HE -> true
        else -> false
    }

    @JvmStatic
    fun getSelectedLanguage(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_APP_LOCALE)) {
            return normalizeTag(prefs.getString(KEY_APP_LOCALE, LOCALE_SYSTEM))
        }
        return if (AntigravityJsBridge.isPersianUiEnabled(prefs)) LOCALE_FA else LOCALE_SYSTEM
    }

    /**
     * Resolves the effective language tag for UI and Hub translation.
     * When "System Default" is selected, resolves to the device locale if supported, else "en".
     */
    @JvmStatic
    fun resolveEffectiveLanguage(context: Context): String {
        val selected = getSelectedLanguage(context)
        if (selected.isNotBlank()) return selected
        val systemLocale = context.resources.configuration.locales.let { list ->
            if (!list.isEmpty) list[0] else Locale.getDefault()
        }
        val normalized = normalizeTag(systemLocale?.toLanguageTag() ?: systemLocale?.language)
        return normalized.ifBlank { LOCALE_EN }
    }

    @JvmStatic
    fun setSelectedLanguage(context: Context, tag: String) {
        val normalized = normalizeTag(tag)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LOCALE, normalized)
            .apply()
        applyLocaleTag(normalized)
    }

    @JvmStatic
    fun applySavedLocale(context: Context) {
        applyLocaleTag(getSelectedLanguage(context))
    }

    /**
     * Wraps an Activity base context with the user's saved locale configuration so that
     * all Android resources (Control Center, dialogs, menus, terminal, settings, help)
     * switch reliably across all Android versions and custom ROMs.
     */
    @JvmStatic
    fun wrapContext(base: Context): Context {
        val tag = getSelectedLanguage(base)
        if (tag.isBlank()) return base
        val locale = localeForTag(tag) ?: return base
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    @JvmStatic
    fun localeForTag(tag: String): Locale? {
        val normalized = normalizeTag(tag)
        if (normalized.isBlank()) return null
        return when (normalized) {
            LOCALE_ZH_CN -> Locale.SIMPLIFIED_CHINESE
            else -> Locale.forLanguageTag(normalized)
        }
    }

    internal fun buildLocaleList(tag: String): LocaleListCompat =
        if (tag.isBlank()) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(tag)

    private fun applyLocaleTag(tag: String) {
        val normalized = normalizeTag(tag)
        localeForTag(normalized)?.let { Locale.setDefault(it) }
        val target = buildLocaleList(normalized)
        if (AppCompatDelegate.getApplicationLocales() != target) {
            AppCompatDelegate.setApplicationLocales(target)
        }
    }
}
