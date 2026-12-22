<div dir="rtl">

# 02 — الواجهة ومركز التحكم والطرفية (المرجع الكامل)

[→ البنية والإعداد](01-Architecture-and-Setup.md) | [الرئيسية](README.md) | [التالي: وكيل V2Ray ومركز Hub البعيد ←](03-V2Ray-Proxy-and-Remote-Hub.md)

![نظرة عامة على مركز التحكم](../assets/ar/02-control-center.webp)

## 1. مركز التحكم (`ControlCenterSheetController.kt`)

ورقة سفلية `BottomSheetDialog` مثبّتة على ارتفاع **82%** من الشاشة (`STATE_EXPANDED`، قابلة للسحب، `skipCollapsed = true`)، تتلوّن حياً عبر `HubThemeSnapshot.load(activity)`. تحتوي على **7 أقسام مستقلة قابلة للطي** (لا تُغلق الأقسام المجاورة تلقائياً) مع دوران متحرك للسهم (`0°↔180°`) وتمرير تلقائي لطيف. بينما تكون `BackupRestoreEngine.isBusy()` صحيحة، يُفتح القسم 7 تلقائياً. يعمل الاستطلاع الحي كل **5 ثوانٍ** (`AntigravityResourceMonitor.capture`).

### الترويسة والإجراءات السريعة والتذييل
- **أسطر الحالة:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`؛ `Antigravity Hub (4400): Online` / `Offline` (أو `Remote Hub: Online/Offline (<origin>)`)؛ `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **صف واحد للإجراءات السريعة:** `Reload` (`sheet_btn_reload`)، `Restart` (`sheet_btn_restart`)، `Terminal` (`sheet_btn_terminal`)، `Files` (`sheet_btn_browse_files`).
- **التذييل:** `Donate (Gram / TON)` (`sheet_btn_donate` ← ينسخ عنوان المحفظة / يفتح الرابط)، `Antigravity v<ver> • What's New` (`sheet_txt_app_version` ← حوار سجل التغييرات).

### جميع الأقسام القابلة للطي الـ 7 (كل زر ومفتاح تبديل ومفتاح تفضيل)

1. **`الحسابات والحصة` (`header_accounts`)**
   - عرض البريد النشط (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - صفوف الحسابات المحفوظة (`sheet_accounts_list`): بريد إلكتروني معزول بـ LTR (`\u200E`)، الحالة `Active` أو وقت التهدئة المتبقي (`Xm left` / `Xh Ym left`)، زر `Switch`، وزر `✕` للحذف مع حوار تأكيد.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (الافتراضي `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (الافتراضي `false`؛ تفعيله يفتح حوار إخلاء مسؤولية صريح ويرتد عند الرفض؛ تعطيله يغلق الورقة فوراً).

2. **`العرض واللغة` (`header_display`)**
   - `row_app_language` — 10 خيارات: `System`، `English`، `فارسی`، `Русский`، `简体中文`، `العربية`، `Español`، `Türkçe`، `עברית`، `हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (الافتراضي `true`، ويكتب أيضاً `bidi_rtl_user_override = !checked`).
   - `switch_floating_pill` — `use_floating_pill` (الافتراضي `false`؛ يبدّل بين زر الشريط العلوي والفقاعة القابلة للسحب).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (الافتراضي `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`، النطاق **`75%–150%`**، الخطوة **`5%`** (16 خطوة)، الافتراضي **`100%`**.

3. **`الأمان وقفل التطبيق` (`header_security`)**
   - `row_lock_mode` — `Off`، `Biometric` (يظهر فقط عند توفره مع بديل اعتماد الجهاز)، `Numeric PIN`، `Pattern Lock` (جميع التغييرات تتحقق من القفل الحالي أولاً).
   - `row_lock_timeout` (يُخفى عند `NONE`) — `Immediate` (`0s`)، `15 seconds` (الافتراضي)، `1 minute` (`60s`)، `5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (الافتراضي `true`، يظهر لـ PIN/Pattern عند توفر عتاد حيوي).
   - `sheet_btn_change_credential` (لـ PIN/Pattern فقط) و`sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (الافتراضي `false`، يبدّل `FLAG_SECURE`).

4. **`الطاقة وتنبيهات الوكيل` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (الافتراضي `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (الافتراضي `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (الافتراضي `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (الافتراضي), 30, 60]`** دقيقة (متزامن مع `idle_sleep_enabled`).
   - `switch_notify_done` — `notify_agent_done` (الافتراضي `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (الافتراضي `false`).
   - `sheet_btn_test_notif` — يرسل إشعاراً تجريبياً.

5. **`V2Ray / الوكيل` (`header_proxy`)** — راجع [الفصل 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`، `btn_proxy_install_core` / Update Core، `btn_proxy_import_core`، `btn_proxy_paste`، `btn_proxy_scan_qr`، `btn_proxy_sub`، `btn_proxy_ping` (نقر = قياس النشط أو الدفعة إن كان متوقفاً؛ **ضغط مطوّل** = قياس جميع الملفات، اختيار الأسرع، وإعادة التشغيل)، `list_proxy_profiles` (نقر = تحديد؛ ضغط مطوّل = نسخ URI / إعادة تسمية / اختبار الكل والفرز حسب الأسرع / إزالة غير القابلة للوصول؛ `✕` = حذف).
   - 4 مفاتيح لنطاق التوجيه: `switch_proxy_scope_hub`، `switch_proxy_scope_downloads`، `switch_proxy_scope_webview`، `switch_proxy_scope_terminal`.

6. **`Hub والسجلات والتحديثات` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`، `sheet_btn_logs`، `sheet_btn_clear_cache`، `sheet_btn_check_update`، `sheet_btn_reinstall_cli` (مع حوار تأكيد)، `sheet_btn_phantom_fix` (ينسخ `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"`)، `sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`، الافتراضي `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`، الافتراضي `false`).
   - `sheet_btn_report_bug` — يفتح حوار معاينة وإرسال تقرير الخطأ الشفاف.

7. **`النسخ الاحتياطي والاستعادة دون إنترنت` (`header_backup`)** — راجع [الفصل 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`، `sheet_btn_backup_packages`، `sheet_btn_backup_workspace`، `sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`، الافتراضي `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`، الافتراضي `false`).
   - `sheet_btn_restore` + شريط التقدم ونص الحالة وزر `Cancel`.

![قسم النسخ الاحتياطي والتحديثات](../assets/ar/05-backup-updates.webp)

---

## 2. الفقاعة العائمة (`FloatingPillController.kt`)

- **التفضيلات (`antigravity_prefs`):** `pill_x_frac` (الافتراضي `1f` = الحافة اليمنى)، `pill_y_frac` (الافتراضي `0.5f`)، `pill_collapsed` (الافتراضي `false`).
- **الإجراءات:** النقر يفتح مركز التحكم؛ **الضغط المطوّل** يفتح قائمة الإجراءات السريعة؛ زر السهم يبدّل حالة الطي (`‹`/`›`).
- **السحب والالتصاق بالحافة:** يتفعل بعد تجاوز `scaledTouchSlop`، يكبر إلى `1.04f`، يُحصر داخل مساحة العرض، يلتصق أفقياً بأقرب حافة (`200ms` بتباطؤ؛ هامش `6dp` مطوية / `10dp` موسعة)، يحفظ `y_frac` ضمن `[0.05f, 0.92f]`. الشفافية عند السكون `0.92f` موسعة / `0.72f` مطوية. يسجّل حدوده الكاملة عبر `setSystemGestureExclusionRects` لمنع إيماءة الرجوع الجانبية في Android من خطف السحب.
- **تحوّل الترويسة إلى فقاعة:** حركة تكبير `0.84f→1f` (`220ms`) عند الإظهار، وتقليص إلى `0.28f` (`260ms`) نحو زر الترويسة عند الإخفاء.

---

## 3. الطرفية المدمجة متعددة التبويبات ولوحة المفاتيح الفعلية

![الطرفية المدمجة متعددة التبويبات](../assets/ar/07-terminal.webp)

- **حجم الخط (`term_text_size`):** الافتراضي **`28`**، النطاق **`16–56`**. أزرار الشريط تغيّر بمقدار `±3`؛ التكبير بالقرص يُحصر ضمن `[0.5f, 2.0f]`.
- **12 مفتاحاً إضافياً:** `ESC`، `TAB`، `CTRL` (لاصق/ثابت)، `ALT` (لاصق/ثابت)، `↑`، `↓`، `←`، `→`، `/`، `-`، `|`، `~`.
- **شريط الأدوات:** `Paste`، `Clear` (يرسل Ctrl+L `\u000c`)، تصغير، تكبير، إغلاق، تبويب جديد (`%d: <title>`، أقصى 14 محرفاً).
- **دورة حياة التبويب:** الجلسات التي تخرج بنظافة بالرمز `0` أو `130` تُزال تلقائياً؛ أما رموز الخروج غير الصفرية فتبقى مفتوحة (اضغط `ENTER` لإعادة التشغيل).
- **اختصارات لوحة المفاتيح الفعلية (`AntigravityKeyboardHandler.kt`، Ctrl فقط بدون Alt/Shift):**
  - ``Ctrl + ` `` — تبديل الطرفية (يعمل داخل الطرفية أيضاً)
  - `Ctrl + K` — فتح مركز التحكم
  - `Ctrl + R` — إعادة تحميل واجهة Hub
  - `Ctrl + =` / `+` — تكبير · `Ctrl + -` — تصغير · `Ctrl + 0` — إعادة ضبط التكبير

---

## 4. جسر `AntigravityJsBridge` (`agent_bridge.js`)

يفضّل الجسر المقيد بالأصل `window.AntigravityBridge.postMessage(...)` (البديل: `window.AntigravityAndroid.*`):
- **ذاكرة بيانات Blob الوصفية:** يؤخر `URL.revokeObjectURL` بمقدار `10s` بعد النقر؛ يخزن البيانات الوصفية (يُقلّم عند 64 مدخلاً / 5 دقائق) كي تحتفظ تنزيلات blob بأسماء الملفات الصحيحة.
- **حارس استئناف البث (`__agyNotifyHostResume`):** العودة بعد إخفاء لمدة `>= 2500ms` (أو استدعاء مضيف `>= 1500ms`) تطلق أحداث `online`/`focus`/`visibilitychange`؛ لا يعيد التحميل إلا إن كان في منتصف بث مع 3.5 ثانية من انعدام نشاط DOM وعدم وجود نص مسودة (تهدئة `20s`).
- **اكتشاف انشغال/انتهاء الوكيل:** يراقب `[aria-busy="true"]` وأزرار Stop المرئية؛ يطلق `agent_done` بعد تشغيلات `>= 2500ms` بمجرد الخمول لمدة `>= 2200ms` (تهدئة الإشعار `5s`).
- **اكتشاف الحصة والمنطقة:** يغلف `fetch`/`XHR` فقط (يقرأ حتى `64 KB` عند الأخطاء، و`16 KB` عند OK JSON، تهدئة `15s`)؛ يميز حظر موقع IP (`"user location is not supported"`) عن استجابات عدم أهلية الحساب.
- **لقطة السمة:** مراقب مؤجّل (`250ms+`) لعنصري `<html>`/`<body>`؛ يستخلص الألوان لـ `HubThemeSnapshot`.
- **زر التحكم في الترويسة (`#agy-header-controls-btn`):** يُركَّب بجانب أزرار الشريط العلوي لـ Hub عند إيقاف وضع الفقاعة العائمة.
- **مختبِر الميكروفون المدمج (`#agy-mic-tester-card`):** مقياس حي عبر `AudioContext` `AnalyserNode` + `MediaRecorder` (`audio/webm;codecs=opus` والبديل `audio/webm`) مع **توقف تلقائي بعد 10s** وتشغيل المقطع.
- **عنصر إرفاق من المعرض:** يحقن `"Photos & Gallery"` داخل قوائم الرفع، ويضبط `accept="image/*"` مؤقتاً لمدة `300–350ms`.
- **إيماءة السحب إلى المشاريع:** مستمع لمس في مرحلة الالتقاط (`dx >= 85px`، `dt <= 650ms`، يتجاهل `clientX < 28px` لحماية إيماءة الرجوع الجانبية وحقول الإدخال/الشيفرة/الفروقات).
- **لصق الصور (`buildPasteImageJs`):** يفك Base64 ← `File` ← `DataTransfer` ← يطلق `ClipboardEvent('paste')`.

---

## 5. التعامل مع الملفات وصندوق المشاركة ونوافذ WebView المنبثقة

### الحدود وتصغير الصور (`AntigravityFileHelper.kt`)
- **سقف تنزيل Base64 / `blob:`:** `25 MB` (يُبث بقطع 64 KB).
- **سقف تنزيل HTTP المحلي:** `250 MB`.
- **سقف الصور الملصقة:** `15 MB`؛ الصور الأكبر من `> 2048px` (غير GIF) تُصغّر إلى `2048px` (`1536px` على الأجهزة منخفضة الذاكرة، JPEG q90).
- **سلامة أسماء الملفات:** فك ترميز RFC 5987 `filename*=...`، الحفاظ على Unicode/RTL، إزالة محارف التنقل والتحكم، حد أقصى `120` محرفاً، لواحق فريدة ` (1)`..` (9999)` مع الحفاظ على `.tar.zst`.
- **إصلاح MIME بالبايتات السحرية:** يكتشف PDF، PNG، JPEG، GIF، WebP، ZIP، ZST، GZIP، SVG، HTML؛ ويزيل لواحق `.bin` الزائفة.
- **سلسلة بدائل التنزيل:** مجلد `Downloads/` العام (عند توفر إذن الكتابة) ← `MediaStore.Downloads` في Android 10+ (`IS_PENDING=1→0`) ← مجلد `Downloads/` الخاص بالتطبيق على التخزين الخارجي.
- **قائمة المشاركة (`TermuxOpenReceiver.java`):** تحفظ الملفات المشتركة في `~/storage/shared/Download/AntigravityInbox/` (أو `~/inbox/` بدون وصول عام). يتحقق `ContentProvider` من المسارات القانونية تحت مجلدات الملفات/التخزين ويفرض القراءة فقط لملفات الخصائص.

### أمان نوافذ WebView المنبثقة (`WebViewPopupHelper.kt`)
- المقاس `94% × 88%` مع شريط `Browser` + `✕`؛ `allowFileAccess=false`، `allowContentAccess=false`، `MIXED_CONTENT_NEVER_ALLOW`، يزيل `; wv)` / `Version/4.0 `.
- يعيد توجيه روابط Hub الموثوقة إلى WebView الرئيسي؛ يحجب المخططات غير `http`/`https`/`about`؛ ويسمح بنوافذ OAuth والإضافات (`linear.app`، `github.com`، `slack.com`، `notion.so`، `figma.com`، `vercel.com`، `gitlab.com`، `atlassian.com`، `jira.com`، `accounts.google.com`، `apis.google.com`).

---

## 6. السكون عند الخمول وأقفال التنبيه والإشعارات والمربعات ومزامنة السمة

- **السكون عند الخمول (`AntigravityBackgroundController.kt`):** يوقف Hub المحلي **و**وكيل Xray عندما يتحقق `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (الافتراضي `15 min`). وتيرة الاستطلاع: `60s` بعيد، `30s` في المقدمة خامل / `5s` في المقدمة مشغول، `60s`/`120s` في الخلفية متوقف، `min(60s, remaining)` في الخلفية منتظر.
- **أقفال التنبيه (Wake Locks):** القفل التلقائي (`auto_cpu_wakelock`، الافتراضي `true`) يحتفظ بـ `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` فقط أثناء انشغال الوكيل؛ القفل اليدوي (`cpu_wakelock`، الافتراضي `false`) مستقل.
- **الإشعارات (`AntigravityNotifier.kt`):** قناة واحدة `antigravity_agent_done` (`IMPORTANCE_HIGH`، الاهتزاز مفعّل)؛ معرّفات دوّارة `4402..4417` لاكتمال المهام، والمعرّف `4418` لروابط تسجيل الدخول (يتجاهل مفاتيح التبديل).
- **مربعات الإعدادات السريعة:**
  - `AntigravityTileService` (`Antigravity Hub`) — يفتح التطبيق أو يرسل `ACTION_STOP_SERVICE`.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — يبدّل وكيل Xray (`startWithFailover`) أو يفتح مركز التحكم إن كان النواة/الملف مفقوداً.
- **مزامنة السمة (`HubThemeSnapshot.kt`):** يشتق `isDark` من سطوع `surfaceBg` (`<0.5`)؛ يفرض نسب التباين (`>=7.0` أساسي، `>=4.5` ثانوي، تشبّع لوني `>=35` للون التمييز والبديل `#3B82F6`).
- **الأيقونة المتناغمة في Android 13+:** `ic_antigravity_monochrome.xml` مرتبطة عبر `<monochrome>` في ملفي الأيقونة التكيفية XML.
- **مراقب الموارد:** PSS للتطبيق بالميغابايت، RSS لـ Hub بالميغابايت (`/proc/<hub.pid>/status`)، وإصدار `agy --version` مخزّن مؤقتاً (مهلة 2s).

</div>
