# 02 — UI, Control Center & Terminal

[← Architecture & Setup](01-Architecture-and-Setup.md) | [Wiki Home](README.md) | [Next: V2Ray Proxy & Remote Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

## Fullscreen WebView & JS Bridge

- **`AntigravityWebView.kt`:** custom WebView tuned for Antigravity's fullscreen interface, pull-to-refresh (`SwipeRefreshLayout`), zoom settings, and edge-to-edge layout.
- **`AntigravityJsBridge.kt`:** injects JavaScript strictly on trusted Hub origins (`isTrustedHubUri`) for:
  - Agent completion notifications forwarded to native Android notifications.
  - Header Controls button injection & sync with native Control Center.
  - Image paste bridge (`DataTransfer` / `ClipboardEvent`).
  - Built-in microphone tester card (`MediaRecorder`) for speech-to-text troubleshooting.
  - Smart BiDi/RTL engine & optional Hub UI translation (see [Chapter 05](05-Languages-Security-and-Diagnostics.md)).
- **`WebViewPopupHelper.kt`:** handles OAuth/addon popup windows safely, restricts external subframes, handles HTTP Basic Auth dialogs, and manages custom Hub self-signed SSL approval (per session).
- **`AntigravityFileHelper.kt`:** native file upload/download handling including `blob:`/`data:` Base64 streaming downloads (25 MB cap), RFC 5987 filename decoding, magic-byte MIME repair, unique non-overwriting filenames, and strict `isTrustedHubUri` checks.

## Control Center (`ControlCenterSheetController.kt`)

An accordion-style bottom sheet automatically themed from the live Hub palette (`HubThemeSnapshot.kt`). Sections include:
- **Hub & Status:** Hub running state, ABI/RAM/version info, Restart Hub, Open in Terminal, View Hub Logs, Export Redacted Diagnostics.
- **Accounts:** multi-account switcher, add/remove encrypted snapshots, active email, quota failover.
- **V2Ray / Proxy:** profile picker, subscriptions, QR scan, raw JSON import, latency test, fastest-node sort, per-part routing switches (`Hub`, `Downloads & Updates`, `WebView`, `Terminal`).
- **Remote / Custom Hub:** switch between Local Hub, Google Remote Control, or saved LAN/Tailscale/SSH-tunnel Hubs.
- **Display & Experience:** Language picker (9 languages), Smart BiDi/RTL toggle, Floating Pill mode, Pull-to-Refresh toggle, WebView text zoom, Keep Screen On.
- **Power & Background:** CPU wake lock, configurable idle Hub sleep timer, background notifications.
- **Security & Privacy:** App Lock (Biometric / PIN / 3×3 Pattern), auto-lock timeout, Recent Apps privacy (`FLAG_SECURE`), optional Region Eligibility Bypass (explicit disclaimer), opt-in Encrypted Bug Reporting toggle + **Preview & Send Bug Report**.
- **Backup & Updates:** Full/Selective `.tar.zst` backup & restore, Last backup indicator, Check for Updates, Beta Update Channel toggle.

## Floating Pill (`FloatingPillController.kt`)

- Morphing draggable floating pill for instant access to **Control Center**, **Built-in Terminal**, and collapse/expand without cluttering the chat screen.
- Automatically adjusts position and visibility when switching between WebView, Terminal, Splash, and App Lock views.

## Built-In Multi-Tab Terminal (`EmbeddedTerminalController.kt`)

- Launches real Termux shell sessions directly over the Hub without leaving the app.
- **Multi-tab support:** create, switch, and close multiple terminal sessions.
- **Quick actions:** **Paste**, **Clear**, and font zoom in/out controls.
- **Extra keys row (`AntigravityKeyboardHandler.kt`):** `ESC`, `TAB`, sticky `CTRL` / `ALT`, arrow keys, and common developer symbols.
- Respects the **Terminal** routing switch in V2Ray / Proxy when proxy is enabled.

## Quick Settings Tiles

- **`AntigravityTileService.kt`:** launch or jump back to Antigravity straight from Android's Quick Settings shade.
- **`AntigravityProxyTileService.kt`:** toggle the in-app Xray-core proxy on/off from Quick Settings without opening the app.

## Share Sheet Inbox, Microphone & Notifications

- **Share Sheet (`TermuxOpenReceiver.java`):** share files, text, or images from any Android app directly into Antigravity (`~/inbox`, falling back to `Download/AntigravityInbox`).
- **Microphone / Speech-to-Text:** WebView requests `RESOURCE_AUDIO_CAPTURE` strictly for trusted Hub origins and forwards Android's runtime `RECORD_AUDIO` permission prompt cleanly.
- **Notifications (`AntigravityNotifier.kt`):** posts Android notifications when background agent tasks finish, plus update/status alerts.
- **Background & Idle Sleep (`AntigravityBackgroundController.kt`):** manages Hub sleep after configurable idle minutes, automatic wake locks during active tasks, and battery optimization status.
- **Network Monitor (`AntigravityNetworkMonitor.kt`):** watches connectivity changes and triggers automatic Hub/WebView reconnect banners.
- **Resource Monitor (`AntigravityResourceMonitor.kt`):** measures app PSS RAM, Hub RSS RAM, and CLI version (`probeBinaryVersion()` with 5s timeout + pipe drain).

## Theme Sync & Android 13+ Monochrome Icon

- **`HubThemeSnapshot.kt` & `AntigravityDialogHelper.kt`:** extracts light/dark colors from the Hub so Control Center sheets and dialogs match seamlessly.
- **Android 13+ Themed Icon:** `ic_antigravity_monochrome.xml` wired via `<monochrome>` in both adaptive launcher icon XMLs.
