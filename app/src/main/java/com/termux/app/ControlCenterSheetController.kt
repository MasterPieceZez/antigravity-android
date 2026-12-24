package com.termux.app

import android.animation.Animator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.termux.BuildConfig
import com.termux.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Builds and wires the redesigned Antigravity UI (Jetski) Control Center BottomSheetDialog
 * with authentic design tokens, inset status shell + live metric grid, FastPick command/settings
 * filter, physics-driven accordion & micro-animations, and QoL shortcuts.
 */
class ControlCenterSheetController(
    private val activity: AppCompatActivity,
    private val prefsName: String,
    private val keyKeepScreenOn: String,
    private val keyCpuWakeLock: String,
    private val accountManager: AntigravityAccountManager,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onApplyKeepScreenOn(enabled: Boolean)
        fun onApplyCpuWakeLock(enabled: Boolean)
        fun onApplyBidiRtl(enabled: Boolean)
        fun onApplyFloatingPillMode(enabled: Boolean)
        fun onApplyPullToRefresh(enabled: Boolean)
        fun onApplyWebViewTextZoom(zoomPercent: Int)
        fun onSendTestNotification()
        fun onAddAccount()
        fun onSwitchAccount(account: AccountProfile)
        fun onToggleRegionBypass(enabled: Boolean, onReverted: () -> Unit)
        fun onStartInAppUpdate(info: UpdateReleaseInfo)
        fun onReloadWebView()
        fun onRestartHub()
        fun onToggleTerminal()
        fun onShowLogs()
        fun onClearWebViewCache()
        fun onReinstallCliConfirmed()
        fun onConfigureRemoteHub()
        fun onBrowseFiles()
        fun isWakeLockHeld(): Boolean
        fun onAppLanguageChanged(localeTag: String)
        fun onRunBackup(mode: BackupMode, progressBar: ProgressBar, statusText: TextView)
        fun onSaveBackupAs(mode: BackupMode, progressBar: ProgressBar, statusText: TextView)
        fun onCancelBackupRestore()
        fun onPromptRestore(progressBar: ProgressBar, statusText: TextView, dialog: BottomSheetDialog)
        fun onCopyText(label: String, text: String)
        fun onOpenDonateWallet(uri: Uri)
        fun onVerifyCurrentLock(onVerified: () -> Unit)
        fun onSetupNumericPin(onConfigured: () -> Unit)
        fun onSetupPattern(onConfigured: () -> Unit)
        fun onTriggerBiometricVerify(allowDeviceCredential: Boolean, onError: (String) -> Unit, onVerified: () -> Unit)
        fun onLockNow()
        fun onApplyRecentsPrivacy(enabled: Boolean)
        fun onExportDiagnostics()
        fun onScanProxyQr(onScanned: (String) -> Unit)
        fun onImportProxyCoreFile(onImported: (Result<String>) -> Unit)
        fun onProxyHubRoutingChanged()
        fun onSheetDismissed(dialog: BottomSheetDialog)
    }

    private data class DropdownSection(
        val card: View,
        val iconBadge: View,
        val iconView: ImageView,
        val header: View,
        val body: View,
        val chevron: View,
        val summary: TextView?,
        val keywords: String
    )

    companion object {
        private val ZOOM_PRESETS = intArrayOf(85, 100, 115, 125)

        internal fun matchesFastPickQuery(
            rawQuery: String,
            titleText: String,
            keywords: String,
            bodyText: String
        ): Boolean {
            val q = rawQuery.trim().lowercase()
            if (q.isEmpty()) return true
            val terms = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (terms.isEmpty()) return true
            val haystack = buildString {
                append(titleText.lowercase()).append(' ')
                append(keywords.lowercase()).append(' ')
                append(bodyText.lowercase())
            }
            return terms.all { haystack.contains(it) }
        }

        private fun collectTextFromTree(view: View): String {
            val sb = StringBuilder()
            fun walk(v: View) {
                if (v is TextView) {
                    val t = v.text?.toString()
                    if (!t.isNullOrBlank()) sb.append(t).append(' ')
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
            }
            walk(view)
            return sb.toString()
        }
    }

    fun show() {
        if (activity.isFinishing || activity.isDestroyed) return
        val dialog = BottomSheetDialog(activity, R.style.Theme_Antigravity_BottomSheet)
        val view = activity.layoutInflater.inflate(R.layout.bottom_sheet_antigravity_controls, null)
        val palette = AgyPalette.resolve(activity)
        val dp = activity.resources.displayMetrics.density
        HubThemeSnapshot.applyPaletteToControlSheet(view, palette)
        dialog.setContentView(view)

        val prefs = activity.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val sheetScroll = view.findViewById<NestedScrollView>(R.id.sheet_scroll_view)
        val sheetRoot = view.findViewById<ViewGroup>(R.id.sheet_root_content)

        // In-sheet .surface-glass Toast helper
        val glassToast = view.findViewById<View>(R.id.sheet_glass_toast)
        val glassToastDot = view.findViewById<View>(R.id.sheet_toast_dot)
        val glassToastText = view.findViewById<TextView>(R.id.sheet_toast_text)
        fun showGlassToast(msg: String, dotColor: Int = palette.success) {
            if (activity.isFinishing || activity.isDestroyed) return
            ControlCenterMotion.showInSheetToast(glassToast, glassToastText, glassToastDot, msg, dotColor)
        }

        // Top Header Bar
        val headerVersionPill = view.findViewById<TextView>(R.id.sheet_header_version_pill)
        headerVersionPill.text = "v${BuildConfig.VERSION_NAME}"
        headerVersionPill.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            AntigravityDialogHelper.showChangelogDialog(activity)
        }
        val btnCollapseAll = view.findViewById<ImageButton>(R.id.sheet_btn_collapse_all)
        val btnSearchToggle = view.findViewById<ImageButton>(R.id.sheet_btn_search_toggle)
        ControlCenterMotion.attachPressScale(btnCollapseAll, 0.92f)
        ControlCenterMotion.attachPressScale(btnSearchToggle, 0.92f)

        // Status Inset Shell Views
        val cardStatusShell = view.findViewById<View>(R.id.card_status_shell)
        val cardStatusPane = view.findViewById<View>(R.id.card_status_pane)
        val txtEndpoint = view.findViewById<TextView>(R.id.txt_status_endpoint)
        val badgeHubLive = view.findViewById<TextView>(R.id.badge_hub_live)
        val btnStatusRefresh = view.findViewById<ImageButton>(R.id.btn_status_refresh)
        val dotEngine = view.findViewById<View>(R.id.dot_engine)
        val txtEngine = view.findViewById<TextView>(R.id.txt_status_engine)
        val dotHub = view.findViewById<View>(R.id.dot_hub)
        val dotHubPing = view.findViewById<View>(R.id.dot_hub_ping)
        val txtHub = view.findViewById<TextView>(R.id.txt_status_hub)
        val txtMetricApp = view.findViewById<TextView>(R.id.txt_metric_app_val)
        val txtMetricHub = view.findViewById<TextView>(R.id.txt_metric_hub_val)
        val txtMetricCli = view.findViewById<TextView>(R.id.txt_metric_cli_val)
        val metricTiles = listOf<View>(
            view.findViewById(R.id.metric_tile_app),
            view.findViewById(R.id.metric_tile_hub),
            view.findViewById(R.id.metric_tile_cli)
        )
        val dockQuickActions = view.findViewById<View>(R.id.dock_quick_actions)

        // Start subtle skeleton pulse until first live resource snapshot resolves
        var skeletonAnims: List<Animator> = ControlCenterMotion.startSkeletonPulse(metricTiles)
        var firstMetricsLoaded = false
        var latestStatusCopySummary = "Antigravity v${BuildConfig.VERSION_NAME}"

        dotEngine.background = palette.ovalDrawable(palette.mutedForeground)
        dotHub.background = palette.ovalDrawable(palette.mutedForeground)
        dotHubPing.background = palette.ovalDrawable(palette.success)

        // Section Summaries
        val summaryAccounts = view.findViewById<TextView>(R.id.summary_accounts)
        val summaryDisplay = view.findViewById<TextView>(R.id.summary_display)
        val summarySecurity = view.findViewById<TextView>(R.id.summary_security)
        val summaryPower = view.findViewById<TextView>(R.id.summary_power)
        val summaryProxy = view.findViewById<TextView>(R.id.summary_proxy)
        val summaryHubTools = view.findViewById<TextView>(R.id.summary_hub_tools)
        val summaryBackup = view.findViewById<TextView>(R.id.summary_backup)

        fun styleSummaryPill(pill: TextView, semanticColor: Int? = null) {
            if (semanticColor != null) {
                pill.background = palette.statusPillDrawable(dp, semanticColor, neutral = false)
                pill.setTextColor(semanticColor)
            } else {
                pill.background = palette.statusPillDrawable(dp, palette.secondaryForeground, neutral = true)
                pill.setTextColor(palette.secondaryForeground)
            }
        }

        val sections = listOf(
            DropdownSection(
                card = view.findViewById(R.id.card_section_accounts),
                iconBadge = view.findViewById(R.id.icon_badge_accounts),
                iconView = view.findViewById(R.id.icon_accounts),
                header = view.findViewById(R.id.header_accounts),
                body = view.findViewById(R.id.body_accounts),
                chevron = view.findViewById(R.id.chevron_accounts),
                summary = summaryAccounts,
                keywords = "accounts google quota switch login sign in region bypass email"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_display),
                iconBadge = view.findViewById(R.id.icon_badge_display),
                iconView = view.findViewById(R.id.icon_display),
                header = view.findViewById(R.id.header_display),
                body = view.findViewById(R.id.body_display),
                chevron = view.findViewById(R.id.chevron_display),
                summary = summaryDisplay,
                keywords = "display language locale rtl bidi persian floating pill pull refresh zoom scale text"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_security),
                iconBadge = view.findViewById(R.id.icon_badge_security),
                iconView = view.findViewById(R.id.icon_security),
                header = view.findViewById(R.id.header_security),
                body = view.findViewById(R.id.body_security),
                chevron = view.findViewById(R.id.chevron_security),
                summary = summarySecurity,
                keywords = "security app lock pin pattern biometric fingerprint face timeout recents privacy"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_power),
                iconBadge = view.findViewById(R.id.icon_badge_power),
                iconView = view.findViewById(R.id.icon_power),
                header = view.findViewById(R.id.header_power),
                body = view.findViewById(R.id.body_power),
                chevron = view.findViewById(R.id.chevron_power),
                summary = summaryPower,
                keywords = "power alerts battery wakelock cpu screen awake idle sleep notification notify"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_proxy),
                iconBadge = view.findViewById(R.id.icon_badge_proxy),
                iconView = view.findViewById(R.id.icon_proxy),
                header = view.findViewById(R.id.header_proxy),
                body = view.findViewById(R.id.body_proxy),
                chevron = view.findViewById(R.id.chevron_proxy),
                summary = summaryProxy,
                keywords = "v2ray xray proxy vpn vless vmess trojan shadowsocks ss qr subscription ping latency routing"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_hub_tools),
                iconBadge = view.findViewById(R.id.icon_badge_hub_tools),
                iconView = view.findViewById(R.id.icon_hub_tools),
                header = view.findViewById(R.id.header_hub_tools),
                body = view.findViewById(R.id.body_hub_tools),
                chevron = view.findViewById(R.id.chevron_hub_tools),
                summary = summaryHubTools,
                keywords = "hub remote custom logs cache update reinstall cli phantom android 12 diagnostics beta bug report"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_backup),
                iconBadge = view.findViewById(R.id.icon_badge_backup),
                iconView = view.findViewById(R.id.icon_backup),
                header = view.findViewById(R.id.header_backup),
                body = view.findViewById(R.id.body_backup),
                chevron = view.findViewById(R.id.chevron_backup),
                summary = summaryBackup,
                keywords = "backup restore offline tar zst packages workspace save export import accounts"
            )
        )

        val expandedState = mutableSetOf<DropdownSection>()

        fun updateCollapseAllButton() {
            val anyOpen = expandedState.isNotEmpty()
            if (anyOpen && btnCollapseAll.visibility != View.VISIBLE) {
                btnCollapseAll.visibility = View.VISIBLE
                if (ControlCenterMotion.animationsEnabled(activity)) {
                    btnCollapseAll.alpha = 0f
                    btnCollapseAll.scaleX = 0.85f
                    btnCollapseAll.scaleY = 0.85f
                    btnCollapseAll.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(180L)
                        .setInterpolator(ControlCenterMotion.EASE_EXPO_OUT)
                        .start()
                }
            } else if (!anyOpen && btnCollapseAll.visibility == View.VISIBLE) {
                if (ControlCenterMotion.animationsEnabled(activity)) {
                    btnCollapseAll.animate()
                        .alpha(0f)
                        .scaleX(0.85f)
                        .scaleY(0.85f)
                        .setDuration(140L)
                        .setInterpolator(ControlCenterMotion.EASE_CUBIC_OUT)
                        .withEndAction { btnCollapseAll.visibility = View.GONE }
                        .start()
                } else {
                    btnCollapseAll.visibility = View.GONE
                }
            }
        }

        fun setSectionExpanded(
            target: DropdownSection,
            expand: Boolean,
            animate: Boolean = true,
            scrollIntoView: Boolean = animate
        ) {
            val currentlyOpen = target in expandedState
            if (currentlyOpen == expand && (target.body.isVisible == expand)) return
            if (expand) expandedState.add(target) else expandedState.remove(target)

            target.card.background = palette.sectionCardDrawable(dp, expanded = expand)
            target.iconBadge.background = palette.iconBadgeDrawable(dp, active = expand)
            target.iconView.imageTintList = ColorStateList.valueOf(
                if (expand) palette.primary else palette.secondaryForeground
            )

            ControlCenterMotion.animateAccordion(
                body = target.body,
                chevron = target.chevron,
                summaryView = target.summary,
                expand = expand,
                animate = animate
            ) {
                if (expand && scrollIntoView && sheetScroll != null && !activity.isFinishing && !activity.isDestroyed) {
                    target.body.post {
                        val scrollRect = android.graphics.Rect()
                        sheetScroll.getDrawingRect(scrollRect)
                        if (scrollRect.isEmpty) return@post
                        val cardBottomInScroll = target.card.bottom + sheetRoot.paddingBottom
                        val visibleBottom = scrollRect.bottom
                        val overflow = cardBottomInScroll - visibleBottom
                        if (overflow > 0) {
                            val headerTopInScroll = target.card.top
                            val maxAllowedShift = (headerTopInScroll - sheetScroll.scrollY - (12 * dp).toInt()).coerceAtLeast(0)
                            val scrollDelta = overflow.coerceAtMost(maxAllowedShift)
                            if (scrollDelta > 0) {
                                sheetScroll.smoothScrollBy(0, scrollDelta)
                            }
                        }
                    }
                }
            }
            updateCollapseAllButton()
        }

        for (sec in sections) {
            sec.header.setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                setSectionExpanded(sec, expand = sec !in expandedState, animate = true)
            }
        }

        btnCollapseAll.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            val openSnapshot = expandedState.toList()
            for (sec in openSnapshot) {
                setSectionExpanded(sec, expand = false, animate = true)
            }
        }

        // FastPick Command & Settings Filter (.agy-fastpick)
        val fastPickBar = view.findViewById<View>(R.id.sheet_fastpick_bar)
        val fastPickInput = view.findViewById<EditText>(R.id.sheet_fastpick_input)
        val fastPickCount = view.findViewById<TextView>(R.id.sheet_fastpick_count)
        val fastPickClear = view.findViewById<ImageButton>(R.id.sheet_fastpick_clear)
        val fastPickEmpty = view.findViewById<TextView>(R.id.sheet_fastpick_empty)
        val cachedSectionTexts = sections.associateWith { sec ->
            collectTextFromTree(sec.header) to collectTextFromTree(sec.body)
        }
        var fastPickOpen = false
        var preFilterExpanded: Set<DropdownSection>? = null

        fun applyFastPickFilter(raw: String) {
            val q = raw.trim()
            fastPickClear.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
            if (q.isEmpty()) {
                fastPickCount.visibility = View.GONE
                fastPickEmpty.visibility = View.GONE
                cardStatusShell.visibility = View.VISIBLE
                dockQuickActions.visibility = View.VISIBLE
                val restoreSet = preFilterExpanded
                preFilterExpanded = null
                for (sec in sections) {
                    sec.card.visibility = View.VISIBLE
                    if (restoreSet != null) {
                        setSectionExpanded(sec, expand = sec in restoreSet, animate = false)
                    }
                }
                return
            }

            if (preFilterExpanded == null) {
                preFilterExpanded = expandedState.toSet()
            }
            cardStatusShell.visibility = View.GONE
            dockQuickActions.visibility = View.GONE

            var matches = 0
            for (sec in sections) {
                val (headerTxt, bodyTxt) = cachedSectionTexts[sec] ?: ("" to "")
                val hit = matchesFastPickQuery(q, headerTxt, sec.keywords, bodyTxt)
                sec.card.visibility = if (hit) View.VISIBLE else View.GONE
                if (hit) {
                    matches++
                    setSectionExpanded(sec, expand = true, animate = false)
                }
            }
            fastPickCount.text = "$matches/${sections.size}"
            fastPickCount.visibility = View.VISIBLE
            fastPickEmpty.visibility = if (matches == 0) View.VISIBLE else View.GONE
            sheetScroll?.scrollTo(0, 0)
        }

        fastPickInput.setOnFocusChangeListener { _, hasFocus ->
            fastPickBar.background = palette.fastPickDrawable(dp, focused = hasFocus)
        }
        fastPickInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFastPickFilter(s?.toString().orEmpty())
            }
        })
        fastPickClear.setOnClickListener {
            fastPickInput.setText("")
        }
        btnSearchToggle.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            fastPickOpen = !fastPickOpen
            btnSearchToggle.background = palette.headerIconButtonDrawable(dp, active = fastPickOpen)
            btnSearchToggle.imageTintList = ColorStateList.valueOf(
                if (fastPickOpen) palette.primary else palette.secondaryForeground
            )
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (fastPickOpen) {
                ControlCenterMotion.animateRevealPanel(fastPickBar, show = true) {
                    fastPickInput.requestFocus()
                    imm?.showSoftInput(fastPickInput, InputMethodManager.SHOW_IMPLICIT)
                }
            } else {
                imm?.hideSoftInputFromWindow(fastPickInput.windowToken, 0)
                if (fastPickInput.text.isNotEmpty()) {
                    fastPickInput.setText("")
                }
                ControlCenterMotion.animateRevealPanel(fastPickBar, show = false)
            }
        }

        // Accounts & Quota
        val txtActiveAccount = view.findViewById<TextView>(R.id.txt_active_account)
        val btnAddAccount = view.findViewById<View>(R.id.sheet_btn_add_account)
        val accountsListContainer = view.findViewById<LinearLayout>(R.id.sheet_accounts_list)
        val switchAutoSwitch = view.findViewById<Switch>(R.id.switch_auto_switch_quota)
        ControlCenterMotion.attachPressScale(btnAddAccount, 0.96f)

        switchAutoSwitch.isChecked = accountManager.isAutoSwitchEnabled(activity)
        switchAutoSwitch.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            accountManager.setAutoSwitchEnabled(activity, checked)
        }

        val switchRegionBypass = view.findViewById<Switch>(R.id.switch_region_bypass)
        var suppressRegionToggle = false
        switchRegionBypass.isChecked = AntigravityEngine.isRegionBypassEnabled(activity)
        switchRegionBypass.setOnCheckedChangeListener { v, checked ->
            if (suppressRegionToggle) return@setOnCheckedChangeListener
            ControlCenterMotion.performTickHaptic(v)
            if (checked) {
                callbacks.onToggleRegionBypass(true) {
                    suppressRegionToggle = true
                    switchRegionBypass.isChecked = false
                    suppressRegionToggle = false
                }
            } else {
                dialog.dismiss()
                callbacks.onToggleRegionBypass(false) {}
            }
        }
        btnAddAccount.setOnClickListener {
            dialog.dismiss()
            callbacks.onAddAccount()
        }

        // Display & Language
        val switchBidiRtl = view.findViewById<Switch>(R.id.switch_bidi_rtl)
        val switchFloatingPill = view.findViewById<Switch>(R.id.switch_floating_pill)
        val switchPullToRefresh = view.findViewById<Switch>(R.id.switch_pull_to_refresh)
        val txtZoomValue = view.findViewById<TextView>(R.id.txt_webview_zoom_value)
        val seekZoom = view.findViewById<SeekBar>(R.id.seekbar_webview_zoom)
        val zoomPresetViews = listOf(
            85 to view.findViewById<TextView>(R.id.zoom_preset_85),
            100 to view.findViewById<TextView>(R.id.zoom_preset_100),
            115 to view.findViewById<TextView>(R.id.zoom_preset_115),
            125 to view.findViewById<TextView>(R.id.zoom_preset_125)
        )

        fun formatLangLabel(tag: String): String = when (tag) {
            AntigravityLocaleHelper.LOCALE_EN -> activity.getString(R.string.agy_lang_english)
            AntigravityLocaleHelper.LOCALE_FA -> activity.getString(R.string.agy_lang_persian)
            AntigravityLocaleHelper.LOCALE_RU -> activity.getString(R.string.agy_lang_russian)
            AntigravityLocaleHelper.LOCALE_ZH_CN -> activity.getString(R.string.agy_lang_chinese_simplified)
            AntigravityLocaleHelper.LOCALE_AR -> activity.getString(R.string.agy_lang_arabic)
            AntigravityLocaleHelper.LOCALE_ES -> activity.getString(R.string.agy_lang_spanish)
            AntigravityLocaleHelper.LOCALE_TR -> activity.getString(R.string.agy_lang_turkish)
            AntigravityLocaleHelper.LOCALE_HE -> activity.getString(R.string.agy_lang_hebrew)
            AntigravityLocaleHelper.LOCALE_HI -> activity.getString(R.string.agy_lang_hindi)
            else -> activity.getString(R.string.agy_lang_system)
        }

        fun updateZoomPresetStyles(activeZoom: Int) {
            for ((preset, tv) in zoomPresetViews) {
                val active = preset == activeZoom
                tv.background = if (active) {
                    palette.statusPillDrawable(dp, palette.primary, neutral = false)
                } else {
                    palette.secondaryButtonDrawable(dp, radiusDp = 999f, accented = false)
                }
                tv.setTextColor(if (active) palette.primary else palette.secondaryForeground)
                tv.setTypeface(Typeface.MONOSPACE, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
        }

        val savedZoom = prefs.getInt("webview_text_zoom", 100).coerceIn(75, 150)
        fun updateDisplaySummary(zoom: Int = seekZoom.progress * 5 + 75) {
            val lang = formatLangLabel(AntigravityLocaleHelper.getSelectedLanguage(activity))
            summaryDisplay.text = "$lang · $zoom%"
            styleSummaryPill(summaryDisplay, null)
            updateZoomPresetStyles(zoom)
        }

        switchBidiRtl.isChecked = AntigravityJsBridge.isBidiRtlEnabled(activity)
        switchFloatingPill.isChecked = prefs.getBoolean("use_floating_pill", false)
        switchPullToRefresh.isChecked = prefs.getBoolean("pull_to_refresh_enabled", false)
        txtZoomValue.text = "${savedZoom}%"
        seekZoom.progress = ((savedZoom - 75) / 5).coerceIn(0, 15)
        updateDisplaySummary(savedZoom)

        for ((preset, tv) in zoomPresetViews) {
            ControlCenterMotion.attachPressScale(tv, 0.94f)
            tv.setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                val clamped = preset.coerceIn(75, 150)
                seekZoom.progress = ((clamped - 75) / 5).coerceIn(0, 15)
                txtZoomValue.text = "${clamped}%"
                updateDisplaySummary(clamped)
                prefs.edit().putInt("webview_text_zoom", clamped).apply()
                callbacks.onApplyWebViewTextZoom(clamped)
                showGlassToast(activity.getString(R.string.agy_cc_toast_zoom_preset, clamped), palette.primary)
            }
        }

        switchBidiRtl.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            prefs.edit().putBoolean("bidi_rtl_user_override", !checked).apply()
            AntigravityJsBridge.setBidiRtlEnabled(activity, checked)
            callbacks.onApplyBidiRtl(checked)
        }

        val rowAppLang = view.findViewById<View>(R.id.row_app_language)
        val txtAppLangValue = view.findViewById<TextView>(R.id.txt_app_language_value)
        txtAppLangValue.text = formatLangLabel(AntigravityLocaleHelper.getSelectedLanguage(activity))
        rowAppLang.setOnClickListener {
            val tags = arrayOf(
                AntigravityLocaleHelper.LOCALE_SYSTEM,
                AntigravityLocaleHelper.LOCALE_EN,
                AntigravityLocaleHelper.LOCALE_FA,
                AntigravityLocaleHelper.LOCALE_RU,
                AntigravityLocaleHelper.LOCALE_ZH_CN,
                AntigravityLocaleHelper.LOCALE_AR,
                AntigravityLocaleHelper.LOCALE_ES,
                AntigravityLocaleHelper.LOCALE_TR,
                AntigravityLocaleHelper.LOCALE_HE,
                AntigravityLocaleHelper.LOCALE_HI
            )
            val labels = tags.map { formatLangLabel(it) }.toTypedArray()
            val curIdx = tags.indexOf(AntigravityLocaleHelper.getSelectedLanguage(activity)).coerceAtLeast(0)
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_dialog_app_language_title)
                .setSingleChoiceItems(labels, curIdx) { d, which ->
                    val chosen = tags[which]
                    d.dismiss()
                    dialog.dismiss()
                    AntigravityLocaleHelper.setSelectedLanguage(activity, chosen)
                    callbacks.onAppLanguageChanged(chosen)
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }
        switchFloatingPill.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            prefs.edit().putBoolean("use_floating_pill", checked).apply()
            callbacks.onApplyFloatingPillMode(checked)
        }
        switchPullToRefresh.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            prefs.edit().putBoolean("pull_to_refresh_enabled", checked).apply()
            callbacks.onApplyPullToRefresh(checked)
        }
        seekZoom.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val zoom = (75 + progress * 5).coerceIn(75, 150)
                txtZoomValue.text = "${zoom}%"
                updateDisplaySummary(zoom)
                if (fromUser) {
                    prefs.edit().putInt("webview_text_zoom", zoom).apply()
                    callbacks.onApplyWebViewTextZoom(zoom)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Security & App Lock
        val rowLockMode = view.findViewById<View>(R.id.row_lock_mode)
        val txtLockModeValue = view.findViewById<TextView>(R.id.txt_lock_mode_value)
        val rowLockTimeout = view.findViewById<View>(R.id.row_lock_timeout)
        val txtLockTimeoutValue = view.findViewById<TextView>(R.id.txt_lock_timeout_value)
        val switchLockBioQuick = view.findViewById<Switch>(R.id.switch_lock_biometric_unlock)
        val rowSecurityActions = view.findViewById<View>(R.id.row_security_lock_actions)
        val btnChangeCredential = view.findViewById<View>(R.id.sheet_btn_change_credential)
        val btnLockNow = view.findViewById<View>(R.id.sheet_btn_lock_now)
        val switchRecentsPrivacy = view.findViewById<Switch>(R.id.switch_lock_recents_privacy)

        fun formatLockMethodLabel(method: AppLockMethod): String = when (method) {
            AppLockMethod.NONE -> activity.getString(R.string.agy_lock_method_off)
            AppLockMethod.BIOMETRIC_ONLY -> activity.getString(R.string.agy_lock_method_biometric)
            AppLockMethod.NUMERIC_PIN -> activity.getString(R.string.agy_lock_method_pin)
            AppLockMethod.PATTERN -> activity.getString(R.string.agy_lock_method_pattern)
        }

        fun formatLockTimeoutLabel(seconds: Int): String = when (seconds) {
            0 -> activity.getString(R.string.agy_lock_timeout_immediate)
            60 -> activity.getString(R.string.agy_lock_timeout_1m)
            300 -> activity.getString(R.string.agy_lock_timeout_5m)
            else -> activity.getString(R.string.agy_lock_timeout_15s)
        }

        fun refreshSecuritySection() {
            val method = AntigravityLockStore.getLockMethod(activity)
            val label = formatLockMethodLabel(method)
            summarySecurity.text = label
            styleSummaryPill(summarySecurity, if (method != AppLockMethod.NONE) palette.primary else null)
            txtLockModeValue.text = label

            val canBio = AntigravityLockStore.canUseBiometricPrompt(activity, allowDeviceCredential = false)
            val hasSecretCred = method == AppLockMethod.NUMERIC_PIN || method == AppLockMethod.PATTERN
            rowLockTimeout.visibility = if (method != AppLockMethod.NONE) View.VISIBLE else View.GONE
            txtLockTimeoutValue.text = formatLockTimeoutLabel(AntigravityLockStore.getRelockTimeoutSeconds(activity))
            switchLockBioQuick.visibility = if (hasSecretCred && canBio) View.VISIBLE else View.GONE
            switchLockBioQuick.isChecked = AntigravityLockStore.isBiometricQuickUnlockEnabled(activity)

            rowSecurityActions.visibility = if (method != AppLockMethod.NONE) View.VISIBLE else View.GONE
            btnChangeCredential.visibility = if (hasSecretCred) View.VISIBLE else View.GONE
        }

        refreshSecuritySection()

        switchRecentsPrivacy.isChecked = AntigravityLockStore.isRecentsPrivacyEnabled(activity)
        switchRecentsPrivacy.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            AntigravityLockStore.setRecentsPrivacyEnabled(activity, checked)
            callbacks.onApplyRecentsPrivacy(checked)
        }

        rowLockTimeout.setOnClickListener {
            val options = AntigravityLockStore.RELOCK_TIMEOUT_OPTIONS_SECONDS
            val labels = options.map { formatLockTimeoutLabel(it) }.toTypedArray()
            val curSec = AntigravityLockStore.getRelockTimeoutSeconds(activity)
            val curIdx = options.indexOf(curSec).coerceAtLeast(0)
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_lock_timeout_dialog_title)
                .setSingleChoiceItems(labels, curIdx) { d, which ->
                    val chosenSec = options[which]
                    AntigravityLockStore.setRelockTimeoutSeconds(activity, chosenSec)
                    txtLockTimeoutValue.text = formatLockTimeoutLabel(chosenSec)
                    d.dismiss()
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }

        switchLockBioQuick.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            AntigravityLockStore.setBiometricQuickUnlockEnabled(activity, checked)
        }

        btnChangeCredential.setOnClickListener {
            callbacks.onVerifyCurrentLock {
                when (AntigravityLockStore.getLockMethod(activity)) {
                    AppLockMethod.NUMERIC_PIN -> callbacks.onSetupNumericPin {
                        refreshSecuritySection()
                        showGlassToast(activity.getString(R.string.agy_lock_toast_updated), palette.success)
                    }
                    AppLockMethod.PATTERN -> callbacks.onSetupPattern {
                        refreshSecuritySection()
                        showGlassToast(activity.getString(R.string.agy_lock_toast_updated), palette.success)
                    }
                    else -> Unit
                }
            }
        }

        btnLockNow.setOnClickListener {
            dialog.dismiss()
            callbacks.onLockNow()
        }

        rowLockMode.setOnClickListener {
            val bioHardwareReady = AntigravityLockStore.canUseBiometricPrompt(activity, allowDeviceCredential = true)
            val methods = mutableListOf(
                AppLockMethod.NONE,
                AppLockMethod.NUMERIC_PIN,
                AppLockMethod.PATTERN
            )
            if (bioHardwareReady) {
                methods.add(1, AppLockMethod.BIOMETRIC_ONLY)
            }
            val labels = methods.map { formatLockMethodLabel(it) }.toTypedArray()
            val curIdx = methods.indexOf(AntigravityLockStore.getLockMethod(activity)).coerceAtLeast(0)
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_lock_method_label)
                .setSingleChoiceItems(labels, curIdx) { d, which ->
                    val chosen = methods[which]
                    d.dismiss()
                    if (chosen == AntigravityLockStore.getLockMethod(activity)) return@setSingleChoiceItems
                    callbacks.onVerifyCurrentLock {
                        when (chosen) {
                            AppLockMethod.NONE -> {
                                AntigravityLockStore.clearLock(activity)
                                refreshSecuritySection()
                                showGlassToast(activity.getString(R.string.agy_lock_toast_disabled), palette.mutedForeground)
                            }
                            AppLockMethod.BIOMETRIC_ONLY -> {
                                callbacks.onTriggerBiometricVerify(
                                    true,
                                    { err -> Toast.makeText(activity, err, Toast.LENGTH_SHORT).show() }
                                ) {
                                    AntigravityLockStore.setBiometricOnly(activity)
                                    refreshSecuritySection()
                                    showGlassToast(activity.getString(R.string.agy_lock_toast_updated), palette.success)
                                }
                            }
                            AppLockMethod.NUMERIC_PIN -> {
                                callbacks.onSetupNumericPin {
                                    refreshSecuritySection()
                                    showGlassToast(activity.getString(R.string.agy_lock_toast_updated), palette.success)
                                }
                            }
                            AppLockMethod.PATTERN -> {
                                callbacks.onSetupPattern {
                                    refreshSecuritySection()
                                    showGlassToast(activity.getString(R.string.agy_lock_toast_updated), palette.success)
                                }
                            }
                        }
                    }
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }

        // Power & Alerts
        val switchScreenOn = view.findViewById<Switch>(R.id.switch_keep_screen_on)
        val switchCpuWake = view.findViewById<Switch>(R.id.switch_cpu_wakelock)
        val switchAutoWake = view.findViewById<Switch>(R.id.switch_auto_wakelock)
        val rowIdleSleep = view.findViewById<View>(R.id.row_idle_sleep)
        val txtIdleSleepValue = view.findViewById<TextView>(R.id.txt_idle_sleep_value)
        val switchNotifyDone = view.findViewById<Switch>(R.id.switch_notify_done)
        val switchNotifyFg = view.findViewById<Switch>(R.id.switch_notify_foreground)

        fun formatIdleSleepLabel(minutes: Int): String = if (minutes <= 0) {
            activity.getString(R.string.agy_idle_sleep_off)
        } else {
            activity.getString(R.string.agy_idle_sleep_minutes, minutes)
        }

        fun updatePowerSummary(minutes: Int = AntigravityBackgroundController.getIdleSleepMinutes(activity)) {
            summaryPower.text = if (minutes <= 0) {
                activity.getString(R.string.agy_summary_sleep_off)
            } else {
                activity.getString(R.string.agy_summary_sleep_fmt, minutes)
            }
            styleSummaryPill(summaryPower, null)
        }

        switchScreenOn.isChecked = prefs.getBoolean(keyKeepScreenOn, false)
        switchCpuWake.isChecked = prefs.getBoolean(keyCpuWakeLock, false)
        switchAutoWake.isChecked = AntigravityBackgroundController.isAutoWakeLockEnabled(activity)
        val initIdleMins = AntigravityBackgroundController.getIdleSleepMinutes(activity)
        txtIdleSleepValue.text = formatIdleSleepLabel(initIdleMins)
        updatePowerSummary(initIdleMins)
        switchNotifyDone.isChecked = AntigravityNotifier.isNotifyDoneEnabled(activity)
        switchNotifyFg.isChecked = AntigravityNotifier.isNotifyForegroundEnabled(activity)

        switchScreenOn.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            prefs.edit().putBoolean(keyKeepScreenOn, checked).apply()
            callbacks.onApplyKeepScreenOn(checked)
        }
        switchCpuWake.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            prefs.edit().putBoolean(keyCpuWakeLock, checked).apply()
            callbacks.onApplyCpuWakeLock(checked)
        }
        switchAutoWake.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            AntigravityBackgroundController.setAutoWakeLockEnabled(activity, checked)
        }
        rowIdleSleep.setOnClickListener {
            val options = AntigravityBackgroundController.IDLE_SLEEP_OPTIONS_MINUTES
            val labels = options.map { formatIdleSleepLabel(it) }.toTypedArray()
            val curMinutes = AntigravityBackgroundController.getIdleSleepMinutes(activity)
            val curIdx = options.indexOf(curMinutes).coerceAtLeast(0)
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_dialog_idle_sleep_title)
                .setSingleChoiceItems(labels, curIdx) { d, which ->
                    val mins = options[which]
                    AntigravityBackgroundController.setIdleSleepMinutes(activity, mins)
                    txtIdleSleepValue.text = formatIdleSleepLabel(mins)
                    updatePowerSummary(mins)
                    d.dismiss()
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }
        switchNotifyDone.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            AntigravityNotifier.setNotifyDoneEnabled(activity, checked)
        }
        switchNotifyFg.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            AntigravityNotifier.setNotifyForegroundEnabled(activity, checked)
        }

        view.findViewById<View>(R.id.sheet_btn_test_notif).setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            callbacks.onSendTestNotification()
        }

        // Backup progress & auto-expand if active
        val progressBar = view.findViewById<ProgressBar>(R.id.sheet_backup_progress)
        val statusText = view.findViewById<TextView>(R.id.sheet_backup_status)
        val btnCancelOp = view.findViewById<View>(R.id.sheet_btn_cancel_backup_restore)

        if (BackupRestoreEngine.isBusy()) {
            setSectionExpanded(sections.last(), expand = true, animate = false)
        }

        var sheetDismissed = false
        val progressJob = activity.lifecycleScope.launch {
            BackupRestoreEngine.progressFlow.collect { state ->
                if (!sheetDismissed && state != null) {
                    progressBar.visibility = View.VISIBLE
                    statusText.visibility = View.VISIBLE
                    progressBar.progress = state.first
                    statusText.text = state.second
                }
            }
        }
        val cancelFlowJob = activity.lifecycleScope.launch {
            BackupRestoreEngine.cancellableFlow.collect { canCancel ->
                if (!sheetDismissed) {
                    btnCancelOp.visibility = if (canCancel) View.VISIBLE else View.GONE
                }
            }
        }
        btnCancelOp.setOnClickListener {
            callbacks.onCancelBackupRestore()
        }

        // V2Ray / Proxy (In-App)
        val dotProxy = view.findViewById<View>(R.id.dot_proxy)
        val dotProxyPing = view.findViewById<View>(R.id.dot_proxy_ping)
        val txtProxyStatus = view.findViewById<TextView>(R.id.txt_proxy_status)
        val switchProxyEnabled = view.findViewById<Switch>(R.id.switch_proxy_enabled)
        val txtProxyCoreStatus = view.findViewById<TextView>(R.id.txt_proxy_core_status)
        val progressProxyCore = view.findViewById<ProgressBar>(R.id.progress_proxy_core)
        val btnProxyInstallCore = view.findViewById<TextView>(R.id.btn_proxy_install_core)
        val btnProxyImportCore = view.findViewById<TextView>(R.id.btn_proxy_import_core)
        val btnProxyPaste = view.findViewById<View>(R.id.btn_proxy_paste)
        val btnProxyScanQr = view.findViewById<View>(R.id.btn_proxy_scan_qr)
        val btnProxySub = view.findViewById<View>(R.id.btn_proxy_sub)
        val btnProxyPing = view.findViewById<View>(R.id.btn_proxy_ping)
        val txtProxyProfilesEmpty = view.findViewById<TextView>(R.id.txt_proxy_profiles_empty)
        val listProxyProfiles = view.findViewById<LinearLayout>(R.id.list_proxy_profiles)
        val switchScopeHub = view.findViewById<Switch>(R.id.switch_proxy_scope_hub)
        val switchScopeDownloads = view.findViewById<Switch>(R.id.switch_proxy_scope_downloads)
        val switchScopeWebView = view.findViewById<Switch>(R.id.switch_proxy_scope_webview)
        val switchScopeTerminal = view.findViewById<Switch>(R.id.switch_proxy_scope_terminal)

        dotProxyPing.background = palette.ovalDrawable(palette.success)

        var suppressProxyToggle = false
        var lastPingMs: Long? = null
        val dynamicPingHalos = mutableListOf<View>()

        fun refreshProxyUi() {
            if (activity.isFinishing || activity.isDestroyed) return
            val coreInstalled = AntigravityProxyManager.isCoreInstalled()
            val coreVer = AntigravityProxyManager.getInstalledCoreVersion() ?: "installed"
            val enabled = AntigravityProxyManager.isEnabled(activity)
            val running = AntigravityProxyManager.isRunning()
            val profiles = AntigravityProxyManager.listProfiles(activity)
            val active = AntigravityProxyManager.getActiveProfile(activity)

            txtProxyCoreStatus.text = if (coreInstalled) {
                activity.getString(R.string.agy_proxy_core_installed, coreVer)
            } else {
                activity.getString(R.string.agy_proxy_core_missing)
            }
            btnProxyInstallCore.text = activity.getString(
                if (coreInstalled) R.string.agy_proxy_btn_update_core else R.string.agy_proxy_btn_install_core
            )

            dotProxy.background = palette.ovalDrawable(if (running) palette.success else palette.mutedForeground)
            if (running) {
                ControlCenterMotion.startPingHalo(dotProxyPing)
            } else {
                ControlCenterMotion.stopPingHalo(dotProxyPing)
            }

            if (running && active != null) {
                val ping = lastPingMs ?: active.lastLatencyMs.takeIf { it > 0 }
                txtProxyStatus.text = if (ping != null) {
                    activity.getString(R.string.agy_proxy_status_running_ping, active.protocol.uppercase(), ping)
                } else {
                    activity.getString(R.string.agy_proxy_status_running, active.protocol.uppercase(), AntigravityProxyManager.HTTP_PORT)
                }
                summaryProxy.text = if (ping != null) {
                    "● ${active.protocol.uppercase()} · ${ping}ms"
                } else {
                    "● ${active.protocol.uppercase()}"
                }
                styleSummaryPill(summaryProxy, palette.success)
            } else {
                txtProxyStatus.text = activity.getString(R.string.agy_proxy_status_stopped)
                when {
                    !coreInstalled -> {
                        summaryProxy.text = activity.getString(R.string.agy_proxy_summary_no_core)
                        styleSummaryPill(summaryProxy, palette.warning)
                    }
                    enabled -> {
                        summaryProxy.text = activity.getString(R.string.agy_proxy_summary_on)
                        styleSummaryPill(summaryProxy, palette.primary)
                    }
                    else -> {
                        summaryProxy.text = activity.getString(R.string.agy_proxy_summary_off)
                        styleSummaryPill(summaryProxy, null)
                    }
                }
            }

            suppressProxyToggle = true
            switchProxyEnabled.isChecked = enabled
            suppressProxyToggle = false

            val scope = AntigravityProxyManager.getRoutingScope(activity)
            switchScopeHub.isChecked = scope.hubEnabled
            switchScopeDownloads.isChecked = scope.downloadsEnabled
            switchScopeWebView.isChecked = scope.webViewEnabled
            switchScopeTerminal.isChecked = scope.terminalEnabled

            dynamicPingHalos.forEach { ControlCenterMotion.stopPingHalo(it) }
            dynamicPingHalos.clear()

            txtProxyProfilesEmpty.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
            listProxyProfiles.removeAllViews()
            for (p in profiles) {
                val isActive = p.id == active?.id
                val isLiveNode = isActive && running
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((10 * dp).toInt(), (9 * dp).toInt(), (8 * dp).toInt(), (9 * dp).toInt())
                    background = palette.sidebarRowDrawable(dp, active = isActive)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (6 * dp).toInt() }
                    setOnClickListener {
                        ControlCenterMotion.performTickHaptic(it)
                        AntigravityProxyManager.setActiveProfileId(activity, p.id)
                        lastPingMs = null
                        if (AntigravityProxyManager.isEnabled(activity) && AntigravityProxyManager.isCoreInstalled()) {
                            activity.lifecycleScope.launch {
                                val res = AntigravityProxyManager.start(activity, p)
                                if (res.isSuccess) {
                                    showGlassToast(activity.getString(R.string.agy_proxy_toast_started), palette.success)
                                    if (AntigravityProxyManager.getRoutingScope(activity).hubEnabled) {
                                        callbacks.onProxyHubRoutingChanged()
                                    }
                                } else {
                                    Toast.makeText(
                                        activity,
                                        activity.getString(R.string.agy_proxy_toast_failed, res.exceptionOrNull()?.message ?: "unknown"),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                refreshProxyUi()
                            }
                        } else {
                            refreshProxyUi()
                        }
                    }
                }
                row.setOnLongClickListener {
                    val actions = arrayOf(
                        activity.getString(R.string.agy_proxy_action_copy_uri),
                        activity.getString(R.string.agy_proxy_action_rename),
                        activity.getString(R.string.agy_proxy_action_test_all),
                        activity.getString(R.string.agy_proxy_action_prune_dead)
                    )
                    val ab = AntigravityDialogHelper.builder(activity)
                        .setTitle(p.name)
                        .setItems(actions) { d, which ->
                            d.dismiss()
                            when (which) {
                                0 -> {
                                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Proxy URI", p.rawConfig))
                                    showGlassToast(activity.getString(R.string.agy_proxy_toast_uri_copied), palette.success)
                                }
                                1 -> {
                                    val input = EditText(activity).apply {
                                        setText(p.name)
                                        setSelection(p.name.length)
                                        isSingleLine = true
                                    }
                                    val rb = AntigravityDialogHelper.builder(activity)
                                        .setTitle(R.string.agy_proxy_action_rename)
                                        .setView(input)
                                        .setPositiveButton(android.R.string.ok) { _, _ ->
                                            val newName = input.text?.toString()?.trim().orEmpty()
                                            if (AntigravityProxyManager.renameProfile(activity, p.id, newName)) {
                                                showGlassToast(activity.getString(R.string.agy_proxy_toast_renamed), palette.success)
                                                refreshProxyUi()
                                            }
                                        }
                                        .setNegativeButton(R.string.agy_btn_cancel, null)
                                    AntigravityDialogHelper.showThemed(rb, activity)
                                }
                                2 -> {
                                    showGlassToast(activity.getString(R.string.agy_proxy_btn_ping) + "…", palette.primary)
                                    activity.lifecycleScope.launch {
                                        val fastest = AntigravityProxyManager.testAllProfilesLatencyAndPickFastest(activity)
                                        if (fastest != null) {
                                            AntigravityProxyManager.setActiveProfileId(activity, fastest.id)
                                            lastPingMs = fastest.lastLatencyMs
                                            showGlassToast("${fastest.name}: ${fastest.lastLatencyMs}ms", palette.success)
                                        } else {
                                            showGlassToast(
                                                activity.getString(R.string.agy_proxy_toast_ping_fail, activity.getString(R.string.agy_proxy_latency_timeout)),
                                                palette.error
                                            )
                                        }
                                        refreshProxyUi()
                                    }
                                }
                                3 -> {
                                    val removed = AntigravityProxyManager.removeUnreachableProfiles(activity)
                                    val msg = if (removed > 0) {
                                        activity.getString(R.string.agy_proxy_toast_pruned, removed)
                                    } else {
                                        activity.getString(R.string.agy_proxy_toast_none_unreachable)
                                    }
                                    showGlassToast(msg, if (removed > 0) palette.success else palette.mutedForeground)
                                    refreshProxyUi()
                                }
                            }
                        }
                        .setNegativeButton(R.string.agy_btn_cancel, null)
                    AntigravityDialogHelper.showThemed(ab, activity)
                    true
                }

                // .agy-sidebar-row status dot (+ live ping halo if connected)
                val dotFrame = FrameLayout(activity).apply {
                    clipChildren = false
                    layoutParams = LinearLayout.LayoutParams((14 * dp).toInt(), (14 * dp).toInt()).apply {
                        marginEnd = (8 * dp).toInt()
                    }
                }
                val dotColor = when {
                    isLiveNode -> palette.success
                    isActive -> palette.primary
                    else -> palette.mutedForeground
                }
                if (isLiveNode) {
                    val halo = View(activity).apply {
                        background = palette.ovalDrawable(palette.success)
                        layoutParams = FrameLayout.LayoutParams((7 * dp).toInt(), (7 * dp).toInt(), Gravity.CENTER)
                    }
                    dotFrame.addView(halo)
                    ControlCenterMotion.startPingHalo(halo)
                    dynamicPingHalos.add(halo)
                }
                dotFrame.addView(View(activity).apply {
                    background = palette.ovalDrawable(dotColor)
                    layoutParams = FrameLayout.LayoutParams((7 * dp).toInt(), (7 * dp).toInt(), Gravity.CENTER)
                })
                row.addView(dotFrame)

                // Title + Protocol subtitle
                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = (8 * dp).toInt()
                    }
                }
                textCol.addView(TextView(activity).apply {
                    text = p.name
                    textSize = 12.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTypeface(Typeface.DEFAULT, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(palette.foreground)
                })
                textCol.addView(TextView(activity).apply {
                    text = p.protocol.uppercase()
                    textSize = 10.5f
                    typeface = Typeface.MONOSPACE
                    maxLines = 1
                    setTextColor(palette.mutedForeground)
                })
                row.addView(textCol)

                // Color-coded Latency Pill Badge (QoL!)
                val latLabel: String?
                val latTint: Int?
                when {
                    p.lastLatencyMs > 0L -> {
                        latLabel = "${p.lastLatencyMs}ms"
                        latTint = when {
                            p.lastLatencyMs < 180L -> palette.success
                            p.lastLatencyMs < 450L -> palette.warning
                            else -> palette.error
                        }
                    }
                    p.lastLatencyMs == AntigravityProxyManager.LATENCY_UNREACHABLE -> {
                        latLabel = activity.getString(R.string.agy_proxy_latency_timeout)
                        latTint = palette.error
                    }
                    else -> {
                        latLabel = null
                        latTint = null
                    }
                }
                if (latLabel != null && latTint != null) {
                    val pill = TextView(activity).apply {
                        text = latLabel
                        textSize = 10.5f
                        typeface = Typeface.MONOSPACE
                        setTextColor(latTint)
                        background = palette.statusPillDrawable(dp, latTint, neutral = false)
                        setPadding((7 * dp).toInt(), (2 * dp).toInt(), (7 * dp).toInt(), (2 * dp).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = (4 * dp).toInt() }
                    }
                    row.addView(pill)
                }

                val btnDel = ImageView(activity).apply {
                    setImageResource(R.drawable.ic_agy_close)
                    imageTintList = ColorStateList.valueOf(palette.mutedForeground)
                    val pad = (6 * dp).toInt()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = LinearLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt())
                    setOnClickListener {
                        ControlCenterMotion.performTickHaptic(it)
                        AntigravityProxyManager.removeProfile(activity, p.id)
                        if (isActive && AntigravityProxyManager.isRunning()) {
                            AntigravityProxyManager.stop(activity)
                            AntigravityProxyManager.setEnabled(activity, false)
                        }
                        showGlassToast(activity.getString(R.string.agy_proxy_toast_deleted), palette.mutedForeground)
                        refreshProxyUi()
                    }
                }
                row.addView(btnDel)
                listProxyProfiles.addView(row)
            }
        }

        fun addRawConfigAndRefresh(raw: String) {
            val res = AntigravityProxyManager.addProfileFromRaw(activity, raw)
            res.onSuccess { p ->
                showGlassToast(activity.getString(R.string.agy_proxy_toast_added, p.name), palette.success)
                refreshProxyUi()
            }.onFailure { err ->
                Toast.makeText(
                    activity,
                    activity.getString(R.string.agy_proxy_toast_failed, err.message ?: "invalid"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        switchProxyEnabled.setOnCheckedChangeListener { v, checked ->
            if (suppressProxyToggle) return@setOnCheckedChangeListener
            ControlCenterMotion.performTickHaptic(v)
            if (checked) {
                if (!AntigravityProxyManager.isCoreInstalled()) {
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_need_core), palette.warning)
                    suppressProxyToggle = true
                    switchProxyEnabled.isChecked = false
                    suppressProxyToggle = false
                    return@setOnCheckedChangeListener
                }
                val active = AntigravityProxyManager.getActiveProfile(activity)
                if (active == null) {
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_need_profile), palette.warning)
                    suppressProxyToggle = true
                    switchProxyEnabled.isChecked = false
                    suppressProxyToggle = false
                    return@setOnCheckedChangeListener
                }
                AntigravityProxyManager.setEnabled(activity, true)
                activity.lifecycleScope.launch {
                    val res = AntigravityProxyManager.start(activity, active)
                    if (res.isSuccess) {
                        showGlassToast(activity.getString(R.string.agy_proxy_toast_started), palette.success)
                        if (AntigravityProxyManager.getRoutingScope(activity).hubEnabled) {
                            callbacks.onProxyHubRoutingChanged()
                        }
                    } else {
                        AntigravityProxyManager.setEnabled(activity, false)
                        Toast.makeText(
                            activity,
                            activity.getString(R.string.agy_proxy_toast_failed, res.exceptionOrNull()?.message ?: "unknown"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    refreshProxyUi()
                }
            } else {
                val hadHub = AntigravityProxyManager.getRoutingScope(activity).hubEnabled && AntigravityProxyManager.isRunning()
                AntigravityProxyManager.setEnabled(activity, false)
                AntigravityProxyManager.stop(activity)
                lastPingMs = null
                showGlassToast(activity.getString(R.string.agy_proxy_toast_stopped), palette.mutedForeground)
                if (hadHub) {
                    callbacks.onProxyHubRoutingChanged()
                }
                refreshProxyUi()
            }
        }

        btnProxyInstallCore.setOnClickListener {
            btnProxyInstallCore.isEnabled = false
            progressProxyCore.visibility = View.VISIBLE
            progressProxyCore.progress = 5
            activity.lifecycleScope.launch {
                val res = AntigravityProxyManager.downloadAndInstallCore(activity) { pct, status ->
                    activity.runOnUiThread {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            progressProxyCore.progress = pct
                            txtProxyCoreStatus.text = status
                        }
                    }
                }
                btnProxyInstallCore.isEnabled = true
                progressProxyCore.visibility = View.GONE
                res.onSuccess { ver ->
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_core_ok, ver), palette.success)
                }.onFailure { err ->
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.agy_proxy_toast_core_fail, err.message ?: "unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
                refreshProxyUi()
            }
        }

        btnProxyImportCore.setOnClickListener {
            callbacks.onImportProxyCoreFile { res ->
                res.onSuccess { ver ->
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_core_ok, ver), palette.success)
                }.onFailure { err ->
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.agy_proxy_toast_core_fail, err.message ?: "unknown"),
                        Toast.LENGTH_LONG
                    ).show()
                }
                refreshProxyUi()
            }
        }

        btnProxyPaste.setOnClickListener {
            val input = EditText(activity).apply {
                hint = activity.getString(R.string.agy_proxy_dialog_paste_hint)
                minLines = 3
                maxLines = 8
                textSize = 12.5f
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
                textDirection = View.TEXT_DIRECTION_LTR
            }
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(activity)?.toString()?.trim().orEmpty()
            if (clipText.startsWith("vless://", true) ||
                clipText.startsWith("vmess://", true) ||
                clipText.startsWith("trojan://", true) ||
                clipText.startsWith("ss://", true) ||
                clipText.startsWith("{")
            ) {
                input.setText(clipText)
            }
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_proxy_dialog_paste_title)
                .setView(input)
                .setPositiveButton(R.string.agy_btn_save) { _, _ ->
                    addRawConfigAndRefresh(input.text?.toString().orEmpty())
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }

        btnProxyScanQr.setOnClickListener {
            callbacks.onScanProxyQr { scanned ->
                addRawConfigAndRefresh(scanned)
            }
        }

        btnProxySub.setOnClickListener {
            val savedSubUrl = AntigravityProxyManager.getLastSubscriptionUrl(activity)
            val input = EditText(activity).apply {
                hint = activity.getString(R.string.agy_proxy_dialog_sub_hint)
                if (savedSubUrl.isNotEmpty()) {
                    setText(savedSubUrl)
                    setSelection(savedSubUrl.length)
                }
                setSingleLine(true)
                textSize = 13f
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
                textDirection = View.TEXT_DIRECTION_LTR
            }
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_proxy_dialog_sub_title)
                .setView(input)
                .setPositiveButton(R.string.agy_btn_save) { _, _ ->
                    val url = input.text?.toString()?.trim().orEmpty()
                    if (url.isNotEmpty()) {
                        activity.lifecycleScope.launch {
                            val res = AntigravityProxyManager.importSubscription(activity, url)
                            res.onSuccess { count ->
                                showGlassToast(activity.getString(R.string.agy_proxy_toast_sub_added, count), palette.success)
                            }.onFailure { err ->
                                Toast.makeText(
                                    activity,
                                    activity.getString(R.string.agy_proxy_toast_failed, err.message ?: "error"),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            refreshProxyUi()
                        }
                    }
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }

        fun runBatchPingAndSelectFastest() {
            btnProxyPing.isEnabled = false
            activity.lifecycleScope.launch {
                val fastest = AntigravityProxyManager.testAllProfilesLatencyAndPickFastest(activity)
                btnProxyPing.isEnabled = true
                if (fastest != null) {
                    lastPingMs = fastest.lastLatencyMs
                    val prevActiveId = AntigravityProxyManager.getActiveProfileId(activity)
                    AntigravityProxyManager.setActiveProfileId(activity, fastest.id)
                    if (AntigravityProxyManager.isEnabled(activity) &&
                        AntigravityProxyManager.isCoreInstalled() &&
                        fastest.id != prevActiveId
                    ) {
                        val startRes = AntigravityProxyManager.start(activity, fastest)
                        if (startRes.isSuccess && AntigravityProxyManager.getRoutingScope(activity).hubEnabled) {
                            callbacks.onProxyHubRoutingChanged()
                        }
                    }
                    showGlassToast(
                        "${fastest.name}: ${activity.getString(R.string.agy_proxy_toast_ping_ok, fastest.lastLatencyMs)}",
                        palette.success
                    )
                } else {
                    lastPingMs = null
                    showGlassToast(
                        activity.getString(R.string.agy_proxy_toast_ping_fail, "no reachable nodes"),
                        palette.error
                    )
                }
                refreshProxyUi()
            }
        }

        btnProxyPing.setOnClickListener {
            if (!AntigravityProxyManager.isRunning() && AntigravityProxyManager.listProfiles(activity).isNotEmpty()) {
                runBatchPingAndSelectFastest()
                return@setOnClickListener
            }
            btnProxyPing.isEnabled = false
            activity.lifecycleScope.launch {
                val res = AntigravityProxyManager.testLatencyMs()
                btnProxyPing.isEnabled = true
                res.onSuccess { ms ->
                    lastPingMs = ms
                    AntigravityProxyManager.getActiveProfile(activity)?.let {
                        AntigravityProxyManager.updateProfileLatency(activity, it.id, ms)
                    }
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_ping_ok, ms), palette.success)
                }.onFailure { err ->
                    lastPingMs = null
                    showGlassToast(
                        activity.getString(R.string.agy_proxy_toast_ping_fail, err.message ?: "timeout"),
                        palette.error
                    )
                }
                refreshProxyUi()
            }
        }
        btnProxyPing.setOnLongClickListener {
            runBatchPingAndSelectFastest()
            true
        }

        fun saveScopeAndApply(updated: ProxyRoutingScope, hubChanged: Boolean, webViewChanged: Boolean) {
            AntigravityProxyManager.setRoutingScope(activity, updated)
            if (webViewChanged) {
                AntigravityProxyManager.applyWebViewProxy(activity)
            }
            if (hubChanged && AntigravityProxyManager.isRunning()) {
                callbacks.onProxyHubRoutingChanged()
            }
            refreshProxyUi()
        }

        switchScopeHub.setOnCheckedChangeListener { v, checked ->
            val cur = AntigravityProxyManager.getRoutingScope(activity)
            if (cur.hubEnabled != checked) {
                ControlCenterMotion.performTickHaptic(v)
                saveScopeAndApply(cur.copy(hubEnabled = checked), hubChanged = true, webViewChanged = false)
            }
        }
        switchScopeDownloads.setOnCheckedChangeListener { v, checked ->
            val cur = AntigravityProxyManager.getRoutingScope(activity)
            if (cur.downloadsEnabled != checked) {
                ControlCenterMotion.performTickHaptic(v)
                saveScopeAndApply(cur.copy(downloadsEnabled = checked), hubChanged = false, webViewChanged = false)
            }
        }
        switchScopeWebView.setOnCheckedChangeListener { v, checked ->
            val cur = AntigravityProxyManager.getRoutingScope(activity)
            if (cur.webViewEnabled != checked) {
                ControlCenterMotion.performTickHaptic(v)
                saveScopeAndApply(cur.copy(webViewEnabled = checked), hubChanged = false, webViewChanged = true)
            }
        }
        switchScopeTerminal.setOnCheckedChangeListener { v, checked ->
            val cur = AntigravityProxyManager.getRoutingScope(activity)
            if (cur.terminalEnabled != checked) {
                ControlCenterMotion.performTickHaptic(v)
                saveScopeAndApply(cur.copy(terminalEnabled = checked), hubChanged = false, webViewChanged = false)
            }
        }

        refreshProxyUi()

        // Live Workspace Status & Metrics
        val txtResources = view.findViewById<TextView>(R.id.txt_status_resources)
        val abiLabel = Build.SUPPORTED_ABIS.firstOrNull() ?: "Linux"
        suspend fun refreshLiveHubStatus(loadAccounts: Boolean = false) {
            val customHubUrl = AntigravityEngine.getCustomHubUrl(activity)
            val health = AntigravityEngine.getHealth()
            val remoteReachable = if (customHubUrl != null) AntigravityEngine.probeHubUrl(customHubUrl) else false
            if (activity.isFinishing || activity.isDestroyed || sheetDismissed) return

            dotEngine.background = palette.ovalDrawable(
                if (health.engineReady) palette.success else palette.warning
            )
            txtEngine.text = if (health.engineReady) {
                activity.getString(R.string.agy_status_engine_active, abiLabel)
            } else {
                activity.getString(R.string.agy_status_engine_init)
            }

            val hubOnline: Boolean
            if (customHubUrl != null) {
                val hostLabel = AntigravityEngine.extractOrigin(customHubUrl) ?: customHubUrl
                hubOnline = remoteReachable
                txtEndpoint.text = hostLabel.removePrefix("https://").removePrefix("http://")
                txtHub.text = activity.getString(
                    if (remoteReachable) R.string.agy_status_hub_remote_online else R.string.agy_status_hub_remote_offline,
                    hostLabel
                )
                summaryHubTools.text = activity.getString(R.string.agy_summary_remote)
                styleSummaryPill(summaryHubTools, palette.primary)
            } else {
                hubOnline = health.hubReady
                txtEndpoint.text = "localhost:${AntigravityEngine.HUB_PORT}"
                txtHub.text = activity.getString(
                    if (health.hubReady) R.string.agy_status_hub_online else R.string.agy_status_hub_offline
                )
                summaryHubTools.text = activity.getString(R.string.agy_summary_local)
                styleSummaryPill(summaryHubTools, null)
            }

            dotHub.background = palette.ovalDrawable(if (hubOnline) palette.success else palette.error)
            if (hubOnline) {
                ControlCenterMotion.startPingHalo(dotHubPing)
                badgeHubLive.text = "● ${activity.getString(R.string.agy_cc_status_online)}"
                badgeHubLive.background = palette.statusPillDrawable(dp, palette.success, neutral = false)
                badgeHubLive.setTextColor(palette.success)
            } else {
                ControlCenterMotion.stopPingHalo(dotHubPing)
                badgeHubLive.text = "✕ ${activity.getString(R.string.agy_cc_status_offline)}"
                badgeHubLive.background = palette.statusPillDrawable(dp, palette.error, neutral = false)
                badgeHubLive.setTextColor(palette.error)
            }

            if (loadAccounts) {
                val (accounts, activeDiskEmail) = withContext(Dispatchers.IO) {
                    accountManager.listAccounts() to accountManager.getActiveEmail()
                }
                if (activity.isFinishing || activity.isDestroyed || sheetDismissed) return
                renderAccountsInSheet(
                    palette,
                    txtActiveAccount,
                    summaryAccounts,
                    accountsListContainer,
                    accounts,
                    dialog,
                    activeDiskEmail,
                    ::styleSummaryPill,
                    ::showGlassToast
                )
            }
        }

        suspend fun refreshResourceMetrics() {
            val wakeActive = callbacks.isWakeLockHeld()
            val snap = AntigravityResourceMonitor.capture(activity, wakeActive)
            if (activity.isFinishing || activity.isDestroyed || sheetDismissed) return

            if (!firstMetricsLoaded) {
                firstMetricsLoaded = true
                ControlCenterMotion.stopSkeletonPulse(skeletonAnims, metricTiles)
                skeletonAnims = emptyList()
            }

            val appMbStr = activity.getString(R.string.agy_unit_mb_fmt, snap.appPssMb)
            val hubPart = if (snap.hubRssMb != null) {
                activity.getString(R.string.agy_unit_mb_fmt, snap.hubRssMb)
            } else {
                "—"
            }
            val cliPart = snap.cliVersion ?: "—"
            val wakePart = activity.getString(
                if (snap.wakeLockActive) R.string.agy_state_on else R.string.agy_state_off
            )

            txtMetricApp.text = appMbStr
            txtMetricHub.text = hubPart
            txtMetricCli.text = cliPart
            txtEndpoint.text = snap.activeEndpoint
            txtResources.text = "WakeLock: $wakePart  ·  ${snap.activeEndpoint}"
            latestStatusCopySummary = "Antigravity v${BuildConfig.VERSION_NAME} | ${snap.activeEndpoint} | App $appMbStr | Hub $hubPart | CLI $cliPart | WakeLock $wakePart"
        }

        // QoL: 1-tap manual status refresh
        btnStatusRefresh.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            if (ControlCenterMotion.animationsEnabled(activity)) {
                it.animate().rotationBy(360f).setDuration(420L).setInterpolator(ControlCenterMotion.EASE_EXPO_OUT).start()
            }
            activity.lifecycleScope.launch {
                refreshLiveHubStatus(loadAccounts = true)
                refreshResourceMetrics()
                refreshProxyUi()
                showGlassToast(activity.getString(R.string.agy_cc_toast_refreshed), palette.primary)
            }
        }

        // QoL: Tap status pane to copy live runtime summary
        ControlCenterMotion.attachPressScale(cardStatusPane, 0.985f)
        cardStatusPane.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            callbacks.onCopyText("Antigravity Status", latestStatusCopySummary)
            showGlassToast(activity.getString(R.string.agy_cc_toast_status_copied), palette.success)
        }

        val resourceJob = activity.lifecycleScope.launch {
            var tick = 0
            while (isActive && !sheetDismissed) {
                refreshResourceMetrics()
                if (tick > 0) {
                    refreshLiveHubStatus(loadAccounts = false)
                }
                tick++
                delay(5000L)
            }
        }
        dialog.setOnDismissListener {
            sheetDismissed = true
            progressJob.cancel()
            cancelFlowJob.cancel()
            resourceJob.cancel()
            skeletonAnims.forEach { it.cancel() }
            ControlCenterMotion.stopPingHalo(dotHubPing)
            ControlCenterMotion.stopPingHalo(dotProxyPing)
            dynamicPingHalos.forEach { ControlCenterMotion.stopPingHalo(it) }
            dynamicPingHalos.clear()
            callbacks.onSheetDismissed(dialog)
        }

        activity.lifecycleScope.launch {
            refreshLiveHubStatus(loadAccounts = true)
        }

        // Quick Actions Selection Pill Dock
        val quickReload = view.findViewById<View>(R.id.sheet_btn_reload)
        val quickRestart = view.findViewById<View>(R.id.sheet_btn_restart)
        val quickTerminal = view.findViewById<View>(R.id.sheet_btn_terminal)
        val quickFiles = view.findViewById<View>(R.id.sheet_btn_browse_files)
        listOf(quickReload, quickRestart, quickTerminal, quickFiles).forEach {
            ControlCenterMotion.attachPressScale(it, 0.94f)
        }
        quickReload.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onReloadWebView()
        }
        quickRestart.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onRestartHub()
        }
        quickTerminal.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onToggleTerminal()
        }
        quickFiles.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onBrowseFiles()
        }

        // Hub, Logs & Updates
        view.findViewById<View>(R.id.sheet_btn_logs).setOnClickListener {
            dialog.dismiss()
            callbacks.onShowLogs()
        }
        view.findViewById<View>(R.id.sheet_btn_clear_cache).setOnClickListener {
            dialog.dismiss()
            callbacks.onClearWebViewCache()
        }
        view.findViewById<View>(R.id.sheet_btn_remote_hub).setOnClickListener {
            dialog.dismiss()
            callbacks.onConfigureRemoteHub()
        }
        view.findViewById<View>(R.id.sheet_btn_reinstall_cli).setOnClickListener {
            if (AntigravityEngine.isInstallRunning()) {
                Toast.makeText(activity, activity.getString(R.string.agy_toast_install_running), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_dialog_reinstall_title)
                .setMessage(R.string.agy_dialog_reinstall_msg)
                .setPositiveButton(R.string.agy_dialog_reinstall_btn) { _, _ ->
                    dialog.dismiss()
                    callbacks.onReinstallCliConfirmed()
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity, destructive = true)
        }

        view.findViewById<View>(R.id.sheet_btn_check_update).setOnClickListener {
            showGlassToast(activity.getString(R.string.agy_toast_checking_updates), palette.primary)
            activity.lifecycleScope.launch {
                val res = AntigravityEngine.checkLatestRelease(activity)
                if (activity.isFinishing || activity.isDestroyed) return@launch
                res.onSuccess { info ->
                    val current = "v${BuildConfig.VERSION_NAME}"
                    if (info.tagName.isNotBlank() && AntigravityEngine.isNewerVersion(info.tagName, current)) {
                        val isHotfix = info.releaseName.contains("hotfix", ignoreCase = true) ||
                            info.releaseBody.contains("[HOTFIX]", ignoreCase = true) ||
                            info.releaseBody.contains("hotfix", ignoreCase = true)
                        AntigravityDialogHelper.showReleaseUpdateDialog(
                            context = activity,
                            info = info,
                            isHotfix = isHotfix,
                            currentTag = current,
                            onDownload = {
                                dialog.dismiss()
                                if (info.downloadApkUrl != null) {
                                    callbacks.onStartInAppUpdate(info)
                                } else {
                                    runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))) }
                                }
                            }
                        )
                    } else {
                        showGlassToast(activity.getString(R.string.agy_toast_up_to_date, current), palette.success)
                    }
                }.onFailure { err ->
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.agy_toast_update_check_failed, err.message ?: ""),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        view.findViewById<View>(R.id.sheet_btn_phantom_fix).setOnClickListener {
            val cmd = "adb shell \"/system/bin/device_config put activity_manager max_phantom_processes 2147483647\""
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_dialog_phantom_title)
                .setMessage(activity.getString(R.string.agy_dialog_phantom_msg, cmd))
                .setPositiveButton(R.string.agy_dialog_phantom_btn) { _, _ ->
                    callbacks.onCopyText("Phantom Process Fix", cmd)
                    showGlassToast(activity.getString(R.string.agy_toast_phantom_copied), palette.success)
                }
                .setNegativeButton(R.string.agy_btn_close, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }

        view.findViewById<View>(R.id.sheet_btn_export_diagnostics).setOnClickListener {
            dialog.dismiss()
            callbacks.onExportDiagnostics()
        }

        val switchBetaUpdates = view.findViewById<Switch>(R.id.switch_beta_updates)
        switchBetaUpdates.isChecked = AntigravityEngine.isBetaUpdateChannelEnabled(activity)
        switchBetaUpdates.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            AntigravityEngine.setBetaUpdateChannelEnabled(activity, checked)
        }

        val switchBugReports = view.findViewById<Switch>(R.id.switch_bug_reports)
        switchBugReports.isChecked = BugReportManager.isEnabled(activity)
        switchBugReports.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            BugReportManager.setEnabled(activity, checked)
        }

        view.findViewById<View>(R.id.sheet_btn_report_bug).setOnClickListener {
            dialog.dismiss()
            BugReportManager.showPreviewDialog(activity, category = "manual")
        }

        // Offline Backup & Restore
        view.findViewById<View>(R.id.sheet_btn_backup_full).setOnClickListener {
            callbacks.onRunBackup(BackupMode.FULL, progressBar, statusText)
        }
        view.findViewById<View>(R.id.sheet_btn_backup_packages).setOnClickListener {
            callbacks.onRunBackup(BackupMode.PACKAGES_ONLY, progressBar, statusText)
        }
        view.findViewById<View>(R.id.sheet_btn_backup_workspace).setOnClickListener {
            callbacks.onRunBackup(BackupMode.CONFIG_PROJECTS, progressBar, statusText)
        }
        view.findViewById<View>(R.id.sheet_btn_backup_save_as).setOnClickListener {
            val modes = arrayOf(BackupMode.FULL, BackupMode.PACKAGES_ONLY, BackupMode.CONFIG_PROJECTS)
            val labels = arrayOf(
                activity.getString(R.string.agy_btn_backup_full),
                activity.getString(R.string.agy_btn_backup_packages),
                activity.getString(R.string.agy_btn_backup_workspace)
            )
            val b = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_dialog_backup_save_as_mode)
                .setItems(labels) { _, which ->
                    callbacks.onSaveBackupAs(modes[which], progressBar, statusText)
                }
                .setNegativeButton(R.string.agy_btn_cancel, null)
            AntigravityDialogHelper.showThemed(b, activity)
        }

        val switchIncludeAccounts = view.findViewById<Switch>(R.id.switch_backup_include_accounts)
        switchIncludeAccounts.isChecked = BackupRestoreEngine.isIncludeAccountsInBackupEnabled(activity)
        switchIncludeAccounts.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            BackupRestoreEngine.setIncludeAccountsInBackupEnabled(activity, checked)
        }

        val switchAutoBackup = view.findViewById<Switch>(R.id.switch_auto_backup_reinstall)
        switchAutoBackup.isChecked = BackupRestoreEngine.isAutoBackupBeforeReinstallEnabled(activity)
        switchAutoBackup.setOnCheckedChangeListener { v, checked ->
            ControlCenterMotion.performTickHaptic(v)
            BackupRestoreEngine.setAutoBackupBeforeReinstallEnabled(activity, checked)
        }

        val txtLastBackup = view.findViewById<TextView>(R.id.txt_last_backup_info)
        val lastBackupMs = BackupRestoreEngine.getLastBackupTimestampMs(activity)
        val lastBackupLabel = if (lastBackupMs > 0L) {
            val days = ((System.currentTimeMillis() - lastBackupMs).coerceAtLeast(0L) / (24L * 60L * 60L * 1000L)).toInt()
            if (days == 0) activity.getString(R.string.agy_last_backup_today)
            else activity.getString(R.string.agy_last_backup_days, days)
        } else {
            activity.getString(R.string.agy_last_backup_never)
        }
        txtLastBackup.text = lastBackupLabel
        summaryBackup.text = lastBackupLabel.substringAfter(": ").ifBlank { lastBackupLabel }
        styleSummaryPill(summaryBackup, if (lastBackupMs > 0L) palette.success else null)

        val btnRestore = view.findViewById<View>(R.id.sheet_btn_restore)
        ControlCenterMotion.attachPressScale(btnRestore, 0.975f)
        btnRestore.setOnClickListener {
            callbacks.onPromptRestore(progressBar, statusText, dialog)
        }

        val btnDonate = view.findViewById<View>(R.id.sheet_btn_donate)
        ControlCenterMotion.attachPressScale(btnDonate, 0.98f)
        btnDonate.setOnClickListener {
            AntigravityDialogHelper.showDonateDialog(
                context = activity,
                onCopyAddress = { addr ->
                    callbacks.onCopyText("Gram (TON) Donation Wallet", addr)
                    showGlassToast(activity.getString(R.string.agy_donate_toast_copied), palette.success)
                },
                onOpenWallet = { uri ->
                    callbacks.onOpenDonateWallet(uri)
                }
            )
        }

        val txtAppVersion = view.findViewById<TextView>(R.id.sheet_txt_app_version)
        txtAppVersion.text = activity.getString(R.string.agy_control_center_version_footer, BuildConfig.VERSION_NAME)
        txtAppVersion.setOnClickListener {
            AntigravityDialogHelper.showChangelogDialog(activity)
        }

        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(Color.TRANSPARENT)
                // Anchor sheet height to ~84% of screen height so expanding sections strictly
                // flow downward instead of pushing the header upward.
                val targetHeight = (activity.resources.displayMetrics.heightPixels * 0.84f).toInt()
                bottomSheet.layoutParams = bottomSheet.layoutParams?.apply {
                    height = targetHeight
                }
                view.layoutParams = view.layoutParams?.apply {
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.isFitToContents = true
                behavior.skipCollapsed = true
                behavior.isDraggable = true
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            }

            // Crisp staggered entrance of top-level blocks
            val entranceTargets = buildList {
                add(cardStatusShell)
                add(dockQuickActions)
                sections.forEach { add(it.card) }
                add(btnDonate)
            }
            ControlCenterMotion.runStaggeredEntrance(entranceTargets)
        }

        dialog.show()
    }

    private fun renderAccountsInSheet(
        palette: AgyPalette,
        txtActiveAccount: TextView,
        summaryAccounts: TextView,
        container: LinearLayout,
        accounts: List<AccountProfile>,
        dialog: BottomSheetDialog,
        activeDiskEmail: String? = null,
        styleSummaryPill: (TextView, Int?) -> Unit,
        showGlassToast: (String, Int) -> Unit
    ) {
        val dp = activity.resources.displayMetrics.density
        container.removeAllViews()
        val activeEmail = accounts.firstOrNull { it.isActive }?.email ?: activeDiskEmail
        txtActiveAccount.text = if (activeEmail != null) {
            activity.getString(R.string.agy_active_account_email, activeEmail)
        } else {
            activity.getString(R.string.agy_active_account_none)
        }
        txtActiveAccount.setTextColor(palette.foreground)
        summaryAccounts.text = activeEmail ?: activity.getString(R.string.agy_summary_none)
        styleSummaryPill(summaryAccounts, if (activeEmail != null) palette.primary else null)

        if (accounts.isEmpty()) {
            val emptyTv = TextView(activity).apply {
                text = activity.getString(R.string.agy_accounts_empty)
                setTextColor(palette.secondaryForeground)
                textSize = 12f
                setPadding(0, (2 * dp).toInt(), 0, (2 * dp).toInt())
            }
            container.addView(emptyTv)
            return
        }

        val now = System.currentTimeMillis()
        for (acct in accounts) {
            val inCooldown = !acct.isActive && acct.isInCooldown(now)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = palette.sidebarRowDrawable(dp, active = acct.isActive)
                val padH = (10 * dp).toInt()
                val padV = (9 * dp).toInt()
                setPadding(padH, padV, padH, padV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * dp).toInt() }
            }

            // Status dot matching .agy-sidebar-row
            val dotColor = when {
                acct.isActive -> palette.primary
                inCooldown -> palette.warning
                else -> palette.mutedForeground
            }
            row.addView(View(activity).apply {
                background = palette.ovalDrawable(dotColor)
                layoutParams = LinearLayout.LayoutParams((7 * dp).toInt(), (7 * dp).toInt()).apply {
                    marginEnd = (9 * dp).toInt()
                }
            })

            // Email + Status subtitle
            val col = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * dp).toInt()
                }
            }
            col.addView(TextView(activity).apply {
                text = "\u200E${acct.email}\u200E"
                setTextColor(palette.foreground)
                textSize = 12.5f
                setTypeface(Typeface.DEFAULT, if (acct.isActive) Typeface.BOLD else Typeface.NORMAL)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            })

            val subLabel: String?
            val subColor: Int
            when {
                acct.isActive -> {
                    subLabel = activity.getString(R.string.agy_account_suffix_active).trim().removePrefix("•").trim()
                    subColor = palette.primary
                }
                inCooldown -> {
                    val remMs = (acct.cooldownUntil - now).coerceAtLeast(1L)
                    val totalMins = ((remMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                    val hrs = totalMins / 60
                    val mins = totalMins % 60
                    subLabel = when {
                        hrs > 0 && mins > 0 -> activity.getString(R.string.agy_cooldown_hr_min_left, hrs, mins)
                        hrs > 0 -> activity.getString(R.string.agy_cooldown_hr_left, hrs)
                        else -> activity.getString(R.string.agy_cooldown_min_left, mins)
                    }
                    subColor = palette.warning
                }
                else -> {
                    subLabel = null
                    subColor = palette.mutedForeground
                }
            }
            if (!subLabel.isNullOrBlank()) {
                col.addView(TextView(activity).apply {
                    text = subLabel
                    textSize = 10.5f
                    setTextColor(subColor)
                    maxLines = 1
                })
            }
            row.addView(col)

            if (!acct.isActive) {
                val btnSwitch = TextView(activity).apply {
                    text = activity.getString(R.string.agy_btn_switch)
                    setTextColor(palette.primaryForeground)
                    background = palette.primaryButtonDrawable(dp, radiusDp = 999f)
                    textSize = 11f
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding((11 * dp).toInt(), (5 * dp).toInt(), (11 * dp).toInt(), (5 * dp).toInt())
                    setOnClickListener {
                        ControlCenterMotion.performTickHaptic(it)
                        dialog.dismiss()
                        callbacks.onSwitchAccount(acct)
                    }
                }
                ControlCenterMotion.attachPressScale(btnSwitch, 0.94f)
                row.addView(btnSwitch)

                val btnDelete = ImageView(activity).apply {
                    setImageResource(R.drawable.ic_agy_close)
                    imageTintList = ColorStateList.valueOf(palette.mutedForeground)
                    val pad = (6 * dp).toInt()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = LinearLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt()).apply {
                        marginStart = (4 * dp).toInt()
                    }
                    setOnClickListener {
                        val b = AntigravityDialogHelper.builder(activity)
                            .setTitle(R.string.agy_confirm_delete_account_title)
                            .setMessage(activity.getString(R.string.agy_confirm_delete_account_msg, acct.email))
                            .setPositiveButton(R.string.agy_btn_remove) { _, _ ->
                                activity.lifecycleScope.launch {
                                    val removed = withContext(Dispatchers.IO) { accountManager.removeAccount(acct.id) }
                                    if (removed && !activity.isFinishing && !activity.isDestroyed) {
                                        val (updated, diskEmail) = withContext(Dispatchers.IO) {
                                            accountManager.listAccounts() to accountManager.getActiveEmail()
                                        }
                                        renderAccountsInSheet(
                                            palette,
                                            txtActiveAccount,
                                            summaryAccounts,
                                            container,
                                            updated,
                                            dialog,
                                            diskEmail,
                                            styleSummaryPill,
                                            showGlassToast
                                        )
                                        showGlassToast(
                                            activity.getString(R.string.agy_toast_account_removed, acct.email),
                                            palette.mutedForeground
                                        )
                                    }
                                }
                            }
                            .setNegativeButton(R.string.agy_btn_cancel, null)
                        AntigravityDialogHelper.showThemed(b, activity, destructive = true)
                    }
                }
                row.addView(btnDelete)
            }
            container.addView(row)
        }
    }
}
