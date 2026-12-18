package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.termux.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Coordinates App Lock verification (BiometricPrompt, Numeric PIN keypad, 3x3 Pattern grid),
 * cold-start & background re-locking, and themed credential setup/verification dialogs.
 */
class AntigravityLockController(
    private val activity: FragmentActivity,
    private val scope: CoroutineScope,
    private val lockOverlay: FrameLayout,
    private val onUnlocked: () -> Unit = {}
) {
    companion object {
        internal fun shouldRelockAfterBackground(awayMs: Long, timeoutMs: Long): Boolean {
            if (awayMs < 0L) return false
            return timeoutMs <= 0L || awayMs >= timeoutMs
        }
    }

    private var locked = false
    private var suppressNextLock = false
    private var backgroundedAtElapsedMs = 0L
    private var cooldownTickerJob: Job? = null
    private var activeBiometricPrompt: BiometricPrompt? = null

    fun isLocked(): Boolean = locked

    /**
     * Suppresses background auto-lock for a single external chooser/intent round-trip
     * (photo picker, SAF file picker, QR scanner, OAuth Custom Tab, permission dialog).
     */
    fun suppressAutoLockForExternalFlow() {
        suppressNextLock = true
    }

    fun lockIfNeededOnColdStart() {
        if (AntigravityLockStore.isLockEnabled(activity)) {
            showLockOverlay(autoTriggerBiometric = true)
        } else {
            hideLockOverlay()
        }
    }

    fun lockNow() {
        if (!AntigravityLockStore.isLockEnabled(activity)) return
        showLockOverlay(autoTriggerBiometric = false)
    }

    fun onHostStop(isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) return
        if (suppressNextLock) return
        backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
    }

    fun onHostStart() {
        val suppressed = suppressNextLock
        suppressNextLock = false
        if (!AntigravityLockStore.isLockEnabled(activity)) {
            hideLockOverlay()
            return
        }
        if (locked) {
            // Already locked; keep overlay visible.
            return
        }
        val bgAt = backgroundedAtElapsedMs
        backgroundedAtElapsedMs = 0L
        if (!suppressed && bgAt > 0L) {
            val awayMs = SystemClock.elapsedRealtime() - bgAt
            val timeoutMs = AntigravityLockStore.getRelockTimeoutMs(activity)
            if (shouldRelockAfterBackground(awayMs, timeoutMs)) {
                showLockOverlay(autoTriggerBiometric = true)
            }
        }
    }

    fun destroy() {
        cooldownTickerJob?.cancel()
        cooldownTickerJob = null
        runCatching { activeBiometricPrompt?.cancelAuthentication() }
        activeBiometricPrompt = null
    }

    // -----------------------------------------------------------------------------------------
    // Full-screen Lock Overlay
    // -----------------------------------------------------------------------------------------

    private fun showLockOverlay(autoTriggerBiometric: Boolean) {
        locked = true
        lockOverlay.removeAllViews()
        lockOverlay.visibility = View.VISIBLE
        lockOverlay.isClickable = true
        lockOverlay.isFocusable = true

        val method = AntigravityLockStore.getLockMethod(activity)
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        lockOverlay.setBackgroundColor(palette.surfaceBg)

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((24 * dp).roundToInt(), (36 * dp).roundToInt(), (24 * dp).roundToInt(), (28 * dp).roundToInt())
        }

        val badgeView = TextView(activity).apply {
            text = "🔒"
            textSize = 28f
            gravity = Gravity.CENTER
            val size = (60 * dp).roundToInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                bottomMargin = (14 * dp).roundToInt()
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.cardBg)
                setStroke((1.5f * dp).roundToInt().coerceAtLeast(1), palette.borderColor)
            }
        }

        val titleView = TextView(activity).apply {
            text = activity.getString(R.string.agy_lock_screen_title)
            setTextColor(palette.textPrimary)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        val subtitleView = TextView(activity).apply {
            text = when (method) {
                AppLockMethod.BIOMETRIC_ONLY -> activity.getString(R.string.agy_lock_prompt_biometric)
                AppLockMethod.NUMERIC_PIN -> activity.getString(R.string.agy_lock_prompt_pin)
                AppLockMethod.PATTERN -> activity.getString(R.string.agy_lock_prompt_pattern)
                AppLockMethod.NONE -> ""
            }
            setTextColor(palette.textSecondary)
            textSize = 13.5f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * dp).roundToInt()
                bottomMargin = (18 * dp).roundToInt()
            }
        }

        val statusView = TextView(activity).apply {
            text = ""
            setTextColor(Color.parseColor("#EF4444"))
            textSize = 12.5f
            gravity = Gravity.CENTER
            minHeight = (20 * dp).roundToInt()
        }

        container.addView(badgeView)
        container.addView(titleView)
        container.addView(subtitleView)
        container.addView(statusView)

        val biometricAllowed = method == AppLockMethod.BIOMETRIC_ONLY ||
            (AntigravityLockStore.isBiometricQuickUnlockEnabled(activity) &&
                AntigravityLockStore.canUseBiometricPrompt(activity, allowDeviceCredential = false))

        var interactiveContentEnabled = true
        fun applyCooldownIfNeeded(setWidgetsEnabled: (Boolean) -> Unit): Boolean {
            val sec = AntigravityLockStore.getCooldownSecondsRemaining(activity)
            if (sec <= 0L) {
                statusView.text = ""
                setWidgetsEnabled(true)
                interactiveContentEnabled = true
                return false
            }
            setWidgetsEnabled(false)
            interactiveContentEnabled = false
            startCooldownTicker(statusView) {
                statusView.text = ""
                setWidgetsEnabled(true)
                interactiveContentEnabled = true
            }
            return true
        }

        when (method) {
            AppLockMethod.BIOMETRIC_ONLY -> {
                val btnBio = buildActionButton(
                    text = activity.getString(R.string.agy_lock_btn_unlock_biometric),
                    palette = palette,
                    dp = dp,
                    primary = true
                ) {
                    launchBiometricAuth(allowDeviceCredentialFallback = true, onError = { msg ->
                        statusView.text = msg
                    }) {
                        unlockSuccess()
                    }
                }
                btnBio.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (18 * dp).roundToInt()
                }
                container.addView(btnBio)
            }

            AppLockMethod.NUMERIC_PIN -> {
                val expectedLen = AntigravityLockStore.getSavedPinLength(activity)
                var keypadWidget: View? = null
                val pinView = buildNumericPinPad(
                    palette = palette,
                    dp = dp,
                    maxDigits = if (expectedLen in AntigravityLockStore.MIN_PIN_LEN..AntigravityLockStore.MAX_PIN_LEN) {
                        expectedLen
                    } else {
                        AntigravityLockStore.MAX_PIN_LEN
                    },
                    showBiometricKey = biometricAllowed,
                    showConfirmKey = expectedLen !in AntigravityLockStore.MIN_PIN_LEN..AntigravityLockStore.MAX_PIN_LEN,
                    onBiometricClick = {
                        launchBiometricAuth(allowDeviceCredentialFallback = false, onError = { msg ->
                            statusView.text = msg
                        }) {
                            unlockSuccess()
                        }
                    },
                    onPinCompleteOrSubmit = { pin, resetPin ->
                        if (!interactiveContentEnabled) return@buildNumericPinPad
                        when (val res = AntigravityLockStore.verifyCredential(activity, pin)) {
                            is LockVerifyResult.Success -> unlockSuccess()
                            is LockVerifyResult.Wrong -> {
                                resetPin()
                                statusView.text = activity.getString(R.string.agy_lock_wrong_pin, res.attemptsRemaining)
                            }
                            is LockVerifyResult.Cooldown -> {
                                resetPin()
                                applyCooldownIfNeeded { enabled -> keypadWidget?.isEnabled = enabled }
                            }
                        }
                    }
                )
                keypadWidget = pinView
                container.addView(pinView)
                applyCooldownIfNeeded { enabled -> pinView.isEnabled = enabled }
            }

            AppLockMethod.PATTERN -> {
                val patternView = PatternLockView(activity).apply {
                    setThemeColors(
                        idleDot = palette.textSecondary,
                        ring = palette.borderColor,
                        accent = palette.accentColor
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        (256 * dp).roundToInt(),
                        (256 * dp).roundToInt()
                    ).apply {
                        topMargin = (8 * dp).roundToInt()
                    }
                }
                patternView.onPatternComplete = { nodes ->
                    if (!AntigravityLockStore.isValidPattern(nodes)) {
                        statusView.text = activity.getString(R.string.agy_lock_pattern_too_short)
                        patternView.showErrorAndReset()
                    } else {
                        when (val res = AntigravityLockStore.verifyCredential(
                            activity,
                            AntigravityLockStore.formatPattern(nodes)
                        )) {
                            is LockVerifyResult.Success -> unlockSuccess()
                            is LockVerifyResult.Wrong -> {
                                statusView.text = activity.getString(R.string.agy_lock_wrong_pattern, res.attemptsRemaining)
                                patternView.showErrorAndReset()
                            }
                            is LockVerifyResult.Cooldown -> {
                                patternView.showErrorAndReset()
                                applyCooldownIfNeeded { enabled -> patternView.setInteractive(enabled) }
                            }
                        }
                    }
                }
                container.addView(patternView)
                applyCooldownIfNeeded { enabled -> patternView.setInteractive(enabled) }

                if (biometricAllowed) {
                    val btnBio = buildActionButton(
                        text = activity.getString(R.string.agy_lock_btn_unlock_biometric),
                        palette = palette,
                        dp = dp,
                        primary = false
                    ) {
                        launchBiometricAuth(allowDeviceCredentialFallback = false, onError = { msg ->
                            statusView.text = msg
                        }) {
                            unlockSuccess()
                        }
                    }
                    btnBio.layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = (18 * dp).roundToInt()
                    }
                    container.addView(btnBio)
                }
            }

            AppLockMethod.NONE -> {
                unlockSuccess()
                return
            }
        }

        val wrapperLp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        )
        lockOverlay.addView(container, wrapperLp)

        if (autoTriggerBiometric && biometricAllowed) {
            lockOverlay.post {
                if (locked && !activity.isFinishing && !activity.isDestroyed) {
                    launchBiometricAuth(
                        allowDeviceCredentialFallback = method == AppLockMethod.BIOMETRIC_ONLY,
                        onError = { msg ->
                            if (method == AppLockMethod.BIOMETRIC_ONLY) {
                                statusView.text = msg
                            }
                        }
                    ) {
                        unlockSuccess()
                    }
                }
            }
        }
    }

    private fun unlockSuccess() {
        AntigravityLockStore.resetFailures(activity)
        hideLockOverlay()
        onUnlocked()
    }

    private fun hideLockOverlay() {
        cooldownTickerJob?.cancel()
        cooldownTickerJob = null
        locked = false
        lockOverlay.visibility = View.GONE
        lockOverlay.removeAllViews()
    }

    private fun startCooldownTicker(statusView: TextView, onDone: () -> Unit) {
        cooldownTickerJob?.cancel()
        cooldownTickerJob = scope.launch(Dispatchers.Main) {
            while (isActive && locked) {
                val sec = AntigravityLockStore.getCooldownSecondsRemaining(activity)
                if (sec <= 0L) {
                    onDone()
                    break
                }
                statusView.text = activity.getString(R.string.agy_lock_cooldown_wait, sec)
                delay(500L)
            }
        }
    }

    // -----------------------------------------------------------------------------------------
    // BiometricPrompt Wrapper
    // -----------------------------------------------------------------------------------------

    fun launchBiometricAuth(
        allowDeviceCredentialFallback: Boolean,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val canDeviceFallback = allowDeviceCredentialFallback && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val authenticators = if (canDeviceFallback) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        }

        if (!AntigravityLockStore.canUseBiometricPrompt(activity, allowDeviceCredentialFallback)) {
            onError(activity.getString(R.string.agy_lock_biometric_unavailable))
            return
        }

        suppressNextLock = true
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    suppressNextLock = false
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    suppressNextLock = false
                    if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                        errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.ERROR_CANCELED &&
                        errString.isNotBlank()
                    ) {
                        onError(errString.toString())
                    }
                }
            }
        )
        activeBiometricPrompt = prompt

        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.agy_lock_screen_title))
            .setSubtitle(activity.getString(R.string.agy_lock_prompt_biometric))
            .setAllowedAuthenticators(authenticators)

        if (!canDeviceFallback) {
            val negRes = if (allowDeviceCredentialFallback) {
                R.string.agy_btn_cancel
            } else {
                R.string.agy_lock_use_fallback
            }
            infoBuilder.setNegativeButtonText(activity.getString(negRes))
        }

        runCatching { prompt.authenticate(infoBuilder.build()) }
            .onFailure {
                suppressNextLock = false
                onError(activity.getString(R.string.agy_lock_biometric_unavailable))
            }
    }

    // -----------------------------------------------------------------------------------------
    // Setup & Current Lock Verification Dialogs (from Control Center)
    // -----------------------------------------------------------------------------------------

    fun verifyCurrentLock(onVerified: () -> Unit) {
        when (val method = AntigravityLockStore.getLockMethod(activity)) {
            AppLockMethod.NONE -> onVerified()
            AppLockMethod.BIOMETRIC_ONLY -> {
                launchBiometricAuth(
                    allowDeviceCredentialFallback = true,
                    onError = { msg ->
                        showSimpleInfoDialog(activity.getString(R.string.agy_lock_biometric_unavailable), msg)
                    }
                ) {
                    onVerified()
                }
            }
            AppLockMethod.NUMERIC_PIN -> showVerifyPinDialog(method, onVerified)
            AppLockMethod.PATTERN -> showVerifyPatternDialog(onVerified)
        }
    }

    private fun showVerifyPinDialog(method: AppLockMethod, onVerified: () -> Unit) {
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding((16 * dp).roundToInt(), (12 * dp).roundToInt(), (16 * dp).roundToInt(), (8 * dp).roundToInt())
        }
        val status = TextView(activity).apply {
            text = activity.getString(R.string.agy_lock_verify_current_msg)
            setTextColor(palette.textSecondary)
            textSize = 12.5f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        container.addView(status)

        var dlg: AlertDialog? = null
        val savedLen = AntigravityLockStore.getSavedPinLength(activity)
        val pad = buildNumericPinPad(
            palette = palette,
            dp = dp,
            maxDigits = if (savedLen in AntigravityLockStore.MIN_PIN_LEN..AntigravityLockStore.MAX_PIN_LEN) savedLen else AntigravityLockStore.MAX_PIN_LEN,
            showBiometricKey = AntigravityLockStore.isBiometricQuickUnlockEnabled(activity) &&
                AntigravityLockStore.canUseBiometricPrompt(activity, false),
            showConfirmKey = savedLen !in AntigravityLockStore.MIN_PIN_LEN..AntigravityLockStore.MAX_PIN_LEN,
            onBiometricClick = {
                launchBiometricAuth(false, onError = { status.text = it }) {
                    dlg?.dismiss()
                    onVerified()
                }
            },
            onPinCompleteOrSubmit = { pin, resetPin ->
                when (val res = AntigravityLockStore.verifyCredential(activity, pin)) {
                    is LockVerifyResult.Success -> {
                        dlg?.dismiss()
                        onVerified()
                    }
                    is LockVerifyResult.Wrong -> {
                        resetPin()
                        status.setTextColor(Color.parseColor("#EF4444"))
                        status.text = activity.getString(R.string.agy_lock_wrong_pin, res.attemptsRemaining)
                    }
                    is LockVerifyResult.Cooldown -> {
                        resetPin()
                        status.setTextColor(Color.parseColor("#EF4444"))
                        status.text = activity.getString(R.string.agy_lock_cooldown_wait, res.secondsRemaining)
                    }
                }
            }
        )
        container.addView(pad)

        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_lock_verify_current_title)
            .setView(container)
            .setNegativeButton(R.string.agy_btn_cancel, null)
        dlg = AntigravityDialogHelper.showThemed(b, activity)
    }

    private fun showVerifyPatternDialog(onVerified: () -> Unit) {
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding((16 * dp).roundToInt(), (12 * dp).roundToInt(), (16 * dp).roundToInt(), (8 * dp).roundToInt())
        }
        val status = TextView(activity).apply {
            text = activity.getString(R.string.agy_lock_verify_current_msg)
            setTextColor(palette.textSecondary)
            textSize = 12.5f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val patternView = PatternLockView(activity).apply {
            setThemeColors(palette.textSecondary, palette.borderColor, palette.accentColor)
            layoutParams = LinearLayout.LayoutParams((236 * dp).roundToInt(), (236 * dp).roundToInt()).apply {
                topMargin = (10 * dp).roundToInt()
            }
        }
        container.addView(status)
        container.addView(patternView)

        var dlg: AlertDialog? = null
        patternView.onPatternComplete = { nodes ->
            if (!AntigravityLockStore.isValidPattern(nodes)) {
                status.setTextColor(Color.parseColor("#EF4444"))
                status.text = activity.getString(R.string.agy_lock_pattern_too_short)
                patternView.showErrorAndReset()
            } else {
                when (val res = AntigravityLockStore.verifyCredential(activity, AntigravityLockStore.formatPattern(nodes))) {
                    is LockVerifyResult.Success -> {
                        dlg?.dismiss()
                        onVerified()
                    }
                    is LockVerifyResult.Wrong -> {
                        status.setTextColor(Color.parseColor("#EF4444"))
                        status.text = activity.getString(R.string.agy_lock_wrong_pattern, res.attemptsRemaining)
                        patternView.showErrorAndReset()
                    }
                    is LockVerifyResult.Cooldown -> {
                        status.setTextColor(Color.parseColor("#EF4444"))
                        status.text = activity.getString(R.string.agy_lock_cooldown_wait, res.secondsRemaining)
                        patternView.showErrorAndReset()
                    }
                }
            }
        }

        val builder = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_lock_verify_current_title)
            .setView(container)
            .setNegativeButton(R.string.agy_btn_cancel, null)
        if (AntigravityLockStore.isBiometricQuickUnlockEnabled(activity) &&
            AntigravityLockStore.canUseBiometricPrompt(activity, false)
        ) {
            builder.setNeutralButton(R.string.agy_lock_method_biometric) { _, _ ->
                launchBiometricAuth(false) { onVerified() }
            }
        }
        dlg = AntigravityDialogHelper.showThemed(builder, activity)
    }

    fun promptSetupNumericPin(onConfigured: () -> Unit) {
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding((16 * dp).roundToInt(), (10 * dp).roundToInt(), (16 * dp).roundToInt(), (8 * dp).roundToInt())
        }
        val status = TextView(activity).apply {
            text = activity.getString(R.string.agy_lock_setup_pin_step1)
            setTextColor(palette.textSecondary)
            textSize = 12.5f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        container.addView(status)

        var firstPin: String? = null
        var dlg: AlertDialog? = null
        val pad = buildNumericPinPad(
            palette = palette,
            dp = dp,
            maxDigits = AntigravityLockStore.MAX_PIN_LEN,
            showBiometricKey = false,
            showConfirmKey = true,
            onBiometricClick = {},
            onPinCompleteOrSubmit = { pin, resetPin ->
                if (!AntigravityLockStore.isValidPin(pin)) {
                    status.setTextColor(Color.parseColor("#EF4444"))
                    status.text = activity.getString(R.string.agy_lock_pin_length_error)
                    resetPin()
                    return@buildNumericPinPad
                }
                val first = firstPin
                if (first == null) {
                    firstPin = pin
                    resetPin()
                    status.setTextColor(palette.accentColor)
                    status.text = activity.getString(R.string.agy_lock_setup_pin_step2)
                } else if (first != pin) {
                    firstPin = null
                    resetPin()
                    status.setTextColor(Color.parseColor("#EF4444"))
                    status.text = activity.getString(R.string.agy_lock_setup_mismatch)
                } else {
                    AntigravityLockStore.setNumericPin(activity, pin)
                    dlg?.dismiss()
                    onConfigured()
                }
            }
        )
        container.addView(pad)

        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_lock_method_pin)
            .setView(container)
            .setNegativeButton(R.string.agy_btn_cancel, null)
        dlg = AntigravityDialogHelper.showThemed(b, activity)
    }

    fun promptSetupPattern(onConfigured: () -> Unit) {
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding((16 * dp).roundToInt(), (10 * dp).roundToInt(), (16 * dp).roundToInt(), (8 * dp).roundToInt())
        }
        val status = TextView(activity).apply {
            text = activity.getString(R.string.agy_lock_setup_pattern_step1)
            setTextColor(palette.textSecondary)
            textSize = 12.5f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val patternView = PatternLockView(activity).apply {
            setThemeColors(palette.textSecondary, palette.borderColor, palette.accentColor)
            layoutParams = LinearLayout.LayoutParams((236 * dp).roundToInt(), (236 * dp).roundToInt()).apply {
                topMargin = (10 * dp).roundToInt()
            }
        }
        container.addView(status)
        container.addView(patternView)

        var firstNodes: List<Int>? = null
        var dlg: AlertDialog? = null
        patternView.onPatternComplete = { nodes ->
            if (!AntigravityLockStore.isValidPattern(nodes)) {
                status.setTextColor(Color.parseColor("#EF4444"))
                status.text = activity.getString(R.string.agy_lock_pattern_too_short)
                patternView.showErrorAndReset()
            } else {
                val first = firstNodes
                if (first == null) {
                    firstNodes = nodes
                    patternView.clearPattern()
                    status.setTextColor(palette.accentColor)
                    status.text = activity.getString(R.string.agy_lock_setup_pattern_step2)
                } else if (first != nodes) {
                    firstNodes = null
                    patternView.showErrorAndReset()
                    status.setTextColor(Color.parseColor("#EF4444"))
                    status.text = activity.getString(R.string.agy_lock_setup_mismatch)
                } else {
                    AntigravityLockStore.setPattern(activity, nodes)
                    dlg?.dismiss()
                    onConfigured()
                }
            }
        }

        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_lock_method_pattern)
            .setView(container)
            .setNegativeButton(R.string.agy_btn_cancel, null)
        dlg = AntigravityDialogHelper.showThemed(b, activity)
    }

    private fun showSimpleInfoDialog(title: String, msg: String) {
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton(android.R.string.ok, null)
        AntigravityDialogHelper.showThemed(b, activity)
    }

    // -----------------------------------------------------------------------------------------
    // Shared Numeric Keypad Builder
    // -----------------------------------------------------------------------------------------

    internal fun buildNumericPinPad(
        palette: AntigravityDialogHelper.Palette,
        dp: Float,
        maxDigits: Int,
        showBiometricKey: Boolean,
        showConfirmKey: Boolean,
        onBiometricClick: () -> Unit,
        onPinCompleteOrSubmit: (pin: String, resetPin: () -> Unit) -> Unit
    ): View {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            clipChildren = false
            clipToPadding = false
        }

        val dotsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (28 * dp).roundToInt()
            ).apply {
                bottomMargin = (14 * dp).roundToInt()
            }
        }
        root.addView(dotsRow)

        val buf = StringBuilder()

        fun refreshDots() {
            dotsRow.removeAllViews()
            val dotCount = if (!showConfirmKey && maxDigits in AntigravityLockStore.MIN_PIN_LEN..AntigravityLockStore.MAX_PIN_LEN) {
                maxDigits
            } else {
                buf.length.coerceAtLeast(AntigravityLockStore.MIN_PIN_LEN)
            }
            val dotSize = (12 * dp).roundToInt()
            val dotMargin = (6 * dp).roundToInt()
            for (i in 0 until dotCount) {
                val filled = i < buf.length
                val dot = View(activity).apply {
                    layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                        setMargins(dotMargin, 0, dotMargin, 0)
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (filled) {
                            setColor(palette.accentColor)
                        } else {
                            setColor(Color.TRANSPARENT)
                            setStroke((1.5f * dp).roundToInt().coerceAtLeast(1), palette.textSecondary)
                        }
                    }
                }
                dotsRow.addView(dot)
            }
        }

        val resetPin: () -> Unit = {
            buf.clear()
            refreshDots()
        }
        refreshDots()

        val keySize = (58 * dp).roundToInt()
        val keyMargin = (8 * dp).roundToInt()
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(
                if (showBiometricKey) "BIO" else if (showConfirmKey) "OK" else "",
                "0",
                "DEL"
            )
        )

        val buttons = mutableListOf<View>()
        for (row in rows) {
            val rowLayout = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            for (token in row) {
                if (token.isEmpty()) {
                    rowLayout.addView(View(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(keySize, keySize).apply {
                            setMargins(keyMargin, keyMargin / 2, keyMargin, keyMargin / 2)
                        }
                    })
                    continue
                }
                val isPrimary = token == "OK"
                val isIconAction = token == "BIO" || token == "DEL"
                val label = when (token) {
                    "BIO" -> "☝"
                    "DEL" -> "⌫"
                    "OK" -> "✓"
                    else -> token
                }
                val keyBtn = TextView(activity).apply {
                    text = label
                    textSize = if (isIconAction || isPrimary) 18f else 21f
                    setTypeface(null, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setTextColor(
                        when {
                            isPrimary -> if (palette.isDark) Color.WHITE else Color.WHITE
                            isIconAction -> palette.accentColor
                            else -> palette.textPrimary
                        }
                    )
                    layoutParams = LinearLayout.LayoutParams(keySize, keySize).apply {
                        setMargins(keyMargin, keyMargin / 2, keyMargin, keyMargin / 2)
                    }
                    val shape = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (isPrimary) palette.accentColor else palette.cardBg)
                        if (!isPrimary) {
                            setStroke((1 * dp).roundToInt().coerceAtLeast(1), palette.borderColor)
                        }
                    }
                    val ripple = ColorStateList.valueOf(
                        Color.argb(40, Color.red(palette.accentColor), Color.green(palette.accentColor), Color.blue(palette.accentColor))
                    )
                    background = runCatching { RippleDrawable(ripple, shape, null) }.getOrDefault(shape)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        if (!root.isEnabled) return@setOnClickListener
                        when (token) {
                            "BIO" -> onBiometricClick()
                            "DEL" -> {
                                if (buf.isNotEmpty()) {
                                    buf.deleteCharAt(buf.length - 1)
                                    refreshDots()
                                }
                            }
                            "OK" -> onPinCompleteOrSubmit(buf.toString(), resetPin)
                            else -> {
                                if (buf.length < maxDigits) {
                                    buf.append(token)
                                    refreshDots()
                                    if (!showConfirmKey && buf.length >= maxDigits) {
                                        onPinCompleteOrSubmit(buf.toString(), resetPin)
                                    }
                                }
                            }
                        }
                    }
                }
                buttons.add(keyBtn)
                rowLayout.addView(keyBtn)
            }
            root.addView(rowLayout)
        }

        // Propagate disabled state smoothly during cooldown
        return object : FrameLayout(activity) {
            init {
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                addView(
                    root,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER_HORIZONTAL
                    ).apply {
                        topMargin = (10 * dp).roundToInt()
                    }
                )
            }
            override fun setEnabled(enabled: Boolean) {
                super.setEnabled(enabled)
                root.isEnabled = enabled
                root.alpha = if (enabled) 1f else 0.45f
                buttons.forEach { it.isEnabled = enabled }
            }
        }
    }

    private fun buildActionButton(
        text: String,
        palette: AntigravityDialogHelper.Palette,
        dp: Float,
        primary: Boolean,
        onClick: () -> Unit
    ): TextView {
        return TextView(activity).apply {
            this.text = text
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding((20 * dp).roundToInt(), (11 * dp).roundToInt(), (20 * dp).roundToInt(), (11 * dp).roundToInt())
            setTextColor(if (primary) Color.WHITE else palette.accentColor)
            val shape = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * dp
                setColor(if (primary) palette.accentColor else palette.cardBg)
                if (!primary) {
                    setStroke((1 * dp).roundToInt().coerceAtLeast(1), palette.borderColor)
                }
            }
            val ripple = ColorStateList.valueOf(Color.argb(40, 255, 255, 255))
            background = runCatching { RippleDrawable(ripple, shape, null) }.getOrDefault(shape)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }
}
