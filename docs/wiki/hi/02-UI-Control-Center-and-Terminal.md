# 02 — UI, कंट्रोल सेंटर और टर्मिनल (पूर्ण संदर्भ)

[← आर्किटेक्चर और सेटअप](01-Architecture-and-Setup.md) | [Wiki होम](README.md) | [अगला: V2Ray प्रॉक्सी और रिमोट Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

![Control Center Overview](../assets/hi/02-control-center.webp)

## 1. कंट्रोल सेंटर (`ControlCenterSheetController.kt`)

स्क्रीन की ऊँचाई के **82%** पर एंकर किया गया एक `BottomSheetDialog` (`STATE_EXPANDED`, ड्रैगेबल, `skipCollapsed = true`), जो `HubThemeSnapshot.load(activity)` के माध्यम से लाइव-थीम्ड होता है। इसमें **7 स्वतंत्र रूप से खुलने वाले अकॉर्डियन** हैं (अन्य सेक्शन अपने-आप बंद नहीं होते) जिनमें एनिमेटेड शेव्रॉन रोटेशन (`0°↔180°`) और स्मूथ ऑटो-स्क्रॉल शामिल है। जब `BackupRestoreEngine.isBusy()` सत्य हो, तो सेक्शन 7 अपने-आप खुल जाता है। हर **5 सेकंड** में लाइव पोलिंग चलती है (`AntigravityResourceMonitor.capture`)।

### हेडर, Quick Actions और फ़ुटर
- **स्थिति पंक्तियाँ:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`; `Antigravity Hub (4400): Online` / `Offline` (या `Remote Hub: Online/Offline (<origin>)`); `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`।
- **1-पंक्ति Quick Actions:** `Reload` (`sheet_btn_reload`), `Restart` (`sheet_btn_restart`), `Terminal` (`sheet_btn_terminal`), `Files` (`sheet_btn_browse_files`)।
- **फ़ुटर:** `Donate (Gram / TON)` (`sheet_btn_donate` → वॉलेट पता कॉपी करता है / URI खोलता है), `Antigravity v<ver> • What's New` (`sheet_txt_app_version` → चेंजलॉग डायलॉग)।

### सभी 7 अकॉर्डियन सेक्शन (हर बटन, स्विच और प्रीफ़रेंस की)

1. **`Accounts & Quota` (`header_accounts`)**
   - सक्रिय ईमेल डिस्प्ले (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`)।
   - सहेजे गए अकाउंट पंक्तियाँ (`sheet_accounts_list`): LTR-आइसोलेटेड ईमेल (`\u200E`), `Active` या शेष कूलडाउन समय (`Xm left` / `Xh Ym left`), `Switch` बटन, पुष्टि डायलॉग के साथ `✕` डिलीट।
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (डिफ़ॉल्ट `true`)।
   - `switch_region_bypass` — `region_eligibility_bypass` (डिफ़ॉल्ट `false`; सक्षम करने पर स्पष्ट अस्वीकरण डायलॉग खुलता है और अस्वीकार करने पर वापस बंद हो जाता है; अक्षम करने पर शीट तुरंत बंद हो जाती है)।

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — 10 विकल्प: `System`, `English`, `فارسی`, `Русский`, `简体中文`, `العربية`, `Español`, `Türkçe`, `עברית`, `हिन्दी` (`app_locale`)।
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (डिफ़ॉल्ट `true`, साथ ही `bidi_rtl_user_override = !checked` भी लिखता है)।
   - `switch_floating_pill` — `use_floating_pill` (डिफ़ॉल्ट `false`; टॉप-बार बटन और ड्रैगेबल पिल के बीच स्विच करता है)।
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (डिफ़ॉल्ट `false`)।
   - `seekbar_webview_zoom` — `webview_text_zoom`, रेंज **`75%–150%`**, स्टेप **`5%`** (16 स्टेप्स), डिफ़ॉल्ट **`100%`**।

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`, `Biometric` (केवल डिवाइस क्रेडेंशियल फ़ॉलबैक सहित उपलब्ध होने पर दिखता है), `Numeric PIN`, `Pattern Lock` (सभी परिवर्तन पहले वर्तमान लॉक सत्यापित करते हैं)।
   - `row_lock_timeout` (`NONE` होने पर छिपा रहता है) — `Immediate` (`0s`), `15 seconds` (डिफ़ॉल्ट), `1 minute` (`60s`), `5 minutes` (`300s`)।
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (डिफ़ॉल्ट `true`, बायोमेट्रिक हार्डवेयर होने पर PIN/Pattern के लिए दिखता है)।
   - `sheet_btn_change_credential` (केवल PIN/Pattern) और `sheet_btn_lock_now`।
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (डिफ़ॉल्ट `false`, `FLAG_SECURE` टॉगल करता है)।

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (डिफ़ॉल्ट `true`)।
   - `switch_cpu_wakelock` — `cpu_wakelock` (डिफ़ॉल्ट `false`)।
   - `switch_keep_screen_on` — `keep_screen_on` (डिफ़ॉल्ट `false`)।
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (default), 30, 60]`** मिनट (`idle_sleep_enabled` के साथ सिंक्ड)।
   - `switch_notify_done` — `notify_agent_done` (डिफ़ॉल्ट `true`)।
   - `switch_notify_foreground` — `notify_when_foreground` (डिफ़ॉल्ट `false`)।
   - `sheet_btn_test_notif` — एक टेस्ट नोटिफ़िकेशन भेजता है।

5. **`V2Ray / Proxy` (`header_proxy`)** — देखें [अध्याय 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`, `btn_proxy_install_core` / Update Core, `btn_proxy_import_core`, `btn_proxy_paste`, `btn_proxy_scan_qr`, `btn_proxy_sub`, `btn_proxy_ping` (टैप = सक्रिय पिंग या रुकने पर बैच; **लॉन्ग-प्रेस** = सभी बैच पिंग, सबसे तेज़ चुनें, रीस्टार्ट), `list_proxy_profiles` (टैप = चयन; लॉन्ग-प्रेस = Copy URI / Rename / Test all & sort fastest / Remove unreachable; `✕` = डिलीट)।
   - 4 रूटिंग स्कोप स्विच: `switch_proxy_scope_hub`, `switch_proxy_scope_downloads`, `switch_proxy_scope_webview`, `switch_proxy_scope_terminal`।

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`, `sheet_btn_logs`, `sheet_btn_clear_cache`, `sheet_btn_check_update`, `sheet_btn_reinstall_cli` (पुष्टि डायलॉग के साथ), `sheet_btn_phantom_fix` (`adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"` कॉपी करता है), `sheet_btn_export_diagnostics`।
   - `switch_beta_updates` (`beta_update_channel`, डिफ़ॉल्ट `false`)।
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`, डिफ़ॉल्ट `false`)।
   - `sheet_btn_report_bug` — पारदर्शी Preview & Send Bug Report डायलॉग खोलता है।

7. **`Offline Backup & Restore` (`header_backup`)** — देखें [अध्याय 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`, `sheet_btn_backup_packages`, `sheet_btn_backup_workspace`, `sheet_btn_backup_save_as`।
   - `switch_backup_include_accounts` (`backup_include_accounts`, डिफ़ॉल्ट `false`)।
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`, डिफ़ॉल्ट `false`)।
   - `sheet_btn_restore` + प्रोग्रेस बार, स्थिति टेक्स्ट, और `Cancel`।

![Backup & Updates Section](../assets/hi/05-backup-updates.webp)

---

## 2. फ़्लोटिंग पिल (`FloatingPillController.kt`)

- **प्रीफ़्स (`antigravity_prefs`):** `pill_x_frac` (डिफ़ॉल्ट `1f` = दायाँ किनारा), `pill_y_frac` (डिफ़ॉल्ट `0.5f`), `pill_collapsed` (डिफ़ॉल्ट `false`)।
- **क्रियाएँ:** टैप कंट्रोल सेंटर खोलता है; **लॉन्ग-प्रेस** Quick Actions मेनू खोलता है; शेव्रॉन बटन संकुचित स्थिति (`‹`/`›`) टॉगल करता है।
- **ड्रैग और एज-स्नैप:** `scaledTouchSlop` से अधिक होने पर सक्रिय होता है, `1.04f` तक स्केल होता है, व्यूपोर्ट के भीतर सीमित रहता है, क्षैतिज रूप से निकटतम किनारे पर स्नैप होता है (`200ms` डीसलरेट; `6dp` संकुचित / `10dp` विस्तारित मार्जिन), `y_frac` को `[0.05f, 0.92f]` में सहेजता है। विश्राम अवस्था में अल्फ़ा `0.92f` विस्तारित / `0.72f` संकुचित। पूर्ण-सीमा `setSystemGestureExclusionRects` पंजीकृत करता है ताकि Android एज-बैक ड्रैग न छीने।
- **हेडर-टू-पिल मॉर्फ़:** दिखने पर `0.84f→1f` (`220ms`) स्केल एनिमेशन करता है और छिपने पर हेडर बटन की ओर जाते हुए `0.28f` (`260ms`) तक सिकुड़ता है।

---

## 3. बिल्ट-इन मल्टी-टैब टर्मिनल और हार्डवेयर कीबोर्ड

![Built-In Multi-Tab Terminal](../assets/hi/07-terminal.webp)

- **फ़ॉन्ट ज़ूम (`term_text_size`):** डिफ़ॉल्ट **`28`**, रेंज **`16–56`**। टूलबार बटन `±3` बदलते हैं; पिंच ज़ूम स्केल को `[0.5f, 2.0f]` पर क्लैम्प करता है।
- **12 अतिरिक्त कुंजियाँ:** `ESC`, `TAB`, `CTRL` (स्टिकी), `ALT` (स्टिकी), `↑`, `↓`, `←`, `→`, `/`, `-`, `|`, `~`।
- **टूलबार:** `Paste`, `Clear` (Ctrl+L `\u000c` भेजता है), Zoom Out, Zoom In, Close, New Tab (`%d: <title>`, अधिकतम 14 अक्षर)।
- **टैब लाइफ़साइकल:** कोड `0` या `130` के साथ साफ़ तरीके से समाप्त होने वाले सत्र अपने-आप हट जाते हैं; गैर-शून्य एग्ज़िट खुले रहते हैं (रीस्टार्ट के लिए `ENTER` दबाएँ)।
- **हार्डवेयर कीबोर्ड शॉर्टकट (`AntigravityKeyboardHandler.kt`, केवल Ctrl, कोई Alt/Shift नहीं):**
  - ``Ctrl + ` `` — टर्मिनल टॉगल करें (टर्मिनल के अंदर भी काम करता है)
  - `Ctrl + K` — कंट्रोल सेंटर खोलें
  - `Ctrl + R` — Hub UI रीलोड करें
  - `Ctrl + =` / `+` — ज़ूम इन · `Ctrl + -` — ज़ूम आउट · `Ctrl + 0` — ज़ूम रीसेट

---

## 4. `AntigravityJsBridge` (`agent_bridge.js`)

ओरिजिन-स्कोप्ड `window.AntigravityBridge.postMessage(...)` को प्राथमिकता देता है (फ़ॉलबैक: `window.AntigravityAndroid.*`):
- **ब्लॉब मेटाडेटा कैश:** क्लिक के बाद `URL.revokeObjectURL` को `10s` विलंबित करता है; मेटाडेटा कैश करता है (64 प्रविष्टियों / 5 मिनट पर प्रून किया जाता है) ताकि ब्लॉब डाउनलोड के फ़ाइलनाम सही रहें।
- **स्ट्रीम-रिज़्यूम गार्ड (`__agyNotifyHostResume`):** `>= 2500ms` छिपे रहने (या `>= 1500ms` होस्ट कॉल) के बाद लौटने पर `online`/`focus`/`visibilitychange` डिस्पैच करता है; केवल तभी रीलोड करता है जब मिड-स्ट्रीम 3.5s शून्य DOM गतिविधि हो और कोई ड्राफ़्ट टेक्स्ट न हो (`20s` कूलडाउन)।
- **एजेंट व्यस्त/पूर्ण पहचान:** `[aria-busy="true"]` और दिखने वाले Stop बटनों को देखता है; `>= 2500ms` तक चले कार्यों के `>= 2200ms` निष्क्रिय होने के बाद `agent_done` फ़ायर करता है (`5s` नोटिफ़िकेशन कूलडाउन)।
- **कोटा और क्षेत्र पहचान:** केवल `fetch`/`XHR` को रैप करता है (त्रुटियों पर `64 KB` तक, OK JSON पर `16 KB` तक पढ़ता है, `15s` कूलडाउन); IP स्थान ब्लॉक (`"user location is not supported"`) और अपात्र अकाउंट प्रतिक्रियाओं में अंतर करता है।
- **थीम स्नैपशॉट:** डिबाउंस्ड (`250ms+`) `<html>`/`<body>` ऑब्ज़र्वर; `HubThemeSnapshot` के लिए रंग निकालता है।
- **हेडर कंट्रोल बटन (`#agy-header-controls-btn`):** फ़्लोटिंग पिल मोड बंद होने पर Hub टॉप-बार बटनों के बगल में माउंट किया जाता है।
- **इनलाइन माइक टेस्टर (`#agy-mic-tester-card`):** लाइव `AudioContext` `AnalyserNode` मीटर + **10s ऑटो-स्टॉप** और प्लेबैक के साथ `MediaRecorder` (`audio/webm;codecs=opus` फ़ॉलबैक `audio/webm`)।
- **गैलरी अटैच आइटम:** अपलोड मेनू में `"Photos & Gallery"` जोड़ता है, अस्थायी रूप से `300–350ms` के लिए `accept="image/*"` सेट करते हुए।
- **स्वाइप-टू-प्रोजेक्ट्स जेस्चर:** कैप्चरिंग टच लिसनर (`dx >= 85px`, `dt <= 650ms`, सिस्टम एज-बैक `clientX < 28px` और इनपुट/कोड/डिफ़ को अनदेखा करता है)।
- **इमेज पेस्ट (`buildPasteImageJs`):** Base64 → `File` → `DataTransfer` डिकोड करता है → `ClipboardEvent('paste')` डिस्पैच करता है।

---

## 5. फ़ाइल हैंडलिंग, Share Sheet इनबॉक्स और WebView पॉपअप

### सीमाएँ और इमेज डाउनस्केलिंग (`AntigravityFileHelper.kt`)
- **Base64 / `blob:` डाउनलोड कैप:** `25 MB` (64 KB चंक्स में स्ट्रीम किया गया)।
- **लोकल HTTP डाउनलोड कैप:** `250 MB`।
- **पेस्ट की गई इमेज कैप:** `15 MB`; `> 2048px` इमेजेज (गैर-GIF) `2048px` तक डाउनस्केल होती हैं (कम-RAM डिवाइस पर `1536px`, JPEG q90)।
- **फ़ाइलनाम सुरक्षा:** RFC 5987 `filename*=...` डिकोडिंग, Unicode/RTL सुरक्षित रखता है, ट्रैवर्सल और कंट्रोल अक्षर हटाता है, अधिकतम `120` अक्षर, `.tar.zst` सुरक्षित रखते हुए अद्वितीय सफ़िक्स ` (1)`..` (9999)`।
- **मैजिक-बाइट MIME रिपेयर:** PDF, PNG, JPEG, GIF, WebP, ZIP, ZST, GZIP, SVG, HTML पहचानता है; अवांछित `.bin` सफ़िक्स हटाता है।
- **डाउनलोड फ़ॉलबैक श्रृंखला:** सार्वजनिक `Downloads/` (यदि राइट अनुमति हो) → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`) → ऐप-एक्सटर्नल `Downloads/`।
- **Share Sheet (`TermuxOpenReceiver.java`):** शेयर की गई फ़ाइलों को `~/storage/shared/Download/AntigravityInbox/` में सहेजता है (या बिना सार्वजनिक एक्सेस के `~/inbox/` में)। `ContentProvider` फ़ाइलों/स्टोरेज के अंतर्गत कैनोनिकल पथ सत्यापित करता है और प्रॉपर्टीज़ फ़ाइलों के लिए रीड-ओनली लागू करता है।

### पॉपअप WebView सुरक्षा (`WebViewPopupHelper.kt`)
- `Browser` + `✕` बार के साथ `94% × 88%` आकार; `allowFileAccess=false`, `allowContentAccess=false`, `MIXED_CONTENT_NEVER_ALLOW`, `; wv)` / `Version/4.0 ` हटाता है।
- विश्वसनीय Hub URIs को मुख्य WebView में वापस रूट करता है; गैर-`http`/`https`/`about` स्कीमों को ब्लॉक करता है; OAuth/ऐडऑन पॉपअप की अनुमति देता है (`linear.app`, `github.com`, `slack.com`, `notion.so`, `figma.com`, `vercel.com`, `gitlab.com`, `atlassian.com`, `jira.com`, `accounts.google.com`, `apis.google.com`)।

---

## 6. निष्क्रिय स्लीप, वेक लॉक, नोटिफ़िकेशन, टाइल्स और थीम सिंक

- **निष्क्रिय स्लीप (`AntigravityBackgroundController.kt`):** जब `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (डिफ़ॉल्ट `15 min`) हो, तो लोकल Hub **और** Xray प्रॉक्सी दोनों को रोक देता है। पोल कैडेंस: `60s` रिमोट, `30s` FG निष्क्रिय / `5s` FG व्यस्त, `60s`/`120s` BG मृत, `min(60s, remaining)` BG प्रतीक्षा।
- **वेक लॉक:** ऑटो वेक लॉक (`auto_cpu_wakelock`, डिफ़ॉल्ट `true`) केवल एजेंट के व्यस्त रहने के दौरान `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` रखता है; मैनुअल वेक लॉक (`cpu_wakelock`, डिफ़ॉल्ट `false`) स्वतंत्र है।
- **नोटिफ़िकेशन (`AntigravityNotifier.kt`):** एकल चैनल `antigravity_agent_done` (`IMPORTANCE_HIGH`, वाइब्रेशन ON); कार्य पूर्ण होने के लिए रोटेटिंग IDs `4402..4417`, साइन-इन URL के लिए ID `4418` (टॉगल को अनदेखा करता है)।
- **Quick Settings टाइल्स:**
  - `AntigravityTileService` (`Antigravity Hub`) — ऐप लॉन्च करता है या `ACTION_STOP_SERVICE` भेजता है।
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — Xray प्रॉक्सी टॉगल करता है (`startWithFailover`) या कोर/प्रोफ़ाइल न होने पर कंट्रोल सेंटर खोलता है।
- **थीम सिंक (`HubThemeSnapshot.kt`):** `surfaceBg` ल्यूमिनेंस (`<0.5`) से `isDark` निकालता है; कॉन्ट्रास्ट लागू करता है (`>=7.0` प्राइमरी, `>=4.5` सेकेंडरी, क्रोमा `>=35` एक्सेंट फ़ॉलबैक `#3B82F6`)।
- **Android 13+ थीम्ड आइकन:** `ic_antigravity_monochrome.xml` दोनों एडाप्टिव आइकन XMLs में `<monochrome>` के माध्यम से जुड़ा हुआ है।
- **रिसोर्स मॉनिटर:** ऐप PSS MB, Hub RSS MB (`/proc/<hub.pid>/status`), कैश्ड `agy --version` (2s टाइमआउट)।
