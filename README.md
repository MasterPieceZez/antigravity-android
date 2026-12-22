# Antigravity for Android

**English** | [فارسی](README.fa.md) | [العربية](README.ar.md) | [עברית](README.he.md) | [Español](README.es.md) | [Русский](README.ru.md) | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

An unofficial standalone Android app for **Google Antigravity (`agy`)**. It bundles the Termux Linux environment inside one APK (`com.agy.os`), runs `agy --hub` locally without root or PRoot, and opens the Antigravity Web UI in a fullscreen WebView.

> Not affiliated with Google LLC or the Termux project.
>
> **Full Documentation Wiki:** [Browse Wiki (All 9 Languages)](docs/wiki/README.md) · [English Wiki](docs/wiki/en/README.md)

## Preview

![Antigravity for Android UI Preview](docs/preview.png)

## What's Included

- **Standalone Linux environment (`com.agy.os`):** bundles the Termux bootstrap, foreground service, and multi-tab terminal into one APK — installs cleanly alongside stock Termux.
- **Fullscreen Hub WebView + Remote Hubs:** runs local `agy --hub` (`localhost:4400`) or connects to Remote/Custom Hubs (LAN, Tailscale, SSH tunnel, Google Remote Control) with OAuth/addon popups, HTTP Basic Auth, self-signed SSL prompts, QR pairing, microphone input, and native uploads/downloads (RFC 5987 + magic-byte MIME repair).
- **In-App V2Ray / Xray-core Proxy (No `VpnService`):** supports `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6), `VMess`, `Trojan`, and `Shadowsocks` (incl. SIP002), plain/Base64 subscription URLs (up to 40 profiles), QR scan, raw Xray JSON, latency testing & fastest-node sorting, `Xray-core v26.12.22+` flat outbound compatibility, per-part routing switches (Hub, Downloads & Updates, WebView, Terminal), and a Quick Settings Proxy tile.
- **9 Languages + Smart BiDi/RTL:** full Android UI and Hub UI translation across **English (`en`), Persian (`fa`), Arabic (`ar`), Hebrew (`he`), Spanish (`es`), Russian (`ru`), Turkish (`tr`), Hindi (`hi`), and Simplified Chinese (`zh-CN`)**, offline **Vazirmatn** font, and strict LTR locking for code blocks, diffs, JSON previews, and terminals.
- **Multi-Account Switching & Failover:** encrypted Android Keystore credential snapshots with automatic quota-exhaustion failover between saved accounts.
- **App Lock & Privacy:** Biometric, Numeric PIN, or 3×3 Pattern lock, configurable auto-lock delay, and Recent Apps privacy (`FLAG_SECURE`).
- **Control Center & Floating Pill:** accordion Control Center themed to match the Hub, Quick Settings tiles, idle Hub sleep/auto-wakelock, agent completion notifications, and Share Sheet inbox (`~/inbox` or `Download/AntigravityInbox`).
- **Multi-Tab Built-In Terminal:** Paste/Clear actions, extra keys (`ESC`, `TAB`, sticky `CTRL`/`ALT`, arrows, symbols), and font zoom controls.
- **Offline Backup & Termux Migration:** bundled `zstd 1.5.7` for selective or full `.tar.zst` backups, `zstd -t` integrity checks, restores with `0755` permission repair, and porting stock Termux installs.
- **In-App Updater:** pinned GitHub release URLs, `SHA256SUMS.txt` verification, opt-in beta channel, and lightweight `lite` updates that preserve your Linux environment.
- **Opt-In Encrypted Bug Reporting:** strictly **off by default**, one-time prompt, exact JSON preview with toggles, deep redaction, and `RSA-OAEP-256 + AES-256-GCM` encryption (`https://bugs.plazix.xyz/v1/report`, zero IP logging, 14-day auto-delete). See [`docs/PRIVACY.md`](docs/PRIVACY.md).
- **Android 13+ Themed Icon:** monochrome adaptive launcher icon support.
- **Experimental `arm7` Hybrid Support:** `armeabi-v7a` APK for budget phones with a **64-bit AArch64 kernel and 32-bit Android ROM** (`zygote32` / `armv8l`), using isolated `glibc 2.44` + `agy.va39`.

## Setup

### Fresh Install
1. Download the right APK from [Releases](https://github.com/MasterPieceZez/antigravity-android/releases):
   - **Standard 64-bit phones:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (recommended)
   - **x86_64 emulators / Chromebooks:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **Experimental 32-bit ROM + 64-bit kernel phones (e.g., Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (see [Architecture & Setup Wiki](docs/wiki/en/01-Architecture-and-Setup.md))
   - **In-place app update (keeps your environment):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. Open the app, grant optional permissions if prompted, and tap **Install Antigravity Automatically**.

### Port From an Existing Termux Install
In your existing Termux app, run:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Then open Antigravity and choose **Import Backup / Port Termux (.tar.zst)**. Archive paths are remapped to `com.agy.os` automatically.

## Documentation Wiki

| Topic | Description |
|---|---|
| [Wiki Home](docs/wiki/en/README.md) | Overview & quick navigation |
| [01 — Architecture & Setup](docs/wiki/en/01-Architecture-and-Setup.md) | Internals, `com.agy.os`, fresh install, `arm7` hybrid, Termux migration |
| [02 — UI, Control Center & Terminal](docs/wiki/en/02-UI-Control-Center-and-Terminal.md) | WebView, Control Center, Floating Pill, Terminal, tiles, notifications |
| [03 — V2Ray Proxy & Remote Hub](docs/wiki/en/03-V2Ray-Proxy-and-Remote-Hub.md) | Xray-core proxy, routing switches, subscriptions, LAN/Tailscale/SSH Hubs |
| [04 — Accounts, Backup & Updates](docs/wiki/en/04-Accounts-Backup-and-Updates.md) | Multi-account Keystore, `.tar.zst` backup/restore, `InAppUpdater` |
| [05 — Languages, Security & Diagnostics](docs/wiki/en/05-Languages-Security-and-Diagnostics.md) | 9 locales, RTL/BiDi, App Lock, encrypted bug reporting, troubleshooting |

## Security Notes
- Local bridge on `127.0.0.1:4401` validates `Origin` headers and requires a per-install random token at `~/.agy_bridge/bridge.token` (`0600`).
- `network_security_config.xml` enforces HTTPS for Google Remote Control, OAuth, and GitHub domains while allowing HTTP for `localhost`/`127.0.0.1` and user-configured LAN/Tailscale/SSH Hubs (with an in-app warning for non-HTTPS remote URLs). `file://` WebView access is disabled.
- Optional bug reporting is **off by default**, previewable before sending, deeply redacted, and end-to-end encrypted (`RSA-OAEP-256 + AES-256-GCM`). See [`docs/PRIVACY.md`](docs/PRIVACY.md).

## Support & Donations

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **Network:** TON (The Open Network)
- **Asset:** Gram (`GRAM`)
- **Wallet Address:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## License
- **GPL-3.0**, forked from [termux/termux-app](https://github.com/termux/termux-app).
- Built with AI assistance and tested on real hardware (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36, and `arm7` hybrid reference Samsung Galaxy A13 `SM-A137F`).
