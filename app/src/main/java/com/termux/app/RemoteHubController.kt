package com.termux.app

import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.webkit.WebViewDatabase
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.termux.R
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Manages the Remote / Custom Hub dialog, saved endpoint profiles, QR pairing (scan & LAN QR),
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
            RemoteHubProfileStore.saveProfile(activity, "", normalized)
            connectToCustomUrl(normalized)
        } else {
            show(prefillUrl = raw)
        }
    }

    fun show(prefillUrl: String? = null) {
        if (activity.isFinishing || activity.isDestroyed) return
        val currentCustom = prefillUrl ?: AntigravityEngine.getCustomHubUrl(activity)
        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        var dialog: AlertDialog? = null

        val btnRemoteControl = TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_google_remote_control)
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.agy_btn_primary)
            isClickable = true
            isFocusable = true
            setPadding((14 * density).toInt(), (12 * density).toInt(), (14 * density).toInt(), (12 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (12 * density).toInt()
            }
            setOnClickListener {
                dialog?.dismiss()
                callbacks.onConnectUrl(AntigravityEngine.REMOTE_CONTROL_URL, true)
                Toast.makeText(
                    activity,
                    activity.getString(R.string.agy_toast_remote_control_connected),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        val nameInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_remote_profile_name_hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
        }

        val urlInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_dialog_remote_hub_hint)
            setText(currentCustom ?: "")
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        activeUrlInput = urlInput

        val btnScanQr = TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_scan_qr)
            setTextColor(activity.getColor(R.color.agy_accent))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.agy_btn_secondary)
            isClickable = true
            isFocusable = true
            setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = (8 * density).toInt()
            }
            setOnClickListener {
                callbacks.onLaunchQrScanner()
            }
        }

        val urlRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(urlInput)
            addView(btnScanQr)
        }

        val checkSaveProfile = CheckBox(activity).apply {
            text = activity.getString(R.string.agy_checkbox_save_profile)
            isChecked = true
            textSize = 12.5f
        }

        val profilesSection = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8 * density).toInt()
            }
        }

        fun renderProfiles() {
            profilesSection.removeAllViews()
            val profiles = RemoteHubProfileStore.listProfiles(activity)
            if (profiles.isEmpty()) return
            val header = TextView(activity).apply {
                text = activity.getString(R.string.agy_remote_profiles_title)
                setTextColor(activity.getColor(R.color.agy_text_secondary))
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, (4 * density).toInt())
            }
            profilesSection.addView(header)
            for (prof in profiles) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundResource(R.drawable.agy_btn_secondary)
                    setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = (4 * density).toInt()
                    }
                }
                val label = TextView(activity).apply {
                    val origin = AntigravityEngine.extractOrigin(prof.url) ?: prof.url
                    text = if (prof.name == origin) prof.name else "${prof.name}  •  $origin"
                    setTextColor(activity.getColor(R.color.agy_text_primary))
                    textSize = 12f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.MIDDLE
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                row.setOnClickListener {
                    dialog?.dismiss()
                    RemoteHubProfileStore.saveProfile(activity, prof.name, prof.url)
                    connectToCustomUrl(prof.url)
                }
                val btnEdit = TextView(activity).apply {
                    text = "✎"
                    setTextColor(activity.getColor(R.color.agy_accent))
                    textSize = 13f
                    setPadding((10 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
                    setOnClickListener {
                        showEditProfileDialog(prof) { renderProfiles() }
                    }
                }
                val btnDel = TextView(activity).apply {
                    text = "✕"
                    setTextColor(activity.getColor(R.color.agy_text_secondary))
                    textSize = 13f
                    setPadding((8 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt())
                    setOnClickListener {
                        RemoteHubProfileStore.removeProfile(activity, prof.id)
                        renderProfiles()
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
            setTextColor(activity.getColor(R.color.agy_accent))
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.agy_btn_secondary)
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            visibility = if (AntigravityEngine.isExposeHubLanEnabled(activity)) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * density).toInt()
            }
            setOnClickListener {
                showLocalLanQrDialog()
            }
        }

        val switchExposeLan = CheckBox(activity).apply {
            text = activity.getString(R.string.agy_switch_expose_hub_lan)
            isChecked = AntigravityEngine.isExposeHubLanEnabled(activity)
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (10 * density).toInt()
            }
            setOnCheckedChangeListener { _, checked ->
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
            setTextColor(activity.getColor(R.color.agy_text_secondary))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.agy_btn_secondary)
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8 * density).toInt()
            }
            setOnClickListener {
                runCatching { WebViewDatabase.getInstance(activity).clearHttpAuthUsernamePassword() }
                Toast.makeText(activity, activity.getString(R.string.agy_toast_hub_logins_cleared), Toast.LENGTH_SHORT).show()
            }
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(btnRemoteControl)
            addView(nameInput)
            addView(urlRow)
            addView(checkSaveProfile)
            addView(profilesSection)
            addView(btnClearHttpAuth)
            addView(switchExposeLan)
            addView(btnShowLanQr)
        }
        val scroll = ScrollView(activity).apply { addView(container) }

        val builder = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_dialog_remote_hub_title)
            .setMessage(R.string.agy_dialog_remote_hub_msg)
            .setView(scroll)
            .setPositiveButton(R.string.agy_btn_connect) { _, _ ->
                val raw = urlInput.text?.toString()?.trim().orEmpty()
                val normalized = AntigravityEngine.normalizeCustomHubUrl(raw)
                if (normalized == null) {
                    Toast.makeText(activity, activity.getString(R.string.agy_toast_remote_hub_invalid), Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                if (checkSaveProfile.isChecked && !AntigravityEngine.isRemoteControlUrl(normalized)) {
                    RemoteHubProfileStore.saveProfile(activity, nameInput.text?.toString().orEmpty(), normalized)
                }
                connectToCustomUrl(normalized)
            }
            .setNegativeButton(R.string.agy_btn_cancel, null)

        if (AntigravityEngine.getCustomHubUrl(activity) != null) {
            builder.setNeutralButton(R.string.agy_btn_use_local_hub) { _, _ ->
                callbacks.onRestoreLocalHub()
            }
        }
        dialog = builder.create()
        dialog.setOnShowListener { AntigravityDialogHelper.applyTheme(dialog, activity) }
        dialog.setOnDismissListener {
            if (activeUrlInput === urlInput) activeUrlInput = null
        }
        dialog.show()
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
                    AntigravityEngine.setCustomHubUrl(activity, normalized)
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
        val lanIp = findLocalLanIpv4()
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
        val bmp = generateQrBitmap(lanUrl, 560) ?: return
        val density = activity.resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad / 2, pad, pad / 2)
            addView(ImageView(activity).apply {
                setImageBitmap(bmp)
                adjustViewBounds = true
            })
            addView(TextView(activity).apply {
                text = lanUrl
                textSize = 11.5f
                setTextColor(activity.getColor(R.color.agy_text_secondary))
                setTextIsSelectable(true)
                gravity = Gravity.CENTER
                setPadding(0, (10 * density).toInt(), 0, 0)
            })
        }
        val qrBuilder = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_dialog_lan_qr_title)
            .setView(container)
            .setPositiveButton(R.string.agy_btn_close, null)
        AntigravityDialogHelper.showThemed(qrBuilder, activity)
    }

    private fun showEditProfileDialog(profile: RemoteHubProfile, onUpdated: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val editName = EditText(activity).apply {
            hint = activity.getString(R.string.agy_remote_profile_name_hint)
            setText(profile.name)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val editUrl = EditText(activity).apply {
            hint = activity.getString(R.string.agy_dialog_remote_hub_hint)
            setText(profile.url)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(editName)
            addView(editUrl)
        }
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_dialog_edit_profile_title)
            .setView(box)
            .setPositiveButton(R.string.agy_btn_save) { _, _ ->
                val rawUrl = editUrl.text?.toString()?.trim().orEmpty()
                val updated = RemoteHubProfileStore.updateProfile(
                    activity,
                    profile.id,
                    editName.text?.toString().orEmpty(),
                    rawUrl
                )
                if (updated == null) {
                    Toast.makeText(activity, activity.getString(R.string.agy_toast_remote_hub_invalid), Toast.LENGTH_LONG).show()
                } else {
                    onUpdated()
                }
            }
            .setNegativeButton(R.string.agy_btn_cancel, null)
        AntigravityDialogHelper.showThemed(b, activity)
    }

    private fun findLocalLanIpv4(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in ifaces) {
                if (!iface.isUp || iface.isLoopback) continue
                for (addr in iface.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }
}
