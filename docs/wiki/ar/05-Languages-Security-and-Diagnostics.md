<div dir="rtl">

# 05 — اللغات والأمان والتشخيص (المرجع الكامل)

[→ الحسابات والنسخ الاحتياطي والتحديثات](04-Accounts-Backup-and-Updates.md) | [الرئيسية](README.md)

![معاينة تقرير الخطأ (JSON باتجاه LTR)](../assets/ar/06-bug-report.webp)

## 1. جميع اللغات الـ 9 ودعم BiDi/RTL الذكي (`AntigravityLocaleHelper.kt`، `persian_bidi.js`)

التفضيل: `antigravity_prefs` / `app_locale` (`""` = لغة النظام الافتراضية). يُطبّق عبر `wrapContext()` (`Locale`، `LocaleList`، `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()`.

### تعيين الموارد وعدد النصوص
- **`en`** ← `res/values/` (LTR) — `163` أساسياً + `436` في `antigravity_strings.xml` = **`599` نص Android**
- **`fa` (فارسی)** ← `res/values-fa/` (**RTL**) — **`531`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`ar` (العربية)** ← `res/values-ar/` (**RTL**) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`he` (עברית)** ← `res/values-iw/` (**RTL**؛ يوحّد `normalizeTag` الرمزين `he`/`iw`) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`es` (Español)** ← `res/values-es/` (LTR) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`ru` (Русский)** ← `res/values-ru/` (LTR) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`tr` (Türkçe)** ← `res/values-tr/` (LTR) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`hi` (हिन्दी)** ← `res/values-hi/` (LTR) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub
- **`zh-CN` (简体中文)** ← `res/values-zh-rCN/` (LTR) — **`530`** نص Android + **`1,018`** مفتاح JSON لـ Hub

### دعم BiDi/RTL الذكي ونطاق الخط (`persian_bidi.js`)
- **الخط المدمج دون إنترنت:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`، أوزان `100..900`، `font-display: block`)، محصور بصرامة في **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** كي تحافظ اللاتينية والسيريلية والعبرية وغيرها على خطوطها الأصلية.
- **نصوص BiDi (`enableBidi`، الافتراضي `true`):** يطبق `unicode-bidi: plaintext` على النصوص/المدخلات مع `[data-agy-bidi="1"]`.
- **تثبيت LTR صارم:** `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;` على `pre, code, kbd, samp, .monaco-editor, .xterm`، والفروقات، والطرفيات، وشارات الاختصارات، وألوان hex، ووحدات CSS، ومعاينات JSON لتقرير الأخطاء (`TEXT_DIRECTION_LTR` + `Gravity.START`).
- **ترجمة آمنة لـ React:** يتعقب النصوص الأصلية في جداول `WeakMap` (`origText`، `origAttr`، `origDir`، `origChromeDir`) كي يستعيد التبديل الحي للغة النصوص الأصلية أولاً. تُترجم أشجار DOM الفرعية الجديدة غير النصية بشكل متزامن داخل `MutationObserver` (دون وميض)؛ وتُقيَّد النصوص عند `110ms` + `requestAnimationFrame`.

---

## 2. قفل التطبيق (`AntigravityLockController.kt`، `AntigravityLockStore.kt`)

- **الطرق (`app_lock_method`):** `NONE`، `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`، مع `DEVICE_CREDENTIAL` على API 30+)، `PIN` (**4–8 أرقام**)، `PATTERN` (شبكة 3×3، **`>= 4` عقد فريدة `0..8`**).
- **التجزئة (Hashing):** ملح عشوائي `SecureRandom` بحجم 16 بايت + **`1,000` جولة من `SHA-256`** (`"$salt:${method}:$secret"`)، ومقارنة ثابتة الزمن `MessageDigest.isEqual()`.
- **مهل إعادة القفل (`app_lock_relock_timeout_sec`):** `0` (فوري)، **`15`** (الافتراضي)، `60`، `300` ثانية. تُقاس عبر `SystemClock.elapsedRealtime()`؛ وتتخطى تغييرات الإعداد ورحلات القصد الخارجي المفردة.
- **تهدئة القوة الغاشمة:** **`5` محاولات فاشلة ← قفل لمدة `30s`** (مؤقت واجهة كل `500ms`، تعطيل لوحة المفاتيح بشفافية `alpha=0.45f`).
- **خصوصية التطبيقات الأخيرة (`app_lock_recents_privacy`، الافتراضي `false`):** يبدّل `WindowManager.LayoutParams.FLAG_SECURE`.

---

## 3. الأذونات وأمان الشبكة

### `AndroidManifest.xml` (14 إذناً + الرايات الرئيسية)
- الرايات: `allowBackup="false"`، `installLocation="internalOnly"`، `supportsRtl="true"`، `requestLegacyExternalStorage="true"`، `FileProvider` `exported="false"`.
- إذن خطير مخصص: `com.agy.os.permission.RUN_COMMAND`.
- الأذونات: `ACCESS_NETWORK_STATE`، `INTERNET`، `RECORD_AUDIO`، `MODIFY_AUDIO_SETTINGS`، `POST_NOTIFICATIONS`، `READ_EXTERNAL_STORAGE`، `WRITE_EXTERNAL_STORAGE`، `MANAGE_EXTERNAL_STORAGE`، `WAKE_LOCK`، `VIBRATE`، `FOREGROUND_SERVICE`، `REQUEST_INSTALL_PACKAGES`، `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`، `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`، `antigravity.google`، `accounts.google.com`، `github.com`، `api.github.com`.
- **الإعداد الأساسي:** `cleartextTrafficPermitted="true"` مع مراسي ثقة CA الخاصة بالنظام (يمكّن `localhost`/`127.0.0.1` وخوادم HTTP Hub المهيأة من المستخدم عبر LAN/Tailscale/نفق SSH).

---

## 4. الإبلاغ المشفّر الاختياري عن الأخطاء (`BugReportManager.kt`، `BugReportPayloadBuilder.kt`)

السياسة الكاملة: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **موقوف افتراضياً بصرامة** (`agy_bug_reports` / `opt_in_enabled`)، يُسأل عنه مرة واحدة عند التحديث، ولا يزعج المستخدم مجدداً.
- **طابور الانتظار:** `<noBackupFilesDir>/agy_bug_reports_pending/` (أقصى `3` لقطات؛ تهدئة `24h` لكل بصمة للأخطاء غير القاتلة؛ الانهيارات تتجاوز التهدئة).
- **نقطة النهاية:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`، `read 8s`، بدون إعادة توجيه، يمر عبر وكيل Xray المحلي إن كان يعمل). لا يخزن المستقبِل أي عناوين IP أو سجلات وصول و**يحذف تلقائياً بعد 14 يوماً**.
- **التشفير:** ضغط gzip لنص UTF-8 JSON ← **AES-256-GCM** (مفتاح عشوائي 32 بايت، IV بطول 12 بايت، وسم 128 بت، AAD `"agy-bug-report-v1"`) ← تغليف المفتاح بـ **RSA-2048 OAEP-SHA-256**. سقف المغلّف: **`64 KB`** (سقف فك الضغط على الخادم: `256 KB`).
- **الفئات:** `crash`، `proxy`، `backup`، `bridge`، `updater`، `cipher`، `hub`، `manual`.
- **البصمة:** أول 12 محرفاً ست عشرياً من `SHA-256(category|errorClass|topAppFrame)`.
- **سقوف المخطط:** `MAX_LOG_LINES = 240`، السطر `<= 850` محرفاً، `message <= 1000`، `user_note <= 1000`، `stacktrace <= 18000` (يقتطع حوار المعاينة العرض عند `6000` محرف مع رفع JSON الكامل).

### جميع تعبيرات التنقيح الـ 12 (Redaction Regexes)
- **المرحلة 1 (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` ← `[REDACTED_PROXY_URI]`، (2) معاملات الرابط `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`، (3) ترويسات `Authorization` / `Bearer`، (4) حقول الأسرار في JSON (`access_token`، `password`، `privateKey`، `publicKey`، `shortId`، إلخ)، (5) معرّف UUID `"id"` في JSON، (6) البادئات المعروفة (`ya29.`، `AIza`، `gh[pousr]_`، `sk-`، JWT `eyJ...`)، (7) عناوين البريد الإلكتروني.
- **المرحلة 2 (`BugReportPayloadBuilder.redactDeep`):** (8) ترويسات `Cookie`/`Set-Cookie`/`X-API-Key`، (9) روابط `http(s)://...` العامة ← `[REDACTED_URL]`، (10) عناوين IPv4 ← `[REDACTED_IP]`، (11) عناوين البريد الإلكتروني، (12) المسار `/data/(user/\d+|data)/<pkg>/files` ← `<app_files>`.

### مرشح الضجيج (`isLikelyNoise`)
لا يصفّي `crash` أو `manual` أبداً. يسقط `CancellationException`، `UnknownHostException`، `ConnectException`، `SocketTimeoutException`، `NoRouteToHostException`، `SocketException`، `InterruptedIOException`، `SSLException`، `IllegalArgumentException` (لفئتي `proxy`/`backup`)، وأخطاء المستخدم/القرص المتوقعة (`enospc`، `permission denied`، `malformed`، `user cancelled`، إلخ).

### أقسام التشخيص في `v1.3.3-beta1` داخل `logs[]`
1. **`=== diagnostics ===`:** `abis`، `is64bit`، `hw`/`board`/`soc` (API 31+)، `kernel`، `webviewPkg`/`ver`/`vc`، `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`)، `appHeap`/`disk`، `net` (`wifi`/`cell`/`vpn`/`validated`)، `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`)، `bin` (بما يشمل `k64`/`glibc`/`glibcPatched`/`va39` على `arm7`)، `hubProc` (`pid`، `State`، `VmRSS`، `VmSize`، `Threads`)، و`uname -a`.
2. **`=== hub_probe ===`:** `port4400`، رابط `parsedHubUrl` المنقّح، 4 مجسات GET حية (`127.0.0.1:4400/` و`/main.js` بدون ضغط identity، و`localhost:4400/` و`/main.js` بضغط gzip — الحالة، البايتات، cl، enc، ms)، و`lastDomProbe`.
3. **`=== webview_events ===`** (آخر 50 من أصل مخزن دائري UTC سعته 80): `PAGE_START`، `PAGE_DONE`، `NET_ERR`، `HTTP_ERR`، `SSL_ERR`، `RENDER_GONE` (`didCrash`، `priorityAtExit`)، `JS_ERR`، `JS_WARN`، `DOM`.
4. **`WEBVIEW_DIAG_JS` (عند بداية المستند document-start):** يلتقط حتى `25` خطأ غير مُعالَج `error`، وعناصر `<script>`/`<link>` الفاشلة، وأحداث `unhandledrejection` قبل إقلاع `/main.js`.
5. **`DOM_PROBE_JS` (`t+2s` و`t+7s`):** للقراءة فقط `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (لا يلتقط نصوص المحادثة أو الرموز أبداً).
6. **أواخر السجلات:** `agy.log` (55 سطراً)، `agy.log.prev` (20 سطراً)، `xray.log` (25 سطراً)، `install.log` (20 سطراً).

---

## 5. العيوب والأخطاء المعروفة (من تدقيق الشيفرة المصدرية)

1. **دالة `isFaUi()` في `agent_bridge.js`:** تفحص حالياً `enablePersianUi` (`norm != "en"`)، لذا قد تعرض اللغات غير الإنجليزية وغير الفارسية (`ar`، `he`، `es`، `ru`، `tr`، `hi`، `zh-CN`) نصاً فارسياً على زر التحكم في الترويسة وبطاقة مختبِر الميكروفون وعنصر إرفاق المعرض المحقونة.
2. **تباين حوار منتقي اللغة:** قد تظهر عناصر الأزرار الدائرية بنص داكن على خلفية داكنة في الوضع الداكن (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** العناصر `btn_proxy_*` و`sheet_btn_report_bug` و`summary_proxy` و`chevron_proxy` مفقودة من قوائم المعرّفات الصريحة للتنسيق الثانوي.
4. **بديل `agent_busy` في WebView القديم:** يُسقط البديل `window.AntigravityAndroid` انتقالات `agent_busy` (قفل التنبيه التلقائي وحارس الانشغال في السكون عند الخمول يتطلبان `AntigravityBridge.postMessage`).
5. **تعبيرات نمطية في `persian_bidi.js`:** لا تعمل التعبيرات الديناميكية لأسماء النماذج ومبدّل الرصيد حالياً إلا عندما يكون `lang === 'fa'`.
6. **ألوان الطرفية المدمجة:** تستخدم طبقة الطرفية لوحة داكنة ثابتة في الشيفرة بدلاً من `HubThemeSnapshot`.

---

## 6. استكشاف الأخطاء خطوة بخطوة

- **يعمل Hub في الطرفية (`hub_running: true`)، لكن WebView شاشة داكنة فارغة:**
  1. اختبر داخل الطرفية المدمجة (النتيجة المتوقعة: `200 15879908 ...` — يثبت أن `agy` سليم!):

<div dir="ltr">

```bash
curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
```

</div>

  2. اختبر `curl -sS --compressed ... http://localhost:4400/main.js` (يكشف مشاكل FakeIP VPN أو ضغط gzip).
  3. أغلق التبويبات/التطبيقات الثقيلة (تحليل `main.js` بحجم `15.9 MB` يستهلك نحو 80–150 MB من كومة V8).
  4. جرّب `127.0.0.1:4400/#t=...` مع إيقاف VPN مؤقتاً، أو أرسل تقرير خطأ من **`v1.3.3-beta1+`** لفحص `webview_events` + `hub_probe`.
- **قاتل العمليات الوهمية في Android 12+ (`signal 9`):** مركز التحكم ← `Hub, Logs & Updates` ← **Android 12+ Fix** ونفّذ أمر `adb shell` المنسوخ مرة واحدة.
- **خطأ نواة 32 بت على `arm7`:** أقلع الجهاز بنواة Linux 32 بت أو يمتلك معالج 32 بت حقيقياً (`armv7l`). لا يمكن تنفيذ `agy.va39` الأصلي.
- **خطأ خروج `132` (`SIGILL`) على `arm7`:** يفتقر المعالج إلى تعليمات ARMv8.1+ LSE الذرية.
- **خطأ FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** تأكد أن `$PREFIX/etc/hosts` و(على `arm7`) `$PREFIX/glibc/etc/hosts` يحتويان على `127.0.0.1 localhost` و`::1 localhost`.
- **خطأ JSON قديم في Xray:** أعد استيراد الملف كي تحوّل `flattenLegacyOutbound()` حقلي `vnext`/`servers` إلى `settings` مسطحة.
- **خطأ 404 لـ `android_amd64` على محاكي `x86_64`:** متوقع — استخدم **Hub البعيد / المخصص** للإشارة إلى `agy --hub` على مضيف خارجي.

</div>
