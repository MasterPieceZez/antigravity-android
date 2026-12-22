# 05 — 多语言、安全与诊断

[← 账号、备份与更新](04-Accounts-Backup-and-Updates.md) | [Wiki 首页](README.md)

## 9 种语言与智能 BiDi/RTL 引擎

相关实现位于 **`AntigravityLocaleHelper.kt`** 与 **`AntigravityJsBridge.kt`**。

### 支持的语言
- **English** (`en`) — 默认 LTR
- **Persian / فارسی** (`fa`) — RTL
- **Arabic / العربية** (`ar`) — RTL
- **Hebrew / עברית** (`he`，Android 资源目录 `values-iw`) — RTL
- **Spanish / Español** (`es`) — LTR
- **Russian / Русский** (`ru`) — LTR
- **Turkish / Türkçe** (`tr`) — LTR
- **Hindi / हिन्दी** (`hi`) — LTR
- **Simplified Chinese / 简体中文** (`zh-CN`) — LTR

### 特性
- **完整对齐：** 包含 430+ 条 Android 应用字符串 + 58 条基础 `agy_*` 字符串 + **1,018 条 Hub 界面字符串**，全部 8 种译文语言均已验证无格式占位符不匹配问题。
- **运行时进度本地化：** 备份与恢复、Xray-core 下载器、应用内更新以及错误报告弹窗均已本地化。
- **即时 `document-start` 智能 BiDi/RTL：** 默认开启，注入离线 **Vazirmatn** 字体并仅作用于波斯语/阿拉伯语 Unicode 范围，确保英文与等宽字体排版不受影响。
- **严格锁定 LTR：** 代码块、diff、终端以及错误报告 JSON 预览（`TEXT_DIRECTION_LTR` + `Gravity.START`）即便在波斯语、阿拉伯语和希伯来语界面下也保持清晰左对齐。

---

## 应用锁与安全架构

相关实现位于 **`AntigravityLockController.kt`**、**`AntigravityLockStore.kt`** 与 **`PatternLockView.kt`**。

### 应用锁
- **3 种解锁方式：** Android **生物识别**、**数字 PIN** 或 **3×3 图案**。
- **可配置自动锁定延迟**（从后台返回时生效）。
- **最近任务隐私保护（`FLAG_SECURE`）：** 在 Android 多任务切换器中隐藏敏感的聊天与终端内容。

### 安全加固规则
- **本地桥接认证（`LocalBridgeServer.kt`）：** 绑定至 `127.0.0.1:4401`，校验 `Origin`，并要求每次安装随机生成的 32 字节令牌（`~/.agy_bridge/bridge.token`，权限 `0600`）。
- **网络安全（`network_security_config.xml`）：** 对 `antigravity.google.com`、`antigravity.google`、`accounts.google.com`、`github.com` 与 `api.github.com` 强制 HTTPS；允许对 `localhost`/`127.0.0.1` 及用户配置的局域网/Tailscale/SSH Hub 使用 HTTP。
- **WebView 隔离：** 已禁用 `file://` 访问；JS 桥接以及文件/麦克风权限严格限制在 `isTrustedHubUri` 源内。
- **加密存储：** 代理配置、账号快照与锁屏密钥均通过 Android Keystore（`ResilientCredentialCipher`）加密保存。
- **日志脱敏（`AntigravityLogRedactor.kt`）：** 自动剥离代理 URI、令牌、API Key、Cookie、URL、IPv4 地址、电子邮箱及私有文件路径。

---

## 可选加密错误报告（`BugReportManager.kt`、`BugReportPayloadBuilder.kt`）

完整政策请参阅 **[`docs/PRIVACY.md`](../../PRIVACY.md)**。

- **严格默认关闭**——仅在更新后首次启动时询问一次，不会反复打扰。
- **透明的 JSON 预览：** 发送前展示精确的脱敏 JSON 内容，提供**设备型号**与**日志**开关，并支持附加可选备注。
- **端到端加密：** 经 gzip 压缩与 **`RSA-OAEP-256 + AES-256-GCM`** 加密后通过 HTTPS 发送至 `https://bugs.plazix.xyz/v1/report`（若本地 Xray 代理正在运行，则会通过代理发送）。
- **零 IP 日志与自动删除：** 接收端不保存任何 IP 或访问日志；报告将在 **14 天**后自动删除。

### 采集的诊断分区（仅在勾选日志开关时）
- **`=== diagnostics ===`：** `SUPPORTED_ABIS`、`is64bit`、硬件/主板/SoC、`uname -a`、WebView 包名/版本/versionCode、内存（`totalMB`/`availMB`/`lowMem`）、应用堆与可用磁盘空间、活动网络及 VPN 传输布尔值、代理分流范围、Hub 进程 `VmRSS`/`VmSize`/`Threads`，以及 `arm7` 混合模式检查结果（`k64`、`glibc`、`agy.va39`）。
- **`=== hub_probe ===`：** `4400` 端口检查、脱敏后的 `parsedHubUrl`、针对 `127.0.0.1:4400` 与 `localhost:4400`（`/` 和 `/main.js`，identity + gzip——包含状态码、字节数与耗时）的实时 HTTP 探测，以及最新的 DOM 探测结果。
- **`=== webview_events ===`：** 早期 `DOCUMENT_START_SCRIPT` 钩子（`window.onerror`、`unhandledrejection`、加载失败的 `<script>`/`<link>` 标签）、`JS_ERR`/`JS_WARN` 控制台事件、`NET_ERR`、`HTTP_ERR`、`SSL_ERR`、`PAGE_START`/`PAGE_DONE`、`RENDER_GONE`（含 `rendererPriorityAtExit`），以及只读 DOM/ResourceTiming 探测（`t+2s`、`t+7s`：`rootLen`、`readyState`、`hasHashTok`、`/main.js` 耗时/字节数、JS 堆 `usedMB`/`limitMB`）。
- **日志尾部：** `agy.log`、`agy.log.prev`、`xray.log`、`install.log`（总计最多 `240` 行脱敏日志）。

**绝不会发送：** 电子邮箱、OAuth 令牌、Cookie、`#t=` Hub 令牌、代理配置、订阅链接、终端历史、聊天文本、项目文件、硬件 ID 或 IP 地址。

---

## 故障排查

- **Hub 在终端里正常启动，但 WebView 黑屏/空白：**
  1. 检查 VPN/FakeIP 设置（尝试短暂关闭 VPN 或直接打开 `127.0.0.1:4400/#t=...`）。
  2. 在内置终端执行 `curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js`（预期输出类似 `200 15879908 ...`）。
  3. 关闭后台高内存应用或标签页（内存不足可能导致 WebView 渲染进程在解析约 16 MB 的 `main.js` 时被系统杀死）。
  4. 在 **`v1.3.3-beta1+`** 上发送一份脱敏错误报告，以便通过 `webview_events` 与 `hub_probe` 定位具体故障点。
- **`arm7` 安装提示不支持 32 位内核：** 你的手机搭载的是 32 位 Linux 内核或纯 32 位 CPU（`armv7l`）。缺少 64 位 AArch64 内核时无法原生运行 `agy.va39`。
- **`arm7` 以退出码 `132`（`SIGILL`）退出：** 你的 CPU 缺少 `agy.va39` 所需的 ARMv8.1+ LSE 原子指令集。
- **出现 FakeIP `198.18.x.x:0: bind: cannot assign requested address`：** 请确保 `$PREFIX/etc/hosts` 以及（`arm7` 上的）`$PREFIX/glibc/etc/hosts` 中包含 `127.0.0.1 localhost` 与 `::1 localhost`。
- **Xray-core 在旧版自定义 JSON 上启动失败：** 更新或重新导入该配置，以便 `V2RayConfigBuilder` 为 `Xray-core v26.12.22+` 自动扁平化 outbound `settings`。
- **`x86_64` 模拟器上缺少 `android_amd64` CLI 二进制文件：** 属于正常现象（Google 仅发布 `android_arm64` 与 `linux_amd64`）。请使用 **Remote / Custom Hub**（远程/自定义 Hub）连接到宿主机上的 `agy --hub`。
