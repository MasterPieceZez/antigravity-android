package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.termux.R
import kotlin.math.roundToInt

/**
 * Searchable FastPick monochrome Command Palette (long-press pill / Ctrl+K)
 * for instant 1-tap access to Proxy, Accounts, Endpoints, Terminal, Files, Fonts,
 * Prompt Snippets, Live Logs, and Hub controls.
 */
object CommandPaletteDialog {

    data class PaletteItem(
        val title: String,
        val subtitle: String,
        val badge: String = "",
        val keywords: String = "",
        val onRun: () -> Unit
    )

    interface Callbacks {
        fun onOpenControlCenter()
        fun onToggleTerminal()
        fun onOpenFileBrowser()
        fun onOpenFontStudio()
        fun onOpenCustomApi()
        fun onOpenLiveLogs()
        fun onOpenEndpointSwitcher()
        fun onToggleProxy()
        fun onSwitchProxyNode()
        fun onSwitchAccount()
        fun onInsertPromptSnippet(promptText: String)
        fun onReloadWebView()
        fun onRestartHub()
        fun onLockNow()
    }

    fun show(context: Context, callbacks: Callbacks): AlertDialog {
        val agy = AgyPalette.resolve(context)
        val dp = context.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        val proxyRunning = AntigravityProxyManager.isRunning()
        val activeNode = AntigravityProxyManager.getActiveProfile(context)
        val items = mutableListOf<PaletteItem>()

        items.add(PaletteItem(
            title = context.getString(R.string.agy_palette_toggle_proxy),
            subtitle = if (proxyRunning) "Running · ${activeNode?.name ?: "Xray"}" else "Stopped · Tap to start",
            badge = if (proxyRunning) "ON" else "OFF",
            keywords = "vpn xray v2ray proxy toggle start stop",
            onRun = { callbacks.onToggleProxy() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_palette_switch_proxy),
            subtitle = activeNode?.name ?: "Choose saved V2Ray node",
            badge = "V2RAY",
            keywords = "proxy node switch vless vmess trojan ss server",
            onRun = { callbacks.onSwitchProxyNode() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_palette_switch_endpoint),
            subtitle = AntigravityEngine.getCustomHubUrl(context)?.let { AntigravityEngine.extractOrigin(it) } ?: "localhost:${AntigravityEngine.HUB_PORT}",
            badge = "HUB",
            keywords = "remote hub local endpoint vps pc switch",
            onRun = { callbacks.onOpenEndpointSwitcher() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_palette_switch_account),
            subtitle = context.getString(R.string.agy_palette_switch_account_sub),
            badge = "ACCT",
            keywords = "google account switch quota login",
            onRun = { callbacks.onSwitchAccount() }
        ))
        val customApiActive = AntigravityCustomApiStore.isActiveAndConfigured(context)
        val customApiProfile = if (customApiActive) AntigravityCustomApiStore.getActiveProfile(context) else null
        items.add(PaletteItem(
            title = context.getString(R.string.agy_palette_custom_api),
            subtitle = if (customApiProfile != null) {
                "${customApiProfile.name} · ${customApiProfile.modelId}"
            } else {
                context.getString(R.string.agy_palette_custom_api_sub)
            },
            badge = if (customApiActive) "API ON" else "BYOK",
            keywords = "custom api byok openai openrouter 9router opencode ollama anthropic gemini key model no google",
            onRun = { callbacks.onOpenCustomApi() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_palette_prompt_snippets),
            subtitle = context.getString(R.string.agy_palette_prompt_snippets_sub),
            badge = "PROMPT",
            keywords = "prompt snippet template insert chat",
            onRun = { showPromptSnippetsDialog(context, callbacks::onInsertPromptSnippet) }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_font_studio_title),
            subtitle = "${AntigravityFontManager.getUiFont(context).displayName} · ${AntigravityFontManager.getCodeFont(context).displayName}",
            badge = "FONT",
            keywords = "font typography style size rtl persian vazirmatn jakarta mono",
            onRun = { callbacks.onOpenFontStudio() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_files_browser_title),
            subtitle = "~/ · AntigravityInbox · Downloads",
            badge = "FILES",
            keywords = "files workspace browse folder inbox",
            onRun = { callbacks.onOpenFileBrowser() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_btn_builtin_terminal),
            subtitle = context.getString(R.string.agy_palette_terminal_sub),
            badge = "TERM",
            keywords = "terminal bash shell console snippets",
            onRun = { callbacks.onToggleTerminal() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_dialog_logs_title),
            subtitle = "Hub · Xray · Install live logs",
            badge = "LOGS",
            keywords = "logs debug xray hub install error",
            onRun = { callbacks.onOpenLiveLogs() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_btn_reload_ui),
            subtitle = context.getString(R.string.agy_palette_reload_sub),
            badge = "UI",
            keywords = "reload refresh webview",
            onRun = { callbacks.onReloadWebView() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_btn_restart_hub),
            subtitle = context.getString(R.string.agy_palette_restart_sub),
            badge = "HUB",
            keywords = "restart hub engine",
            onRun = { callbacks.onRestartHub() }
        ))
        items.add(PaletteItem(
            title = context.getString(R.string.agy_control_center_title),
            subtitle = context.getString(R.string.agy_palette_controls_sub),
            badge = "ALL",
            keywords = "control center settings sheet",
            onRun = { callbacks.onOpenControlCenter() }
        ))
        if (AntigravityLockStore.isLockEnabled(context)) {
            items.add(PaletteItem(
                title = context.getString(R.string.agy_lock_btn_lock_now),
                subtitle = context.getString(R.string.agy_palette_lock_sub),
                badge = "LOCK",
                keywords = "lock pin biometric security",
                onRun = { callbacks.onLockNow() }
            ))
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = context.resources.configuration.layoutDirection
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f * dp
                setColor(agy.card)
                setStroke((1f * dp).roundToInt().coerceAtLeast(1), agy.cardBorder)
            }
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
        }

        // Top search bar + close
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
        }
        val listCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun render(query: String) {
            listCol.removeAllViews()
            val q = query.trim().lowercase()
            val filtered = if (q.isEmpty()) items else items.filter { item ->
                val hay = "${item.title} ${item.subtitle} ${item.badge} ${item.keywords}".lowercase()
                q.split(Regex("\\s+")).all { hay.contains(it) }
            }
            if (filtered.isEmpty()) {
                listCol.addView(TextView(context).apply {
                    text = context.getString(R.string.agy_cc_fastpick_empty)
                    textSize = 12.5f
                    setTextColor(agy.mutedForeground)
                    gravity = Gravity.CENTER
                    setPadding(0, (20 * dp).toInt(), 0, (20 * dp).toInt())
                })
                return
            }
            for (item in filtered) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = agy.flatMutedTileDrawable(dp, 10f)
                    setPadding((11 * dp).toInt(), (9 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (4 * dp).toInt() }
                    setOnClickListener {
                        ControlCenterMotion.performTickHaptic(it)
                        dlg.dismiss()
                        item.onRun()
                    }
                }
                val textCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                textCol.addView(TextView(context).apply {
                    text = item.title
                    textSize = 13f
                    setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                    setTextColor(agy.foreground)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                textCol.addView(TextView(context).apply {
                    text = item.subtitle
                    textSize = 11f
                    setTextColor(agy.mutedForeground)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                row.addView(textCol)
                if (item.badge.isNotEmpty()) {
                    row.addView(TextView(context).apply {
                        text = item.badge
                        textSize = 10f
                        typeface = Typeface.MONOSPACE
                        setTextColor(agy.secondaryForeground)
                        background = agy.statusPillDrawable(dp, agy.secondaryForeground, neutral = true)
                        setPadding((7 * dp).toInt(), (2 * dp).toInt(), (7 * dp).toInt(), (2 * dp).toInt())
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { marginStart = (8 * dp).toInt() }
                    })
                }
                listCol.addView(row)
            }
        }

        val input = EditText(context).apply {
            hint = context.getString(R.string.agy_palette_search_hint)
            setSingleLine(true)
            textSize = 13f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = true)
            setPadding((12 * dp).toInt(), (9 * dp).toInt(), (12 * dp).toInt(), (9 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * dp).toInt()
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) = render(s?.toString().orEmpty())
            })
        }
        topRow.addView(input)
        topRow.addView(ImageButton(context).apply {
            setImageResource(R.drawable.ic_agy_close)
            imageTintList = ColorStateList.valueOf(agy.secondaryForeground)
            background = agy.dockTileRippleDrawable(dp)
            val p = (6 * dp).toInt()
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams((32 * dp).toInt(), (32 * dp).toInt())
            setOnClickListener { dlg.dismiss() }
        })
        root.addView(topRow)

        val maxH = (context.resources.displayMetrics.heightPixels * 0.50f).toInt()
        root.addView(object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(listCol)
        })

        render("")
        AntigravityFontManager.applyToViewTree(root, context)

        dlg = AntigravityDialogHelper.builder(context).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.show()
        return dlg
    }

    fun showPromptSnippetsDialog(context: Context, onInsert: (String) -> Unit) {
        val snippets = SnippetStore.listPromptSnippets(context)
        val labels = (snippets.map { it.title } + context.getString(R.string.agy_snippet_add_new)).toTypedArray()
        AntigravityDialogHelper.showChoiceDialog(
            context = context,
            title = context.getString(R.string.agy_palette_prompt_snippets),
            items = labels
        ) { idx ->
            if (idx < snippets.size) {
                onInsert(snippets[idx].body)
            } else {
                AntigravityDialogHelper.showInputDialog(
                    context = context,
                    title = context.getString(R.string.agy_snippet_add_prompt_title),
                    hint = context.getString(R.string.agy_snippet_add_prompt_hint),
                    multiLine = true
                ) { raw ->
                    val body = raw.trim()
                    if (body.isNotEmpty()) {
                        val title = body.lineSequence().first().take(36)
                        SnippetStore.addPromptSnippet(context, title, body)
                        onInsert(body)
                    }
                }
            }
        }
    }
}
