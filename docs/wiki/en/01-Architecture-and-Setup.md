# 01 — Architecture & Setup

[← Wiki Home](README.md) | [Next: UI, Control Center & Terminal →](02-UI-Control-Center-and-Terminal.md)

## High-Level Architecture

Antigravity for Android packages a complete Termux-compatible Linux environment inside a single APK using its own Android application ID (`com.agy.os`), so it installs cleanly side by side with stock Termux (`com.termux`).

### Core Components
- **`AntigravityMainActivity.kt`:** main fullscreen host activity managing the Hub WebView, splash screen, onboarding, terminal overlay, Floating Pill, App Lock overlay, and lifecycle events.
- **`AntigravityEngine.kt`:** manages paths (`FILES_DIR`, `PREFIX_DIR`, `HOME_DIR`, `BRIDGE_DIR`), bootstrap readiness, automatic CLI installation, Hub startup/restart/polling, diagnostics, GitHub release checks, and public announcements.
- **`AntigravityHubViewModel.kt`:** tracks UI phases (`Initializing`, `SetupPermissions`, `Onboarding`, `Booting`, `Running`, `Error`) and WebView render crash recovery.
- **`LocalBridgeServer.kt`:** lightweight local HTTP bridge bound strictly to `127.0.0.1:4401` for native status/notification/control actions. Protected by `Origin` checks and a per-install token (`~/.agy_bridge/bridge.token`, mode `0600`).
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** embedded Linux bootstrap extraction, foreground service, wake locks, and terminal sessions.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** serialized Hub launcher using a lock directory (`~/.agy_bridge/hub.lock`), `stdbuf -oL -eL`, `setsid`/`nohup`, log rotation (`agy.log` / `agy.log.prev`), `localhost` hosts repair, and `~/storage/shared` symlink setup.
- **`SplashWebViewController.kt`:** offline animated loading splash shown while booting or installing.
- **`ShizukuHelper.kt` & `RunCommandService.java`:** optional helper integrations inherited/adapted from Termux.

### Key Paths on Device
- App files root: `/data/data/com.agy.os/files`
- Linux prefix (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- User home (`$HOME`): `/data/data/com.agy.os/files/home`
- Official CLI binary (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- Hybrid `arm7` CLI binary & loader: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + 2-stage launcher at `~/.local/bin/agy`
- Bridge state & logs: `~/.agy_bridge/` (`agy.log`, `agy.log.prev`, `install.log`, `hub.url`, `hub.pid`, `bridge.token`)
- Local proxy dir: `~/.agy_proxy/` (`xray`, config, logs)
- Share inbox: `~/inbox` (fallback `Download/AntigravityInbox`)

### Local Ports
- **`127.0.0.1:4400` / `localhost:4400`:** `agy --hub --hub-port=4400` Web UI & API server.
- **`127.0.0.1:4401`:** `LocalBridgeServer` native bridge.
- **`127.0.0.1:10808` / `10809` (default when proxy enabled):** local Xray-core SOCKS5 / HTTP inbound.

### Why `targetSdkVersion=28`?
The app targets Android 9 (`targetSdkVersion=28`, `minSdkVersion=24`, `compileSdkVersion=36`) so executables stored in app-private storage (`$PREFIX/bin`, `~/.local/bin`) can be executed directly without Android 10+ W^X restrictions blocking native Termux binaries.

---

## APK Variants & Supported ABIs

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Recommended for modern 64-bit ARM phones.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — For `x86_64` Android emulators, ChromeOS, and Linux containers.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — **Experimental `arm7` hybrid** build for budget devices with a **64-bit CPU + 64-bit AArch64 kernel running a 32-bit Android ROM** (`zygote32` / `armv8l`).
- **`AntigravityStandalone-v<ver>-universal.apk`** — Combines all ABIs in one APK (larger download).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — Small (~5 MB) in-place updater without embedded Termux bootstrap; preserves your installed Linux environment and files.

---

## Fresh Installation

1. Download the matching APK from [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases).
2. Install and open Antigravity.
3. Grant optional permissions if prompted (Notifications, Battery Optimization exemption, All Files Access — downloads and shares also fall back to MediaStore / `~/inbox`).
4. Tap **Install Antigravity Automatically**.
   - On **`arm64-v8a` / `x86_64`**: downloads and runs Google's official `https://antigravity.google/cli/install.sh` with live progress `%` and transfer speed.
   - Note: Google's auto-updater does not publish `android_amd64.json`, so on `x86_64` emulators you can connect to an external/host `agy --hub` via **Remote / Custom Hub**.
5. Once installed, the app runs `start_hub.sh`, polls `http://127.0.0.1:4400/` and parses the `#t=<token>` URL from `agy.log`, then opens the Web UI automatically.

---

## Experimental `arm7` Hybrid Mode (64-bit Kernel / 32-bit ROM)

Many budget phones (e.g., Samsung Galaxy A03/A04/A12/A13, select Helio G35/G80/G85, Unisoc, Redmi/Realme/Moto E & G models on Android 11–14) ship a **64-bit CPU and 64-bit Linux kernel**, but run a **32-bit Android ROM (`armeabi-v7a`, no `/system/bin/linker64`)**.

### Compatibility Matrix
- **Supported:** 64-bit AArch64 kernel + 32-bit ROM (`armv8l`) + **ARMv8.1+ LSE atomics**.
  - Verified running `CLI 1.6.2 / Server 2.42.0` on real **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14)**.
- **Not supported:** true 32-bit CPUs (`armv7l`), 64-bit CPUs running a **32-bit kernel**, or CPUs lacking LSE atomics (`SIGILL`).

### How Hybrid Mode Works
1. Before installing, `AntigravityEngine.isAarch64KernelCapable()` executes a **132-byte static AArch64 `exit(42)` ELF probe**. If it does not return `42`, installation stops cleanly with an explanation.
2. Requires **>= 600 MB free internal storage** during install.
3. Downloads official **Termux `glibc 2.44` (`aarch64`)** from `packages-cf.termux.dev` (SHA-256 verified), unpacks to `$PREFIX/glibc`, removes unneeded `include`/`share/i18n`/`share/locale` files, patches `com.termux` → `com.agy.os` in-place, and writes `etc/hosts`, `etc/nsswitch.conf`, `etc/host.conf`, and `etc/resolv.conf`.
4. Downloads `agy.va39` from `wallentx/antigravity-cli-termux` into `$PREFIX/bin/agy.va39` (with `.bak` rollback and `--version` verification; exit `132` reports missing LSE atomics).
5. Writes a **2-stage clean-exec launcher** at `~/.local/bin/agy` (symlinked at `$PREFIX/bin/agy`) that unsets `LD_PRELOAD` and `LD_LIBRARY_PATH`, re-execs `$PREFIX/bin/sh` to evict 32-bit `libtermux-exec.so` from memory, sets `GODEBUG=netdns=cgo` and `SSL_CERT_FILE`, and execs `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39`.
6. Sets `AGY_CLI_DISABLE_AUTO_UPDATE=1` so `agy` never overwrites the 2-stage launcher.
7. Current limitation: built-in Xray-core proxy is not yet available on `armeabi-v7a` because XTLS does not publish an `android-arm32` binary.

---

## Migrating From Stock Termux

In your existing stock Termux app:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Then open Antigravity and choose **Import Backup / Port Termux (.tar.zst)**. Internal paths are remapped from `com.termux` to `com.agy.os` during restore.
