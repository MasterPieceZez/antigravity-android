# Privacy & Optional Bug Reporting

Antigravity for Android does **not** run third-party analytics, ads, or silent background telemetry.

Optional bug reporting is:
- **Off by default** and never turns itself on.
- **One-time prompt only** on first launch after updating (never nags again).
- **Previewable** — before sending any report, you see the exact JSON payload and can uncheck device model or logs.
- **Encrypted on-device** with gzip + RSA-OAEP-256 + AES-256-GCM before uploading to `https://bugs.plazix.xyz/v1/report`.

Single auditable implementation:
- [`BugReportPayloadBuilder.kt`](../app/src/main/java/com/termux/app/BugReportPayloadBuilder.kt)
- [`BugReportManager.kt`](../app/src/main/java/com/termux/app/BugReportManager.kt)

## What IS Sent (Only When You Tap Send)

- **App info:** version name, version code, build variant (`standalone`/`lite`), active language code.
- **Device compatibility:** Android SDK/release, ABI (`arm64-v8a`/`x86_64`), WebView version, and (optional toggle) manufacturer & model.
- **Subsystem flags:** whether the in-app proxy is enabled, whether Xray-core is installed + version, whether the hub is running.
- **Error info:** category (`crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`), exception class, redacted message, redacted stack trace, and a short bug fingerprint hash (to group the same bug together).
- **Redacted logs (optional toggle):** up to ~240 lines containing runtime diagnostics (ABIs, 32/64-bit mode, kernel `uname`, RAM/heap/storage, WebView package/version, active network/VPN boolean, proxy routing flags, hybrid `arm7` glibc/`agy.va39` checks, Hub process `VmRSS`/`VmSize`), local Hub self-probe (`/` & `/main.js` HTTP status/size/timing, never tokens), WebView console/network/render-crash/DOM-probe events (never chat text), plus tails of `agy.log` / `agy.log.prev` / `xray.log` / `install.log`, all scrubbed by `AntigravityLogRedactor` plus URL/IP/email/header/path stripping.
- **Optional user note:** anything you choose to type in the preview dialog.
- **Random per-report ID & minute-rounded UTC timestamp.**

## What is NEVER Sent

- Account emails, usernames, OAuth tokens, cookies, or session IDs.
- Proxy configs, server hostnames/IPs, UUIDs, passwords, keys, or subscription URLs.
- Terminal history, prompts, project files, source code, or chat contents.
- Hardware/tracking identifiers (`ANDROID_ID`, IMEI, serial, MAC, ad ID).
- Persistent user tracking IDs across reports.

## Server & Retention Rules

- Traffic is proxied through **Cloudflare** with browser/bot challenges bypassed on `/v1/report` so mobile/CGNAT/Iranian connections are not blocked.
- The receiver writes **no access logs or IP addresses** to disk (IP hashes exist only in RAM for short-window rate limiting).
- Hard payload cap: **64 KB** encrypted / **256 KB** decompressed.
- Reports are stored strictly as plain JSON files sorted by version, category, error fingerprint, and device brand/model.
- **Auto-deletion:** reports expire after **14 days** (and total storage is capped at **200 MB**).
