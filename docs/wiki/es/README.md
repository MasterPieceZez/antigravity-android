# Wiki de Antigravity for Android (Español)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | **Español** | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

Bienvenido a la wiki de documentación completa de **Antigravity for Android** (`com.agy.os`), una aplicación independiente y no oficial que ejecuta **Google Antigravity (`agy`)** de forma nativa en Android sin root ni PRoot.

## Capítulos

1. **[01 — Arquitectura e instalación](01-Architecture-and-Setup.md)**
   Cómo funcionan juntos el entorno Termux integrado, `agy --hub`, `start_hub.sh` y `LocalBridgeServer`, además de la instalación nueva, la compatibilidad híbrida experimental `arm7` (kernel de 64 bits / ROM de 32 bits) y la migración desde el Termux estándar.
2. **[02 — Interfaz, Centro de control y terminal](02-UI-Control-Center-and-Terminal.md)**
   WebView a pantalla completa, `AntigravityJsBridge`, Centro de control, píldora flotante adaptable, accesos rápidos (Quick Settings), terminal integrada con múltiples pestañas, bandeja de entrada del menú Compartir, micrófono/STT, notificaciones, suspensión por inactividad e icono monocromático de Android 13+.
3. **[03 — Proxy V2Ray y Hub remoto](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Proxy Xray-core integrado (sin `VpnService`), protocolos compatibles, formato de outbound plano de `Xray-core v26.12.22+`, suscripciones, escaneo QR, interruptores de enrutamiento por componente, pruebas de latencia y Hubs remotos/LAN/Tailscale/SSH/Google Remote Control.
4. **[04 — Cuentas, copias de seguridad y actualizaciones](04-Accounts-Backup-and-Updates.md)**
   Cambio multicuenta cifrado y conmutación por cuota, copias de seguridad y restauración sin conexión `.tar.zst` (`zstd 1.5.7`), `InAppUpdater` con verificación `SHA256SUMS.txt`, canal beta y omisión experimental de elegibilidad regional.
5. **[05 — Idiomas, seguridad y diagnóstico](05-Languages-Security-and-Diagnostics.md)**
   Los 9 idiomas compatibles, motor BiDi/RTL inteligente, bloqueo de aplicación (biométrico/PIN/patrón), arquitectura de seguridad, reporte de errores cifrado y opcional (`bugs.plazix.xyz`) y pasos habituales para la solución de problemas.

## Enlaces relacionados
- [README principal](../../../README.md)
- [Política de privacidad y reporte de errores](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [Todos los idiomas de la wiki](../README.md)
