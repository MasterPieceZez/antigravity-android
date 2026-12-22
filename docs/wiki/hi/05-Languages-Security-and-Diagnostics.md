# 05 — भाषाएँ, सुरक्षा और डायग्नोस्टिक्स (पूर्ण संदर्भ)

[← अकाउंट, बैकअप और अपडेट](04-Accounts-Backup-and-Updates.md) | [Wiki होम](README.md)

![Bug Report Preview (LTR JSON)](../assets/hi/06-bug-report.webp)

## 1. सभी 9 भाषाएँ और स्मार्ट BiDi/RTL (`AntigravityLocaleHelper.kt`, `persian_bidi.js`)

प्रीफ़: `antigravity_prefs` / `app_locale` (`""` = सिस्टम डिफ़ॉल्ट)। `wrapContext()` (`Locale`, `LocaleList`, `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()` के माध्यम से लागू होता है।

### रिसोर्स मैपिंग और स्ट्रिंग संख्या
- **`en`** → `res/values/` (LTR) — `163` बेस + `436` `antigravity_strings.xml` = **`599` Android स्ट्रिंग्स**
- **`fa` (فارسی)** → `res/values-fa/` (**RTL**) — **`531`** Android + **`1,018`** Hub JSON कीज़
- **`ar` (العربية)** → `res/values-ar/` (**RTL**) — **`530`** Android + **`1,018`** Hub JSON कीज़
- **`he` (עברית)** → `res/values-iw/` (**RTL**; `normalizeTag` `he`/`iw` को मैप करता है) — **`530`** Android + **`1,018`** Hub JSON कीज़
- **`es` (Español)** → `res/values-es/` (LTR) — **`530`** Android + **`1,018`** Hub JSON कीज़
- **`ru` (Русский)** → `res/values-ru/` (LTR) — **`530`** Android + **`1,018`** Hub JSON कीज़
- **`tr` (Türkçe)** → `res/values-tr/` (LTR) — **`530`** Android + **`1,018`** Hub JSON कीज़
- **`hi` (हिन्दी)** → `res/values-hi/` (LTR) — **`530`** Android + **`1,018`** Hub JSON कीज़
- **`zh-CN` (简体中文)** → `res/values-zh-rCN/` (LTR) — **`530`** Android + **`1,018`** Hub JSON कीज़

### स्मार्ट BiDi/RTL और फ़ॉन्ट स्कोपिंग (`persian_bidi.js`)
- **ऑफ़लाइन फ़ॉन्ट:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`, वेट्स `100..900`, `font-display: block`), कड़ाई से **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** पर स्कोप किया गया ताकि लैटिन/सिरिलिक/हिब्रू आदि अपनी मूल टाइपोग्राफ़ी बनाए रखें।
- **BiDi प्रोज़ (`enableBidi`, डिफ़ॉल्ट `true`):** प्रोज़/इनपुट पर `unicode-bidi: plaintext` + `[data-agy-bidi="1"]`।
- **सख्त LTR लॉकिंग:** `pre, code, kbd, samp, .monaco-editor, .xterm`, डिफ़, टर्मिनल, शॉर्टकट बैज, हेक्स रंग, CSS यूनिट्स, और बग रिपोर्ट JSON प्रीव्यू (`TEXT_DIRECTION_LTR` + `Gravity.START`) पर `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;`।
- **React-सुरक्षित अनुवाद:** मूल मानों को `WeakMap`s (`origText`, `origAttr`, `origDir`, `origChromeDir`) में ट्रैक करता है ताकि लाइव भाषा बदलने पर पहले मूल मान बहाल हो जाएँ। नए गैर-प्रोज़ DOM सबट्री `MutationObserver` में सिंक्रोनस रूप से अनूदित होते हैं (शून्य पॉप-इन); प्रोज़ `110ms` + `requestAnimationFrame` पर थ्रॉटल होता है।

---

## 2. ऐप लॉक (`AntigravityLockController.kt`, `AntigravityLockStore.kt`)

- **विधियाँ (`app_lock_method`):** `NONE`, `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`, API 30+ पर + `DEVICE_CREDENTIAL`), `PIN` (**4–8 अंक**), `PATTERN` (3×3 ग्रिड, **`>= 4` अद्वितीय नोड्स `0..8`**)।
- **हैशिंग:** 16-बाइट `SecureRandom` सॉल्ट + **`SHA-256` के `1,000` राउंड** (`"$salt:${method}:$secret"`), कॉन्स्टेंट-टाइम `MessageDigest.isEqual()`।
- **रीलॉक टाइमआउट (`app_lock_relock_timeout_sec`):** `0` (तुरंत), **`15`** (डिफ़ॉल्ट), `60`, `300` सेकंड। `SystemClock.elapsedRealtime()` के ज़रिए मापा जाता है; कॉन्फ़िग बदलाव और एकल बाहरी इंटेंट राउंड-ट्रिप को छोड़ देता है।
- **ब्रूट-फ़ोर्स कूलडाउन:** **`5` विफल प्रयास → `30s` लॉकआउट** (`500ms` UI टिकर, `alpha=0.45f` पर कीपैड अक्षम)।
- **रीसेंट्स प्राइवेसी (`app_lock_recents_privacy`, डिफ़ॉल्ट `false`):** `WindowManager.LayoutParams.FLAG_SECURE` टॉगल करता है।

---

## 3. अनुमतियाँ और नेटवर्क सुरक्षा

### `AndroidManifest.xml` (14 अनुमतियाँ + मुख्य फ़्लैग्स)
- फ़्लैग्स: `allowBackup="false"`, `installLocation="internalOnly"`, `supportsRtl="true"`, `requestLegacyExternalStorage="true"`, `FileProvider` `exported="false"`।
- कस्टम खतरनाक अनुमति: `com.agy.os.permission.RUN_COMMAND`।
- अनुमतियाँ: `ACCESS_NETWORK_STATE`, `INTERNET`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `USE_BIOMETRIC`।

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, `api.github.com`।
- **बेस कॉन्फ़िग:** सिस्टम CA ट्रस्ट एंकर के साथ `cleartextTrafficPermitted="true"` (`localhost`/`127.0.0.1` और उपयोगकर्ता द्वारा कॉन्फ़िगर किए गए LAN/Tailscale/SSH-टनल HTTP Hubs को सक्षम करता है)।

---

## 4. ऑप्ट-इन एन्क्रिप्टेड बग रिपोर्टिंग (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

पूर्ण नीति: [`docs/PRIVACY.md`](../../PRIVACY.md)।

- **डिफ़ॉल्ट रूप से कड़ाई से बंद** (`agy_bug_reports` / `opt_in_enabled`), अपडेट पर केवल एक बार पूछा जाता है, दोबारा परेशान नहीं करता।
- **पेंडिंग क्यू:** `<noBackupFilesDir>/agy_bug_reports_pending/` (अधिकतम `3` स्नैपशॉट्स; नॉन-फ़ेटल के लिए प्रति फ़िंगरप्रिंट `24h` कूलडाउन; क्रैश कूलडाउन बाईपास करते हैं)।
- **एंडपॉइंट:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`, `read 8s`, कोई रीडायरेक्ट नहीं, यदि लोकल Xray प्रॉक्सी चल रहा हो तो उसके ज़रिए रूट होता है)। रिसीवर कोई IP/एक्सेस लॉग नहीं सहेजता और **14 दिनों के बाद स्वतः हटा देता है**।
- **एन्क्रिप्शन:** gzip UTF-8 JSON → **AES-256-GCM** (रैंडम 32-बाइट की, 12-बाइट IV, 128-बिट टैग, AAD `"agy-bug-report-v1"`) → **RSA-2048 OAEP-SHA-256** से रैप की गई की। एनवलप कैप: **`64 KB`** (सर्वर डीकंप्रेस कैप: `256 KB`)।
- **श्रेणियाँ:** `crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`।
- **फ़िंगरप्रिंट:** `SHA-256(category|errorClass|topAppFrame)` के पहले 12 हेक्स अक्षर।
- **स्कीमा कैप्स:** `MAX_LOG_LINES = 240`, पंक्ति `<= 850` अक्षर, `message <= 1000`, `user_note <= 1000`, `stacktrace <= 18000` (प्रीव्यू डायलॉग डिस्प्ले को `6000` अक्षरों पर छोटा कर देता है; फिर भी पूरा JSON अपलोड होता है)।

### सभी 12 रिडक्शन रेजेक्स
- **स्टेज 1 (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`, (2) URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`, (3) `Authorization` / `Bearer` हेडर, (4) JSON सीक्रेट फ़ील्ड (`access_token`, `password`, `privateKey`, `publicKey`, `shortId`, आदि), (5) JSON UUID `"id"`, (6) ज्ञात प्रीफ़िक्स (`ya29.`, `AIza`, `gh[pousr]_`, `sk-`, JWT `eyJ...`), (7) ईमेल।
- **स्टेज 2 (`BugReportPayloadBuilder.redactDeep`):** (8) `Cookie`/`Set-Cookie`/`X-API-Key` हेडर, (9) सामान्य `http(s)://...` URLs → `[REDACTED_URL]`, (10) IPv4 पते → `[REDACTED_IP]`, (11) ईमेल, (12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`।

### नॉइज़ फ़िल्टर (`isLikelyNoise`)
`crash` या `manual` को कभी फ़िल्टर नहीं करता। `CancellationException`, `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `NoRouteToHostException`, `SocketException`, `InterruptedIOException`, `SSLException`, `IllegalArgumentException` (`proxy`/`backup` के लिए), और अपेक्षित उपयोगकर्ता/डिस्क त्रुटियों (`enospc`, `permission denied`, `malformed`, `user cancelled`, आदि) को ड्रॉप कर देता है।

### `logs[]` के अंदर `v1.3.3-beta1` डायग्नोस्टिक अनुभाग
1. **`=== diagnostics ===`:** `abis`, `is64bit`, `hw`/`board`/`soc` (API 31+), `kernel`, `webviewPkg`/`ver`/`vc`, `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`), `appHeap`/`disk`, `net` (`wifi`/`cell`/`vpn`/`validated`), `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`), `bin` (`arm7` पर `k64`/`glibc`/`glibcPatched`/`va39` सहित), `hubProc` (`pid`, `State`, `VmRSS`, `VmSize`, `Threads`), `uname -a`।
2. **`=== hub_probe ===`:** `port4400`, सैनिटाइज़ किया गया `parsedHubUrl`, 4 लाइव GET प्रोब (`127.0.0.1:4400/` और `/main.js` identity, `localhost:4400/` और `/main.js` gzip — status, bytes, cl, enc, ms), `lastDomProbe`।
3. **`=== webview_events ===`** (80 UTC रिंग बफ़र के अंतिम 50): `PAGE_START`, `PAGE_DONE`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `RENDER_GONE` (`didCrash`, `priorityAtExit`), `JS_ERR`, `JS_WARN`, `DOM`।
4. **`WEBVIEW_DIAG_JS` (डॉक्यूमेंट-स्टार्ट):** `/main.js` बूट होने से पहले अधिकतम `25` अनकॉट `error`, विफल `<script>`/`<link>`, और `unhandledrejection` ईवेंट्स कैप्चर करता है।
5. **`DOM_PROBE_JS` (`t+2s` और `t+7s`):** रीड-ओनली `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (चैट टेक्स्ट या टोकन कभी नहीं)।
6. **लॉग टेल्स:** `agy.log` (55 पंक्तियाँ), `agy.log.prev` (20 पंक्तियाँ), `xray.log` (25 पंक्तियाँ), `install.log` (20 पंक्तियाँ)।

---

## 5. ज्ञात खामियाँ और बग्स (सोर्स ऑडिट से)

1. **`agent_bridge.js` `isFaUi()`:** वर्तमान में `enablePersianUi` (`norm != "en"`) जाँचता है, इसलिए गैर-अंग्रेज़ी गैर-फ़ारसी लोकेल (`ar`, `he`, `es`, `ru`, `tr`, `hi`, `zh-CN`) में इंजेक्ट किए गए हेडर कंट्रोल बटन, माइक टेस्टर कार्ड, और गैलरी अटैच आइटम पर फ़ारसी टेक्स्ट दिख सकता है।
2. **भाषा चयनकर्ता डायलॉग कॉन्ट्रास्ट:** डार्क मोड में रेडियो आइटम डार्क बैकग्राउंड पर डार्क टेक्स्ट रेंडर कर सकते हैं (`AntigravityDialogHelper.applyTheme`)।
3. **`HubThemeSnapshot.kt`:** `btn_proxy_*`, `sheet_btn_report_bug`, `summary_proxy`, और `chevron_proxy` स्पष्ट सेकेंडरी-स्टाइलिंग ID सूचियों में गायब हैं।
4. **लीगेसी WebView `agent_busy` फ़ॉलबैक:** `window.AntigravityAndroid` फ़ॉलबैक `agent_busy` ट्रांज़िशन छोड़ देता है (ऑटो वेक लॉक और निष्क्रिय स्लीप व्यस्त गार्ड के लिए `AntigravityBridge.postMessage` आवश्यक है)।
5. **`persian_bidi.js` रेजेक्स:** डायनेमिक मॉडल-नाम और क्रेडिट्स-टॉगल रेजेक्स वर्तमान में केवल `lang === 'fa'` के लिए चलते हैं।
6. **एम्बेडेड टर्मिनल रंग:** टर्मिनल ओवरले `HubThemeSnapshot` के बजाय हार्डकोडेड डार्क पैलेट का उपयोग करता है।

---

## 6. चरण-दर-चरण समस्या निवारण

- **Hub टर्मिनल में चलता है (`hub_running: true`), लेकिन WebView खाली डार्क है:**
  1. बिल्ट-इन टर्मिनल के अंदर परीक्षण करें:
     ```bash
     curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
     ```
     अपेक्षित: `200 15879908 ...` (साबित करता है कि `agy` स्वस्थ है!)।
  2. `curl -sS --compressed ... http://localhost:4400/main.js` का परीक्षण करें (FakeIP VPN / gzip समस्याओं को पकड़ता है)।
  3. भारी टैब/ऐप्स बंद करें (`15.9 MB` `main.js` पार्स करने में लगभग ~80–150 MB V8 हीप लगता है)।
  4. कुछ देर VPN बंद करके `127.0.0.1:4400/#t=...` आज़माएँ, या `webview_events` + `hub_probe` देखने के लिए **`v1.3.3-beta1+`** बग रिपोर्ट भेजें।
- **Android 12+ Phantom Process Killer (`signal 9`):** कंट्रोल सेंटर → `Hub, Logs & Updates` → **Android 12+ Fix** और कॉपी की गई `adb shell` कमांड को एक बार चलाएँ।
- **`arm7` 32-बिट कर्नेल त्रुटि:** डिवाइस 32-बिट Linux कर्नेल पर बूट हुआ है या इसमें असली 32-बिट CPU (`armv7l`) है। नेटिव `agy.va39` निष्पादित नहीं हो सकता।
- **`arm7` एग्ज़िट `132` (`SIGILL`):** CPU में ARMv8.1+ LSE एटॉमिक्स नहीं हैं।
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** सुनिश्चित करें कि `$PREFIX/etc/hosts` और (`arm7` पर) `$PREFIX/glibc/etc/hosts` में `127.0.0.1 localhost` और `::1 localhost` मौजूद हैं।
- **Xray लीगेसी JSON त्रुटि:** प्रोफ़ाइल को पुनः इम्पोर्ट करें ताकि `flattenLegacyOutbound()` `vnext`/`servers` को फ़्लैट `settings` में बदल दे।
- **`x86_64` एमुलेटर `android_amd64` 404:** यह अपेक्षित है — होस्ट `agy --hub` पर पॉइंट करने के लिए **Remote / Custom Hub** का उपयोग करें।
