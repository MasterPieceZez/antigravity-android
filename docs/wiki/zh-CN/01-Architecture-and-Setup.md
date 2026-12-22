# 01 — 架构与安装（完整参考）

[← Wiki 首页](README.md) | [下一章：界面、控制中心与终端 →](02-UI-Control-Center-and-Terminal.md)

![Antigravity Hub 界面](../assets/zh-CN/01-hub.webp)

## 1. 核心标识、SDK 目标与构建配置

- **应用 ID / `sharedUserId`：** `com.agy.os`（可与原版 Termux `com.termux` 和平共存安装）
- **SDK 版本（`gradle.properties`）：** `minSdkVersion=24`（Android 7.0），**`targetSdkVersion=28`**（Android 9 —— 必须使用此目标版本，才能直接执行应用私有存储内的可执行文件而不受 Android 10+ W^X `linker` 限制），`compileSdkVersion=36`，`ndkVersion=29.0.14206865`
- **Gradle 设置：** `org.gradle.jvmargs=-Xmx3072M`，`parallel=true`，`caching=true`，`android.useAndroidX=true`，`markwonVersion=4.6.2`
- **ABI 过滤与分包（`app/build.gradle`）：** `arm64-v8a`、`x86_64`、`armeabi-v7a`，并启用 `universalApk true`（指定 `-PagyLiteUpdate=true` 时禁用分包）
- **原生打包：** `jniLibs.useLegacyPackaging = true`，`ndkBuild` 构建 `libtermux-bootstrap.so`（`termux-bootstrap-zip.S` 内嵌 `bootstrap-aarch64.zip`、`bootstrap-x86_64.zip` 或 `bootstrap-arm.zip`；lite 构建生成 1 字节占位桩）
- **内置原生 CLI 工具：**
  - `libzstd_cli.so` —— 交叉编译的 `zstd 1.5.7`（`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`，`-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`）
  - `libagy_patch.so` —— 由 `tools/agy_patch.c` 编译而成（`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`）
- **Release 构建：** `minifyEnabled true`，`shrinkResources true`，V1+V2+V3 签名（通过 `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD` 配置）

### 上游 Bootstrap 归档包（`bootstrap-2026.02.12-r1+apt.android-7`）
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. 设备端精确路径与端口

### 本地端口
- **`127.0.0.1:4400` / `localhost:4400`（`HUB_PORT`）：** `agy --hub --hub-port=4400` Web 界面与 API 服务
- **`127.0.0.1:4401`（`BRIDGE_PORT`）：** `LocalBridgeServer` 原生 HTTP 桥接服务
- **`127.0.0.1:20808`（`DEFAULT_SOCKS_PORT`）：** Xray-core SOCKS5 入站（`auth: "noauth"`，`udp: true`）
- **`127.0.0.1:20809`（`DEFAULT_HTTP_PORT`）：** Xray-core HTTP 入站

### 文件与目录（`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`）
- `$PREFIX`（`PREFIX_DIR`）：`$FILES_DIR/usr`
- `$HOME`（`HOME_DIR`）：`$FILES_DIR/home`
- `BRIDGE_DIR`：`$HOME/.agy_bridge`
- `AGY_BIN`：`$HOME/.local/bin/agy`（在 `arm64-v8a`/`x86_64` 上为官方二进制；在混合 `arm7` 上为两阶段启动器）
- `AGY_VA39_BIN`：`$PREFIX/bin/agy.va39`（混合 `arm7` 实际二进制；通过 `$PREFIX/bin/agy → $HOME/.local/bin/agy` 符号链接）
- `GLIBC_DIR`：`$PREFIX/glibc`（加载器 `GLIBC_LOADER`：`$PREFIX/glibc/lib/ld-linux-aarch64.so.1`，标记文件 `GLIBC_PATCH_MARKER`：`$PREFIX/glibc/.agy_patched_v244`）
- `BASH_BIN`：`$PREFIX/bin/bash`
- `$BRIDGE_DIR` 中的日志与运行时状态：`agy.log`（轮转为 `agy.log.prev`）、`install.log`、`hub.url`（`0600`）、`hub.pid`、`bridge.token`（`0600`，32 随机字节 = 64 个十六进制字符）、`pending_notify.json`、`pending_open_url`、`hub.lock/pid`
- 桥接脚本：`$BRIDGE_DIR/start_hub.sh`、`$BRIDGE_DIR/dpkg_wrap.sh`、`$BRIDGE_DIR/agy_patch`（指向 `libagy_patch.so` 的符号链接或副本，`0755`）、`$HOME/.local/bin/xdg-open`（`0755`）
- APT/dpkg 钩子：`$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`，`$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh`（原版保存于 `$PREFIX/bin/dpkg.real`）
- 默认 Hub 配置（`$HOME/.gemini/config/config.json`，`0600`，**仅**在全新安装时写入）：`permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`、`autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`、`browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`、`nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`、`enableTerminalSandbox=false`、`permissionGrantsV2Migrated=true`
- 账号目录：`$BRIDGE_DIR/accounts/`（`0700`）
- 代理目录：`$HOME/.agy_proxy/`（`xray`、`config.json`、`xray.log`、`xray.pid`、`version`、`geoip.dat`、`geosite.dat`）
- 存储符号链接：`$HOME/storage/shared` → `/storage/emulated/0`
- 分享收件箱：`$HOME/inbox`（或在拥有公共下载目录访问权限时为 `<Downloads>/AntigravityInbox`）
- `$PREFIX/tmp/` 下的临时安装目录：`agy_a64_probe_<pid>`、`agy_glibc_setup`、`agy_arm7_upd`、`agy_curl_wrap`、`agy_install.sh`、`agydpkg.XXXXXX`

---

## 3. 环境变量与内置桥接脚本

### `buildTermuxEnv()`
- `PREFIX`、`HOME`、`PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`、`TMPDIR="$PREFIX/tmp"`、`TERM="xterm-256color"`、`LANG="en_US.UTF-8"`、`AGY_ENABLE_HUB="1"`、`AGY_CLI_DISABLE_AUTO_UPDATE="1"`、`BROWSER="$HOME/.local/bin/xdg-open"`、`LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"`（若存在）
- 由 `startHubAndBridge()` 追加：`ANTIGRAVITY_CDE="true"`（开启 `expose_hub_lan` 时）、`AGY_FORCE_RESTART="1"`（强制重启时），以及启用 Hub 分流时的 Xray 代理环境变量。
- 由 `start_hub.sh` 追加：`RES_OPTIONS="attempts:2 timeout:2"`。
- 由安装器追加：`DEBIAN_FRONTEND=noninteractive`、`APT_LISTCHANGES_FRONTEND=none`。

### `app/src/main/assets/agy_bridge/`（3 个脚本）
1. **`start_hub.sh`：** 确保 `$PREFIX/etc/hosts` 中存在 `127.0.0.1 localhost` 与 `::1 localhost ip6-localhost`；创建 `~/storage/shared`；结束遗留的 `bridge_server.py`；获取原子 `mkdir` 锁 `$BRIDGE_DIR/hub.lock`（15 次重试 × `0.2s` = `3s`；若 PID 已死亡或空 PID 文件超过 `5s` 则视为过期锁）；忽略僵尸 PID（`/proc/$p/stat` 状态为 `Z`）；将 `agy.log` 轮转为 `agy.log.prev`；处理 `AGY_FORCE_RESTART=1`（先发 SIGTERM 等待 `1s`，再发 SIGKILL）；通过 `stdbuf -oL -eL` + `setsid`/`nohup` 启动 `agy --hub --hub-port=4400` 并写入 `hub.pid`。
2. **`xdg-open`：** 仅接受 `http://`/`https://` URL，原子写入 `$BRIDGE_DIR/pending_open_url`（由 `FileObserver` 与 `pollForHubUrl` 监听以完成 OAuth/外部浏览器交接），并向 `agy.log` 记录 `[xdg-open] <url>`。
3. **`dpkg_wrap.sh`：** 替换 `$PREFIX/bin/dpkg`（真实二进制位于 `dpkg.real`）。对于非 `.deb` 调用直接透传。对于 `.deb` 文件或包含 `.deb` 的目录，解包每个包，使用 `agy_patch --file` 修补 `DEBIAN/*`、使用 `agy_patch --tar` 修补文件系统 tar 流（将 `com.termux`→`com.agy.os`），重新计算 `DEBIAN/md5sums`，将维护脚本 chmod 为 `0755`，使用 `dpkg-deb -Znone` 重新打包，执行 `dpkg.real`，最后调用 `repair_wrapper_link` 防止 `apt upgrade dpkg` 覆盖掉包装脚本。

---

## 4. `LocalBridgeServer` HTTP API（`127.0.0.1:4401`）

### 安全与帧校验
- **绑定重试：** 3 次尝试（`500ms × attempt` 退避），连接队列 `16`，信号量限制 `16` 并发客户端，`soTimeout=5000ms`，请求头上限 `16 KB`，请求体上限 `32 KB`（超出返回 `413 payload_too_large`）。
- **`Host` 校验：** 必须为 `127.0.0.1`、`localhost`、`127.0.0.1:4401` 或 `localhost:4401`（否则 `403 forbidden_host`）。
- **`Origin` 校验（存在时）：** 协议为 `http`/`https`，主机为 `localhost`/`127.0.0.1`，端口为 `4400` 或 `4401`（否则 `403 forbidden_origin`）。
- **`OPTIONS *`：** 返回 `204 No Content` CORS 预检响应（无需令牌，`Max-Age: 600`）。
- **其余方法的鉴权：** 使用常量时间 `MessageDigest.isEqual` 比较 `X-Bridge-Token` 与 `~/.agy_bridge/bridge.token`（否则 `403 unauthorized`）。
- **帧校验：** 拒绝分块传输（`501 chunked_unsupported`）、负数/非法 `Content-Length`（`400`）、截断请求体（`400`）、畸形请求行（`400`）。响应附带 `Cache-Control: no-store`、`Connection: close`。

### 接口端点
- **`GET /health` → `200`：** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`：** 若已在重启则返回 `409 restart_in_progress`；否则执行 `restartHub()`，成功后广播 `com.agy.os.ACTION_HUB_URL_UPDATED`，返回 `200`（`ok:true`）或 `503`（`ok:false`）。
- **`POST /notify`：** 解析 JSON（`title` 默认 `"Antigravity"`，最多 120 字符；`body` 默认 `"Agent task finished"`，最多 500 字符），发布原生通知，返回 `200 {"ok":true}`。
- **回退 → `404 {"ok":false,"error":"not_found"}`。**

---

## 5. 从冷启动到运行中的精确生命周期

1. **`AntigravityMainActivity.onCreate`：** `initPaths`、`BugReportManager.installCrashHandler`、`syncCustomHubOrigin`、异步执行 `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`、`BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`、加载偏好设置（`setup_dismissed`、`keep_screen_on`、最近任务隐私）、启动并绑定 `TermuxService`。
2. **`TermuxService`：** 启动 `AntigravityBackgroundController` → 拉起 `LocalBridgeServer`（`4401`）、在 `$BRIDGE_DIR` 上建立 inotify `FileObserver`（监听 `CLOSE_WRITE | MOVED_TO` 以处理 `pending_notify.json` 与 `pending_open_url`），以及 Hub 监控循环。
3. **Bootstrap（`runBootstrapSequence`）：** 若为 `AGY_LITE_UPDATE && !isBootstrapReady()` 则以 `agy_splash_lite_error` 阻止启动。运行 `TermuxInstaller.setupBootstrapIfNeeded()`，标记 bootstrap 完成，调用 `provisionBridgeAssets()`（令牌、目录、存储符号链接、全新 `config.json`、脚本、`agy_patch`、`dpkg` 包装器）。
4. **引导设置页：** 仅当缺少“所有文件访问权限”或“电池优化白名单”且 `!setup_dismissed` 时显示。
5. **CLI 检测：** 若处于 `isCustomHubMode` 或 `isAgyInstalled()`，调用 `bootAntigravityHub()`；否则显示新手引导。
6. **Hub 启动与轮询：** 启动/应用代理 → 若为本地模式，执行账号一致性校准并运行 `start_hub.sh` → `pollForHubUrl(20000L)`（每 `150ms` 轮询一次；若出现 Google OAuth URL 则延长截止时间 `+180s`；匹配 `HUB_URL_REGEX` 且 `isHubHttpReady()` 返回 HTTP `100..499`；若 HTTP 就绪但持续 `>= 4s` 没有 `#t=` 令牌，则回退至 `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"`）。
   - `restartHub()` 使用 `35000ms` 超时；重连流程使用 `12000ms`。
7. **WebView 加载 URL** → 隐藏启动页、更新悬浮胶囊、运行 6 小时节流的启动公告与更新检查。
8. **广播 Intent：** `com.agy.os.ACTION_HUB_URL_UPDATED`、`com.agy.os.ACTION_SERVICE_STOPPED`，以及快捷方式 `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`。

### 三层 `com.termux` → `com.agy.os` 修补
两个字符串**长度均为精确的 10 个 ASCII 字节**，因此不会导致偏移错位：
1. **构建期（`patchBootstrapZip`）：** 修补 `bootstrap-*.zip` 内所有未压缩条目。
2. **运行时 APT（`dpkg_wrap.sh` + `libagy_patch.so`）：** 在每次 `apt`/`dpkg` 安装时自动修补 `.deb` 控制元数据与文件系统 tar 流。
3. **混合 `arm7` 运行时（`patchGlibcPaths`）：** 修补 `$PREFIX/glibc` 内的常规非符号链接文件。

---

## 6. 全新安装与 APK 变体

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** —— 标准 64 位 ARM 手机（使用 Google 官方 `https://antigravity.google/cli/install.sh`；需要 `>= 150 MB` 可用空间）。
- **`AntigravityStandalone-v<ver>-x86_64.apk`** —— 模拟器/ChromeOS/x86_64。*注意：* Google 未发布 `android_amd64.json`（仅提供 `android_arm64` 与 `linux_amd64`），因此 `install.sh` 会返回 404；请使用 **远程 / 自定义 Hub** 连接宿主机 `agy --hub`。
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** —— 实验性 `arm7` 混合模式（仅限 64 位内核 / 32 位 ROM；需要 `>= 600 MB` 可用空间）。
- **`AntigravityStandalone-v<ver>-universal.apk`** —— 包含全部 ABI 的通用包。
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** —— 约 5 MB 的原位更新包，不含 bootstrap（保留已有 Linux 环境）。

安装期间，`$TMPDIR/agy_curl_wrap` 中的 `curl` 包装脚本会强制启用 `--progress-meter`，使应用能够实时解析 `%` 和传输速率（以 `150ms` 节流，`25s` 无进展提示停滞）。安装任务在 `setsid` 下运行并输出 `__AGY_INSTALL_PID__=$$`，以便点击取消时干净地结束整个进程组。

---

## 7. 实验性 `arm7` 混合模式（64 位内核 / 32 位 ROM）

许多 2019–2023 年入门款设备搭载 **64 位 CPU + 64 位 AArch64 Linux 内核**，但运行的是 **32 位 Android ROM（`armeabi-v7a` / `armv8l`，无 `/system/bin/linker64`）**。

### 设备兼容性
- **支持：** 64 位 AArch64 内核 + 32 位 ROM + **ARMv8.1+ LSE 原子指令**。
  - 已在 **Samsung Galaxy A13（`SM-A137F`，MediaTek Helio G80，Android 14，内核 `4.19.191`）** 上实机验证运行 **CLI `1.6.2` / Server `2.42.0`**。
  - 其他可能兼容的机型：Samsung Galaxy A03/A04/A12/A13（32 位 ROM 版本），部分 Helio G35/G80/G85、Unisoc 以及入门款 Redmi/Realme/Moto E 与 G 系列机型。
- **不支持：** 纯 32 位 CPU（`armv7l`）、搭配 32 位内核的 64 位 CPU，或缺乏 LSE 原子指令的 CPU（触发 `SIGILL`，退出码 `132`）。

### 精确混合安装流程
1. **132 字节 ELF 内核探测（`isAarch64KernelCapable`）：** 将静态 AArch64 `exit(42)` ELF（`AARCH64_EXIT42_PROBE_HEX`）写入 `$PREFIX/tmp/agy_a64_probe_<pid>`，剥离 `LD_PRELOAD`/`LD_LIBRARY_PATH` 后执行，要求退出码为 **`42`**。
2. **存储空间校验：** 要求可用空间 **`>= 600 MB`**（`MIN_HYBRID_INSTALL_FREE_BYTES`）。
3. **隔离式 `glibc 2.44`（`aarch64`）：** 从 `packages-cf.termux.dev` 下载 `glibc_2.44_aarch64.deb`，校验 SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6`，解包至 `$PREFIX/glibc`，删除 `include`/`share/i18n`/`share/locale` 以节省空间，通过 `patchGlibcPaths()` 修补 `com.termux`→`com.agy.os`，写入 `etc/hosts`（`127.0.0.1 localhost`、`::1 localhost ip6-localhost`）、`etc/nsswitch.conf`（`hosts: files dns`）、`etc/host.conf`（`order hosts,bind`），符号链接 `etc/resolv.conf`，写入标记 `.agy_patched_v244`。
4. **`agy.va39` 二进制：** 从 `wallentx/antigravity-cli-termux`（`releases/latest`）下载 `antigravity-termux-standalone.tar.gz`，将 `agy.va39` 解压至 `$PREFIX/bin/agy.va39`（旧版备份为 `.bak`），将 SHA-256 记录到 `install.log`。
5. **两阶段干净执行启动器（`~/.local/bin/agy`，符号链接于 `$PREFIX/bin/agy`）：**
   - 阶段 1 检查 `_AGY_CLEAN != 1`，取消设置 `LD_PRELOAD` 和 `LD_LIBRARY_PATH`，重新 exec `$PREFIX/bin/sh` 以将 32 位 `libtermux-exec.so` 逐出内存。
   - 阶段 2 导出 `GODEBUG=netdns=cgo` 与 `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"`，随后 exec `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"`。
6. **验证与回滚：** 运行 `agy --version`；若退出码为 `132` 则回滚 `.bak` 并报告缺少 LSE 原子指令。
7. **自动更新保护：** `AGY_CLI_DISABLE_AUTO_UPDATE=1` 阻止 `agy` 覆盖自定义启动器。
8. **当前限制：** `XTLS/Xray-core` 未发布 `android-arm32` 压缩包，因此内置代理在 `armeabi-v7a` 上不可用。

---

## 8. 从原版 Termux 迁移

在现有的原版 Termux 应用中执行：
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
打开 Antigravity → 控制中心 → **离线备份与恢复** → **恢复备份 (.tar.zst)**。所有路径都会从 `com.termux` 安全重映射为 `com.agy.os`。
