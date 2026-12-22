# 05 — Languages, Security & Diagnostics (Complete Reference)

[← Accounts, Backup & Updates](04-Accounts-Backup-and-Updates.md) | [Wiki Home](README.md)

![Bug Report Preview (LTR JSON)](../assets/en/06-bug-report.webp)

## 1. All 9 Languages & Smart BiDi/RTL (`AntigravityLocaleHelper.kt`, `persian_bidi.js`)

Pref: `antigravity_prefs` / `app_locale` (`""` = System Default). Applied via `wrapContext()` (`Locale`, `LocaleList`, `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()`.

### Resource Mapping & String Counts
- **`en`** → `res/values/` (LTR) — `163` base + `436` `antigravity_strings.xml` = **`599` Android strings**
- **`fa` (فارسی)** → `res/values-fa/` (**RTL**) — **`531`** Android + **`1,018`** Hub JSON keys
- **`ar` (العربية)** → `res/values-ar/` (**RTL**) — **`530`** Android + **`1,018`** Hub JSON keys
- **`he` (עברית)** → `res/values-iw/` (**RTL**; `normalizeTag` maps `he`/`iw`) — **`530`** Android + **`1,018`** Hub JSON keys
- **`es` (Español)** → `res/values-es/` (LTR) — **`530`** Android + **`1,018`** Hub JSON keys
- **`ru` (Русский)** → `res/values-ru/` (LTR) — **`530`** Android + **`1,018`** Hub JSON keys
- **`tr` (Türkçe)** → `res/values-tr/` (LTR) — **`530`** Android + **`1,018`** Hub JSON keys
- **`hi` (हिन्दी)** → `res/values-hi/` (LTR) — **`530`** Android + **`1,018`** Hub JSON keys
- **`zh-CN` (简体中文)** → `res/values-zh-rCN/` (LTR) — **`530`** Android + **`1,018`** Hub JSON keys

### Smart BiDi/RTL & Font Scoping (`persian_bidi.js`)
- **Offline font:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`, weights `100..900`, `font-display: block`), strictly scoped to **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** so Latin/Cyrillic/Hebrew/etc. keep native typography.
- **BiDi prose (`enableBidi`, default `true`):** `unicode-bidi: plaintext` on prose/inputs + `[data-agy-bidi="1"]`.
- **Strict LTR locking:** `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;` on `pre, code, kbd, samp, .monaco-editor, .xterm`, diffs, terminals, shortcut badges, hex colors, CSS units, and Bug Report JSON previews (`TEXT_DIRECTION_LTR` + `Gravity.START`).
- **React-safe translation:** tracks originals in `WeakMap`s (`origText`, `origAttr`, `origDir`, `origChromeDir`) so live language switching restores originals first. New non-prose DOM subtrees translate synchronously in `MutationObserver` (zero pop-in); prose throttles at `110ms` + `requestAnimationFrame`.

---

## 2. App Lock (`AntigravityLockController.kt`, `AntigravityLockStore.kt`)

- **Methods (`app_lock_method`):** `NONE`, `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`, + `DEVICE_CREDENTIAL` on API 30+), `PIN` (**4–8 digits**), `PATTERN` (3×3 grid, **`>= 4` unique nodes `0..8`**).
- **Hashing:** 16-byte `SecureRandom` salt + **`1,000` rounds of `SHA-256`** (`"$salt:${method}:$secret"`), constant-time `MessageDigest.isEqual()`.
- **Relock timeouts (`app_lock_relock_timeout_sec`):** `0` (Immediate), **`15`** (default), `60`, `300` seconds. Measured via `SystemClock.elapsedRealtime()`; skips config changes and single external intent round-trips.
- **Brute-force cooldown:** **`5` failed attempts → `30s` lockout** (`500ms` UI ticker, keypad disabled at `alpha=0.45f`).
- **Recents privacy (`app_lock_recents_privacy`, default `false`):** toggles `WindowManager.LayoutParams.FLAG_SECURE`.

---

## 3. Permissions & Network Security

### `AndroidManifest.xml` (14 Permissions + Key Flags)
- Flags: `allowBackup="false"`, `installLocation="internalOnly"`, `supportsRtl="true"`, `requestLegacyExternalStorage="true"`, `FileProvider` `exported="false"`.
- Custom dangerous permission: `com.agy.os.permission.RUN_COMMAND`.
- Permissions: `ACCESS_NETWORK_STATE`, `INTERNET`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, `api.github.com`.
- **Base config:** `cleartextTrafficPermitted="true"` with system CA trust anchors (enables `localhost`/`127.0.0.1` and user-configured LAN/Tailscale/SSH-tunnel HTTP Hubs).

---

## 4. Opt-In Encrypted Bug Reporting (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

Full policy: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **Strictly OFF by default** (`agy_bug_reports` / `opt_in_enabled`), asked once on update, never nags again.
- **Pending queue:** `<noBackupFilesDir>/agy_bug_reports_pending/` (max `3` snapshots; `24h` cooldown per fingerprint for non-fatals; crashes bypass cooldown).
- **Endpoint:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`, `read 8s`, no redirects, routes via local Xray proxy if running). Receiver stores zero IPs/access logs and **auto-deletes after 14 days**.
- **Encryption:** gzip UTF-8 JSON → **AES-256-GCM** (random 32-byte key, 12-byte IV, 128-bit tag, AAD `"agy-bug-report-v1"`) → key wrapped with **RSA-2048 OAEP-SHA-256**. Envelope cap: **`64 KB`** (server decompress cap: `256 KB`).
- **Categories:** `crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`.
- **Fingerprint:** first 12 hex chars of `SHA-256(category|errorClass|topAppFrame)`.
- **Schema caps:** `MAX_LOG_LINES = 240`, line `<= 850` chars, `message <= 1000`, `user_note <= 1000`, `stacktrace <= 18000` (preview dialog truncates display at `6000` chars; full JSON still uploaded).

### All 12 Redaction Regexes
- **Stage 1 (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`, (2) URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`, (3) `Authorization` / `Bearer` headers, (4) JSON secret fields (`access_token`, `password`, `privateKey`, `publicKey`, `shortId`, etc.), (5) JSON UUID `"id"`, (6) known prefixes (`ya29.`, `AIza`, `gh[pousr]_`, `sk-`, JWT `eyJ...`), (7) emails.
- **Stage 2 (`BugReportPayloadBuilder.redactDeep`):** (8) `Cookie`/`Set-Cookie`/`X-API-Key` headers, (9) generic `http(s)://...` URLs → `[REDACTED_URL]`, (10) IPv4 addresses → `[REDACTED_IP]`, (11) emails, (12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`.

### Noise Filter (`isLikelyNoise`)
Never filters `crash` or `manual`. Drops `CancellationException`, `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `NoRouteToHostException`, `SocketException`, `InterruptedIOException`, `SSLException`, `IllegalArgumentException` (for `proxy`/`backup`), and expected user/disk errors (`enospc`, `permission denied`, `malformed`, `user cancelled`, etc.).

### `v1.3.3-beta1` Diagnostic Sections Inside `logs[]`
1. **`=== diagnostics ===`:** `abis`, `is64bit`, `hw`/`board`/`soc` (API 31+), `kernel`, `webviewPkg`/`ver`/`vc`, `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`), `appHeap`/`disk`, `net` (`wifi`/`cell`/`vpn`/`validated`), `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`), `bin` (incl. `k64`/`glibc`/`glibcPatched`/`va39` on `arm7`), `hubProc` (`pid`, `State`, `VmRSS`, `VmSize`, `Threads`), `uname -a`.
2. **`=== hub_probe ===`:** `port4400`, sanitized `parsedHubUrl`, 4 live GET probes (`127.0.0.1:4400/` & `/main.js` identity, `localhost:4400/` & `/main.js` gzip — status, bytes, cl, enc, ms), `lastDomProbe`.
3. **`=== webview_events ===`** (last 50 of 80 UTC ring buffer): `PAGE_START`, `PAGE_DONE`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `RENDER_GONE` (`didCrash`, `priorityAtExit`), `JS_ERR`, `JS_WARN`, `DOM`.
4. **`WEBVIEW_DIAG_JS` (document-start):** captures up to `25` uncaught `error`, failed `<script>`/`<link>`, and `unhandledrejection` events before `/main.js` boots.
5. **`DOM_PROBE_JS` (`t+2s` & `t+7s`):** read-only `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (never chat text or tokens).
6. **Log tails:** `agy.log` (55 lines), `agy.log.prev` (20 lines), `xray.log` (25 lines), `install.log` (20 lines).

---

## 5. Known Quirks & Bugs (From Source Audit)

1. **`agent_bridge.js` `isFaUi()`:** currently checks `enablePersianUi` (`norm != "en"`), so non-English non-Persian locales (`ar`, `he`, `es`, `ru`, `tr`, `hi`, `zh-CN`) may show Persian text on the injected Header Controls button, Mic Tester card, and Gallery Attach item.
2. **Language Picker dialog contrast:** radio items can render dark text on a dark background in dark mode (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** `btn_proxy_*`, `sheet_btn_report_bug`, `summary_proxy`, and `chevron_proxy` are missing from explicit secondary-styling ID lists.
4. **Legacy WebView `agent_busy` fallback:** `window.AntigravityAndroid` fallback drops `agent_busy` transitions (auto wake lock & idle sleep busy guard require `AntigravityBridge.postMessage`).
5. **`persian_bidi.js` regexes:** dynamic model-name & credits-toggle regexes currently run only for `lang === 'fa'`.
6. **Embedded Terminal colors:** terminal overlay uses hardcoded dark palette rather than `HubThemeSnapshot`.

---

## 6. Step-by-Step Troubleshooting

- **Hub runs in Terminal (`hub_running: true`), WebView is blank dark:**
  1. Test inside Built-in Terminal:
     ```bash
     curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
     ```
     Expected: `200 15879908 ...` (proves `agy` is healthy!).
  2. Test `curl -sS --compressed ... http://localhost:4400/main.js` (catches FakeIP VPN / gzip issues).
  3. Close heavy tabs/apps (parsing `15.9 MB` `main.js` takes ~80–150 MB of V8 heap).
  4. Try `127.0.0.1:4400/#t=...` with VPN off briefly, or send a **`v1.3.3-beta1+`** Bug Report to inspect `webview_events` + `hub_probe`.
- **Android 12+ Phantom Process Killer (`signal 9`):** Control Center → `Hub, Logs & Updates` → **Android 12+ Fix** and run the copied `adb shell` command once.
- **`arm7` 32-bit kernel error:** device booted a 32-bit Linux kernel or has a true 32-bit CPU (`armv7l`). Native `agy.va39` cannot execute.
- **`arm7` exit `132` (`SIGILL`):** CPU lacks ARMv8.1+ LSE atomics.
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** ensure `$PREFIX/etc/hosts` and (on `arm7`) `$PREFIX/glibc/etc/hosts` contain `127.0.0.1 localhost` and `::1 localhost`.
- **Xray legacy JSON error:** re-import the profile so `flattenLegacyOutbound()` converts `vnext`/`servers` to flat `settings`.
- **`x86_64` emulator `android_amd64` 404:** expected — use **Remote / Custom Hub** to point at a host `agy --hub`.
