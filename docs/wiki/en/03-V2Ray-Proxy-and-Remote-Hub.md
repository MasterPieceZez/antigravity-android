# 03 — V2Ray Proxy & Remote Hub

[← UI, Control Center & Terminal](02-UI-Control-Center-and-Terminal.md) | [Wiki Home](README.md) | [Next: Accounts, Backup & Updates →](04-Accounts-Backup-and-Updates.md)

## Built-In V2Ray / Xray-Core Proxy (No `VpnService`)

Implemented in **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`**, and **`AntigravityProxyTileService.kt`**.

Unlike system VPN apps, the proxy runs an **app-local Xray-core process** (`~/.agy_proxy/xray`) without claiming Android's `VpnService` slot. Your other apps and system VPNs keep working untouched.

### Supported Protocols & Transports
- **`VLESS`** — TCP, WebSocket (with independent WS `host`), gRPC, XHTTP, REALITY, TLS, IPv6.
- **`VMess`** — standard `vmess://` Base64 JSON configs.
- **`Trojan`** — TLS/WS/gRPC/TCP.
- **`Shadowsocks`** — standard and SIP002 (`@` inside passwords supported).
- **Raw Xray JSON** — paste custom Xray outbound or full JSON configs directly.

### `Xray-core v26.12.22+` Compatibility
- `V2RayConfigBuilder` generates **flat outbound `settings`** across all 4 protocols (compatible with `Xray-core v26.12.22+`, which removed legacy `vnext`/`servers` wrappers).
- Legacy custom JSON configs are **auto-flattened** safely and WebSocket `host` is written independently.
- Downloaded Xray archives are verified against upstream `SHA2-256` digest files before extraction.

### Adding & Managing Profiles
- **Single URI / Raw JSON:** paste `vless://`, `vmess://`, `trojan://`, `ss://`, or raw JSON.
- **QR Code Scan:** scan directly from camera.
- **Subscription URLs:** supports `http://` and `https://` (follows redirects and routes through the active proxy if enabled), both **plain-text URI lists** and **Base64-encoded** lists.
  - Up to **40 profiles** (`MAX_PROFILES = 40`), auto-deduplicated, saved in a single encrypted Keystore batch write.
  - Remembers the last subscription URL for quick re-import.
  - *Not yet supported:* Clash/Mihomo YAML or Sing-box JSON subscriptions, or automatic background refresh.
- **Latency Testing & Sorting:** tests active/saved nodes and sorts by lowest ping.
- **Lifecycle Safety:** mutex-guarded start/stop prevents race conditions and orphan `xray` processes; stopping Xray is also enforced automatically before backup restores.

### Per-Part Routing Switches (`ProxyRoutingScope`)
Route only the parts of Antigravity you need:
- **Hub (`hubEnabled`):** passes proxy env vars (`HTTP_PROXY`, `HTTPS_PROXY`, `ALL_PROXY`, `NO_PROXY`) to `agy --hub`.
- **Downloads & Updates (`downloadsEnabled`):** routes CLI installer, Xray-core downloader, and `InAppUpdater` APK downloads through the proxy.
- **WebView (`webViewEnabled`):** applies proxy settings strictly to the app's WebView via AndroidX `ProxyController`.
- **Terminal (`terminalEnabled`):** exports proxy env vars inside new Built-in Terminal sessions (default `false`).

`NO_PROXY` always bypasses `localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`.

### `armeabi-v7a` (`arm7`) Note
`XTLS/Xray-core` currently publishes only `Xray-android-arm64-v8a.zip` and `Xray-android-amd64.zip` (no `android-arm32` zip), so the in-app Xray proxy is unavailable on `armeabi-v7a` devices for now.

---

## Remote / Custom Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

Connect the fullscreen Android UI to a Hub running somewhere else — your PC, VPS, homelab, or Google Remote Control:
- **Local Hub (default):** `http://localhost:4400` inside the phone.
- **Google Remote Control:** `https://antigravity.google.com/` (strictly HTTPS, supports Google OAuth inside WebView).
- **Custom Remote Hub:** LAN (`192.168.x.x:4400`), Tailscale IP/MagicDNS, reverse proxy (`https://hub.example.com`), or SSH tunnel (`http://localhost:4400`).
- **Saved Profiles:** store multiple remote Hub endpoints with labels and switch in one tap.
- **QR Pairing:** scan a Hub URL directly from camera.
- **LAN Exposure Toggle:** optionally sets `ANTIGRAVITY_CDE=true` when launching the local Hub so other devices on your LAN can reach it.
- **Auth & SSL:** supports HTTP Basic Auth challenges and explicit per-session approval prompts for self-signed HTTPS certificates on custom non-Google Hubs. Non-HTTPS remote URLs display an explicit security warning.
- **Diagnostics Integration:** active Remote/Custom Hub status is automatically reflected in **View Hub Logs** and **Bug Reports**.
