# 02 — 界面、控制中心与终端（完整参考）

[← 架构与安装](01-Architecture-and-Setup.md) | [Wiki 首页](README.md) | [下一章：V2Ray 代理与远程 Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

![控制中心概览](../assets/zh-CN/02-control-center.webp)

## 1. 控制中心（`ControlCenterSheetController.kt`）

基于 `BottomSheetDialog` 实现，固定展开至屏幕高度的 **82%**（`STATE_EXPANDED`，可拖拽，`skipCollapsed = true`），通过 `HubThemeSnapshot.load(activity)` 实时同步主题。包含 **7 个独立的向下展开折叠面板**（同级面板不会自动收起），带箭头旋转动画（`0°↔180°`）与平滑自动滚动。当 `BackupRestoreEngine.isBusy()` 为真时，第 7 节自动展开。每 **5 秒**执行一次实时状态轮询（`AntigravityResourceMonitor.capture`）。

### 顶部状态栏、快捷操作与底部信息
- **状态行：** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`；`Antigravity Hub (4400): Online` / `Offline`（或 `Remote Hub: Online/Offline (<origin>)`）；`App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`。
- **单行快捷操作：** `Reload`（`sheet_btn_reload`）、`Restart`（`sheet_btn_restart`）、`Terminal`（`sheet_btn_terminal`）、`Files`（`sheet_btn_browse_files`）。
- **底部信息：** `Donate (Gram / TON)`（`sheet_btn_donate` → 复制钱包地址 / 打开 URI）、`Antigravity v<ver> • What's New`（`sheet_txt_app_version` → 更新日志对话框）。

### 全部 7 个折叠面板（每个按钮、开关与偏好设置键）

1. **`Accounts & Quota`（`header_accounts`）**
   - 当前邮箱显示（`txt_active_account`）+ `+ Add Account`（`sheet_btn_add_account`）。
   - 已保存账号列表（`sheet_accounts_list`）：LTR 隔离的邮箱（`\u200E`）、`Active` 或冷却剩余时间（`Xm left` / `Xh Ym left`）、`Switch` 按钮、`✕` 删除按钮（带确认对话框）。
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted`（默认 `true`）。
   - `switch_region_bypass` — `region_eligibility_bypass`（默认 `false`；开启时弹出明确的免责声明对话框，拒绝则自动恢复；关闭时立即关闭面板）。

2. **`Display & Language`（`header_display`）**
   - `row_app_language` — 10 个选项：`System`、`English`、`فارسی`、`Русский`、`简体中文`、`العربية`、`Español`、`Türkçe`、`עברית`、`हिन्दी`（`app_locale`）。
   - `switch_bidi_rtl` — `bidi_rtl_enabled`（默认 `true`，同时写入 `bidi_rtl_user_override = !checked`）。
   - `switch_floating_pill` — `use_floating_pill`（默认 `false`；在顶栏按钮与可拖拽悬浮胶囊之间切换）。
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled`（默认 `false`）。
   - `seekbar_webview_zoom` — `webview_text_zoom`，范围 **`75%–150%`**，步长 **`5%`**（16 档），默认 **`100%`**。

3. **`Security & App Lock`（`header_security`）**
   - `row_lock_mode` — `Off`、`Biometric`（仅在支持且有设备凭据回退时显示）、`Numeric PIN`、`Pattern Lock`（所有修改均需先验证当前锁）。
   - `row_lock_timeout`（`NONE` 时隐藏）— `Immediate`（`0s`）、`15 seconds`（默认）、`1 minute`（`60s`）、`5 minutes`（`300s`）。
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick`（默认 `true`，仅在 PIN/图案模式且具备生物识别硬件时显示）。
   - `sheet_btn_change_credential`（仅 PIN/图案模式）与 `sheet_btn_lock_now`。
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy`（默认 `false`，切换 `FLAG_SECURE`）。

4. **`Power & Agent Alerts`（`header_power`）**
   - `switch_auto_wakelock` — `auto_cpu_wakelock`（默认 `true`）。
   - `switch_cpu_wakelock` — `cpu_wakelock`（默认 `false`）。
   - `switch_keep_screen_on` — `keep_screen_on`（默认 `false`）。
   - `row_idle_sleep` — `idle_sleep_minutes`：**`[0 (Off), 5, 15 (default), 30, 60]`** 分钟（与 `idle_sleep_enabled` 同步）。
   - `switch_notify_done` — `notify_agent_done`（默认 `true`）。
   - `switch_notify_foreground` — `notify_when_foreground`（默认 `false`）。
   - `sheet_btn_test_notif` — 发送测试通知。

5. **`V2Ray / Proxy`（`header_proxy`）** — 详见 [第 03 章](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`、`btn_proxy_install_core` / Update Core、`btn_proxy_import_core`、`btn_proxy_paste`、`btn_proxy_scan_qr`、`btn_proxy_sub`、`btn_proxy_ping`（点击 = 测当前节点延迟，若代理停止则批量测速；**长按** = 批量测试所有节点、选取最快节点并重启）、`list_proxy_profiles`（点击 = 选中；长按 = 复制 URI / 重命名 / 全部测速并按最快排序 / 移除不可达节点；`✕` = 删除）。
   - 4 个分流范围开关：`switch_proxy_scope_hub`、`switch_proxy_scope_downloads`、`switch_proxy_scope_webview`、`switch_proxy_scope_terminal`。

6. **`Hub, Logs & Updates`（`header_hub_tools`）**
   - `sheet_btn_remote_hub`、`sheet_btn_logs`、`sheet_btn_clear_cache`、`sheet_btn_check_update`、`sheet_btn_reinstall_cli`（带确认对话框）、`sheet_btn_phantom_fix`（复制 `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"`）、`sheet_btn_export_diagnostics`。
   - `switch_beta_updates`（`beta_update_channel`，默认 `false`）。
   - `switch_bug_reports`（`agy_bug_reports` / `opt_in_enabled`，默认 `false`）。
   - `sheet_btn_report_bug` — 打开透明的错误报告预览与发送对话框。

7. **`Offline Backup & Restore`（`header_backup`）** — 详见 [第 04 章](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`、`sheet_btn_backup_packages`、`sheet_btn_backup_workspace`、`sheet_btn_backup_save_as`。
   - `switch_backup_include_accounts`（`backup_include_accounts`，默认 `false`）。
   - `switch_auto_backup_reinstall`（`auto_backup_before_reinstall`，默认 `false`）。
   - `sheet_btn_restore` + 进度条、状态文本与 `Cancel`。

![备份与更新面板](../assets/zh-CN/05-backup-updates.webp)

---

## 2. 悬浮胶囊（`FloatingPillController.kt`）

- **偏好设置（`antigravity_prefs`）：** `pill_x_frac`（默认 `1f` = 右侧边缘）、`pill_y_frac`（默认 `0.5f`）、`pill_collapsed`（默认 `false`）。
- **交互操作：** 点击打开控制中心；**长按**打开快捷操作菜单；箭头按钮切换收起状态（`‹`/`›`）。
- **拖拽与贴边吸附：** 超过 `scaledTouchSlop` 后激活拖拽，放大至 `1.04f`，限制在视口内，水平吸附至最近边缘（`200ms` 减速动画；收起时边距 `6dp` / 展开时边距 `10dp`），将 `y_frac` 保存在 `[0.05f, 0.92f]`。静置透明度：展开 `0.92f` / 收起 `0.72f`。注册完整边界的 `setSystemGestureExclusionRects`，防止 Android 边缘返回手势抢占拖拽。
- **顶栏到胶囊变形动画：** 显示时从 `0.84f→1f` 缩放（`220ms`），隐藏时缩小至 `0.28f`（`260ms`）并朝顶栏按钮方向移动。

---

## 3. 内置多标签页终端与实体键盘

![内置多标签页终端](../assets/zh-CN/07-terminal.webp)

- **字体缩放（`term_text_size`）：** 默认 **`28`**，范围 **`16–56`**。工具栏按钮步长 `±3`；双指缩放限制在 `[0.5f, 2.0f]`。
- **12 个扩展按键：** `ESC`、`TAB`、`CTRL`（粘滞）、`ALT`（粘滞）、`↑`、`↓`、`←`、`→`、`/`、`-`、`|`、`~`。
- **工具栏：** `Paste`、`Clear`（发送 Ctrl+L `\u000c`）、Zoom Out、Zoom In、Close、New Tab（`%d: <title>`，最多 14 个字符）。
- **标签页生命周期：** 退出码为 `0` 或 `130` 的会话自动移除；非零退出保持打开（按 `ENTER` 重启）。
- **实体键盘快捷键（`AntigravityKeyboardHandler.kt`，仅 Ctrl，不带 Alt/Shift）：**
  - ``Ctrl + ` `` — 切换终端（终端内部同样可用）
  - `Ctrl + K` — 打开控制中心
  - `Ctrl + R` — 重新加载 Hub 界面
  - `Ctrl + =` / `+` — 放大 · `Ctrl + -` — 缩小 · `Ctrl + 0` — 重置缩放

---

## 4. `AntigravityJsBridge`（`agent_bridge.js`）

优先使用限定源的 `window.AntigravityBridge.postMessage(...)`（回退：`window.AntigravityAndroid.*`）：
- **Blob 元数据缓存：** 点击后将 `URL.revokeObjectURL` 延迟 `10s`；缓存元数据（超过 64 条 / 5 分钟自动清理），确保 blob 下载保留正确文件名。
- **流恢复保护（`__agyNotifyHostResume`）：** 隐藏 `>= 2500ms` 后返回（或宿主调用 `>= 1500ms`）时派发 `online`/`focus`/`visibilitychange`；仅在处于流输出中且连续 3.5s 无 DOM 活动、同时无草稿文本时才重载页面（`20s` 冷却）。
- **Agent 忙碌/完成检测：** 监听 `[aria-busy="true"]` 与可见的 Stop 按钮；对于持续 `>= 2500ms` 的运行，在空闲 `>= 2200ms` 后触发 `agent_done`（`5s` 通知冷却）。
- **配额与地区检测：** 仅封装 `fetch`/`XHR`（错误响应读取最多 `64 KB`，正常 JSON 读取最多 `16 KB`，`15s` 冷却）；区分 IP 地区封锁（`"user location is not supported"`）与账号资格不符响应。
- **主题快照：** 带防抖（`250ms+`）的 `<html>`/`<body>` 观察器，提取颜色供 `HubThemeSnapshot` 使用。
- **顶栏控制按钮（`#agy-header-controls-btn`）：** 关闭悬浮胶囊模式时挂载于 Hub 顶栏按钮旁。
- **内联麦克风测试器（`#agy-mic-tester-card`）：** 实时 `AudioContext` `AnalyserNode` 电平表 + `MediaRecorder`（`audio/webm;codecs=opus`，回退 `audio/webm`），**10s 自动停止**并支持回放。
- **相册附件项：** 向上传菜单注入 `"Photos & Gallery"`，临时设置 `accept="image/*"` 持续 `300–350ms`。
- **侧滑返回项目手势：** 捕获阶段触摸监听（`dx >= 85px`，`dt <= 650ms`，忽略 `clientX < 28px` 系统边缘返回区域以及输入框/代码/diff 区域）。
- **图片粘贴（`buildPasteImageJs`）：** 解码 Base64 → `File` → `DataTransfer` → 派发 `ClipboardEvent('paste')`。

---

## 5. 文件处理、分享收件箱与 WebView 弹窗

### 限制与图片缩放（`AntigravityFileHelper.kt`）
- **Base64 / `blob:` 下载上限：** `25 MB`（按 64 KB 分块流式处理）。
- **本地 HTTP 下载上限：** `250 MB`。
- **粘贴图片上限：** `15 MB`；超过 `2048px` 的非 GIF 图片缩放到 `2048px`（低内存设备为 `1536px`，JPEG q90）。
- **文件名安全：** 解码 RFC 5987 `filename*=...`，保留 Unicode/RTL，移除路径穿越与控制字符，最长 `120` 字符，保留 `.tar.zst` 的唯一后缀 ` (1)`..` (9999)`。
- **魔数 MIME 修复：** 识别 PDF、PNG、JPEG、GIF、WebP、ZIP、ZST、GZIP、SVG、HTML；移除多余的 `.bin` 后缀。
- **下载回退链：** 公共 `Downloads/`（有写入权限时）→ Android 10+ `MediaStore.Downloads`（`IS_PENDING=1→0`）→ 应用外部 `Downloads/`。
- **分享菜单（`TermuxOpenReceiver.java`）：** 将分享文件保存到 `~/storage/shared/Download/AntigravityInbox/`（无公共访问权限时为 `~/inbox/`）。`ContentProvider` 校验文件/存储根目录下的规范路径，并强制属性文件为只读。

### 弹窗 WebView 安全（`WebViewPopupHelper.kt`）
- 尺寸 `94% × 88%`，含 `Browser` + `✕` 工具栏；`allowFileAccess=false`、`allowContentAccess=false`、`MIXED_CONTENT_NEVER_ALLOW`，剥离 `; wv)` / `Version/4.0 `。
- 将可信 Hub URI 路由回主 WebView；阻止非 `http`/`https`/`about` 协议；允许 OAuth/插件弹窗（`linear.app`、`github.com`、`slack.com`、`notion.so`、`figma.com`、`vercel.com`、`gitlab.com`、`atlassian.com`、`jira.com`、`accounts.google.com`、`apis.google.com`）。

---

## 6. 空闲休眠、唤醒锁、通知、快捷磁贴与主题同步

- **空闲休眠（`AntigravityBackgroundController.kt`）：** 当满足 `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes`（默认 `15 min`）时，同时停止本地 Hub **与** Xray 代理。轮询间隔：远程模式 `60s`，前台空闲 `30s` / 前台忙碌 `5s`，后台已停止 `60s`/`120s`，后台等待 `min(60s, remaining)`。
- **唤醒锁：** 自动唤醒锁（`auto_cpu_wakelock`，默认 `true`）仅在 Agent 忙碌时持有 `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF`；手动唤醒锁（`cpu_wakelock`，默认 `false`）相互独立。
- **通知（`AntigravityNotifier.kt`）：** 单一通知渠道 `antigravity_agent_done`（`IMPORTANCE_HIGH`，开启震动）；任务完成使用轮换 ID `4402..4417`，登录 URL 使用 ID `4418`（忽略开关）。
- **快捷设置磁贴：**
  - `AntigravityTileService`（`Antigravity Hub`）—— 启动应用或发送 `ACTION_STOP_SERVICE`。
  - `AntigravityProxyTileService`（`Antigravity Proxy`）—— 切换 Xray 代理（`startWithFailover`），若缺少核心或配置则打开控制中心。
- **主题同步（`HubThemeSnapshot.kt`）：** 根据 `surfaceBg` 亮度（`<0.5`）推导 `isDark`；强制保证对比度（主文本 `>=7.0`，次文本 `>=4.5`，强调色色度 `>=35` 否则回退 `#3B82F6`）。
- **Android 13+ 主题图标：** 在两套自适应图标 XML 中通过 `<monochrome>` 接入 `ic_antigravity_monochrome.xml`。
- **资源监控：** 应用 PSS MB、Hub RSS MB（`/proc/<hub.pid>/status`）、缓存的 `agy --version`（2s 超时）。
