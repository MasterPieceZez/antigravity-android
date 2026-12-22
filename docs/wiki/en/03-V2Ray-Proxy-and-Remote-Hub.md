# 03 — V2Ray Proxy & Remote Hub (Complete Reference)

[← UI, Control Center & Terminal](02-UI-Control-Center-and-Terminal.md) | [Wiki Home](README.md) | [Next: Accounts, Backup & Updates →](04-Accounts-Backup-and-Updates.md)

![V2Ray / Proxy Panel](../assets/en/03-proxy.webp)

## 1. Built-In V2Ray / Xray-Core Proxy (No `VpnService`)

Implemented in **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`**, and **`AntigravityProxyTileService.kt`**. Runs an app-local Xray-core binary (`~/.agy_proxy/xray`) without claiming Android's `VpnService` slot, so your other apps and system VPNs stay untouched.

### Ports, Paths, Env & Pref Keys
- **Local SOCKS5 inbound:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`, `auth: "noauth"`, `udp: true`)
- **Local HTTP inbound:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **Sniffing on both inbounds:** `enabled: true`, `destOverride: ["http","tls","quic"]`, `routeOnly: true`
- **Files under `~/.agy_proxy/`:** `xray` (installed if `> 100 KB`, `0755`), `config.json` (`0600`), `xray.log` (`0600`), `xray.pid`, `version`, optional `geoip.dat` / `geosite.dat`
- **Xray child env:** `XRAY_LOCATION_ASSET=$PROXY_DIR`, `GOMEMLIMIT=48MiB`, `GOGC=50`
- **Keystore encryption:** alias `antigravity_proxy_profiles_v1` via `ResilientCredentialCipher`
- **SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`), `agy_proxy_active_id`, `agy_proxy_profiles_enc`, `agy_proxy_scope_hub` (`true`), `agy_proxy_scope_downloads` (`true`), `agy_proxy_scope_webview` (`true`), `agy_proxy_scope_terminal` (`false`), `agy_proxy_last_sub_url` (`""`)

### Limits & Timeouts
- **`MAX_PROFILES = 40`** (enforced on add, persist, export, import, subscription merge)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`, `read 15s`, follows redirects)
- **Xray release tag lookup:** `connect 6s`, `read 8s` (fallback constant: `v26.11.9`)
- **Download connection:** `connect 10s`, `read 30s`, max `5` redirects (HTTPS allowlist: `github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`)
- **Binary version probe:** `xray version`, timeout `5s`
- **Startup bind wait:** `35 × 100ms` (`3.5s`) polling `127.0.0.1:20809`
- **Stop sequence:** `SIGTERM` (verified `/proc/<pid>/cmdline` contains `"xray"`), `3 × 50ms`, then `SIGKILL`
- **Active HTTP ping (`testLatencyMs`):** `GET https://www.gstatic.com/generate_204` via `127.0.0.1:20809` (`5s` timeout, HTTP `200..399`)
- **Batch TCP ping (`testAllProfilesLatencyAndPickFastest`):** raw TCP `Socket.connect` with `Semaphore(6)`, `3s` timeout (does **not** test full TLS/REALITY handshake); unreachable sentinel `-2L`, untested `-1L`

### Supported URI Schemes & Protocols
- **`vless://`** — default port `443`, `encryption` default `"none"`, optional `flow`, default security `"none"`
- **`vmess://`** — Base64 JSON (`add`, `port`, `id`, `aid`, `scy`, `ps`, `net`, `tls`, `sni`, `host`, `path`, `alpn`, `fp`)
- **`trojan://`** — default port `443`, password from userInfo, default security `"tls"`
- **`ss://`** — SIP002 (`base64(method:password)@host:port` or plaintext, `@` inside passwords supported) and legacy `base64(method:password@host:port)`; IPv6 `[host]:port` supported; `?plugin=...` ignored
- **Raw Xray JSON** — direct paste only (must start with `{` and contain non-empty `outbounds[]`)

### Transports & Security Blocks (`buildStreamSettings`)
- **Security:** `tls` (`serverName`, `fingerprint`, `alpn[]`, `allowInsecure`) and `reality` (`serverName`, `fingerprint` default `"chrome"`, `publicKey`/`pbk`, `shortId`/`sid`, `spiderX`/`spx`, `mldsa65Verify`/`pqv`)
- **Transports:** `tcp`/`raw` (`headerType=http`), `ws` (`path`, independent `host`), `grpc` (`serviceName`, `authority`, `multiMode`), `httpupgrade` (`path`, `host`), `xhttp`/`splithttp` (`path`, `host`, `mode`, JSON `extra`), `http`/`h2` (`path`, comma-split `host[]`)
- **Default DNS (share-link configs):** `https://1.1.1.1/dns-query`, `https://8.8.8.8/dns-query`, `localhost` (`queryStrategy: "UseIPv4"`)

### Flat Outbound Settings & Legacy JSON Auto-Flattening
- Share-link parsers emit **flat `settings`** directly (compatible with modern `Xray-core v26.12.22+`):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (runs automatically during `buildFullXrayConfigJson`) flattens legacy `settings.vnext[0].users[0]` (`vless`/`vmess`) and `settings.servers[0]` (`trojan`/`shadowsocks`) into flat `settings`.
- **`ensurePrivateBypassRouting()`** prepends a loopback bypass rule (`127.0.0.0/8`, `::1/128` → `direct`) to existing `routing.rules`, or creates a full private-range bypass (`127/8`, `::1/128`, `10/8`, `172.16/12`, `192.168/16`).

### Xray-Core Download & Local Import
- Downloads `Xray-android-arm64-v8a.zip` or `Xray-android-amd64.zip` + `.dgst` first; verifies `SHA2-256 = <64 hex>` before extracting (throws `SecurityException` on mismatch).
- **Manual import (`importCoreFromUri`):** accepts `.zip` (`PK`) or raw ELF (`\x7fELF`), probes version with `xray version`.
- **`armeabi-v7a` (`arm7`) limitation:** `XTLS/Xray-core` publishes no `android-arm32` archive, so `selectXrayAssetName` returns `null`.

### Subscriptions (What IS & Is NOT Supported)
- **Supported:** `http://` and `https://` URLs, plain-text URI lists **or** Base64-encoded URI lists (standard or URL-safe Base64), auto-deduplication by trimmed URI (up to 40 profiles), last URL remembered.
- **NOT supported:** `hysteria2://`, `tuic://`, `wireguard://`, `socks://`, `ssr://`, Clash/Mihomo YAML, Sing-box JSON, SIP008 JSON, raw Xray JSON inside subscription bodies, payloads `> 2 MiB`, or automatic background refresh.

### `ProxyRoutingScope` & Failover
- **`hubEnabled` (`true`):** injects `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`), `ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`), and `NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) into `agy --hub`.
- **`downloadsEnabled` (`true`):** routes CLI installer, Xray downloader, and `InAppUpdater` via `getJavaNetProxy`.
- **`webViewEnabled` (`true`):** uses AndroidX `ProxyController` (`127.0.0.1:20809`, bypassing `<-loopback>`, `localhost`, `127.0.0.1`, `[::1]`, RFC1918 ranges).
- **`terminalEnabled` (`false`):** exports proxy env vars in **new** Built-in Terminal tabs.
- **Failover (`startWithFailover`):** if active node fails and `profiles.size > 1`, batch-pings others and attempts the fastest once. `lifecycleMutex` guards `start()`, download replacement, and import replacement.

---

## 2. Remote / Custom Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

![Remote / Custom Hub Dialog](../assets/en/04-remote-hub.webp)

- **Profile store:** `antigravity_prefs` / `remote_hub_profiles_json`, **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`), deduplicated by `id` or case-insensitive `url`, sorted by `lastUsedAt` desc.
- **URL normalization (`normalizeCustomHubUrl`):** accepts `http://`/`https://` or bare `host:port[/path]` (matches `^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`, prepends `http://`), port `1..65535`, preserves `#t=` token fragment.
- **Google Remote Control:** `https://antigravity.google.com/` (strictly HTTPS, allows Google auth hosts inside WebView, never auto-saved as custom profile, never permits self-signed SSL bypass).
- **LAN Exposure (`expose_hub_lan`):** sets `ANTIGRAVITY_CDE=true` when launching the local Hub and unlocks **Show LAN QR** (encodes `http://<lanIp>:4400/[#<fragment>]` as `560×560` ZXing QR).
- **QR Pairing:** scanning fills URL input when dialog is open, or prompts to save & connect when closed.
- **Endpoint Probe & Origin Check (`probeHubEndpoint`, 4s timeout):** sends `GET` (`100..599` reachable) plus `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat`; HTTP `401`/`403` without `Access-Control-Allow-Origin` / `WWW-Authenticate` warns `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`). Warns if `/#t=` token is missing.
- **HTTP Basic Auth:** checks `WebViewDatabase` saved credentials; prompts themed username/password dialog; **Clear saved logins** clears `WebViewDatabase` after confirmation.
- **Self-Signed SSL Approval:** cancels unless ALL hold: non-Google custom Hub, non-blank URL, not Google auth/Remote Control URL, `isTrustedHubUri(url)`. Approval is **in-memory session-only** (`sessionApprovedSslKeys` keyed by `"$origin#${error.primaryError}"`).
- **Cleartext HTTP Warning:** non-blocking `Toast.LENGTH_LONG` warning whenever connecting to an `http://` host other than `localhost`, `127.0.0.1`, or `::1`.
