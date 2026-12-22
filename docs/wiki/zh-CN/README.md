# Antigravity for Android Wiki（简体中文）

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | **简体中文**

**Antigravity for Android**（`com.agy.os`，当前源码 `v1.3.3-beta1` / `versionCode 144`，稳定版 `v1.3.2` / `versionCode 143`）的完整、经源码验证的技术与用户参考文档，涵盖**所有子系统、设置项、路径、端口、偏好设置键、限制值、错误码与边界情况**。

![Antigravity Hub 界面](../assets/zh-CN/01-hub.webp)

## 章节目录

1. **[01 — 架构与安装](01-Architecture-and-Setup.md)**
   完整包结构（`com.agy.os`）、端口（`4400`、`4401`、`20808`、`20809`）、`LocalBridgeServer` API 与安全机制、`start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`、`com.termux`→`com.agy.os` 三层修补、从冷启动到空闲休眠的精确生命周期、APK 变体、官方版与实验性 `arm7` 混合模式（`glibc 2.44` + `agy.va39` + 132 字节 ELF 探测）、`x86_64` 说明及 Termux 迁移。
2. **[02 — 界面、控制中心与终端](02-UI-Control-Center-and-Terminal.md)**
   全部 **7 个控制中心折叠面板**中的每一个按钮、开关、滑块、摘要、对话框和偏好设置键、快捷操作栏、悬浮胶囊拖拽/吸附/变形机制、内置多标签页终端（12 个扩展按键、字体缩放 `16..56`）、实体键盘快捷键、`AntigravityJsBridge`（`agent_bridge.js`、麦克风测试器、相册附件、侧滑返回项目、流恢复保护）、文件限制/魔数/分享收件箱、空闲休眠、唤醒锁、通知、快捷设置磁贴与主题同步。
3. **[03 — V2Ray 代理与远程 Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   本地 Xray-core（`20808`/`20809`，无 `VpnService`）、全部 4 种 URI 协议与传输方式及 REALITY/XHTTP/gRPC/WS 参数、SHA2-256 下载/导入流程、`v26.12.22+` 扁平 outbound 自动展平、订阅解析限制（Base64/纯文本、`MAX_PROFILES=40`、2 MiB 上限、不支持的格式）、`ProxyRoutingScope` 环境变量与 WebView `ProxyController` 规则、延迟测速与故障转移、快捷设置代理磁贴、`armeabi-v7a` 说明，以及远程/自定义 Hub URL 规则、Google Remote Control、局域网二维码配对（`ANTIGRAVITY_CDE=true`）、Basic Auth、自签名 SSL 与明文 HTTP 警告。
4. **[04 — 账号、备份与更新](04-Accounts-Backup-and-Updates.md)**
   多账号快照存储（5 个标准文件 + 递归发现）、`ResilientCredentialCipher`（`AGYENC1`/`AGYENC2` Keystore + 回退密钥）、配额故障转移触发条件/冷却时间（`30m`）、一致性校准逻辑、全部 3 种 `BackupMode`（`FULL`、`PACKAGES_ONLY`、`CONFIG_PROJECTS`）、`zstd 1.5.7` 参数与 TOCTOU SHA-256 校验、原子交换与崩溃恢复、`chmod 0755` 权限修复、Termux 迁移（`libagy_patch.so` `--tar`/`--check-tar`）、`InAppUpdater` 白名单与 `SHA256SUMS.txt` 流程、资产优先级、beta 渠道、ETag 缓存与地区资格绕过。
5. **[05 — 多语言、安全与诊断](05-Languages-Security-and-Diagnostics.md)**
   全部 9 种语言（`en`、`fa`、`ar`、`he`/`values-iw`、`es`、`ru`、`tr`、`hi`、`zh-CN`）、字符串与 JSON 键数对齐（`599`/`530`/`1018`）、`persian_bidi.js` Vazirmatn `unicode-range` 与 LTR 锁定、应用锁（`BIOMETRIC`/`PIN`/`PATTERN`、4–8 位数字、1000 轮 SHA-256、5 次失败/30s 冷却、`FLAG_SECURE`）、全部 14 项 `AndroidManifest` 权限、`network_security_config.xml`、完整加密错误报告架构（`RSA-OAEP-256+A256GCM`、全部 12 条脱敏正则、噪声过滤、指纹公式、`v1.3.3-beta1` 的 `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS`）、已知界面问题/缺陷与分步故障排查。

## 相关链接
- [主 README](../../../README.md)
- [隐私与错误报告政策](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [全部 Wiki 语言](../README.md)
