package com.termux.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.termux.R
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Snapshots the live Hub WebView CSS theme (surface, card, bevel border, radius,
 * drop shadow, text, accent) and caches it in SharedPreferences so the floating
 * pillbox and Control Center always match the Hub even before boot or offline.
 */
data class HubThemeSnapshot(
    val surfaceBg: Int,
    val cardBg: Int,
    val borderColor: Int,
    val borderWidthDp: Float,
    val cornerRadiusDp: Float,
    val shadowDp: Float,
    val accentColor: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val isDark: Boolean
) {
    fun toAgyPalette(): AgyPalette = AgyPalette.fromSnapshot(this)

    fun applyToFloatingPill(
        pill: LinearLayout,
        controlsBtn: ImageButton,
        collapseBtn: TextView
    ) {
        val dp = pill.resources.displayMetrics.density
        val palette = toAgyPalette()
        val translucentBg = withAlpha(palette.card, 0.92f)
        val bevelBorder = palette.cardBorder
        val radiusPx = 999f * dp
        val strokePx = (borderWidthDp.coerceIn(1f, 2f) * dp).roundToInt().coerceAtLeast(1)

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(translucentBg)
            setStroke(strokePx, bevelBorder)
        }
        pill.background = bg
        pill.clipToOutline = true
        val elevPx = shadowDp.coerceIn(8f, 18f) * dp
        pill.elevation = elevPx
        pill.translationZ = 2f * dp
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowTint = if (isDark) Color.argb(190, 0, 0, 0) else Color.argb(90, 0, 0, 0)
            pill.outlineAmbientShadowColor = shadowTint
            pill.outlineSpotShadowColor = shadowTint
        }
        controlsBtn.imageTintList = ColorStateList.valueOf(palette.foreground)
        collapseBtn.setTextColor(palette.secondaryForeground)
        pill.findViewById<View>(R.id.pill_divider)?.setBackgroundColor(palette.border)
    }

    fun applyToControlSheet(root: View) {
        applyPaletteToControlSheet(root, toAgyPalette())
    }

    fun applyToAccountRow(row: LinearLayout, label: TextView, isActive: Boolean) {
        val dp = row.resources.displayMetrics.density
        val p = toAgyPalette()
        row.background = p.sidebarRowDrawable(dp, active = isActive)
        label.setTextColor(if (isActive) p.foreground else p.foreground)
    }

    fun applyToPrimaryButton(btn: TextView) {
        val dp = btn.resources.displayMetrics.density
        val p = toAgyPalette()
        btn.background = p.primaryButtonDrawable(dp)
        btn.setTextColor(p.primaryForeground)
    }

    companion object {
        private const val PREFS_NAME = "antigravity_prefs"
        private const val KEY_THEME_JSON = "hub_theme_snapshot_json"

        private val XML_TEXT_PRIMARY_SET = setOf(
            Color.parseColor("#E6EAF0"),
            Color.parseColor("#F2F2F5"),
            Color.parseColor("#EFEFEF")
        )
        private val XML_TEXT_SECONDARY_SET = setOf(
            Color.parseColor("#94A3B8"),
            Color.parseColor("#A0A0AB"),
            Color.parseColor("#737380"),
            Color.parseColor("#9C9C9C"),
            Color.parseColor("#6E6E6E")
        )

        private val PRIMARY_BUTTON_IDS = setOf(
            R.id.sheet_btn_add_account,
            R.id.sheet_btn_restore
        )

        private val ACCENTED_BUTTON_IDS = setOf(
            R.id.sheet_btn_remote_hub,
            R.id.sheet_btn_check_update,
            R.id.sheet_btn_backup_save_as,
            R.id.sheet_btn_lock_now,
            R.id.sheet_btn_donate
        )

        private val SUBTLE_BUTTON_IDS = setOf(
            R.id.sheet_btn_clear_cache,
            R.id.sheet_btn_reinstall_cli,
            R.id.sheet_btn_phantom_fix,
            R.id.sheet_btn_export_diagnostics,
            R.id.sheet_btn_report_bug
        )

        private val SECONDARY_BUTTON_IDS = setOf(
            R.id.sheet_btn_logs,
            R.id.sheet_btn_clear_cache,
            R.id.sheet_btn_check_update,
            R.id.sheet_btn_reinstall_cli,
            R.id.sheet_btn_test_notif,
            R.id.sheet_btn_phantom_fix,
            R.id.sheet_btn_remote_hub,
            R.id.sheet_btn_backup_full,
            R.id.sheet_btn_backup_packages,
            R.id.sheet_btn_backup_workspace,
            R.id.sheet_btn_backup_save_as,
            R.id.sheet_btn_cancel_backup_restore,
            R.id.sheet_btn_change_credential,
            R.id.sheet_btn_lock_now,
            R.id.sheet_btn_export_diagnostics,
            R.id.sheet_btn_report_bug,
            R.id.sheet_btn_donate,
            R.id.btn_proxy_install_core,
            R.id.btn_proxy_import_core,
            R.id.btn_proxy_paste,
            R.id.btn_proxy_scan_qr,
            R.id.btn_proxy_sub,
            R.id.btn_proxy_ping,
            R.id.btn_proxy_refresh_subs,
            R.id.btn_proxy_logs
        )

        private val SELECTOR_ROW_IDS = setOf(
            R.id.row_custom_api,
            R.id.row_app_language,
            R.id.row_font_studio,
            R.id.row_lock_mode,
            R.id.row_lock_timeout,
            R.id.row_idle_sleep
        )

        private val SECTION_CARD_IDS = setOf(
            R.id.card_section_accounts,
            R.id.card_section_display,
            R.id.card_section_security,
            R.id.card_section_power,
            R.id.card_section_proxy,
            R.id.card_section_hub_tools,
            R.id.card_section_backup
        )

        private val MUTED_PANEL_IDS = setOf(
            R.id.metric_tile_app,
            R.id.metric_tile_hub,
            R.id.metric_tile_cli,
            R.id.panel_display_zoom,
            R.id.panel_proxy_status,
            R.id.panel_proxy_core,
            R.id.panel_proxy_advanced,
            R.id.panel_proxy_routing,
            R.id.txt_proxy_quota_banner
        )

        private val QUICK_DOCK_ITEM_IDS = setOf(
            R.id.sheet_btn_reload,
            R.id.sheet_btn_restart,
            R.id.sheet_btn_terminal,
            R.id.sheet_btn_browse_files
        )

        private val DIVIDER_IDS = setOf(
            R.id.sheet_header_divider,
            R.id.dock_div_1,
            R.id.dock_div_2,
            R.id.dock_div_3,
            R.id.div_accounts,
            R.id.div_display,
            R.id.div_security,
            R.id.div_power,
            R.id.div_proxy,
            R.id.div_hub_tools,
            R.id.div_backup
        )

        private val SUMMARY_PILL_IDS = setOf(
            R.id.summary_accounts,
            R.id.summary_display,
            R.id.summary_security,
            R.id.summary_power,
            R.id.summary_proxy,
            R.id.summary_hub_tools,
            R.id.summary_backup
        )

        private val SECTION_ICON_BADGE_IDS = setOf(
            R.id.icon_badge_accounts,
            R.id.icon_badge_display,
            R.id.icon_badge_security,
            R.id.icon_badge_power,
            R.id.icon_badge_proxy,
            R.id.icon_badge_hub_tools,
            R.id.icon_badge_backup
        )

        private val CHEVRON_IDS = setOf(
            R.id.chevron_accounts,
            R.id.chevron_display,
            R.id.chevron_security,
            R.id.chevron_power,
            R.id.chevron_proxy,
            R.id.chevron_hub_tools,
            R.id.chevron_backup
        )

        private val ACCENT_VALUE_IDS = setOf(
            R.id.txt_custom_api_value,
            R.id.txt_app_language_value,
            R.id.txt_font_studio_value,
            R.id.txt_idle_sleep_value,
            R.id.txt_lock_mode_value,
            R.id.txt_lock_timeout_value
        )

        private val MUTED_TEXT_IDS = setOf(
            R.id.sheet_header_version_pill,
            R.id.txt_status_endpoint,
            R.id.txt_status_resources,
            R.id.txt_metric_app_label,
            R.id.txt_metric_hub_label,
            R.id.txt_metric_cli_label,
            R.id.txt_last_backup_info,
            R.id.sheet_txt_app_version,
            R.id.txt_proxy_core_status,
            R.id.txt_proxy_profiles_empty,
            R.id.sheet_backup_status
        )

        /**
         * Applies the complete authentic Antigravity UI (Jetski) design token palette
         * to the redesigned Control Center sheet (works both with and without a cached Hub snapshot).
         */
        fun applyPaletteToControlSheet(root: View, p: AgyPalette) {
            val dp = root.resources.displayMetrics.density
            root.background = p.sheetBackgroundDrawable(dp)
            root.clipToOutline = true

            // No blue/purple gradient hero wash — keep pure neutral top surface
            root.findViewById<View>(R.id.sheet_hero_glow)?.apply {
                background = null
                visibility = View.GONE
            }
            root.findViewById<View>(R.id.sheet_drag_handle)?.background = p.dragHandleDrawable(dp)

            root.findViewById<View>(R.id.sheet_brand_badge)?.background = null
            root.findViewById<ImageView>(R.id.sheet_brand_icon)?.imageTintList =
                ColorStateList.valueOf(p.foreground)
            root.findViewById<TextView>(R.id.sheet_title_text)?.setTextColor(p.foreground)
            root.findViewById<ImageButton>(R.id.sheet_btn_search_toggle)?.apply {
                background = p.headerIconButtonDrawable(dp, active = false)
                imageTintList = ColorStateList.valueOf(p.secondaryForeground)
            }
            root.findViewById<ImageButton>(R.id.sheet_btn_collapse_all)?.apply {
                background = p.headerIconButtonDrawable(dp, active = false)
                imageTintList = ColorStateList.valueOf(p.secondaryForeground)
            }

            // FastPick command filter bar
            root.findViewById<View>(R.id.sheet_fastpick_bar)?.apply {
                background = p.fastPickDrawable(dp, focused = false, elevated = true)
                p.applyFastPickElevation(this, dp, focused = false)
            }
            root.findViewById<ImageView>(R.id.sheet_fastpick_icon)?.imageTintList =
                ColorStateList.valueOf(p.mutedForeground)
            root.findViewById<EditText>(R.id.sheet_fastpick_input)?.apply {
                setTextColor(p.foreground)
                setHintTextColor(p.mutedForeground)
            }
            root.findViewById<TextView>(R.id.sheet_fastpick_count)?.apply {
                background = p.statusPillDrawable(dp, p.secondaryForeground, neutral = true)
                setTextColor(p.secondaryForeground)
            }
            root.findViewById<ImageButton>(R.id.sheet_fastpick_clear)?.imageTintList =
                ColorStateList.valueOf(p.mutedForeground)
            root.findViewById<TextView>(R.id.sheet_fastpick_empty)?.apply {
                background = p.sectionCardDrawable(dp, expanded = false)
                setTextColor(p.secondaryForeground)
            }

            // Component #1: Workspace Status Inset Shell + Pane
            root.findViewById<View>(R.id.card_status_shell)?.background = p.insetShellDrawable(dp)
            root.findViewById<View>(R.id.card_status_pane)?.background = p.insetPaneDrawable(dp)
            root.findViewById<ImageButton>(R.id.btn_status_refresh)?.imageTintList =
                ColorStateList.valueOf(p.secondaryForeground)

            // Component #11: Quick Actions Selection Pill Dock
            root.findViewById<View>(R.id.dock_quick_actions)?.background = p.selectionPillDockDrawable(dp)
            for (dockId in QUICK_DOCK_ITEM_IDS) {
                root.findViewById<View>(dockId)?.background = p.dockTileRippleDrawable(dp)
            }
            listOf(
                R.id.icon_quick_reload,
                R.id.icon_quick_restart,
                R.id.icon_quick_terminal,
                R.id.icon_quick_files
            ).forEach { id ->
                root.findViewById<ImageView>(id)?.imageTintList = ColorStateList.valueOf(p.foreground)
            }
            listOf(
                R.id.label_quick_reload,
                R.id.label_quick_restart,
                R.id.label_quick_terminal,
                R.id.label_quick_files
            ).forEach { id ->
                root.findViewById<TextView>(id)?.setTextColor(p.secondaryForeground)
            }

            // Section cards: clean icons without boxy frames, quiet text summaries
            for (cardId in SECTION_CARD_IDS) {
                root.findViewById<View>(cardId)?.background = p.sectionCardDrawable(dp, expanded = false)
            }
            for (badgeId in SECTION_ICON_BADGE_IDS) {
                val badge = root.findViewById<ViewGroup>(badgeId) ?: continue
                badge.background = null
                val icon = badge.getChildAt(0) as? ImageView
                icon?.imageTintList = ColorStateList.valueOf(p.secondaryForeground)
            }
            for (chevId in CHEVRON_IDS) {
                root.findViewById<ImageView>(chevId)?.imageTintList = ColorStateList.valueOf(p.mutedForeground)
            }
            for (sumId in SUMMARY_PILL_IDS) {
                root.findViewById<TextView>(sumId)?.apply {
                    background = null
                    setTextColor(p.mutedForeground)
                }
            }
            for (panelId in MUTED_PANEL_IDS) {
                root.findViewById<View>(panelId)?.background = p.flatMutedTileDrawable(dp)
            }
            for (divId in DIVIDER_IDS) {
                root.findViewById<View>(divId)?.setBackgroundColor(p.border)
            }

            // Glass Toast Overlay
            root.findViewById<View>(R.id.sheet_glass_toast)?.background = p.glassToastDrawable(dp)
            root.findViewById<TextView>(R.id.sheet_toast_text)?.setTextColor(p.foreground)

            // Style recursive interactive controls (switches, seekbars, buttons, rows, text)
            styleControlViewsRecursively(root, p, dp)
        }

        private fun styleControlViewsRecursively(view: View, p: AgyPalette, dp: Float) {
            if (view !is ViewGroup) return
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                when {
                    child is LinearLayout && child.id in SELECTOR_ROW_IDS -> {
                        child.background = p.mutedTileDrawable(dp, radiusDp = 10f)
                    }
                    child is Switch -> {
                        p.applyToSwitch(child, subtleText = child.id == R.id.switch_notify_foreground)
                    }
                    child is SeekBar -> {
                        child.progressTintList = ColorStateList.valueOf(p.primary)
                        child.progressBackgroundTintList = ColorStateList.valueOf(p.cardBorder)
                        child.thumbTintList = null
                        val thumbSize = (18f * dp).roundToInt()
                        child.thumb = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setSize(thumbSize, thumbSize)
                            setColor(p.primary)
                            setStroke((2f * dp).roundToInt().coerceAtLeast(1), p.card)
                        }
                    }
                    child is TextView && child.id in PRIMARY_BUTTON_IDS -> {
                        child.background = p.primaryButtonDrawable(dp)
                        child.setTextColor(p.primaryForeground)
                    }
                    child is TextView && child.id in SECONDARY_BUTTON_IDS -> {
                        val emphasized = child.id in ACCENTED_BUTTON_IDS
                        child.background = p.secondaryButtonDrawable(dp, emphasized = emphasized)
                        child.setTextColor(
                            when {
                                emphasized -> p.foreground
                                child.id in SUBTLE_BUTTON_IDS -> p.secondaryForeground
                                else -> p.foreground
                            }
                        )
                    }
                    child is TextView -> {
                        if (child.id == R.id.sheet_title_text ||
                            child.id == R.id.sheet_toast_text ||
                            child.id == R.id.sheet_fastpick_count ||
                            child.id == R.id.sheet_fastpick_empty ||
                            child.id in SUMMARY_PILL_IDS ||
                            child.id == R.id.label_quick_reload ||
                            child.id == R.id.label_quick_restart ||
                            child.id == R.id.label_quick_terminal ||
                            child.id == R.id.label_quick_files ||
                            child.id == R.id.zoom_preset_85 ||
                            child.id == R.id.zoom_preset_100 ||
                            child.id == R.id.zoom_preset_115 ||
                            child.id == R.id.zoom_preset_125
                        ) {
                            continue
                        }
                        if (child.id in ACCENT_VALUE_IDS) {
                            child.setTextColor(p.foreground)
                            continue
                        }
                        if (child.id == R.id.txt_webview_zoom_value) {
                            child.background = null
                            child.setTextColor(p.foreground)
                            continue
                        }
                        if (child.id in MUTED_TEXT_IDS) {
                            child.setTextColor(p.mutedForeground)
                            continue
                        }
                        val current = child.currentTextColor
                        val isSecondary = when {
                            current in XML_TEXT_SECONDARY_SET -> true
                            current in XML_TEXT_PRIMARY_SET -> false
                            else -> colorDistance(current, p.secondaryForeground) < colorDistance(current, p.foreground)
                        }
                        child.setTextColor(if (isSecondary) p.secondaryForeground else p.foreground)
                    }
                }
                styleControlViewsRecursively(child, p, dp)
            }
        }

        @Volatile
        private var cachedRawJson: String? = null
        @Volatile
        private var cachedSnapshot: HubThemeSnapshot? = null

        fun load(context: Context): HubThemeSnapshot? {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_THEME_JSON, null) ?: return null
            if (raw == cachedRawJson) {
                cachedSnapshot?.let { return it }
            }
            return runCatching { fromJson(JSONObject(raw)) }.getOrNull()?.also { snap ->
                cachedRawJson = raw
                cachedSnapshot = snap
            }
        }

        fun saveAndParse(context: Context, json: JSONObject): HubThemeSnapshot? {
            val parsed = runCatching { fromJson(json) }.getOrNull() ?: return null
            val serialized = json.toString()
            cachedRawJson = serialized
            cachedSnapshot = parsed
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_THEME_JSON, serialized)
                .apply()
            return parsed
        }

        private fun fromJson(json: JSONObject): HubThemeSnapshot {
            val surface = parseCssColor(json.optString("surfaceBg")) ?: Color.parseColor("#070708")
            // Always derive polarity from the actual rendered surface so a stale or
            // mismatched JS isDark flag can never paint dark text on a dark sheet.
            val dark = isColorDark(surface)
            val defaultCard = if (dark) Color.parseColor("#131316") else Color.parseColor("#FFFFFF")
            val defaultBorder = if (dark) Color.parseColor("#232329") else Color.parseColor("#E4E4E7")
            val defaultTextPri = if (dark) Color.parseColor("#F2F2F5") else Color.parseColor("#0A0A0C")
            val defaultTextSec = if (dark) Color.parseColor("#A0A0AB") else Color.parseColor("#52525B")

            val rawCard = parseCssColor(json.optString("cardBg"))
            val card = if (rawCard != null && isColorDark(rawCard) == dark) rawCard else defaultCard
            val rawBorder = parseCssColor(json.optString("borderColor"))
            val border = if (rawBorder != null && isColorDark(rawBorder) == dark) rawBorder else defaultBorder
            val rawAccent = parseCssColor(json.optString("accentColor"))
            val accent = if (rawAccent != null && isUsableAccent(rawAccent, surface, card)) {
                rawAccent
            } else {
                Color.parseColor("#2F71E3")
            }
            val rawTextPri = parseCssColor(json.optString("textPrimary"))
            val textPri = if (
                rawTextPri != null &&
                contrastRatio(rawTextPri, surface) >= 7.0 &&
                contrastRatio(rawTextPri, card) >= 7.0
            ) rawTextPri else defaultTextPri
            val rawTextSec = parseCssColor(json.optString("textSecondary"))
            val textSec = if (
                rawTextSec != null &&
                contrastRatio(rawTextSec, surface) >= 4.5 &&
                contrastRatio(rawTextSec, card) >= 4.5
            ) rawTextSec else defaultTextSec
            val borderW = json.optDouble("borderWidthDp", 1.0).toFloat().coerceIn(0.5f, 3f)
            val radius = json.optDouble("cornerRadiusDp", 16.0).toFloat().coerceIn(8f, 28f)
            val shadow = json.optDouble("shadowDp", 12.0).toFloat().coerceIn(4f, 24f)
            return HubThemeSnapshot(
                surfaceBg = surface,
                cardBg = card,
                borderColor = border,
                borderWidthDp = borderW,
                cornerRadiusDp = radius,
                shadowDp = shadow,
                accentColor = accent,
                textPrimary = textPri,
                textSecondary = textSec,
                isDark = dark
            )
        }

        private fun relativeLuminance(color: Int): Double {
            fun linearize(c: Int): Double {
                val v = c / 255.0
                return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linearize(Color.red(color)) +
                0.7152 * linearize(Color.green(color)) +
                0.0722 * linearize(Color.blue(color))
        }

        private fun contrastRatio(fg: Int, bg: Int): Double {
            val l1 = relativeLuminance(fg)
            val l2 = relativeLuminance(bg)
            val lighter = maxOf(l1, l2)
            val darker = minOf(l1, l2)
            return (lighter + 0.05) / (darker + 0.05)
        }

        private fun isUsableAccent(color: Int, surfaceBg: Int, cardBg: Int): Boolean {
            val r = Color.red(color)
            val g = Color.green(color)
            val b = Color.blue(color)
            val chroma = maxOf(r, g, b) - minOf(r, g, b)
            if (chroma < 35) return false
            return colorDistance(color, surfaceBg) >= 75 && colorDistance(color, cardBg) >= 60
        }

        private fun colorDistance(a: Int, b: Int): Int {
            return kotlin.math.abs(Color.red(a) - Color.red(b)) +
                kotlin.math.abs(Color.green(a) - Color.green(b)) +
                kotlin.math.abs(Color.blue(a) - Color.blue(b))
        }

        private fun withAlpha(color: Int, alphaFrac: Float): Int {
            val a = (alphaFrac.coerceIn(0f, 1f) * 255f).roundToInt()
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }

        private fun isColorDark(color: Int): Boolean {
            val lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
            return lum < 0.5
        }

        private fun parseCssColor(raw: String?): Int? {
            val s = raw?.trim()?.lowercase() ?: return null
            if (s.isEmpty() || s == "transparent" || s == "none") return null
            if (s.startsWith("#")) {
                return runCatching { Color.parseColor(s) }.getOrNull()
            }
            if (s.startsWith("rgb")) {
                val inner = s.substringAfter("(").substringBefore(")")
                val parts = inner.split(",", "/").map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size >= 3) {
                    val r = parts[0].toFloatOrNull()?.roundToInt()?.coerceIn(0, 255) ?: return null
                    val g = parts[1].toFloatOrNull()?.roundToInt()?.coerceIn(0, 255) ?: return null
                    val b = parts[2].toFloatOrNull()?.roundToInt()?.coerceIn(0, 255) ?: return null
                    val a = if (parts.size >= 4) {
                        ((parts[3].toFloatOrNull() ?: 1f).coerceIn(0f, 1f) * 255f).roundToInt()
                    } else 255
                    if (a == 0) return null
                    return Color.argb(a, r, g, b)
                }
            }
            return null
        }
    }
}
