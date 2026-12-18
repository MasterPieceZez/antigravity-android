package com.termux.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.transition.TransitionManager
import android.view.View
import android.view.ViewGroup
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
 * Builds and wires the Control Center BottomSheetDialog using categorized collapsible
 * dropdown sections (Accounts, Display & Language, Power & Alerts, Hub & Updates, Backup).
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
        fun onApplyPersianUi(enabled: Boolean)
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
        fun onSheetDismissed(dialog: BottomSheetDialog)
    }

    private data class DropdownSection(
        val header: View,
        val body: View,
        val chevron: View,
        val summary: View? = null
    )

    fun show() {
        if (activity.isFinishing || activity.isDestroyed) return
        val dialog = BottomSheetDialog(activity, R.style.Theme_Antigravity_BottomSheet)
        val view = activity.layoutInflater.inflate(R.layout.bottom_sheet_antigravity_controls, null)
        HubThemeSnapshot.load(activity)?.applyToControlSheet(view)
        dialog.setContentView(view)

        val prefs = activity.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val sheetScroll = view.findViewById<NestedScrollView>(R.id.sheet_scroll_view)
        val sheetRoot = view.findViewById<ViewGroup>(R.id.sheet_root_content)

        val dotEngine = view.findViewById<View>(R.id.dot_engine)
        val txtEngine = view.findViewById<TextView>(R.id.txt_status_engine)
        val dotHub = view.findViewById<View>(R.id.dot_hub)
        val txtHub = view.findViewById<TextView>(R.id.txt_status_hub)

        val summaryAccounts = view.findViewById<TextView>(R.id.summary_accounts)
        val summaryDisplay = view.findViewById<TextView>(R.id.summary_display)
        val summarySecurity = view.findViewById<TextView>(R.id.summary_security)
        val summaryPower = view.findViewById<TextView>(R.id.summary_power)
        val summaryHubTools = view.findViewById<TextView>(R.id.summary_hub_tools)
        val summaryBackup = view.findViewById<TextView>(R.id.summary_backup)

        // Independent expand-down sections inside an anchored-height sheet so opening
        // a section expands downward and never pulls the tapped header upward.
        val sections = listOf(
            DropdownSection(
                view.findViewById(R.id.header_accounts),
                view.findViewById(R.id.body_accounts),
                view.findViewById(R.id.chevron_accounts),
                summaryAccounts
            ),
            DropdownSection(
                view.findViewById(R.id.header_display),
                view.findViewById(R.id.body_display),
                view.findViewById(R.id.chevron_display),
                summaryDisplay
            ),
            DropdownSection(
                view.findViewById(R.id.header_security),
                view.findViewById(R.id.body_security),
                view.findViewById(R.id.chevron_security),
                summarySecurity
            ),
            DropdownSection(
                view.findViewById(R.id.header_power),
                view.findViewById(R.id.body_power),
                view.findViewById(R.id.chevron_power),
                summaryPower
            ),
            DropdownSection(
                view.findViewById(R.id.header_hub_tools),
                view.findViewById(R.id.body_hub_tools),
                view.findViewById(R.id.chevron_hub_tools),
                summaryHubTools
            ),
            DropdownSection(
                view.findViewById(R.id.header_backup),
                view.findViewById(R.id.body_backup),
                view.findViewById(R.id.chevron_backup),
                summaryBackup
            )
        )

        fun setExpandedSection(target: DropdownSection?, animate: Boolean = true) {
            if (target == null) return
            val expand = !target.body.isVisible
            if (animate) {
                TransitionManager.beginDelayedTransition(sheetRoot)
            }
            target.body.visibility = if (expand) View.VISIBLE else View.GONE
            target.chevron.rotation = if (expand) 180f else 0f
            target.summary?.visibility = if (expand) View.INVISIBLE else View.VISIBLE
            if (expand && sheetScroll != null) {
                // Only nudge downward gently if the newly revealed content extends past the viewport.
                target.body.post {
                    if (activity.isFinishing || activity.isDestroyed) return@post
                    val scrollRect = android.graphics.Rect()
                    sheetScroll.getDrawingRect(scrollRect)
                    if (scrollRect.isEmpty) return@post
                    val cardView = target.body.parent as? View ?: target.body
                    val cardBottomInScroll = cardView.bottom + sheetRoot.paddingBottom
                    val visibleBottom = scrollRect.bottom
                    val overflow = cardBottomInScroll - visibleBottom
                    if (overflow > 0) {
                        val headerTopInScroll = cardView.top
                        val maxAllowedShift = (headerTopInScroll - sheetScroll.scrollY - (12 * activity.resources.displayMetrics.density).toInt()).coerceAtLeast(0)
                        val scrollDelta = overflow.coerceAtMost(maxAllowedShift)
                        if (scrollDelta > 0) {
                            sheetScroll.smoothScrollBy(0, scrollDelta)
                        }
                    }
                }
            }
        }

        for (sec in sections) {
            sec.header.setOnClickListener {
                setExpandedSection(sec, animate = true)
            }
        }

        val txtActiveAccount = view.findViewById<TextView>(R.id.txt_active_account)
        val btnAddAccount = view.findViewById<View>(R.id.sheet_btn_add_account)
        val accountsListContainer = view.findViewById<LinearLayout>(R.id.sheet_accounts_list)
        val switchAutoSwitch = view.findViewById<Switch>(R.id.switch_auto_switch_quota)

        switchAutoSwitch.isChecked = accountManager.isAutoSwitchEnabled(activity)
        switchAutoSwitch.setOnCheckedChangeListener { _, checked ->
            accountManager.setAutoSwitchEnabled(activity, checked)
        }

        val switchRegionBypass = view.findViewById<Switch>(R.id.switch_region_bypass)
        var suppressRegionToggle = false
        switchRegionBypass.isChecked = AntigravityEngine.isRegionBypassEnabled(activity)
        switchRegionBypass.setOnCheckedChangeListener { _, checked ->
            if (suppressRegionToggle) return@setOnCheckedChangeListener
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
        val switchPersianUi = view.findViewById<Switch>(R.id.switch_persian_ui)
        val switchFloatingPill = view.findViewById<Switch>(R.id.switch_floating_pill)
        val switchPullToRefresh = view.findViewById<Switch>(R.id.switch_pull_to_refresh)
        val txtZoomValue = view.findViewById<TextView>(R.id.txt_webview_zoom_value)
        val seekZoom = view.findViewById<SeekBar>(R.id.seekbar_webview_zoom)

        fun formatLangLabel(tag: String): String = when (tag) {
            AntigravityLocaleHelper.LOCALE_EN -> activity.getString(R.string.agy_lang_english)
            AntigravityLocaleHelper.LOCALE_FA -> activity.getString(R.string.agy_lang_persian)
            else -> activity.getString(R.string.agy_lang_system)
        }

        val savedZoom = prefs.getInt("webview_text_zoom", 100).coerceIn(75, 150)
        fun updateDisplaySummary(zoom: Int = seekZoom.progress * 5 + 75) {
            val lang = formatLangLabel(AntigravityLocaleHelper.getSelectedLanguage(activity))
            summaryDisplay.text = "$lang • $zoom%"
        }

        switchBidiRtl.isChecked = AntigravityJsBridge.isBidiRtlEnabled(activity)
        switchPersianUi.isChecked = AntigravityJsBridge.isPersianUiEnabled(activity)
        switchFloatingPill.isChecked = prefs.getBoolean("use_floating_pill", false)
        switchPullToRefresh.isChecked = prefs.getBoolean("pull_to_refresh_enabled", false)
        txtZoomValue.text = "${savedZoom}%"
        seekZoom.progress = ((savedZoom - 75) / 5).coerceIn(0, 15)
        updateDisplaySummary(savedZoom)

        switchBidiRtl.setOnCheckedChangeListener { _, checked ->
            AntigravityJsBridge.setBidiRtlEnabled(activity, checked)
            callbacks.onApplyBidiRtl(checked)
        }
        switchPersianUi.setOnCheckedChangeListener { _, checked ->
            AntigravityJsBridge.setPersianUiEnabled(activity, checked)
            dialog.dismiss()
            callbacks.onApplyPersianUi(checked)
        }

        val rowAppLang = view.findViewById<View>(R.id.row_app_language)
        val txtAppLangValue = view.findViewById<TextView>(R.id.txt_app_language_value)
        txtAppLangValue.text = formatLangLabel(AntigravityLocaleHelper.getSelectedLanguage(activity))
        rowAppLang.setOnClickListener {
            val tags = arrayOf(
                AntigravityLocaleHelper.LOCALE_SYSTEM,
                AntigravityLocaleHelper.LOCALE_EN,
                AntigravityLocaleHelper.LOCALE_FA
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
        switchFloatingPill.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("use_floating_pill", checked).apply()
            callbacks.onApplyFloatingPillMode(checked)
        }
        switchPullToRefresh.setOnCheckedChangeListener { _, checked ->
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
        switchRecentsPrivacy.setOnCheckedChangeListener { _, checked ->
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

        switchLockBioQuick.setOnCheckedChangeListener { _, checked ->
            AntigravityLockStore.setBiometricQuickUnlockEnabled(activity, checked)
        }

        btnChangeCredential.setOnClickListener {
            callbacks.onVerifyCurrentLock {
                when (AntigravityLockStore.getLockMethod(activity)) {
                    AppLockMethod.NUMERIC_PIN -> callbacks.onSetupNumericPin {
                        refreshSecuritySection()
                        Toast.makeText(activity, R.string.agy_lock_toast_updated, Toast.LENGTH_SHORT).show()
                    }
                    AppLockMethod.PATTERN -> callbacks.onSetupPattern {
                        refreshSecuritySection()
                        Toast.makeText(activity, R.string.agy_lock_toast_updated, Toast.LENGTH_SHORT).show()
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
                                Toast.makeText(activity, R.string.agy_lock_toast_disabled, Toast.LENGTH_SHORT).show()
                            }
                            AppLockMethod.BIOMETRIC_ONLY -> {
                                callbacks.onTriggerBiometricVerify(
                                    true,
                                    { err -> Toast.makeText(activity, err, Toast.LENGTH_SHORT).show() }
                                ) {
                                    AntigravityLockStore.setBiometricOnly(activity)
                                    refreshSecuritySection()
                                    Toast.makeText(activity, R.string.agy_lock_toast_updated, Toast.LENGTH_SHORT).show()
                                }
                            }
                            AppLockMethod.NUMERIC_PIN -> {
                                callbacks.onSetupNumericPin {
                                    refreshSecuritySection()
                                    Toast.makeText(activity, R.string.agy_lock_toast_updated, Toast.LENGTH_SHORT).show()
                                }
                            }
                            AppLockMethod.PATTERN -> {
                                callbacks.onSetupPattern {
                                    refreshSecuritySection()
                                    Toast.makeText(activity, R.string.agy_lock_toast_updated, Toast.LENGTH_SHORT).show()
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
        }

        switchScreenOn.isChecked = prefs.getBoolean(keyKeepScreenOn, false)
        switchCpuWake.isChecked = prefs.getBoolean(keyCpuWakeLock, false)
        switchAutoWake.isChecked = AntigravityBackgroundController.isAutoWakeLockEnabled(activity)
        val initIdleMins = AntigravityBackgroundController.getIdleSleepMinutes(activity)
        txtIdleSleepValue.text = formatIdleSleepLabel(initIdleMins)
        updatePowerSummary(initIdleMins)
        switchNotifyDone.isChecked = AntigravityNotifier.isNotifyDoneEnabled(activity)
        switchNotifyFg.isChecked = AntigravityNotifier.isNotifyForegroundEnabled(activity)

        switchScreenOn.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(keyKeepScreenOn, checked).apply()
            callbacks.onApplyKeepScreenOn(checked)
        }
        switchCpuWake.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(keyCpuWakeLock, checked).apply()
            callbacks.onApplyCpuWakeLock(checked)
        }
        switchAutoWake.setOnCheckedChangeListener { _, checked ->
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
        switchNotifyDone.setOnCheckedChangeListener { _, checked ->
            AntigravityNotifier.setNotifyDoneEnabled(activity, checked)
        }
        switchNotifyFg.setOnCheckedChangeListener { _, checked ->
            AntigravityNotifier.setNotifyForegroundEnabled(activity, checked)
        }

        view.findViewById<View>(R.id.sheet_btn_test_notif).setOnClickListener {
            callbacks.onSendTestNotification()
        }

        // Backup progress & auto-expand if active
        val progressBar = view.findViewById<ProgressBar>(R.id.sheet_backup_progress)
        val statusText = view.findViewById<TextView>(R.id.sheet_backup_status)
        val btnCancelOp = view.findViewById<View>(R.id.sheet_btn_cancel_backup_restore)

        if (BackupRestoreEngine.isBusy()) {
            setExpandedSection(sections.last(), animate = false)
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

        val txtResources = view.findViewById<TextView>(R.id.txt_status_resources)
        val abiLabel = Build.SUPPORTED_ABIS.firstOrNull() ?: "Linux"
        suspend fun refreshLiveHubStatus(loadAccounts: Boolean = false) {
            val customHubUrl = AntigravityEngine.getCustomHubUrl(activity)
            val health = AntigravityEngine.getHealth()
            val remoteReachable = if (customHubUrl != null) AntigravityEngine.probeHubUrl(customHubUrl) else false
            if (activity.isFinishing || activity.isDestroyed || sheetDismissed) return
            dotEngine.setBackgroundResource(if (health.engineReady) R.drawable.agy_dot_ok else R.drawable.agy_dot_off)
            txtEngine.text = if (health.engineReady) {
                activity.getString(R.string.agy_status_engine_active, abiLabel)
            } else {
                activity.getString(R.string.agy_status_engine_init)
            }
            if (customHubUrl != null) {
                val hostLabel = AntigravityEngine.extractOrigin(customHubUrl) ?: customHubUrl
                dotHub.setBackgroundResource(if (remoteReachable) R.drawable.agy_dot_ok else R.drawable.agy_dot_off)
                txtHub.text = activity.getString(
                    if (remoteReachable) R.string.agy_status_hub_remote_online else R.string.agy_status_hub_remote_offline,
                    hostLabel
                )
                summaryHubTools.text = activity.getString(R.string.agy_summary_remote)
            } else {
                dotHub.setBackgroundResource(if (health.hubReady) R.drawable.agy_dot_ok else R.drawable.agy_dot_off)
                txtHub.text = activity.getString(
                    if (health.hubReady) R.string.agy_status_hub_online else R.string.agy_status_hub_offline
                )
                summaryHubTools.text = activity.getString(R.string.agy_summary_local)
            }
            if (loadAccounts) {
                val accounts = withContext(Dispatchers.IO) { accountManager.listAccounts() }
                if (activity.isFinishing || activity.isDestroyed || sheetDismissed) return
                renderAccountsInSheet(txtActiveAccount, summaryAccounts, accountsListContainer, accounts, dialog)
            }
        }
        val resourceJob = activity.lifecycleScope.launch {
            var tick = 0
            while (isActive && !sheetDismissed) {
                val wakeActive = callbacks.isWakeLockHeld()
                val snap = AntigravityResourceMonitor.capture(activity, wakeActive)
                if (activity.isFinishing || activity.isDestroyed || sheetDismissed) break
                val hubPart = if (snap.hubRssMb != null) {
                    activity.getString(R.string.agy_unit_mb_fmt, snap.hubRssMb)
                } else {
                    "—"
                }
                val cliPart = snap.cliVersion ?: "—"
                val wakePart = activity.getString(
                    if (snap.wakeLockActive) R.string.agy_state_on else R.string.agy_state_off
                )
                txtResources.text = activity.getString(
                    R.string.agy_status_resources_fmt,
                    snap.appPssMb,
                    hubPart,
                    cliPart,
                    wakePart,
                    snap.activeEndpoint
                )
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
            callbacks.onSheetDismissed(dialog)
        }

        activity.lifecycleScope.launch {
            refreshLiveHubStatus(loadAccounts = true)
        }

        // Quick Actions Bar
        view.findViewById<View>(R.id.sheet_btn_reload).setOnClickListener {
            dialog.dismiss()
            callbacks.onReloadWebView()
        }
        view.findViewById<View>(R.id.sheet_btn_restart).setOnClickListener {
            dialog.dismiss()
            callbacks.onRestartHub()
        }
        view.findViewById<View>(R.id.sheet_btn_terminal).setOnClickListener {
            dialog.dismiss()
            callbacks.onToggleTerminal()
        }
        view.findViewById<View>(R.id.sheet_btn_browse_files).setOnClickListener {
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
            Toast.makeText(activity, activity.getString(R.string.agy_toast_checking_updates), Toast.LENGTH_SHORT).show()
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
                        Toast.makeText(activity, activity.getString(R.string.agy_toast_up_to_date, current), Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(activity, activity.getString(R.string.agy_toast_phantom_copied), Toast.LENGTH_SHORT).show()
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
        switchBetaUpdates.setOnCheckedChangeListener { _, checked ->
            AntigravityEngine.setBetaUpdateChannelEnabled(activity, checked)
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

        val switchAutoBackup = view.findViewById<Switch>(R.id.switch_auto_backup_reinstall)
        switchAutoBackup.isChecked = BackupRestoreEngine.isAutoBackupBeforeReinstallEnabled(activity)
        switchAutoBackup.setOnCheckedChangeListener { _, checked ->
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

        view.findViewById<View>(R.id.sheet_btn_restore).setOnClickListener {
            callbacks.onPromptRestore(progressBar, statusText, dialog)
        }

        view.findViewById<View>(R.id.sheet_btn_donate).setOnClickListener {
            AntigravityDialogHelper.showDonateDialog(
                context = activity,
                onCopyAddress = { addr ->
                    callbacks.onCopyText("Gram (TON) Donation Wallet", addr)
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.agy_donate_toast_copied),
                        Toast.LENGTH_SHORT
                    ).show()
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
                // Anchor sheet height to ~82% of screen height so expanding sections strictly
                // flows downward instead of pushing the sheet header up away from the user.
                val targetHeight = (activity.resources.displayMetrics.heightPixels * 0.82f).toInt()
                bottomSheet.layoutParams = bottomSheet.layoutParams?.apply {
                    height = targetHeight
                }
                sheetScroll?.layoutParams = sheetScroll?.layoutParams?.apply {
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.isFitToContents = true
                behavior.skipCollapsed = true
                behavior.isDraggable = true
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            }
        }

        dialog.show()
    }

    private fun renderAccountsInSheet(
        txtActiveAccount: TextView,
        summaryAccounts: TextView,
        container: LinearLayout,
        accounts: List<AccountProfile>,
        dialog: BottomSheetDialog
    ) {
        val snap = HubThemeSnapshot.load(activity)
        container.removeAllViews()
        val active = accounts.firstOrNull { it.isActive }
        txtActiveAccount.text = if (active != null) {
            activity.getString(R.string.agy_active_account_email, active.email)
        } else {
            activity.getString(R.string.agy_active_account_none)
        }
        summaryAccounts.text = active?.email ?: activity.getString(R.string.agy_summary_none)
        if (snap != null) {
            txtActiveAccount.setTextColor(snap.textPrimary)
        }

        if (accounts.isEmpty()) {
            val emptyTv = TextView(activity).apply {
                text = activity.getString(R.string.agy_accounts_empty)
                setTextColor(snap?.textSecondary ?: activity.getColor(R.color.agy_text_secondary))
                textSize = 12f
            }
            container.addView(emptyTv)
            return
        }

        val dp = activity.resources.displayMetrics.density
        val now = System.currentTimeMillis()
        for (acct in accounts) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.agy_btn_secondary)
                val padH = (12 * dp).toInt()
                val padV = (8 * dp).toInt()
                setPadding(padH, padV, padH, padV)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * dp).toInt() }
            }

            val label = TextView(activity).apply {
                val statusSuffix = when {
                    acct.isActive -> activity.getString(R.string.agy_account_suffix_active)
                    acct.isInCooldown(now) -> {
                        val remMs = (acct.cooldownUntil - now).coerceAtLeast(1L)
                        val totalMins = ((remMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
                        val hrs = totalMins / 60
                        val mins = totalMins % 60
                        val durText = when {
                            hrs > 0 && mins > 0 -> activity.getString(R.string.agy_cooldown_hr_min_left, hrs, mins)
                            hrs > 0 -> activity.getString(R.string.agy_cooldown_hr_left, hrs)
                            else -> activity.getString(R.string.agy_cooldown_min_left, mins)
                        }
                        activity.getString(R.string.agy_account_suffix_cooldown_fmt, durText)
                    }
                    else -> ""
                }
                text = "\u200E${acct.email}\u200E$statusSuffix"
                setTextColor(activity.getColor(if (acct.isActive) R.color.agy_accent else R.color.agy_text_primary))
                textSize = 12.5f
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10 * dp).toInt()
                }
            }
            row.addView(label)
            snap?.applyToAccountRow(row, label, acct.isActive)

            if (!acct.isActive) {
                val btnSwitch = TextView(activity).apply {
                    text = activity.getString(R.string.agy_btn_switch)
                    setTextColor(0xFFFFFFFF.toInt())
                    setBackgroundResource(R.drawable.agy_btn_primary)
                    textSize = 11.5f
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                    setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
                    setOnClickListener {
                        dialog.dismiss()
                        callbacks.onSwitchAccount(acct)
                    }
                }
                snap?.applyToPrimaryButton(btnSwitch)
                row.addView(btnSwitch)

                val btnDelete = TextView(activity).apply {
                    text = "✕"
                    setTextColor(snap?.textSecondary ?: activity.getColor(R.color.agy_text_secondary))
                    textSize = 13f
                    setPadding((10 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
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
                                        val updated = withContext(Dispatchers.IO) { accountManager.listAccounts() }
                                        renderAccountsInSheet(txtActiveAccount, summaryAccounts, container, updated, dialog)
                                        Toast.makeText(
                                            activity,
                                            activity.getString(R.string.agy_toast_account_removed, acct.email),
                                            Toast.LENGTH_SHORT
                                        ).show()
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
