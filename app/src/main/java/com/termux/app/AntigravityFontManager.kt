package com.termux.app

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap

enum class FontCategory {
    UI_LATIN,
    RTL_PERSIAN,
    CODE_TERMINAL
}

data class AgyFontOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val category: FontCategory,
    val cssFamily: String?,
    val woff2Asset: String?,
    val ttfAsset: String?,
    val previewSample: String
)

enum class LineHeightPreset(val id: String, val cssValue: String, val label: String) {
    COMPACT("compact", "1.38", "Compact"),
    NORMAL("normal", "1.52", "Normal"),
    RELAXED("relaxed", "1.68", "Relaxed");

    companion object {
        fun fromId(id: String?): LineHeightPreset =
            entries.firstOrNull { it.id == id } ?: NORMAL
    }
}

/**
 * Manages Antigravity's typography studio: bundled OFL fonts for WebView Hub,
 * native Control Center/modals, and Embedded Terminal monospace rendering.
 */
object AntigravityFontManager {

    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_UI_FONT = "agy_font_ui"
    private const val KEY_RTL_FONT = "agy_font_rtl"
    private const val KEY_CODE_FONT = "agy_font_code"
    private const val KEY_LINE_HEIGHT = "agy_font_line_height"
    private const val KEY_APPLY_NATIVE = "agy_font_apply_native"

    private const val ASSET_BASE_URL = "https://appassets.androidplatform.net/assets/fonts/"

    const val DEFAULT_UI_FONT_ID = "plus_jakarta"
    const val DEFAULT_RTL_FONT_ID = "vazirmatn"
    const val DEFAULT_CODE_FONT_ID = "jetbrains_mono"

    val UI_FONTS: List<AgyFontOption> = listOf(
        AgyFontOption(
            id = "plus_jakarta",
            displayName = "Plus Jakarta Sans",
            subtitle = "Sleek geometric flagship",
            category = FontCategory.UI_LATIN,
            cssFamily = "AgyPlusJakarta",
            woff2Asset = "PlusJakartaSans.woff2",
            ttfAsset = "PlusJakartaSans.ttf",
            previewSample = "Build faster with Antigravity AI"
        ),
        AgyFontOption(
            id = "outfit",
            displayName = "Outfit",
            subtitle = "Clean rounded geometric",
            category = FontCategory.UI_LATIN,
            cssFamily = "AgyOutfit",
            woff2Asset = "Outfit.woff2",
            ttfAsset = "Outfit.ttf",
            previewSample = "Build faster with Antigravity AI"
        ),
        AgyFontOption(
            id = "inter",
            displayName = "Inter",
            subtitle = "Crisp Swiss interface",
            category = FontCategory.UI_LATIN,
            cssFamily = "AgyInter",
            woff2Asset = "Inter.woff2",
            ttfAsset = "Inter.ttf",
            previewSample = "Build faster with Antigravity AI"
        ),
        AgyFontOption(
            id = "space_grotesk",
            displayName = "Space Grotesk",
            subtitle = "Modern tech neo-grotesque",
            category = FontCategory.UI_LATIN,
            cssFamily = "AgySpaceGrotesk",
            woff2Asset = "SpaceGrotesk.woff2",
            ttfAsset = "SpaceGrotesk.ttf",
            previewSample = "Build faster with Antigravity AI"
        ),
        AgyFontOption(
            id = "dm_sans",
            displayName = "DM Sans",
            subtitle = "Classic Antigravity clean",
            category = FontCategory.UI_LATIN,
            cssFamily = "AgyDMSans",
            woff2Asset = "DMSans-latin.woff2",
            ttfAsset = null,
            previewSample = "Build faster with Antigravity AI"
        ),
        AgyFontOption(
            id = "system",
            displayName = "System Default",
            subtitle = "Android native sans-serif",
            category = FontCategory.UI_LATIN,
            cssFamily = null,
            woff2Asset = null,
            ttfAsset = null,
            previewSample = "Build faster with Antigravity AI"
        )
    )

    val RTL_FONTS: List<AgyFontOption> = listOf(
        AgyFontOption(
            id = "vazirmatn",
            displayName = "Vazirmatn",
            subtitle = "Crisp modern Persian & Arabic",
            category = FontCategory.RTL_PERSIAN,
            cssFamily = "AgyVazirmatnCustom",
            woff2Asset = "Vazirmatn-NL.woff2",
            ttfAsset = "Vazirmatn.ttf",
            previewSample = "ساخت سریع‌تر با هوش مصنوعی آنتی‌گرویتی"
        ),
        AgyFontOption(
            id = "readex_pro",
            displayName = "Readex Pro",
            subtitle = "Sleek geometric RTL",
            category = FontCategory.RTL_PERSIAN,
            cssFamily = "AgyReadexPro",
            woff2Asset = "ReadexPro.woff2",
            ttfAsset = "ReadexPro.ttf",
            previewSample = "ساخت سریع‌تر با هوش مصنوعی آنتی‌گرویتی"
        ),
        AgyFontOption(
            id = "ibm_plex_arabic",
            displayName = "IBM Plex Arabic",
            subtitle = "Editorial technical RTL",
            category = FontCategory.RTL_PERSIAN,
            cssFamily = "AgyIbmPlexArabic",
            woff2Asset = "IBMPlexSansArabic.woff2",
            ttfAsset = "IBMPlexSansArabic.ttf",
            previewSample = "ساخت سریع‌تر با هوش مصنوعی آنتی‌گرویتی"
        ),
        AgyFontOption(
            id = "rubik",
            displayName = "Rubik",
            subtitle = "Soft rounded bilingual",
            category = FontCategory.RTL_PERSIAN,
            cssFamily = "AgyRubik",
            woff2Asset = "Rubik.woff2",
            ttfAsset = "Rubik.ttf",
            previewSample = "ساخت سریع‌تر با هوش مصنوعی آنتی‌گرویتی"
        ),
        AgyFontOption(
            id = "system",
            displayName = "System Default",
            subtitle = "Android native RTL",
            category = FontCategory.RTL_PERSIAN,
            cssFamily = null,
            woff2Asset = null,
            ttfAsset = null,
            previewSample = "ساخت سریع‌تر با هوش مصنوعی آنتی‌گرویتی"
        )
    )

    val CODE_FONTS: List<AgyFontOption> = listOf(
        AgyFontOption(
            id = "jetbrains_mono",
            displayName = "JetBrains Mono",
            subtitle = "Sleek developer monospace",
            category = FontCategory.CODE_TERMINAL,
            cssFamily = "AgyJetBrainsMono",
            woff2Asset = "JetBrainsMono.woff2",
            ttfAsset = "JetBrainsMono.ttf",
            previewSample = "val agy = Hub.connect(\"127.0.0.1:4400\")"
        ),
        AgyFontOption(
            id = "fira_code",
            displayName = "Fira Code",
            subtitle = "Crisp coding ligature mono",
            category = FontCategory.CODE_TERMINAL,
            cssFamily = "AgyFiraCode",
            woff2Asset = "FiraCode.woff2",
            ttfAsset = "FiraCode.ttf",
            previewSample = "val agy = Hub.connect(\"127.0.0.1:4400\")"
        ),
        AgyFontOption(
            id = "system_mono",
            displayName = "System Monospace",
            subtitle = "Android native monospace",
            category = FontCategory.CODE_TERMINAL,
            cssFamily = null,
            woff2Asset = null,
            ttfAsset = null,
            previewSample = "val agy = Hub.connect(\"127.0.0.1:4400\")"
        )
    )

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun getUiFontId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_UI_FONT, DEFAULT_UI_FONT_ID)
            ?.takeIf { id -> UI_FONTS.any { it.id == id } }
            ?: DEFAULT_UI_FONT_ID

    fun setUiFontId(context: Context, id: String) {
        val valid = if (UI_FONTS.any { it.id == id }) id else DEFAULT_UI_FONT_ID
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_UI_FONT, valid).apply()
    }

    fun getRtlFontId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RTL_FONT, DEFAULT_RTL_FONT_ID)
            ?.takeIf { id -> RTL_FONTS.any { it.id == id } }
            ?: DEFAULT_RTL_FONT_ID

    fun setRtlFontId(context: Context, id: String) {
        val valid = if (RTL_FONTS.any { it.id == id }) id else DEFAULT_RTL_FONT_ID
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_RTL_FONT, valid).apply()
    }

    fun getCodeFontId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CODE_FONT, DEFAULT_CODE_FONT_ID)
            ?.takeIf { id -> CODE_FONTS.any { it.id == id } }
            ?: DEFAULT_CODE_FONT_ID

    fun setCodeFontId(context: Context, id: String) {
        val valid = if (CODE_FONTS.any { it.id == id }) id else DEFAULT_CODE_FONT_ID
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_CODE_FONT, valid).apply()
    }

    fun getLineHeightPreset(context: Context): LineHeightPreset =
        LineHeightPreset.fromId(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LINE_HEIGHT, LineHeightPreset.NORMAL.id)
        )

    fun setLineHeightPreset(context: Context, preset: LineHeightPreset) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LINE_HEIGHT, preset.id).apply()
    }

    fun isApplyToNativeUiEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_APPLY_NATIVE, true)

    fun setApplyToNativeUiEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_APPLY_NATIVE, enabled).apply()
    }

    fun getUiFont(context: Context): AgyFontOption =
        UI_FONTS.firstOrNull { it.id == getUiFontId(context) } ?: UI_FONTS.first()

    fun getRtlFont(context: Context): AgyFontOption =
        RTL_FONTS.firstOrNull { it.id == getRtlFontId(context) } ?: RTL_FONTS.first()

    fun getCodeFont(context: Context): AgyFontOption =
        CODE_FONTS.firstOrNull { it.id == getCodeFontId(context) } ?: CODE_FONTS.first()

    fun getConfigKey(context: Context): String =
        "${getUiFontId(context)}:${getRtlFontId(context)}:${getCodeFontId(context)}:${getLineHeightPreset(context).id}"

    fun loadTypeface(context: Context, option: AgyFontOption): Typeface? {
        val asset = option.ttfAsset ?: return null
        typefaceCache[asset]?.let { return it }
        return runCatching {
            Typeface.createFromAsset(context.assets, "fonts/$asset")
        }.getOrNull()?.also { typefaceCache[asset] = it }
    }

    fun resolveTerminalTypeface(context: Context): Typeface =
        loadTypeface(context, getCodeFont(context)) ?: Typeface.MONOSPACE

    fun resolveNativeUiTypeface(context: Context): Typeface? {
        if (!isApplyToNativeUiEnabled(context)) return null
        val isRtl = AntigravityLocaleHelper.isRtlLanguage(
            AntigravityLocaleHelper.resolveEffectiveLanguage(context)
        )
        val primary = if (isRtl) getRtlFont(context) else getUiFont(context)
        return loadTypeface(context, primary)
    }

    fun applyToViewTree(root: View?, context: Context) {
        if (root == null) return
        val uiTf = resolveNativeUiTypeface(context)
        val monoTf = if (isApplyToNativeUiEnabled(context)) resolveTerminalTypeface(context) else null
        if (uiTf == null && monoTf == null) return

        fun walk(v: View) {
            if (v is TextView) {
                val cur = v.typeface
                val style = cur?.style ?: Typeface.NORMAL
                val isMono = cur == Typeface.MONOSPACE || (cur != null && cur.isBold && cur == Typeface.create(Typeface.MONOSPACE, Typeface.BOLD))
                val target = if (isMono) monoTf else uiTf
                if (target != null) {
                    v.setTypeface(target, style)
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
    }

    fun summaryLabel(context: Context): String {
        val isRtl = AntigravityLocaleHelper.isRtlLanguage(
            AntigravityLocaleHelper.resolveEffectiveLanguage(context)
        )
        return if (isRtl) getRtlFont(context).displayName else getUiFont(context).displayName
    }

    fun buildWebViewFontCss(
        uiFont: AgyFontOption,
        rtlFont: AgyFontOption,
        codeFont: AgyFontOption,
        lineHeight: LineHeightPreset
    ): String {
        val sb = StringBuilder()

        fun appendFace(opt: AgyFontOption, unicodeRange: String? = null) {
            val fam = opt.cssFamily ?: return
            val woff2 = opt.woff2Asset ?: return
            sb.append("@font-face{font-family:'").append(fam).append("';src:url('")
                .append(ASSET_BASE_URL).append(woff2)
                .append("') format('woff2');font-weight:100 900;font-style:normal;font-display:swap;")
            if (!unicodeRange.isNullOrBlank()) {
                sb.append("unicode-range:").append(unicodeRange).append(';')
            }
            sb.append("}\n")
        }

        appendFace(uiFont)
        appendFace(
            rtlFont,
            "U+0600-06FF,U+0750-077F,U+08A0-08FF,U+FB50-FDFF,U+FE70-FEFF,U+200C-200F"
        )
        appendFace(codeFont)

        val sansStack = buildList {
            uiFont.cssFamily?.let { add("'$it'") }
            rtlFont.cssFamily?.let { add("'$it'") }
            add("system-ui")
            add("-apple-system")
            add("sans-serif")
        }.joinToString(",")

        val monoStack = buildList {
            codeFont.cssFamily?.let { add("'$it'") }
            add("ui-monospace")
            add("'SFMono-Regular'")
            add("Menlo")
            add("monospace")
        }.joinToString(",")

        sb.append(":root{--agy-font-sans:").append(sansStack)
            .append(";--agy-font-mono:").append(monoStack)
            .append(";--agy-line-height:").append(lineHeight.cssValue).append(";}\n")

        if (uiFont.cssFamily != null || rtlFont.cssFamily != null) {
            sb.append("html,body,button,input,textarea,select{font-family:var(--agy-font-sans) !important;}\n")
        }
        if (codeFont.cssFamily != null) {
            sb.append("pre,code,kbd,samp,.monaco-editor,.xterm{font-family:var(--agy-font-mono) !important;}\n")
        }
        sb.append("p,li,.prose,[class*='message-content'],[class*='message-body']{line-height:var(--agy-line-height) !important;}\n")
        return sb.toString()
    }

    fun buildWebViewFontJs(context: Context): String {
        val css = buildWebViewFontCss(
            uiFont = getUiFont(context),
            rtlFont = getRtlFont(context),
            codeFont = getCodeFont(context),
            lineHeight = getLineHeightPreset(context)
        )
        val escaped = css
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return """
            (function(){
                try {
                    var id = 'agy-font-studio-style';
                    var el = document.getElementById(id);
                    if (!el) {
                        el = document.createElement('style');
                        el.id = id;
                        (document.head || document.documentElement).appendChild(el);
                    }
                    el.textContent = "$escaped";
                } catch(e) {}
            })();
        """.trimIndent()
    }
}
