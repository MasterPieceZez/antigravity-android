# Antigravity for Android

[English](README.md) | [فارسی](README.fa.md) | [العربية](README.ar.md) | [עברית](README.he.md) | [Español](README.es.md) | [Русский](README.ru.md) | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | **简体中文**

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

**Google Antigravity (`agy`)** 的非官方独立 Android 客户端。它将 Termux Linux 环境内置在单个 APK（`com.agy.os`）中，无需 root 或 PRoot 即可在本地运行 `agy --hub`，并通过全屏 WebView 打开 Antigravity Web 界面。

> 本项目与 Google LLC 或 Termux 项目无任何关联。
>
> **完整文档 Wiki：** [浏览 Wiki（全部 9 种语言）](docs/wiki/README.md) · [简体中文 Wiki](docs/wiki/zh-CN/README.md)

## 预览

![Antigravity for Android UI 预览](docs/preview.png)

## 核心特性

- **独立 Linux 环境（`com.agy.os`）：** 将 Termux bootstrap、前台服务与多标签页终端整合进单个 APK，可与原版 Termux 共存安装。
- **全屏 Hub WebView 与远程 Hub：** 可运行本地 `agy --hub`（`localhost:4400`），或连接远程/自定义 Hub（局域网、Tailscale、SSH 隧道、Google Remote Control），支持 OAuth/插件弹窗、HTTP 基本认证、自签名 SSL 证书确认提示、扫码配对、麦克风输入以及原生上传/下载（支持 RFC 5987 文件名解码与魔数 MIME 修复）。
- **内置 V2Ray / Xray-core 代理（无需 `VpnService`）：** 支持 `VLESS`（REALITY / XHTTP / gRPC / WS / TCP / IPv6）、`VMess`、`Trojan` 及 `Shadowsocks`（含 SIP002），支持明文/Base64 订阅链接（最多 40 个配置）、扫码导入、原始 Xray JSON、延迟测试与最快节点排序、兼容 `Xray-core v26.12.22+` 扁平化 outbound 格式，提供按组件分流开关（Hub、下载与更新、WebView、终端）以及快捷设置代理磁贴。
- **9 种语言 + 智能 BiDi/RTL：** 完整覆盖 Android 界面与 Hub 界面的 **English（`en`）、فارسی（`fa`）、العربية（`ar`）、עברית（`he`）、Español（`es`）、Русский（`ru`）、Türkçe（`tr`）、हिन्दी（`hi`）以及简体中文（`zh-CN`）** 翻译，内置离线 **Vazirmatn** 字体，并对代码块、diff、JSON 预览和终端严格锁定 LTR 方向。
- **多账号切换与故障转移：** 基于 Android Keystore 加密存储凭证快照，支持在已保存账号间于配额耗尽时自动故障转移。
- **应用锁与隐私保护：** 支持生物识别、数字 PIN 或 3×3 图案解锁，可配置自动锁定延迟，并提供最近任务隐私保护（`FLAG_SECURE`）。
- **控制中心与悬浮胶囊：** 采用与 Hub 配色同步的折叠面板式控制中心，提供快捷设置磁贴、空闲 Hub 休眠/自动唤醒锁、智能体任务完成通知，以及系统分享收件箱（`~/inbox` 或 `Download/AntigravityInbox`）。
- **内置多标签页终端：** 支持粘贴/清屏操作、扩展按键栏（`ESC`、`TAB`、粘滞 `CTRL`/`ALT`、方向键、常用符号）以及字体缩放控制。
- **离线备份与 Termux 迁移：** 内置 `zstd 1.5.7`，支持选择性或完整 `.tar.zst` 备份、`zstd -t` 完整性校验、恢复时自动修复 `0755` 可执行权限，以及迁移原版 Termux 环境。
- **应用内更新：** 固定 GitHub Release 下载地址、强制 `SHA256SUMS.txt` 校验、可选加入 beta 渠道，以及保留现有 Linux 环境的轻量 `lite` 更新包。
- **可选加密错误报告：** 严格**默认关闭**，仅在首次提示一次，发送前提供精确的 JSON 预览与开关、深度脱敏处理，并通过 `RSA-OAEP-256 + AES-256-GCM` 端到端加密上传（`https://bugs.plazix.xyz/v1/report`，不记录 IP，14 天后自动删除）。详见 [`docs/PRIVACY.md`](docs/PRIVACY.md)。
- **Android 13+ 主题图标：** 支持单色自适应桌面图标。
- **实验性 `arm7` 混合架构支持：** 面向搭载 **64 位 AArch64 内核与 32 位 Android ROM**（`zygote32` / `armv8l`）入门级机型的 `armeabi-v7a` APK，使用隔离的 `glibc 2.44` + `agy.va39` 运行。

## 安装与设置

### 全新安装
1. 从 [Releases](https://github.com/MasterPieceZez/antigravity-android/releases) 下载对应架构的 APK：
   - **主流 64 位手机：** `AntigravityStandalone-v<version>-arm64-v8a.apk`（推荐）
   - **x86_64 模拟器 / Chromebook：** `AntigravityStandalone-v<version>-x86_64.apk`
   - **实验性 32 位 ROM + 64 位内核手机（如 Galaxy A13 `SM-A137F`）：** `AntigravityStandalone-v<version>-armeabi-v7a.apk`（详见[架构与安装 Wiki](docs/wiki/zh-CN/01-Architecture-and-Setup.md)）
   - **覆盖升级（保留现有环境）：** `AntigravityUpdate-v<version>-universal-lite.apk`
2. 打开应用，按需授予可选权限，然后点击 **Install Antigravity Automatically**（自动安装 Antigravity）。

### 从现有 Termux 迁移
在现有的 Termux 应用中运行以下命令：
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
随后打开 Antigravity 并选择 **Import Backup / Port Termux (.tar.zst)**。压缩包内的路径会自动重映射至 `com.agy.os`。

## 文档 Wiki

| 主题 | 说明 |
|---|---|
| [Wiki 首页](docs/wiki/zh-CN/README.md) | 总览与快速导航 |
| [01 — 架构与安装](docs/wiki/zh-CN/01-Architecture-and-Setup.md) | 内部机制、`com.agy.os`、全新安装、`arm7` 混合模式、Termux 迁移 |
| [02 — 界面、控制中心与终端](docs/wiki/zh-CN/02-UI-Control-Center-and-Terminal.md) | WebView、控制中心、悬浮胶囊、终端、磁贴、通知 |
| [03 — V2Ray 代理与远程 Hub](docs/wiki/zh-CN/03-V2Ray-Proxy-and-Remote-Hub.md) | Xray-core 代理、分流开关、订阅、局域网/Tailscale/SSH Hub |
| [04 — 账号、备份与更新](docs/wiki/zh-CN/04-Accounts-Backup-and-Updates.md) | Keystore 多账号、`.tar.zst` 备份/恢复、`InAppUpdater` |
| [05 — 多语言、安全与诊断](docs/wiki/zh-CN/05-Languages-Security-and-Diagnostics.md) | 9 种语言、RTL/BiDi、应用锁、加密错误报告、故障排查 |

## 安全说明
- 监听于 `127.0.0.1:4401` 的本地桥接服务会校验 `Origin` 请求头，并要求携带每次安装随机生成的令牌（位于 `~/.agy_bridge/bridge.token`，权限 `0600`）。
- `network_security_config.xml` 对 Google Remote Control、OAuth 与 GitHub 域名强制使用 HTTPS，同时允许访问 `localhost`/`127.0.0.1` 及用户配置的局域网/Tailscale/SSH HTTP Hub（非 HTTPS 远程 URL 会弹出安全警告）。WebView 已禁用 `file://` 访问。
- 可选的错误报告功能**默认关闭**，支持发送前预览、深度脱敏与端到端加密（`RSA-OAEP-256 + AES-256-GCM`）。详见 [`docs/PRIVACY.md`](docs/PRIVACY.md)。

## 支持与捐赠

- **Daramet：** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **网络：** TON (The Open Network)
- **资产：** Gram (`GRAM`)
- **钱包地址：** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## 许可证
- **GPL-3.0**，派生自 [termux/termux-app](https://github.com/termux/termux-app)。
- 在 AI 辅助下构建，并已在真实硬件上完成测试（POCO X3 NFC、POCO X3 GT、POCO X6 PRO、Samsung Galaxy A55、Samsung Galaxy A36，以及 `arm7` 混合模式参考机型 Samsung Galaxy A13 `SM-A137F`）。
