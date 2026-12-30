package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.termux.BuildConfig
import com.termux.R
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.core.MarkwonTheme
import kotlin.math.roundToInt

/**
 * Provides consistently themed monochrome Antigravity card modals (Update, Changelog,
 * Donate, Language/Choice, Input, and themed AlertDialogs) matching [AgyPalette].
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
        val agy = AgyPalette.resolve(context)
        return Palette(
            surfaceBg = agy.sidebar,
            cardBg = agy.card,
            borderColor = agy.cardBorder,
            borderWidthDp = 1f,
            cornerRadiusDp = 18f,
            accentColor = agy.primary,
            textPrimary = agy.foreground,
            textSecondary = agy.secondaryForeground,
            isDark = agy.isDark
        )
    }

    @JvmStatic
    fun builder(context: Context): AlertDialog.Builder =
        AlertDialog.Builder(context, R.style.Theme_Antigravity_Dialog)

    @JvmStatic
    fun showThemed(builder: AlertDialog.Builder, context: Context, destructive: Boolean = false): AlertDialog {
        val dlg = builder.create()
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.setOnShowListener { applyTheme(dlg, context, destructive = destructive) }
        dlg.show()
        return dlg
    }

    @JvmStatic
    @JvmOverloads
    fun applyTheme(dialog: AlertDialog, context: Context, destructive: Boolean = false) {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        val strokePx = (1f * dp).roundToInt().coerceAtLeast(1)

        dialog.window?.setBackgroundDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke(strokePx, agy.cardBorder)
            }
        )
        dialog.window?.setWindowAnimations(R.style.AgyDialogAnimation)

        val titleId = context.resources.getIdentifier("alertTitle", "id", "android")
        if (titleId != 0) {
            dialog.findViewById<TextView>(titleId)?.apply {
                setTextColor(agy.foreground)
                textDirection = View.TEXT_DIRECTION_LOCALE
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            }
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            setTextColor(agy.secondaryForeground)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }

        val listView = dialog.findViewById<ListView>(android.R.id.list)
        listView?.let { lv ->
            lv.divider = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(agy.border)
                setSize(-1, strokePx)
            }
            lv.dividerHeight = strokePx
        }

        val positiveColor = if (destructive) agy.error else agy.foreground
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.apply {
            setTextColor(positiveColor)
            isAllCaps = false
            setTypeface(typeface, Typeface.BOLD)
        }
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.apply {
            setTextColor(agy.secondaryForeground)
            isAllCaps = false
        }
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.apply {
            setTextColor(agy.foreground)
            isAllCaps = false
        }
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

    /**
     * Strips GitHub alert tags and SHA-256 checksum dumps from release markdown for cleaner in-app display.
     */
    internal fun sanitizeReleaseNotesMarkdown(body: String?): String {
        val raw = body.orEmpty()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        val withoutChecksums = raw.substringBefore("\n### SHA-256 Checksums")
            .substringBefore("\n## SHA-256 Checksums")
        val cleaned = withoutChecksums
            .lines()
            .filterNot { line ->
                val t = line.trim()
                t.equals("> [!WARNING]", ignoreCase = true) ||
                    t.equals("> [!NOTE]", ignoreCase = true) ||
                    t.equals("> [!IMPORTANT]", ignoreCase = true) ||
                    t.equals("> [!TIP]", ignoreCase = true) ||
                    t.equals("> [!CAUTION]", ignoreCase = true)
            }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        return AntigravityEngine.formatReleaseNotes(cleaned, maxChars = 4000)
    }

    private fun extractUpdatePrompt(context: Context, isLite: Boolean, currentTag: String, latestTag: String): String {
        val full = context.getString(
            if (isLite) R.string.agy_dialog_update_msg_lite else R.string.agy_dialog_update_msg_full,
            currentTag,
            latestTag
        )
        return full.substringAfter("\n\n", full).trim()
    }

    private fun buildMarkwon(context: Context, agy: AgyPalette, dp: Float): Markwon {
        return Markwon.builder(context)
            .usePlugin(object : AbstractMarkwonPlugin() {
                override fun configureTheme(builder: MarkwonTheme.Builder) {
                    builder
                        .headingBreakHeight(0)
                        .headingTextSizeMultipliers(floatArrayOf(1.18f, 1.12f, 1.06f, 1.02f, 1.0f, 0.96f))
                        .bulletWidth((5 * dp).roundToInt())
                        .listItemColor(agy.secondaryForeground)
                        .blockQuoteWidth((3 * dp).roundToInt())
                        .blockQuoteColor(agy.cardEdge)
                        .codeTextColor(agy.foreground)
                        .codeBackgroundColor(agy.secondary)
                        .codeBlockBackgroundColor(agy.secondary)
                        .linkColor(agy.link)
                        .thematicBreakColor(agy.border)
                        .thematicBreakHeight((1 * dp).roundToInt().coerceAtLeast(1))
                }
            })
            .build()
    }

    private fun createCardRoot(context: Context, agy: AgyPalette, dp: Float): LinearLayout {
        val padH = (16 * dp).toInt()
        val padV = (14 * dp).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = context.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding(padH, padV, padH, padV)
        }
    }

    private fun createCardHeader(
        context: Context,
        agy: AgyPalette,
        dp: Float,
        title: CharSequence,
        onClose: () -> Unit
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((2 * dp).toInt(), 0, 0, (10 * dp).toInt())
            addView(TextView(context).apply {
                text = title
                textSize = 15.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.foreground)
                textDirection = View.TEXT_DIRECTION_LOCALE
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * dp).toInt()
                }
            })
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_agy_close)
                imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                background = agy.dockTileRippleDrawable(dp)
                contentDescription = context.getString(R.string.agy_btn_close)
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt())
                setOnClickListener { onClose() }
            })
        }
    }

    private fun createDivider(context: Context, agy: AgyPalette, dp: Float, bottomMarginDp: Float = 10f): View {
        return View(context).apply {
            setBackgroundColor(agy.border)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1f * dp).roundToInt().coerceAtLeast(1)
            ).apply { bottomMargin = (bottomMarginDp * dp).toInt() }
        }
    }

    private fun createMaxHeightScroll(context: Context, maxHeightPx: Int, child: View): ScrollView {
        return object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val capped = View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, capped)
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(child)
        }
    }

    private fun createModalButton(
        context: Context,
        agy: AgyPalette,
        dp: Float,
        label: CharSequence,
        primary: Boolean,
        onClick: (View) -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            textSize = 13f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(if (primary) agy.primaryForeground else agy.secondaryForeground)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            minimumHeight = (42 * dp).toInt()
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
            background = if (primary) {
                agy.primaryButtonDrawable(dp, radiusDp = 11f)
            } else {
                agy.secondaryButtonDrawable(dp, radiusDp = 11f)
            }
            setOnClickListener {
                if (primary) ControlCenterMotion.performTickHaptic(it)
                onClick(it)
            }
            ControlCenterMotion.attachPressScale(this, 0.975f)
        }
    }

    private fun presentCardDialog(context: Context, root: View, cancelable: Boolean = true): AlertDialog {
        AntigravityFontManager.applyToViewTree(root, context)
        val dlg = builder(context)
            .setView(root)
            .setCancelable(cancelable)
            .create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.setOnShowListener {
            dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        }
        dlg.show()
        return dlg
    }

    private fun choiceRowDrawable(agy: AgyPalette, dp: Float, selected: Boolean): android.graphics.drawable.Drawable {
        val fill = if (selected) agy.secondary else Color.TRANSPARENT
        val shape = GradientDrawable().apply {
            this.shape = GradientDrawable.RECTANGLE
            cornerRadius = 11f * dp
            setColor(fill)
        }
        val ripple = AgyPalette.withAlpha(agy.foreground, if (agy.isDark) 0.08f else 0.06f)
        return RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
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
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        val title = if (isHotfix) {
            context.getString(R.string.agy_dialog_hotfix_title, info.tagName)
        } else {
            context.getString(R.string.agy_dialog_update_title, info.tagName)
        }
        root.addView(createCardHeader(context, agy, dp, title) {
            dlg.dismiss()
            onLater?.invoke()
        })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 12f))

        // Single clean LTR monospace version pill
        val versionPill = TextView(context).apply {
            text = "$currentTag  →  ${info.tagName}"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(agy.foreground)
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (7 * dp).toInt(), (12 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(agy.secondary)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(versionPill)

        // Concise 1-line prompt (without repeating installed/latest versions)
        val summaryTv = TextView(context).apply {
            text = extractUpdatePrompt(context, info.isLiteApk, currentTag, info.tagName)
            textSize = 13f
            setTextColor(agy.secondaryForeground)
            textDirection = View.TEXT_DIRECTION_LOCALE
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(2f * dp, 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * dp).toInt() }
        }
        root.addView(summaryTv)

        // Rendered Markdown release notes inside a clean recessed panel (no double border)
        val notesMd = sanitizeReleaseNotesMarkdown(info.releaseBody)
        if (notesMd.isNotBlank()) {
            val notesHeader = TextView(context).apply {
                text = context.getString(R.string.agy_dialog_release_notes_header)
                textSize = 11.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.mutedForeground)
                textDirection = View.TEXT_DIRECTION_LOCALE
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (14 * dp).toInt(); bottomMargin = (6 * dp).toInt() }
            }
            root.addView(notesHeader)

            val notesBody = TextView(context).apply {
                textSize = 12.5f
                setTextColor(agy.foreground)
                setLineSpacing(2.5f * dp, 1f)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setTextIsSelectable(true)
            }
            runCatching {
                buildMarkwon(context, agy, dp).setMarkdown(notesBody, notesMd)
            }.onFailure {
                notesBody.text = notesMd
            }

            val maxNotesH = (context.resources.displayMetrics.heightPixels * 0.36f).toInt()
            val notesScroll = createMaxHeightScroll(context, maxNotesH, notesBody).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * dp
                    setColor(agy.muted)
                }
                setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            root.addView(notesScroll)
        }

        // Clean side-by-side monochrome action row
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * dp).toInt() }
        }
        val laterBtn = createModalButton(
            context, agy, dp, context.getString(R.string.agy_btn_later), primary = false
        ) {
            dlg.dismiss()
            onLater?.invoke()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * dp).toInt()
            }
        }
        val installBtn = createModalButton(
            context, agy, dp, context.getString(R.string.agy_dialog_update_btn), primary = true
        ) {
            dlg.dismiss()
            onDownload()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f)
        }
        btnRow.addView(laterBtn)
        btnRow.addView(installBtn)
        root.addView(btnRow)

        dlg = presentCardDialog(context, root)
        return dlg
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
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        root.addView(createCardHeader(context, agy, dp, context.getString(R.string.agy_donate_dialog_title)) {
            dlg.dismiss()
        })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 12f))

        val contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        contentCol.addView(TextView(context).apply {
            text = context.getString(R.string.agy_donate_dialog_msg)
            textSize = 13f
            setTextColor(agy.secondaryForeground)
            textDirection = View.TEXT_DIRECTION_LOCALE
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(2f * dp, 1f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })

        contentCol.addView(
            createModalButton(
                context, agy, dp,
                context.getString(R.string.agy_donate_daramet_btn, DONATE_DARAMET_HANDLE),
                primary = true
            ) {
                onOpenWallet(Uri.parse(DONATE_DARAMET_URL))
            }.apply {
                setOnLongClickListener {
                    onCopyAddress(DONATE_DARAMET_URL)
                    true
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (12 * dp).toInt() }
            }
        )

        contentCol.addView(TextView(context).apply {
            text = context.getString(R.string.agy_donate_network_badge)
            textSize = 11.5f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.foreground)
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f * dp
                setColor(agy.secondary)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * dp).toInt() }
        })

        val qrSizePx = (160 * dp).roundToInt().coerceIn(220, 480)
        val qrBmp = generateQrBitmap(DONATE_GRAM_TON_ADDRESS, qrSizePx)
        if (qrBmp != null) {
            contentCol.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER
                val framePad = (10 * dp).toInt()
                setPadding(framePad, framePad, framePad, framePad)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12f * dp
                    setColor(Color.WHITE)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (10 * dp).toInt() }
                addView(ImageView(context).apply {
                    setImageBitmap(qrBmp)
                    layoutParams = LinearLayout.LayoutParams(qrSizePx, qrSizePx)
                })
            })
        }

        contentCol.addView(TextView(context).apply {
            text = "\u200E$DONATE_GRAM_TON_ADDRESS\u200E"
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(agy.foreground)
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(agy.muted)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * dp).toInt() }
        })

        val maxH = (context.resources.displayMetrics.heightPixels * 0.58f).toInt()
        root.addView(createMaxHeightScroll(context, maxH, contentCol))

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * dp).toInt() }
        }
        btnRow.addView(
            createModalButton(context, agy, dp, context.getString(R.string.agy_donate_btn_open_wallet), primary = false) {
                dlg.dismiss()
                onOpenWallet(Uri.parse(DONATE_TON_TRANSFER_URI))
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * dp).toInt()
                }
            }
        )
        btnRow.addView(
            createModalButton(context, agy, dp, context.getString(R.string.agy_donate_btn_copy), primary = true) {
                dlg.dismiss()
                onCopyAddress(DONATE_GRAM_TON_ADDRESS)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        root.addView(btnRow)

        dlg = presentCardDialog(context, root)
        return dlg
    }

    @JvmStatic
    fun showChangelogDialog(context: Context): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        root.addView(createCardHeader(context, agy, dp, context.getString(R.string.agy_changelog_dialog_title)) {
            dlg.dismiss()
        })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 12f))

        root.addView(TextView(context).apply {
            text = context.getString(R.string.agy_changelog_version_pill, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(agy.foreground)
            textDirection = View.TEXT_DIRECTION_LOCALE
            setPadding((12 * dp).toInt(), (7 * dp).toInt(), (12 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * dp
                setColor(agy.secondary)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })

        val bodyTv = TextView(context).apply {
            text = context.getString(R.string.agy_changelog_v133_beta2_body)
            textSize = 12.5f
            setTextColor(agy.foreground)
            textDirection = View.TEXT_DIRECTION_LOCALE
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(3f * dp, 1f)
            setTextIsSelectable(true)
        }
        val maxH = (context.resources.displayMetrics.heightPixels * 0.45f).toInt()
        root.addView(createMaxHeightScroll(context, maxH, bodyTv).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * dp
                setColor(agy.muted)
            }
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
        })

        root.addView(
            createModalButton(context, agy, dp, context.getString(R.string.agy_btn_close), primary = true) {
                dlg.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (14 * dp).toInt() }
            }
        )

        dlg = presentCardDialog(context, root)
        return dlg
    }

    /**
     * Bespoke Antigravity FastPick choice modal replacing stock Android AlertDialog radio lists.
     * Clean shrink-wrapped scroll list, consistent locale alignment, flat rows, active checkmark.
     */
    @JvmStatic
    fun showChoiceDialog(
        context: Context,
        title: CharSequence,
        items: Array<String>,
        selectedIndex: Int = -1,
        onSelected: (Int) -> Unit
    ): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        root.addView(createCardHeader(context, agy, dp, title) { dlg.dismiss() })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 8f))

        val listCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        items.forEachIndexed { idx, label ->
            val isSelected = idx == selectedIndex
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                minimumHeight = (46 * dp).toInt()
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
                background = choiceRowDrawable(agy, dp, selected = isSelected)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (idx > 0) topMargin = (2 * dp).toInt()
                }
                setOnClickListener {
                    ControlCenterMotion.performTickHaptic(it)
                    dlg.dismiss()
                    onSelected(idx)
                }
            }
            ControlCenterMotion.attachPressScale(row, 0.98f)

            row.addView(TextView(context).apply {
                text = label
                textSize = 13.5f
                setTypeface(Typeface.DEFAULT, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (isSelected) agy.foreground else agy.secondaryForeground)
                textDirection = View.TEXT_DIRECTION_LOCALE
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (10 * dp).toInt()
                }
            })

            if (isSelected) {
                row.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_agy_check)
                    imageTintList = ColorStateList.valueOf(agy.foreground)
                    layoutParams = LinearLayout.LayoutParams((18 * dp).toInt(), (18 * dp).toInt())
                })
            }
            listCol.addView(row)
        }

        val maxListHeight = (context.resources.displayMetrics.heightPixels * 0.54f).toInt()
        root.addView(createMaxHeightScroll(context, maxListHeight, listCol).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })

        root.addView(
            createModalButton(context, agy, dp, context.getString(R.string.agy_btn_cancel), primary = false) {
                dlg.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (12 * dp).toInt() }
            }
        )

        dlg = presentCardDialog(context, root)
        return dlg
    }

    /**
     * Bespoke Antigravity text input modal replacing stock Android EditText AlertDialogs.
     */
    @JvmStatic
    fun showInputDialog(
        context: Context,
        title: CharSequence,
        hint: String,
        initialText: String = "",
        multiLine: Boolean = false,
        positiveLabel: CharSequence = context.getString(R.string.agy_btn_save),
        onConfirm: (String) -> Unit
    ): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        root.addView(createCardHeader(context, agy, dp, title) { dlg.dismiss() })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 12f))

        val input = EditText(context).apply {
            this.hint = hint
            if (initialText.isNotEmpty()) {
                setText(initialText)
                setSelection(initialText.length)
            }
            if (multiLine) {
                minLines = 3
                maxLines = 8
                gravity = Gravity.TOP or Gravity.START
            } else {
                setSingleLine(true)
            }
            textSize = 13.5f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            textDirection = View.TEXT_DIRECTION_LTR
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
            setOnFocusChangeListener { _, hasFocus ->
                background = agy.fastPickDrawable(dp, focused = hasFocus)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(input)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (14 * dp).toInt() }
        }
        btnRow.addView(
            createModalButton(context, agy, dp, context.getString(R.string.agy_btn_cancel), primary = false) {
                dlg.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * dp).toInt()
                }
            }
        )
        btnRow.addView(
            createModalButton(context, agy, dp, positiveLabel, primary = true) {
                dlg.dismiss()
                onConfirm(input.text?.toString().orEmpty())
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        root.addView(btnRow)

        dlg = presentCardDialog(context, root)
        return dlg
    }

    /**
     * Bespoke monochrome card confirmation modal replacing legacy AlertDialog confirmations.
     */
    @JvmStatic
    @JvmOverloads
    fun showConfirmDialog(
        context: Context,
        title: CharSequence,
        message: CharSequence,
        positiveLabel: CharSequence,
        negativeLabel: CharSequence = context.getString(R.string.agy_btn_cancel),
        destructive: Boolean = false,
        onConfirm: () -> Unit,
        onCancel: (() -> Unit)? = null
    ): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        root.addView(createCardHeader(context, agy, dp, title) {
            dlg.dismiss()
            onCancel?.invoke()
        })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 10f))

        root.addView(TextView(context).apply {
            text = message
            textSize = 13.5f
            setTextColor(agy.secondaryForeground)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            setLineSpacing(2f * dp, 1.15f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (14 * dp).toInt() }
        })

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        btnRow.addView(
            createModalButton(context, agy, dp, negativeLabel, primary = false) {
                dlg.dismiss()
                onCancel?.invoke()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = (8 * dp).toInt()
                }
            }
        )
        val posBtn = createModalButton(context, agy, dp, positiveLabel, primary = !destructive) {
            dlg.dismiss()
            onConfirm()
        }.apply {
            if (destructive) {
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 11f * dp
                    setColor(agy.error)
                }
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnRow.addView(posBtn)
        root.addView(btnRow)

        dlg = presentCardDialog(context, root)
        return dlg
    }

    /**
     * Sleek monochrome QR code sharing modal (used for V2Ray proxy configs & LAN Hub QR).
     */
    @JvmStatic
    @JvmOverloads
    fun showQrCodeDialog(
        context: Context,
        title: CharSequence,
        subtitle: CharSequence? = null,
        qrContent: String,
        copyLabel: CharSequence = context.getString(R.string.agy_btn_copy),
        onCopy: ((String) -> Unit)? = null
    ): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val root = createCardRoot(context, agy, dp)
        root.addView(createCardHeader(context, agy, dp, title) { dlg.dismiss() })
        root.addView(createDivider(context, agy, dp, bottomMarginDp = 10f))

        if (!subtitle.isNullOrBlank()) {
            root.addView(TextView(context).apply {
                text = subtitle
                textSize = 12f
                setTextColor(agy.secondaryForeground)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = (12 * dp).toInt() }
            })
        }

        val qrSizePx = (240 * dp).toInt()
        val bmp = generateQrBitmap(qrContent, qrSizePx)
        val qrFrame = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f * dp
                setColor(Color.WHITE)
            }
            val pad = (12 * dp).toInt()
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * dp).toInt()
            }
        }
        if (bmp != null) {
            qrFrame.addView(ImageView(context).apply {
                setImageBitmap(bmp)
                layoutParams = LinearLayout.LayoutParams(qrSizePx, qrSizePx)
            })
            root.addView(qrFrame)
        }

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        if (onCopy != null) {
            btnRow.addView(
                createModalButton(context, agy, dp, copyLabel, primary = true) {
                    onCopy(qrContent)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = (8 * dp).toInt()
                    }
                }
            )
        }
        btnRow.addView(
            createModalButton(context, agy, dp, context.getString(R.string.agy_btn_close), primary = onCopy == null) {
                dlg.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        root.addView(btnRow)

        dlg = presentCardDialog(context, root)
        return dlg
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
