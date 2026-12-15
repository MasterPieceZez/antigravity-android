package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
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
            surfaceBg = Color.parseColor("#14171D"),
            cardBg = Color.parseColor("#1B2028"),
            borderColor = Color.parseColor("#2A2F38"),
            borderWidthDp = 1f,
            cornerRadiusDp = 16f,
            accentColor = Color.parseColor("#3B82F6"),
            textPrimary = Color.parseColor("#E6EAF0"),
            textSecondary = Color.parseColor("#94A3B8"),
            isDark = true
        )
    }

    @JvmStatic
    fun builder(context: Context): AlertDialog.Builder =
        AlertDialog.Builder(context, R.style.Theme_Antigravity_Dialog)

    @JvmStatic
    fun showThemed(builder: AlertDialog.Builder, context: Context): AlertDialog {
        val dlg = builder.create()
        dlg.setOnShowListener { applyTheme(dlg, context) }
        dlg.show()
        return dlg
    }

    @JvmStatic
    fun applyTheme(dialog: AlertDialog, context: Context) {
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

        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.apply {
            setTextColor(p.accentColor)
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
}
