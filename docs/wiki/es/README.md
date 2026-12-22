# Wiki de Antigravity for Android (Español)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | **Español** | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

Referencia técnica y de usuario completa y verificada con el código fuente para **cada subsistema, ajuste, ruta, puerto, clave de preferencia, límite, código de error y caso extremo** de **Antigravity for Android** (`com.agy.os`, código fuente actual `v1.3.3-beta1` / `versionCode 144`, estable `v1.3.2` / `versionCode 143`).

![Interfaz de Antigravity Hub](../assets/es/01-hub.webp)

## Capítulos

1. **[01 — Arquitectura e instalación](01-Architecture-and-Setup.md)**
   Estructura completa del paquete (`com.agy.os`), puertos (`4400`, `4401`, `20808`, `20809`), API y seguridad de `LocalBridgeServer`, `start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`, parcheo de 3 capas `com.termux`→`com.agy.os`, ciclo de vida exacto desde arranque en frío hasta suspensión por inactividad, variantes de APK, modo híbrido `arm7` oficial vs. experimental (`glibc 2.44` + `agy.va39` + sonda ELF de 132 bytes), advertencia sobre `x86_64` y migración desde Termux.
2. **[02 — Interfaz, Centro de control y terminal](02-UI-Control-Center-and-Terminal.md)**
   Cada botón, interruptor, control deslizante, resumen, diálogo y clave de preferencia en los **7 acordeones del Centro de control**, barra de acciones rápidas, mecánicas de arrastre/ajuste/transformación de la píldora flotante, terminal integrada con múltiples pestañas (12 teclas adicionales, zoom de fuente `16..56`), atajos de teclado físico, `AntigravityJsBridge` (`agent_bridge.js`, probador de micrófono, adjuntar desde galería, deslizar a Proyectos, guardia de reanudación de transmisión), límites de archivos/bytes mágicos/bandeja de entrada del menú Compartir, suspensión por inactividad, wake locks, notificaciones, mosaicos de Ajustes rápidos y sincronización de tema.
3. **[03 — Proxy V2Ray y Hub remoto](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Xray-core local (`20808`/`20809`, sin `VpnService`), los 4 protocolos URI + transportes + parámetros REALITY/XHTTP/gRPC/WS, flujo de descarga/importación con SHA2-256, autoaplanamiento de outbound plano de `v26.12.22+`, límites de análisis de suscripciones (Base64/texto plano, `MAX_PROFILES=40`, tope de 2 MiB, qué no es compatible), variables de entorno de `ProxyRoutingScope` y reglas `ProxyController` de WebView, latencia y conmutación por error, mosaico Proxy de Ajustes rápidos, advertencia sobre `armeabi-v7a`, además de reglas de URL de Hub remoto/personalizado, Google Remote Control, emparejamiento QR por LAN (`ANTIGRAVITY_CDE=true`), Basic Auth, SSL autofirmado y advertencias de texto plano.
4. **[04 — Cuentas, copias de seguridad y actualizaciones](04-Accounts-Backup-and-Updates.md)**
   Almacenamiento de instantáneas multicuenta (5 archivos estándar + descubrimiento recursivo), `ResilientCredentialCipher` (`AGYENC1`/`AGYENC2` Keystore + clave alternativa), disparadores y enfriamiento de conmutación por cuota (`30m`), lógica de conciliación, los 3 modos `BackupMode` (`FULL`, `PACKAGES_ONLY`, `CONFIG_PROJECTS`), banderas de `zstd 1.5.7` y comprobación SHA-256 contra TOCTOU, intercambio atómico y recuperación ante fallos, reparación `chmod 0755`, migración desde Termux (`libagy_patch.so` `--tar`/`--check-tar`), listas de permitidos de `InAppUpdater` y flujo `SHA256SUMS.txt`, prioridad de artefactos, canal beta, caché ETag y omisión de elegibilidad regional.
5. **[05 — Idiomas, seguridad y diagnóstico](05-Languages-Security-and-Diagnostics.md)**
   Los 9 idiomas (`en`, `fa`, `ar`, `he`/`values-iw`, `es`, `ru`, `tr`, `hi`, `zh-CN`), recuentos de paridad de cadenas y JSON (`599`/`530`/`1018`), `persian_bidi.js` con Vazirmatn `unicode-range` y bloqueo LTR, bloqueo de aplicación (`BIOMETRIC`/`PIN`/`PATTERN`, 4–8 dígitos, SHA-256 de 1000 rondas, enfriamiento de 5 intentos/30s, `FLAG_SECURE`), los 14 permisos de `AndroidManifest`, `network_security_config.xml`, esquema completo de reporte de errores cifrado (`RSA-OAEP-256+A256GCM`, las 12 expresiones regulares de censura, filtro de ruido, fórmula de huella digital, `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS` de `v1.3.3-beta1`), peculiaridades/errores de interfaz conocidos y solución de problemas paso a paso.

## Enlaces relacionados
- [README principal](../../../README.md)
- [Política de privacidad y reporte de errores](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [Todos los idiomas de la wiki](../README.md)
