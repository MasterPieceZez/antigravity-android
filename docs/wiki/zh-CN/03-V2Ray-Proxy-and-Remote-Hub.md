# 03 — V2Ray 代理与远程 Hub（完整参考）

[← 界面、控制中心与终端](02-UI-Control-Center-and-Terminal.md) | [Wiki 首页](README.md) | [下一章：账号、备份与更新 →](04-Accounts-Backup-and-Updates.md)

![V2Ray / 代理面板](../assets/zh-CN/03-proxy.webp)

## 1. 内置 V2Ray / Xray-Core 代理（无需 `VpnService`）

由 **`AntigravityProxyConfig.kt`**、**`AntigravityProxyManager.kt`** 与 **`AntigravityProxyTileService.kt`** 实现。在应用本地运行 Xray-core 二进制（`~/.agy_proxy/xray`），不占用 Android 的 `VpnService` 插槽，因此其他应用与系统 VPN 均不受影响。

### 端口、路径、环境变量与偏好设置键
- **本地 SOCKS5 入站：** `127.0.0.1:20808`（`DEFAULT_SOCKS_PORT`，`auth: "noauth"`，`udp: true`）
- **本地 HTTP 入站：** `127.0.0.1:20809`（`DEFAULT_HTTP_PORT`）
- **双入站流量嗅探：** `enabled: true`，`destOverride: ["http","tls","quic"]`，`routeOnly: true`
- **`~/.agy_proxy/` 下的文件：** `xray`（大小 `> 100 KB` 视为已安装，`0755`）、`config.json`（`0600`）、`xray.log`（`0600`）、`xray.pid`、`version`、可选 `geoip.dat` / `geosite.dat`
- **Xray 子进程环境：** `XRAY_LOCATION_ASSET=$PROXY_DIR`、`GOMEMLIMIT=48MiB`、`GOGC=50`
- **Keystore 加密：** 通过 `ResilientCredentialCipher` 使用别名 `antigravity_proxy_profiles_v1`
- **SharedPreferences（`antigravity_prefs`）：** `agy_proxy_enabled`（`false`）、`agy_proxy_active_id`、`agy_proxy_profiles_enc`、`agy_proxy_scope_hub`（`true`）、`agy_proxy_scope_downloads`（`true`）、`agy_proxy_scope_webview`（`true`）、`agy_proxy_scope_terminal`（`false`）、`agy_proxy_last_sub_url`（`""`）

### 限制与超时
- **`MAX_PROFILES = 40`**（在添加、持久化、导出、导入、订阅合并时强制限制）
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`**（`connect 8s`，`read 15s`，跟随重定向）
- **Xray 发布标签查询：** `connect 6s`，`read 8s`（回退常量：`v26.11.9`）
- **下载连接：** `connect 10s`，`read 30s`，最多 `5` 次重定向（HTTPS 白名单：`github.com`、`api.github.com`、`objects.githubusercontent.com`、`release-assets.githubusercontent.com`、`github-releases.githubusercontent.com`）
- **二进制版本探测：** `xray version`，超时 `5s`
- **启动端口绑定等待：** `35 × 100ms`（`3.5s`）轮询 `127.0.0.1:20809`
- **停止流程：** `SIGTERM`（校验 `/proc/<pid>/cmdline` 包含 `"xray"`），等待 `3 × 50ms`，随后 `SIGKILL`
- **当前节点 HTTP 延迟测试（`testLatencyMs`）：** 经由 `127.0.0.1:20809` 请求 `GET https://www.gstatic.com/generate_204`（`5s` 超时，HTTP `200..399`）
- **批量 TCP 延迟测试（`testAllProfilesLatencyAndPickFastest`）：** 原始 TCP `Socket.connect`，使用 `Semaphore(6)`，`3s` 超时（**不**测试完整 TLS/REALITY 握手）；不可达标记 `-2L`，未测试标记 `-1L`

### 支持的 URI 协议方案
- **`vless://`** — 默认端口 `443`，`encryption` 默认 `"none"`，可选 `flow`，默认 security `"none"`
- **`vmess://`** — Base64 JSON（`add`、`port`、`id`、`aid`、`scy`、`ps`、`net`、`tls`、`sni`、`host`、`path`、`alpn`、`fp`）
- **`trojan://`** — 默认端口 `443`，密码取自 userInfo，默认 security `"tls"`
- **`ss://`** — 支持 SIP002（`base64(method:password)@host:port` 或明文，支持密码内含 `@`）与旧版 `base64(method:password@host:port)`；支持 IPv6 `[host]:port`；忽略 `?plugin=...`
- **原始 Xray JSON** — 仅支持直接粘贴（必须以 `{` 开头且包含非空 `outbounds[]`）

### 传输方式与安全块（`buildStreamSettings`）
- **安全层：** `tls`（`serverName`、`fingerprint`、`alpn[]`、`allowInsecure`）与 `reality`（`serverName`、`fingerprint` 默认 `"chrome"`、`publicKey`/`pbk`、`shortId`/`sid`、`spiderX`/`spx`、`mldsa65Verify`/`pqv`）
- **传输层：** `tcp`/`raw`（`headerType=http`）、`ws`（`path`、独立 `host`）、`grpc`（`serviceName`、`authority`、`multiMode`）、`httpupgrade`（`path`、`host`）、`xhttp`/`splithttp`（`path`、`host`、`mode`、JSON `extra`）、`http`/`h2`（`path`、逗号分隔的 `host[]`）
- **默认 DNS（分享链接配置）：** `https://1.1.1.1/dns-query`、`https://8.8.8.8/dns-query`、`localhost`（`queryStrategy: "UseIPv4"`）

### 扁平 Outbound 设置与旧版 JSON 自动展平
- 分享链接解析器直接输出**扁平化 `settings`**（兼容新版 `Xray-core v26.12.22+`）：
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`**（在 `buildFullXrayConfigJson` 中自动运行）会将旧版 `settings.vnext[0].users[0]`（`vless`/`vmess`）与 `settings.servers[0]`（`trojan`/`shadowsocks`）展平为扁平 `settings`。
- **`ensurePrivateBypassRouting()`** 在已有 `routing.rules` 顶部前置回环直连规则（`127.0.0.0/8`、`::1/128` → `direct`），若无规则则创建完整私有网段绕过规则（`127/8`、`::1/128`、`10/8`、`172.16/12`、`192.168/16`）。

### Xray-Core 下载与本地导入
- 优先下载 `Xray-android-arm64-v8a.zip` 或 `Xray-android-amd64.zip` 及其 `.dgst`；解压前校验 `SHA2-256 = <64 hex>`（不匹配抛出 `SecurityException`）。
- **手动导入（`importCoreFromUri`）：** 接受 `.zip`（`PK`）或裸 ELF（`\x7fELF`），通过 `xray version` 探测版本。
- **`armeabi-v7a`（`arm7`）限制：** `XTLS/Xray-core` 未发布 `android-arm32` 归档包，因此 `selectXrayAssetName` 返回 `null`。

### 订阅（支持与不支持项）
- **支持：** `http://` 与 `https://` URL，纯文本 URI 列表**或** Base64 编码的 URI 列表（标准或 URL-safe Base64），按去除首尾空格后的 URI 自动去重（最多 40 个配置），记住上次订阅地址。
- **不支持：** `hysteria2://`、`tuic://`、`wireguard://`、`socks://`、`ssr://`、Clash/Mihomo YAML、Sing-box JSON、SIP008 JSON、订阅响应体内的原始 Xray JSON、超过 `2 MiB` 的内容，以及自动后台刷新。

### `ProxyRoutingScope` 与故障转移
- **`hubEnabled`（`true`）：** 向 `agy --hub` 注入 `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy`（`http://127.0.0.1:20809`）、`ALL_PROXY`/`all_proxy`（`socks5h://127.0.0.1:20808`）及 `NO_PROXY`/`no_proxy`（`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`）。
- **`downloadsEnabled`（`true`）：** 通过 `getJavaNetProxy` 分流 CLI 安装器、Xray 下载器与 `InAppUpdater`。
- **`webViewEnabled`（`true`）：** 使用 AndroidX `ProxyController`（`127.0.0.1:20809`，绕过 `<-loopback>`、`localhost`、`127.0.0.1`、`[::1]`、RFC1918 网段）。
- **`terminalEnabled`（`false`）：** 在**新建**的内置终端标签页中导出代理环境变量。
- **故障转移（`startWithFailover`）：** 若当前节点失败且 `profiles.size > 1`，批量测试其余节点并尝试最快节点一次。`lifecycleMutex` 保护 `start()`、下载替换与导入替换。

---

## 2. 远程 / 自定义 Hub（`RemoteHubController.kt`、`RemoteHubProfileStore.kt`）

![远程 / 自定义 Hub 对话框](../assets/zh-CN/04-remote-hub.webp)

- **配置存储：** `antigravity_prefs` / `remote_hub_profiles_json`，**`MAX_PROFILES = 20`**（`{id, name, url, lastUsedAt}`），按 `id` 或忽略大小写的 `url` 去重，按 `lastUsedAt` 降序排列。
- **URL 规范化（`normalizeCustomHubUrl`）：** 接受 `http://`/`https://` 或裸 `host:port[/path]`（匹配 `^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`，自动补全 `http://`），端口 `1..65535`，保留 `#t=` 令牌片段。
- **Google Remote Control：** `https://antigravity.google.com/`（严格 HTTPS，允许在 WebView 内访问 Google 认证域名，绝不自动保存为自定义配置，绝不允许绕过自签名 SSL）。
- **局域网暴露（`expose_hub_lan`）：** 启动本地 Hub 时设置 `ANTIGRAVITY_CDE=true`，并解锁 **Show LAN QR**（将 `http://<lanIp>:4400/[#<fragment>]` 编码为 `560×560` ZXing 二维码）。
- **扫码配对：** 对话框打开时扫描会自动填入 URL 输入框；关闭时则提示保存并连接。
- **端点探测与源校验（`probeHubEndpoint`，4s 超时）：** 发送 `GET`（`100..599` 视为可达）及 `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat`；若返回 HTTP `401`/`403` 且缺少 `Access-Control-Allow-Origin` / `WWW-Authenticate`，会警告 `ORIGIN_BLOCKED`（需设置 `ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`）。缺少 `/#t=` 令牌时也会弹出提醒。
- **HTTP Basic Auth：** 先检查 `WebViewDatabase` 已保存凭据；弹出适配主题的用户名/密码对话框；**Clear saved logins** 在确认后清空 `WebViewDatabase`。
- **自签名 SSL 批准：** 除非同时满足以下全部条件，否则取消加载：非 Google 自定义 Hub、URL 非空、非 Google 认证/Remote Control URL、满足 `isTrustedHubUri(url)`。批准记录**仅保存在当前会话内存中**（`sessionApprovedSslKeys`，键为 `"$origin#${error.primaryError}"`）。
- **明文 HTTP 警告：** 每当连接到非 `localhost`、`127.0.0.1` 或 `::1` 的 `http://` 主机时，弹出非阻塞的 `Toast.LENGTH_LONG` 警告。
