# 03 — V2Ray 代理与远程 Hub

[← 界面、控制中心与终端](02-UI-Control-Center-and-Terminal.md) | [Wiki 首页](README.md) | [下一章：账号、备份与更新 →](04-Accounts-Backup-and-Updates.md)

## 内置 V2Ray / Xray-Core 代理（无需 `VpnService`）

相关实现位于 **`AntigravityProxyConfig.kt`**、**`AntigravityProxyManager.kt`** 与 **`AntigravityProxyTileService.kt`**。

与系统 VPN 应用不同，本代理运行一个**应用内本地 Xray-core 进程**（`~/.agy_proxy/xray`），不会占用 Android 的 `VpnService` 通道。你的其他应用与系统 VPN 可继续正常使用，不受影响。

### 支持的协议与传输方式
- **`VLESS`** — TCP、WebSocket（支持独立 WS `host`）、gRPC、XHTTP、REALITY、TLS、IPv6。
- **`VMess`** — 标准 `vmess://` Base64 JSON 配置。
- **`Trojan`** — TLS/WS/gRPC/TCP。
- **`Shadowsocks`** — 标准格式及 SIP002（支持密码中包含 `@`）。
- **原始 Xray JSON** — 可直接粘贴自定义 Xray outbound 或完整 JSON 配置。

### `Xray-core v26.12.22+` 兼容性
- `V2RayConfigBuilder` 会为全部 4 种协议生成**扁平化 outbound `settings`**（兼容已移除旧版 `vnext`/`servers` 包装结构的 `Xray-core v26.12.22+`）。
- 旧版自定义 JSON 配置会被安全地**自动扁平化**，且 WebSocket `host` 会独立写入。
- 下载的 Xray 压缩包在解压前都会根据上游 `SHA2-256` 摘要文件完成校验。

### 添加与管理配置
- **单个 URI / 原始 JSON：** 粘贴 `vless://`、`vmess://`、`trojan://`、`ss://` 或原始 JSON。
- **二维码扫描：** 直接调用相机扫码导入。
- **订阅链接：** 支持 `http://` 与 `https://`（支持跟随重定向，若已启用代理则会通过当前代理拉取），同时兼容**明文 URI 列表**与 **Base64 编码**列表。
  - 最多支持 **40 个配置**（`MAX_PROFILES = 40`），自动去重，并通过单次加密 Keystore 批量写入保存。
  - 会记住上次使用的订阅链接，方便快捷重新导入。
  - *暂不支持：* Clash/Mihomo YAML 或 Sing-box JSON 订阅，以及后台自动定时刷新。
- **延迟测试与排序：** 测试当前或已保存节点的延迟，并按最低延迟排序。
- **生命周期安全：** 使用互斥锁保护启停流程，避免竞态条件与残留的孤儿 `xray` 进程；在恢复备份前也会自动强制停止 Xray。

### 按组件分流开关（`ProxyRoutingScope`）
你可以仅对 Antigravity 中需要代理的部分启用分流：
- **Hub（`hubEnabled`）：** 向 `agy --hub` 传入代理环境变量（`HTTP_PROXY`、`HTTPS_PROXY`、`ALL_PROXY`、`NO_PROXY`）。
- **下载与更新（`downloadsEnabled`）：** 让 CLI 安装器、Xray-core 下载器及 `InAppUpdater` APK 下载走代理。
- **WebView（`webViewEnabled`）：** 通过 AndroidX `ProxyController` 仅对应用内的 WebView 应用代理设置。
- **终端（`terminalEnabled`）：** 在新建的内置终端会话中导出代理环境变量（默认 `false`）。

`NO_PROXY` 始终绕过 `localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`。

### `armeabi-v7a`（`arm7`）说明
`XTLS/Xray-core` 目前仅发布 `Xray-android-arm64-v8a.zip` 与 `Xray-android-amd64.zip`（暂无 `android-arm32` 包），因此内置 Xray 代理暂不可用于 `armeabi-v7a` 设备。

---

## 远程 / 自定义 Hub（`RemoteHubController.kt`、`RemoteHubProfileStore.kt`）

可将全屏 Android 界面连接到运行在其他设备（电脑、VPS、家庭实验室或 Google Remote Control）上的 Hub：
- **本地 Hub（默认）：** 手机内部的 `http://localhost:4400`。
- **Google Remote Control：** `https://antigravity.google.com/`（强制 HTTPS，支持在 WebView 内完成 Google OAuth 登录）。
- **自定义远程 Hub：** 局域网（`192.168.x.x:4400`）、Tailscale IP/MagicDNS、反向代理（`https://hub.example.com`）或 SSH 隧道（`http://localhost:4400`）。
- **保存多个配置：** 可为多个远程 Hub 地址添加标签保存，一键切换。
- **二维码配对：** 直接调用相机扫描 Hub URL。
- **局域网暴露开关：** 启动本地 Hub 时可选设置 `ANTIGRAVITY_CDE=true`，允许同一局域网下的其他设备访问。
- **认证与 SSL：** 支持 HTTP 基本认证质询，以及针对自定义非 Google Hub 的自签名 HTTPS 证书按会话显式确认提示。非 HTTPS 的远程 URL 会显示明确的安全警告。
- **诊断集成：** 当前活动的远程/自定义 Hub 状态会自动体现在 **View Hub Logs**（查看 Hub 日志）和**错误报告**中。
