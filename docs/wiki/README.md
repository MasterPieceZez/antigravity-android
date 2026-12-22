# Antigravity for Android — Documentation Wiki

Complete technical and user documentation for every subsystem of **Antigravity for Android** (`com.agy.os`), available in **all 9 app languages**:

| Language | Code | README | Full Wiki |
|---|---|---|---|
| **English** | `en` | [README.md](../../README.md) | [Open Wiki →](en/README.md) |
| **فارسی (Persian)** | `fa` | [README.fa.md](../../README.fa.md) | [مشاهده ویکی →](fa/README.md) |
| **العربية (Arabic)** | `ar` | [README.ar.md](../../README.ar.md) | [فتح الويكي →](ar/README.md) |
| **עברית (Hebrew)** | `he` | [README.he.md](../../README.he.md) | [פתח ויקי →](he/README.md) |
| **Español (Spanish)** | `es` | [README.es.md](../../README.es.md) | [Abrir Wiki →](es/README.md) |
| **Русский (Russian)** | `ru` | [README.ru.md](../../README.ru.md) | [Открыть вики →](ru/README.md) |
| **Türkçe (Turkish)** | `tr` | [README.tr.md](../../README.tr.md) | [Wiki'yi Aç →](tr/README.md) |
| **हिन्दी (Hindi)** | `hi` | [README.hi.md](../../README.hi.md) | [विकि खोलें →](hi/README.md) |
| **简体中文 (Simplified Chinese)** | `zh-CN` | [README.zh-CN.md](../../README.zh-CN.md) | [打开维基 →](zh-CN/README.md) |

## Wiki Chapters (Every Language)
1. **01 — Architecture & Setup** — package layout, bootstrap, `start_hub.sh`, `LocalBridgeServer`, fresh install, experimental `arm7` hybrid (`glibc 2.44` + `agy.va39`), Termux porting.
2. **02 — UI, Control Center & Terminal** — WebView, `AntigravityJsBridge`, Control Center, Floating Pill, multi-tab terminal, Quick Settings tiles, Share Sheet inbox, microphone, notifications, wake locks, themed icon.
3. **03 — V2Ray Proxy & Remote Hub** — built-in Xray-core proxy (no `VpnService`), protocols, `v26.12.22+` flat outbounds, subscriptions, QR scan, routing switches, latency testing, Remote/LAN/Tailscale/SSH Hubs.
4. **04 — Accounts, Backup & Updates** — multi-account Keystore snapshots, quota failover, `.tar.zst` backups with `zstd 1.5.7`, restore safeguards, `InAppUpdater` with `SHA256SUMS.txt`, beta channel, region bypass.
5. **05 — Languages, Security & Diagnostics** — 9 languages, Smart BiDi/RTL, App Lock, network security, encrypted opt-in bug reporting (`docs/PRIVACY.md`), troubleshooting guide.
