package com.termux.app

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap

/**
 * JavaScript snippets injected into the trusted Antigravity Hub WebView
 * for agent-completion notifications, quota exhaustion detection, blob/data downloads,
 * and Smart BiDi/RTL + optional Persian UI chrome support.
 *
 * Prefers WebViewCompat's origin-scoped WebMessageListener (`window.AntigravityBridge`)
 * and falls back to `window.AntigravityAndroid` only on legacy WebView implementations.
 */
object AntigravityJsBridge {

    const val PREFS_NAME = "antigravity_prefs"
    const val KEY_BIDI_RTL_ENABLED = "bidi_rtl_enabled"
    const val KEY_PERSIAN_UI_ENABLED = "persian_ui_enabled"
    const val DEFAULT_BIDI_RTL_ENABLED = true
    const val DEFAULT_PERSIAN_UI_ENABLED = false
    const val VAZIRMATN_ASSET_URL = "https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2"
    const val FA_DICT_ASSET_URL = "https://appassets.androidplatform.net/assets/i18n/fa.json"

    private val cachedDicts = ConcurrentHashMap<String, String>()

    fun hubDictAssetUrl(langTag: String): String {
        val norm = AntigravityLocaleHelper.normalizeTag(langTag)
        if (norm.isBlank() || norm == AntigravityLocaleHelper.LOCALE_EN) return ""
        return "https://appassets.androidplatform.net/assets/i18n/$norm.json"
    }

    fun loadJsWarmupReady(): Boolean = AGENT_BRIDGE_JS.isNotEmpty() && PERSIAN_BIDI_TEMPLATE.isNotEmpty()

    @JvmStatic
    fun warmup(context: Context) {
        loadJsWarmupReady()
        val lang = AntigravityLocaleHelper.resolveEffectiveLanguage(context)
        if (lang != AntigravityLocaleHelper.LOCALE_EN) {
            preloadHubDict(context, lang)
        }
    }

    fun preloadHubDict(context: Context, langTag: String): String? {
        val norm = AntigravityLocaleHelper.normalizeTag(langTag)
        if (norm.isBlank() || norm == AntigravityLocaleHelper.LOCALE_EN) return null
        cachedDicts[norm]?.let { return it }
        return runCatching {
            context.assets.open("i18n/$norm.json").bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
        }.getOrNull()?.takeIf { it.startsWith("{") && it.endsWith("}") }?.also {
            cachedDicts[norm] = it
        }
    }

    fun preloadPersianDict(context: Context): String? =
        preloadHubDict(context, AntigravityLocaleHelper.LOCALE_FA)

    fun isBidiRtlEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_BIDI_RTL_ENABLED, DEFAULT_BIDI_RTL_ENABLED)

    fun isBidiRtlEnabled(context: Context): Boolean =
        isBidiRtlEnabled(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    fun setBidiRtlEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_BIDI_RTL_ENABLED, enabled).apply()
    }

    fun isPersianUiEnabled(prefs: SharedPreferences): Boolean =
        prefs.getBoolean(KEY_PERSIAN_UI_ENABLED, DEFAULT_PERSIAN_UI_ENABLED)

    fun isPersianUiEnabled(context: Context): Boolean =
        isPersianUiEnabled(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))

    fun setPersianUiEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PERSIAN_UI_ENABLED, enabled).apply()
    }

    private fun loadJsResource(path: String): String {
        val stream = AntigravityJsBridge::class.java.classLoader?.getResourceAsStream(path)
            ?: throw IllegalStateException("Missing JS resource: $path")
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    val AGENT_BRIDGE_JS: String by lazy {
        loadJsResource("agy_js/agent_bridge.js")
    }

    private val PERSIAN_BIDI_TEMPLATE: String by lazy {
        loadJsResource("agy_js/persian_bidi.js")
    }

    private fun quoteJsString(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '<' -> append("\\u003C")
                '>' -> append("\\u003E")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> append(ch)
            }
        }
        append('"')
    }

    fun buildBlobDownloadJs(url: String, guessedName: String): String {
        val qUrl = quoteJsString(url)
        val qName = quoteJsString(guessedName)
        return """
            (function() {
                function reportDownloadError(msg) {
                    var errText = String(msg || 'Blob download failed');
                    if (window.AntigravityBridge && typeof window.AntigravityBridge.postMessage === 'function') {
                        window.AntigravityBridge.postMessage(JSON.stringify({
                            action: 'download_error',
                            message: errText
                        }));
                    } else if (window.AntigravityAndroid && typeof window.AntigravityAndroid.notifyDownloadError === 'function') {
                        window.AntigravityAndroid.notifyDownloadError(errText);
                    }
                }
                var meta = (window.__agyGetBlobMeta && window.__agyGetBlobMeta($qUrl)) || {};
                var resolvedName = (meta.filename && String(meta.filename).trim()) ? String(meta.filename).trim() : $qName;
                fetch($qUrl).then(function(r){
                    if (!r || !r.ok) {
                        throw new Error('HTTP ' + (r ? r.status : 'unknown'));
                    }
                    return r.blob();
                }).then(function(b){
                    if (b.size > 25 * 1024 * 1024) {
                        if (window.AntigravityBridge && typeof window.AntigravityBridge.postMessage === 'function') {
                            window.AntigravityBridge.postMessage(JSON.stringify({ action: 'download_too_large' }));
                        } else if (window.AntigravityAndroid) {
                            window.AntigravityAndroid.notifyDownloadTooLarge();
                        }
                        return;
                    }
                    var resolvedMime = (b && b.type) ? String(b.type) : (meta.mimeType ? String(meta.mimeType) : '');
                    var fr = new FileReader();
                    fr.onerror = function() {
                        reportDownloadError((fr.error && fr.error.message) || 'Failed to read blob');
                    };
                    fr.onloadend = function() {
                        if (!fr.result) return;
                        if (window.AntigravityBridge && typeof window.AntigravityBridge.postMessage === 'function') {
                            window.AntigravityBridge.postMessage(JSON.stringify({
                                action: 'save_base64',
                                filename: resolvedName,
                                mimeType: resolvedMime,
                                data: String(fr.result)
                            }));
                        } else if (window.AntigravityAndroid) {
                            window.AntigravityAndroid.saveDownloadedBase64(resolvedName, String(fr.result), resolvedMime);
                        }
                    };
                    fr.readAsDataURL(b);
                }).catch(function(err){
                    reportDownloadError((err && err.message) || err || 'Blob download failed');
                });
            })();
        """.trimIndent()
    }

    fun buildPasteImageJs(fileName: String, mimeType: String, base64Data: String): String {
        val qName = quoteJsString(fileName)
        val qMime = quoteJsString(mimeType)
        val qB64 = quoteJsString(base64Data)
        return """
            (function() {
                try {
                    var b64 = $qB64;
                    var bin = atob(b64);
                    var len = bin.length;
                    var bytes = new Uint8Array(len);
                    for (var i = 0; i < len; i++) {
                        bytes[i] = bin.charCodeAt(i);
                    }
                    var mime = $qMime || 'image/png';
                    var file = new File([bytes], $qName, { type: mime, lastModified: Date.now() });
                    var dt = new DataTransfer();
                    dt.items.add(file);
                    var active = document.activeElement;
                    var target = null;
                    if (active && (active.tagName === 'TEXTAREA' || active.tagName === 'INPUT' || active.isContentEditable)) {
                        target = active.closest ? (active.closest('[contenteditable="true"]') || active) : active;
                    }
                    if (!target) {
                        target = document.querySelector('[contenteditable="true"][role="textbox"], textarea[placeholder], [contenteditable="true"], textarea');
                    }
                    if (!target) return;
                    try { target.focus(); } catch (e) {}
                    var evt = new ClipboardEvent('paste', {
                        clipboardData: dt,
                        bubbles: true,
                        cancelable: true
                    });
                    if (!evt.clipboardData || !evt.clipboardData.files || evt.clipboardData.files.length === 0) {
                        try {
                            Object.defineProperty(evt, 'clipboardData', { value: dt });
                        } catch (e) {}
                    }
                    target.dispatchEvent(evt);
                } catch (e) {}
            })();
        """.trimIndent()
    }

    /**
     * Injects text cleanly into the Hub WebView's active prompt composer (React textarea or
     * contenteditable editor) without clobbering any existing draft.
     */
    fun buildInsertTextToComposerJs(text: String): String {
        val qText = quoteJsString(text)
        return """
            (function() {
                try {
                    var toInsert = $qText;
                    if (!toInsert) return false;
                    var active = document.activeElement;
                    var target = null;
                    if (active && (active.tagName === 'TEXTAREA' || active.isContentEditable)) {
                        target = active;
                    }
                    if (!target) {
                        target = document.querySelector('[contenteditable="true"][role="textbox"], textarea[placeholder], [contenteditable="true"], textarea');
                    }
                    if (!target) return false;
                    target.focus();
                    if (target.tagName === 'TEXTAREA' || target.tagName === 'INPUT') {
                        var cur = String(target.value || '');
                        var sep = (cur.length > 0 && !/\s$/.test(cur)) ? '\n' : '';
                        var next = cur + sep + toInsert;
                        var setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value');
                        if (setter && setter.set) {
                            setter.set.call(target, next);
                        } else {
                            target.value = next;
                        }
                        target.dispatchEvent(new Event('input', { bubbles: true }));
                        target.dispatchEvent(new Event('change', { bubbles: true }));
                        return true;
                    }
                    if (target.isContentEditable) {
                        var existing = String(target.textContent || '');
                        var prefix = (existing.trim().length > 0 && !/\s$/.test(existing)) ? '\n' : '';
                        if (document.execCommand && document.execCommand('insertText', false, prefix + toInsert)) {
                            return true;
                        }
                        target.textContent = existing + prefix + toInsert;
                        target.dispatchEvent(new Event('input', { bubbles: true }));
                        return true;
                    }
                } catch (e) {}
                return false;
            })();
        """.trimIndent()
    }

    /**
     * Builds the idempotent, zero-flash JavaScript for Smart BiDi/RTL layout,
     * offline Vazirmatn font loading, and React-safe Persian UI chrome translation.
     */
    fun buildHubI18nJs(context: Context, enableBidi: Boolean, langTag: String): String {
        val norm = AntigravityLocaleHelper.normalizeTag(langTag).ifBlank { AntigravityLocaleHelper.LOCALE_EN }
        val inlineJson = if (norm != AntigravityLocaleHelper.LOCALE_EN) preloadHubDict(context, norm) else null
        return buildHubI18nJs(enableBidi = enableBidi, langTag = norm, inlineDictJson = inlineJson)
    }

    @JvmOverloads
    fun buildHubI18nJs(
        enableBidi: Boolean,
        langTag: String,
        inlineDictJson: String? = cachedDicts[AntigravityLocaleHelper.normalizeTag(langTag)]
    ): String {
        val norm = AntigravityLocaleHelper.normalizeTag(langTag).ifBlank { AntigravityLocaleHelper.LOCALE_EN }
        val enableUi = norm != AntigravityLocaleHelper.LOCALE_EN
        val enableRtlUi = AntigravityLocaleHelper.isRtlLanguage(norm)
        val qFontUrl = quoteJsString(VAZIRMATN_ASSET_URL)
        val qDictUrl = quoteJsString(hubDictAssetUrl(norm))
        val qLang = quoteJsString(norm)
        val embeddedDict = if (enableUi && !inlineDictJson.isNullOrBlank()) inlineDictJson else "null"
        return PERSIAN_BIDI_TEMPLATE
            .replace("/*__ENABLE_BIDI__*/false", enableBidi.toString())
            .replace("/*__ENABLE_PERSIAN_UI__*/false", enableUi.toString())
            .replace("/*__ENABLE_RTL_UI__*/false", enableRtlUi.toString())
            .replace("/*__TARGET_LANG__*/\"\"", qLang)
            .replace("/*__INLINE_DICT__*/null", embeddedDict)
            .replace("/*__VAZIRMATN_URL__*/\"\"", qFontUrl)
            .replace("/*__FA_DICT_URL__*/\"\"", qDictUrl)
    }

    fun buildPersianBidiJs(context: Context, enableBidi: Boolean, enablePersianUi: Boolean): String =
        buildHubI18nJs(
            context = context,
            enableBidi = enableBidi,
            langTag = if (enablePersianUi) AntigravityLocaleHelper.LOCALE_FA else AntigravityLocaleHelper.LOCALE_EN
        )

    @JvmOverloads
    fun buildPersianBidiJs(
        enableBidi: Boolean,
        enablePersianUi: Boolean,
        inlineFaJson: String? = if (enablePersianUi) cachedDicts[AntigravityLocaleHelper.LOCALE_FA] else null
    ): String =
        buildHubI18nJs(
            enableBidi = enableBidi,
            langTag = if (enablePersianUi) AntigravityLocaleHelper.LOCALE_FA else AntigravityLocaleHelper.LOCALE_EN,
            inlineDictJson = if (enablePersianUi) inlineFaJson else null
        )
}
