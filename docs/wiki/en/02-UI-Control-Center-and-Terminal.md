# 02 — UI, Control Center & Terminal (Complete Reference)

[← Architecture & Setup](01-Architecture-and-Setup.md) | [Wiki Home](README.md) | [Next: V2Ray Proxy & Remote Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

![Control Center Overview](../assets/en/02-control-center.webp)

## 1. Control Center (`ControlCenterSheetController.kt`)

A `BottomSheetDialog` anchored to **82%** of screen height (`STATE_EXPANDED`, draggable, `skipCollapsed = true`), live-themed via `HubThemeSnapshot.load(activity)`. Contains **7 independent expand-down accordions** (siblings do not auto-collapse) with animated chevron rotation (`0°↔180°`) and gentle auto-scroll. While `BackupRestoreEngine.isBusy()`, section 7 opens automatically. Live polling runs every **5 seconds** (`AntigravityResourceMonitor.capture`).

### Header, Quick Actions & Footer
- **Status rows:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`; `Antigravity Hub (4400): Online` / `Offline` (or `Remote Hub: Online/Offline (<origin>)`); `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **1-Row Quick Actions:** `Reload` (`sheet_btn_reload`), `Restart` (`sheet_btn_restart`), `Terminal` (`sheet_btn_terminal`), `Files` (`sheet_btn_browse_files`).
- **Footer:** `Donate (Gram / TON)` (`sheet_btn_donate` → copies wallet address / opens URI), `Antigravity v<ver> • What's New` (`sheet_txt_app_version` → changelog dialog).

### All 7 Accordion Sections (Every Button, Switch & Pref Key)

1. **`Accounts & Quota` (`header_accounts`)**
   - Active email display (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - Saved account rows (`sheet_accounts_list`): LTR-isolated email (`\u200E`), `Active` or cooldown time remaining (`Xm left` / `Xh Ym left`), `Switch` button, `✕` delete with confirm dialog.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (default `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (default `false`; enabling opens explicit disclaimer dialog & reverts if declined; disabling closes sheet immediately).

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — 10 choices: `System`, `English`, `فارسی`, `Русский`, `简体中文`, `العربية`, `Español`, `Türkçe`, `עברית`, `हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (default `true`, also writes `bidi_rtl_user_override = !checked`).
   - `switch_floating_pill` — `use_floating_pill` (default `false`; switches between top-bar button & draggable pill).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (default `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`, range **`75%–150%`**, step **`5%`** (16 steps), default **`100%`**.

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`, `Biometric` (shown only if available with device credential fallback), `Numeric PIN`, `Pattern Lock` (all changes verify current lock first).
   - `row_lock_timeout` (hidden if `NONE`) — `Immediate` (`0s`), `15 seconds` (default), `1 minute` (`60s`), `5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (default `true`, visible for PIN/Pattern when biometric hardware exists).
   - `sheet_btn_change_credential` (PIN/Pattern only) & `sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (default `false`, toggles `FLAG_SECURE`).

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (default `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (default `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (default `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (default), 30, 60]`** min (synced with `idle_sleep_enabled`).
   - `switch_notify_done` — `notify_agent_done` (default `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (default `false`).
   - `sheet_btn_test_notif` — sends a test notification.

5. **`V2Ray / Proxy` (`header_proxy`)** — see [Chapter 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`, `btn_proxy_install_core` / Update Core, `btn_proxy_import_core`, `btn_proxy_paste`, `btn_proxy_scan_qr`, `btn_proxy_sub`, `btn_proxy_ping` (tap = ping active or batch if stopped; **long-press** = batch ping all, pick fastest, restart), `list_proxy_profiles` (tap = select; long-press = Copy URI / Rename / Test all & sort fastest / Remove unreachable; `✕` = delete).
   - 4 routing scope switches: `switch_proxy_scope_hub`, `switch_proxy_scope_downloads`, `switch_proxy_scope_webview`, `switch_proxy_scope_terminal`.

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`, `sheet_btn_logs`, `sheet_btn_clear_cache`, `sheet_btn_check_update`, `sheet_btn_reinstall_cli` (with confirm dialog), `sheet_btn_phantom_fix` (copies `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"`), `sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`, default `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`, default `false`).
   - `sheet_btn_report_bug` — opens transparent Preview & Send Bug Report dialog.

7. **`Offline Backup & Restore` (`header_backup`)** — see [Chapter 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`, `sheet_btn_backup_packages`, `sheet_btn_backup_workspace`, `sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`, default `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`, default `false`).
   - `sheet_btn_restore` + progress bar, status text, and `Cancel`.

![Backup & Updates Section](../assets/en/05-backup-updates.webp)

---

## 2. Floating Pill (`FloatingPillController.kt`)

- **Prefs (`antigravity_prefs`):** `pill_x_frac` (default `1f` = right edge), `pill_y_frac` (default `0.5f`), `pill_collapsed` (default `false`).
- **Actions:** tap opens Control Center; **long-press** opens Quick Actions menu; chevron button toggles collapsed state (`‹`/`›`).
- **Drag & edge-snap:** activates beyond `scaledTouchSlop`, scales to `1.04f`, clamps to viewport, snaps horizontally to nearest edge (`200ms` decelerate; `6dp` collapsed / `10dp` expanded margin), saves `y_frac` in `[0.05f, 0.92f]`. Resting alpha `0.92f` expanded / `0.72f` collapsed. Registers full-bounds `setSystemGestureExclusionRects` so Android edge-back doesn't steal drags.
- **Header-to-pill morph:** animates scale `0.84f→1f` (`220ms`) on show and shrinks to `0.28f` (`260ms`) traveling toward the header button on hide.

---

## 3. Built-In Multi-Tab Terminal & Hardware Keyboard

![Built-In Multi-Tab Terminal](../assets/en/07-terminal.webp)

- **Font zoom (`term_text_size`):** default **`28`**, range **`16–56`**. Toolbar buttons step `±3`; pinch zoom clamps scale `[0.5f, 2.0f]`.
- **12 Extra Keys:** `ESC`, `TAB`, `CTRL` (sticky), `ALT` (sticky), `↑`, `↓`, `←`, `→`, `/`, `-`, `|`, `~`.
- **Toolbar:** `Paste`, `Clear` (sends Ctrl+L `\u000c`), Zoom Out, Zoom In, Close, New Tab (`%d: <title>`, max 14 chars).
- **Tab lifecycle:** sessions exit cleanly with code `0` or `130` auto-remove; non-zero exits stay open (press `ENTER` to restart).
- **Hardware Keyboard Shortcuts (`AntigravityKeyboardHandler.kt`, Ctrl only, no Alt/Shift):**
  - ``Ctrl + ` `` — Toggle Terminal (works inside terminal too)
  - `Ctrl + K` — Open Control Center
  - `Ctrl + R` — Reload Hub UI
  - `Ctrl + =` / `+` — Zoom In · `Ctrl + -` — Zoom Out · `Ctrl + 0` — Reset Zoom

---

## 4. `AntigravityJsBridge` (`agent_bridge.js`)

Prefers origin-scoped `window.AntigravityBridge.postMessage(...)` (fallback: `window.AntigravityAndroid.*`):
- **Blob metadata cache:** delays `URL.revokeObjectURL` by `10s` after clicks; caches metadata (pruned at 64 entries / 5 min) so blob downloads keep proper filenames.
- **Stream-Resume Guard (`__agyNotifyHostResume`):** returning after `>= 2500ms` hidden (or `>= 1500ms` host call) dispatches `online`/`focus`/`visibilitychange`; reloads only if mid-stream with 3.5s zero DOM activity and no draft text (`20s` cooldown).
- **Agent busy/done detection:** watches `[aria-busy="true"]` and visible Stop buttons; fires `agent_done` after runs `>= 2500ms` once idle `>= 2200ms` (`5s` notif cooldown).
- **Quota & Region detection:** wraps `fetch`/`XHR` only (reads up to `64 KB` on errors, `16 KB` on OK JSON, `15s` cooldown); distinguishes IP location blocks (`"user location is not supported"`) from account-ineligible responses.
- **Theme snapshot:** debounced (`250ms+`) `<html>`/`<body>` observer; extracts colors for `HubThemeSnapshot`.
- **Header Controls button (`#agy-header-controls-btn`):** mounted next to Hub top-bar buttons when Floating Pill mode is off.
- **Inline Mic Tester (`#agy-mic-tester-card`):** live `AudioContext` `AnalyserNode` meter + `MediaRecorder` (`audio/webm;codecs=opus` fallback `audio/webm`) with **10s auto-stop** and playback.
- **Gallery Attach item:** injects `"Photos & Gallery"` into upload menus, temporarily setting `accept="image/*"` for `300–350ms`.
- **Swipe-to-Projects gesture:** capturing touch listener (`dx >= 85px`, `dt <= 650ms`, ignores `clientX < 28px` system edge-back and inputs/code/diffs).
- **Image paste (`buildPasteImageJs`):** decodes Base64 → `File` → `DataTransfer` → dispatches `ClipboardEvent('paste')`.

---

## 5. File Handling, Share Sheet Inbox & WebView Popups

### Limits & Image Downscaling (`AntigravityFileHelper.kt`)
- **Base64 / `blob:` download cap:** `25 MB` (streamed in 64 KB chunks).
- **Local HTTP download cap:** `250 MB`.
- **Pasted image cap:** `15 MB`; images `> 2048px` (non-GIF) downscale to `2048px` (`1536px` on low-RAM devices, JPEG q90).
- **Filename safety:** RFC 5987 `filename*=...` decoding, preserves Unicode/RTL, strips traversal & control chars, max `120` chars, unique suffixes ` (1)`..` (9999)` preserving `.tar.zst`.
- **Magic-byte MIME repair:** detects PDF, PNG, JPEG, GIF, WebP, ZIP, ZST, GZIP, SVG, HTML; strips spurious `.bin` suffixes.
- **Download fallback chain:** public `Downloads/` (if write permission) → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`) → app-external `Downloads/`.
- **Share Sheet (`TermuxOpenReceiver.java`):** saves shared files to `~/storage/shared/Download/AntigravityInbox/` (or `~/inbox/` without public access). `ContentProvider` validates canonical paths under files/storage and forces read-only for properties files.

### Popup WebView Security (`WebViewPopupHelper.kt`)
- Sized `94% × 88%` with `Browser` + `✕` bar; `allowFileAccess=false`, `allowContentAccess=false`, `MIXED_CONTENT_NEVER_ALLOW`, strips `; wv)` / `Version/4.0 `.
- Routes trusted Hub URIs back to main WebView; blocks non-`http`/`https`/`about` schemes; allows OAuth/addon popups (`linear.app`, `github.com`, `slack.com`, `notion.so`, `figma.com`, `vercel.com`, `gitlab.com`, `atlassian.com`, `jira.com`, `accounts.google.com`, `apis.google.com`).

---

## 6. Idle Sleep, Wake Locks, Notifications, Tiles & Theme Sync

- **Idle Sleep (`AntigravityBackgroundController.kt`):** stops local Hub **and** Xray proxy when `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (default `15 min`). Poll cadence: `60s` remote, `30s` FG idle / `5s` FG busy, `60s`/`120s` BG dead, `min(60s, remaining)` BG waiting.
- **Wake Locks:** Auto WakeLock (`auto_cpu_wakelock`, default `true`) holds `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` only while agent is busy; Manual WakeLock (`cpu_wakelock`, default `false`) is independent.
- **Notifications (`AntigravityNotifier.kt`):** single channel `antigravity_agent_done` (`IMPORTANCE_HIGH`, vibration ON); rotating IDs `4402..4417` for job completion, ID `4418` for sign-in URLs (ignores toggles).
- **Quick Settings Tiles:**
  - `AntigravityTileService` (`Antigravity Hub`) — launches app or sends `ACTION_STOP_SERVICE`.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — toggles Xray proxy (`startWithFailover`) or opens Control Center if core/profile missing.
- **Theme Sync (`HubThemeSnapshot.kt`):** derives `isDark` from `surfaceBg` luminance (`<0.5`); enforces contrast (`>=7.0` primary, `>=4.5` secondary, chroma `>=35` accent fallback `#3B82F6`).
- **Android 13+ Themed Icon:** `ic_antigravity_monochrome.xml` wired via `<monochrome>` in both adaptive icon XMLs.
- **Resource Monitor:** app PSS MB, Hub RSS MB (`/proc/<hub.pid>/status`), cached `agy --version` (2s timeout).
