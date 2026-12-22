# 04 — 账号、备份与更新（完整参考）

[← V2Ray 代理与远程 Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki 首页](README.md) | [下一章：多语言、安全与诊断 →](05-Languages-Security-and-Diagnostics.md)

![备份与更新面板](../assets/zh-CN/05-backup-updates.webp)

## 1. 多账号切换与配额故障转移（`AntigravityAccountManager.kt`、`AccountAddition.kt`）

### 快照存储与凭据发现
- **根目录：** `~/.agy_bridge/accounts/`（目录权限 `0700`，文件通过 `.tmp`→rename 原子写入，权限 `0600`）。
- **账号 ID：** `SHA-256(lowercase(trimmed(email)))` 的前 12 字节（24 个小写十六进制字符）。
- **5 个标准凭据文件：**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **额外令牌发现：** 递归扫描 `~/.gemini` 与 `~/.config/antigravity`（`maxDepth=2`，文件大小 `16..65536` 字节），跳过 `conversations/brain/skills/tmp/cache/logs/plugins/extensions` 与配置文件，匹配 `"refresh_token"`、`"access_token"`、`"id_token"` 或 `"id_token_email"`。
- **邮箱解析顺序：** 主令牌 → jetski 令牌 → `oauth_creds.json` → `google_accounts.json`（`active`）→ 额外令牌 → `credential-user-scope` → 与已保存快照进行 refresh-token 比对 → `GET https://www.googleapis.com/oauth2/v2/userinfo`（非主线程，3s 超时，带缓存）。
- **添加账号流程（`AccountAddition.kt`）：** 停止 Hub → 备份当前账号并删除当前令牌文件 → 每 `350ms` 轮询 `getActiveEmail()` 最多 `180s` → 捕获新账号；若失败或取消，通过 `NonCancellable` 回滚干净恢复旧账号。
- **安全保证：** `restoreSavedAccount()` 在删除/覆盖任何在线文件前，会先将快照中的**所有**文件解密至内存。`removeAccount()` 拒绝删除当前活动账号。

### `ResilientCredentialCipher`（Android Keystore + 回退密钥）
- **主加密（`AndroidKeystoreCredentialCipher`）：** 别名 `agy_account_snapshot_v1`，AES-256-GCM（128 位标签），文件头 `AGYENC1\0 || ivLen || iv || ct`。兼容读取旧版未加密明文文件。
- **回退加密（`ResilientCredentialCipher`）：** 若主加密失败，重置 Keystore 别名并重试一次；若第二次仍失败，则使用保存在 `<noBackupFilesDir>/agy_account_fallback.key`（`0600`）中的随机 32 字节 AES 密钥加密，文件头 `AGYENC2\0 || ivLen(12) || iv || ct`。
- **并发锁：** 进程内 `synchronized(FALLBACK_KEY_LOCK)` 保护跨 manager 实例的回退密钥创建；每个实例的 `lock` 串行化账号操作。

### 配额耗尽故障转移
- **偏好设置：** `auto_switch_quota_exhausted`（默认 `true`）。
- **冷却时间：** **`30 min`**（`DEFAULT_QUOTA_COOLDOWN_MS`）；最小触发间隔 **`15s`**。
- **检测机制：** `agent_bridge.js` 监听失败的 `fetch`/`XHR` 响应（`15s` JS 节流），匹配 `resource_exhausted`、`quota exhausted/exceeded`、`usage limit reached`、`rate limit exceeded`、`model quota`、`capacity exhausted`，或 `429` + quota/rate/limit/too many requests。
- **选择策略：** 将当前账号设为 `cooldownUntil = now + 30m`，选择冷却期外的非当前账号，排序依据为最早 `quotaExhaustedAt` 优先，其次最新 `lastUsedAt`。若所有账号都在冷却中则返回 `null`（避免反复抖动）。
- **一致性校准（`reconcileAccountsAfterUpdateOrRestore`）：** 若不存在任何令牌则删除孤立的 scope/account 文件；否则重新加密当前账号并清理损坏/空置的非活动快照。

---

## 2. 离线备份与恢复（`BackupRestoreEngine.kt`、`tools/agy_patch.c`）

使用内置原生 **`zstd 1.5.7`**（`libzstd_cli.so`）+ Termux GNU `tar`，100% 离线工作。

### 全部 3 种 `BackupMode`
- **`FULL`（`slug: "full"`）：** 归档 `./usr` 与 `./home`。仅当 `backup_include_accounts == true` 时导出账号。
- **`PACKAGES_ONLY`（`slug: "packages"`）：** 归档 `./usr`、`./home/.local` 与 `./home/.agents`。**绝不**导出账号。
- **`CONFIG_PROJECTS`（`slug: "workspace"`）：** 归档 `./home`，排除 `./home/.local`、`./home/.agents`、`./home/.agy_bridge` 以及 `**/node_modules`、`**/.venv`、`**/build`、`**/.gradle`。勾选后可导出账号。

**通用排除项（所有模式）：** `usr/var/cache/*`、`usr/tmp/*`、`home/.cargo`、`home/.cache`、`home/.npm`、`home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`、`home/.agy_proxy/{config.json,xray.log,xray.pid}`、`home/storage`，以及未开启 `includeAccounts == true` 时的当前令牌文件。

### 命令、校验与空间检查
- **备份管道：** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>`（允许 `tar` 退出码 `1` 警告）。完成后执行 **`zstd -t <archive>`** 校验。
- **可用空间检查：** 备份要求 `max(raw / 3, 128 MB)`；恢复要求 `max(archive * 2, 128 MB)`。
- **恢复前 TOCTOU 校验：** 流式执行 `zstd -dc | libagy_patch.so --check-tar` 并同步计算 SHA-256；解压期间再次计算哈希，若不一致则中止并抛出 `SecurityException("Archive changed during restore (TOCTOU detected)")`。
- **文件名与 MediaStore：** 默认 `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst`（无 `export_` 前缀）。保存顺序：公共 `Download/` → Android 10+ `MediaStore.Downloads`（`IS_PENDING=1→0`，省略 `application/octet-stream` 避免被追加 `.bin`）→ 应用外部 `Downloads/`。复合后缀 `.tar.zst` 去重（` (1)`、` (2)`...）。
- **提醒机制：** `BACKUP_REMINDER_INTERVAL_MS = 7 days`（`24h` 冷却），`auto_backup_before_reinstall`（默认 `false`）。

### 原子恢复、崩溃恢复与 `chmod` 修复
1. 停止正在运行的 **Xray-core** 与 **Hub**。
2. 通过 `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions` 解压至 `<FILES_DIR>/restore-staging`。
3. 在 `swapStagedDirs()` 期间禁用取消（`inAtomicSwap = true`）：将在线目标目录重命名为 `.restore-bak`，移入暂存目录，删除 `.restore-bak`（发生错误时自动回滚）。
4. **启动崩溃恢复（`recoverInterruptedRestoreIfNeeded`）：** 使用不跟随符号链接的安全删除（`Os.lstat` + `Os.remove`）修复或清理中断残留的 `*.restore-bak` 与 `restore-staging`。
5. **`fixPostRestorePermissions()`：** 对 `~/.local/bin/agy`、`$PREFIX/bin/agy.va39`、`$PREFIX/glibc/lib/ld-linux-aarch64.so.1`、`~/.agy_proxy/xray` 与 `$PREFIX/bin/*` 执行 `chmod 0755`。重新部署桥接资产、导入便携账号/代理配置（在 `finally` 中删除临时目录）、校准账号并重启 `FileObserver`。

### Termux 迁移与 `libagy_patch.so` 安全校验
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
- **`--tar`：** 在 tar 头字段（`name`、`linkname`、ustar `prefix`、GNU `L` 长文件名、PAX `x` 元数据）以及非二进制/非用户内容载荷中将 `com.termux` 改写为 `com.agy.os`（均为 10 字节；按扩展名与魔数跳过 `home/<non-dot>*` 及压缩/二进制格式）。
- **`--check-tar`：** 拦截控制字符、反斜杠、绝对路径、`..` 路径穿越、全局 PAX `g` 路径覆盖、穿越符号链接写入、不安全硬链接，以及指向 `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}` 之外的绝对符号链接。

---

## 3. 应用内更新器（`InAppUpdater.kt`）

- **严格 URL 白名单：** 初始 URL 必须匹配 `https://github.com/MasterPieceZez/antigravity-android/releases/download/...`（禁止 `..` 与 `\`）。重定向（最多 `5` 次）仅允许 `objects.githubusercontent.com`、`release-assets.githubusercontent.com`、`github-releases.githubusercontent.com`。
- **强制 `SHA256SUMS.txt` 校验：** 在下载 APK **之前**拉取校验清单（`^([0-9a-fA-F]{64})\s+\*?(.+)$`）。流式写入 `<cacheDir>/updates/<name>.part` 并实时更新 SHA-256；校验不匹配会删除 `.part`、记录非致命 `"updater"` 错误报告并抛出 `SecurityException`。
- **资产优先级：** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` standalone → `universal` standalone。
- **启动节流与 ETag 缓存：** 每 **`6 hours`** 检查一次，使用 `If-None-Match`（`release_etag` / `release_beta_etag` / `announcement_etag`）。Beta 渠道（`beta_update_channel`，默认 `false`）查询 `/releases?per_page=10`。热修复版本（Hotfix）会忽略 `dismissed_update_tag`。
- **安装 Intent：** 使用 `FileProvider`（`${APPLICATION_ID}.fileprovider`）发起 `ACTION_VIEW`。

---

## 4. 实验性地区资格绕过

- 开关 `region_eligibility_bypass`（默认 `false`），开启前受明确免责声明对话框保护。
- 使用 `replaceSameLengthInFile()`（`1 MB` 分块重叠窗口）在 `~/.local/bin/agy`、`$PREFIX/bin/agy.va39` 及 `language_server*`（`> 4096 bytes`，非符号链接，`.local`/`.antigravity` 下最深 5 层）中将 `"ineligible"` ↔ `"inexigible"` 互换。通过原子临时文件写入并保留 `st_mode`；每次安装 CLI 后自动重新应用；关闭开关时可逆还原。
