# 04 — 账号、备份与更新

[← V2Ray 代理与远程 Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki 首页](README.md) | [下一章：多语言、安全与诊断 →](05-Languages-Security-and-Diagnostics.md)

## 多账号切换与配额故障转移

相关实现位于 **`AntigravityAccountManager.kt`** 与 **`AccountAddition.kt`**。

- **加密凭证快照：** 使用基于 **Android Keystore** 的 **`ResilientCredentialCipher`** 对已登录的 Google 账号凭证快照进行静态加密存储（带有跨实例回退密钥锁，确保升级或恢复备份时不会损坏已保存的配置）。
- **快速切换：** 直接在控制中心切换当前账号；应用会使用所选账号的凭证干净地重启/重载 Hub。
- **自动配额故障转移：** 检测到配额耗尽时，可自动切换至另一个已保存的账号。
- **升级/恢复一致性校验：** `reconcileAccountsAfterUpdateOrRestore()` 会在应用升级与备份恢复后保持磁盘状态与已保存账号快照的一致性。

---

## 离线备份与恢复（`BackupRestoreEngine.kt`）

内置交叉编译的原生 **`zstd 1.5.7`**（`libzstd_cli.so`），无需额外安装任何工具即可完全离线运行。

### 备份模式
- **完整备份：** 同时打包 `./usr` 与 `./home`（包含整个 Linux 环境、软件包、CLI、设置与项目文件）。
- **选择性备份：** 仅勾选指定部分（如工作区/主目录、凭证、dotfiles），生成体积更小、速度更快的备份包。
- **整洁的输出文件名：** 通过 MediaStore 将 `.tar.zst` 归档直接导出至 Android 下载目录（不添加多余的 `export_` 前缀）。
- **完整性校验：** 使用 `zstd -t` 验证归档完整性，并在控制中心即时更新内联的 **Last backup**（上次备份）时间戳。

### 恢复与 Termux 迁移安全机制
- 恢复前会自动停止正在运行的 **Hub** 与 **Xray-core** 进程。
- 采用原子暂存/替换策略，并自动修复 `~/.local/bin/agy`、`$PREFIX/bin/*`、`~/.agy_proxy/xray` 以及混合模式 `arm7` 文件（`$PREFIX/bin/agy.va39`、`$PREFIX/glibc/lib/ld-linux-aarch64.so.1`）的可执行权限（`chmod 0755`）。
- 导入来自原版 Termux 的备份时，自动将路径从 `com.termux` 重映射为 `com.agy.os`。
- 自动排除诸如 `~/.agy_bridge/hub.url` 之类的临时运行时文件，避免过期令牌干扰下次启动。

---

## 应用内更新（`InAppUpdater.kt`）

- **固定发布源：** 仅接受来自 `https://github.com/MasterPieceZez/antigravity-android/releases/download/`（及受信任的 GitHub Release CDN 重定向域名）的 HTTPS 下载。
- **强制校验和验证：** 先下载 `SHA256SUMS.txt` 并确认存在目标 APK 条目，在流式下载 APK 时实时显示百分比/MB/速度进度，并在唤起 Android 安装器前完成 SHA-256 校验。
- **智能资源选择：** 优先选择轻量级 **`universal-lite.apk`**（约 5 MB，保留现有 Linux 环境）；若不可用，则选择与设备 ABI 对应的独立 APK（`arm64-v8a`、`x86_64`、`armeabi-v7a` 或 `universal`）。
- **可选 Beta 渠道：** 可在控制中心开启以接收预发布版本（如 `v1.3.3-beta1`）。默认关闭，稳定版用户仅会收到正式版更新。
- **ETag 缓存：** 检查版本更新与公告（`announcement.json`）时启用 HTTP `ETag` 缓存。

---

## 实验性地区资格绕过

- 控制中心内提供的可选开关，受明确的免责声明弹窗保护。
- 使用原生 **`libagy_patch.so`**（`tools/agy_patch.c`）对检测到的 CLI 目标（`~/.local/bin/agy`、`language_server*` 以及混合模式 `$PREFIX/bin/agy.va39`）执行等长二进制补丁（`ineligible` ↔ `inexigible`）。
- 开启该开关后，CLI 安装完成会自动重新应用补丁；关闭开关即可还原。
