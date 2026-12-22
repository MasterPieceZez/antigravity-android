# 05 — 多语言、安全与诊断（完整参考）

[← 账号、备份与更新](04-Accounts-Backup-and-Updates.md) | [Wiki 首页](README.md)

![错误报告预览（LTR JSON）](../assets/zh-CN/06-bug-report.webp)

## 1. 全部 9 种语言与智能 BiDi/RTL（`AntigravityLocaleHelper.kt`、`persian_bidi.js`）

偏好设置键：`antigravity_prefs` / `app_locale`（`""` = 跟随系统默认）。通过 `wrapContext()`（`Locale`、`LocaleList`、`setLayoutDirection`）+ `AppCompatDelegate.setApplicationLocales()` 生效。

### 资源映射与字符串数量
- **`en`** → `res/values/`（LTR）— `163` 基础 + `436` `antigravity_strings.xml` = **`599` 条 Android 字符串**
- **`fa`（فارسی）** → `res/values-fa/`（**RTL**）— **`531`** Android + **`1,018`** Hub JSON 键
- **`ar`（العربية）** → `res/values-ar/`（**RTL**）— **`530`** Android + **`1,018`** Hub JSON 键
- **`he`（עברית）** → `res/values-iw/`（**RTL**；`normalizeTag` 映射 `he`/`iw`）— **`530`** Android + **`1,018`** Hub JSON 键
- **`es`（Español）** → `res/values-es/`（LTR）— **`530`** Android + **`1,018`** Hub JSON 键
- **`ru`（Русский）** → `res/values-ru/`（LTR）— **`530`** Android + **`1,018`** Hub JSON 键
- **`tr`（Türkçe）** → `res/values-tr/`（LTR）— **`530`** Android + **`1,018`** Hub JSON 键
- **`hi`（हिन्दी）** → `res/values-hi/`（LTR）— **`530`** Android + **`1,018`** Hub JSON 键
- **`zh-CN`（简体中文）** → `res/values-zh-rCN/`（LTR）— **`530`** Android + **`1,018`** Hub JSON 键

### 智能 BiDi/RTL 与字体作用域限定（`persian_bidi.js`）
- **离线字体：** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2`（`AgyVazirmatn`，字重 `100..900`，`font-display: block`），严格限定在 **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`**，确保拉丁/西里尔/希伯来等文字保留各自原生排版。
- **BiDi 正文（`enableBidi`，默认 `true`）：** 为正文/输入框应用 `unicode-bidi: plaintext` + `[data-agy-bidi="1"]`。
- **严格 LTR 锁定：** 对 `pre, code, kbd, samp, .monaco-editor, .xterm`、diff、终端、快捷键徽章、十六进制颜色、CSS 单位及错误报告 JSON 预览强制设置 `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;`（`TEXT_DIRECTION_LTR` + `Gravity.START`）。
- **React 安全翻译：** 使用 `WeakMap` 记录原始值（`origText`、`origAttr`、`origDir`、`origChromeDir`），实时切换语言时会先还原原文。新增的非正文 DOM 子树在 `MutationObserver` 中同步翻译（零闪烁）；正文翻译以 `110ms` + `requestAnimationFrame` 节流。

---

## 2. 应用锁（`AntigravityLockController.kt`、`AntigravityLockStore.kt`）

- **验证方式（`app_lock_method`）：** `NONE`、`BIOMETRIC`（`BIOMETRIC_STRONG | BIOMETRIC_WEAK`，API 30+ 叠加 `DEVICE_CREDENTIAL`）、`PIN`（**4–8 位数字**）、`PATTERN`（3×3 九宫格，**`>= 4` 个不重复节点 `0..8`**）。
- **哈希方案：** 16 字节 `SecureRandom` 随机盐 + **`1,000` 轮 `SHA-256`**（`"$salt:${method}:$secret"`），使用常量时间 `MessageDigest.isEqual()` 校验。
- **自动重新锁定超时（`app_lock_relock_timeout_sec`）：** `0`（立即）、**`15`**（默认）、`60`、`300` 秒。基于 `SystemClock.elapsedRealtime()` 计时；跳过配置变更与单次外部 Intent 往返。
- **防暴力破解冷却：** **`5` 次验证失败 → `30s` 锁定**（`500ms` UI 倒计时刷新，键盘禁用并置 `alpha=0.45f`）。
- **最近任务隐私保护（`app_lock_recents_privacy`，默认 `false`）：** 切换 `WindowManager.LayoutParams.FLAG_SECURE`。

---

## 3. 权限与网络安全

### `AndroidManifest.xml`（14 项权限与关键标志）
- 关键标志：`allowBackup="false"`、`installLocation="internalOnly"`、`supportsRtl="true"`、`requestLegacyExternalStorage="true"`、`FileProvider` `exported="false"`。
- 自定义危险权限：`com.agy.os.permission.RUN_COMMAND`。
- 权限清单：`ACCESS_NETWORK_STATE`、`INTERNET`、`RECORD_AUDIO`、`MODIFY_AUDIO_SETTINGS`、`POST_NOTIFICATIONS`、`READ_EXTERNAL_STORAGE`、`WRITE_EXTERNAL_STORAGE`、`MANAGE_EXTERNAL_STORAGE`、`WAKE_LOCK`、`VIBRATE`、`FOREGROUND_SERVICE`、`REQUEST_INSTALL_PACKAGES`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`USE_BIOMETRIC`。

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`**（`includeSubdomains="true"`）：`antigravity.google.com`、`antigravity.google`、`accounts.google.com`、`github.com`、`api.github.com`。
- **基础配置：** `cleartextTrafficPermitted="true"`，信任系统 CA 锚点（用于支持 `localhost`/`127.0.0.1` 及用户配置的局域网/Tailscale/SSH 隧道 HTTP Hub）。

---

## 4. 可选加密错误报告（`BugReportManager.kt`、`BugReportPayloadBuilder.kt`）

完整政策请参阅：[`docs/PRIVACY.md`](../../PRIVACY.md)。

- **默认严格关闭**（`agy_bug_reports` / `opt_in_enabled`），仅在更新后询问一次，绝不重复打扰。
- **待发送队列：** `<noBackupFilesDir>/agy_bug_reports_pending/`（最多 `3` 份快照；非致命问题按指纹冷却 `24h`；崩溃报告绕过冷却）。
- **上报端点：** `POST https://bugs.plazix.xyz/v1/report`（`connect 8s`，`read 8s`，禁止重定向，若本地 Xray 代理正在运行则走代理）。接收端不记录任何 IP 或访问日志，并于 **14 天后自动删除**。
- **加密方式：** gzip 压缩 UTF-8 JSON → **AES-256-GCM**（随机 32 字节密钥、12 字节 IV、128 位认证标签、AAD `"agy-bug-report-v1"`）→ 使用 **RSA-2048 OAEP-SHA-256** 封装密钥。信封上限：**`64 KB`**（服务端解压上限：`256 KB`）。
- **报告分类：** `crash`、`proxy`、`backup`、`bridge`、`updater`、`cipher`、`hub`、`manual`。
- **指纹公式：** `SHA-256(category|errorClass|topAppFrame)` 的前 12 个十六进制字符。
- **架构上限：** `MAX_LOG_LINES = 240`，单行 `<= 850` 字符，`message <= 1000`，`user_note <= 1000`，`stacktrace <= 18000`（预览对话框仅截断显示前 `6000` 字符；上传时仍保留完整 JSON）。

### 全部 12 条脱敏正则表达式
- **阶段 1（`AntigravityLogRedactor`）：** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`，(2) URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`，(3) `Authorization` / `Bearer` 请求头，(4) JSON 敏感字段（`access_token`、`password`、`privateKey`、`publicKey`、`shortId` 等），(5) JSON UUID `"id"`，(6) 已知令牌前缀（`ya29.`、`AIza`、`gh[pousr]_`、`sk-`、JWT `eyJ...`），(7) 邮箱地址。
- **阶段 2（`BugReportPayloadBuilder.redactDeep`）：** (8) `Cookie`/`Set-Cookie`/`X-API-Key` 请求头，(9) 通用 `http(s)://...` URL → `[REDACTED_URL]`，(10) IPv4 地址 → `[REDACTED_IP]`，(11) 邮箱地址，(12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`。

### 噪声过滤器（`isLikelyNoise`）
绝不过滤 `crash` 或 `manual`。丢弃 `CancellationException`、`UnknownHostException`、`ConnectException`、`SocketTimeoutException`、`NoRouteToHostException`、`SocketException`、`InterruptedIOException`、`SSLException`、`IllegalArgumentException`（针对 `proxy`/`backup`），以及预期的用户/磁盘错误（`enospc`、`permission denied`、`malformed`、`user cancelled` 等）。

### `v1.3.3-beta1` 的 `logs[]` 诊断分段
1. **`=== diagnostics ===`：** `abis`、`is64bit`、`hw`/`board`/`soc`（API 31+）、`kernel`、`webviewPkg`/`ver`/`vc`、`ram`（`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`）、`appHeap`/`disk`、`net`（`wifi`/`cell`/`vpn`/`validated`）、`cfg`（`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`）、`bin`（含 `arm7` 上的 `k64`/`glibc`/`glibcPatched`/`va39`）、`hubProc`（`pid`、`State`、`VmRSS`、`VmSize`、`Threads`）、`uname -a`。
2. **`=== hub_probe ===`：** `port4400`、脱敏后的 `parsedHubUrl`、4 次实时 GET 探测（`127.0.0.1:4400/` 与 `/main.js` identity 编码、`localhost:4400/` 与 `/main.js` gzip 编码 — 包含 status、bytes、cl、enc、ms）、`lastDomProbe`。
3. **`=== webview_events ===`**（80 条 UTC 环形缓冲区中的最后 50 条）：`PAGE_START`、`PAGE_DONE`、`NET_ERR`、`HTTP_ERR`、`SSL_ERR`、`RENDER_GONE`（`didCrash`、`priorityAtExit`）、`JS_ERR`、`JS_WARN`、`DOM`。
4. **`WEBVIEW_DIAG_JS`（document-start 注入）：** 在 `/main.js` 启动前捕获最多 `25` 条未捕获 `error`、失败的 `<script>`/`<link>` 以及 `unhandledrejection` 事件。
5. **`DOM_PROBE_JS`（`t+2s` 与 `t+7s`）：** 只读快照 `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}`（绝不包含聊天文本或令牌）。
6. **日志尾部：** `agy.log`（55 行）、`agy.log.prev`（20 行）、`xray.log`（25 行）、`install.log`（20 行）。

---

## 5. 已知怪癖与缺陷（源自源码审计）

1. **`agent_bridge.js` 的 `isFaUi()`：** 当前仅检查 `enablePersianUi`（`norm != "en"`），因此非英语且非波斯语的语言（`ar`、`he`、`es`、`ru`、`tr`、`hi`、`zh-CN`）在注入的顶栏控制按钮、麦克风测试器卡片和相册附件项上可能显示波斯语文本。
2. **语言选择对话框对比度：** 深色模式下单选列表项可能出现深色文字叠加在深色背景上的情况（`AntigravityDialogHelper.applyTheme`）。
3. **`HubThemeSnapshot.kt`：** `btn_proxy_*`、`sheet_btn_report_bug`、`summary_proxy` 与 `chevron_proxy` 未列入显式次级样式 ID 列表中。
4. **旧版 WebView `agent_busy` 回退：** `window.AntigravityAndroid` 回退通道会丢弃 `agent_busy` 状态变化（自动唤醒锁与空闲休眠忙碌保护依赖 `AntigravityBridge.postMessage`）。
5. **`persian_bidi.js` 正则表达式：** 动态模型名称与额度开关正则当前仅在 `lang === 'fa'` 时执行。
6. **内置终端配色：** 终端浮层使用硬编码深色配色方案，而非跟随 `HubThemeSnapshot`。

---

## 6. 分步故障排查

- **终端中 Hub 正常运行（`hub_running: true`），但 WebView 呈深色空白：**
  1. 在内置终端内测试：
     ```bash
     curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
     ```
     预期结果：`200 15879908 ...`（证明 `agy` 本身运行健康！）。
  2. 测试 `curl -sS --compressed ... http://localhost:4400/main.js`（用于排查 FakeIP VPN / gzip 问题）。
  3. 关闭占内存的标签页/应用（解析 `15.9 MB` 的 `main.js` 约需 80–150 MB V8 堆内存）。
  4. 尝试短暂关闭 VPN 后访问 `127.0.0.1:4400/#t=...`，或发送一份 **`v1.3.3-beta1+`** 错误报告以检查 `webview_events` + `hub_probe`。
- **Android 12+ 幽灵进程杀手（`signal 9`）：** 控制中心 → `Hub, Logs & Updates` → **Android 12+ Fix**，执行一次复制出的 `adb shell` 命令。
- **`arm7` 32 位内核报错：** 设备启动了 32 位 Linux 内核或使用纯 32 位 CPU（`armv7l`），无法执行原生 `agy.va39`。
- **`arm7` 退出码 `132`（`SIGILL`）：** CPU 缺少 ARMv8.1+ LSE 原子指令。
- **FakeIP 报错 `198.18.x.x:0: bind: cannot assign requested address`：** 确保 `$PREFIX/etc/hosts` 与（`arm7` 上的）`$PREFIX/glibc/etc/hosts` 包含 `127.0.0.1 localhost` 与 `::1 localhost`。
- **Xray 旧版 JSON 报错：** 重新导入该配置，使 `flattenLegacyOutbound()` 将 `vnext`/`servers` 转换为扁平化 `settings`。
- **`x86_64` 模拟器 `android_amd64` 404：** 符合预期 —— 请使用 **远程 / 自定义 Hub** 指向宿主机运行的 `agy --hub`。
