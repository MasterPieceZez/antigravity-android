<div dir="rtl">

# 05 — שפות, אבטחה ואבחון (תיעוד מלא)

[← חשבונות, גיבוי ועדכונים](04-Accounts-Backup-and-Updates.md) | [דף הבית של הוויקי](README.md)

![תצוגה מקדימה של דיווח באג (JSON משמאל לימין)](../assets/he/06-bug-report.webp)

## 1. כל 9 השפות ו-Smart BiDi/RTL (`AntigravityLocaleHelper.kt`, `persian_bidi.js`)

העדפה: `antigravity_prefs` / `app_locale` (`""` = ברירת מחדל של המערכת). מוחל דרך `wrapContext()` (`Locale`, `LocaleList`, `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()`.

### מיפוי משאבים וספירות מחרוזות
- **`en`** → `res/values/` (LTR) — `163` בסיס + `436` ב-`antigravity_strings.xml` = **`599` מחרוזות אנדרואיד**
- **`fa` (فارسی)** → `res/values-fa/` (**RTL**) — **`531`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`ar` (العربية)** → `res/values-ar/` (**RTL**) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`he` (עברית)** → `res/values-iw/` (**RTL**; ‏`normalizeTag` ממפה `he`/`iw`) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`es` (Español)** → `res/values-es/` (LTR) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`ru` (Русский)** → `res/values-ru/` (LTR) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`tr` (Türkçe)** → `res/values-tr/` (LTR) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`hi` (हिन्दी)** → `res/values-hi/` (LTR) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub
- **`zh-CN` (简体中文)** → `res/values-zh-rCN/` (LTR) — **`530`** אנדרואיד + **`1,018`** מפתחות JSON של Hub

### Smart BiDi/RTL ומיקוד גופן (`persian_bidi.js`)
- **גופן אופליין:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`, משקלים `100..900`, `font-display: block`), מוגבל בקפדנות ל-**`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** כך שאותיות לטיניות/קיריליות/עבריות וכו' שומרות על הטיפוגרפיה המקורית שלהן.
- **פרוזה BiDi (`enableBidi`, ברירת מחדל `true`):** `unicode-bidi: plaintext` על פרוזה/שדות קלט + `[data-agy-bidi="1"]`.
- **נעילת LTR מחמירה:** `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;` על `pre, code, kbd, samp, .monaco-editor, .xterm`, diffs, טרמינלים, תגי קיצורים, צבעי hex, יחידות CSS, ותצוגות מקדימות של JSON בדיווחי באג (`TEXT_DIRECTION_LTR` + `Gravity.START`).
- **תרגום בטוח ל-React:** עוקב אחר המקור ב-`WeakMap`s (`origText`, `origAttr`, `origDir`, `origChromeDir`) כך שהחלפת שפה חיה משחזרת קודם את המקור. תתי-עצי DOM חדשים שאינם פרוזה מתורגמים סינכרונית ב-`MutationObserver` (ללא קפיצות); פרוזה מוגבלת ל-`110ms` + `requestAnimationFrame`.

---

## 2. נעילת אפליקציה (`AntigravityLockController.kt`, `AntigravityLockStore.kt`)

- **שיטות (`app_lock_method`):** `NONE`, ‏`BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`, + `DEVICE_CREDENTIAL` ב-API 30+), ‏`PIN` (**4–8 ספרות**), ‏`PATTERN` (רשת 3×3, **`>= 4` צמתים ייחודיים `0..8`**).
- **גיבוב (Hashing):** מלח `SecureRandom` של 16 בתים + **`1,000` סבבים של `SHA-256`** (`"$salt:${method}:$secret"`), השוואת זמן קבוע `MessageDigest.isEqual()`.
- **זמני נעילה מחדש (`app_lock_relock_timeout_sec`):** `0` (מיידי), **`15`** (ברירת מחדל), `60`, `300` שניות. נמדד דרך `SystemClock.elapsedRealtime()`; מדלג על שינויי תצורה ומסלולי intent חיצוני יחיד.
- **צינון כוח גס (Brute-force):** **`5` ניסיונות כושלים → נעילה ל-`30s`** (מונה ממשק כל `500ms`, מקלדת מושבתת ב-`alpha=0.45f`).
- **פרטיות מסך אחרונים (`app_lock_recents_privacy`, ברירת מחדל `false`):** מפעיל/מכבה `WindowManager.LayoutParams.FLAG_SECURE`.

---

## 3. הרשאות ואבטחת רשת

### `AndroidManifest.xml` (14 הרשאות + דגלים עיקריים)
- דגלים: `allowBackup="false"`, `installLocation="internalOnly"`, `supportsRtl="true"`, `requestLegacyExternalStorage="true"`, `FileProvider` עם `exported="false"`.
- הרשאה מסוכנת מותאמת אישית: `com.agy.os.permission.RUN_COMMAND`.
- הרשאות: `ACCESS_NETWORK_STATE`, `INTERNET`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, `api.github.com`.
- **תצורת בסיס:** `cleartextTrafficPermitted="true"` עם עוגני אמון של רשויות האישורים של המערכת (מאפשר `localhost`/`127.0.0.1` ו-HTTP Hubs שהמשתמש הגדיר ב-LAN/Tailscale/מנהרת SSH).

---

## 4. דיווח באגים מוצפן בהסכמה מראש (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

מדיניות מלאה: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **כבוי לחלוטין כברירת מחדל** (`agy_bug_reports` / `opt_in_enabled`), נשאל פעם אחת בעדכון ולעולם לא מציק שוב.
- **תור המתנה:** `<noBackupFilesDir>/agy_bug_reports_pending/` (מקסימום `3` snapshots; צינון `24h` לכל טביעת אצבע עבור שגיאות לא-קטלניות; קריסות עוקפות צינון).
- **נקודת קצה:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`, `read 8s`, ללא הפניות, מנתב דרך פרוקסי Xray מקומי אם רץ). המקלט שומר אפס כתובות IP/לוגי גישה ו**מוחק אוטומטית לאחר 14 יום**.
- **הצפנה:** gzip UTF-8 JSON → **AES-256-GCM** (מפתח אקראי 32 בתים, IV של 12 בתים, תג 128 סיביות, AAD `"agy-bug-report-v1"`) → המפתח עטוף עם **RSA-2048 OAEP-SHA-256**. תקרת מעטפה: **`64 KB`** (תקרת פריסה בשרת: `256 KB`).
- **קטגוריות:** `crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`.
- **טביעת אצבע:** 12 התווים ההקסדצימליים הראשונים של `SHA-256(category|errorClass|topAppFrame)`.
- **תקרות סכמה:** `MAX_LOG_LINES = 240`, שורה `<= 850` תווים, `message <= 1000`, `user_note <= 1000`, `stacktrace <= 18000` (דיאלוג התצוגה המקדימה קוטע תצוגה ב-`6000` תווים; ה-JSON המלא עדיין מועלה).

### כל 12 ביטויי ה-Regex לצנזור
- **שלב 1 (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`, (2) פרמטרי URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`, (3) כותרות `Authorization` / `Bearer`, (4) שדות סוד ב-JSON (`access_token`, `password`, `privateKey`, `publicKey`, `shortId` וכו'), (5) `"id"` מסוג UUID ב-JSON, (6) קידומות מוכרות (`ya29.`, `AIza`, `gh[pousr]_`, `sk-`, JWT `eyJ...`), (7) כתובות אימייל.
- **שלב 2 (`BugReportPayloadBuilder.redactDeep`):** (8) כותרות `Cookie`/`Set-Cookie`/`X-API-Key`, (9) כתובות כלליות `http(s)://...` → `[REDACTED_URL]`, (10) כתובות IPv4 → `[REDACTED_IP]`, (11) כתובות אימייל, (12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`.

### מסנן רעשים (`isLikelyNoise`)
לעולם לא מסנן `crash` או `manual`. משמיט `CancellationException`, `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `NoRouteToHostException`, `SocketException`, `InterruptedIOException`, `SSLException`, `IllegalArgumentException` (עבור `proxy`/`backup`), ושגיאות משתמש/דיסק צפויות (`enospc`, `permission denied`, `malformed`, `user cancelled` וכו').

### סעיפי אבחון של `v1.3.3-beta1` בתוך `logs[]`
1. **`=== diagnostics ===`:** `abis`, `is64bit`, `hw`/`board`/`soc` (API 31+), `kernel`, `webviewPkg`/`ver`/`vc`, `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`), `appHeap`/`disk`, `net` (`wifi`/`cell`/`vpn`/`validated`), `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`), `bin` (כולל `k64`/`glibc`/`glibcPatched`/`va39` ב-`arm7`), `hubProc` (`pid`, `State`, `VmRSS`, `VmSize`, `Threads`), `uname -a`.
2. **`=== hub_probe ===`:** `port4400`, `parsedHubUrl` מסונן, 4 בדיקות GET חיות (`127.0.0.1:4400/` ו-`/main.js` במצב identity, `localhost:4400/` ו-`/main.js` במצב gzip — סטטוס, בתים, cl, enc, ms), `lastDomProbe`.
3. **`=== webview_events ===`** (50 אחרונים מתוך חוצץ מעגלי UTC של 80): `PAGE_START`, `PAGE_DONE`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `RENDER_GONE` (`didCrash`, `priorityAtExit`), `JS_ERR`, `JS_WARN`, `DOM`.
4. **`WEBVIEW_DIAG_JS` (בתחילת המסמך):** לוכד עד `25` אירועי `error` שלא נתפסו, `<script>`/`<link>` שנכשלו, ואירועי `unhandledrejection` לפני ש-`/main.js` עולה.
5. **`DOM_PROBE_JS` (`t+2s` ו-`t+7s`):** קריאה בלבד `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (לעולם לא טקסט צ'אט או טוקנים).
6. **זנבות לוגים:** `agy.log` (55 שורות), `agy.log.prev` (20 שורות), `xray.log` (25 שורות), `install.log` (20 שורות).

---

## 5. מוזרויות ובאגים ידועים (מביקורת קוד המקור)

1. **`isFaUi()` ב-`agent_bridge.js`:** בודק כרגע את `enablePersianUi` (`norm != "en"`), כך ששפות שאינן אנגלית ואינן פרסית (`ar`, `he`, `es`, `ru`, `tr`, `hi`, `zh-CN`) עלולות להציג טקסט פרסי בכפתור הבקרות המוזרק בכותרת, בכרטיס בודק המיקרופון, ובפריט הצירוף מהגלריה.
2. **ניגודיות דיאלוג בחירת שפה:** פריטי רדיו עלולים להציג טקסט כהה על רקע כהה במצב כהה (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** `btn_proxy_*`, `sheet_btn_report_bug`, `summary_proxy`, ו-`chevron_proxy` חסרים מרשימות המזהים המפורשות של עיצוב משני.
4. **Fallback ישן של `agent_busy` ב-WebView:** ה-fallback של `window.AntigravityAndroid` משמיט מעברי `agent_busy` (נעילת התעוררות אוטומטית והגנת עסוק בשינה בחוסר פעילות דורשות `AntigravityBridge.postMessage`).
5. **ביטויי regex ב-`persian_bidi.js`:** ביטויי ה-regex הדינמיים של שם מודל ומתג קרדיטים רצים כרגע רק עבור `lang === 'fa'`.
6. **צבעי הטרמינל המובנה:** שכבת הטרמינל משתמשת בפלטה כהה מקודדת קשיח ולא ב-`HubThemeSnapshot`.

---

## 6. פתרון תקלות שלב אחר שלב

- **ה-Hub רץ בטרמינל (`hub_running: true`), אבל ה-WebView ריק וכהה:**
  1. בדקו בתוך הטרמינל המובנה:

<div dir="ltr">

```bash
curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
```

</div>

     תוצאה צפויה: `200 15879908 ...` (מוכיח ש-`agy` תקין!).
  2. בדקו `curl -sS --compressed ... http://localhost:4400/main.js` (תופס בעיות FakeIP VPN / gzip).
  3. סגרו לשוניות/אפליקציות כבדות (פענוח `main.js` בגודל `15.9 MB` צורך כ-80–150 MB מערימת V8).
  4. נסו `127.0.0.1:4400/#t=...` עם VPN כבוי לרגע, או שלחו דיווח באג מגרסת **`v1.3.3-beta1+`** כדי לבחון את `webview_events` + `hub_probe`.
- **הורג התהליכים הרפאים של אנדרואיד 12+ (`signal 9`):** מרכז בקרה ← `Hub, Logs & Updates` ← **Android 12+ Fix** והריצו את פקודת ה-`adb shell` שהועתקה פעם אחת.
- **שגיאת קרנל 32 סיביות ב-`arm7`:** המכשיר עלה עם קרנל לינוקס 32 סיביות או בעל מעבד 32 סיביות אמיתי (`armv7l`). הקובץ המקורי `agy.va39` לא יכול לרוץ.
- **קוד יציאה `132` ב-`arm7` (`SIGILL`):** למעבד חסרות הוראות אטומיות ARMv8.1+ LSE.
- **שגיאת FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** ודאו ש-`$PREFIX/etc/hosts` וב-`arm7` גם `$PREFIX/glibc/etc/hosts` מכילים `127.0.0.1 localhost` ו-`::1 localhost`.
- **שגיאת JSON ישן של Xray:** ייבאו מחדש את הפרופיל כדי ש-`flattenLegacyOutbound()` ימיר את `vnext`/`servers` ל-`settings` שטוחים.
- **שגיאת 404 של `android_amd64` באמולטור `x86_64`:** צפוי — השתמשו ב-**Remote / Custom Hub** כדי להצביע על `agy --hub` מארח.

</div>
