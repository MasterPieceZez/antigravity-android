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

    /**
     * Injects detailed, Gemini-style multi-color gradient SVG brand logos next to known AI model
     * names inside the real Antigravity Hub's native model selector (without altering chat prose).
     */
    const val MODEL_BRAND_LOGOS_JS: String = """
(function() {
  if (window.__agyModelBrandLogosInstalled) return;
  window.__agyModelBrandLogosInstalled = true;

  function ensureDefs() {
    if (document.getElementById('agy-brand-svg-defs')) return;
    var wrap = document.createElement('div');
    wrap.id = 'agy-brand-svg-defs';
    wrap.style.cssText = 'position:absolute;width:0;height:0;overflow:hidden;pointer-events:none;';
    wrap.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" width="0" height="0"><defs>' +
      '<linearGradient id="agy-g-openai" x1="2" y1="2" x2="22" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#34D399"/><stop offset="52%" stop-color="#10A37F"/><stop offset="100%" stop-color="#059669"/></linearGradient>' +
      '<linearGradient id="agy-g-anthropic" x1="3" y1="2" x2="21" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#F6A678"/><stop offset="50%" stop-color="#D97757"/><stop offset="100%" stop-color="#B94E2C"/></linearGradient>' +
      '<linearGradient id="agy-g-gemini" x1="2" y1="2" x2="22" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#FC413D"/><stop offset="28%" stop-color="#FBBC04"/><stop offset="56%" stop-color="#00B95C"/><stop offset="82%" stop-color="#3186FF"/><stop offset="100%" stop-color="#A172FF"/></linearGradient>' +
      '<linearGradient id="agy-g-deepseek" x1="2" y1="4" x2="22" y2="20" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#60A5FA"/><stop offset="50%" stop-color="#4D6BFE"/><stop offset="100%" stop-color="#3730A3"/></linearGradient>' +
      '<linearGradient id="agy-g-meta" x1="2" y1="6" x2="22" y2="18" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#00C6FF"/><stop offset="50%" stop-color="#0082FB"/><stop offset="100%" stop-color="#0052CC"/></linearGradient>' +
      '<linearGradient id="agy-g-qwen" x1="3" y1="2" x2="21" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#C084FC"/><stop offset="50%" stop-color="#7C3AED"/><stop offset="100%" stop-color="#4F46E5"/></linearGradient>' +
      '<linearGradient id="agy-g-xai" x1="3" y1="3" x2="21" y2="21" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#FFFFFF"/><stop offset="55%" stop-color="#93C5FD"/><stop offset="100%" stop-color="#64748B"/></linearGradient>' +
      '<linearGradient id="agy-g-groq" x1="4" y1="2" x2="20" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#FFB347"/><stop offset="48%" stop-color="#F55036"/><stop offset="100%" stop-color="#C81E1E"/></linearGradient>' +
      '<linearGradient id="agy-g-generic" x1="2" y1="2" x2="22" y2="22" gradientUnits="userSpaceOnUse"><stop offset="0%" stop-color="#38BDF8"/><stop offset="55%" stop-color="#818CF8"/><stop offset="100%" stop-color="#C084FC"/></linearGradient>' +
    '</defs></svg>';
    (document.body || document.documentElement).appendChild(wrap);
  }

  var SVGS = {
    openai: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-openai)" d="M22.28 9.82a5.98 5.98 0 0 0-.52-4.91 6.05 6.05 0 0 0-6.51-2.9A6.07 6.07 0 0 0 4.98 4.18a5.98 5.98 0 0 0-4 2.9 6.05 6.05 0 0 0 .74 7.1 5.98 5.98 0 0 0 .51 4.91 6.05 6.05 0 0 0 6.51 2.9 5.98 5.98 0 0 0 4.5 2.01 6.06 6.06 0 0 0 5.77-4.21 5.99 5.99 0 0 0 4-2.9 6.06 6.06 0 0 0-.73-7.07ZM13.26 22.43a4.48 4.48 0 0 1-2.88-1.04l.14-.08 4.78-2.76a.79.79 0 0 0 .39-.68v-6.74l2.02 1.17a.07.07 0 0 1 .04.05v5.58a4.5 4.5 0 0 1-4.49 4.5ZM3.6 18.3a4.47 4.47 0 0 1-.54-3.01l.14.08 4.78 2.76a.77.77 0 0 0 .78 0l5.84-3.37v2.33a.08.08 0 0 1-.03.06l-4.84 2.79a4.5 4.5 0 0 1-6.13-1.64ZM2.34 7.9a4.49 4.49 0 0 1 2.37-1.97V11.6a.77.77 0 0 0 .39.68l5.81 3.35-2.02 1.17a.08.08 0 0 1-.07 0l-4.83-2.79A4.5 4.5 0 0 1 2.34 7.9Zm16.6 3.86-5.84-3.38 2.02-1.16a.08.08 0 0 1 .07 0l4.83 2.79a4.49 4.49 0 0 1-.68 8.1v-5.67a.79.79 0 0 0-.4-.68Zm2.01-3.02-.14-.08-4.77-2.78a.78.78 0 0 0-.79 0L9.41 9.23V6.9a.07.07 0 0 1 .03-.06l4.83-2.79a4.5 4.5 0 0 1 6.68 4.66ZM8.31 12.86 6.29 11.7a.08.08 0 0 1-.04-.06V6.07a4.5 4.5 0 0 1 7.38-3.45l-.14.08-4.78 2.76a.79.79 0 0 0-.39.68l-.01 6.72Zm1.1-2.37 2.6-1.5 2.6 1.5v3l-2.6 1.5-2.6-1.5v-3Z"/></svg>',
    anthropic: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-anthropic)" d="M12.7 1.8c.2 0 .4.2.4.4l-.3 6.2 4.3-4.6c.2-.2.5-.2.7 0 .2.2.2.5 0 .7l-3.9 5 5.8-1.9c.3-.1.6.1.7.4.1.3-.1.6-.4.7l-5.7 2.2 6.3 1.4c.3.1.5.4.4.7-.1.3-.4.5-.7.4l-6.1-1 4.4 4.4c.2.2.2.5 0 .7-.2.2-.5.2-.7 0l-4.6-4.1 1.6 6.1c.1.3-.1.6-.4.7-.3.1-.6-.1-.7-.4l-1.9-5.9-1.8 6c-.1.3-.4.5-.7.4-.3-.1-.5-.4-.4-.7l1.4-6-4.5 4.3c-.2.2-.5.2-.7 0-.2-.2-.2-.5 0-.7l4.2-4.6-6.1 1.2c-.3.1-.6-.1-.7-.4-.1-.3.1-.6.4-.7l6.2-1.6-5.8-2.1c-.3-.1-.4-.4-.3-.7.1-.3.4-.4.7-.3l5.9 1.7-4-4.9c-.2-.2-.2-.5 0-.7.2-.2.5-.2.7 0l4.3 4.5-.4-6.2c0-.3.2-.5.5-.5h.2Z"/><circle cx="12" cy="12" r="2.1" fill="#FDE6D2" opacity="0.55"/></svg>',
    gemini: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-gemini)" d="M12 1.6c.35 0 .64.23.72.56.9 3.82 3.3 6.22 7.12 7.12.33.08.56.37.56.72s-.23.64-.56.72c-3.82.9-6.22 3.3-7.12 7.12-.08.33-.37.56-.72.56s-.64-.23-.72-.56c-.9-3.82-3.3-6.22-7.12-7.12-.33-.08-.56-.37-.56-.72s.23-.64.56-.72c3.82-.9 6.22-3.3 7.12-7.12.08-.33.37-.56.72-.56Z"/><path fill="#FFF" opacity="0.34" d="M12 6.4c.55 2.55 2.25 4.25 4.8 4.8-2.55.55-4.25 2.25-4.8 4.8-.55-2.55-2.25-4.25-4.8-4.8 2.55-.55 4.25-2.25 4.8-4.8Z"/></svg>',
    deepseek: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-deepseek)" d="M21.4 7.4c-.9-.6-2.1-.1-2.8.6-.5.5-.9 1.2-1.4 1.6-.6-1.8-2.2-3.3-4.5-3.9-2.8-.7-6.1.3-8.1 2.7C2.9 10.4 2.2 13.1 2.8 15.5c.7 2.8 3.1 4.6 6.4 4.8 3.6.2 6.8-1.4 8.6-4.3 1.2-1.9 1.7-4.1 2.8-5.9.5-.8 1.4-1.2 1.4-2-.1-.3-.2-.5-.6-.7Zm-11.2 7.1c-.9 0-1.6-.7-1.6-1.5s.7-1.5 1.6-1.5 1.6.7 1.6 1.5-.7 1.5-1.6 1.5Z"/><path fill="#BFDBFE" opacity="0.7" d="M8.8 17.5c2.2.4 4.6-.4 6.1-2.1-.8 1.9-2.7 3.2-5.1 3.2-1.7 0-3.1-.7-4-1.9.9.5 1.9.7 3 .8Z"/><circle cx="10.2" cy="13" r="0.8" fill="#0F172A"/></svg>',
    meta: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-meta)" fill-rule="evenodd" clip-rule="evenodd" d="M6.8 6.2C3.7 6.2 1.6 8.9 1.6 12.2c0 3.2 2 5.6 4.8 5.6 2.1 0 3.6-1.2 5.1-3.6l.5-.8.5.8c1.5 2.4 3 3.6 5.1 3.6 2.8 0 4.8-2.4 4.8-5.6 0-3.3-2.1-6-5.2-6-2.1 0-3.6 1.2-5.2 3.7-1.6-2.5-3.1-3.7-5.2-3.7Zm0 2.5c1.1 0 2.1.8 3.5 3.1l.4.6-.4.7c-1.3 2.1-2.3 2.9-3.6 2.9-1.5 0-2.6-1.3-2.6-3.2 0-2.1 1.1-4.1 2.7-4.1Zm10.4 0c1.6 0 2.7 2 2.7 4.1 0 1.9-1.1 3.2-2.6 3.2-1.3 0-2.3-.8-3.6-2.9l-.4-.7.4-.6c1.4-2.3 2.4-3.1 3.5-3.1Z"/><path fill="#E0F2FE" opacity="0.45" d="M10.3 11.8c.5.8 1 1.7 1.7 2.5l1.3-2.1c-.6-.9-1.1-1.7-1.7-2.4l-1.3 2Z"/></svg>',
    qwen: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-qwen)" d="M12 1.8 15.1 6l5.1-.3-1.9 4.8 3.3 3.9-4.9 1.3-.8 5-4-2.9-4 2.9-.8-5-4.9-1.3 3.3-3.9L3.8 5.7 8.9 6 12 1.8Z"/><path fill="#EDE9FE" d="M12 7.2 15.8 9.4v4.4L12 16l-3.8-2.2V9.4L12 7.2Z"/><path fill="url(#agy-g-qwen)" d="M12 9.2 14.1 10.4v2.4L12 14l-2.1-1.2v-2.4L12 9.2Z"/></svg>',
    xai: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-xai)" d="M19.6 3.1a1 1 0 0 1 1.3 1.4l-5.3 6.2a7.5 7.5 0 1 1-1.8-2l5.8-5.6ZM11 8.5a4.8 4.8 0 1 0 4.6 6.1l-1.7 1.6A3.2 3.2 0 1 1 12.4 10l-1.4-1.5Z"/><path fill="#38BDF8" d="M4.2 19.6 18.8 4.2l1 1L5.2 20.6l-1-1Z"/></svg>',
    mistral: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="#FFD800" d="M3 4h3.6v3.2H3zm14.4 0H21v3.2h-3.6z"/><path fill="#FFAF00" d="M3 7.2h7.2v3.2H3zm10.8 0H21v3.2h-7.2z"/><path fill="#FF8205" d="M3 10.4h18v3.2H3z"/><path fill="#FA500F" d="M3 13.6h3.6v3.2H3zm7.2 0h3.6v3.2h-3.6zm7.2 0H21v3.2h-3.6z"/><path fill="#E10500" d="M3 16.8h3.6V20H3zm14.4 0H21V20h-3.6z"/></svg>',
    groq: '<svg width="16" height="16" viewBox="0 0 24 24" fill="none"><path fill="url(#agy-g-groq)" d="M12 2.2C6.6 2.2 2.2 6.6 2.2 12c0 5.4 4.4 9.8 9.8 9.8 4.8 0 8.8-3.4 9.6-8h-3.3c-.7 2.8-3.3 4.8-6.3 4.8a6.6 6.6 0 1 1 6.6-6.6v1.8h-5.8v-3h9v1.2c0-5.4-4.4-9.8-9.8-9.8Z"/><path fill="#FEF08A" d="M13.6 6.6 8.8 12.6h3.1l-.9 4.8 4.9-6.1h-3.1l.8-4.7Z"/></svg>'
  };

  function detectBrand(txt) {
    var s = (txt || '').trim().toLowerCase();
    if (!s || s.length > 64 || s.indexOf('\n') !== -1) return null;
    if (/^(openai\/|gpt[- ]|chatgpt|o[134][- ])|\/gpt[- ]/.test(s)) return 'openai';
    if (/^(anthropic\/|claude[- ])|\/claude/.test(s)) return 'anthropic';
    if (/^(google\/|gemini[- ]|gemma[- ])|\/gemini|\/gemma/.test(s)) return 'gemini';
    if (/deepseek/.test(s)) return 'deepseek';
    if (/meta-llama|llama[- ]?[234]/.test(s)) return 'meta';
    if (/qwen/.test(s)) return 'qwen';
    if (/^(x-ai\/|xai\/|grok[- ])|\/grok/.test(s)) return 'xai';
    if (/mistral|mixtral|codestral|devstral|pixtral/.test(s)) return 'mistral';
    if (/^(groq\/|allam[- ])|canopylabs/.test(s)) return 'groq';
    return null;
  }

  function decorate() {
    ensureDefs();
    var nodes = document.querySelectorAll('button span, [role="option"] span, [role="menuitem"] span, [role="menuitemradio"] span, [role="listbox"] span, [role="dialog"] span, button, [role="option"], [role="menuitem"], [role="menuitemradio"]');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!el || el.children.length > 0) continue;
      if (el.closest('pre, code, textarea, [contenteditable="true"], [data-agy-brand]')) continue;
      var row = el.closest('button, [role="option"], [role="menuitem"], [role="menuitemradio"], li') || el;
      if (row.querySelector('[data-agy-brand]')) continue;
      var raw = (el.textContent || '').trim();
      var brand = detectBrand(raw);
      if (!brand || !SVGS[brand]) continue;
      var span = document.createElement('span');
      span.setAttribute('data-agy-brand', brand);
      span.style.cssText = 'display:inline-flex;align-items:center;justify-content:center;vertical-align:-3px;margin-inline-end:7px;flex-shrink:0;';
      span.innerHTML = SVGS[brand];
      el.insertBefore(span, el.firstChild);
    }
  }

  var timer = null;
  function schedule() {
    if (timer) return;
    timer = setTimeout(function() { timer = null; try { decorate(); } catch (e) {} }, 120);
  }
  schedule();
  try {
    new MutationObserver(schedule).observe(document.documentElement || document.body, { childList: true, subtree: true });
  } catch (e) {}
})();
"""
}
