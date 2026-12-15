package com.termux.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream

/**
 * Hosts the offline WebView loading animation inside [agy_splash_container],
 * serving bundled assets exclusively via [WebViewAssetLoader] and stopping
 * rendering/audio immediately when the splash overlay is hidden.
 */
class SplashWebViewController(
    context: Context,
    private val splashContainer: View,
    private val splashWebView: WebView?
) {
    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
        .build()

    private var isActive = false
    private var isLoaded = false
    private var isDestroyed = false

    init {
        configureWebView()
        val initiallyVisible = splashContainer.visibility == View.VISIBLE
        if (initiallyVisible) {
            onVisibilityChanged(true)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val wv = splashWebView ?: return
        wv.setBackgroundColor(Color.parseColor("#0B0D10"))
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture = false
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url ?: return emptyResponse()
                if (!isAllowedAssetUri(url)) {
                    return emptyResponse()
                }
                val res = assetLoader.shouldInterceptRequest(url) ?: return emptyResponse()
                val mime = mimeTypeForPath(url.path)
                if (mime != null) {
                    res.mimeType = mime
                }
                return res
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                return request?.url?.let { !isAllowedAssetUri(it) } ?: true
            }
        }
    }

    fun onVisibilityChanged(visible: Boolean) {
        if (isDestroyed) return
        val wv = splashWebView ?: return
        if (visible) {
            if (!isActive || !isLoaded) {
                isActive = true
                isLoaded = true
                wv.onResume()
                wv.loadUrl(SPLASH_ASSET_URL)
            }
        } else if (isActive || isLoaded) {
            isActive = false
            isLoaded = false
            runCatching {
                wv.evaluateJavascript("window.__agySplashStop && window.__agySplashStop();", null)
                wv.loadUrl("about:blank")
                wv.onPause()
            }
        }
    }

    fun onHostResume() {
        if (isDestroyed || !isActive) return
        runCatching { splashWebView?.onResume() }
    }

    fun onHostPause() {
        if (isDestroyed || !isActive) return
        runCatching { splashWebView?.onPause() }
    }

    fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        isActive = false
        isLoaded = false
        val wv = splashWebView ?: return
        runCatching {
            wv.evaluateJavascript("window.__agySplashStop && window.__agySplashStop();", null)
            wv.stopLoading()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
    }

    companion object {
        const val SPLASH_ASSET_HOST = "appassets.androidplatform.net"
        const val SPLASH_ASSET_URL = "https://$SPLASH_ASSET_HOST/assets/splash/loading.html"

        @JvmStatic
        fun isAllowedAssetUri(uri: Uri?): Boolean {
            if (uri == null) return false
            return uri.scheme == "https" &&
                uri.host == SPLASH_ASSET_HOST &&
                uri.path?.startsWith("/assets/") == true
        }

        @JvmStatic
        fun mimeTypeForPath(path: String?): String? {
            val lower = path?.lowercase() ?: return null
            return when {
                lower.endsWith(".html") -> "text/html"
                lower.endsWith(".svg") -> "image/svg+xml"
                lower.endsWith(".woff2") -> "font/woff2"
                lower.endsWith(".css") -> "text/css"
                lower.endsWith(".js") -> "application/javascript"
                else -> null
            }
        }

        private fun emptyResponse(): WebResourceResponse =
            WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
    }
}
