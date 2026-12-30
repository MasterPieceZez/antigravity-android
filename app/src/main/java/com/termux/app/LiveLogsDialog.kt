package com.termux.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.termux.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Monochrome Tabbed Live Log Viewer (Hub | Xray | Install) with search filtering,
 * error/warning line highlighting, optional 2s live auto-refresh, jump-to-bottom,
 * and redacted copy/share.
 */
object LiveLogsDialog {

    private enum class LogTab { HUB, XRAY, INSTALL }

    fun show(
        activity: AppCompatActivity,
        initialTab: Int = 0,
        onCopyText: (label: String, text: String) -> Unit
    ): AlertDialog {
        val agy = AgyPalette.resolve(activity)
        val dp = activity.resources.displayMetrics.density
        lateinit var dlg: AlertDialog

        var activeTab = when (initialTab) {
            1 -> LogTab.XRAY
            2 -> LogTab.INSTALL
            else -> LogTab.HUB
        }
        var searchQuery = ""
        var liveRefresh = false
        var latestRawText = ""
        var liveJob: Job? = null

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

        // Header
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((2 * dp).toInt(), 0, 0, (8 * dp).toInt())
            addView(TextView(activity).apply {
                text = activity.getString(R.string.agy_dialog_logs_title)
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

        // Tabs pill bar: Hub | Xray | Install
        val tabBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = agy.insetShellDrawable(dp)
            setPadding((3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
        }
        val tabDefs = listOf(
            LogTab.HUB to activity.getString(R.string.agy_logs_tab_hub),
            LogTab.XRAY to activity.getString(R.string.agy_logs_tab_xray),
            LogTab.INSTALL to activity.getString(R.string.agy_logs_tab_install)
        )
        val tabViews = LinkedHashMap<LogTab, TextView>()

        // Search + Live toggle + Jump to bottom row
        val controlsRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (8 * dp).toInt() }
        }

        val logTextView = TextView(activity).apply {
            typeface = AntigravityFontManager.resolveTerminalTypeface(activity)
            textSize = 11f
            setTextColor(agy.foreground)
            setBackgroundColor(agy.syntaxBg)
            setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            setTextIsSelectable(true)
            textDirection = View.TEXT_DIRECTION_LTR
        }
        val maxH = (activity.resources.displayMetrics.heightPixels * 0.44f).toInt()
        val scroll = object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
            }
        }.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 11f * dp
                setColor(agy.syntaxBg)
            }
            addView(logTextView)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * dp).toInt() }
        }

        fun highlightAndFilter(raw: String, query: String): CharSequence {
            val lines = raw.lines().let { list ->
                if (query.isBlank()) list else list.filter { it.contains(query, ignoreCase = true) }
            }
            if (lines.isEmpty()) {
                return if (query.isBlank()) "(empty)" else "(no matching lines)"
            }
            val ssb = SpannableStringBuilder()
            for ((idx, line) in lines.withIndex()) {
                val start = ssb.length
                ssb.append(line)
                val end = ssb.length
                val lower = line.lowercase()
                val color = when {
                    lower.contains("error") || lower.contains("fatal") || lower.contains("fail") || lower.contains("exception") -> agy.error
                    lower.contains("warn") || lower.contains("timeout") -> agy.warning
                    else -> null
                }
                if (color != null) {
                    ssb.setSpan(ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (idx < lines.lastIndex) ssb.append('\n')
            }
            return ssb
        }

        fun styleTabs() {
            for ((tab, tv) in tabViews) {
                val sel = tab == activeTab
                tv.setTextColor(if (sel) agy.primaryForeground else agy.secondaryForeground)
                tv.setTypeface(Typeface.DEFAULT, if (sel) Typeface.BOLD else Typeface.NORMAL)
                tv.background = if (sel) {
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 11f * dp
                        setColor(agy.primary)
                    }
                } else null
            }
        }

        fun reloadTab(scrollToBottom: Boolean = false) {
            styleTabs()
            activity.lifecycleScope.launch {
                val raw = withContext(Dispatchers.IO) {
                    when (activeTab) {
                        LogTab.HUB -> {
                            val cur = AntigravityEngine.readLogTail(32 * 1024).trim()
                            if (cur.isNotEmpty()) cur
                            else {
                                val prev = File("${AntigravityEngine.AGY_LOG}.prev")
                                if (prev.isFile && prev.length() > 0L) {
                                    "=== previous agy.log ===\n" + prev.readText().lines().takeLast(120).joinToString("\n")
                                } else {
                                    "(no hub log yet — listening=${AntigravityEngine.isPortOpen(AntigravityEngine.HUB_PORT, 150)}, agyInstalled=${AntigravityEngine.isAgyInstalled()})"
                                }
                            }
                        }
                        LogTab.XRAY -> {
                            AntigravityLogRedactor.redact(AntigravityProxyManager.readXrayLogTail(32 * 1024)).trim()
                                .ifEmpty { "(no xray.log yet — proxy running=${AntigravityProxyManager.isRunning()})" }
                        }
                        LogTab.INSTALL -> {
                            AntigravityEngine.readInstallLogTail(32 * 1024).trim()
                                .ifEmpty { "(no install.log yet)" }
                        }
                    }
                }
                if (activity.isFinishing || activity.isDestroyed) return@launch
                latestRawText = raw
                logTextView.text = highlightAndFilter(raw, searchQuery)
                if (scrollToBottom) {
                    scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
        }

        for ((tab, label) in tabDefs) {
            val tv = TextView(activity).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding((8 * dp).toInt(), (7 * dp).toInt(), (8 * dp).toInt(), (7 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    ControlCenterMotion.performTickHaptic(it)
                    activeTab = tab
                    reloadTab(scrollToBottom = true)
                }
            }
            tabViews[tab] = tv
            tabBar.addView(tv)
        }
        root.addView(tabBar)

        val searchInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_logs_search_hint)
            setSingleLine(true)
            textSize = 12f
            setTextColor(agy.foreground)
            setHintTextColor(agy.mutedForeground)
            background = agy.fastPickDrawable(dp, focused = false)
            setPadding((10 * dp).toInt(), (7 * dp).toInt(), (10 * dp).toInt(), (7 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * dp).toInt()
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString()?.trim().orEmpty()
                    logTextView.text = highlightAndFilter(latestRawText, searchQuery)
                }
            })
        }
        val btnLive = TextView(activity).apply {
            text = activity.getString(R.string.agy_logs_btn_live)
            textSize = 11f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.secondaryForeground)
            background = agy.secondaryButtonDrawable(dp, 9f)
            setPadding((9 * dp).toInt(), (7 * dp).toInt(), (9 * dp).toInt(), (7 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (5 * dp).toInt() }
            setOnClickListener {
                ControlCenterMotion.performTickHaptic(it)
                liveRefresh = !liveRefresh
                background = if (liveRefresh) agy.primaryButtonDrawable(dp, 9f) else agy.secondaryButtonDrawable(dp, 9f)
                setTextColor(if (liveRefresh) agy.primaryForeground else agy.secondaryForeground)
                liveJob?.cancel()
                if (liveRefresh) {
                    liveJob = activity.lifecycleScope.launch {
                        while (isActive) {
                            reloadTab(scrollToBottom = true)
                            delay(2_000L)
                        }
                    }
                }
            }
        }
        val btnBottom = TextView(activity).apply {
            text = "↓"
            textSize = 13f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.foreground)
            background = agy.secondaryButtonDrawable(dp, 9f)
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            setOnClickListener { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }
        }
        controlsRow.addView(searchInput)
        controlsRow.addView(btnLive)
        controlsRow.addView(btnBottom)
        root.addView(controlsRow)
        root.addView(scroll)

        // Bottom actions: Copy Redacted | Share Redacted
        val actionRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_copy_redacted)
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.primaryForeground)
            gravity = Gravity.CENTER
            background = agy.primaryButtonDrawable(dp, 10f)
            setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (6 * dp).toInt()
            }
            setOnClickListener {
                val redacted = AntigravityLogRedactor.redact(latestRawText)
                onCopyText("Antigravity Logs (Redacted)", redacted)
                Toast.makeText(activity, activity.getString(R.string.agy_toast_logs_redacted_copied), Toast.LENGTH_SHORT).show()
            }
        })
        actionRow.addView(TextView(activity).apply {
            text = activity.getString(R.string.agy_btn_share_redacted)
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(agy.secondaryForeground)
            gravity = Gravity.CENTER
            background = agy.secondaryButtonDrawable(dp, 10f)
            setPadding((10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val redacted = AntigravityLogRedactor.redact(latestRawText)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Antigravity Logs (Redacted)")
                    putExtra(Intent.EXTRA_TEXT, redacted)
                }
                runCatching {
                    activity.startActivity(Intent.createChooser(shareIntent, activity.getString(R.string.agy_btn_share_redacted)))
                }
            }
        })
        root.addView(actionRow)

        AntigravityFontManager.applyToViewTree(root, activity)

        dlg = AntigravityDialogHelper.builder(activity).setView(root).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setWindowAnimations(R.style.AgyDialogAnimation)
        dlg.setOnDismissListener { liveJob?.cancel() }
        dlg.show()
        reloadTab(scrollToBottom = true)
        return dlg
    }
}
