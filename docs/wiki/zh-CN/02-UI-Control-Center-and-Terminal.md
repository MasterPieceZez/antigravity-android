# 02 — 界面、控制中心与终端

[← 架构与安装](01-Architecture-and-Setup.md) | [Wiki 首页](README.md) | [下一章：V2Ray 代理与远程 Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

## 全屏 WebView 与 JS 桥接

- **`AntigravityWebView.kt`：** 专为 Antigravity 全屏界面调优的自定义 WebView，支持下拉刷新（`SwipeRefreshLayout`）、缩放设置与全面屏边缘到边缘布局。
- **`AntigravityJsBridge.kt`：** 仅在受信任的 Hub 源（`isTrustedHubUri`）上注入 JavaScript，用于实现：
  - 将智能体任务完成通知转发为 Android 原生通知。
  - 注入顶栏控制按钮并与原生控制中心保持同步。
  - 图片粘贴桥接（`DataTransfer` / `ClipboardEvent`）。
  - 内置麦克风测试卡片（`MediaRecorder`），便于排查语音转文字问题。
  - 智能 BiDi/RTL 引擎与可选的 Hub 界面翻译（详见[第 05 章](05-Languages-Security-and-Diagnostics.md)）。
- **`WebViewPopupHelper.kt`：** 安全处理 OAuth 与插件弹窗，限制外部子框架，支持 HTTP 基本认证弹窗以及自定义 Hub 的自签名 SSL 证书确认（按会话生效）。
- **`AntigravityFileHelper.kt`：** 处理原生文件上传与下载，支持 `blob:`/`data:` Base64 流式下载（上限 25 MB）、RFC 5987 文件名解码、魔数 MIME 修复、防覆盖唯一文件名生成，以及严格的 `isTrustedHubUri` 校验。

## 控制中心（`ControlCenterSheetController.kt`）

采用折叠面板式底部抽屉设计，会根据当前 Hub 配色（`HubThemeSnapshot.kt`）自动同步主题。主要分区包括：
- **Hub 与状态：** 显示 Hub 运行状态、ABI/内存/版本信息，支持重启 Hub、在终端中打开、查看 Hub 日志、导出脱敏诊断信息。
- **账号：** 多账号切换器、添加/移除加密凭证快照、显示当前邮箱、配额故障转移。
- **V2Ray / 代理：** 配置选择、订阅管理、扫码导入、原始 JSON 导入、延迟测试、最快节点排序，以及按组件分流开关（`Hub`、`Downloads & Updates`、`WebView`、`Terminal`）。
- **远程 / 自定义 Hub：** 在本地 Hub、Google Remote Control 或已保存的局域网/Tailscale/SSH 隧道 Hub 之间切换。
- **显示与体验：** 语言选择（9 种语言）、智能 BiDi/RTL 开关、悬浮胶囊模式、下拉刷新开关、WebView 文字缩放、保持屏幕常亮。
- **电源与后台：** CPU 唤醒锁、可配置的空闲 Hub 休眠定时器、后台通知。
- **安全与隐私：** 应用锁（生物识别 / PIN / 3×3 图案）、自动锁定超时、最近任务隐私保护（`FLAG_SECURE`）、可选的地区资格绕过（附带明确免责声明）、可选加密错误报告开关及**预览并发送错误报告**。
- **备份与更新：** 完整/选择性 `.tar.zst` 备份与恢复、上次备份时间指示、检查更新、Beta 更新渠道开关。

## 悬浮胶囊（`FloatingPillController.kt`）

- 可拖动变形的悬浮胶囊，可随时一键打开**控制中心**、**内置终端**，或折叠/展开而不遮挡聊天画面。
- 在 WebView、终端、启动页与应用锁视图之间切换时，会自动调整位置与可见状态。

## 内置多标签页终端（`EmbeddedTerminalController.kt`）

- 无需离开应用，即可在 Hub 上方直接启动真实的 Termux Shell 会话。
- **多标签页支持：** 新建、切换与关闭多个终端会话。
- **快捷操作：** **粘贴**、**清屏**与字体放大/缩小控制。
- **扩展按键行（`AntigravityKeyboardHandler.kt`）：** 提供 `ESC`、`TAB`、粘滞 `CTRL` / `ALT`、方向键及常用开发符号。
- 启用代理时，会遵循 V2Ray / 代理中的 **Terminal**（终端）分流开关设置。

## 快捷设置磁贴

- **`AntigravityTileService.kt`：** 直接从 Android 快捷设置栏启动或切回 Antigravity。
- **`AntigravityProxyTileService.kt`：** 无需打开应用即可从快捷设置栏快速开关内置 Xray-core 代理。

## 分享收件箱、麦克风与通知

- **系统分享（`TermuxOpenReceiver.java`）：** 可从任意 Android 应用直接将文件、文本或图片分享至 Antigravity（`~/inbox`，回退路径为 `Download/AntigravityInbox`）。
- **麦克风 / 语音转文字：** WebView 仅对受信任的 Hub 源响应 `RESOURCE_AUDIO_CAPTURE` 请求，并正确转发 Android 运行时 `RECORD_AUDIO` 权限请求。
- **通知（`AntigravityNotifier.kt`）：** 在后台智能体任务完成时发送 Android 通知，同时支持更新与状态提醒。
- **后台与空闲休眠（`AntigravityBackgroundController.kt`）：** 管理可配置的空闲分钟数后自动休眠 Hub、活动任务期间的自动唤醒锁以及电池优化状态。
- **网络监控（`AntigravityNetworkMonitor.kt`）：** 监听网络连接变化，并触发 Hub/WebView 自动重连横幅。
- **资源监控（`AntigravityResourceMonitor.kt`）：** 统计应用 PSS 内存、Hub RSS 内存与 CLI 版本（`probeBinaryVersion()`，带 5 秒超时与管道排空）。

## 主题同步与 Android 13+ 单色图标

- **`HubThemeSnapshot.kt` & `AntigravityDialogHelper.kt`：** 从 Hub 中提取浅色/深色配色，使控制中心抽屉与弹窗风格高度统一。
- **Android 13+ 主题图标：** 在两个自适应桌面图标 XML 中均通过 `<monochrome>` 接入 `ic_antigravity_monochrome.xml`。
