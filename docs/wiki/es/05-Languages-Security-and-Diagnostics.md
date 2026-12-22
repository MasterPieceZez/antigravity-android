# 05 — Idiomas, seguridad y diagnóstico

[← Cuentas, copias de seguridad y actualizaciones](04-Accounts-Backup-and-Updates.md) | [Inicio de la wiki](README.md)

## 9 idiomas y motor BiDi/RTL inteligente

Implementado en **`AntigravityLocaleHelper.kt`** y **`AntigravityJsBridge.kt`**.

### Idiomas compatibles
- **Inglés** (`en`) — LTR predeterminado
- **Persa / فارسی** (`fa`) — RTL
- **Árabe / العربية** (`ar`) — RTL
- **Hebreo / עברית** (`he`, carpeta de recursos de Android `values-iw`) — RTL
- **Español / Español** (`es`) — LTR
- **Ruso / Русский** (`ru`) — LTR
- **Turco / Türkçe** (`tr`) — LTR
- **Hindi / हिन्दी** (`hi`) — LTR
- **Chino simplificado / 简体中文** (`zh-CN`) — LTR

### Características
- **Paridad total:** más de 430 cadenas de la app Android + 58 cadenas base `agy_*` + **1.018 cadenas de la interfaz web del Hub**, verificadas sin discrepancias de marcadores de formato en los 8 idiomas traducidos.
- **Progreso localizado en tiempo de ejecución:** los diálogos de copia de seguridad y restauración, descargador de Xray-core, actualizador integrado y reporte de errores están todos traducidos.
- **BiDi/RTL inteligente instantáneo en `document-start`:** activado por defecto, inyecta la fuente sin conexión **Vazirmatn** limitada a los rangos Unicode de persa/árabe para que el inglés y la tipografía monoespaciada permanezcan intactos.
- **Bloqueo estricto LTR:** los bloques de código, diffs, terminales y vistas previas JSON del reporte de errores (`TEXT_DIRECTION_LTR` + `Gravity.START`) permanecen nítidos y alineados a la izquierda incluso en persa, árabe y hebreo.

---

## Bloqueo de aplicación y arquitectura de seguridad

Implementado en **`AntigravityLockController.kt`**, **`AntigravityLockStore.kt`** y **`PatternLockView.kt`**.

### Bloqueo de aplicación
- **3 métodos de desbloqueo:** **biométrico** de Android, **PIN numérico** o **patrón 3×3**.
- **Retardo de bloqueo automático configurable** al volver desde segundo plano.
- **Privacidad en aplicaciones recientes (`FLAG_SECURE`):** oculta contenido sensible de chats/terminal en el selector de aplicaciones de Android.

### Reglas de endurecimiento
- **Autenticación del puente local (`LocalBridgeServer.kt`):** vinculado a `127.0.0.1:4401`, valida `Origin` y exige un token aleatorio de 32 bytes por instalación (`~/.agy_bridge/bridge.token`, modo `0600`).
- **Seguridad de red (`network_security_config.xml`):** exige HTTPS para `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com` y `api.github.com`. Permite HTTP para `localhost`/`127.0.0.1` y Hubs LAN/Tailscale/SSH configurados por el usuario.
- **Aislamiento del WebView:** el acceso `file://` está deshabilitado; el puente JS y los permisos de archivos/micrófono se restringen estrictamente a orígenes `isTrustedHubUri`.
- **Almacenamiento cifrado:** los perfiles de proxy, las instantáneas de cuentas y los secretos de bloqueo usan cifrado Android Keystore (`ResilientCredentialCipher`).
- **Censura de registros (`AntigravityLogRedactor.kt`):** elimina URIs de proxy, tokens, claves API, cookies, URLs, direcciones IPv4, correos electrónicos y rutas de archivos privadas.

---

## Reporte de errores cifrado y opcional (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

Consulta la política completa en **[`docs/PRIVACY.md`](../../PRIVACY.md)**.

- **Estrictamente desactivado por defecto:** pregunta una sola vez en el primer inicio tras actualizar y no vuelve a insistir.
- **Vista previa transparente en JSON:** muestra el JSON exacto ya censurado antes de enviarlo, con interruptores para **modelo de dispositivo** y **registros**, además de una nota opcional del usuario.
- **Cifrado de extremo a extremo:** gzip + **`RSA-OAEP-256 + AES-256-GCM`** enviado por HTTPS a `https://bugs.plazix.xyz/v1/report` (pasa por el proxy local Xray si está en ejecución).
- **Sin registro de IP y eliminación automática:** el receptor no guarda direcciones IP ni registros de acceso; los reportes se eliminan automáticamente tras **14 días**.

### Secciones de diagnóstico incluidas (si el interruptor de registros está marcado)
- **`=== diagnostics ===`:** `SUPPORTED_ABIS`, `is64bit`, hardware/placa/SoC, `uname -a`, paquete/versión/versionCode del WebView, RAM (`totalMB`/`availMB`/`lowMem`), heap de la app y espacio libre en disco, red activa + booleano de transporte VPN, alcance de enrutamiento del proxy, `VmRSS`/`VmSize`/`Threads` del proceso del Hub y comprobaciones híbridas `arm7` (`k64`, `glibc`, `agy.va39`).
- **`=== hub_probe ===`:** comprobación del puerto `4400`, `parsedHubUrl` saneado, sondeos HTTP en vivo para `127.0.0.1:4400` y `localhost:4400` (`/` y `/main.js`, identity + gzip — estado, recuento de bytes y tiempo) y último sondeo del DOM.
- **`=== webview_events ===`:** gancho temprano `DOCUMENT_START_SCRIPT` (`window.onerror`, `unhandledrejection`, etiquetas `<script>`/`<link>` fallidas), eventos de consola `JS_ERR`/`JS_WARN`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `PAGE_START`/`PAGE_DONE`, `RENDER_GONE` (incluido `rendererPriorityAtExit`) y sondeos de solo lectura DOM/ResourceTiming (`t+2s`, `t+7s`: `rootLen`, `readyState`, `hasHashTok`, tiempo/bytes de `/main.js`, heap JS `usedMB`/`limitMB`).
- **Colas de registro:** `agy.log`, `agy.log.prev`, `xray.log`, `install.log` (hasta `240` líneas censuradas en total).

**Nunca se envía:** correos electrónicos, tokens OAuth, cookies, tokens de Hub `#t=`, configuraciones de proxy, URLs de suscripción, historial de terminal, texto de chats, archivos de proyectos, identificadores de hardware ni IPs.

---

## Solución de problemas

- **El Hub arranca en la Terminal pero el WebView queda en blanco/oscuro:**
  1. Revisa los ajustes de VPN/FakeIP (prueba a desactivar brevemente la VPN o abrir `127.0.0.1:4400/#t=...`).
  2. Ejecuta `curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js` dentro de la Terminal integrada (resultado esperado: `200 15879908 ...`).
  3. Cierra aplicaciones/pestañas pesadas en segundo plano (la poca RAM puede cerrar el renderizador del WebView mientras analiza el paquete `main.js` de ~16 MB).
  4. Envía un reporte de errores censurado en **`v1.3.3-beta1+`** para que `webview_events` + `hub_probe` señalen el fallo exacto.
- **La instalación `arm7` indica que el kernel de 32 bits no es compatible:** tu teléfono tiene un kernel Linux de 32 bits o una CPU real de 32 bits (`armv7l`). `agy.va39` nativo no puede ejecutarse sin un kernel AArch64 de 64 bits.
- **`arm7` sale con el código `132` (`SIGILL`):** tu CPU carece de instrucciones atómicas LSE de ARMv8.1+ requeridas por `agy.va39`.
- **Error FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** asegúrate de que `$PREFIX/etc/hosts` y (en `arm7`) `$PREFIX/glibc/etc/hosts` contengan `127.0.0.1 localhost` y `::1 localhost`.
- **Xray-core falla con un JSON personalizado antiguo:** actualiza o reimporta el perfil para que `V2RayConfigBuilder` aplane automáticamente los `settings` de outbound para `Xray-core v26.12.22+`.
- **No hay binario CLI `android_amd64` en el emulador `x86_64`:** es el comportamiento esperado (Google solo publica `android_arm64` y `linux_amd64`). Usa **Hub remoto / personalizado** para apuntar la app a un `agy --hub` anfitrión.
