package com.termux.app

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.toColorInt
import androidx.core.view.isVisible
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Hosts the cached, offline WebView loading animation inside [agy_splash_container],
 * serving bundled assets exclusively via RAM cache + [WebViewAssetLoader] and tearing down
 * the splash WebView + RAM cache immediately once hidden (recreating lazily if needed later).
 */
class SplashWebViewController(
    private val context: Context,
    private val splashContainer: View,
    initialSplashWebView: WebView?
) {
    private val appContext = context.applicationContext
    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(appContext))
        .build()

    private var splashWebView: WebView? = initialSplashWebView
    private var isActive = false
    private var isLoaded = false
    private var isDestroyed = false

    init {
        if (splashContainer.isVisible) {
            preloadAssets(appContext)
            configureWebView(splashWebView)
            onVisibilityChanged(true)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(wv: WebView?) {
        wv ?: return
        wv.setBackgroundColor("#0B0D10".toColorInt())
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_DEFAULT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                offscreenPreRaster = !AntigravityMemoryHelper.isLowRamDevice(appContext)
            }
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
                val assetPath = url.path?.removePrefix("/assets/")
                val mime = mimeTypeForPath(url.path) ?: "application/octet-stream"
                val cachedBytes = assetPath?.let { readCachedAssetBytes(appContext, it) }
                if (cachedBytes != null) {
                    val encoding = if (mime.startsWith("text/")) "utf-8" else null
                    val headers = mapOf(
                        "Cache-Control" to "public, max-age=31536000, immutable"
                    )
                    return WebResourceResponse(
                        mime,
                        encoding,
                        200,
                        "OK",
                        headers,
                        ByteArrayInputStream(cachedBytes)
                    )
                }
                val res = assetLoader.shouldInterceptRequest(url) ?: return emptyResponse()
                mimeTypeForPath(url.path)?.let { res.mimeType = it }
                val headers = HashMap(res.responseHeaders ?: emptyMap())
                headers["Cache-Control"] = "public, max-age=31536000, immutable"
                res.responseHeaders = headers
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

    private fun ensureSplashWebView(): WebView? {
        splashWebView?.let { return it }
        val container = splashContainer as? ViewGroup ?: return null
        val created = runCatching {
            WebView(container.context).apply {
                id = com.termux.R.id.agy_splash_webview
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        }.getOrNull() ?: return null
        container.addView(created, 0)
        configureWebView(created)
        splashWebView = created
        return created
    }

    private fun releaseSplashWebView() {
        val wv = splashWebView ?: return
        splashWebView = null
        runCatching {
            wv.evaluateJavascript("window.__agySplashStop && window.__agySplashStop();", null)
        }
        runCatching {
            wv.stopLoading()
            wv.loadUrl("about:blank")
        }
        runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
        runCatching { wv.destroy() }
    }

    fun onVisibilityChanged(visible: Boolean) {
        if (isDestroyed) return
        if (visible) {
            preloadAssets(appContext)
            val wv = ensureSplashWebView() ?: return
            if (!isActive || !isLoaded) {
                isActive = true
                isLoaded = true
                wv.onResume()
                wv.loadUrl(SPLASH_ASSET_URL)
            }
        } else if (isActive || isLoaded || splashWebView != null) {
            isActive = false
            isLoaded = false
            releaseSplashWebView()
            clearAssetCache()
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
        releaseSplashWebView()
        clearAssetCache()
    }

    companion object {
        const val SPLASH_ASSET_HOST = "appassets.androidplatform.net"
        const val SPLASH_ASSET_URL = "https://$SPLASH_ASSET_HOST/assets/splash/loading.html"

        private val PRELOADED_ASSET_PATHS = listOf(
            "splash/loading.html",
            "splash/gemini.svg",
            "splash/antigravity.svg",
            "fonts/DMSans-latin.woff2",
            "fonts/DMSans-latin-ext.woff2"
        )
        private val assetByteCache = ConcurrentHashMap<String, ByteArray>()

        @JvmStatic
        fun clearAssetCache() {
            assetByteCache.clear()
        }

        @JvmStatic
        fun preloadAssets(context: Context) {
            val am = context.assets ?: return
            for (path in PRELOADED_ASSET_PATHS) {
                if (assetByteCache.containsKey(path)) continue
                runCatching {
                    am.open(path).use { it.readBytes() }
                }.getOrNull()?.let { bytes ->
                    assetByteCache.putIfAbsent(path, bytes)
                }
            }
        }

        private fun readCachedAssetBytes(context: Context, assetPath: String): ByteArray? {
            if (assetPath.contains("..") || assetPath.startsWith("/")) return null
            assetByteCache[assetPath]?.let { return it }
            val loaded = runCatching {
                context.assets.open(assetPath).use { it.readBytes() }
            }.getOrNull() ?: return null
            if (loaded.size <= 512 * 1024) {
                assetByteCache.putIfAbsent(assetPath, loaded)
            }
            return loaded
        }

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
