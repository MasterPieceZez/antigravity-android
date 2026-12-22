<div dir="rtl">

# ۰۵ — زبان‌ها، امنیت و عیب‌یابی (مرجع کامل)

[→ حساب‌های کاربری، پشتیبان‌گیری و به‌روزرسانی](04-Accounts-Backup-and-Updates.md) | [صفحه اصلی ویکی](README.md)

![پیش‌نمایش گزارش باگ (JSON چپ‌به‌راست)](../assets/fa/06-bug-report.webp)

## ۱. تمام ۹ زبان و موتور هوشمند BiDi/RTL (`AntigravityLocaleHelper.kt`، `persian_bidi.js`)

کلید ترجیحات: `antigravity_prefs` / `app_locale` (`""` = پیش‌فرض سیستم). از طریق `wrapContext()` (`Locale`، `LocaleList`، `setLayoutDirection`) به همراه `AppCompatDelegate.setApplicationLocales()` اعمال می‌شود.

### نگاشت منابع و تعداد رشته‌ها
- **`en`** ← `res/values/` (LTR) — `163` پایه + `436` در `antigravity_strings.xml` = **`599` رشته اندروید**
- **`fa` (فارسی)** ← `res/values-fa/` (**RTL**) — **`531`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`ar` (العربية)** ← `res/values-ar/` (**RTL**) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`he` (עברית)** ← `res/values-iw/` (**RTL**؛ `normalizeTag` دو کد `he`/`iw` را نگاشت می‌کند) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`es` (Español)** ← `res/values-es/` (LTR) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`ru` (Русский)** ← `res/values-ru/` (LTR) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`tr` (Türkçe)** ← `res/values-tr/` (LTR) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`hi` (हिन्दी)** ← `res/values-hi/` (LTR) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب
- **`zh-CN` (简体中文)** ← `res/values-zh-rCN/` (LTR) — **`530`** رشته اندروید + **`1,018`** کلید JSON هاب

### موتور هوشمند BiDi/RTL و محدوده فونت (`persian_bidi.js`)
- **فونت آفلاین:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`، وزن‌های `100..900`، `font-display: block`)، اکیداً محدود به **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** تا الفباهای لاتین، سیریلیک، عبری و غیره تایپوگرافی بومی خود را حفظ کنند.
- **متون دوزبانه (`enableBidi`، پیش‌فرض `true`):** ویژگی `unicode-bidi: plaintext` روی متون و فیلدهای ورودی + `[data-agy-bidi="1"]`.
- **قفل اکید LTR:** اعمال `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;` روی `pre, code, kbd, samp, .monaco-editor, .xterm`، نمایش diffها، ترمینال‌ها، نشان‌های میانبر، رنگ‌های هگز، واحدهای CSS و پیش‌نمایش JSON گزارش باگ (`TEXT_DIRECTION_LTR` + `Gravity.START`).
- **ترجمه ایمن برای React:** مقادیر اصلی را در ساختارهای `WeakMap` (`origText`، `origAttr`، `origDir`، `origChromeDir`) نگهداری می‌کند تا تغییر زنده زبان ابتدا مقادیر اصلی را بازیابی کند. زیرشاخه‌های غیرمتنی جدید DOM به‌صورت همزمان در `MutationObserver` ترجمه می‌شوند (بدون پرش ظاهری)؛ متون عادی با تاخیر `110ms` + `requestAnimationFrame` پردازش می‌شوند.

---

## ۲. قفل برنامه (`AntigravityLockController.kt`، `AntigravityLockStore.kt`)

- **روش‌ها (`app_lock_method`):** `NONE`، `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK` + `DEVICE_CREDENTIAL` در API 30+)، `PIN` (**۴ تا ۸ رقم**)، `PATTERN` (شبکه ۳×۳، **`>= 4` گره یکتا `0..8`**).
- **هش‌کردن:** salt تصادفی ۱۶ بایتی با `SecureRandom` + **`1,000` دور `SHA-256`** (`"$salt:${method}:$secret"`)، مقایسه زمان‌ثابت `MessageDigest.isEqual()`.
- **زمان‌های قفل مجدد (`app_lock_relock_timeout_sec`):** `0` (فوری)، **`15`** (پیش‌فرض)، `60`، `300` ثانیه. با `SystemClock.elapsedRealtime()` اندازه‌گیری می‌شود؛ تغییرات پیکربندی و رفت‌وبرگشت‌های تکی اینتنت خارجی را رد می‌کند.
- **مقابله با حمله جستجوی فراگیر (Brute-force):** **`5` تلاش ناموفق ← `30s` قفل موقت** (تیکر رابط کاربری `500ms`، صفحه‌کلید غیرفعال با شفافیت `alpha=0.45f`).
- **حریم خصوصی در برنامه‌های اخیر (`app_lock_recents_privacy`، پیش‌فرض `false`):** فلگ `WindowManager.LayoutParams.FLAG_SECURE` را تغییر می‌دهد.

---

## ۳. مجوزها و امنیت شبکه

### `AndroidManifest.xml` (۱۴ مجوز + فلگ‌های کلیدی)
- فلگ‌ها: `allowBackup="false"`، `installLocation="internalOnly"`، `supportsRtl="true"`، `requestLegacyExternalStorage="true"`، ویژگی `exported="false"` برای `FileProvider`.
- مجوز خطرناک سفارشی: `com.agy.os.permission.RUN_COMMAND`.
- مجوزها: `ACCESS_NETWORK_STATE`، `INTERNET`، `RECORD_AUDIO`، `MODIFY_AUDIO_SETTINGS`، `POST_NOTIFICATIONS`، `READ_EXTERNAL_STORAGE`، `WRITE_EXTERNAL_STORAGE`، `MANAGE_EXTERNAL_STORAGE`، `WAKE_LOCK`، `VIBRATE`، `FOREGROUND_SERVICE`، `REQUEST_INSTALL_PACKAGES`، `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`، `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`، `antigravity.google`، `accounts.google.com`، `github.com`، `api.github.com`.
- **پیکربندی پایه:** `cleartextTrafficPermitted="true"` با تکیه‌گاه‌های اعتماد CA سیستم (برای فعال بودن `localhost`/`127.0.0.1` و هاب‌های HTTP پیکربندی‌شده توسط کاربر روی LAN/Tailscale/تونل SSH).

---

## ۴. گزارش باگ رمزنگاری‌شده اختیاری (`BugReportManager.kt`، `BugReportPayloadBuilder.kt`)

سیاست کامل: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **به‌صورت پیش‌فرض کاملاً خاموش است** (`agy_bug_reports` / `opt_in_enabled`)، فقط یک بار پس از به‌روزرسانی پرسیده می‌شود و دیگر مزاحمت ایجاد نمی‌کند.
- **صف در انتظار ارسال:** `<noBackupFilesDir>/agy_bug_reports_pending/` (حداکثر `3` snapshot؛ وقفه `24h` به ازای هر اثرانگشت برای خطاهای غیرمرگبار؛ کرش‌ها وقفه را دور می‌زنند).
- **اندپوینت:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`، `read 8s`، بدون ریدایرکت، در صورت فعال بودن از پروکسی محلی Xray عبور می‌کند). سرور گیرنده هیچ IP یا لاگ دسترسی ذخیره نمی‌کند و گزارش‌ها را **پس از ۱۴ روز به‌طور خودکار حذف می‌کند**.
- **رمزنگاری:** JSON با کدگذاری UTF-8 فشرده‌شده با gzip ← **AES-256-GCM** (کلید تصادفی ۳۲ بایتی، IV ۱۲ بایتی، تگ ۱۲۸ بیتی، AAD برابر `"agy-bug-report-v1"`) ← پیچیدن کلید با **RSA-2048 OAEP-SHA-256**. سقف پاکت: **`64 KB`** (سقف استخراج سرور: `256 KB`).
- **دسته‌بندی‌ها:** `crash`، `proxy`، `backup`، `bridge`، `updater`، `cipher`، `hub`، `manual`.
- **اثرانگشت (Fingerprint):** ۱۲ کاراکتر هگز اول از `SHA-256(category|errorClass|topAppFrame)`.
- **سقف‌های طرح داده:** `MAX_LOG_LINES = 240`، هر خط `<= 850` کاراکتر، `message <= 1000`، `user_note <= 1000`، `stacktrace <= 18000` (دیالوگ پیش‌نمایش نمایش را در `6000` کاراکتر کوتاه می‌کند؛ اما JSON کامل آپلود می‌شود).

### تمام ۱۲ Regex پنهان‌سازی
- **مرحله ۱ (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` ← `[REDACTED_PROXY_URI]`، (2) پارامترهای آدرس `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`، (3) هدرهای `Authorization` / `Bearer`، (4) فیلدهای محرمانه JSON (`access_token`، `password`، `privateKey`، `publicKey`، `shortId` و غیره)، (5) مقدار UUID در فیلد `"id"` در JSON، (6) پیشوندهای شناخته‌شده (`ya29.`، `AIza`، `gh[pousr]_`، `sk-`، JWT `eyJ...`)، (7) ایمیل‌ها.
- **مرحله ۲ (`BugReportPayloadBuilder.redactDeep`):** (8) هدرهای `Cookie`/`Set-Cookie`/`X-API-Key`، (9) آدرس‌های عمومی `http(s)://...` ← `[REDACTED_URL]`، (10) آدرس‌های IPv4 ← `[REDACTED_IP]`، (11) ایمیل‌ها، (12) مسیر `/data/(user/\d+|data)/<pkg>/files` ← `<app_files>`.

### فیلتر نویز (`isLikelyNoise`)
خطاهای `crash` یا `manual` را هرگز فیلتر نمی‌کند. خطاهای `CancellationException`، `UnknownHostException`، `ConnectException`، `SocketTimeoutException`، `NoRouteToHostException`، `SocketException`، `InterruptedIOException`، `SSLException`، `IllegalArgumentException` (برای `proxy`/`backup`) و خطاهای مورد انتظار کاربر/دیسک (`enospc`، `permission denied`، `malformed`، `user cancelled` و غیره) را حذف می‌کند.

### بخش‌های تشخیصی `v1.3.3-beta1` داخل `logs[]`
1. **`=== diagnostics ===`:** `abis`، `is64bit`، `hw`/`board`/`soc` (API 31+)، `kernel`، `webviewPkg`/`ver`/`vc`، `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`)، `appHeap`/`disk`، `net` (`wifi`/`cell`/`vpn`/`validated`)، `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`)، `bin` (شامل `k64`/`glibc`/`glibcPatched`/`va39` در `arm7`)، `hubProc` (`pid`، `State`، `VmRSS`، `VmSize`، `Threads`) و `uname -a`.
2. **`=== hub_probe ===`:** `port4400`، مقدار پاک‌سازی‌شده `parsedHubUrl`، ۴ کاوش زنده GET (`127.0.0.1:4400/` و `/main.js` با identity، `localhost:4400/` و `/main.js` با gzip — شامل status، bytes، cl، enc، ms) و `lastDomProbe`.
3. **`=== webview_events ===`** (۵۰ رویداد آخر از بافر حلقوی ۸۰تایی UTC): `PAGE_START`، `PAGE_DONE`، `NET_ERR`، `HTTP_ERR`، `SSL_ERR`، `RENDER_GONE` (`didCrash`، `priorityAtExit`)، `JS_ERR`، `JS_WARN` و `DOM`.
4. **`WEBVIEW_DIAG_JS` (در شروع سند):** تا `25` خطای کنترل‌نشده `error`، بارگذاری ناموفق `<script>`/`<link>` و رویداد `unhandledrejection` را قبل از بوت شدن `/main.js` ضبط می‌کند.
5. **`DOM_PROBE_JS` (در `t+2s` و `t+7s`):** شیء فقط‌خواندنی `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (هرگز شامل متن چت یا توکن نیست).
6. **انتهای لاگ‌ها:** `agy.log` (۵۵ خط)، `agy.log.prev` (۲۰ خط)، `xray.log` (۲۵ خط) و `install.log` (۲۰ خط).

---

## ۵. ناهنجاری‌ها و باگ‌های شناخته‌شده (از بازرسی کد منبع)

1. **`isFaUi()` در `agent_bridge.js`:** در حال حاضر `enablePersianUi` (`norm != "en"`) را بررسی می‌کند، بنابراین زبان‌های غیرانگلیسی و غیرفارسی (`ar`، `he`، `es`، `ru`، `tr`، `hi`، `zh-CN`) ممکن است روی دکمه تزریق‌شده کنترل‌های هدر، کارت تستر میکروفون و گزینه پیوست از گالری متن فارسی نمایش دهند.
2. **کنتراست دیالوگ انتخاب زبان:** گزینه‌های رادیویی ممکن است در حالت تاریک متن تیره روی پس‌زمینه تیره نمایش دهند (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** شناسه‌های `btn_proxy_*`، `sheet_btn_report_bug`، `summary_proxy` و `chevron_proxy` در لیست‌های صریح استایل‌دهی ثانویه جا افتاده‌اند.
4. **حالت جایگزین قدیمی `agent_busy` در WebView:** مسیر جایگزین `window.AntigravityAndroid` گذارهای `agent_busy` را از دست می‌دهد (قفل بیداری خودکار و محافظ مشغولیت خواب بیکاری نیازمند `AntigravityBridge.postMessage` هستند).
5. **عبارت‌های باقاعده (regex) در `persian_bidi.js`:** regexهای پویای نام مدل و کلید اعتبارها در حال حاضر فقط برای `lang === 'fa'` اجرا می‌شوند.
6. **رنگ‌های ترمینال داخلی:** پنجره ترمینال به‌جای `HubThemeSnapshot` از پالت تاریک ثابت استفاده می‌کند.

---

## ۶. عیب‌یابی گام‌به‌گام

- **هاب در ترمینال اجرا می‌شود (`hub_running: true`) اما WebView تاریک و خالی است:**
  1. درون ترمینال داخلی تست کنید:

<div dir="ltr">

```bash
curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
```

</div>

  خروجی مورد انتظار: `200 15879908 ...` (ثابت می‌کند `agy` سالم است!).
  2. دستور `curl -sS --compressed ... http://localhost:4400/main.js` را تست کنید (مشکلات FakeIP در VPN یا gzip را شناسایی می‌کند).
  3. تب‌ها/برنامه‌های سنگین را ببندید (تجزیه فایل `15.9 MB` به نام `main.js` حدود ۸۰ تا ۱۵۰ مگابایت حافظه هیپ V8 مصرف می‌کند).
  4. با خاموش کردن کوتاه VPN، آدرس `127.0.0.1:4400/#t=...` را امتحان کنید یا از نسخه **`v1.3.3-beta1+`** یک گزارش باگ بفرستید تا `webview_events` + `hub_probe` بررسی شوند.
- **قاتل پردازش‌های شبح در اندروید 12+ (`signal 9`):** مرکز کنترل ← `Hub, Logs & Updates` ← **Android 12+ Fix** و دستور کپی‌شده `adb shell` را یک بار اجرا کنید.
- **خطای کرنل ۳۲ بیتی در `arm7`:** دستگاه یک کرنل لینوکس ۳۲ بیتی بوت کرده یا پردازنده واقعاً ۳۲ بیتی (`armv7l`) دارد. باینری بومی `agy.va39` نمی‌تواند اجرا شود.
- **کد خروج `132` (`SIGILL`) در `arm7`:** پردازنده فاقد اتمیک‌های ARMv8.1+ LSE است.
- **خطای FakeIP به شکل `198.18.x.x:0: bind: cannot assign requested address`:** مطمئن شوید `$PREFIX/etc/hosts` و (در `arm7`) `$PREFIX/glibc/etc/hosts` شامل `127.0.0.1 localhost` و `::1 localhost` باشند.
- **خطای JSON قدیمی در Xray:** پروفایل را دوباره وارد کنید تا `flattenLegacyOutbound()` ساختار `vnext`/`servers` را به `settings` مسطح تبدیل کند.
- **خطای 404 برای `android_amd64` در شبیه‌ساز `x86_64`:** طبیعی است — از **هاب ریموت / سفارشی** برای اتصال به `agy --hub` روی سیستم میزبان استفاده کنید.

</div>
