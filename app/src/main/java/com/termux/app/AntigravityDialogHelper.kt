package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.termux.BuildConfig
import com.termux.R
import kotlin.math.roundToInt

/**
 * Provides consistently themed AlertDialogs (including the GitHub Release Update popup)
 * aligned to the active [HubThemeSnapshot] or Antigravity's dark theme palette.
 */
object AntigravityDialogHelper {

    data class Palette(
        val surfaceBg: Int,
        val cardBg: Int,
        val borderColor: Int,
        val borderWidthDp: Float,
        val cornerRadiusDp: Float,
        val accentColor: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val isDark: Boolean
    )

    @JvmStatic
    fun resolvePalette(context: Context): Palette {
        val snap = HubThemeSnapshot.load(context)
        if (snap != null) {
            return Palette(
                surfaceBg = snap.surfaceBg,
                cardBg = snap.cardBg,
                borderColor = snap.borderColor,
                borderWidthDp = snap.borderWidthDp,
                cornerRadiusDp = snap.cornerRadiusDp,
                accentColor = snap.accentColor,
                textPrimary = snap.textPrimary,
                textSecondary = snap.textSecondary,
                isDark = snap.isDark
            )
        }
        return Palette(
            surfaceBg = Color.parseColor("#111111"),
            cardBg = Color.parseColor("#161616"),
            borderColor = Color.parseColor("#272727"),
            borderWidthDp = 1f,
            cornerRadiusDp = 14f,
            accentColor = Color.parseColor("#EDEDED"),
            textPrimary = Color.parseColor("#EFEFEF"),
            textSecondary = Color.parseColor("#9C9C9C"),
            isDark = true
        )
    }

    @JvmStatic
    fun builder(context: Context): AlertDialog.Builder =
        AlertDialog.Builder(context, R.style.Theme_Antigravity_Dialog)

    @JvmStatic
    fun showThemed(builder: AlertDialog.Builder, context: Context, destructive: Boolean = false): AlertDialog {
        val dlg = builder.create()
        dlg.setOnShowListener { applyTheme(dlg, context, destructive = destructive) }
        dlg.show()
        return dlg
    }

    @JvmStatic
    @JvmOverloads
    fun applyTheme(dialog: AlertDialog, context: Context, destructive: Boolean = false) {
        val p = resolvePalette(context)
        val dp = context.resources.displayMetrics.density
        val strokePx = (p.borderWidthDp.coerceIn(1f, 2f) * dp).roundToInt().coerceAtLeast(1)
        val radiusPx = p.cornerRadiusDp.coerceIn(12f, 22f) * dp

        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx
                setColor(p.surfaceBg)
                setStroke(strokePx, p.borderColor)
            }
        )

        val titleId = context.resources.getIdentifier("alertTitle", "id", "android")
        if (titleId != 0) {
            dialog.findViewById<TextView>(titleId)?.setTextColor(p.textPrimary)
        }
        dialog.findViewById<TextView>(android.R.id.message)?.setTextColor(p.textSecondary)

        val listView = dialog.findViewById<ListView>(android.R.id.list)
        listView?.let { lv ->
            lv.divider = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(p.borderColor)
                setSize(-1, strokePx)
            }
            lv.dividerHeight = strokePx
        }

        val positiveColor = if (destructive) Color.parseColor("#DE5555") else p.accentColor
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.apply {
            setTextColor(positiveColor)
            isAllCaps = false
        }
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.apply {
            setTextColor(p.textSecondary)
            isAllCaps = false
        }
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.apply {
            setTextColor(p.accentColor)
            isAllCaps = false
        }
        // Ensure RTL button bar places the primary/positive action at the natural end edge.
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.parent?.let { parent ->
            if (parent is View) {
                val isRtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
                parent.layoutDirection = if (isRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                if (parent is LinearLayout && isRtl) {
                    parent.gravity = Gravity.END or Gravity.CENTER_VERTICAL
                }
            }
        }
    }

    @JvmStatic
    fun showReleaseUpdateDialog(
        context: Context,
        info: UpdateReleaseInfo,
        isHotfix: Boolean,
        currentTag: String,
        onDownload: () -> Unit,
        onLater: (() -> Unit)? = null
    ): AlertDialog {
        val p = resolvePalette(context)
        val dp = context.resources.displayMetrics.density
        val strokePx = (p.borderWidthDp.coerceIn(1f, 2f) * dp).roundToInt().coerceAtLeast(1)
        val padH = (20 * dp).toInt()
        val padV = (14 * dp).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, (10 * dp).toInt(), padH, (6 * dp).toInt())
        }

        val versionPill = TextView(context).apply {
            text = context.getString(R.string.agy_update_version_row, currentTag, info.tagName)
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.accentColor)
            setPadding((12 * dp).toInt(), (7 * dp).toInt(), (12 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(p.cardBg)
                setStroke(strokePx, p.borderColor)
            }
        }
        root.addView(versionPill)

        val summaryTv = TextView(context).apply {
            text = context.getString(
                if (info.isLiteApk) R.string.agy_dialog_update_msg_lite else R.string.agy_dialog_update_msg_full,
                currentTag,
                info.tagName
            )
            textSize = 13f
            setTextColor(p.textSecondary)
            setLineSpacing(2f * dp, 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
        }
        root.addView(summaryTv)

        val notes = AntigravityEngine.formatReleaseNotes(info.releaseBody)
        if (notes.isNotBlank()) {
            val notesHeader = TextView(context).apply {
                text = context.getString(R.string.agy_dialog_release_notes_header)
                textSize = 12f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(p.textPrimary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (12 * dp).toInt() }
            }
            root.addView(notesHeader)

            val notesScroll = ScrollView(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10f * dp
                    setColor(p.cardBg)
                    setStroke(strokePx, p.borderColor)
                }
                setPadding((12 * dp).toInt(), padV / 2, (12 * dp).toInt(), padV / 2)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (190 * dp).toInt()
                ).apply { topMargin = (6 * dp).toInt() }
            }
            val notesBody = TextView(context).apply {
                text = notes
                textSize = 12f
                setTextColor(p.textPrimary)
                setLineSpacing(2f * dp, 1f)
                setTextIsSelectable(true)
            }
            notesScroll.addView(notesBody)
            root.addView(notesScroll)
        }

        val title = if (isHotfix) {
            context.getString(R.string.agy_dialog_hotfix_title, info.tagName)
        } else {
            context.getString(R.string.agy_dialog_update_title, info.tagName)
        }

        val b = builder(context)
            .setTitle(title)
            .setView(root)
            .setPositiveButton(R.string.agy_dialog_update_btn) { _, _ -> onDownload() }
            .setNegativeButton(R.string.agy_btn_later) { _, _ -> onLater?.invoke() }

        return showThemed(b, context)
    }

    const val DONATE_GRAM_TON_ADDRESS = "UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM"
    const val DONATE_TON_TRANSFER_URI = "ton://transfer/$DONATE_GRAM_TON_ADDRESS"
    const val DONATE_DARAMET_HANDLE = "@Masterpiecezez"
    const val DONATE_DARAMET_URL = "https://daramet.com/Masterpiecezez"

    @JvmStatic
    fun showDonateDialog(
        context: Context,
        onCopyAddress: (String) -> Unit,
        onOpenWallet: (Uri) -> Unit
    ): AlertDialog {
        val p = resolvePalette(context)
        val dp = context.resources.displayMetrics.density
        val strokePx = (p.borderWidthDp.coerceIn(1f, 2f) * dp).roundToInt().coerceAtLeast(1)
        val padH = (20 * dp).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(padH, (10 * dp).toInt(), padH, (6 * dp).toInt())
        }

        val msgTv = TextView(context).apply {
            text = context.getString(R.string.agy_donate_dialog_msg)
            textSize = 13f
            setTextColor(p.textSecondary)
            setLineSpacing(2f * dp, 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(msgTv)

        val darametBtn = TextView(context).apply {
            text = context.getString(R.string.agy_donate_daramet_btn, DONATE_DARAMET_HANDLE)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding((14 * dp).toInt(), (11 * dp).toInt(), (14 * dp).toInt(), (11 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(p.accentColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
            setOnClickListener {
                onOpenWallet(Uri.parse(DONATE_DARAMET_URL))
            }
            setOnLongClickListener {
                onCopyAddress(DONATE_DARAMET_URL)
                true
            }
        }
        root.addView(darametBtn)

        val networkPill = TextView(context).apply {
            text = context.getString(R.string.agy_donate_network_badge)
            textSize = 11.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.accentColor)
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(p.cardBg)
                setStroke(strokePx, p.borderColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * dp).toInt() }
        }
        root.addView(networkPill)

        val qrSizePx = (168 * dp).roundToInt().coerceIn(220, 520)
        val qrBmp = generateQrBitmap(DONATE_GRAM_TON_ADDRESS, qrSizePx)
        if (qrBmp != null) {
            val qrFrame = LinearLayout(context).apply {
                gravity = Gravity.CENTER
                val framePad = (10 * dp).toInt()
                setPadding(framePad, framePad, framePad, framePad)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * dp
                    setColor(Color.WHITE)
                    setStroke(strokePx, p.borderColor)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (10 * dp).toInt() }
                addView(ImageView(context).apply {
                    setImageBitmap(qrBmp)
                    layoutParams = LinearLayout.LayoutParams(qrSizePx, qrSizePx)
                })
            }
            root.addView(qrFrame)
        }

        val addrBox = TextView(context).apply {
            text = "\u200E$DONATE_GRAM_TON_ADDRESS\u200E"
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            setTextColor(p.textPrimary)
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(p.cardBg)
                setStroke(strokePx, p.borderColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * dp).toInt() }
        }
        root.addView(addrBox)

        val scroll = ScrollView(context).apply { addView(root) }

        val b = builder(context)
            .setTitle(R.string.agy_donate_dialog_title)
            .setView(scroll)
            .setPositiveButton(R.string.agy_donate_btn_copy) { _, _ ->
                onCopyAddress(DONATE_GRAM_TON_ADDRESS)
            }
            .setNeutralButton(R.string.agy_donate_btn_open_wallet) { _, _ ->
                onOpenWallet(Uri.parse(DONATE_TON_TRANSFER_URI))
            }
            .setNegativeButton(R.string.agy_btn_close, null)

        return showThemed(b, context)
    }

    @JvmStatic
    fun showChangelogDialog(context: Context): AlertDialog {
        val p = resolvePalette(context)
        val dp = context.resources.displayMetrics.density
        val strokePx = (p.borderWidthDp.coerceIn(1f, 2f) * dp).roundToInt().coerceAtLeast(1)
        val padH = (20 * dp).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, (10 * dp).toInt(), padH, (6 * dp).toInt())
        }

        val verPill = TextView(context).apply {
            text = context.getString(R.string.agy_changelog_version_pill, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(p.accentColor)
            setPadding((12 * dp).toInt(), (7 * dp).toInt(), (12 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(p.cardBg)
                setStroke(strokePx, p.borderColor)
            }
        }
        root.addView(verPill)

        val scroll = ScrollView(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(p.cardBg)
                setStroke(strokePx, p.borderColor)
            }
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (260 * dp).toInt()
            ).apply { topMargin = (12 * dp).toInt() }
        }
        val bodyTv = TextView(context).apply {
            text = context.getString(R.string.agy_changelog_v133_beta2_body)
            textSize = 12.5f
            setTextColor(p.textPrimary)
            setLineSpacing(3f * dp, 1f)
            setTextIsSelectable(true)
        }
        scroll.addView(bodyTv)
        root.addView(scroll)

        val b = builder(context)
            .setTitle(R.string.agy_changelog_dialog_title)
            .setView(root)
            .setPositiveButton(R.string.agy_btn_close, null)
        return showThemed(b, context)
    }

    private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        }.getOrNull()
    }
}
