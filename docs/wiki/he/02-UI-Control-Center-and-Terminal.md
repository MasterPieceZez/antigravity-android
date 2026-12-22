<div dir="rtl">

# 02 — ממשק משתמש, מרכז בקרה וטרמינל (תיעוד מלא)

[← ארכיטקטורה והתקנה](01-Architecture-and-Setup.md) | [דף הבית של הוויקי](README.md) | [הבא: פרוקסי V2Ray ו-Remote Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

![סקירת מרכז הבקרה](../assets/he/02-control-center.webp)

## 1. מרכז הבקרה (`ControlCenterSheetController.kt`)

רכיב `BottomSheetDialog` המעוגן ל-**82%** מגובה המסך (`STATE_EXPANDED`, ניתן לגרירה, `skipCollapsed = true`), בעיצוב ערכת נושא חיה דרך `HubThemeSnapshot.load(activity)`. מכיל **7 אקורדיונים בלתי תלויים** (סעיפים שכנים אינם נסגרים אוטומטית) עם סיבוב חץ מונפש (`0°↔180°`) וגלילה אוטומטית עדינה. בזמן ש-`BackupRestoreEngine.isBusy()`, סעיף 7 נפתח אוטומטית. דגימה חיה רצה כל **5 שניות** (`AntigravityResourceMonitor.capture`).

### כותרת עליונה, פעולות מהירות וכותרת תחתונה
- **שורות סטטוס:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`; ‏`Antigravity Hub (4400): Online` / `Offline` (או `Remote Hub: Online/Offline (<origin>)`); ‏`App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **פעולות מהירות בשורה אחת:** `Reload` (`sheet_btn_reload`), ‏`Restart` (`sheet_btn_restart`), ‏`Terminal` (`sheet_btn_terminal`), ‏`Files` (`sheet_btn_browse_files`).
- **כותרת תחתונה:** `Donate (Gram / TON)` (`sheet_btn_donate` → מעתיק כתובת ארנק / פותח URI), ‏`Antigravity v<ver> • What's New` (`sheet_txt_app_version` → דיאלוג יומן שינויים).

### כל 7 סעיפי האקורדיון (כל כפתור, מתג ומפתח העדפות)

1. **`Accounts & Quota` (`header_accounts`)**
   - תצוגת האימייל הפעיל (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - שורות חשבונות שמורים (`sheet_accounts_list`): אימייל מבודד LTR (`\u200E`), ‏`Active` או זמן הצינון שנותר (`Xm left` / `Xh Ym left`), כפתור `Switch`, מחיקה `✕` עם דיאלוג אישור.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (ברירת מחדל `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (ברירת מחדל `false`; הפעלה פותחת דיאלוג הבהרה מפורש ומחזירה לאחור אם נדחה; כיבוי סוגר את הגיליון מיד).

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — 10 אפשרויות: `System`, ‏`English`, ‏`فارسی`, ‏`Русский`, ‏`简体中文`, ‏`العربية`, ‏`Español`, ‏`Türkçe`, ‏`עברית`, ‏`हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (ברירת מחדל `true`, כותב גם `bidi_rtl_user_override = !checked`).
   - `switch_floating_pill` — `use_floating_pill` (ברירת מחדל `false`; מחליף בין כפתור הסרגל העליון ל-pill ניתן לגרירה).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (ברירת מחדל `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`, טווח **`75%–150%`**, צעד **`5%`** (16 שלבים), ברירת מחדל **`100%`**.

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`, ‏`Biometric` (מוצג רק אם זמין עם גיבוי אישור מכשיר), ‏`Numeric PIN`, ‏`Pattern Lock` (כל שינוי מאמת קודם את הנעילה הנוכחית).
   - `row_lock_timeout` (מוסתר אם `NONE`) — `Immediate` (`0s`), ‏`15 seconds` (ברירת מחדל), ‏`1 minute` (`60s`), ‏`5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (ברירת מחדל `true`, גלוי עבור PIN/Pattern כשיש חומרה ביומטרית).
   - `sheet_btn_change_credential` (עבור PIN/Pattern בלבד) ו-`sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (ברירת מחדל `false`, מפעיל/מכבה `FLAG_SECURE`).

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (ברירת מחדל `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (ברירת מחדל `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (ברירת מחדל `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (default), 30, 60]`** דקות (מסונכרן עם `idle_sleep_enabled`).
   - `switch_notify_done` — `notify_agent_done` (ברירת מחדל `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (ברירת מחדל `false`).
   - `sheet_btn_test_notif` — שולח התראת בדיקה.

5. **`V2Ray / Proxy` (`header_proxy`)** — ראו [פרק 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`, ‏`btn_proxy_install_core` / Update Core, ‏`btn_proxy_import_core`, ‏`btn_proxy_paste`, ‏`btn_proxy_scan_qr`, ‏`btn_proxy_sub`, ‏`btn_proxy_ping` (לחיצה = ping לפעיל או קבוצתי אם כבוי; **לחיצה ארוכה** = ping קבוצתי לכולם, בחירת המהיר ביותר, והפעלה מחדש), ‏`list_proxy_profiles` (לחיצה = בחירה; לחיצה ארוכה = העתקת URI / שינוי שם / בדיקת כולם ומיון לפי המהיר ביותר / הסרת בלתי נגישים; `✕` = מחיקה).
   - 4 מתגי טווח ניתוב: `switch_proxy_scope_hub`, ‏`switch_proxy_scope_downloads`, ‏`switch_proxy_scope_webview`, ‏`switch_proxy_scope_terminal`.

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`, ‏`sheet_btn_logs`, ‏`sheet_btn_clear_cache`, ‏`sheet_btn_check_update`, ‏`sheet_btn_reinstall_cli` (עם דיאלוג אישור), ‏`sheet_btn_phantom_fix` (מעתיק `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"`), ‏`sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`, ברירת מחדל `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`, ברירת מחדל `false`).
   - `sheet_btn_report_bug` — פותח דיאלוג שקוף של תצוגה מקדימה ושליחת דיווח באג.

7. **`Offline Backup & Restore` (`header_backup`)** — ראו [פרק 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`, ‏`sheet_btn_backup_packages`, ‏`sheet_btn_backup_workspace`, ‏`sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`, ברירת מחדל `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`, ברירת מחדל `false`).
   - `sheet_btn_restore` + סרגל התקדמות, טקסט סטטוס, ו-`Cancel`.

![סעיף גיבוי ועדכונים](../assets/he/05-backup-updates.webp)

---

## 2. ה-Floating Pill (`FloatingPillController.kt`)

- **העדפות (`antigravity_prefs`):** `pill_x_frac` (ברירת מחדל `1f` = קצה ימני), ‏`pill_y_frac` (ברירת מחדל `0.5f`), ‏`pill_collapsed` (ברירת מחדל `false`).
- **פעולות:** לחיצה פותחת את מרכז הבקרה; **לחיצה ארוכה** פותחת את תפריט הפעולות המהירות; כפתור החץ מפעיל/מכבה מצב מכווץ (`‹`/`›`).
- **גרירה והצמדה לקצה:** מופעל מעבר ל-`scaledTouchSlop`, מגדיל ל-`1.04f`, מגביל לשדה הראייה, מצמיד אופקית לקצה הקרוב ביותר (`200ms` decelerate; שוליים `6dp` במכווץ / `10dp` במורחב), שומר `y_frac` בטווח `[0.05f, 0.92f]`. שקיפות במנוחה `0.92f` במורחב / `0.72f` במכווץ. רושם `setSystemGestureExclusionRects` על כל הגבולות כדי שמחוות חזרה מהקצה של אנדרואיד לא תגנוב את הגרירה.
- **מעבר צורה כותרת↔pill:** מונפש מקנה מידה `0.84f→1f` (`220ms`) בהצגה ומתכווץ ל-`0.28f` (`260ms`) בנסיעה אל כפתור הכותרת בהסתרה.

---

## 3. טרמינל מובנה מרובה לשוניות ומקלדת חומרה

![טרמינל מובנה מרובה לשוניות](../assets/he/07-terminal.webp)

- **זום גופן (`term_text_size`):** ברירת מחדל **`28`**, טווח **`16–56`**. כפתורי הסרגל משנים ב-`±3`; זום צביטה (pinch) מגביל את קנה המידה ל-`[0.5f, 2.0f]`.
- **12 מקשי עזר:** `ESC`, ‏`TAB`, ‏`CTRL` (נדבק), ‏`ALT` (נדבק), ‏`↑`, ‏`↓`, ‏`←`, ‏`→`, ‏`/`, ‏`-`, ‏`|`, ‏`~`.
- **סרגל כלים:** `Paste`, ‏`Clear` (שולח Ctrl+L `\u000c`), הקטן זום, הגדל זום, סגור, לשונית חדשה (`%d: <title>`, עד 14 תווים).
- **מחזור חיי לשונית:** סשנים שיוצאים בצורה נקייה עם קוד `0` או `130` מוסרים אוטומטית; יציאות שונות מאפס נשארות פתוחות (לחצו `ENTER` להפעלה מחדש).
- **קיצורי מקלדת חומרה (`AntigravityKeyboardHandler.kt`, Ctrl בלבד, ללא Alt/Shift):**
  - ``Ctrl + ` `` — הפעלה/כיבוי של הטרמינל (עובד גם בתוך הטרמינל)
  - `Ctrl + K` — פתיחת מרכז הבקרה
  - `Ctrl + R` — טעינה מחדש של ממשק ה-Hub
  - `Ctrl + =` / `+` — הגדלת זום · `Ctrl + -` — הקטנת זום · `Ctrl + 0` — איפוס זום

---

## 4. `AntigravityJsBridge` (`agent_bridge.js`)

מעדיף את `window.AntigravityBridge.postMessage(...)` המוגבל למקור (fallback: `window.AntigravityAndroid.*`):
- **מטמון מטא-דאטה של Blob:** מעכב את `URL.revokeObjectURL` ב-`10s` אחרי לחיצות; שומר מטא-דאטה במטמון (מנוקה ב-64 רשומות / 5 דקות) כדי שהורדות blob ישמרו על שמות קבצים תקינים.
- **הגנת חידוש סטרים (`__agyNotifyHostResume`):** חזרה לאחר הסתרה של `>= 2500ms` (או קריאת host של `>= 1500ms`) משגרת `online`/`focus`/`visibilitychange`; טוענת מחדש רק אם באמצע סטרים עם 3.5s של אפס פעילות DOM וללא טיוטת טקסט (צינון `20s`).
- **זיהוי סוכן עסוק/סיים:** עוקב אחר `[aria-busy="true"]` וכפתורי Stop גלויים; יורה `agent_done` אחרי ריצות `>= 2500ms` ברגע שנותר סרק `>= 2200ms` (צינון התראה `5s`).
- **זיהוי מכסה ואזור:** עוטף את `fetch`/`XHR` בלבד (קורא עד `64 KB` בשגיאות, `16 KB` ב-JSON תקין, צינון `15s`); מבחין בין חסימות מיקום IP (`"user location is not supported"`) לבין תגובות חשבון לא זכאי.
- **צילום מצב ערכת נושא:** observer ממושטר (`250ms+`) על `<html>`/`<body>`; מחלץ צבעים עבור `HubThemeSnapshot`.
- **כפתור בקרות בכותרת (`#agy-header-controls-btn`):** מורכב לצד כפתורי הסרגל העליון של ה-Hub כשמצב Floating Pill כבוי.
- **בודק מיקרופון מובנה (`#agy-mic-tester-card`):** מד חי של `AudioContext` `AnalyserNode` + `MediaRecorder` (`audio/webm;codecs=opus` fallback `audio/webm`) עם **עצירה אוטומטית ב-10s** והשמעה.
- **פריט צירוף מהגלריה:** מזריק `"Photos & Gallery"` לתפריטי העלאה, ומגדיר זמנית `accept="image/*"` למשך `300–350ms`.
- **מחוות החלקה לפרויקטים:** מאזין מגע תופס (`dx >= 85px`, `dt <= 650ms`, מתעלם מחזרה מהקצה של המערכת `clientX < 28px` ומשדות קלט/קוד/diffs).
- **הדבקת תמונה (`buildPasteImageJs`):** מפענח Base64 → `File` → `DataTransfer` → משגר `ClipboardEvent('paste')`.

---

## 5. טיפול בקבצים, תיבת Share Sheet וחלונות קופצים ב-WebView

### מגבלות והקטנת תמונות (`AntigravityFileHelper.kt`)
- **תקרת הורדת Base64 / `blob:`:** `25 MB` (מוזרם במקטעים של 64 KB).
- **תקרת הורדת HTTP מקומית:** `250 MB`.
- **תקרת תמונה מודבקת:** `15 MB`; תמונות `> 2048px` (לא GIF) מוקטנות ל-`2048px` (`1536px` במכשירים דלי זיכרון RAM, JPEG q90).
- **בטיחות שמות קבצים:** פענוח RFC 5987 `filename*=...`, שומר על Unicode/RTL, מסיר תווי traversal ובקרה, מקסימום `120` תווים, סיומות ייחודיות ` (1)`..` (9999)` תוך שמירה על `.tar.zst`.
- **תיקון MIME לפי magic bytes:** מזהה PDF, PNG, JPEG, GIF, WebP, ZIP, ZST, GZIP, SVG, HTML; מסיר סיומות `.bin` שגויות.
- **שרשרת חלופות להורדה:** `Downloads/` ציבורי (אם יש הרשאת כתיבה) → אנדרואיד 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`) → `Downloads/` חיצוני של האפליקציה.
- **Share Sheet (`TermuxOpenReceiver.java`):** שומר קבצים משותפים ב-`~/storage/shared/Download/AntigravityInbox/` (או `~/inbox/` ללא גישה ציבורית). `ContentProvider` מאמת נתיבים קנוניים תחת תיקיות הקבצים/אחסון וכופה קריאה בלבד לקובצי properties.

### אבטחת חלונות קופצים ב-WebView (`WebViewPopupHelper.kt`)
- גודל `94% × 88%` עם סרגל `Browser` + `✕`; ‏`allowFileAccess=false`, ‏`allowContentAccess=false`, ‏`MIXED_CONTENT_NEVER_ALLOW`, מסיר `; wv)` / `Version/4.0 `.
- מנתב קישורי Hub מהימנים בחזרה ל-WebView הראשי; חוסם סכמות שאינן `http`/`https`/`about`; מאפשר חלונות קופצים של OAuth/תוספים (`linear.app`, `github.com`, `slack.com`, `notion.so`, `figma.com`, `vercel.com`, `gitlab.com`, `atlassian.com`, `jira.com`, `accounts.google.com`, `apis.google.com`).

---

## 6. שינה בחוסר פעילות, Wake Locks, התראות, אריחים וסנכרון ערכת נושא

- **שינה בחוסר פעילות (`AntigravityBackgroundController.kt`):** עוצר את ה-Hub המקומי **וגם** את פרוקסי Xray כאשר `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (ברירת מחדל `15 min`). קצב דגימה: `60s` מרחוק, `30s` סרק בחזית / `5s` עסוק בחזית, `60s`/`120s` מת ברקע, `min(60s, remaining)` ממתין ברקע.
- **Wake Locks:** WakeLock אוטומטי (`auto_cpu_wakelock`, ברירת מחדל `true`) מחזיק `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` רק בזמן שהסוכן עסוק; WakeLock ידני (`cpu_wakelock`, ברירת מחדל `false`) בלתי תלוי.
- **התראות (`AntigravityNotifier.kt`):** ערוץ יחיד `antigravity_agent_done` (`IMPORTANCE_HIGH`, רטט פעיל); מזהים מתחלפים `4402..4417` לסיום משימה, מזהה `4418` לכתובות התחברות (מתעלם מהמתגים).
- **אריחי הגדרות מהירות (Quick Settings Tiles):**
  - `AntigravityTileService` (`Antigravity Hub`) — מפעיל את האפליקציה או שולח `ACTION_STOP_SERVICE`.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — מפעיל/מכבה פרוקסי Xray (`startWithFailover`) או פותח את מרכז הבקרה אם חסרה ליבה/פרופיל.
- **סנכרון ערכת נושא (`HubThemeSnapshot.kt`):** גוזר `isDark` מבהירות `surfaceBg` (`<0.5`); אוכף ניגודיות (`>=7.0` ראשי, `>=4.5` משני, chroma `>=35` עם fallback הדגשה `#3B82F6`).
- **סמל מותאם ערכת נושא לאנדרואיד 13+:** `ic_antigravity_monochrome.xml` מחובר דרך `<monochrome>` בשני קובצי ה-XML של הסמל האדפטיבי.
- **מנטר משאבים:** PSS MB של האפליקציה, RSS MB של ה-Hub (`/proc/<hub.pid>/status`), גרסת `agy --version` שמורה במטמון (timeout של 2s).

</div>
