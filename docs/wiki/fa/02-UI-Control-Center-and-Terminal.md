<div dir="rtl">

# ۰۲ — رابط کاربری، مرکز کنترل و ترمینال (مرجع کامل)

[→ معماری و راه‌اندازی](01-Architecture-and-Setup.md) | [صفحه اصلی ویکی](README.md) | [بعدی: پروکسی V2Ray و هاب ریموت ←](03-V2Ray-Proxy-and-Remote-Hub.md)

![نمای کلی مرکز کنترل](../assets/fa/02-control-center.webp)

## ۱. مرکز کنترل (`ControlCenterSheetController.kt`)

یک `BottomSheetDialog` لنگرشده روی **۸۲٪** ارتفاع صفحه‌نمایش (`STATE_EXPANDED`، قابل کشیدن، `skipCollapsed = true`) که به‌صورت زنده از طریق `HubThemeSnapshot.load(activity)` تم‌بندی می‌شود. شامل **۷ آکاردئون مستقل بازشونده** است (باز کردن یکی، بقیه را به‌صورت خودکار نمی‌بندد) با چرخش انیمیشنی شورون (`0°↔180°`) و اسکرول خودکار نرم. وقتی `BackupRestoreEngine.isBusy()` فعال است، بخش ۷ به‌صورت خودکار باز می‌شود. پایش زنده هر **۵ ثانیه** اجرا می‌شود (`AntigravityResourceMonitor.capture`).

### هدر، عملیات سریع و فوتر
- **ردیف‌های وضعیت:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`؛ `Antigravity Hub (4400): Online` / `Offline` (یا `Remote Hub: Online/Offline (<origin>)`)؛ `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **عملیات سریع تک‌ردیفه:** `Reload` (`sheet_btn_reload`)، `Restart` (`sheet_btn_restart`)، `Terminal` (`sheet_btn_terminal`)، `Files` (`sheet_btn_browse_files`).
- **فوتر:** `Donate (Gram / TON)` (`sheet_btn_donate` → آدرس کیف پول را کپی کرده / URI را باز می‌کند)، `Antigravity v<ver> • What's New` (`sheet_txt_app_version` → دیالوگ لیست تغییرات).

### تمام ۷ بخش آکاردئون (هر دکمه، کلید و کلید ترجیحات)

1. **`Accounts & Quota` (`header_accounts`)**
   - نمایش ایمیل فعال (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - ردیف‌های حساب‌های ذخیره‌شده (`sheet_accounts_list`): ایمیل ایزوله‌شده LTR (`\u200E`)، وضعیت `Active` یا زمان باقی‌مانده دوره استراحت (`Xm left` / `Xh Ym left`)، دکمه `Switch`، و دکمه حذف `✕` با دیالوگ تایید.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (پیش‌فرض `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (پیش‌فرض `false`؛ فعال‌سازی آن دیالوگ صریح سلب مسئولیت را باز می‌کند و در صورت رد شدن برمی‌گردد؛ غیرفعال‌سازی بلافاصله شیت را می‌بندد).

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — ۱۰ گزینه: `System`، `English`، `فارسی`، `Русский`، `简体中文`، `العربية`، `Español`، `Türkçe`، `עברית`، `हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (پیش‌فرض `true`، همچنین `bidi_rtl_user_override = !checked` را می‌نویسد).
   - `switch_floating_pill` — `use_floating_pill` (پیش‌فرض `false`؛ بین دکمه نوار بالایی و دکمه شناور قابل کشیدن جابه‌جا می‌شود).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (پیش‌فرض `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`، بازه **`75%–150%`**، گام **`5%`** (۱۶ گام)، پیش‌فرض **`100%`**.

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`، `Biometric` (فقط در صورت در دسترس بودن با پشتیبان اعتبارنامه دستگاه نمایش داده می‌شود)، `Numeric PIN`، `Pattern Lock` (تمام تغییرات ابتدا قفل فعلی را تایید می‌کنند).
   - `row_lock_timeout` (در حالت `NONE` مخفی است) — `Immediate` (`0s`)، `15 seconds` (پیش‌فرض)، `1 minute` (`60s`)، `5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (پیش‌فرض `true`، برای PIN/Pattern وقتی سخت‌افزار بیومتریک موجود است نمایش داده می‌شود).
   - `sheet_btn_change_credential` (فقط برای PIN/Pattern) و `sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (پیش‌فرض `false`، فلگ `FLAG_SECURE` را تغییر می‌دهد).

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (پیش‌فرض `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (پیش‌فرض `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (پیش‌فرض `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: مقادیر **`[0 (Off), 5, 15 (پیش‌فرض), 30, 60]`** دقیقه (همگام با `idle_sleep_enabled`).
   - `switch_notify_done` — `notify_agent_done` (پیش‌فرض `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (پیش‌فرض `false`).
   - `sheet_btn_test_notif` — یک نوتیفیکیشن آزمایشی ارسال می‌کند.

5. **`V2Ray / Proxy` (`header_proxy`)** — به [فصل ۰۳](03-V2Ray-Proxy-and-Remote-Hub.md) مراجعه کنید
   - `switch_proxy_enabled`، `btn_proxy_install_core` / به‌روزرسانی هسته، `btn_proxy_import_core`، `btn_proxy_paste`، `btn_proxy_scan_qr`، `btn_proxy_sub`، `btn_proxy_ping` (ضربه کوتاه = پینگ نود فعال یا دسته‌ای در صورت توقف؛ **فشار طولانی** = پینگ دسته‌ای همه، انتخاب سریع‌ترین و راه‌اندازی مجدد)، `list_proxy_profiles` (ضربه کوتاه = انتخاب؛ فشار طولانی = کپی URI / تغییر نام / تست همه و مرتب‌سازی بر اساس سریع‌ترین / حذف غیرقابل دسترس‌ها؛ `✕` = حذف).
   - ۴ کلید محدوده مسیریابی: `switch_proxy_scope_hub`، `switch_proxy_scope_downloads`، `switch_proxy_scope_webview`، `switch_proxy_scope_terminal`.

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`، `sheet_btn_logs`، `sheet_btn_clear_cache`، `sheet_btn_check_update`، `sheet_btn_reinstall_cli` (با دیالوگ تایید)، `sheet_btn_phantom_fix` (دستور `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"` را کپی می‌کند)، `sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`، پیش‌فرض `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`، پیش‌فرض `false`).
   - `sheet_btn_report_bug` — دیالوگ شفاف پیش‌نمایش و ارسال گزارش باگ را باز می‌کند.

7. **`Offline Backup & Restore` (`header_backup`)** — به [فصل ۰۴](04-Accounts-Backup-and-Updates.md) مراجعه کنید
   - `sheet_btn_backup_full`، `sheet_btn_backup_packages`، `sheet_btn_backup_workspace`، `sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`، پیش‌فرض `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`، پیش‌فرض `false`).
   - `sheet_btn_restore` + نوار پیشرفت، متن وضعیت و دکمه `Cancel`.

![بخش پشتیبان‌گیری و به‌روزرسانی](../assets/fa/05-backup-updates.webp)

---

## ۲. دکمه شناور متغیر / Floating Pill (`FloatingPillController.kt`)

- **ترجیحات (`antigravity_prefs`):** `pill_x_frac` (پیش‌فرض `1f` = لبه راست)، `pill_y_frac` (پیش‌فرض `0.5f`)، `pill_collapsed` (پیش‌فرض `false`).
- **عملیات:** ضربه کوتاه مرکز کنترل را باز می‌کند؛ **فشار طولانی** منوی عملیات سریع را باز می‌کند؛ دکمه شورون وضعیت جمع‌شده (`‹`/`›`) را تغییر می‌دهد.
- **کشیدن و چسبیدن به لبه:** فراتر از `scaledTouchSlop` فعال می‌شود، تا `1.04f` بزرگ می‌شود، در داخل محدوده صفحه‌نمایش نگه داشته می‌شود، به‌صورت افقی به نزدیک‌ترین لبه می‌چسبد (انیمیشن `200ms` با کاهش شتاب؛ حاشیه `6dp` در حالت جمع‌شده / `10dp` در حالت باز)، مقدار `y_frac` را در بازه `[0.05f, 0.92f]` ذخیره می‌کند. شفافیت در حالت سکون `0.92f` (باز) / `0.72f` (جمع‌شده). محدوده کامل `setSystemGestureExclusionRects` را ثبت می‌کند تا ژست بازگشت لبه اندروید کشیدن دکمه را ندزدد.
- **تغییر شکل هدر به پیل (Morph):** در هنگام نمایش با مقیاس `0.84f→1f` (`220ms`) ظاهر می‌شود و در هنگام مخفی شدن به `0.28f` (`260ms`) کوچک شده و به سمت دکمه هدر حرکت می‌کند.

---

## ۳. ترمینال داخلی چندتبه‌ای و صفحه‌کلید سخت‌افزاری

![ترمینال داخلی چندتبه‌ای](../assets/fa/07-terminal.webp)

- **زوم فونت (`term_text_size`):** پیش‌فرض **`28`**، بازه **`16–56`**. دکمه‌های نوار ابزار با گام `±3` تغییر می‌دهند؛ زوم با دو انگشت (pinch) مقیاس را در `[0.5f, 2.0f]` محدود می‌کند.
- **۱۲ کلید کمکی:** `ESC`، `TAB`، `CTRL` (چسبنده/sticky)، `ALT` (چسبنده/sticky)، `↑`، `↓`، `←`، `→`، `/`، `-`، `|`، `~`.
- **نوار ابزار:** `Paste`، `Clear` (ارسال Ctrl+L برابر `\u000c`)، کوچک‌نمایی، بزرگ‌نمایی، بستن، تب جدید (`%d: <title>`، حداکثر ۱۴ کاراکتر).
- **چرخه حیات تب:** نشست‌هایی که با کد `0` یا `130` به‌تمیزی خارج شوند خودکار حذف می‌شوند؛ خروج با کد غیرصفر باز می‌ماند (برای راه‌اندازی مجدد `ENTER` بزنید).
- **میانبرهای صفحه‌کلید سخت‌افزاری (`AntigravityKeyboardHandler.kt`، فقط Ctrl، بدون Alt/Shift):**
  - ``Ctrl + ` `` — تغییر وضعیت ترمینال (درون ترمینال هم کار می‌کند)
  - `Ctrl + K` — باز کردن مرکز کنترل
  - `Ctrl + R` — بارگذاری مجدد رابط هاب
  - `Ctrl + =` / `+` — بزرگ‌نمایی · `Ctrl + -` — کوچک‌نمایی · `Ctrl + 0` — بازنشانی زوم

---

## ۴. `AntigravityJsBridge` (`agent_bridge.js`)

مکانیزم `window.AntigravityBridge.postMessage(...)` محدود به origin را ترجیح می‌دهد (حالت جایگزین: `window.AntigravityAndroid.*`):
- **کش فراداده Blob:** دستور `URL.revokeObjectURL` را پس از کلیک‌ها به مدت `10s` به تأخیر می‌اندازد؛ فراداده را کش می‌کند (پاک‌سازی در ۶۴ ورودی / ۵ دقیقه) تا دانلودهای blob نام فایل صحیح را حفظ کنند.
- **محافظ بازیابی جریان پاسخ (`__agyNotifyHostResume`):** بازگشت پس از `>= 2500ms` مخفی بودن (یا `>= 1500ms` فراخوانی میزبان) رویدادهای `online`/`focus`/`visibilitychange` را ارسال می‌کند؛ فقط در صورت توقف در میانه جریان پاسخ با ۳.۵ ثانیه عدم فعالیت DOM و نبود متن پیش‌نویس صفحه را بارگذاری مجدد می‌کند (وقفه `20s`).
- **تشخیص مشغول بودن/اتمام کار عامل:** انتخابگر `[aria-busy="true"]` و دکمه‌های Stop قابل مشاهده را زیر نظر می‌گیرد؛ پس از اجراهای `>= 2500ms` وقتی به مدت `>= 2200ms` بیکار شود، `agent_done` را شلیک می‌کند (وقفه نوتیفیکیشن `5s`).
- **تشخیص سهمیه و منطقه:** فقط `fetch`/`XHR` را پوشش می‌دهد (تا `64 KB` در خطاها و `16 KB` در پاسخ‌های موفق JSON می‌خواند، وقفه `15s`)؛ مسدودیت مکانی IP (`"user location is not supported"`) را از پاسخ‌های عدم صلاحیت حساب تفکیک می‌کند.
- **تصویر لحظه‌ای تم (Theme Snapshot):** ناظر `<html>`/`<body>` با debounce (`250ms+`)؛ رنگ‌ها را برای `HubThemeSnapshot` استخراج می‌کند.
- **دکمه کنترل‌های هدر (`#agy-header-controls-btn`):** وقتی حالت دکمه شناور خاموش است، در کنار دکمه‌های نوار بالای هاب قرار می‌گیرد.
- **تستر میکروفون داخلی (`#agy-mic-tester-card`):** نمایشگر زنده `AudioContext` `AnalyserNode` + `MediaRecorder` (`audio/webm;codecs=opus` جایگزین `audio/webm`) با **توقف خودکار ۱۰ ثانیه‌ای** و پخش مجدد.
- **گزینه پیوست از گالری:** گزینه `"Photos & Gallery"` را به منوهای آپلود تزریق می‌کند و به‌طور موقت `accept="image/*"` را برای `300–350ms` تنظیم می‌کند.
- **ژست کشیدن برای رفتن به پروژه‌ها:** شنونده لمسی در فاز capture (`dx >= 85px`، `dt <= 650ms`، ناحیه `clientX < 28px` برای ژست بازگشت سیستم و همچنین فیلدهای ورودی/کد/تغییرات diff را نادیده می‌گیرد).
- **چسباندن تصویر (`buildPasteImageJs`):** Base64 را رمزگشایی می‌کند ← `File` ← `DataTransfer` ← رویداد `ClipboardEvent('paste')` را ارسال می‌کند.

---

## ۵. مدیریت فایل، صندوق ورودی Share Sheet و پنجره‌های بازشو WebView

### محدودیت‌ها و کوچک‌سازی تصویر (`AntigravityFileHelper.kt`)
- **سقف دانلود Base64 / `blob:`:** `25 MB` (جریانی در تکه‌های ۶۴ کیلوبایتی).
- **سقف دانلود محلی HTTP:** `250 MB`.
- **سقف تصویر چسبانده‌شده:** `15 MB`؛ تصاویر `> 2048px` (غیر GIF) به `2048px` کوچک می‌شوند (`1536px` در دستگاه‌های کم‌حافظه، JPEG q90).
- **امنیت نام فایل:** رمزگشایی RFC 5987 به فرمت `filename*=...`، حفظ یونی‌کد/RTL، حذف کاراکترهای پیمایش مسیر و کنترلی، حداکثر `120` کاراکتر، پسوندهای یکتا ` (1)`..` (9999)` با حفظ `.tar.zst`.
- **ترمیم نوع MIME بر اساس بایت‌های جادویی:** شناسایی PDF، PNG، JPEG، GIF، WebP، ZIP، ZST، GZIP، SVG، HTML؛ حذف پسوندهای بی‌مورد `.bin`.
- **زنجیره جایگزین دانلود:** پوشه عمومی `Downloads/` (در صورت داشتن مجوز نوشتن) ← `MediaStore.Downloads` در اندروید 10+ (`IS_PENDING=1→0`) ← پوشه `Downloads/` خارجی اپلیکیشن.
- **صندوق ورودی اشتراک‌گذاری (`TermuxOpenReceiver.java`):** فایل‌های اشتراک‌گذاری‌شده را در `~/storage/shared/Download/AntigravityInbox/` ذخیره می‌کند (یا `~/inbox/` در صورت نبود دسترسی عمومی). `ContentProvider` مسیرهای استاندارد (canonical) را زیر پوشه فایل‌ها/حافظه بررسی می‌کند و فایل‌های properties را فقط‌خواندنی (read-only) می‌کند.

### امنیت WebView بازشو (`WebViewPopupHelper.kt`)
- ابعاد `94% × 88%` همراه با نوار `Browser` + `✕`؛ تنظیمات `allowFileAccess=false`، `allowContentAccess=false`، `MIXED_CONTENT_NEVER_ALLOW`، حذف `; wv)` و `Version/4.0 `.
- آدرس‌های مورد اعتماد هاب را به WebView اصلی برمی‌گرداند؛ پروتکل‌های غیر `http`/`https`/`about` را مسدود می‌کند؛ پنجره‌های بازشو OAuth/افزونه‌ها (`linear.app`، `github.com`، `slack.com`، `notion.so`، `figma.com`، `vercel.com`، `gitlab.com`، `atlassian.com`، `jira.com`، `accounts.google.com`، `apis.google.com`) را مجاز می‌داند.

---

## ۶. خواب در زمان بیکاری، قفل بیداری، نوتیفیکیشن‌ها، کاشی‌ها و همگام‌سازی تم

- **خواب بیکاری (`AntigravityBackgroundController.kt`):** هاب محلی **و** پروکسی Xray را متوقف می‌کند وقتی `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (پیش‌فرض `15 min`). آهنگ پایش: `60s` در حالت ریموت، `30s` در پیش‌زمینه بیکار / `5s` در پیش‌زمینه مشغول، `60s`/`120s` در پس‌زمینه متوقف‌شده، و `min(60s, remaining)` در پس‌زمینه منتظر.
- **قفل‌های بیداری (Wake Locks):** قفل خودکار (`auto_cpu_wakelock`، پیش‌فرض `true`) فقط زمانی که عامل مشغول است `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` را نگه می‌دارد؛ قفل دستی (`cpu_wakelock`، پیش‌فرض `false`) مستقل است.
- **نوتیفیکیشن‌ها (`AntigravityNotifier.kt`):** یک کانال واحد `antigravity_agent_done` (`IMPORTANCE_HIGH`، لرزش روشن)؛ شناسه‌های چرخشی `4402..4417` برای اتمام کارها و شناسه `4418` برای آدرس‌های ورود (تنظیمات کلیدها را نادیده می‌گیرد).
- **کاشی‌های Quick Settings:**
  - `AntigravityTileService` (`Antigravity Hub`) — اپلیکیشن را باز می‌کند یا `ACTION_STOP_SERVICE` را می‌فرستد.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — وضعیت پروکسی Xray را تغییر می‌دهد (`startWithFailover`) یا در صورت نبود هسته/پروفایل مرکز کنترل را باز می‌کند.
- **همگام‌سازی تم (`HubThemeSnapshot.kt`):** مقدار `isDark` را از درخشندگی `surfaceBg` (`<0.5`) استخراج می‌کند؛ کنتراست را تضمین می‌کند (`>=7.0` اصلی، `>=4.5` فرعی، کروما `>=35` با جایگزین رنگ تاکیدی `#3B82F6`).
- **آیکون تم‌بندی‌شده اندروید 13+:** فایل `ic_antigravity_monochrome.xml` از طریق `<monochrome>` در هر دو فایل XML آیکون تطبیقی متصل شده است.
- **پایشگر منابع:** حافظه PSS برنامه (مگابایت)، حافظه RSS هاب (`/proc/<hub.pid>/status`)، و نسخه کش‌شده `agy --version` (تایم‌اوت ۲ ثانیه).

</div>
