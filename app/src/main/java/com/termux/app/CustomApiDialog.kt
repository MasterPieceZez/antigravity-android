package com.termux.app

import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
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
 * Monochrome Antigravity Custom API (BYOK) configuration modal.
 * Supports OpenAI-Compatible (OpenAI, OpenRouter, 9Router, OpenCode, DeepSeek, Groq, xAI, Ollama,
 * and any custom endpoint URL), Gemini Native API, and Anthropic Native API with zero Google account required.
 */
object CustomApiDialog {

    fun show(
        activity: AppCompatActivity,
        onConfigChanged: () -> Unit
    ): AlertDialog {
        val agy = AgyPalette.resolve(activity)
        val dp = activity.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val existingActive = AntigravityCustomApiStore.getActiveProfile(activity)
        var editingProfileId: String = existingActive?.id ?: ""
        var selectedType: CustomApiType = existingActive?.apiType ?: CustomApiType.OPENAI_COMPATIBLE
        var keyVisible = false
        var advancedOpen = false

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = activity.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
        }

        // Header
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((2 * dp).toInt(), 0, 0, (4 * dp).toInt())
            addView(TextView(activity).apply {
                text = activity.getString(R.string.agy_custom_api_title)
                textSize = 15.5f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(agy.foreground)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(ImageButton(activity).apply {
                setImageResource(R.drawable.ic_agy_close)
                imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
                background = agy.dockTileRippleDrawable(dp)
                contentDescription = activity.getString(R.string.agy_btn_close)
                val p = (6 * dp).toInt()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams((30 * dp).toInt(), (30 * dp).toInt())
                setOnClickListener { dlg.dismiss() }
            })
        }
        root.addView(header)

        // Subtitle
        root.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_custom_api_subtitle)
            textSize = 11.5f
            setTextColor(agy.secondaryForeground)
            setPadding((2 * dp).toInt(), 0, (2 * dp).toInt(), (10 * dp).toInt())
        })

        // Scrollable form body
        val formCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Master enable switch card
        val switchEnable = AgySwitch(activity).apply {
            text = activity.getString(R.string.agy_custom_api_switch_enable)
            textSize = 12.5f
            isChecked = AntigravityCustomApiStore.isEnabled(activity)
            minHeight = (40 * dp).toInt()
            agy.applyToSwitch(this)
        }
        val enableBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = agy.insetPaneDrawable(dp)
            setPadding((11 * dp).toInt(), (6 * dp).toInt(), (11 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
            addView(switchEnable)
        }
        formCol.addView(enableBox)

        // Helper builders
        fun sectionLabel(textRes: Int, topMarginDp: Int = 8): TextView = TextView(activity).apply {
            text = activity.getString(textRes)
            textSize = 11f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.secondaryForeground)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (topMarginDp * dp).toInt()
                bottomMargin = (4 * dp).toInt()
            }
        }

        fun makeInput(hintRes: Int, ltr: Boolean = false, initial: String = "", inputType: Int = InputType.TYPE_CLASS_TEXT): EditText =
            EditText(activity).apply {
                hint = activity.getString(hintRes)
                setText(initial)
                setSingleLine(true)
                textSize = 12.5f
                setTextColor(agy.foreground)
                setHintTextColor(agy.mutedForeground)
                background = agy.fastPickDrawable(dp, focused = false)
                setPadding((11 * dp).toInt(), (9 * dp).toInt(), (11 * dp).toInt(), (9 * dp).toInt())
                this.inputType = inputType
                if (ltr) {
                    textDirection = View.TEXT_DIRECTION_LTR
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    typeface = Typeface.MONOSPACE
                }
                setOnFocusChangeListener { _, focused ->
                    background = agy.fastPickDrawable(dp, focused = focused)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

        // Inputs declared early so presets & saved profiles can populate them
        val inputName = makeInput(R.string.agy_custom_api_name_hint, ltr = false, initial = existingActive?.name ?: "")
        val inputBaseUrl = makeInput(
            R.string.agy_custom_api_url_hint,
            ltr = true,
            initial = existingActive?.baseUrl ?: "",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        )
        val inputApiKey = makeInput(
            R.string.agy_custom_api_key_hint,
            ltr = true,
            initial = existingActive?.apiKey ?: "",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )
        val inputModel = makeInput(
            R.string.agy_custom_api_model_hint,
            ltr = true,
            initial = existingActive?.modelId ?: "",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )
        val inputFastModel = makeInput(
            R.string.agy_custom_api_fast_model_hint,
            ltr = true,
            initial = existingActive?.fastModelId ?: "",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )
        val inputMaxTokens = makeInput(
            R.string.agy_custom_api_max_tokens_label,
            ltr = true,
            initial = (existingActive?.maxOutputTokens ?: 16384).toString(),
            inputType = InputType.TYPE_CLASS_NUMBER
        )
        val switchTools = AgySwitch(activity).apply {
            text = activity.getString(R.string.agy_custom_api_switch_tools)
            textSize = 12f
            isChecked = existingActive?.sendTools ?: true
            minHeight = (38 * dp).toInt()
            agy.applyToSwitch(this)
        }

        // API Type selector bar
        val typeTabs = mutableListOf<Pair<CustomApiType, TextView>>()
        fun updateTypeTabs() {
            for ((type, tv) in typeTabs) {
                val active = type == selectedType
                tv.setTextColor(if (active) agy.primaryForeground else agy.secondaryForeground)
                tv.setTypeface(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
                tv.background = if (active) {
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 10f * dp
                        setColor(agy.primary)
                    }
                } else null
            }
        }

        // Quick Provider Presets horizontal strip
        formCol.addView(sectionLabel(R.string.agy_custom_api_presets_label, topMarginDp = 0))
        val presetRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val presetChips = mutableListOf<Pair<CustomApiPreset, TextView>>()
        var selectedPresetId: String? = null
        fun refreshPresetChips() {
            for ((preset, tv) in presetChips) {
                val active = preset.id == selectedPresetId
                tv.background = agy.chipDrawable(dp, selected = active)
                tv.setTextColor(if (active) agy.primaryForeground else agy.secondaryForeground)
                tv.setTypeface(Typeface.DEFAULT, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
        }
        for (preset in AntigravityCustomApiStore.PRESETS) {
            val chip = TextView(activity).apply {
                text = preset.name
                textSize = 11.5f
                maxLines = 1
                setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * dp).toInt() }
                setOnClickListener {
                    ControlCenterMotion.performTickHaptic(it)
                    selectedPresetId = preset.id
                    editingProfileId = ""
                    selectedType = preset.apiType
                    inputName.setText(preset.name)
                    inputBaseUrl.setText(preset.defaultBaseUrl)
                    inputModel.setText(preset.defaultModel)
                    updateTypeTabs()
                    refreshPresetChips()
                }
            }
            presetChips.add(preset to chip)
            presetRow.addView(chip)
        }
        refreshPresetChips()
        formCol.addView(HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(presetRow)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (6 * dp).toInt() }
        })

        // API Type 3-segment pill bar
        formCol.addView(sectionLabel(R.string.agy_custom_api_type_label, topMarginDp = 4))
        val typeBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = agy.insetShellDrawable(dp)
            setPadding((3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (6 * dp).toInt() }
        }
        val typeEntries = listOf(
            CustomApiType.OPENAI_COMPATIBLE to R.string.agy_custom_api_type_openai,
            CustomApiType.GEMINI_NATIVE to R.string.agy_custom_api_type_gemini,
            CustomApiType.ANTHROPIC_NATIVE to R.string.agy_custom_api_type_anthropic
        )
        for ((type, labelRes) in typeEntries) {
            val tv = TextView(activity).apply {
                text = activity.getString(labelRes)
                textSize = 11.5f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding((6 * dp).toInt(), (7 * dp).toInt(), (6 * dp).toInt(), (7 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    ControlCenterMotion.performTickHaptic(it)
                    selectedType = type
                    updateTypeTabs()
                }
            }
            typeTabs.add(type to tv)
            typeBar.addView(tv)
        }
        updateTypeTabs()
        formCol.addView(typeBar)

        // Profile Name
        formCol.addView(sectionLabel(R.string.agy_custom_api_name_label, topMarginDp = 4))
        formCol.addView(inputName)

        // Endpoint Base URL
        formCol.addView(sectionLabel(R.string.agy_custom_api_url_label, topMarginDp = 8))
        formCol.addView(inputBaseUrl)

        // API Key with Show/Hide toggle
        formCol.addView(sectionLabel(R.string.agy_custom_api_key_label, topMarginDp = 8))
        val keyRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        inputApiKey.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = (6 * dp).toInt()
        }
        val btnToggleKey = TextView(activity).apply {
            text = activity.getString(R.string.agy_custom_api_show_key)
            textSize = 11f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.secondaryForeground)
            background = agy.secondaryButtonDrawable(dp, emphasized = false)
            setPadding((10 * dp).toInt(), (9 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
            setOnClickListener {
                keyVisible = !keyVisible
                val sel = inputApiKey.selectionEnd
                inputApiKey.inputType = if (keyVisible) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                inputApiKey.typeface = Typeface.MONOSPACE
                if (sel >= 0) inputApiKey.setSelection(sel.coerceAtMost(inputApiKey.text.length))
                text = activity.getString(
                    if (keyVisible) R.string.agy_custom_api_hide_key else R.string.agy_custom_api_show_key
                )
            }
        }
        keyRow.addView(inputApiKey)
        keyRow.addView(btnToggleKey)
        formCol.addView(keyRow)

        // Model ID + Fetch Models button
        formCol.addView(sectionLabel(R.string.agy_custom_api_model_label, topMarginDp = 8))
        val modelRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        inputModel.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = (6 * dp).toInt()
        }
        val btnFetchModels = TextView(activity).apply {
            text = activity.getString(R.string.agy_custom_api_btn_fetch_models)
            textSize = 11f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.foreground)
            background = agy.secondaryButtonDrawable(dp, emphasized = true)
            setPadding((10 * dp).toInt(), (9 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
        }
        modelRow.addView(inputModel)
        modelRow.addView(btnFetchModels)
        formCol.addView(modelRow)

        // Collapsible Advanced Settings
        val advBody = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = agy.flatMutedTileDrawable(dp, 10f)
            setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * dp).toInt() }
            addView(sectionLabel(R.string.agy_custom_api_fast_model_label, topMarginDp = 0))
            addView(inputFastModel)
            addView(sectionLabel(R.string.agy_custom_api_max_tokens_label, topMarginDp = 8))
            addView(inputMaxTokens)
            addView(switchTools.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * dp).toInt() }
            })
        }
        val btnAdvToggle = TextView(activity).apply {
            text = "▸ " + activity.getString(R.string.agy_custom_api_advanced_toggle)
            textSize = 11.5f
            setTextColor(agy.secondaryForeground)
            setPadding((2 * dp).toInt(), (10 * dp).toInt(), (2 * dp).toInt(), (4 * dp).toInt())
            setOnClickListener {
                advancedOpen = !advancedOpen
                advBody.visibility = if (advancedOpen) View.VISIBLE else View.GONE
                text = (if (advancedOpen) "▾ " else "▸ ") + activity.getString(R.string.agy_custom_api_advanced_toggle)
            }
        }
        formCol.addView(btnAdvToggle)
        formCol.addView(advBody)

        // Status feedback line
        val txtStatus = TextView(activity).apply {
            visibility = View.GONE
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            background = agy.insetPaneDrawable(dp)
            setPadding((10 * dp).toInt(), (7 * dp).toInt(), (10 * dp).toInt(), (7 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (8 * dp).toInt() }
        }
        formCol.addView(txtStatus)

        fun showStatus(msg: String, isError: Boolean) {
            txtStatus.visibility = View.VISIBLE
            txtStatus.text = msg
            txtStatus.setTextColor(if (isError) agy.error else agy.success)
        }

        fun buildDraftProfile(): CustomApiProfile = CustomApiProfile(
            id = editingProfileId,
            name = inputName.text.toString().trim(),
            apiType = selectedType,
            baseUrl = inputBaseUrl.text.toString().trim(),
            apiKey = inputApiKey.text.toString().trim(),
            modelId = inputModel.text.toString().trim(),
            fastModelId = inputFastModel.text.toString().trim(),
            maxOutputTokens = inputMaxTokens.text.toString().trim().toIntOrNull() ?: 16384,
            sendTools = switchTools.isChecked
        )

        // Fetch Models handler
        btnFetchModels.setOnClickListener {
            ControlCenterMotion.performTickHaptic(it)
            val url = inputBaseUrl.text.toString().trim()
            if (url.isEmpty()) {
                showStatus("Enter Endpoint URL first", isError = true)
                return@setOnClickListener
            }
            btnFetchModels.isEnabled = false
            showStatus(activity.getString(R.string.agy_custom_api_fetching_models), isError = false)
            txtStatus.setTextColor(agy.secondaryForeground)
            activity.lifecycleScope.launch {
                val res = AntigravityCustomApiStore.fetchAvailableModels(
                    context = activity,
                    apiType = selectedType,
                    rawBaseUrl = url,
                    apiKey = inputApiKey.text.toString().trim()
                )
                if (activity.isFinishing || activity.isDestroyed) return@launch
                btnFetchModels.isEnabled = true
                res.onSuccess { models ->
                    showStatus("${models.size} models loaded", isError = false)
                    showModelPickerDialog(activity, models) { chosen ->
                        inputModel.setText(chosen)
                    }
                }.onFailure { err ->
                    showStatus(err.message ?: "Failed to load models", isError = true)
                }
            }
        }

        // Saved Profiles section
        val savedHeader = sectionLabel(R.string.agy_custom_api_saved_profiles, topMarginDp = 12)
        val savedListCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        formCol.addView(savedHeader)
        formCol.addView(savedListCol)

        fun renderSavedProfiles() {
            savedListCol.removeAllViews()
            val profiles = AntigravityCustomApiStore.listProfiles(activity)
            val activeId = AntigravityCustomApiStore.getActiveProfileId(activity)
            val enabledNow = AntigravityCustomApiStore.isEnabled(activity)
            savedHeader.visibility = if (profiles.isEmpty()) View.GONE else View.VISIBLE
            savedListCol.visibility = if (profiles.isEmpty()) View.GONE else View.VISIBLE

            for (p in profiles) {
                val isActive = p.id == activeId
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = agy.sidebarRowDrawable(dp, active = isActive && enabledNow)
                    setPadding((10 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (5 * dp).toInt() }
                    setOnClickListener {
                        ControlCenterMotion.performTickHaptic(it)
                        editingProfileId = p.id
                        selectedPresetId = null
                        selectedType = p.apiType
                        inputName.setText(p.name)
                        inputBaseUrl.setText(p.baseUrl)
                        inputApiKey.setText(p.apiKey)
                        inputModel.setText(p.modelId)
                        inputFastModel.setText(p.fastModelId)
                        inputMaxTokens.setText(p.maxOutputTokens.toString())
                        switchTools.isChecked = p.sendTools
                        updateTypeTabs()
                        refreshPresetChips()
                        AntigravityCustomApiStore.setActiveProfileId(activity, p.id)
                        renderSavedProfiles()
                    }
                }
                val col = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = (6 * dp).toInt()
                    }
                }
                col.addView(TextView(activity).apply {
                    text = p.name
                    textSize = 12.5f
                    setTypeface(Typeface.DEFAULT, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(agy.foreground)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                col.addView(TextView(activity).apply {
                    text = "${p.apiType.slug} · ${p.modelId}"
                    textSize = 10.5f
                    typeface = Typeface.MONOSPACE
                    textDirection = View.TEXT_DIRECTION_LTR
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    setTextColor(agy.mutedForeground)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(col)

                if (isActive) {
                    row.addView(TextView(activity).apply {
                        text = activity.getString(R.string.agy_custom_api_active_badge)
                        textSize = 10f
                        typeface = Typeface.MONOSPACE
                        setTextColor(if (enabledNow) agy.success else agy.secondaryForeground)
                        background = agy.statusPillDrawable(
                            dp,
                            if (enabledNow) agy.success else agy.secondaryForeground,
                            neutral = !enabledNow
                        )
                        setPadding((7 * dp).toInt(), (2 * dp).toInt(), (7 * dp).toInt(), (2 * dp).toInt())
                    })
                }
                row.addView(ImageView(activity).apply {
                    setImageResource(R.drawable.ic_agy_close)
                    imageTintList = ColorStateList.valueOf(agy.mutedForeground)
                    val pad = (6 * dp).toInt()
                    setPadding(pad, pad, pad, pad)
                    layoutParams = LinearLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt()).apply {
                        marginStart = (4 * dp).toInt()
                    }
                    setOnClickListener {
                        AntigravityCustomApiStore.removeProfile(activity, p.id)
                        if (editingProfileId == p.id) editingProfileId = ""
                        switchEnable.isChecked = AntigravityCustomApiStore.isEnabled(activity)
                        renderSavedProfiles()
                    }
                })
                savedListCol.addView(row)
            }
        }
        renderSavedProfiles()

        // Put form into max-height ScrollView
        val maxH = (activity.resources.displayMetrics.heightPixels * 0.58f).toInt()
        root.addView(object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(formCol)
        })

        // Footer action buttons: Test | Save & Apply
        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (12 * dp).toInt() }
        }
        val btnTest = TextView(activity).apply {
            text = activity.getString(R.string.agy_custom_api_btn_test)
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.foreground)
            background = agy.secondaryButtonDrawable(dp, emphasized = false)
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * dp).toInt()
            }
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                val draft = buildDraftProfile()
                if (draft.baseUrl.isEmpty()) {
                    showStatus("Enter Endpoint URL first", isError = true)
                    return@setOnClickListener
                }
                isEnabled = false
                showStatus(activity.getString(R.string.agy_custom_api_testing), isError = false)
                txtStatus.setTextColor(agy.secondaryForeground)
                activity.lifecycleScope.launch {
                    val res = AntigravityCustomApiStore.testConnection(activity, draft)
                    if (activity.isFinishing || activity.isDestroyed) return@launch
                    isEnabled = true
                    showStatus(res.message, isError = !res.ok)
                }
            }
        }
        val btnSave = TextView(activity).apply {
            text = activity.getString(R.string.agy_custom_api_btn_save_apply)
            textSize = 12.5f
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.primaryForeground)
            background = agy.primaryButtonDrawable(dp)
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f)
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                val wantEnable = switchEnable.isChecked
                val draft = buildDraftProfile()
                val hasFormInput = draft.baseUrl.isNotEmpty() || draft.modelId.isNotEmpty()

                if (!wantEnable && !hasFormInput) {
                    AntigravityCustomApiStore.setEnabled(activity, false)
                    dlg.dismiss()
                    Toast.makeText(activity, activity.getString(R.string.agy_custom_api_toast_disabled), Toast.LENGTH_SHORT).show()
                    onConfigChanged()
                    return@setOnClickListener
                }

                if (hasFormInput) {
                    val saved = AntigravityCustomApiStore.saveProfile(activity, draft)
                    if (saved.isFailure) {
                        showStatus(saved.exceptionOrNull()?.message ?: "Invalid configuration", isError = true)
                        return@setOnClickListener
                    }
                    // If user filled a valid profile and tapped Save & Apply, enable automatically if toggle wasn't explicitly off with an existing profile
                    val shouldEnable = wantEnable || AntigravityCustomApiStore.listProfiles(activity).size == 1
                    AntigravityCustomApiStore.setEnabled(activity, shouldEnable)
                } else {
                    if (AntigravityCustomApiStore.getActiveProfile(activity) == null) {
                        showStatus("Fill Endpoint URL and Model ID first", isError = true)
                        return@setOnClickListener
                    }
                    AntigravityCustomApiStore.setEnabled(activity, wantEnable)
                }

                dlg.dismiss()
                val active = AntigravityCustomApiStore.getActiveProfile(activity)
                val toastMsg = if (AntigravityCustomApiStore.isActiveAndConfigured(activity) && active != null) {
                    activity.getString(R.string.agy_custom_api_toast_applied, active.name, active.modelId)
                } else {
                    activity.getString(R.string.agy_custom_api_toast_disabled)
                }
                Toast.makeText(activity, toastMsg, Toast.LENGTH_SHORT).show()
                onConfigChanged()
            }
        }
        footer.addView(btnTest)
        footer.addView(btnSave)
        root.addView(footer)

        AntigravityFontManager.applyToViewTree(root, activity)

        dlg = AntigravityDialogHelper.builder(activity).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.show()
        return dlg
    }

    internal data class ModelBrand(val key: String, val label: String, val iconRes: Int)

    internal fun resolveModelBrand(modelId: String): ModelBrand {
        val s = modelId.trim().lowercase()
        return when {
            s.contains("openai/") || s.startsWith("gpt") || s.contains("/gpt") ||
                s.startsWith("o1") || s.startsWith("o3") || s.startsWith("o4") ||
                s.contains("chatgpt") || s.contains("whisper") ->
                ModelBrand("openai", "OpenAI", R.drawable.ic_model_openai)
            s.contains("anthropic") || s.contains("claude") ->
                ModelBrand("anthropic", "Anthropic", R.drawable.ic_model_anthropic)
            s.contains("google/") || s.contains("gemini") || s.contains("gemma") ->
                ModelBrand("gemini", "Google", R.drawable.ic_model_gemini)
            s.contains("deepseek") ->
                ModelBrand("deepseek", "DeepSeek", R.drawable.ic_model_deepseek)
            s.contains("meta-llama") || s.contains("llama") ->
                ModelBrand("meta", "Meta", R.drawable.ic_model_meta)
            s.contains("qwen") ->
                ModelBrand("qwen", "Qwen", R.drawable.ic_model_qwen)
            s.contains("x-ai/") || s.contains("xai") || s.contains("grok") ->
                ModelBrand("xai", "xAI", R.drawable.ic_model_xai)
            s.contains("mistral") || s.contains("mixtral") || s.contains("codestral") ||
                s.contains("devstral") || s.contains("pixtral") ->
                ModelBrand("mistral", "Mistral", R.drawable.ic_model_mistral)
            s.contains("groq") || s.contains("allam") || s.contains("canopylabs") ->
                ModelBrand("groq", "Groq", R.drawable.ic_model_groq)
            else ->
                ModelBrand("generic", "", R.drawable.ic_model_generic)
        }
    }

    private fun showModelPickerDialog(
        activity: AppCompatActivity,
        models: List<String>,
        onPick: (String) -> Unit
    ) {
        val agy = AgyPalette.resolve(activity)
        val dp = activity.resources.displayMetrics.density
        lateinit var pickerDlg: AlertDialog

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = activity.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (8 * dp).toInt())
            addView(TextView(activity).apply {
                text = activity.getString(R.string.agy_custom_api_pick_model_title, models.size)
                textSize = 14.5f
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
                setOnClickListener { pickerDlg.dismiss() }
            })
        }
        root.addView(header)

        val listCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        fun renderModels(query: String) {
            listCol.removeAllViews()
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) models else models.filter { m ->
                q.split(Regex("\\s+")).all { m.lowercase().contains(it) }
            }
            for (modelId in filtered.take(250)) {
                val brand = resolveModelBrand(modelId)
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = agy.flatMutedTileDrawable(dp, 10f)
                    setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (5 * dp).toInt() }
                    setOnClickListener {
                        ControlCenterMotion.performTickHaptic(it)
                        pickerDlg.dismiss()
                        onPick(modelId)
                    }
                }
                val iconBox = LinearLayout(activity).apply {
                    gravity = Gravity.CENTER
                    background = agy.insetPaneDrawable(dp)
                    layoutParams = LinearLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt()).apply {
                        marginEnd = (10 * dp).toInt()
                    }
                    addView(ImageView(activity).apply {
                        setImageResource(brand.iconRes)
                        imageTintList = ColorStateList.valueOf(agy.foreground)
                        layoutParams = LinearLayout.LayoutParams((16 * dp).toInt(), (16 * dp).toInt())
                    })
                }
                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(TextView(activity).apply {
                        text = modelId
                        textSize = 12f
                        typeface = Typeface.MONOSPACE
                        textDirection = View.TEXT_DIRECTION_LTR
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                        setTextColor(agy.foreground)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    if (brand.label.isNotEmpty()) {
                        addView(TextView(activity).apply {
                            text = brand.label
                            textSize = 10f
                            setTextColor(agy.mutedForeground)
                            maxLines = 1
                        })
                    }
                }
                row.addView(iconBox)
                row.addView(textCol)
                listCol.addView(row)
            }
            if (filtered.isEmpty()) {
                listCol.addView(TextView(activity).apply {
                    text = activity.getString(R.string.agy_cc_fastpick_empty)
                    textSize = 12f
                    setTextColor(agy.mutedForeground)
                    gravity = Gravity.CENTER
                    setPadding(0, (16 * dp).toInt(), 0, (16 * dp).toInt())
                })
            }
        }

        val searchInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_custom_api_pick_model_search)
            setSingleLine(true)
            textSize = 12.5f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = true)
            setPadding((11 * dp).toInt(), (8 * dp).toInt(), (11 * dp).toInt(), (8 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) = renderModels(s?.toString().orEmpty())
            })
        }
        root.addView(searchInput)

        val maxH = (activity.resources.displayMetrics.heightPixels * 0.48f).toInt()
        root.addView(object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(listCol)
        })

        renderModels("")
        AntigravityFontManager.applyToViewTree(root, activity)

        pickerDlg = AntigravityDialogHelper.builder(activity).setView(root).create()
        pickerDlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        pickerDlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        pickerDlg.show()
    }
}
