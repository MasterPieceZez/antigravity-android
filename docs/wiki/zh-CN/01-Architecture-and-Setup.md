# 01 — 架构与安装

[← Wiki 首页](README.md) | [下一章：界面、控制中心与终端 →](02-UI-Control-Center-and-Terminal.md)

## 整体架构

Antigravity for Android 将完整的 Termux 兼容 Linux 环境打包进单个 APK，并使用独立的 Android 应用 ID（`com.agy.os`），因此可以与原版 Termux（`com.termux`）并存安装、互不干扰。

### 核心组件
- **`AntigravityMainActivity.kt`：** 主全屏宿主 Activity，负责管理 Hub WebView、启动页、新手引导、终端浮层、悬浮胶囊、应用锁遮罩及生命周期事件。
- **`AntigravityEngine.kt`：** 管理路径（`FILES_DIR`、`PREFIX_DIR`、`HOME_DIR`、`BRIDGE_DIR`）、bootstrap 就绪状态、CLI 自动安装、Hub 启动/重启/轮询、诊断信息、GitHub 版本检查及公开公告。
- **`AntigravityHubViewModel.kt`：** 跟踪界面阶段（`Initializing`、`SetupPermissions`、`Onboarding`、`Booting`、`Running`、`Error`）以及 WebView 渲染进程崩溃恢复。
- **`LocalBridgeServer.kt`：** 严格绑定至 `127.0.0.1:4401` 的轻量级本地 HTTP 桥接服务，用于提供原生状态、通知与控制操作。受 `Origin` 校验及每次安装生成的令牌（`~/.agy_bridge/bridge.token`，权限 `0600`）保护。
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`：** 内置 Linux bootstrap 解压、前台服务、唤醒锁与终端会话管理。
- **`start_hub.sh`（`app/src/main/assets/agy_bridge/`）：** 串行化 Hub 启动脚本，使用锁目录（`~/.agy_bridge/hub.lock`）、`stdbuf -oL -eL`、`setsid`/`nohup`、日志轮转（`agy.log` / `agy.log.prev`）、`localhost` hosts 修复以及 `~/storage/shared` 软链接创建。
- **`SplashWebViewController.kt`：** 启动或安装期间显示的离线动画加载页面。
- **`ShizukuHelper.kt` & `RunCommandService.java`：** 继承或适配自 Termux 的可选辅助集成。

### 设备上的关键路径
- 应用文件根目录：`/data/data/com.agy.os/files`
- Linux prefix（`$PREFIX`）：`/data/data/com.agy.os/files/usr`
- 用户主目录（`$HOME`）：`/data/data/com.agy.os/files/home`
- 官方 CLI 二进制文件（`arm64-v8a` / `x86_64`）：`~/.local/bin/agy`
- 混合模式 `arm7` CLI 与加载器：`$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + 位于 `~/.local/bin/agy` 的两阶段启动器
- 桥接状态与日志：`~/.agy_bridge/`（`agy.log`、`agy.log.prev`、`install.log`、`hub.url`、`hub.pid`、`bridge.token`）
- 本地代理目录：`~/.agy_proxy/`（`xray`、配置文件、日志）
- 分享收件箱：`~/inbox`（回退路径为 `Download/AntigravityInbox`）

### 本地端口
- **`127.0.0.1:4400` / `localhost:4400`：** `agy --hub --hub-port=4400` Web 界面与 API 服务。
- **`127.0.0.1:4401`：** `LocalBridgeServer` 原生桥接服务。
- **`127.0.0.1:10808` / `10809`（启用代理时的默认值）：** 本地 Xray-core SOCKS5 / HTTP 入站端口。

### 为何使用 `targetSdkVersion=28`？
本应用以 Android 9 作为目标版本（`targetSdkVersion=28`、`minSdkVersion=24`、`compileSdkVersion=36`），这样存放在应用私有目录（`$PREFIX/bin`、`~/.local/bin`）下的可执行文件可以直接运行，避免受 Android 10+ W^X 限制导致原生 Termux 二进制文件无法执行。

---

## APK 变体与支持的 ABI

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — 推荐用于现代 64 位 ARM 手机。
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — 适用于 `x86_64` Android 模拟器、ChromeOS 与 Linux 容器。
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — **实验性 `arm7` 混合模式**构建，面向搭载 **64 位 CPU + 64 位 AArch64 内核但运行 32 位 Android ROM**（`zygote32` / `armv8l`）的入门级设备。
- **`AntigravityStandalone-v<ver>-universal.apk`** — 将全部 ABI 打包进单个 APK（下载体积较大）。
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — 体积较小（约 5 MB）的覆盖更新包，不包含内置 Termux bootstrap，可保留已安装的 Linux 环境和文件。

---

## 全新安装

1. 从 [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases) 下载对应架构的 APK。
2. 安装并打开 Antigravity。
3. 按提示授予可选权限（通知、电池优化白名单、所有文件访问权限——下载与分享也支持回退到 MediaStore / `~/inbox`）。
4. 点击 **Install Antigravity Automatically**（自动安装 Antigravity）。
   - 在 **`arm64-v8a` / `x86_64`** 设备上：会下载并执行 Google 官方脚本 `https://antigravity.google/cli/install.sh`，实时显示百分比进度与传输速度。
   - 注意：Google 自动更新源尚未发布 `android_amd64.json`，因此在 `x86_64` 模拟器上可通过 **Remote / Custom Hub**（远程/自定义 Hub）连接外部或宿主机上的 `agy --hub`。
5. 安装完成后，应用会自动运行 `start_hub.sh`，轮询 `http://127.0.0.1:4400/` 并从 `agy.log` 解析 `#t=<token>` 链接，随后自动打开 Web 界面。

---

## 实验性 `arm7` 混合模式（64 位内核 / 32 位 ROM）

不少入门级手机（如 Samsung Galaxy A03/A04/A12/A13、部分 Helio G35/G80/G85、Unisoc、Android 11–14 上的 Redmi/Realme/Moto E 与 G 系列）虽然配备了 **64 位 CPU 和 64 位 Linux 内核**，但运行的是 **32 位 Android ROM（`armeabi-v7a`，缺少 `/system/bin/linker64`）**。

### 兼容性矩阵
- **支持：** 64 位 AArch64 内核 + 32 位 ROM（`armv8l`）+ **ARMv8.1+ LSE 原子指令集**。
  - 已在真实 **Samsung Galaxy A13（`SM-A137F`，MediaTek Helio G80，Android 14）** 上验证运行 `CLI 1.6.2 / Server 2.42.0`。
- **不支持：** 纯 32 位 CPU（`armv7l`）、运行 **32 位内核**的 64 位 CPU，或缺乏 LSE 原子指令集的 CPU（会触发 `SIGILL`）。

### 混合模式工作原理
1. 安装前，`AntigravityEngine.isAarch64KernelCapable()` 会执行一个 **132 字节的静态 AArch64 `exit(42)` ELF 探测程序**。若返回值不是 `42`，安装会明确提示原因并安全中止。
2. 安装过程中要求**至少 600 MB 可用内部存储空间**。
3. 从 `packages-cf.termux.dev` 下载官方 **Termux `glibc 2.44`（`aarch64`）**（经 SHA-256 校验），解压到 `$PREFIX/glibc`，清理不必要的 `include`/`share/i18n`/`share/locale` 文件，原地将 `com.termux` 替换为 `com.agy.os`，并写入 `etc/hosts`、`etc/nsswitch.conf`、`etc/host.conf` 与 `etc/resolv.conf`。
4. 从 `wallentx/antigravity-cli-termux` 下载 `agy.va39` 到 `$PREFIX/bin/agy.va39`（带 `.bak` 回滚与 `--version` 校验；退出码 `132` 表示缺少 LSE 原子指令集）。
5. 在 `~/.local/bin/agy` 写入**两阶段纯净执行启动器**（并软链接至 `$PREFIX/bin/agy`）：清除 `LD_PRELOAD` 和 `LD_LIBRARY_PATH`，重新 `exec $PREFIX/bin/sh` 以将 32 位 `libtermux-exec.so` 移出内存，设置 `GODEBUG=netdns=cgo` 与 `SSL_CERT_FILE`，最后执行 `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39`。
6. 设置 `AGY_CLI_DISABLE_AUTO_UPDATE=1`，防止 `agy` 覆盖该两阶段启动器。
7. 当前限制：由于 XTLS 尚未发布 `android-arm32` 二进制文件，内置 Xray-core 代理暂不支持 `armeabi-v7a`。

---

## 从原版 Termux 迁移

在原有的 Termux 应用中执行：
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
然后打开 Antigravity 并选择 **Import Backup / Port Termux (.tar.zst)**。恢复过程中，内部路径会自动从 `com.termux` 重映射为 `com.agy.os`。
