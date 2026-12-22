# Antigravity for Android Wiki（简体中文）

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | **简体中文**

欢迎查阅 **Antigravity for Android**（`com.agy.os`）的完整文档 Wiki。这是一款非官方独立 Android 应用，无需 root 或 PRoot 即可在 Android 设备上原生运行 **Google Antigravity (`agy`)**。

## 章节目录

1. **[01 — 架构与安装](01-Architecture-and-Setup.md)**
   介绍内置 Termux 环境、`agy --hub`、`start_hub.sh` 与 `LocalBridgeServer` 的协同工作原理，以及全新安装、实验性 `arm7` 混合模式（64 位内核 / 32 位 ROM）和从原版 Termux 迁移的步骤。
2. **[02 — 界面、控制中心与终端](02-UI-Control-Center-and-Terminal.md)**
   详解全屏 WebView、`AntigravityJsBridge`、控制中心、可变形悬浮胶囊、快捷设置磁贴、内置多标签页终端、分享收件箱、麦克风/语音转文字、通知、空闲休眠与 Android 13+ 单色主题图标。
3. **[03 — V2Ray 代理与远程 Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   介绍内置 Xray-core 代理（无需 `VpnService`）、支持的协议、`Xray-core v26.12.22+` 扁平化 outbound 格式、订阅、扫码导入、按组件分流开关、延迟测试，以及远程/局域网/Tailscale/SSH/Google Remote Control Hub。
4. **[04 — 账号、备份与更新](04-Accounts-Backup-and-Updates.md)**
   说明加密多账号切换与配额故障转移、离线 `.tar.zst` 备份与恢复（`zstd 1.5.7`）、带 `SHA256SUMS.txt` 校验的 `InAppUpdater`、beta 更新渠道，以及实验性地区资格绕过功能。
5. **[05 — 多语言、安全与诊断](05-Languages-Security-and-Diagnostics.md)**
   覆盖全部 9 种支持语言、智能 BiDi/RTL 引擎、应用锁（生物识别/PIN/图案）、安全架构、可选加密错误报告（`bugs.plazix.xyz`）及常见故障排查方法。

## 相关链接
- [主 README](../../../README.md)
- [隐私与错误报告政策](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [全部 Wiki 语言](../README.md)
