# Antigravity for Android Wiki (English)

**English** | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

Welcome to the complete documentation wiki for **Antigravity for Android** (`com.agy.os`), an unofficial standalone Android app that runs **Google Antigravity (`agy`)** natively on Android without root or PRoot.

## Chapters

1. **[01 — Architecture & Setup](01-Architecture-and-Setup.md)**
   How the bundled Termux environment, `agy --hub`, `start_hub.sh`, and `LocalBridgeServer` work together — plus fresh installation, experimental `arm7` hybrid support (64-bit kernel / 32-bit ROM), and migrating from stock Termux.
2. **[02 — UI, Control Center & Terminal](02-UI-Control-Center-and-Terminal.md)**
   Fullscreen WebView, `AntigravityJsBridge`, Control Center, morphing Floating Pill, Quick Settings tiles, multi-tab built-in terminal, Share Sheet inbox, microphone/STT, notifications, idle sleep, and Android 13+ monochrome icon.
3. **[03 — V2Ray Proxy & Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Built-in Xray-core proxy (no `VpnService`), supported protocols, `Xray-core v26.12.22+` flat outbound format, subscriptions, QR scanning, per-part routing switches, latency tests, plus Remote/LAN/Tailscale/SSH/Google Remote Control Hubs.
4. **[04 — Accounts, Backup & Updates](04-Accounts-Backup-and-Updates.md)**
   Encrypted multi-account switching and quota failover, offline `.tar.zst` backup & restore (`zstd 1.5.7`), `InAppUpdater` with `SHA256SUMS.txt` verification, beta channel, and experimental region eligibility bypass.
5. **[05 — Languages, Security & Diagnostics](05-Languages-Security-and-Diagnostics.md)**
   All 9 supported languages, Smart BiDi/RTL engine, App Lock (Biometric/PIN/Pattern), security architecture, opt-in encrypted bug reporting (`bugs.plazix.xyz`), and common troubleshooting steps.

## Related Links
- [Main README](../../../README.md)
- [Privacy & Bug Reporting Policy](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [All Wiki Languages](../README.md)
