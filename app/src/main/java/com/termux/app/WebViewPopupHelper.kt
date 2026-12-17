package com.termux.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Message
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.SslErrorHandler
import android.webkit.WebViewDatabase
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.termux.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Handles in-app WebView popup windows (preserving window.opener, JS, DOM storage,
 * POST form submissions, and third-party cookies for OAuth / addon linking such as Linear)
 * and themed JS alert/confirm/prompt dialogs.
 */
object WebViewPopupHelper {

    private val AUTH_ADDON_HOST_SUFFIXES = listOf(
        "linear.app",
        "github.com",
        "slack.com",
        "notion.so",
        "figma.com",
        "vercel.com",
        "gitlab.com",
        "atlassian.com",
        "jira.com",
        "accounts.google.com",
        "apis.google.com"
    )

    @JvmStatic
    fun isInteractiveAuthOrAddonUri(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return false
        if (scheme == "about" || scheme == "javascript") return true
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase(Locale.US) ?: return false
        if (host == "localhost" || host == "127.0.0.1") return true
        if (AUTH_ADDON_HOST_SUFFIXES.any { suffix -> host == suffix || host.endsWith(".$suffix") }) {
            return true
        }
        val path = uri.path?.lowercase(Locale.US).orEmpty()
        return path.contains("oauth") || path.contains("authorize") || path.contains("/login") ||
            path.contains("/auth") || path.contains("callback") || path.contains("/connect")
    }

    @JvmStatic
    fun isAllowedHttpsSubframe(uri: Uri?): Boolean {
        val scheme = uri?.scheme?.lowercase(Locale.US) ?: return false
        return scheme == "https" ||
            scheme == "about" ||
            scheme == "blob" ||
            scheme == "data" ||
            AntigravityFileHelper.isTrustedHubUri(uri.toString())
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun handleCreateWindow(
        activity: Activity,
        mainWebView: WebView,
        isDialog: Boolean,
        resultMsg: Message?,
        onOpenExternal: (Uri) -> Unit
    ): Boolean {
        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        val strokePx = (palette.borderWidthDp.coerceIn(1f, 2f) * dp).roundToInt().coerceAtLeast(1)

        var dialog: Dialog? = null
        var titleTv: TextView? = null
        var btnBrowser: TextView? = null
        var currentUri: Uri? = null
        var destroyed = false

        val popupWebView = WebView(activity).apply {
            setBackgroundColor(palette.surfaceBg)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = true
                useWideViewPort = true
                loadWithOverviewMode = true
                val baseUa = userAgentString ?: ""
                userAgentString = baseUa.replace("; wv)", ")").replace("Version/4.0 ", "")
            }
        }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(popupWebView, true)
        }

        fun cleanup() {
            if (destroyed) return
            destroyed = true
            runCatching { dialog?.dismiss() }
            dialog = null
            runCatching {
                popupWebView.stopLoading()
                (popupWebView.parent as? ViewGroup)?.removeView(popupWebView)
                popupWebView.destroy()
            }
        }

        fun ensureDialogShown() {
            if (destroyed || activity.isFinishing || activity.isDestroyed) return
            if (dialog != null) return

            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * dp
                    setColor(palette.surfaceBg)
                    setStroke(strokePx, palette.borderColor)
                }
            }

            val topBar = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((14 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt(), (10 * dp).toInt())
                setBackgroundColor(palette.cardBg)
            }
            val tvTitle = TextView(activity).apply {
                text = currentUri?.host ?: activity.getString(R.string.antigravity_app_name)
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(palette.textPrimary)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleTv = tvTitle
            topBar.addView(tvTitle)

            val browserBtn = TextView(activity).apply {
                text = activity.getString(R.string.agy_popup_open_in_browser)
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(palette.accentColor)
                setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
                setOnClickListener {
                    currentUri?.let { u ->
                        onOpenExternal(u)
                        cleanup()
                    }
                }
            }
            btnBrowser = browserBtn
            topBar.addView(browserBtn)

            val closeBtn = TextView(activity).apply {
                text = "✕"
                textSize = 15f
                setTextColor(palette.textSecondary)
                setPadding((12 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
                setOnClickListener { cleanup() }
            }
            topBar.addView(closeBtn)

            root.addView(topBar)
            root.addView(
                popupWebView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )

            val d = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen).apply {
                requestWindowFeature(Window.FEATURE_NO_TITLE)
                setContentView(root)
                setOnDismissListener { cleanup() }
            }
            val dm = activity.resources.displayMetrics
            d.window?.apply {
                setLayout((dm.widthPixels * 0.94f).toInt(), (dm.heightPixels * 0.88f).toInt())
                setBackgroundDrawableResource(android.R.color.transparent)
            }
            dialog = d
            d.show()
        }

        popupWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val url = uri.toString()
                currentUri = uri
                titleTv?.text = uri.host ?: url

                if (AntigravityFileHelper.isTrustedHubUri(url)) {
                    mainWebView.loadUrl(url)
                    cleanup()
                    return true
                }
                if (AntigravityFileHelper.isLocalhostUri(url)) {
                    ensureDialogShown()
                    return false
                }
                val scheme = uri.scheme?.lowercase(Locale.US)
                if (scheme != "http" && scheme != "https" && scheme != "about") {
                    cleanup()
                    return true
                }
                val isGet = (request.method ?: "GET").equals("GET", ignoreCase = true)
                if (dialog == null && request.isForMainFrame && !isDialog && isGet && !isInteractiveAuthOrAddonUri(uri)) {
                    onOpenExternal(uri)
                    view?.post { cleanup() }
                    return true
                }
                if (request.isForMainFrame) {
                    ensureDialogShown()
                }
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val parsed = url?.let { runCatching { Uri.parse(it) }.getOrNull() }
                if (parsed != null && parsed.scheme != "about") {
                    currentUri = parsed
                    titleTv?.text = view?.title?.takeIf { it.isNotBlank() } ?: parsed.host ?: url
                }
                if (!destroyed && isDialog && dialog == null) {
                    ensureDialogShown()
                }
                btnBrowser?.isEnabled = currentUri?.scheme in setOf("http", "https")
            }
        }

        popupWebView.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                cleanup()
            }

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean =
                handleJsAlert(activity, message, result)

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean =
                handleJsConfirm(activity, message, result)

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean = handleJsPrompt(activity, message, defaultValue, result)
        }

        if (isDialog) {
            popupWebView.post { ensureDialogShown() }
        }
        transport.webView = popupWebView
        resultMsg.sendToTarget()
        return true
    }

    @JvmStatic
    fun handleJsAlert(activity: Activity, message: String?, result: JsResult?): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result?.cancel()
            return true
        }
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.antigravity_app_name)
            .setMessage(message.orEmpty())
            .setPositiveButton(R.string.agy_btn_ok) { _, _ -> result?.confirm() }
            .setOnCancelListener { result?.cancel() }
        AntigravityDialogHelper.showThemed(b, activity)
        return true
    }

    @JvmStatic
    fun handleJsConfirm(activity: Activity, message: String?, result: JsResult?): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result?.cancel()
            return true
        }
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.antigravity_app_name)
            .setMessage(message.orEmpty())
            .setPositiveButton(R.string.agy_btn_ok) { _, _ -> result?.confirm() }
            .setNegativeButton(R.string.agy_btn_cancel) { _, _ -> result?.cancel() }
            .setOnCancelListener { result?.cancel() }
        AntigravityDialogHelper.showThemed(b, activity)
        return true
    }

    @JvmStatic
    fun handleJsPrompt(
        activity: Activity,
        message: String?,
        defaultValue: String?,
        result: JsPromptResult?
    ): Boolean {
        if (activity.isFinishing || activity.isDestroyed) {
            result?.cancel()
            return true
        }
        val p = AntigravityDialogHelper.resolvePalette(activity)
        val input = EditText(activity).apply {
            setText(defaultValue.orEmpty())
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.antigravity_app_name)
            .setMessage(message.orEmpty())
            .setView(input)
            .setPositiveButton(R.string.agy_btn_ok) { _, _ -> result?.confirm(input.text?.toString().orEmpty()) }
            .setNegativeButton(R.string.agy_btn_cancel) { _, _ -> result?.cancel() }
            .setOnCancelListener { result?.cancel() }
        AntigravityDialogHelper.showThemed(b, activity)
        return true
    }

    @JvmStatic
    fun handleHttpAuthRequest(
        activity: Activity,
        handler: HttpAuthHandler?,
        host: String?,
        realm: String?
    ) {
        if (handler == null) return
        if (activity.isFinishing || activity.isDestroyed) {
            handler.cancel()
            return
        }
        val safeHost = host.orEmpty()
        val safeRealm = realm.orEmpty()
        if (handler.useHttpAuthUsernamePassword() && safeHost.isNotBlank()) {
            @Suppress("DEPRECATION")
            val saved = runCatching {
                WebViewDatabase.getInstance(activity).getHttpAuthUsernamePassword(safeHost, safeRealm)
            }.getOrNull()
            if (saved != null && saved.size >= 2 && (!saved[0].isNullOrEmpty() || !saved[1].isNullOrEmpty())) {
                handler.proceed(saved[0].orEmpty(), saved[1].orEmpty())
                return
            }
        }
        val p = AntigravityDialogHelper.resolvePalette(activity)
        val dp = activity.resources.displayMetrics.density
        val padH = (20 * dp).toInt()
        val padV = (8 * dp).toInt()

        val userInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_http_auth_username_hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
        }
        val passInput = EditText(activity).apply {
            hint = activity.getString(R.string.agy_http_auth_password_hint)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(p.textPrimary)
            setHintTextColor(p.textSecondary)
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, 0)
            addView(userInput)
            addView(passInput)
        }
        var handled = false
        val msg = if (safeRealm.isNotBlank()) "$safeHost ($safeRealm)" else safeHost
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_http_auth_title)
            .setMessage(activity.getString(R.string.agy_http_auth_msg, msg))
            .setView(container)
            .setPositiveButton(R.string.agy_btn_connect) { _, _ ->
                if (handled) return@setPositiveButton
                handled = true
                val u = userInput.text?.toString().orEmpty()
                val pw = passInput.text?.toString().orEmpty()
                if (safeHost.isNotBlank()) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        WebViewDatabase.getInstance(activity).setHttpAuthUsernamePassword(safeHost, safeRealm, u, pw)
                    }
                }
                handler.proceed(u, pw)
            }
            .setNegativeButton(R.string.agy_btn_cancel) { _, _ ->
                if (!handled) {
                    handled = true
                    handler.cancel()
                }
            }
            .setOnCancelListener {
                if (!handled) {
                    handled = true
                    handler.cancel()
                }
            }
        AntigravityDialogHelper.showThemed(b, activity)
    }

    @JvmStatic
    fun handleCustomHubSslError(
        activity: Activity,
        handler: SslErrorHandler?,
        error: SslError?,
        isCustomNonGoogleHub: Boolean,
        sessionApprovedSslKeys: MutableSet<String>
    ) {
        if (handler == null) return
        val errUrl = error?.url
        if (!isCustomNonGoogleHub ||
            errUrl.isNullOrBlank() ||
            AntigravityEngine.isRemoteControlUrl(errUrl) ||
            AntigravityEngine.isGoogleAuthWebViewUrl(errUrl) ||
            !AntigravityFileHelper.isTrustedHubUri(errUrl) ||
            activity.isFinishing ||
            activity.isDestroyed
        ) {
            handler.cancel()
            return
        }
        val origin = AntigravityEngine.extractOrigin(errUrl) ?: errUrl
        val approvalKey = "$origin#${error.primaryError}"
        if (sessionApprovedSslKeys.contains(approvalKey)) {
            handler.proceed()
            return
        }
        var handled = false
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_ssl_warning_title)
            .setMessage(activity.getString(R.string.agy_ssl_warning_msg, origin))
            .setPositiveButton(R.string.agy_btn_proceed_anyway) { _, _ ->
                if (handled) return@setPositiveButton
                handled = true
                sessionApprovedSslKeys.add(approvalKey)
                handler.proceed()
            }
            .setNegativeButton(R.string.agy_btn_cancel) { _, _ ->
                if (!handled) {
                    handled = true
                    handler.cancel()
                }
            }
            .setOnCancelListener {
                if (!handled) {
                    handled = true
                    handler.cancel()
                }
            }
        AntigravityDialogHelper.showThemed(b, activity)
    }
}
