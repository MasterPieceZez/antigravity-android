# 01 — Architecture & Setup (Complete Reference)

[← Wiki Home](README.md) | [Next: UI, Control Center & Terminal →](02-UI-Control-Center-and-Terminal.md)

![Antigravity Hub UI](../assets/en/01-hub.webp)

## 1. Core Identity, SDK Targets & Build Config

- **Application ID / `sharedUserId`:** `com.agy.os` (installs cleanly alongside stock Termux `com.termux`)
- **SDK levels (`gradle.properties`):** `minSdkVersion=24` (Android 7.0), **`targetSdkVersion=28`** (Android 9 — required so executables inside app-private storage run directly without Android 10+ W^X `linker` restrictions), `compileSdkVersion=36`, `ndkVersion=29.0.14206865`
- **Gradle settings:** `org.gradle.jvmargs=-Xmx3072M`, `parallel=true`, `caching=true`, `android.useAndroidX=true`, `markwonVersion=4.6.2`
- **ABI filters & splits (`app/build.gradle`):** `arm64-v8a`, `x86_64`, `armeabi-v7a`, plus `universalApk true` (splits disabled when `-PagyLiteUpdate=true`)
- **Native packaging:** `jniLibs.useLegacyPackaging = true`, `ndkBuild` builds `libtermux-bootstrap.so` (`termux-bootstrap-zip.S` embeds `bootstrap-aarch64.zip`, `bootstrap-x86_64.zip`, or `bootstrap-arm.zip`; lite builds emit a 1-byte stub)
- **Bundled native CLI tools:**
  - `libzstd_cli.so` — cross-compiled `zstd 1.5.7` (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`, `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — compiled from `tools/agy_patch.c` (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **Release build:** `minifyEnabled true`, `shrinkResources true`, V1+V2+V3 signing (via `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD`)

### Upstream Bootstrap Archives (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. Exact On-Device Paths & Ports

### Local Ports
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** `agy --hub --hub-port=4400` Web UI & API server
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** `LocalBridgeServer` native HTTP bridge
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** Xray-core SOCKS5 inbound (`auth: "noauth"`, `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** Xray-core HTTP inbound

### Files & Directories (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (official binary on `arm64-v8a`/`x86_64`; 2-stage launcher on hybrid `arm7`)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (hybrid `arm7` real binary; symlinked via `$PREFIX/bin/agy → $HOME/.local/bin/agy`)
- `GLIBC_DIR`: `$PREFIX/glibc` (loader `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, marker `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- Logs & runtime state in `$BRIDGE_DIR`: `agy.log` (rotated to `agy.log.prev`), `install.log`, `hub.url` (`0600`), `hub.pid`, `bridge.token` (`0600`, 32 random bytes = 64 hex chars), `pending_notify.json`, `pending_open_url`, `hub.lock/pid`
- Bridge scripts: `$BRIDGE_DIR/start_hub.sh`, `$BRIDGE_DIR/dpkg_wrap.sh`, `$BRIDGE_DIR/agy_patch` (symlink or copy of `libagy_patch.so`, `0755`), `$HOME/.local/bin/xdg-open` (`0755`)
- APT/dpkg hook: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`, `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (original saved at `$PREFIX/bin/dpkg.real`)
- Default Hub config (`$HOME/.gemini/config/config.json`, `0600`, seeded **only** on fresh install): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`, `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`, `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`, `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`, `enableTerminalSandbox=false`, `permissionGrantsV2Migrated=true`
- Accounts dir: `$BRIDGE_DIR/accounts/` (`0700`)
- Proxy dir: `$HOME/.agy_proxy/` (`xray`, `config.json`, `xray.log`, `xray.pid`, `version`, `geoip.dat`, `geosite.dat`)
- Storage symlink: `$HOME/storage/shared` → `/storage/emulated/0`
- Share inbox: `$HOME/inbox` (or `<Downloads>/AntigravityInbox` with public Downloads access)
- Temp install dirs under `$PREFIX/tmp/`: `agy_a64_probe_<pid>`, `agy_glibc_setup`, `agy_arm7_upd`, `agy_curl_wrap`, `agy_install.sh`, `agydpkg.XXXXXX`

---

## 3. Environment Variables & Bundled Bridge Scripts

### `buildTermuxEnv()`
- `PREFIX`, `HOME`, `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`, `TMPDIR="$PREFIX/tmp"`, `TERM="xterm-256color"`, `LANG="en_US.UTF-8"`, `AGY_ENABLE_HUB="1"`, `AGY_CLI_DISABLE_AUTO_UPDATE="1"`, `BROWSER="$HOME/.local/bin/xdg-open"`, `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (if present)
- Added by `startHubAndBridge()`: `ANTIGRAVITY_CDE="true"` (when `expose_hub_lan` is on), `AGY_FORCE_RESTART="1"` (on forced restart), plus Xray proxy vars when Hub routing is enabled.
- Added by `start_hub.sh`: `RES_OPTIONS="attempts:2 timeout:2"`.
- Added by installers: `DEBIAN_FRONTEND=noninteractive`, `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (3 Scripts)
1. **`start_hub.sh`:** ensures `127.0.0.1 localhost` and `::1 localhost ip6-localhost` in `$PREFIX/etc/hosts`; creates `~/storage/shared`; kills legacy `bridge_server.py`; acquires atomic `mkdir` lock `$BRIDGE_DIR/hub.lock` (15 retries × `0.2s` = `3s`; stale if dead PID or empty PID file older than `5s`); ignores zombie PIDs (`Z` in `/proc/$p/stat`); rotates `agy.log` → `agy.log.prev`; handles `AGY_FORCE_RESTART=1` (SIGTERM wait `1s`, then SIGKILL); launches `agy --hub --hub-port=4400` via `stdbuf -oL -eL` + `setsid`/`nohup` and writes `hub.pid`.
2. **`xdg-open`:** accepts `http://`/`https://` URLs only, atomically writes `$BRIDGE_DIR/pending_open_url` (watched by `FileObserver` and `pollForHubUrl` for OAuth/external browser handoff), logs `[xdg-open] <url>` to `agy.log`.
3. **`dpkg_wrap.sh`:** replaces `$PREFIX/bin/dpkg` (real binary at `dpkg.real`). For non-`.deb` calls passes through directly. For `.deb` files or directories containing `.deb`s, unpacks each package, patches `DEBIAN/*` (`agy_patch --file`) and the filesystem tar stream (`agy_patch --tar`) from `com.termux`→`com.agy.os`, recomputes `DEBIAN/md5sums`, chmods maintainer scripts `0755`, repacks with `dpkg-deb -Znone`, runs `dpkg.real`, and calls `repair_wrapper_link` so `apt upgrade dpkg` cannot remove the wrapper.

---

## 4. `LocalBridgeServer` HTTP API (`127.0.0.1:4401`)

### Security & Framing Checks
- **Bind retries:** 3 attempts (`500ms × attempt` backoff), backlog `16`, semaphore `16` concurrent clients, `soTimeout=5000ms`, max header `16 KB`, max body `32 KB` (`413 payload_too_large`).
- **`Host` validation:** must be `127.0.0.1`, `localhost`, `127.0.0.1:4401`, or `localhost:4401` (else `403 forbidden_host`).
- **`Origin` validation (when present):** `http`/`https`, host `localhost`/`127.0.0.1`, port `4400` or `4401` (else `403 forbidden_origin`).
- **`OPTIONS *`:** `204 No Content` CORS preflight (no token required, `Max-Age: 600`).
- **Auth on all other methods:** constant-time `MessageDigest.isEqual` check on `X-Bridge-Token` vs `~/.agy_bridge/bridge.token` (else `403 unauthorized`).
- **Framing:** rejects chunked transfer (`501 chunked_unsupported`), negative/invalid `Content-Length` (`400`), truncated bodies (`400`), malformed request lines (`400`). Responses include `Cache-Control: no-store`, `Connection: close`.

### Endpoints
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** returns `409 restart_in_progress` if already restarting; otherwise runs `restartHub()`, broadcasts `com.agy.os.ACTION_HUB_URL_UPDATED` on success, returns `200` (`ok:true`) or `503` (`ok:false`).
- **`POST /notify`:** parses JSON (`title` default `"Antigravity"` max 120 chars, `body` default `"Agent task finished"` max 500 chars), posts native notification, returns `200 {"ok":true}`.
- **Fallback → `404 {"ok":false,"error":"not_found"}`.**

---

## 5. Exact Cold-Launch-to-Running Lifecycle

1. **`AntigravityMainActivity.onCreate`:** `initPaths`, `BugReportManager.installCrashHandler`, `syncCustomHubOrigin`, async `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`, `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`, loads prefs (`setup_dismissed`, `keep_screen_on`, recents privacy), starts & binds `TermuxService`.
2. **`TermuxService`:** starts `AntigravityBackgroundController` → launches `LocalBridgeServer` (`4401`), inotify `FileObserver` on `$BRIDGE_DIR` (`CLOSE_WRITE | MOVED_TO` for `pending_notify.json` & `pending_open_url`), and the Hub monitor loop.
3. **Bootstrap (`runBootstrapSequence`):** blocks with `agy_splash_lite_error` if `AGY_LITE_UPDATE && !isBootstrapReady()`. Runs `TermuxInstaller.setupBootstrapIfNeeded()`, marks bootstrap complete, calls `provisionBridgeAssets()` (token, dirs, storage symlink, fresh `config.json`, scripts, `agy_patch`, `dpkg` wrapper).
4. **Setup screen:** shown only if missing All Files Access or Battery Optimization exemption and `!setup_dismissed`.
5. **CLI check:** if `isCustomHubMode` or `isAgyInstalled()`, calls `bootAntigravityHub()`; else shows onboarding.
6. **Hub boot & polling:** starts/applies proxy → if local mode, reconciles accounts & runs `start_hub.sh` → `pollForHubUrl(20000L)` (poll every `150ms`; extends deadline `+180s` if Google OAuth URL appears; matches `HUB_URL_REGEX` + `isHubHttpReady()` HTTP `100..499`; if HTTP ready without `#t=` token for `>= 4s`, falls back to `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"`).
   - `restartHub()` uses `35000ms` timeout; reconnect flow uses `12000ms`.
7. **WebView loads URL** → splash hides, pill updates, 6-hour throttled launch check runs for announcements & updates.
8. **Broadcast Intents:** `com.agy.os.ACTION_HUB_URL_UPDATED`, `com.agy.os.ACTION_SERVICE_STOPPED`, and shortcuts `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### 3-Layer `com.termux` → `com.agy.os` Patching
Both strings are **exactly 10 ASCII bytes**, so offsets never shift:
1. **Build time (`patchBootstrapZip`):** patches all non-compressed entries inside `bootstrap-*.zip`.
2. **Runtime APT (`dpkg_wrap.sh` + `libagy_patch.so`):** patches `.deb` control metadata & filesystem tar streams automatically on every `apt`/`dpkg` install.
3. **Hybrid `arm7` runtime (`patchGlibcPaths`):** patches regular non-symlink files inside `$PREFIX/glibc`.

---

## 6. Fresh Install & APK Variants

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Standard 64-bit ARM phones (uses Google's official `https://antigravity.google/cli/install.sh`; needs `>= 150 MB` free space).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — Emulators/ChromeOS/x86_64. *Caveat:* Google does not publish `android_amd64.json` (only `android_arm64` and `linux_amd64`), so `install.sh` returns 404; use **Remote / Custom Hub** to connect to a host `agy --hub`.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — Experimental `arm7` hybrid (64-bit kernel / 32-bit ROM only; needs `>= 600 MB` free space).
- **`AntigravityStandalone-v<ver>-universal.apk`** — All ABIs bundled together.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — ~5 MB in-place updater without bootstrap (keeps your Linux environment intact).

During install, a `curl` wrapper in `$TMPDIR/agy_curl_wrap` forces `--progress-meter` so the app parses `%` and transfer speed live (throttled at `150ms`, stall warning after `25s`). Runs under `setsid` emitting `__AGY_INSTALL_PID__=$$` so Cancel kills the entire process group cleanly.

---

## 7. Experimental `arm7` Hybrid Mode (64-bit Kernel / 32-bit ROM)

Many 2019–2023 budget devices ship a **64-bit CPU + 64-bit AArch64 Linux kernel** with a **32-bit Android ROM (`armeabi-v7a` / `armv8l`, no `/system/bin/linker64`)**.

### Device Compatibility
- **Works on:** 64-bit AArch64 kernel + 32-bit ROM + **ARMv8.1+ LSE atomics**.
  - Verified live running **CLI `1.6.2` / Server `2.42.0`** on **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14, kernel `4.19.191`)**.
  - Other likely-compatible models: Samsung Galaxy A03/A04/A12/A13 (32-bit ROM variants), select Helio G35/G80/G85, Unisoc, and budget Redmi/Realme/Moto E & G models.
- **Does NOT work on:** true 32-bit CPUs (`armv7l`), 64-bit CPUs with a 32-bit kernel, or CPUs lacking LSE atomics (`SIGILL` exit `132`).

### Exact Hybrid Install Pipeline
1. **132-byte ELF kernel probe (`isAarch64KernelCapable`):** writes a static AArch64 `exit(42)` ELF (`AARCH64_EXIT42_PROBE_HEX`) to `$PREFIX/tmp/agy_a64_probe_<pid>`, strips `LD_PRELOAD`/`LD_LIBRARY_PATH`, executes, requires exit code **`42`**.
2. **Storage check:** requires **`>= 600 MB`** free (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **Isolated `glibc 2.44` (`aarch64`):** downloads `glibc_2.44_aarch64.deb` from `packages-cf.termux.dev`, verifies SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6`, unpacks to `$PREFIX/glibc`, removes `include`/`share/i18n`/`share/locale` to save storage, patches `com.termux`→`com.agy.os` via `patchGlibcPaths()`, writes `etc/hosts` (`127.0.0.1 localhost`, `::1 localhost ip6-localhost`), `etc/nsswitch.conf` (`hosts: files dns`), `etc/host.conf` (`order hosts,bind`), symlinks `etc/resolv.conf`, writes `.agy_patched_v244`.
4. **`agy.va39` binary:** downloads `antigravity-termux-standalone.tar.gz` from `wallentx/antigravity-cli-termux` (`releases/latest`), extracts `agy.va39` to `$PREFIX/bin/agy.va39` (backing up prior binary to `.bak`), logs SHA-256 to `install.log`.
5. **2-stage clean-exec launcher (`~/.local/bin/agy`, symlinked at `$PREFIX/bin/agy`):**
   - Stage 1 checks `_AGY_CLEAN != 1`, unsets `LD_PRELOAD` and `LD_LIBRARY_PATH`, re-execs `$PREFIX/bin/sh` to evict 32-bit `libtermux-exec.so` from memory.
   - Stage 2 exports `GODEBUG=netdns=cgo` and `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"`, then execs `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"`.
6. **Verification & rollback:** runs `agy --version`; exit `132` rolls back `.bak` and reports missing LSE atomics.
7. **Auto-update protection:** `AGY_CLI_DISABLE_AUTO_UPDATE=1` prevents `agy` from overwriting the custom launcher.
8. **Current limitation:** `XTLS/Xray-core` publishes no `android-arm32` zip, so the built-in proxy is unavailable on `armeabi-v7a`.

---

## 8. Migrating From Stock Termux

In your existing stock Termux app:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Open Antigravity → Control Center → **Offline Backup & Restore** → **Restore Backup (.tar.zst)**. All paths are remapped safely from `com.termux` to `com.agy.os`.
