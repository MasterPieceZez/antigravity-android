# 04 — Accounts, Backup & Updates (Complete Reference)

[← V2Ray Proxy & Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki Home](README.md) | [Next: Languages, Security & Diagnostics →](05-Languages-Security-and-Diagnostics.md)

![Backup & Updates Panel](../assets/en/05-backup-updates.webp)

## 1. Multi-Account Switching & Quota Failover (`AntigravityAccountManager.kt`, `AccountAddition.kt`)

### Snapshot Storage & Credential Discovery
- **Root:** `~/.agy_bridge/accounts/` (dir mode `0700`, files atomic `.tmp`→rename mode `0600`).
- **Account ID:** first 12 bytes (24 lowercase hex chars) of `SHA-256(lowercase(trimmed(email)))`.
- **5 standard credential files:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **Extra token discovery:** recursively scans `~/.gemini` & `~/.config/antigravity` (`maxDepth=2`, size `16..65536` bytes), skipping `conversations/brain/skills/tmp/cache/logs/plugins/extensions` and config files, matching `"refresh_token"`, `"access_token"`, `"id_token"`, or `"id_token_email"`.
- **Email resolution order:** primary token → jetski token → `oauth_creds.json` → `google_accounts.json` (`active`) → extra tokens → `credential-user-scope` → refresh-token match against saved snapshots → `GET https://www.googleapis.com/oauth2/v2/userinfo` (off main thread, 3s timeout, cached).
- **Add-account flow (`AccountAddition.kt`):** stops Hub → backs up active account & deletes active token files → polls `getActiveEmail()` every `350ms` up to `180s` → captures new account; on failure/cancel, `NonCancellable` rollback restores previous account cleanly.
- **Safety:** `restoreSavedAccount()` decrypts **all** snapshot files into memory before deleting/overwriting any live file. `removeAccount()` refuses to delete the active account.

### `ResilientCredentialCipher` (Android Keystore + Fallback)
- **Primary (`AndroidKeystoreCredentialCipher`):** alias `agy_account_snapshot_v1`, AES-256-GCM (128-bit tag), header `AGYENC1\0 || ivLen || iv || ct`. Legacy plaintext passthrough for old unencrypted files.
- **Fallback (`ResilientCredentialCipher`):** if primary encrypt fails, resets the Keystore alias and retries once; on second failure, encrypts with a random 32-byte AES key stored at `<noBackupFilesDir>/agy_account_fallback.key` (`0600`), header `AGYENC2\0 || ivLen(12) || iv || ct`.
- **Locking:** in-process `synchronized(FALLBACK_KEY_LOCK)` guards fallback key creation across manager instances; per-instance `lock` serializes account operations.

### Quota-Exhaustion Failover
- **Pref:** `auto_switch_quota_exhausted` (default `true`).
- **Cooldown:** **`30 min`** (`DEFAULT_QUOTA_COOLDOWN_MS`); min trigger interval **`15s`**.
- **Detection:** `agent_bridge.js` watches failed `fetch`/`XHR` responses (`15s` JS throttle) for `resource_exhausted`, `quota exhausted/exceeded`, `usage limit reached`, `rate limit exceeded`, `model quota`, `capacity exhausted`, or `429` + quota/rate/limit/too many requests.
- **Selection:** sets `cooldownUntil = now + 30m`, chooses non-active account outside cooldown ordered by oldest `quotaExhaustedAt` then newest `lastUsedAt`. Returns `null` (no thrashing) if all accounts are in cooldown.
- **Reconcile (`reconcileAccountsAfterUpdateOrRestore`):** deletes orphaned scope/account files if no tokens exist; otherwise re-encrypts active account and prunes corrupt/empty inactive snapshots.

---

## 2. Offline Backup & Restore (`BackupRestoreEngine.kt`, `tools/agy_patch.c`)

Uses bundled native **`zstd 1.5.7`** (`libzstd_cli.so`) + Termux GNU `tar`. Works 100% offline.

### All 3 `BackupMode` Values
- **`FULL` (`slug: "full"`):** archives `./usr` and `./home`. Exports accounts only if `backup_include_accounts == true`.
- **`PACKAGES_ONLY` (`slug: "packages"`):** archives `./usr`, `./home/.local`, and `./home/.agents`. **Never** exports accounts.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** archives `./home` excluding `./home/.local`, `./home/.agents`, `./home/.agy_bridge`, and `**/node_modules`, `**/.venv`, `**/build`, `**/.gradle`. Exports accounts if opted in.

**Common exclusions (all modes):** `usr/var/cache/*`, `usr/tmp/*`, `home/.cargo`, `home/.cache`, `home/.npm`, `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`, `home/.agy_proxy/{config.json,xray.log,xray.pid}`, `home/storage`, and active token files unless `includeAccounts == true`.

### Commands, Verification & Space Checks
- **Backup pipeline:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (allows `tar` exit `1` warning). Followed by **`zstd -t <archive>`** verification.
- **Free space checks:** backup requires `max(raw / 3, 128 MB)`; restore requires `max(archive * 2, 128 MB)`.
- **Pre-restore TOCTOU check:** streams `zstd -dc | libagy_patch.so --check-tar` while computing SHA-256; re-hashes during extraction and aborts with `SecurityException("Archive changed during restore (TOCTOU detected)")` on mismatch.
- **Filename & MediaStore:** defaults to `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (no `export_` prefix). Saves to public `Download/` → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`, omits `application/octet-stream` so `.bin` isn't appended) → app-external `Downloads/`. Compound `.tar.zst` dedup (` (1)`, ` (2)`...).
- **Reminders:** `BACKUP_REMINDER_INTERVAL_MS = 7 days` (`24h` cooldown), `auto_backup_before_reinstall` (default `false`).

### Atomic Restore, Crash Recovery & `chmod` Repair
1. Stops running **Xray-core** and **Hub**.
2. Extracts into `<FILES_DIR>/restore-staging` via `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions`.
3. Disables cancel during `swapStagedDirs()` (`inAtomicSwap = true`): renames live targets to `.restore-bak`, moves staged dirs in, deletes `.restore-bak` (rolls back automatically on error).
4. **Startup crash recovery (`recoverInterruptedRestoreIfNeeded`):** repairs or cleans interrupted `*.restore-bak` & `restore-staging` using symlink-safe non-following delete (`Os.lstat` + `Os.remove`).
5. **`fixPostRestorePermissions()`:** `chmod 0755` on `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, `~/.agy_proxy/xray`, and `$PREFIX/bin/*`. Re-provisions bridge assets, imports portable accounts/proxy profiles (deletes temp dir in `finally`), reconciles accounts, and restarts `FileObserver`.

### Termux Porting & `libagy_patch.so` Safety
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
- **`--tar`:** rewrites `com.termux`→`com.agy.os` (both 10 bytes) across tar headers (`name`, `linkname`, ustar `prefix`, GNU `L` longname, PAX `x` metadata) and non-binary/non-user payloads (skips `home/<non-dot>*` and compressed/binary formats by extension & magic bytes).
- **`--check-tar`:** blocks control chars, backslashes, absolute paths, `..` traversal, global PAX `g` path overrides, writes through symlinks, unsafe hardlinks, and absolute symlinks outside `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}`.

---

## 3. In-App Updater (`InAppUpdater.kt`)

- **Strict URL allowlist:** initial URL must be `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` (no `..` or `\`). Redirects (max `5`) allow `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`.
- **Mandatory `SHA256SUMS.txt`:** fetched **before** downloading APK (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). Streams to `<cacheDir>/updates/<name>.part` updating SHA-256 live; mismatch deletes `.part`, records non-fatal `"updater"` bug report, and throws `SecurityException`.
- **Asset priority:** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` standalone → `universal` standalone.
- **Launch throttle & ETag caching:** checks every **`6 hours`** using `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`). Beta channel (`beta_update_channel`, default `false`) queries `/releases?per_page=10`. Hotfix releases bypass `dismissed_update_tag`.
- **Install intent:** `ACTION_VIEW` with `FileProvider` (`${APPLICATION_ID}.fileprovider`).

---

## 4. Experimental Region Eligibility Bypass

- Toggle `region_eligibility_bypass` (default `false`), gated behind an explicit disclaimer dialog.
- Uses `replaceSameLengthInFile()` (`1 MB` chunk overlap) to swap `"ineligible"` ↔ `"inexigible"` on `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, and `language_server*` (`> 4096 bytes`, non-symlink, up to depth 5 under `.local`/`.antigravity`). Atomic temp file write preserving `st_mode`; automatically re-applied after CLI installs; reversible when toggled off.
