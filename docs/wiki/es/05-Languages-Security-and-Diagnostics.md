# 05 — Idiomas, seguridad y diagnóstico (Referencia completa)

[← Cuentas, copias de seguridad y actualizaciones](04-Accounts-Backup-and-Updates.md) | [Inicio de la wiki](README.md)

![Vista previa del reporte de errores (JSON LTR)](../assets/es/06-bug-report.webp)

## 1. Los 9 idiomas y BiDi/RTL inteligente (`AntigravityLocaleHelper.kt`, `persian_bidi.js`)

Preferencia: `antigravity_prefs` / `app_locale` (`""` = Predeterminado del sistema). Se aplica mediante `wrapContext()` (`Locale`, `LocaleList`, `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()`.

### Asignación de recursos y recuentos de cadenas
- **`en`** → `res/values/` (LTR) — `163` base + `436` `antigravity_strings.xml` = **`599` cadenas de Android**
- **`fa` (فارسی)** → `res/values-fa/` (**RTL**) — **`531`** Android + **`1,018`** claves JSON del Hub
- **`ar` (العربية)** → `res/values-ar/` (**RTL**) — **`530`** Android + **`1,018`** claves JSON del Hub
- **`he` (עברית)** → `res/values-iw/` (**RTL**; `normalizeTag` asigna `he`/`iw`) — **`530`** Android + **`1,018`** claves JSON del Hub
- **`es` (Español)** → `res/values-es/` (LTR) — **`530`** Android + **`1,018`** claves JSON del Hub
- **`ru` (Русский)** → `res/values-ru/` (LTR) — **`530`** Android + **`1,018`** claves JSON del Hub
- **`tr` (Türkçe)** → `res/values-tr/` (LTR) — **`530`** Android + **`1,018`** claves JSON del Hub
- **`hi` (हिन्दी)** → `res/values-hi/` (LTR) — **`530`** Android + **`1,018`** claves JSON del Hub
- **`zh-CN` (简体中文)** → `res/values-zh-rCN/` (LTR) — **`530`** Android + **`1,018`** claves JSON del Hub

### BiDi/RTL inteligente y ámbito de fuentes (`persian_bidi.js`)
- **Fuente sin conexión:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`, pesos `100..900`, `font-display: block`), limitada estrictamente a **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** para que los alfabetos latino/cirílico/hebreo/etc. conserven su tipografía nativa.
- **Prosa BiDi (`enableBidi`, predeterminado `true`):** `unicode-bidi: plaintext` en prosa/entradas + `[data-agy-bidi="1"]`.
- **Bloqueo LTR estricto:** `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;` en `pre, code, kbd, samp, .monaco-editor, .xterm`, diffs, terminales, insignias de atajos, colores hexadecimales, unidades CSS y vistas previas JSON del reporte de errores (`TEXT_DIRECTION_LTR` + `Gravity.START`).
- **Traducción segura para React:** rastrea los originales en `WeakMap`s (`origText`, `origAttr`, `origDir`, `origChromeDir`) para que el cambio de idioma en vivo restaure primero los originales. Los nuevos subárboles DOM fuera de prosa se traducen de forma síncrona en `MutationObserver` (sin parpadeo); la prosa se limita a `110ms` + `requestAnimationFrame`.

---

## 2. Bloqueo de aplicación (`AntigravityLockController.kt`, `AntigravityLockStore.kt`)

- **Métodos (`app_lock_method`):** `NONE`, `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`, + `DEVICE_CREDENTIAL` en API 30+), `PIN` (**4–8 dígitos**), `PATTERN` (cuadrícula 3×3, **`>= 4` nodos únicos `0..8`**).
- **Hash:** sal `SecureRandom` de 16 bytes + **`1,000` rondas de `SHA-256`** (`"$salt:${method}:$secret"`), comparación en tiempo constante `MessageDigest.isEqual()`.
- **Tiempos de rebloqueo (`app_lock_relock_timeout_sec`):** `0` (Inmediato), **`15`** (predeterminado), `60`, `300` segundos. Medido con `SystemClock.elapsedRealtime()`; omite cambios de configuración y idas/vueltas únicas de intents externos.
- **Enfriamiento contra fuerza bruta:** **`5` intentos fallidos → bloqueo de `30s`** (actualizador UI de `500ms`, teclado desactivado a `alpha=0.45f`).
- **Privacidad en recientes (`app_lock_recents_privacy`, predeterminado `false`):** alterna `WindowManager.LayoutParams.FLAG_SECURE`.

---

## 3. Permisos y seguridad de red

### `AndroidManifest.xml` (14 permisos + banderas clave)
- Banderas: `allowBackup="false"`, `installLocation="internalOnly"`, `supportsRtl="true"`, `requestLegacyExternalStorage="true"`, `FileProvider` `exported="false"`.
- Permiso peligroso personalizado: `com.agy.os.permission.RUN_COMMAND`.
- Permisos: `ACCESS_NETWORK_STATE`, `INTERNET`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, `api.github.com`.
- **Configuración base:** `cleartextTrafficPermitted="true"` con anclas de confianza CA del sistema (permite `localhost`/`127.0.0.1` y Hubs HTTP por LAN/Tailscale/túnel SSH configurados por el usuario).

---

## 4. Reporte de errores cifrado y opcional (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

Política completa: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **Estrictamente DESACTIVADO por defecto** (`agy_bug_reports` / `opt_in_enabled`), se pregunta una vez al actualizar y nunca vuelve a insistir.
- **Cola pendiente:** `<noBackupFilesDir>/agy_bug_reports_pending/` (máx. `3` instantáneas; enfriamiento de `24h` por huella digital para errores no fatales; los fallos fatales omiten el enfriamiento).
- **Endpoint:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`, `read 8s`, sin redirecciones, enruta mediante el proxy Xray local si está activo). El receptor no almacena IPs ni registros de acceso y **elimina automáticamente tras 14 días**.
- **Cifrado:** JSON UTF-8 con gzip → **AES-256-GCM** (clave aleatoria de 32 bytes, IV de 12 bytes, etiqueta de 128 bits, AAD `"agy-bug-report-v1"`) → clave envuelta con **RSA-2048 OAEP-SHA-256**. Tope del sobre: **`64 KB`** (tope de descompresión del servidor: `256 KB`).
- **Categorías:** `crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`.
- **Huella digital:** primeros 12 caracteres hexadecimales de `SHA-256(category|errorClass|topAppFrame)`.
- **Límites del esquema:** `MAX_LOG_LINES = 240`, línea `<= 850` caracteres, `message <= 1000`, `user_note <= 1000`, `stacktrace <= 18000` (el diálogo de vista previa trunca la visualización a `6000` caracteres; el JSON completo se envía igualmente).

### Las 12 expresiones regulares de censura
- **Etapa 1 (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`, (2) URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`, (3) encabezados `Authorization` / `Bearer`, (4) campos JSON secretos (`access_token`, `password`, `privateKey`, `publicKey`, `shortId`, etc.), (5) UUID JSON `"id"`, (6) prefijos conocidos (`ya29.`, `AIza`, `gh[pousr]_`, `sk-`, JWT `eyJ...`), (7) correos electrónicos.
- **Etapa 2 (`BugReportPayloadBuilder.redactDeep`):** (8) encabezados `Cookie`/`Set-Cookie`/`X-API-Key`, (9) URLs genéricas `http(s)://...` → `[REDACTED_URL]`, (10) direcciones IPv4 → `[REDACTED_IP]`, (11) correos electrónicos, (12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`.

### Filtro de ruido (`isLikelyNoise`)
Nunca filtra `crash` ni `manual`. Descarta `CancellationException`, `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `NoRouteToHostException`, `SocketException`, `InterruptedIOException`, `SSLException`, `IllegalArgumentException` (para `proxy`/`backup`), y errores esperados de usuario o disco (`enospc`, `permission denied`, `malformed`, `user cancelled`, etc.).

### Secciones de diagnóstico de `v1.3.3-beta1` dentro de `logs[]`
1. **`=== diagnostics ===`:** `abis`, `is64bit`, `hw`/`board`/`soc` (API 31+), `kernel`, `webviewPkg`/`ver`/`vc`, `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`), `appHeap`/`disk`, `net` (`wifi`/`cell`/`vpn`/`validated`), `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`), `bin` (incl. `k64`/`glibc`/`glibcPatched`/`va39` en `arm7`), `hubProc` (`pid`, `State`, `VmRSS`, `VmSize`, `Threads`), `uname -a`.
2. **`=== hub_probe ===`:** `port4400`, `parsedHubUrl` saneada, 4 sondas GET en vivo (`127.0.0.1:4400/` y `/main.js` identity, `localhost:4400/` y `/main.js` gzip — estado, bytes, cl, enc, ms), `lastDomProbe`.
3. **`=== webview_events ===`** (últimos 50 de un búfer circular UTC de 80): `PAGE_START`, `PAGE_DONE`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `RENDER_GONE` (`didCrash`, `priorityAtExit`), `JS_ERR`, `JS_WARN`, `DOM`.
4. **`WEBVIEW_DIAG_JS` (inicio de documento):** captura hasta `25` eventos `error` no controlados, `<script>`/`<link>` fallidos y `unhandledrejection` antes de que arranque `/main.js`.
5. **`DOM_PROBE_JS` (`t+2s` y `t+7s`):** solo lectura `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (nunca texto del chat ni tokens).
6. **Colas de registros:** `agy.log` (55 líneas), `agy.log.prev` (20 líneas), `xray.log` (25 líneas), `install.log` (20 líneas).

---

## 5. Peculiaridades y errores conocidos (de la auditoría del código fuente)

1. **`agent_bridge.js` `isFaUi()`:** actualmente comprueba `enablePersianUi` (`norm != "en"`), por lo que los idiomas no ingleses distintos del persa (`ar`, `he`, `es`, `ru`, `tr`, `hi`, `zh-CN`) pueden mostrar texto en persa en el botón Controles del encabezado inyectado, la tarjeta del probador de micrófono y el elemento Adjuntar desde galería.
2. **Contraste del diálogo Selector de idioma:** los elementos de botón de radio pueden mostrarse con texto oscuro sobre fondo oscuro en modo oscuro (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** `btn_proxy_*`, `sheet_btn_report_bug`, `summary_proxy` y `chevron_proxy` faltan en las listas explícitas de IDs de estilo secundario.
4. **Alternativa heredada `agent_busy` en WebView:** el respaldo `window.AntigravityAndroid` descarta las transiciones `agent_busy` (el wake lock automático y la guardia de ocupado para suspensión por inactividad requieren `AntigravityBridge.postMessage`).
5. **Expresiones regulares de `persian_bidi.js`:** las expresiones dinámicas de nombres de modelos y el selector de créditos actualmente solo se ejecutan para `lang === 'fa'`.
6. **Colores de la terminal integrada:** la superposición de terminal usa una paleta oscura fija en lugar de `HubThemeSnapshot`.

---

## 6. Solución de problemas paso a paso

- **El Hub se ejecuta en la terminal (`hub_running: true`), pero el WebView está oscuro en blanco:**
  1. Prueba dentro de la terminal integrada:
     ```bash
     curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
     ```
     Esperado: `200 15879908 ...` (demuestra que `agy` funciona correctamente).
  2. Prueba `curl -sS --compressed ... http://localhost:4400/main.js` (detecta problemas con VPN FakeIP o gzip).
  3. Cierra pestañas/aplicaciones pesadas (analizar los `15.9 MB` de `main.js` requiere ~80–150 MB de heap V8).
  4. Prueba `127.0.0.1:4400/#t=...` con la VPN desactivada brevemente, o envía un reporte de errores desde **`v1.3.3-beta1+`** para inspeccionar `webview_events` + `hub_probe`.
- **Phantom Process Killer de Android 12+ (`signal 9`):** Centro de control → `Hub, Logs & Updates` → **Android 12+ Fix** y ejecuta una vez el comando `adb shell` copiado.
- **Error de kernel de 32 bits en `arm7`:** el dispositivo arrancó un kernel Linux de 32 bits o tiene una CPU verdadera de 32 bits (`armv7l`). `agy.va39` nativo no puede ejecutarse.
- **Salida `132` (`SIGILL`) en `arm7`:** la CPU carece de atómicas LSE ARMv8.1+.
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** asegúrate de que `$PREFIX/etc/hosts` y (en `arm7`) `$PREFIX/glibc/etc/hosts` contengan `127.0.0.1 localhost` y `::1 localhost`.
- **Error de JSON heredado de Xray:** vuelve a importar el perfil para que `flattenLegacyOutbound()` convierta `vnext`/`servers` en `settings` planos.
- **Error 404 de `android_amd64` en emulador `x86_64`:** es lo esperado — usa **Hub remoto / personalizado** para conectarte a un `agy --hub` en un equipo anfitrión.
