# 04 — Accounts, Backup & Updates

[← V2Ray Proxy & Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki Home](README.md) | [Next: Languages, Security & Diagnostics →](05-Languages-Security-and-Diagnostics.md)

## Multi-Account Switching & Quota Failover

Implemented in **`AntigravityAccountManager.kt`** and **`AccountAddition.kt`**.

- **Encrypted Credential Snapshots:** stores signed-in Google account credential snapshots encrypted at rest using **`ResilientCredentialCipher`** backed by **Android Keystore** (with a cross-instance fallback key lock so updates/restores never corrupt saved profiles).
- **Fast Switching:** switch active accounts right from Control Center; the app restarts/reloads the Hub with the selected account's credentials cleanly.
- **Automatic Quota Failover:** detects quota exhaustion and can rotate to another saved account.
- **Update/Restore Reconciliation:** `reconcileAccountsAfterUpdateOrRestore()` keeps disk state and saved account snapshots consistent across app upgrades and backup restores.

---

## Offline Backup & Restore (`BackupRestoreEngine.kt`)

Bundled with native cross-compiled **`zstd 1.5.7`** (`libzstd_cli.so`) — works completely offline with zero extra installs.

### Backup Modes
- **Full Backup:** archives both `./usr` and `./home` (your entire Linux environment, packages, CLI, settings, projects).
- **Selective Backup:** pick specific parts (e.g., workspace/home, credentials, dotfiles) for smaller, faster archives.
- **Clean Output Filenames:** exports `.tar.zst` archives directly to Android Downloads via MediaStore (no `export_` prefix clutter).
- **Integrity Verification:** verifies archives with `zstd -t` and updates the inline **Last backup** timestamp immediately in Control Center.

### Restore & Termux Porting Safety
- Stops running **Hub** and **Xray-core** processes automatically before restoring.
- Uses atomic staging/swap and repairs executable permissions (`chmod 0755`) on `~/.local/bin/agy`, `$PREFIX/bin/*`, `~/.agy_proxy/xray`, and hybrid `arm7` files (`$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`).
- Automatically remaps `com.termux` → `com.agy.os` paths when importing a backup created in stock Termux.
- Excludes transient runtime files like `~/.agy_bridge/hub.url` so stale tokens never confuse the next boot.

---

## In-App Updater (`InAppUpdater.kt`)

- **Pinned Release Source:** only accepts HTTPS downloads from `https://github.com/MasterPieceZez/antigravity-android/releases/download/` (and verified GitHub release CDN redirect hosts).
- **Mandatory Checksum Verification:** downloads `SHA256SUMS.txt` first, verifies the target APK entry exists, streams the APK with live `%`/MB/speed progress, and validates SHA-256 before launching Android's package installer.
- **Smart Asset Selection:** prefers lightweight **`universal-lite.apk`** (~5 MB, keeps your Linux environment intact) when available; otherwise picks your matching ABI standalone APK (`arm64-v8a`, `x86_64`, `armeabi-v7a`, or `universal`).
- **Opt-In Beta Channel:** toggle in Control Center to receive pre-release builds (e.g., `v1.3.3-beta1`). Off by default — stable users only see stable releases.
- **ETag Caching:** uses HTTP `ETag` caching when checking releases and announcements (`announcement.json`).

---

## Experimental Region Eligibility Bypass

- Optional toggle inside Control Center gated behind an explicit disclaimer dialog.
- Uses the native **`libagy_patch.so`** (`tools/agy_patch.c`) / same-length binary patch (`ineligible` ↔ `inexigible`) on detected CLI targets (`~/.local/bin/agy`, `language_server*`, and hybrid `$PREFIX/bin/agy.va39`).
- Re-applied automatically after CLI install when enabled; reversible by toggling off.
