# Antigravity for Android

[English](README.md) | [فارسی](README.fa.md) | [العربية](README.ar.md) | [עברית](README.he.md) | **Español** | [Русский](README.ru.md) | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

Una aplicación independiente y no oficial para Android de **Google Antigravity (`agy`)**. Incluye el entorno Linux de Termux dentro de un único APK (`com.agy.os`), ejecuta `agy --hub` localmente sin root ni PRoot y abre la interfaz web de Antigravity en un WebView a pantalla completa.

> No está afiliada con Google LLC ni con el proyecto Termux.
>
> **Wiki de documentación completa:** [Explorar la wiki (los 9 idiomas)](docs/wiki/README.md) · [Wiki en español](docs/wiki/es/README.md)

## Vista previa

![Vista previa de la interfaz de Antigravity for Android](docs/preview.png)

## Qué incluye

- **Entorno Linux independiente (`com.agy.os`):** integra el bootstrap de Termux, el servicio en primer plano y la terminal con múltiples pestañas en un solo APK; se instala sin conflictos junto al Termux estándar.
- **WebView del Hub a pantalla completa + Hubs remotos:** ejecuta `agy --hub` localmente (`localhost:4400`) o se conecta a Hubs remotos/personalizados (LAN, Tailscale, túnel SSH, Google Remote Control) con ventanas emergentes de OAuth/complementos, autenticación HTTP Basic, avisos de SSL autofirmado, emparejamiento por QR, entrada de micrófono y cargas/descargas nativas (RFC 5987 + reparación MIME mediante magic bytes).
- **Proxy V2Ray / Xray-core integrado (sin `VpnService`):** compatible con `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6), `VMess`, `Trojan` y `Shadowsocks` (incluido SIP002), URLs de suscripción en texto plano/Base64 (hasta 40 perfiles), escaneo de QR, JSON sin procesar de Xray, pruebas de latencia y ordenamiento por nodo más rápido, compatibilidad con outbounds planos de `Xray-core v26.12.22+`, interruptores de enrutamiento por componente (Hub, Descargas y actualizaciones, WebView, Terminal) y un acceso rápido de Proxy en los Ajustes rápidos.
- **9 idiomas + BiDi/RTL inteligente:** traducción completa de la interfaz de Android y de la interfaz web del Hub en **inglés (`en`), persa (`fa`), árabe (`ar`), hebreo (`he`), español (`es`), ruso (`ru`), turco (`tr`), hindi (`hi`) y chino simplificado (`zh-CN`)**, fuente **Vazirmatn** sin conexión y bloqueo estricto LTR para bloques de código, diffs, vistas previas JSON y terminales.
- **Cambio multicuenta y conmutación por error:** instantáneas cifradas de credenciales en Android Keystore con conmutación automática entre cuentas guardadas cuando se agota la cuota.
- **Bloqueo de aplicación y privacidad:** bloqueo biométrico, PIN numérico o patrón 3×3, retardo de bloqueo automático configurable y privacidad en aplicaciones recientes (`FLAG_SECURE`).
- **Centro de control y píldora flotante:** Centro de control en acordeón con tema adaptado al Hub, accesos rápidos (Quick Settings), suspensión por inactividad del Hub / wake lock automático, notificaciones de finalización del agente y bandeja de entrada del menú Compartir (`~/inbox` o `Download/AntigravityInbox`).
- **Terminal integrada con múltiples pestañas:** acciones Pegar/Limpiar, teclas adicionales (`ESC`, `TAB`, `CTRL`/`ALT` fijas, flechas y símbolos) y controles de zoom de fuente.
- **Copia de seguridad sin conexión y migración desde Termux:** incluye `zstd 1.5.7` para copias `.tar.zst` selectivas o completas, comprobación de integridad con `zstd -t`, restauración con reparación de permisos `0755` y migración desde instalaciones estándar de Termux.
- **Actualizador integrado:** URLs fijadas de lanzamientos de GitHub, verificación `SHA256SUMS.txt`, canal beta opcional y actualizaciones ligeras `lite` que conservan tu entorno Linux.
- **Reporte de errores cifrado y opcional:** estrictamente **desactivado por defecto**, aviso único, vista previa exacta en JSON con interruptores, censura profunda de datos sensibles y cifrado `RSA-OAEP-256 + AES-256-GCM` (`https://bugs.plazix.xyz/v1/report`, sin registro de IP y eliminación automática a los 14 días). Consulta [`docs/PRIVACY.md`](docs/PRIVACY.md).
- **Icono temático de Android 13+:** compatibilidad con icono de lanzador adaptativo monocromático.
- **Compatibilidad híbrida experimental `arm7`:** APK `armeabi-v7a` para teléfonos económicos con **kernel AArch64 de 64 bits y ROM Android de 32 bits** (`zygote32` / `armv8l`), mediante `glibc 2.44` aislado + `agy.va39`.

## Instalación

### Instalación nueva
1. Descarga el APK adecuado desde [Releases](https://github.com/MasterPieceZez/antigravity-android/releases):
   - **Teléfonos estándar de 64 bits:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (recomendado)
   - **Emuladores x86_64 / Chromebooks:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **Teléfonos experimentales con ROM de 32 bits + kernel de 64 bits (p. ej., Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (consulta la [Wiki de Arquitectura e Instalación](docs/wiki/es/01-Architecture-and-Setup.md))
   - **Actualización local (conserva tu entorno):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. Abre la aplicación, concede los permisos opcionales si se solicitan y toca **Instalar Antigravity automáticamente**.

### Migrar desde una instalación existente de Termux
En tu aplicación Termux actual, ejecuta:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Luego abre Antigravity y elige **Importar copia / Migrar desde Termux (.tar.zst)**. Las rutas del archivo se reasignan automáticamente a `com.agy.os`.

## Wiki de documentación

| Tema | Descripción |
|---|---|
| [Inicio de la wiki](docs/wiki/es/README.md) | Resumen y navegación rápida |
| [01 — Arquitectura e instalación](docs/wiki/es/01-Architecture-and-Setup.md) | Arquitectura interna, `com.agy.os`, instalación nueva, híbrido `arm7`, migración desde Termux |
| [02 — Interfaz, Centro de control y terminal](docs/wiki/es/02-UI-Control-Center-and-Terminal.md) | WebView, Centro de control, píldora flotante, terminal, accesos rápidos, notificaciones |
| [03 — Proxy V2Ray y Hub remoto](docs/wiki/es/03-V2Ray-Proxy-and-Remote-Hub.md) | Proxy Xray-core, interruptores de enrutamiento, suscripciones, Hubs LAN/Tailscale/SSH |
| [04 — Cuentas, copias de seguridad y actualizaciones](docs/wiki/es/04-Accounts-Backup-and-Updates.md) | Keystore multicuenta, copias/restauraciones `.tar.zst`, `InAppUpdater` |
| [05 — Idiomas, seguridad y diagnóstico](docs/wiki/es/05-Languages-Security-and-Diagnostics.md) | 9 idiomas, RTL/BiDi, bloqueo de aplicación, reporte de errores cifrado, solución de problemas |

## Notas de seguridad
- El puente local en `127.0.0.1:4401` valida los encabezados `Origin` y exige un token aleatorio único por instalación en `~/.agy_bridge/bridge.token` (`0600`).
- `network_security_config.xml` exige HTTPS para los dominios de Google Remote Control, OAuth y GitHub, y permite HTTP únicamente para `localhost`/`127.0.0.1` y Hubs LAN/Tailscale/SSH configurados por el usuario (mostrando una advertencia en la app para URLs remotas sin HTTPS). El acceso `file://` en WebView está deshabilitado.
- El reporte opcional de errores está **desactivado por defecto**, puede previsualizarse antes de enviarse, censura datos sensibles en profundidad y se cifra de extremo a extremo (`RSA-OAEP-256 + AES-256-GCM`). Consulta [`docs/PRIVACY.md`](docs/PRIVACY.md).

## Apoyo y donaciones

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **Red:** TON (The Open Network)
- **Activo:** Gram (`GRAM`)
- **Dirección de billetera:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## Licencia
- **GPL-3.0**, derivado (fork) de [termux/termux-app](https://github.com/termux/termux-app).
- Construido con asistencia de IA y probado en hardware real (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36 y dispositivo de referencia híbrido `arm7` Samsung Galaxy A13 `SM-A137F`).
