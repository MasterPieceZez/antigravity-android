package com.termux.app

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.webkit.WebViewDatabase
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.termux.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Manages the monochrome Remote / Custom Hub card modal, saved endpoint profiles,
 * 1-tap Endpoint Switcher, QR pairing (scan & LAN QR), LAN mDNS/subnet auto-discovery,
 * and LAN Hub exposure toggle.
 */
class RemoteHubController(
    private val activity: AppCompatActivity,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onLaunchQrScanner()
        fun onConnectUrl(url: String, isRemoteControl: Boolean)
        fun onRestoreLocalHub()
        fun onLanExposureToggled(enabled: Boolean)
    }

    private var activeUrlInput: EditText? = null

    fun onQrScanned(scannedText: String?) {
        val raw = scannedText?.trim().orEmpty()
        if (raw.isEmpty()) return
        val normalized = AntigravityEngine.normalizeCustomHubUrl(raw)
        val input = activeUrlInput
        if (input != null) {
            input.setText(normalized ?: raw)
            if (normalized == null) {
                Toast.makeText(activity, activity.getString(R.string.agy_toast_remote_hub_invalid), Toast.LENGTH_LONG).show()
            }
            return
        }
        if (normalized != null) {
            AntigravityDialogHelper.showConfirmDialog(
                context = activity,
                title = activity.getString(R.string.agy_confirm_qr_connect_title),
                message = activity.getString(R.string.agy_confirm_qr_connect_msg, normalized),
                positiveLabel = activity.getString(R.string.agy_btn_connect),
                onConfirm = {
                    RemoteHubProfileStore.saveProfile(activity, "", normalized)
                    connectToCustomUrl(normalized)
                }
            )
        } else {
            show(prefillUrl = raw)
        }
    }

    /**
     * 1-Tap Endpoint Switcher triggered from Control Center status shell or Command Palette.
     * Lets users hop quickly between Local Hub, saved Remote profiles, and Google Remote Control.
     */
    fun showQuickEndpointSwitcher() {
        if (activity.isFinishing || activity.isDestroyed) return
        val curCustom = AntigravityEngine.getCustomHubUrl(activity)
        val profiles = RemoteHubProfileStore.listProfiles(activity)
        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        var selectedIdx = -1

        labels.add("Local Hub (localhost:${AntigravityEngine.HUB_PORT})")
        actions.add { callbacks.onRestoreLocalHub() }
        if (curCustom == null) selectedIdx = 0

        labels.add(activity.getString(R.string.agy_btn_google_remote_control))
        actions.add {
            callbacks.onConnectUrl(AntigravityEngine.REMOTE_CONTROL_URL, true)
            Toast.makeText(activity, activity.getString(R.string.agy_toast_remote_control_connected), Toast.LENGTH_LONG).show()
        }
        if (AntigravityEngine.isRemoteControlUrl(curCustom)) selectedIdx = 1

        for (p in profiles) {
            val origin = AntigravityEngine.extractOrigin(p.url) ?: p.url
            labels.add(if (p.name == origin) p.name else "${p.name} · $origin")
            if (curCustom != null && curCustom == p.url) selectedIdx = labels.lastIndex
            actions.add { connectToCustomUrl(p.url) }
        }

        labels.add(activity.getString(R.string.agy_endpoint_manage_all))
        actions.add { show() }

        AntigravityDialogHelper.showChoiceDialog(
            context = activity,
            title = activity.getString(R.string.agy_endpoint_switcher_title),
            items = labels.toTypedArray(),
            selectedIndex = selectedIdx
        ) { idx ->
            actions.getOrNull(idx)?.invoke()
        }
    }

    fun show(prefillUrl: String? = null) {
        if (activity.isFinishing || activity.isDestroyed) return
        val currentCustom = prefillUrl ?: AntigravityEngine.getCustomHubUrl(activity)
        val agy = AgyPalette.resolve(activity)
        val dp = activity.resources.displayMetrics.density
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)
        lateinit var dlg: AlertDialog

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = activity.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke(strokePx, agy.cardBorder)
            }
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
        }

        // Card header
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((2 * dp).toInt(), 0, 0, (8 * dp).toInt())
            addView(TextView(activity).apply {
                text = activity.getString(R.string.agy_dialog_remote_hub_title)
                textSize = 15.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.foreground)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(ImageButton(activity).apply {
                setImageResource(R.drawable.ic_agy_close)
                imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                background = agy.dockTileRippleDrawable(dp)
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt())
                setOnClickListener { dlg.dismiss() }
            })
        }
        root.addView(header)

        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_dialog_remote_hub_msg)
            textSize = 12f
            setTextColor(agy.secondaryForeground)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
        })

        val btnRemoteControl = TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_google_remote_control)
            setTextColor(agy.primaryForeground)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = agy.primaryButtonDrawable(dp, 11f)
            setPadding((14 * dp).toInt(), (11 * dp).toInt(), (14 * dp).toInt(), (11 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * dp).toInt() }
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                dlg.dismiss()
                callbacks.onConnectUrl(AntigravityEngine.REMOTE_CONTROL_URL, true)
                Toast.makeText(activity, activity.getString(R.string.agy_toast_remote_control_connected), Toast.LENGTH_LONG).show()
            }
        }

        val nameInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_remote_profile_name_hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            textSize = 13f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
        }

        val urlInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_dialog_remote_hub_hint)
            setText(currentCustom ?: "")
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textSize = 13f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        activeUrlInput = urlInput

        val btnScanQr = TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_scan_qr)
            setTextColor(agy.foreground)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 10f)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (8 * dp).toInt() }
            setOnClickListener { callbacks.onLaunchQrScanner() }
        }

        val urlRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            addView(urlInput)
            addView(btnScanQr)
        }

        val tipText = TextView(activity).apply {
            text = activity.getString(R.string.agy_remote_setup_tip_short)
            setTextColor(agy.mutedForeground)
            textSize = 11f
            setPadding(0, (5 * dp).toInt(), 0, (6 * dp).toInt())
        }

        val switchSaveProfile = AgySwitch(activity).apply {
            text = activity.getString(R.string.agy_checkbox_save_profile)
            isChecked = true
            textSize = 12.5f
            setTextColor(agy.foreground)
            applyPalette(agy)
        }

        // LAN Discovery (mDNS + Subnet Scan)
        val lanDiscoveredSection = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val btnScanLan = TextView(activity).apply {
            text = activity.getString(R.string.agy_remote_btn_scan_lan)
            setTextColor(agy.foreground)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 10f)
            setPadding((12 * dp).toInt(), (9 * dp).toInt(), (12 * dp).toInt(), (9 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * dp).toInt() }
            setOnClickListener { btn ->
                ControlCenterMotion.performTickHaptic(btn)
                isEnabled = false
                text = activity.getString(R.string.agy_remote_scanning_lan)
                lanDiscoveredSection.removeAllViews()
                activity.lifecycleScope.launch {
                    val found = LanHubDiscoveryHelper.discoverLanHubs(activity)
                    if (activity.isFinishing || activity.isDestroyed) return@launch
                    isEnabled = true
                    text = activity.getString(R.string.agy_remote_btn_scan_lan)
                    lanDiscoveredSection.removeAllViews()
                    if (found.isEmpty()) {
                        lanDiscoveredSection.addView(TextView(activity).apply {
                            text = activity.getString(R.string.agy_remote_scan_lan_empty)
                            textSize = 11.5f
                            setTextColor(agy.mutedForeground)
                            setPadding((4 * dp).toInt(), (6 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt())
                        })
                    } else {
                        for (hub in found) {
                            lanDiscoveredSection.addView(TextView(activity).apply {
                                text = "${hub.name}  ·  ${hub.url}"
                                textSize = 12f
                                setTextColor(agy.foreground)
                                background = agy.flatMutedTileDrawable(dp, 9f)
                                setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                ).apply { topMargin = (5 * dp).toInt() }
                                setOnClickListener {
                                    urlInput.setText(hub.url)
                                    if (nameInput.text.isNullOrBlank()) nameInput.setText(hub.name)
                                }
                            })
                        }
                    }
                }
            }
        }

        val profilesSection = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * dp).toInt() }
        }

        fun renderProfiles() {
            profilesSection.removeAllViews()
            val profiles = RemoteHubProfileStore.listProfiles(activity)
            if (profiles.isEmpty()) return
            profilesSection.addView(TextView(activity).apply {
                text = activity.getString(R.string.agy_remote_profiles_title)
                setTextColor(agy.secondaryForeground)
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, (4 * dp).toInt(), 0, (4 * dp).toInt())
            })
            for (prof in profiles) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = agy.flatMutedTileDrawable(dp, 10f)
                    setPadding((10 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (5 * dp).toInt() }
                }
                val label = TextView(activity).apply {
                    val origin = AntigravityEngine.extractOrigin(prof.url) ?: prof.url
                    text = if (prof.name == origin) prof.name else "${prof.name}  •  $origin"
                    setTextColor(agy.foreground)
                    textSize = 12f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                row.setOnClickListener {
                    dlg.dismiss()
                    RemoteHubProfileStore.saveProfile(activity, prof.name, prof.url)
                    connectToCustomUrl(prof.url)
                }
                val btnEdit = TextView(activity).apply {
                    text = "✎"
                    setTextColor(agy.secondaryForeground)
                    textSize = 13.5f
                    setPadding((10 * dp).toInt(), (4 * dp).toInt(), (6 * dp).toInt(), (4 * dp).toInt())
                    setOnClickListener { showEditProfileDialog(prof) { renderProfiles() } }
                }
                val btnDel = TextView(activity).apply {
                    text = "✕"
                    setTextColor(agy.error)
                    textSize = 13.5f
                    setPadding((10 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
                    setOnClickListener {
                        AntigravityDialogHelper.showConfirmDialog(
                            context = activity,
                            title = activity.getString(R.string.agy_confirm_delete_profile_title),
                            message = activity.getString(R.string.agy_confirm_delete_profile_msg, prof.name),
                            positiveLabel = activity.getString(R.string.agy_btn_remove),
                            destructive = true,
                            onConfirm = {
                                RemoteHubProfileStore.removeProfile(activity, prof.id)
                                renderProfiles()
                            }
                        )
                    }
                }
                row.addView(label)
                row.addView(btnEdit)
                row.addView(btnDel)
                profilesSection.addView(row)
            }
        }
        renderProfiles()

        val btnShowLanQr = TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_show_lan_qr)
            setTextColor(agy.foreground)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 10f)
            setPadding((12 * dp).toInt(), (9 * dp).toInt(), (12 * dp).toInt(), (9 * dp).toInt())
            visibility = if (AntigravityEngine.isExposeHubLanEnabled(activity)) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * dp).toInt() }
            setOnClickListener { showLocalLanQrDialog() }
        }

        val switchExposeLan = AgySwitch(activity).apply {
            text = activity.getString(R.string.agy_switch_expose_hub_lan)
            isChecked = AntigravityEngine.isExposeHubLanEnabled(activity)
            textSize = 12.5f
            setTextColor(agy.foreground)
            applyPalette(agy)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * dp).toInt() }
            setOnCheckedChangeListener { v, checked ->
                ControlCenterMotion.performTickHaptic(v)
                AntigravityEngine.setExposeHubLanEnabled(activity, checked)
                btnShowLanQr.visibility = if (checked) View.VISIBLE else View.GONE
                Toast.makeText(
                    activity,
                    activity.getString(
                        if (checked) R.string.agy_toast_expose_hub_lan_enabled
                        else R.string.agy_toast_expose_hub_lan_disabled
                    ),
                    Toast.LENGTH_LONG
                ).show()
                callbacks.onLanExposureToggled(checked)
            }
        }

        val btnClearHttpAuth = TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_clear_hub_logins)
            setTextColor(agy.secondaryForeground)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 10f)
            setPadding((12 * dp).toInt(), (9 * dp).toInt(), (12 * dp).toInt(), (9 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * dp).toInt() }
            setOnClickListener {
                AntigravityDialogHelper.showConfirmDialog(
                    context = activity,
                    title = activity.getString(R.string.agy_confirm_clear_hub_logins_title),
                    message = activity.getString(R.string.agy_confirm_clear_hub_logins_msg),
                    positiveLabel = activity.getString(R.string.agy_btn_remove),
                    destructive = true,
                    onConfirm = {
                        runCatching { WebViewDatabase.getInstance(activity).clearHttpAuthUsernamePassword() }
                        Toast.makeText(activity, activity.getString(R.string.agy_toast_hub_logins_cleared), Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        val divider = View(activity).apply {
            setBackgroundColor(agy.border)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, strokePx).apply {
                topMargin = (10 * dp).toInt()
                bottomMargin = (4 * dp).toInt()
            }
        }

        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(btnRemoteControl)
            addView(nameInput)
            addView(urlRow)
            addView(tipText)
            addView(switchSaveProfile)
            addView(btnScanLan)
            addView(lanDiscoveredSection)
            addView(profilesSection)
            addView(divider)
            addView(switchExposeLan)
            addView(btnShowLanQr)
            addView(btnClearHttpAuth)
        }

        val maxH = (activity.resources.displayMetrics.heightPixels * 0.56f).toInt()
        root.addView(object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(body)
        })

        // Footer actions
        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
        }
        if (AntigravityEngine.getCustomHubUrl(activity) != null) {
            footer.addView(TextView(activity).apply {
                text = activity.getString(R.string.agy_btn_use_local_hub)
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(agy.secondaryForeground)
                gravity = Gravity.CENTER
                background = agy.secondaryButtonDrawable(dp, 11f)
                setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (6 * dp).toInt()
                }
                setOnClickListener {
                    dlg.dismiss()
                    callbacks.onRestoreLocalHub()
                }
            })
        }
        footer.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_connect)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(agy.primaryForeground)
            gravity = Gravity.CENTER
            background = agy.primaryButtonDrawable(dp, 11f)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val raw = urlInput.text?.toString()?.trim().orEmpty()
                val normalized = AntigravityEngine.normalizeCustomHubUrl(raw)
                if (normalized == null) {
                    urlInput.error = activity.getString(R.string.agy_toast_remote_hub_invalid)
                    urlInput.requestFocus()
                    return@setOnClickListener
                }
                if (switchSaveProfile.isChecked && !AntigravityEngine.isRemoteControlUrl(normalized)) {
                    RemoteHubProfileStore.saveProfile(activity, nameInput.text?.toString().orEmpty(), normalized)
                }
                dlg.dismiss()
                connectToCustomUrl(normalized)
            }
        })
        root.addView(footer)

        AntigravityFontManager.applyToViewTree(root, activity)

        dlg = AntigravityDialogHelper.builder(activity).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.setOnDismissListener {
            if (activeUrlInput === urlInput) activeUrlInput = null
        }
        dlg.show()
    }

    private fun connectToCustomUrl(normalized: String) {
        if (AntigravityEngine.isCleartextRemoteHub(normalized)) {
            Toast.makeText(
                activity,
                activity.getString(R.string.agy_toast_remote_hub_cleartext_warn),
                Toast.LENGTH_LONG
            ).show()
        }
        activity.lifecycleScope.launch {
            val probeResult = AntigravityEngine.probeHubEndpoint(normalized, timeoutMs = 4000)
            if (activity.isFinishing || activity.isDestroyed) return@launch
            when (probeResult) {
                AntigravityEngine.HubProbeResult.REACHABLE -> {
                    callbacks.onConnectUrl(normalized, AntigravityEngine.isRemoteControlUrl(normalized))
                    val toastMsg = if (!AntigravityEngine.isRemoteControlUrl(normalized) &&
                        !AntigravityEngine.hasHubAuthToken(normalized)
                    ) {
                        activity.getString(R.string.agy_toast_remote_hub_missing_token, normalized)
                    } else {
                        activity.getString(R.string.agy_toast_remote_hub_connected, normalized)
                    }
                    Toast.makeText(activity, toastMsg, Toast.LENGTH_LONG).show()
                }
                AntigravityEngine.HubProbeResult.ORIGIN_BLOCKED -> {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.agy_toast_remote_hub_origin_blocked, normalized),
                        Toast.LENGTH_LONG
                    ).show()
                }
                AntigravityEngine.HubProbeResult.UNREACHABLE -> {
                    Toast.makeText(
                        activity,
                        activity.getString(R.string.agy_toast_remote_hub_unreachable, normalized),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showLocalLanQrDialog() {
        val lanIp = LanHubDiscoveryHelper.findLocalIpv4()
        if (lanIp == null) {
            Toast.makeText(activity, activity.getString(R.string.agy_toast_no_lan_ip), Toast.LENGTH_SHORT).show()
            return
        }
        val localUrl = AntigravityEngine.parseHubUrlFromLog() ?: "http://localhost:${AntigravityEngine.HUB_PORT}/"
        val fragment = runCatching { java.net.URI(localUrl).rawFragment }.getOrNull()
        val lanUrl = buildString {
            append("http://").append(lanIp).append(":").append(AntigravityEngine.HUB_PORT).append("/")
            if (!fragment.isNullOrBlank()) append("#").append(fragment)
        }
        AntigravityDialogHelper.showQrCodeDialog(
            context = activity,
            title = activity.getString(R.string.agy_dialog_lan_qr_title),
            subtitle = lanUrl,
            qrContent = lanUrl,
            onCopy = { url ->
                val cm = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("LAN Hub URL", url))
                Toast.makeText(activity, activity.getString(R.string.agy_toast_copied_short), Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun showEditProfileDialog(profile: RemoteHubProfile, onUpdated: () -> Unit) {
        val agy = AgyPalette.resolve(activity)
        val dp = activity.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
        }
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_dialog_edit_profile_title)
            textSize = 15.5f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.foreground)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
        })
        val editName = EditText(activity).apply {
            hint = activity.getString(R.string.agy_remote_profile_name_hint)
            setText(profile.name)
            setSingleLine(true)
            textSize = 13f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
        }
        val editUrl = EditText(activity).apply {
            hint = activity.getString(R.string.agy_dialog_remote_hub_hint)
            setText(profile.url)
            setSingleLine(true)
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            textSize = 13f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
        }
        root.addView(editName)
        root.addView(editUrl)

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
        }
        btnRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_cancel)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(agy.secondaryForeground)
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 11f)
            setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * dp).toInt()
            }
            setOnClickListener { dlg.dismiss() }
        })
        btnRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_save)
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(agy.primaryForeground)
            gravity = Gravity.CENTER
            background = agy.primaryButtonDrawable(dp, 11f)
            setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val rawUrl = editUrl.text?.toString()?.trim().orEmpty()
                val updated = RemoteHubProfileStore.updateProfile(
                    activity,
                    profile.id,
                    editName.text?.toString().orEmpty(),
                    rawUrl
                )
                if (updated == null) {
                    editUrl.error = activity.getString(R.string.agy_toast_remote_hub_invalid)
                    editUrl.requestFocus()
                } else {
                    dlg.dismiss()
                    onUpdated()
                }
            }
        })
        root.addView(btnRow)
        AntigravityFontManager.applyToViewTree(root, activity)

        dlg = AntigravityDialogHelper.builder(activity).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.show()
    }
}
