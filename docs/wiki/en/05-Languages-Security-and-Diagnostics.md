# 05 — Languages, Security & Diagnostics

[← Accounts, Backup & Updates](04-Accounts-Backup-and-Updates.md) | [Wiki Home](README.md)

## 9 Languages & Smart BiDi/RTL Engine

Implemented in **`AntigravityLocaleHelper.kt`** and **`AntigravityJsBridge.kt`**.

### Supported Languages
- **English** (`en`) — default LTR
- **Persian / فارسی** (`fa`) — RTL
- **Arabic / العربية** (`ar`) — RTL
- **Hebrew / עברית** (`he`, Android resource folder `values-iw`) — RTL
- **Spanish / Español** (`es`) — LTR
- **Russian / Русский** (`ru`) — LTR
- **Turkish / Türkçe** (`tr`) — LTR
- **Hindi / हिन्दी** (`hi`) — LTR
- **Simplified Chinese / 简体中文** (`zh-CN`) — LTR

### Features
- **Full parity:** 430+ Android app strings + 58 base `agy_*` strings + **1,018 Hub UI strings**, verified with zero format-placeholder mismatches across all 8 translated locales.
- **Runtime progress localization:** Backup & Restore, Xray-core downloader, In-App Updater, and Bug Reporting dialogs are all localized.
- **Instant `document-start` Smart BiDi/RTL:** default ON, injects an offline **Vazirmatn** font scoped to Persian/Arabic Unicode ranges so English & monospace typography remain untouched.
- **Strict LTR locking:** code blocks, diffs, terminals, and Bug Report JSON previews (`TEXT_DIRECTION_LTR` + `Gravity.START`) stay crisp and left-aligned even in Persian, Arabic, and Hebrew.

---

## App Lock & Security Architecture

Implemented in **`AntigravityLockController.kt`**, **`AntigravityLockStore.kt`**, and **`PatternLockView.kt`**.

### App Lock
- **3 unlock methods:** Android **Biometric**, **Numeric PIN**, or **3×3 Pattern**.
- **Configurable auto-lock delay** when returning from background.
- **Recent Apps privacy (`FLAG_SECURE`):** hides sensitive chat/terminal content in Android's app switcher.

### Hardening Rules
- **Local Bridge Auth (`LocalBridgeServer.kt`):** bound to `127.0.0.1:4401`, validates `Origin`, requires per-install 32-byte random token (`~/.agy_bridge/bridge.token`, mode `0600`).
- **Network Security (`network_security_config.xml`):** enforces HTTPS for `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, and `api.github.com`. Allows HTTP for `localhost`/`127.0.0.1` and user-configured LAN/Tailscale/SSH Hubs.
- **WebView Isolation:** `file://` access disabled; JS bridge and file/mic permissions restricted strictly to `isTrustedHubUri` origins.
- **Encrypted Storage:** proxy profiles, account snapshots, and lock secrets use Android Keystore encryption (`ResilientCredentialCipher`).
- **Log Redaction (`AntigravityLogRedactor.kt`):** strips proxy URIs, tokens, API keys, cookies, URLs, IPv4 addresses, emails, and private file paths.

---

## Opt-In Encrypted Bug Reporting (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

See the full policy in **[`docs/PRIVACY.md`](../../PRIVACY.md)**.

- **Strictly OFF by default** — asks once on first launch after updating and never nags again.
- **Transparent JSON preview:** displays the exact redacted JSON before sending, with toggles for **device model** and **logs**, plus an optional user note.
- **End-to-end encryption:** gzip + **`RSA-OAEP-256 + AES-256-GCM`** sent over HTTPS to `https://bugs.plazix.xyz/v1/report` (routes through local Xray proxy if running).
- **Zero IP logging & auto-delete:** receiver stores no IPs or access logs; reports auto-delete after **14 days**.

### Diagnostic Sections Captured (When Logs Toggle Is Checked)
- **`=== diagnostics ===`:** `SUPPORTED_ABIS`, `is64bit`, hardware/board/SoC, `uname -a`, WebView package/version/versionCode, RAM (`totalMB`/`availMB`/`lowMem`), app heap & disk free, active network + VPN transport boolean, proxy routing scope, Hub process `VmRSS`/`VmSize`/`Threads`, and `arm7` hybrid checks (`k64`, `glibc`, `agy.va39`).
- **`=== hub_probe ===`:** port `4400` check, sanitized `parsedHubUrl`, live HTTP probes for `127.0.0.1:4400` and `localhost:4400` (`/` and `/main.js`, identity + gzip — status, byte count, timing), plus latest DOM probe.
- **`=== webview_events ===`:** early `DOCUMENT_START_SCRIPT` hook (`window.onerror`, `unhandledrejection`, failed `<script>`/`<link>` tags), `JS_ERR`/`JS_WARN` console events, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `PAGE_START`/`PAGE_DONE`, `RENDER_GONE` (incl. `rendererPriorityAtExit`), and read-only DOM/ResourceTiming probes (`t+2s`, `t+7s`: `rootLen`, `readyState`, `hasHashTok`, `/main.js` timing/bytes, JS heap `usedMB`/`limitMB`).
- **Log tails:** `agy.log`, `agy.log.prev`, `xray.log`, `install.log` (up to `240` redacted lines total).

**Never sent:** emails, OAuth tokens, cookies, `#t=` Hub tokens, proxy configs, subscription URLs, terminal history, chat text, project files, hardware IDs, or IPs.

---

## Troubleshooting

- **Hub starts in Terminal but WebView is blank dark:**
  1. Check VPN/FakeIP settings (try toggling VPN off briefly or opening `127.0.0.1:4400/#t=...`).
  2. Test `curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js` inside Built-in Terminal (expected `200 15879908 ...`).
  3. Close heavy background apps/tabs (low RAM can kill the WebView renderer while parsing the ~16 MB `main.js` bundle).
  4. Send a redacted Bug Report on **`v1.3.3-beta1+`** so `webview_events` + `hub_probe` pinpoint the exact failure.
- **`arm7` install says 32-bit kernel unsupported:** your phone has a 32-bit Linux kernel or true 32-bit CPU (`armv7l`). Native `agy.va39` cannot execute without a 64-bit AArch64 kernel.
- **`arm7` exits with code `132` (`SIGILL`):** your CPU lacks ARMv8.1+ LSE atomics required by `agy.va39`.
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** ensure `$PREFIX/etc/hosts` and (on `arm7`) `$PREFIX/glibc/etc/hosts` contain `127.0.0.1 localhost` and `::1 localhost`.
- **Xray-core fails with legacy custom JSON:** update or re-import the profile so `V2RayConfigBuilder` auto-flattens outbound `settings` for `Xray-core v26.12.22+`.
- **No `android_amd64` CLI binary on `x86_64` emulator:** expected (Google only publishes `android_arm64` and `linux_amd64`). Use **Remote / Custom Hub** to point the app at a host `agy --hub`.
