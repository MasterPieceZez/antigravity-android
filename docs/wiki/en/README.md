# Antigravity for Android Wiki (English)

**English** | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

Complete, source-verified technical and user reference for **every subsystem, setting, path, port, preference key, limit, error code, and edge case** of **Antigravity for Android** (`com.agy.os`, current source `v1.3.3-beta1` / `versionCode 144`, stable `v1.3.2` / `versionCode 143`).

![Antigravity Hub UI](../assets/en/01-hub.webp)

## Chapters

1. **[01 — Architecture & Setup](01-Architecture-and-Setup.md)**
   Full package layout (`com.agy.os`), ports (`4400`, `4401`, `20808`, `20809`), `LocalBridgeServer` API & security, `start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`, `com.termux`→`com.agy.os` 3-layer patching, exact lifecycle from cold launch to idle sleep, APK variants, official vs experimental `arm7` hybrid (`glibc 2.44` + `agy.va39` + 132-byte ELF probe), `x86_64` caveat, and Termux migration.
2. **[02 — UI, Control Center & Terminal](02-UI-Control-Center-and-Terminal.md)**
   Every single button, switch, slider, summary, dialog, and pref key across all **7 Control Center accordions**, Quick Actions bar, Floating Pill drag/snap/morph mechanics, Built-in multi-tab Terminal (12 extra keys, font zoom `16..56`), Hardware Keyboard shortcuts, `AntigravityJsBridge` (`agent_bridge.js`, mic tester, gallery attach, swipe-to-Projects, stream-resume guard), file limits/magic bytes/Share Sheet inbox, idle sleep, wake locks, notifications, Quick Settings tiles, and theme sync.
3. **[03 — V2Ray Proxy & Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Local Xray-core (`20808`/`20809`, no `VpnService`), all 4 URI protocols + transports + REALITY/XHTTP/gRPC/WS params, SHA2-256 download/import flow, `v26.12.22+` flat outbound auto-flattening, subscription parsing limits (Base64/plain, `MAX_PROFILES=40`, 2 MiB cap, what isn't supported), `ProxyRoutingScope` env vars & WebView `ProxyController` rules, latency & failover, Quick Settings Proxy tile, `armeabi-v7a` caveat, plus Remote/Custom Hub URL rules, Google Remote Control, LAN QR pairing (`ANTIGRAVITY_CDE=true`), Basic Auth, self-signed SSL, and cleartext warnings.
4. **[04 — Accounts, Backup & Updates](04-Accounts-Backup-and-Updates.md)**
   Multi-account snapshot storage (5 standard files + recursive discovery), `ResilientCredentialCipher` (`AGYENC1`/`AGYENC2` Keystore + fallback key), quota failover triggers/cooldown (`30m`), reconcile logic, all 3 `BackupMode`s (`FULL`, `PACKAGES_ONLY`, `CONFIG_PROJECTS`), `zstd 1.5.7` flags & TOCTOU SHA-256 check, atomic swap & crash recovery, `chmod 0755` repair, Termux porting (`libagy_patch.so` `--tar`/`--check-tar`), `InAppUpdater` allowlists & `SHA256SUMS.txt` flow, asset priority, beta channel, ETag caching, and region eligibility bypass.
5. **[05 — Languages, Security & Diagnostics](05-Languages-Security-and-Diagnostics.md)**
   All 9 locales (`en`, `fa`, `ar`, `he`/`values-iw`, `es`, `ru`, `tr`, `hi`, `zh-CN`), string & JSON parity counts (`599`/`530`/`1018`), `persian_bidi.js` Vazirmatn `unicode-range` & LTR locking, App Lock (`BIOMETRIC`/`PIN`/`PATTERN`, 4–8 digits, 1000-round SHA-256, 5-attempt/30s cooldown, `FLAG_SECURE`), all 14 `AndroidManifest` permissions, `network_security_config.xml`, complete encrypted Bug Reporting schema (`RSA-OAEP-256+A256GCM`, all 12 redaction regexes, noise filter, fingerprint formula, `v1.3.3-beta1` `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS`), known UI quirks/bugs, and step-by-step troubleshooting.

## Related Links
- [Main README](../../../README.md)
- [Privacy & Bug Reporting Policy](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [All Wiki Languages](../README.md)
