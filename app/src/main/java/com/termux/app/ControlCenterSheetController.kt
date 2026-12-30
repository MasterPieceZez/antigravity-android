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
        fun onShowLogsTab(tabIndex: Int)
        fun onClearWebViewCache()
        fun onReinstallCliConfirmed()
        fun onConfigureRemoteHub()
        fun onOpenEndpointSwitcher()
        fun onOpenFontStudio()
        fun onOpenCustomApi()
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
        AntigravityFontManager.applyToViewTree(view, activity)
        dialog.setContentView(view)

        val prefs = activity.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val sheetScroll = view.findViewById<NestedScrollView>(R.id.sheet_scroll_view)
        val sheetRoot = view.findViewById<ViewGroup>(R.id.sheet_root_content)

        // In-sheet .surface-glass Toast helper
        val glassToast = view.findViewById<View>(R.id.sheet_glass_toast)
        val glassToastText = view.findViewById<TextView>(R.id.sheet_toast_text)
        fun showGlassToast(msg: String) {
            if (activity.isFinishing || activity.isDestroyed) return
            ControlCenterMotion.showInSheetToast(glassToast, glassToastText, msg)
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
        val btnStatusRefresh = view.findViewById<ImageButton>(R.id.btn_status_refresh)
        val txtEngine = view.findViewById<TextView>(R.id.txt_status_engine)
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
                val ph = (8 * dp).toInt()
                val pv = (2.5f * dp).toInt()
                pill.setPadding(ph, pv, ph, pv)
            } else {
                pill.background = null
                pill.setTextColor(palette.mutedForeground)
                pill.setPadding(0, 0, 0, 0)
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
                keywords = "accounts google quota switch login sign in region bypass email custom api byok openai openrouter 9router opencode ollama anthropic gemini key model"
            ),
            DropdownSection(
                card = view.findViewById(R.id.card_section_display),
                iconBadge = view.findViewById(R.id.icon_badge_display),
                iconView = view.findViewById(R.id.icon_display),
                header = view.findViewById(R.id.header_display),
                body = view.findViewById(R.id.body_display),
                chevron = view.findViewById(R.id.chevron_display),
                summary = summaryDisplay,
                keywords = "display language locale rtl bidi persian floating pill pull refresh zoom scale text font typography jakarta vazirmatn jetbrains mono"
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
                keywords = "v2ray xray proxy vpn vless vmess trojan shadowsocks ss qr subscription ping latency routing fragment bypass iran failover"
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
            target.iconBadge.background = null
            target.iconView.imageTintList = ColorStateList.valueOf(
                if (expand) palette.foreground else palette.secondaryForeground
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
            ControlCenterMotion.attachPressScale(sec.card, 0.985f)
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
            fastPickBar.background = palette.fastPickDrawable(dp, focused = hasFocus, elevated = true)
            palette.applyFastPickElevation(fastPickBar, dp, focused = hasFocus)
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
                if (fastPickOpen) palette.primaryForeground else palette.secondaryForeground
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

        // Accounts & Quota + Custom API (BYOK)
        val rowCustomApi = view.findViewById<View>(R.id.row_custom_api)
        val txtCustomApiValue = view.findViewById<TextView>(R.id.txt_custom_api_value)
        val activeCustomApi = AntigravityCustomApiStore.getActiveProfile(activity)
        val customApiActive = AntigravityCustomApiStore.isActiveAndConfigured(activity) && activeCustomApi != null
        txtCustomApiValue.text = if (customApiActive && activeCustomApi != null) {
            "${activeCustomApi.name} · ${activeCustomApi.modelId}"
        } else {
            activity.getString(R.string.agy_custom_api_off)
        }
        ControlCenterMotion.attachPressScale(rowCustomApi, 0.98f)
        rowCustomApi.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onOpenCustomApi()
        }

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
                tv.background = palette.chipDrawable(dp, selected = active)
                tv.setTextColor(if (active) palette.primaryForeground else palette.secondaryForeground)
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
                val targetProg = ((clamped - 75) / 5).coerceIn(0, 15)
                ControlCenterMotion.animateSeekBarTo(seekZoom, targetProg)
                txtZoomValue.text = "${clamped}%"
                updateDisplaySummary(clamped)
                prefs.edit().putInt("webview_text_zoom", clamped).apply()
                callbacks.onApplyWebViewTextZoom(clamped)
                showGlassToast(activity.getString(R.string.agy_cc_toast_zoom_preset, clamped))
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
        ControlCenterMotion.attachPressScale(rowAppLang, 0.98f)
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
            AntigravityDialogHelper.showChoiceDialog(
                context = activity,
                title = activity.getString(R.string.agy_dialog_app_language_title),
                items = labels,
                selectedIndex = curIdx
            ) { which ->
                val chosen = tags[which]
                dialog.dismiss()
                AntigravityLocaleHelper.setSelectedLanguage(activity, chosen)
                callbacks.onAppLanguageChanged(chosen)
            }
        }

        val rowFontStudio = view.findViewById<View>(R.id.row_font_studio)
        val txtFontStudioValue = view.findViewById<TextView>(R.id.txt_font_studio_value)
        txtFontStudioValue.text = AntigravityFontManager.summaryLabel(activity)
        ControlCenterMotion.attachPressScale(rowFontStudio, 0.98f)
        rowFontStudio.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onOpenFontStudio()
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
            styleSummaryPill(summarySecurity, if (method != AppLockMethod.NONE) palette.success else null)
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

        ControlCenterMotion.attachPressScale(rowLockTimeout, 0.98f)
        rowLockTimeout.setOnClickListener {
            val options = AntigravityLockStore.RELOCK_TIMEOUT_OPTIONS_SECONDS
            val labels = options.map { formatLockTimeoutLabel(it) }.toTypedArray()
            val curSec = AntigravityLockStore.getRelockTimeoutSeconds(activity)
            val curIdx = options.indexOf(curSec).coerceAtLeast(0)
            AntigravityDialogHelper.showChoiceDialog(
                context = activity,
                title = activity.getString(R.string.agy_lock_timeout_dialog_title),
                items = labels,
                selectedIndex = curIdx
            ) { which ->
                val chosenSec = options[which]
                AntigravityLockStore.setRelockTimeoutSeconds(activity, chosenSec)
                txtLockTimeoutValue.text = formatLockTimeoutLabel(chosenSec)
            }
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
                        showGlassToast(activity.getString(R.string.agy_lock_toast_updated))
                    }
                    AppLockMethod.PATTERN -> callbacks.onSetupPattern {
                        refreshSecuritySection()
                        showGlassToast(activity.getString(R.string.agy_lock_toast_updated))
                    }
                    else -> Unit
                }
            }
        }

        btnLockNow.setOnClickListener {
            dialog.dismiss()
            callbacks.onLockNow()
        }

        ControlCenterMotion.attachPressScale(rowLockMode, 0.98f)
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
            AntigravityDialogHelper.showChoiceDialog(
                context = activity,
                title = activity.getString(R.string.agy_lock_method_label),
                items = labels,
                selectedIndex = curIdx
            ) { which ->
                val chosen = methods[which]
                if (chosen == AntigravityLockStore.getLockMethod(activity)) return@showChoiceDialog
                callbacks.onVerifyCurrentLock {
                    when (chosen) {
                        AppLockMethod.NONE -> {
                            AntigravityLockStore.clearLock(activity)
                            refreshSecuritySection()
                            showGlassToast(activity.getString(R.string.agy_lock_toast_disabled))
                        }
                        AppLockMethod.BIOMETRIC_ONLY -> {
                            callbacks.onTriggerBiometricVerify(
                                true,
                                { err -> Toast.makeText(activity, err, Toast.LENGTH_SHORT).show() }
                            ) {
                                AntigravityLockStore.setBiometricOnly(activity)
                                refreshSecuritySection()
                                showGlassToast(activity.getString(R.string.agy_lock_toast_updated))
                            }
                        }
                        AppLockMethod.NUMERIC_PIN -> {
                            callbacks.onSetupNumericPin {
                                refreshSecuritySection()
                                showGlassToast(activity.getString(R.string.agy_lock_toast_updated))
                            }
                        }
                        AppLockMethod.PATTERN -> {
                            callbacks.onSetupPattern {
                                refreshSecuritySection()
                                showGlassToast(activity.getString(R.string.agy_lock_toast_updated))
                            }
                        }
                    }
                }
            }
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
        ControlCenterMotion.attachPressScale(rowIdleSleep, 0.98f)
        rowIdleSleep.setOnClickListener {
            val options = AntigravityBackgroundController.IDLE_SLEEP_OPTIONS_MINUTES
            val labels = options.map { formatIdleSleepLabel(it) }.toTypedArray()
            val curMinutes = AntigravityBackgroundController.getIdleSleepMinutes(activity)
            val curIdx = options.indexOf(curMinutes).coerceAtLeast(0)
            AntigravityDialogHelper.showChoiceDialog(
                context = activity,
                title = activity.getString(R.string.agy_dialog_idle_sleep_title),
                items = labels,
                selectedIndex = curIdx
            ) { which ->
                val mins = options[which]
                AntigravityBackgroundController.setIdleSleepMinutes(activity, mins)
                txtIdleSleepValue.text = formatIdleSleepLabel(mins)
                updatePowerSummary(mins)
            }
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

        // V2Ray / Proxy (In-App) — Proxy 2.0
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
        val btnProxyRefreshSubs = view.findViewById<View>(R.id.btn_proxy_refresh_subs)
        val btnProxyLogs = view.findViewById<View>(R.id.btn_proxy_logs)
        val txtProxyQuotaBanner = view.findViewById<TextView>(R.id.txt_proxy_quota_banner)
        val listProxySubs = view.findViewById<LinearLayout>(R.id.list_proxy_subscriptions)
        val inputProxySearch = view.findViewById<EditText>(R.id.input_proxy_search)
        val txtProxyProfilesEmpty = view.findViewById<TextView>(R.id.txt_proxy_profiles_empty)
        val listProxyProfiles = view.findViewById<LinearLayout>(R.id.list_proxy_profiles)
        val switchTlsFragment = view.findViewById<Switch>(R.id.switch_proxy_tls_fragment)
        val switchBypassIr = view.findViewById<Switch>(R.id.switch_proxy_bypass_ir)
        val switchBypassLan = view.findViewById<Switch>(R.id.switch_proxy_bypass_lan)
        val switchAutoFailover = view.findViewById<Switch>(R.id.switch_proxy_auto_failover)
        val switchScopeHub = view.findViewById<Switch>(R.id.switch_proxy_scope_hub)
        val switchScopeDownloads = view.findViewById<Switch>(R.id.switch_proxy_scope_downloads)
        val switchScopeWebView = view.findViewById<Switch>(R.id.switch_proxy_scope_webview)
        val switchScopeTerminal = view.findViewById<Switch>(R.id.switch_proxy_scope_terminal)

        var suppressProxyToggle = false
        var lastPingMs: Long? = null
        var proxySearchQuery = ""

        fun formatTrafficGb(bytes: Long): String =
            if (bytes < 1024L * 1024L * 1024L) {
                String.format(java.util.Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
            } else {
                String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            }

        fun refreshProxyUi() {
            if (activity.isFinishing || activity.isDestroyed) return
            val coreInstalled = AntigravityProxyManager.isCoreInstalled()
            val coreVer = AntigravityProxyManager.getInstalledCoreVersion() ?: "installed"
            val enabled = AntigravityProxyManager.isEnabled(activity)
            val running = AntigravityProxyManager.isRunning()
            val allProfiles = AntigravityProxyManager.listProfiles(activity)
            val active = AntigravityProxyManager.getActiveProfile(activity)
            val subs = AntigravityProxyManager.listSubscriptions(activity)
            val quotaBanner = AntigravityProxyManager.getQuotaBanner(activity)

            txtProxyCoreStatus.text = if (coreInstalled) {
                activity.getString(R.string.agy_proxy_core_installed, coreVer)
            } else {
                activity.getString(R.string.agy_proxy_core_missing)
            }
            btnProxyInstallCore.text = activity.getString(
                if (coreInstalled) R.string.agy_proxy_btn_update_core else R.string.agy_proxy_btn_install_core
            )

            if (quotaBanner.isNotEmpty()) {
                txtProxyQuotaBanner.visibility = View.VISIBLE
                txtProxyQuotaBanner.text = quotaBanner
                txtProxyQuotaBanner.setTextColor(palette.foreground)
            } else {
                txtProxyQuotaBanner.visibility = View.GONE
            }

            if (subs.isNotEmpty()) {
                listProxySubs.visibility = View.VISIBLE
                listProxySubs.removeAllViews()
                for (sub in subs) {
                    val subRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = palette.flatMutedTileDrawable(dp, 10f)
                        setPadding((10 * dp).toInt(), (7 * dp).toInt(), (8 * dp).toInt(), (7 * dp).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = (4 * dp).toInt() }
                    }
                    val infoCol = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    infoCol.addView(TextView(activity).apply {
                        text = "${sub.name} (${sub.nodeCount})"
                        textSize = 11.5f
                        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                        setTextColor(palette.foreground)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    val metaParts = mutableListOf<String>()
                    if (sub.hasTrafficInfo()) {
                        val rem = (sub.totalBytes - sub.usedBytes()).coerceAtLeast(0L)
                        metaParts.add("${formatTrafficGb(rem)} / ${formatTrafficGb(sub.totalBytes)} left")
                    }
                    if (sub.expireEpochSec > 0L) {
                        val daysLeft = ((sub.expireEpochSec * 1000L - System.currentTimeMillis()) / 86_400_000L).toInt()
                        if (daysLeft >= 0) metaParts.add("${daysLeft}d left") else metaParts.add("Expired")
                    }
                    if (metaParts.isEmpty() && sub.infoText.isNotBlank()) {
                        metaParts.add(sub.infoText)
                    }
                    if (metaParts.isNotEmpty()) {
                        infoCol.addView(TextView(activity).apply {
                            text = metaParts.joinToString(" · ")
                            textSize = 10.5f
                            setTextColor(palette.mutedForeground)
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                        })
                    }
                    subRow.addView(infoCol)
                    subRow.addView(TextView(activity).apply {
                        text = "↻"
                        textSize = 14f
                        setTextColor(palette.foreground)
                        setPadding((8 * dp).toInt(), (4 * dp).toInt(), (6 * dp).toInt(), (4 * dp).toInt())
                        setOnClickListener {
                            ControlCenterMotion.performTickHaptic(it)
                            showGlassToast(activity.getString(R.string.agy_proxy_sub_refreshing))
                            activity.lifecycleScope.launch {
                                val res = AntigravityProxyManager.importSubscription(activity, sub.url, sub.name, sub.id)
                                res.onSuccess { c -> showGlassToast(activity.getString(R.string.agy_proxy_toast_sub_added, c)) }
                                    .onFailure { e -> Toast.makeText(activity, e.message ?: "error", Toast.LENGTH_SHORT).show() }
                                refreshProxyUi()
                            }
                        }
                    })
                    subRow.addView(ImageView(activity).apply {
                        setImageResource(R.drawable.ic_agy_close)
                        imageTintList = ColorStateList.valueOf(palette.mutedForeground)
                        val p = (5 * dp).toInt()
                        setPadding(p, p, p, p)
                        layoutParams = LinearLayout.LayoutParams((26 * dp).toInt(), (26 * dp).toInt())
                        setOnClickListener {
                            AntigravityProxyManager.removeSubscription(activity, sub.id, deleteNodes = true)
                            refreshProxyUi()
                        }
                    })
                    listProxySubs.addView(subRow)
                }
            } else {
                listProxySubs.visibility = View.GONE
            }

            if (running && active != null) {
                val ping = lastPingMs ?: active.lastLatencyMs.takeIf { it > 0 }
                txtProxyStatus.text = if (ping != null) {
                    activity.getString(R.string.agy_proxy_status_running_ping, active.protocol.uppercase(), ping)
                } else {
                    activity.getString(R.string.agy_proxy_status_running, active.protocol.uppercase(), AntigravityProxyManager.HTTP_PORT)
                }
                summaryProxy.text = if (ping != null) {
                    "${active.protocol.uppercase()} · ${ping}ms"
                } else {
                    active.protocol.uppercase()
                }
                styleSummaryPill(summaryProxy, palette.success)
            } else {
                txtProxyStatus.text = activity.getString(R.string.agy_proxy_status_stopped)
                when {
                    !coreInstalled -> {
                        summaryProxy.text = activity.getString(R.string.agy_proxy_summary_no_core)
                        styleSummaryPill(summaryProxy, null)
                    }
                    enabled -> {
                        summaryProxy.text = activity.getString(R.string.agy_proxy_summary_on)
                        styleSummaryPill(summaryProxy, palette.success)
                    }
                    else -> {
                        summaryProxy.text = activity.getString(R.string.agy_proxy_summary_off)
                        styleSummaryPill(summaryProxy, null)
                    }
                }
            }

            suppressProxyToggle = true
            switchProxyEnabled.isChecked = enabled
            val adv = AntigravityProxyManager.getAdvancedOptions(activity)
            switchTlsFragment.isChecked = adv.tlsFragmentEnabled
            switchBypassIr.isChecked = adv.bypassIranEnabled
            switchBypassLan.isChecked = adv.bypassLanEnabled
            switchAutoFailover.isChecked = AntigravityProxyManager.isAutoFailoverEnabled(activity)
            val scope = AntigravityProxyManager.getRoutingScope(activity)
            switchScopeHub.isChecked = scope.hubEnabled
            switchScopeDownloads.isChecked = scope.downloadsEnabled
            switchScopeWebView.isChecked = scope.webViewEnabled
            switchScopeTerminal.isChecked = scope.terminalEnabled
            suppressProxyToggle = false

            inputProxySearch.visibility = if (allProfiles.size > 5) View.VISIBLE else View.GONE
            val profiles = if (proxySearchQuery.isBlank()) allProfiles else allProfiles.filter {
                it.name.contains(proxySearchQuery, ignoreCase = true) ||
                    it.protocol.contains(proxySearchQuery, ignoreCase = true) ||
                    it.server.contains(proxySearchQuery, ignoreCase = true)
            }

            txtProxyProfilesEmpty.visibility = if (profiles.isEmpty()) View.VISIBLE else View.GONE
            listProxyProfiles.removeAllViews()
            for (p in profiles) {
                val isActive = p.id == active?.id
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
                                    showGlassToast(activity.getString(R.string.agy_proxy_toast_started))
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
                        activity.getString(R.string.agy_proxy_action_share_qr),
                        activity.getString(R.string.agy_proxy_action_edit),
                        activity.getString(R.string.agy_proxy_action_rename),
                        activity.getString(R.string.agy_proxy_action_test_all),
                        activity.getString(R.string.agy_proxy_action_prune_dead)
                    )
                    AntigravityDialogHelper.showChoiceDialog(
                        context = activity,
                        title = p.name,
                        items = actions
                    ) { which ->
                        when (which) {
                            0 -> {
                                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("Proxy URI", p.rawConfig))
                                showGlassToast(activity.getString(R.string.agy_proxy_toast_uri_copied))
                            }
                            1 -> {
                                AntigravityDialogHelper.showQrCodeDialog(
                                    context = activity,
                                    title = p.name,
                                    subtitle = "${p.protocol.uppercase()} · ${p.server}:${p.port}",
                                    qrContent = p.rawConfig,
                                    onCopy = { uri ->
                                        callbacks.onCopyText("Proxy URI", uri)
                                        showGlassToast(activity.getString(R.string.agy_proxy_toast_uri_copied))
                                    }
                                )
                            }
                            2 -> {
                                AntigravityDialogHelper.showInputDialog(
                                    context = activity,
                                    title = activity.getString(R.string.agy_proxy_action_edit),
                                    hint = activity.getString(R.string.agy_proxy_dialog_paste_hint),
                                    initialText = p.rawConfig,
                                    multiLine = true
                                ) { edited ->
                                    val res = AntigravityProxyManager.updateProfileRawConfig(activity, p.id, edited)
                                    res.onSuccess {
                                        showGlassToast(activity.getString(R.string.agy_proxy_toast_updated))
                                        refreshProxyUi()
                                    }.onFailure { err ->
                                        Toast.makeText(activity, err.message ?: "invalid", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                            3 -> {
                                AntigravityDialogHelper.showInputDialog(
                                    context = activity,
                                    title = activity.getString(R.string.agy_proxy_action_rename),
                                    hint = p.name,
                                    initialText = p.name,
                                    positiveLabel = activity.getString(android.R.string.ok)
                                ) { rawName ->
                                    val newName = rawName.trim()
                                    if (AntigravityProxyManager.renameProfile(activity, p.id, newName)) {
                                        showGlassToast(activity.getString(R.string.agy_proxy_toast_renamed))
                                        refreshProxyUi()
                                    }
                                }
                            }
                            4 -> {
                                showGlassToast(activity.getString(R.string.agy_proxy_ping_real_running))
                                activity.lifecycleScope.launch {
                                    val fastest = AntigravityProxyManager.testAllProfilesRealDelayAndPickFastest(activity)
                                    if (fastest != null) {
                                        AntigravityProxyManager.setActiveProfileId(activity, fastest.id)
                                        lastPingMs = fastest.lastLatencyMs
                                        showGlassToast("${fastest.name}: ${fastest.lastLatencyMs}ms")
                                    } else {
                                        showGlassToast(
                                            activity.getString(R.string.agy_proxy_toast_ping_fail, activity.getString(R.string.agy_proxy_latency_timeout))
                                        )
                                    }
                                    refreshProxyUi()
                                }
                            }
                            5 -> {
                                val removed = AntigravityProxyManager.removeUnreachableProfiles(activity)
                                val msg = if (removed > 0) {
                                    activity.getString(R.string.agy_proxy_toast_pruned, removed)
                                } else {
                                    activity.getString(R.string.agy_proxy_toast_none_unreachable)
                                }
                                showGlassToast(msg)
                                refreshProxyUi()
                            }
                        }
                    }
                    true
                }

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

                // Color-coded Latency Pill Badge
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
                        showGlassToast(activity.getString(R.string.agy_proxy_toast_deleted))
                        refreshProxyUi()
                    }
                }
                row.addView(btnDel)
                listProxyProfiles.addView(row)
            }
        }

        inputProxySearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                proxySearchQuery = s?.toString()?.trim().orEmpty()
                refreshProxyUi()
            }
        })

        fun addRawConfigAndRefresh(raw: String) {
            val trimmed = raw.trim()
            if ((trimmed.startsWith("https://", true) || trimmed.startsWith("http://", true)) &&
                !trimmed.contains('\n') &&
                AntigravityProxyManager.extractShareableProxyInputs(trimmed).isEmpty()
            ) {
                showGlassToast(activity.getString(R.string.agy_proxy_sub_refreshing))
                activity.lifecycleScope.launch {
                    val res = AntigravityProxyManager.importSubscription(activity, trimmed)
                    res.onSuccess { count ->
                        showGlassToast(activity.getString(R.string.agy_proxy_toast_sub_added, count))
                    }.onFailure { err ->
                        Toast.makeText(activity, activity.getString(R.string.agy_proxy_toast_failed, err.message ?: "error"), Toast.LENGTH_LONG).show()
                    }
                    refreshProxyUi()
                }
                return
            }

            val res = AntigravityProxyManager.addProfilesFromBulkText(activity, trimmed)
            res.onSuccess { bulk ->
                val msg = when {
                    bulk.addedCount == 1 && bulk.skippedInfoCount == 0 && bulk.firstAdded != null ->
                        activity.getString(R.string.agy_proxy_toast_added, bulk.firstAdded.name)
                    bulk.skippedInfoCount > 0 ->
                        activity.getString(R.string.agy_proxy_toast_bulk_added_info, bulk.addedCount, bulk.skippedInfoCount)
                    else ->
                        activity.getString(R.string.agy_proxy_toast_bulk_added, bulk.addedCount)
                }
                showGlassToast(msg)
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
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_need_core))
                    suppressProxyToggle = true
                    switchProxyEnabled.isChecked = false
                    suppressProxyToggle = false
                    return@setOnCheckedChangeListener
                }
                val active = AntigravityProxyManager.getActiveProfile(activity)
                if (active == null) {
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_need_profile))
                    suppressProxyToggle = true
                    switchProxyEnabled.isChecked = false
                    suppressProxyToggle = false
                    return@setOnCheckedChangeListener
                }
                AntigravityProxyManager.setEnabled(activity, true)
                activity.lifecycleScope.launch {
                    val res = AntigravityProxyManager.start(activity, active)
                    if (res.isSuccess) {
                        showGlassToast(activity.getString(R.string.agy_proxy_toast_started))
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
                showGlassToast(activity.getString(R.string.agy_proxy_toast_stopped))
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
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_core_ok, ver))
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
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_core_ok, ver))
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
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(activity)?.toString()?.trim().orEmpty()
            val hasProxyOrSub = AntigravityProxyManager.extractShareableProxyInputs(clipText).isNotEmpty() ||
                clipText.startsWith("https://", true) ||
                clipText.startsWith("http://", true) ||
                clipText.startsWith("{")
            val prefill = if (hasProxyOrSub) clipText else ""
            AntigravityDialogHelper.showInputDialog(
                context = activity,
                title = activity.getString(R.string.agy_proxy_dialog_paste_title),
                hint = activity.getString(R.string.agy_proxy_dialog_paste_hint),
                initialText = prefill,
                multiLine = true
            ) { raw ->
                addRawConfigAndRefresh(raw)
            }
        }

        btnProxyRefreshSubs.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            showGlassToast(activity.getString(R.string.agy_proxy_sub_refreshing))
            activity.lifecycleScope.launch {
                val res = AntigravityProxyManager.refreshAllSubscriptions(activity)
                res.onSuccess { count ->
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_sub_added, count))
                }.onFailure { err ->
                    Toast.makeText(activity, err.message ?: "error", Toast.LENGTH_SHORT).show()
                }
                refreshProxyUi()
            }
        }

        btnProxyLogs.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onShowLogsTab(1)
        }

        btnProxyScanQr.setOnClickListener {
            callbacks.onScanProxyQr { scanned ->
                addRawConfigAndRefresh(scanned)
            }
        }

        btnProxySub.setOnClickListener {
            val savedSubUrl = AntigravityProxyManager.getLastSubscriptionUrl(activity)
            AntigravityDialogHelper.showInputDialog(
                context = activity,
                title = activity.getString(R.string.agy_proxy_dialog_sub_title),
                hint = activity.getString(R.string.agy_proxy_dialog_sub_hint),
                initialText = savedSubUrl,
                multiLine = false
            ) { rawUrl ->
                val url = rawUrl.trim()
                if (url.isNotEmpty()) {
                    activity.lifecycleScope.launch {
                        val res = AntigravityProxyManager.importSubscription(activity, url)
                        res.onSuccess { count ->
                            showGlassToast(activity.getString(R.string.agy_proxy_toast_sub_added, count))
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
        }

        fun runBatchPingAndSelectFastest() {
            btnProxyPing.isEnabled = false
            showGlassToast(activity.getString(R.string.agy_proxy_ping_real_running))
            activity.lifecycleScope.launch {
                val fastest = AntigravityProxyManager.testAllProfilesRealDelayAndPickFastest(activity)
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
                        "${fastest.name}: ${activity.getString(R.string.agy_proxy_toast_ping_ok, fastest.lastLatencyMs)}"
                    )
                } else {
                    lastPingMs = null
                    showGlassToast(
                        activity.getString(R.string.agy_proxy_toast_ping_fail, "no reachable nodes")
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
                    showGlassToast(activity.getString(R.string.agy_proxy_toast_ping_ok, ms))
                }.onFailure { err ->
                    lastPingMs = null
                    showGlassToast(
                        activity.getString(R.string.agy_proxy_toast_ping_fail, err.message ?: "timeout")
                    )
                }
                refreshProxyUi()
            }
        }
        btnProxyPing.setOnLongClickListener {
            runBatchPingAndSelectFastest()
            true
        }

        fun saveAdvAndRestartIfRunning(updated: ProxyAdvancedOptions) {
            AntigravityProxyManager.setAdvancedOptions(activity, updated)
            if (AntigravityProxyManager.isRunning()) {
                activity.lifecycleScope.launch {
                    val res = AntigravityProxyManager.start(activity)
                    if (res.isFailure) {
                        Toast.makeText(activity, res.exceptionOrNull()?.message ?: "Xray restart failed", Toast.LENGTH_SHORT).show()
                    }
                    refreshProxyUi()
                }
            }
        }

        switchTlsFragment.setOnCheckedChangeListener { v, checked ->
            if (suppressProxyToggle) return@setOnCheckedChangeListener
            ControlCenterMotion.performTickHaptic(v)
            saveAdvAndRestartIfRunning(AntigravityProxyManager.getAdvancedOptions(activity).copy(tlsFragmentEnabled = checked))
        }
        switchBypassIr.setOnCheckedChangeListener { v, checked ->
            if (suppressProxyToggle) return@setOnCheckedChangeListener
            ControlCenterMotion.performTickHaptic(v)
            saveAdvAndRestartIfRunning(AntigravityProxyManager.getAdvancedOptions(activity).copy(bypassIranEnabled = checked))
        }
        switchBypassLan.setOnCheckedChangeListener { v, checked ->
            if (suppressProxyToggle) return@setOnCheckedChangeListener
            ControlCenterMotion.performTickHaptic(v)
            saveAdvAndRestartIfRunning(AntigravityProxyManager.getAdvancedOptions(activity).copy(bypassLanEnabled = checked))
        }
        switchAutoFailover.setOnCheckedChangeListener { v, checked ->
            if (suppressProxyToggle) return@setOnCheckedChangeListener
            ControlCenterMotion.performTickHaptic(v)
            AntigravityProxyManager.setAutoFailoverEnabled(activity, checked)
            if (checked && AntigravityProxyManager.isRunning()) {
                AntigravityProxyManager.startFailoverWatchdog(activity)
            } else if (!checked) {
                AntigravityProxyManager.stopFailoverWatchdog()
            }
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

            txtEngine.text = if (health.engineReady) {
                activity.getString(R.string.agy_status_engine_active, abiLabel)
            } else {
                activity.getString(R.string.agy_status_engine_init)
            }

            if (customHubUrl != null) {
                val hostLabel = AntigravityEngine.extractOrigin(customHubUrl) ?: customHubUrl
                txtEndpoint.text = hostLabel.removePrefix("https://").removePrefix("http://")
                txtHub.text = activity.getString(
                    if (remoteReachable) R.string.agy_status_hub_remote_online else R.string.agy_status_hub_remote_offline,
                    hostLabel
                )
                summaryHubTools.text = activity.getString(R.string.agy_summary_remote)
                styleSummaryPill(summaryHubTools, null)
            } else if (AntigravityCustomApiStore.isActiveAndConfigured(activity)) {
                val bridgeUp = AntigravityBackgroundController.isCustomApiBridgeListening() ||
                    withContext(Dispatchers.IO) { AntigravityEngine.isPortOpen(AntigravityCustomApiStore.BRIDGE_PORT, 150) }
                val activeProf = AntigravityCustomApiStore.getActiveProfile(activity)
                txtEndpoint.text = "127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT} (BYOK)"
                txtHub.text = if (bridgeUp) {
                    "Custom API (${activeProf?.name ?: "BYOK"}): Online"
                } else {
                    "Custom API Bridge (${AntigravityCustomApiStore.BRIDGE_PORT}): Offline"
                }
                summaryHubTools.text = "Custom API"
                styleSummaryPill(summaryHubTools, if (bridgeUp) palette.success else null)
            } else {
                txtEndpoint.text = "localhost:${AntigravityEngine.HUB_PORT}"
                txtHub.text = activity.getString(
                    if (health.hubReady) R.string.agy_status_hub_online else R.string.agy_status_hub_offline
                )
                summaryHubTools.text = activity.getString(R.string.agy_summary_local)
                styleSummaryPill(summaryHubTools, null)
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
                showGlassToast(activity.getString(R.string.agy_cc_toast_refreshed))
            }
        }

        // QoL: 1-tap Endpoint Switcher on endpoint pill
        txtEndpoint.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            dialog.dismiss()
            callbacks.onOpenEndpointSwitcher()
        }

        // QoL: Tap status pane to copy live runtime summary
        ControlCenterMotion.attachPressScale(cardStatusPane, 0.985f)
        cardStatusPane.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            callbacks.onCopyText("Antigravity Status", latestStatusCopySummary)
            showGlassToast(activity.getString(R.string.agy_cc_toast_status_copied))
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
            AntigravityDialogHelper.showConfirmDialog(
                context = activity,
                title = activity.getString(R.string.agy_dialog_reinstall_title),
                message = activity.getString(R.string.agy_dialog_reinstall_msg),
                positiveLabel = activity.getString(R.string.agy_dialog_reinstall_btn),
                destructive = true,
                onConfirm = {
                    dialog.dismiss()
                    callbacks.onReinstallCliConfirmed()
                }
            )
        }

        view.findViewById<View>(R.id.sheet_btn_check_update).setOnClickListener {
            showGlassToast(activity.getString(R.string.agy_toast_checking_updates))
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
                        showGlassToast(activity.getString(R.string.agy_toast_up_to_date, current))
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
            AntigravityDialogHelper.showConfirmDialog(
                context = activity,
                title = activity.getString(R.string.agy_dialog_phantom_title),
                message = activity.getString(R.string.agy_dialog_phantom_msg, cmd),
                positiveLabel = activity.getString(R.string.agy_dialog_phantom_btn),
                negativeLabel = activity.getString(R.string.agy_btn_close),
                onConfirm = {
                    callbacks.onCopyText("Phantom Process Fix", cmd)
                    showGlassToast(activity.getString(R.string.agy_toast_phantom_copied))
                }
            )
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
            AntigravityDialogHelper.showChoiceDialog(
                context = activity,
                title = activity.getString(R.string.agy_dialog_backup_save_as_mode),
                items = labels
            ) { which ->
                callbacks.onSaveBackupAs(modes[which], progressBar, statusText)
            }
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
        styleSummaryPill(summaryBackup, null)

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
                    showGlassToast(activity.getString(R.string.agy_donate_toast_copied))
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
        showGlassToast: (String) -> Unit
    ) {
        val dp = activity.resources.displayMetrics.density
        container.removeAllViews()
        val customApiActive = AntigravityCustomApiStore.isActiveAndConfigured(activity)
        val customApiProfile = if (customApiActive) AntigravityCustomApiStore.getActiveProfile(activity) else null
        val activeEmail = accounts.firstOrNull { it.isActive }?.email ?: activeDiskEmail
        if (customApiActive && customApiProfile != null) {
            txtActiveAccount.text = activity.getString(
                R.string.agy_custom_api_banner_active,
                customApiProfile.name,
                customApiProfile.modelId
            )
            txtActiveAccount.setTextColor(palette.success)
            summaryAccounts.text = "API · ${customApiProfile.name}"
            styleSummaryPill(summaryAccounts, palette.success)
        } else {
            txtActiveAccount.text = if (activeEmail != null) {
                activity.getString(R.string.agy_active_account_email, activeEmail)
            } else {
                activity.getString(R.string.agy_active_account_none)
            }
            txtActiveAccount.setTextColor(palette.foreground)
            summaryAccounts.text = activeEmail ?: activity.getString(R.string.agy_summary_none)
            styleSummaryPill(summaryAccounts, null)
        }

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

            // Email + Status subtitle
            val col = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * dp).toInt()
                }
            }
            col.addView(TextView(activity).apply {
                text = "\u200E${acct.displayTitle()}\u200E"
                setTextColor(palette.foreground)
                textSize = 12.5f
                setTypeface(Typeface.DEFAULT, if (acct.isActive) Typeface.BOLD else Typeface.NORMAL)
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            })
            row.setOnLongClickListener {
                val actions = buildList {
                    add(activity.getString(R.string.agy_account_action_nickname))
                    if (inCooldown) add(activity.getString(R.string.agy_account_action_clear_cooldown))
                }.toTypedArray()
                AntigravityDialogHelper.showChoiceDialog(
                    context = activity,
                    title = acct.displayTitle(),
                    items = actions
                ) { which ->
                    when (which) {
                        0 -> {
                            AntigravityDialogHelper.showInputDialog(
                                context = activity,
                                title = activity.getString(R.string.agy_account_action_nickname),
                                hint = activity.getString(R.string.agy_account_nickname_hint),
                                initialText = acct.nickname
                            ) { nick ->
                                activity.lifecycleScope.launch {
                                    withContext(Dispatchers.IO) { accountManager.setAccountNickname(acct.id, nick) }
                                    val (updated, diskEmail) = withContext(Dispatchers.IO) {
                                        accountManager.listAccounts() to accountManager.getActiveEmail()
                                    }
                                    if (!activity.isFinishing && !activity.isDestroyed) {
                                        renderAccountsInSheet(palette, txtActiveAccount, summaryAccounts, container, updated, dialog, diskEmail, styleSummaryPill, showGlassToast)
                                        showGlassToast(activity.getString(R.string.agy_account_toast_nickname_saved))
                                    }
                                }
                            }
                        }
                        1 -> {
                            activity.lifecycleScope.launch {
                                withContext(Dispatchers.IO) { accountManager.clearAccountCooldown(acct.id) }
                                val (updated, diskEmail) = withContext(Dispatchers.IO) {
                                    accountManager.listAccounts() to accountManager.getActiveEmail()
                                }
                                if (!activity.isFinishing && !activity.isDestroyed) {
                                    renderAccountsInSheet(palette, txtActiveAccount, summaryAccounts, container, updated, dialog, diskEmail, styleSummaryPill, showGlassToast)
                                    showGlassToast(activity.getString(R.string.agy_account_toast_cooldown_cleared))
                                }
                            }
                        }
                    }
                }
                true
            }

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
                        AntigravityDialogHelper.showConfirmDialog(
                            context = activity,
                            title = activity.getString(R.string.agy_confirm_delete_account_title),
                            message = activity.getString(R.string.agy_confirm_delete_account_msg, acct.email),
                            positiveLabel = activity.getString(R.string.agy_btn_remove),
                            destructive = true,
                            onConfirm = {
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
                                            activity.getString(R.string.agy_toast_account_removed, acct.email)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
                row.addView(btnDelete)
            }
            container.addView(row)
        }
    }
}
