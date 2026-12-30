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
     * Injects crisp monochrome SVG brand marks next to known AI model names inside
     * the real Antigravity Hub's native model selector (without altering chat prose or code blocks).
     */
    const val MODEL_BRAND_LOGOS_JS: String = """
(function() {
  if (window.__agyModelBrandLogosInstalled) return;
  window.__agyModelBrandLogosInstalled = true;

  var SVGS = {
    openai: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3.5a3.5 3.5 0 0 1 3.1 1.9l2.4 1.4a3.5 3.5 0 0 1 1.3 4.8 3.5 3.5 0 0 1-1.3 4.8l-2.4 1.4a3.5 3.5 0 0 1-6.2 0l-2.4-1.4a3.5 3.5 0 0 1-1.3-4.8 3.5 3.5 0 0 1 1.3-4.8l2.4-1.4A3.5 3.5 0 0 1 12 3.5Z"/><path d="M12 8.5 15 10.25v3.5L12 15.5l-3-1.75v-3.5Z"/></svg>',
    anthropic: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round"><path d="M12 3v18M3 12h18M5.6 5.6l12.8 12.8M18.4 5.6 5.6 18.4"/><circle cx="12" cy="12" r="1.8" fill="currentColor" stroke="none"/></svg>',
    gemini: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round"><path d="M12 2.8C12.9 8.4 15.6 11.1 21.2 12 15.6 12.9 12.9 15.6 12 21.2 11.1 15.6 8.4 12.9 2.8 12 8.4 11.1 11.1 8.4 12 2.8Z"/></svg>',
    deepseek: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"><path d="M3.5 14.5C4.5 9.5 8.5 6.5 13.5 6.5c3.3 0 6 2.1 7 5-1.7-.5-3 0-3.7 1.1-1.3 2.9-4.6 4.9-8.6 4.9-2.2 0-3.8-1.1-4.7-3Z"/><circle cx="14.2" cy="11.3" r="1.1" fill="currentColor" stroke="none"/></svg>',
    meta: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M7.2 16.5C4.5 16.5 3 14.4 3 12s1.7-4.5 4.2-4.5c2.2 0 3.7 1.9 4.8 4.5 1.1 2.6 2.6 4.5 4.8 4.5 2.5 0 4.2-2.1 4.2-4.5s-1.5-4.5-4.2-4.5c-2.2 0-3.7 1.9-4.8 4.5-1.1 2.6-2.6 4.5-4.8 4.5Z"/></svg>',
    qwen: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3 19.5 7.3v8.6L12 20.2 4.5 15.9V7.3Z"/><path d="M12 7.6 15.8 9.8v4.4L12 16.4 8.2 14.2V9.8ZM14.8 14.8l5 5"/></svg>',
    xai: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"><path d="M5 19 19 5M6 5l5.2 6.2M12.8 12.8 18.5 19"/></svg>',
    mistral: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M4 18V6l5.5 6h5L20 6v12M12 12v6"/></svg>',
    groq: '<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"><path d="M13.5 3 5.5 13.5H12L10.5 21l8-10.5H12Z"/></svg>'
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
    var nodes = document.querySelectorAll('button, [role="option"], [role="menuitem"], [role="menuitemradio"], [role="listbox"] span, [role="dialog"] button span');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!el || el.dataset.agyBrandChecked) continue;
      if (el.closest('pre, code, textarea, [contenteditable="true"]')) continue;
      if (el.querySelector('svg[data-agy-brand]')) continue;
      // Only target elements whose direct text is a model name (avoid wrapping large multi-line containers)
      if (el.children.length > 1) continue;
      var raw = (el.textContent || '').trim();
      var brand = detectBrand(raw);
      if (!brand || !SVGS[brand]) continue;
      el.dataset.agyBrandChecked = brand;
      var span = document.createElement('span');
      span.setAttribute('data-agy-brand', brand);
      span.style.cssText = 'display:inline-flex;align-items:center;justify-content:center;vertical-align:-2px;margin-inline-end:6px;opacity:0.92;flex-shrink:0;';
      span.innerHTML = SVGS[brand];
      span.firstChild && span.firstChild.setAttribute('data-agy-brand', brand);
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
