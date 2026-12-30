package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.termux.R
import kotlin.math.roundToInt

/**
 * Monochrome Antigravity Typography Studio modal with category tabs
 * (UI Font | Persian & RTL | Code & Terminal | Tuning) and live preview card.
 */
object FontStudioDialog {

    fun show(
        context: Context,
        onTypographyChanged: () -> Unit
    ): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        var activeTab = 0 // 0 = UI, 1 = RTL, 2 = Code, 3 = Tuning

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = context.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
        }

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((2 * dp).toInt(), 0, 0, (10 * dp).toInt())
            addView(TextView(context).apply {
                text = context.getString(R.string.agy_font_studio_title)
                textSize = 15.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.foreground)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_agy_close)
                imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                background = agy.dockTileRippleDrawable(dp)
                contentDescription = context.getString(R.string.agy_btn_close)
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt())
                setOnClickListener { dlg.dismiss() }
            })
        }
        root.addView(header)

        // Live Preview Card
        val previewCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = agy.insetPaneDrawable(dp)
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
        }
        val previewEn = TextView(context).apply {
            text = "Antigravity Android · Clean Typography"
            textSize = 13.5f
            setTextColor(agy.foreground)
        }
        val previewFa = TextView(context).apply {
            text = "تایپوگرافی مدرن و خوانا برای فارسی و انگلیسی"
            textSize = 12.5f
            setTextColor(agy.secondaryForeground)
            setPadding(0, (3 * dp).toInt(), 0, (4 * dp).toInt())
        }
        val previewCode = TextView(context).apply {
            text = "val hub = Antigravity.connect(\"127.0.0.1:4400\")"
            textSize = 11.5f
            setTextColor(agy.foreground)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 7f * dp
                setColor(agy.syntaxBg)
            }
            setPadding((8 * dp).toInt(), (5 * dp).toInt(), (8 * dp).toInt(), (5 * dp).toInt())
        }
        previewCard.addView(previewEn)
        previewCard.addView(previewFa)
        previewCard.addView(previewCode)
        root.addView(previewCard)

        fun refreshPreview() {
            val uiTf = AntigravityFontManager.loadTypeface(context, AntigravityFontManager.getUiFont(context))
            val rtlTf = AntigravityFontManager.loadTypeface(context, AntigravityFontManager.getRtlFont(context))
            val codeTf = AntigravityFontManager.resolveTerminalTypeface(context)
            previewEn.setTypeface(uiTf ?: Typeface.DEFAULT, Typeface.BOLD)
            previewFa.setTypeface(rtlTf ?: Typeface.DEFAULT, Typeface.NORMAL)
            previewCode.setTypeface(codeTf, Typeface.NORMAL)
            val mult = when (AntigravityFontManager.getLineHeightPreset(context)) {
                LineHeightPreset.COMPACT -> 1.0f
                LineHeightPreset.NORMAL -> 1.15f
                LineHeightPreset.RELAXED -> 1.32f
            }
            previewEn.setLineSpacing(0f, mult)
            previewFa.setLineSpacing(0f, mult)
        }

        // Category Tabs Pill Row
        val tabBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = agy.insetShellDrawable(dp)
            setPadding((3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
        }

        val tabLabels = listOf(
            context.getString(R.string.agy_font_tab_ui),
            context.getString(R.string.agy_font_tab_rtl),
            context.getString(R.string.agy_font_tab_code),
            context.getString(R.string.agy_font_tab_tuning)
        )
        val tabButtons = mutableListOf<TextView>()

        val contentContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun renderTabContent() {
            refreshPreview()
            for (i in tabButtons.indices) {
                val active = i == activeTab
                tabButtons[i].apply {
                    setTextColor(if (active) agy.primaryForeground else agy.secondaryForeground)
                    setTypeface(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
                    background = if (active) {
                        GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 11f * dp
                            setColor(agy.primary)
                        }
                    } else null
                }
            }
            contentContainer.removeAllViews()

            fun renderFontList(options: List<AgyFontOption>, selectedId: String, onSelect: (String) -> Unit) {
                for (opt in options) {
                    val isSel = opt.id == selectedId
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = agy.sidebarRowDrawable(dp, active = isSel)
                        setPadding((12 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (5 * dp).toInt() }
                        setOnClickListener {
                            ControlCenterMotion.performTickHaptic(it)
                            onSelect(opt.id)
                            renderTabContent()
                            onTypographyChanged()
                        }
                    }
                    val tf = AntigravityFontManager.loadTypeface(context, opt)
                    val col = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    col.addView(TextView(context).apply {
                        text = opt.displayName
                        textSize = 13.5f
                        setTextColor(agy.foreground)
                        setTypeface(tf ?: Typeface.DEFAULT, if (isSel) Typeface.BOLD else Typeface.NORMAL)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    col.addView(TextView(context).apply {
                        text = "${opt.subtitle}  ·  ${opt.previewSample}"
                        textSize = 11f
                        setTextColor(agy.mutedForeground)
                        if (tf != null) typeface = tf
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, (2 * dp).toInt(), 0, 0)
                    })
                    row.addView(col)
                    if (isSel) {
                        row.addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_agy_check)
                            imageTintList = ColorStateList.valueOf(agy.foreground)
                            layoutParams = LinearLayout.LayoutParams((16 * dp).toInt(), (16 * dp).toInt()).apply {
                                marginStart = (8 * dp).toInt()
                            }
                        })
                    }
                    contentContainer.addView(row)
                }
            }

            when (activeTab) {
                0 -> renderFontList(
                    AntigravityFontManager.UI_FONTS,
                    AntigravityFontManager.getUiFontId(context)
                ) { AntigravityFontManager.setUiFontId(context, it) }

                1 -> renderFontList(
                    AntigravityFontManager.RTL_FONTS,
                    AntigravityFontManager.getRtlFontId(context)
                ) { AntigravityFontManager.setRtlFontId(context, it) }

                2 -> renderFontList(
                    AntigravityFontManager.CODE_FONTS,
                    AntigravityFontManager.getCodeFontId(context)
                ) { AntigravityFontManager.setCodeFontId(context, it) }

                3 -> {
                    // Line Height Selector
                    contentContainer.addView(TextView(context).apply {
                        text = context.getString(R.string.agy_font_line_height_label)
                        textSize = 12f
                        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                        setTextColor(agy.secondaryForeground)
                        setPadding((2 * dp).toInt(), 0, 0, (6 * dp).toInt())
                    })
                    val lhRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (12 * dp).toInt() }
                    }
                    val curLh = AntigravityFontManager.getLineHeightPreset(context)
                    for ((idx, preset) in LineHeightPreset.entries.withIndex()) {
                        val active = preset == curLh
                        lhRow.addView(TextView(context).apply {
                            text = "${preset.label} (${preset.cssValue})"
                            textSize = 11.5f
                            gravity = Gravity.CENTER
                            setTextColor(if (active) agy.primaryForeground else agy.secondaryForeground)
                            setTypeface(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
                            background = if (active) agy.primaryButtonDrawable(dp, 10f) else agy.secondaryButtonDrawable(dp, 10f)
                            setPadding((6 * dp).toInt(), (9 * dp).toInt(), (6 * dp).toInt(), (9 * dp).toInt())
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                                if (idx > 0) marginStart = (6 * dp).toInt()
                            }
                            setOnClickListener {
                                ControlCenterMotion.performTickHaptic(it)
                                AntigravityFontManager.setLineHeightPreset(context, preset)
                                renderTabContent()
                                onTypographyChanged()
                            }
                        })
                    }
                    contentContainer.addView(lhRow)

                    // Apply to Native UI switch
                    val nativeSwitch = AgySwitch(context).apply {
                        text = context.getString(R.string.agy_font_apply_native_label)
                        textSize = 13f
                        setTextColor(agy.foreground)
                        isChecked = AntigravityFontManager.isApplyToNativeUiEnabled(context)
                        applyPalette(agy)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = (12 * dp).toInt() }
                        setOnCheckedChangeListener { v, checked ->
                            ControlCenterMotion.performTickHaptic(v)
                            AntigravityFontManager.setApplyToNativeUiEnabled(context, checked)
                            onTypographyChanged()
                        }
                    }
                    contentContainer.addView(nativeSwitch)

                    // Reset Defaults button
                    contentContainer.addView(TextView(context).apply {
                        text = context.getString(R.string.agy_font_reset_defaults)
                        textSize = 12.5f
                        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                        setTextColor(agy.secondaryForeground)
                        gravity = Gravity.CENTER
                        background = agy.secondaryButtonDrawable(dp, 11f)
                        setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
                        setOnClickListener {
                            ControlCenterMotion.performTickHaptic(it)
                            AntigravityFontManager.setUiFontId(context, AntigravityFontManager.DEFAULT_UI_FONT_ID)
                            AntigravityFontManager.setRtlFontId(context, AntigravityFontManager.DEFAULT_RTL_FONT_ID)
                            AntigravityFontManager.setCodeFontId(context, AntigravityFontManager.DEFAULT_CODE_FONT_ID)
                            AntigravityFontManager.setLineHeightPreset(context, LineHeightPreset.NORMAL)
                            AntigravityFontManager.setApplyToNativeUiEnabled(context, true)
                            renderTabContent()
                            onTypographyChanged()
                        }
                    })
                }
            }
        }

        for ((index, label) in tabLabels.withIndex()) {
            val tv = TextView(context).apply {
                text = label
                textSize = 11.5f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding((6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    ControlCenterMotion.performTickHaptic(it)
                    activeTab = index
                    renderTabContent()
                }
            }
            tabButtons.add(tv)
            tabBar.addView(tv)
        }
        root.addView(tabBar)

        val maxH = (context.resources.displayMetrics.heightPixels * 0.44f).toInt()
        val scroll = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(contentContainer)
        }
        root.addView(scroll)

        renderTabContent()

        dlg = AntigravityDialogHelper.builder(context)
            .setView(root)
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
}
