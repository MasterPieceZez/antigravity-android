# Antigravity for Android

**English** | [فارسی](README.fa.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

An unofficial standalone Android app for Google Antigravity (`agy`). It bundles the Termux Linux environment inside one APK, runs `agy --hub` locally without root or PRoot, and opens the Antigravity Web UI in a fullscreen WebView.

> Not affiliated with Google LLC or the Termux project.

## Preview

![Antigravity for Android UI Preview](docs/preview.png)

## What's included

- Bundles the Termux bootstrap, foreground service, and terminal session into one APK under its own package ID (`com.agy.os`), so it works alongside stock Termux.
- Opens the local Hub (`localhost:4400`) in a fullscreen WebView with external browser handoff for OAuth logins and native file uploads/downloads.
- Installs the official Antigravity CLI automatically with live download progress (`%`) and transfer speed reporting.
- Supports multi-account credential snapshots encrypted with Android Keystore and automatic quota-exhaustion failover between accounts.
- Includes a native in-app APK updater (`InAppUpdater`) that downloads releases directly from GitHub, verifies `SHA256SUMS.txt`, and launches the Android package installer.
- Includes an opt-in experimental region eligibility bypass in Control Center gated behind an explicit disclaimer dialog.
- Features a **Smart BiDi/RTL engine** (default ON) with an offline **Vazirmatn** font scoped to Persian/Arabic Unicode ranges, strict LTR locking for code blocks/diffs/terminals, native Persian (`fa`) Android localization, and an opt-in **Persian UI (فارسی)** toggle in Control Center for React-safe Hub chrome translation.
- Supports microphone input in the WebView for speech-to-text, plus Android notifications when background agent tasks finish.
- Includes a built-in terminal (openable from the floating control pill) with extra keys (`ESC`, `TAB`, sticky `CTRL`/`ALT`, arrows, symbols) and font zoom controls.
- Lets you share files into Antigravity via Android's Share sheet (`~/inbox` or `Download/AntigravityInbox`).
- Bundles `zstd` 1.5.7 for offline `.tar.zst` backups, restores, and migrating an existing Termux setup.

## Setup

### Fresh install
1. Download `AntigravityStandalone-v<version>-arm64-v8a.apk` (or `universal`) from [Releases](https://github.com/MasterPieceZez/antigravity-android/releases). A 64-bit (`arm64-v8a` or `x86_64`) device is required by the Antigravity CLI. Later app updates can use `AntigravityUpdate-v<version>-universal-lite.apk` without re-downloading the full bootstrap.
2. Open the app, grant storage/battery permissions if prompted (optional—downloads and shares fall back to MediaStore / `~/inbox`), and tap **Install Antigravity Automatically**.

### Port from an existing Termux install
In your existing Termux app, run:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Then open Antigravity and choose **Import Backup / Port Termux (.tar.zst)**. Paths inside the archive are remapped to `com.agy.os` during restore.

## Security notes
- Local bridge requests on `127.0.0.1:4401` validate `Origin` headers and require a per-install random token stored at `~/.agy_bridge/bridge.token` (`0600`).
- `network_security_config.xml` strictly enforces HTTPS for Google Remote Control, OAuth, and GitHub domains, while allowing cleartext HTTP for `localhost`/`127.0.0.1` and user-configured LAN/Tailscale/SSH-tunnel Hubs (with an in-app warning for non-HTTPS remote endpoints). `file://` WebView access is disabled.

## Support & Donations

If you find Antigravity for Android useful, you can support ongoing development by sending **Gram (`GRAM`)** over the **TON** network:

- **Network:** TON (The Open Network)
- **Asset:** Gram (`GRAM`)
- **Wallet Address:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## License
- **GPL-3.0**, forked from [termux/termux-app](https://github.com/termux/termux-app).
- Built with AI assistance and tested on real hardware (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36).
