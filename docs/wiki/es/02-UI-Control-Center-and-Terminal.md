# 02 — Interfaz, Centro de control y terminal (Referencia completa)

[← Arquitectura e instalación](01-Architecture-and-Setup.md) | [Inicio de la wiki](README.md) | [Siguiente: Proxy V2Ray y Hub remoto →](03-V2Ray-Proxy-and-Remote-Hub.md)

![Vista general del Centro de control](../assets/es/02-control-center.webp)

## 1. Centro de control (`ControlCenterSheetController.kt`)

Un `BottomSheetDialog` anclado al **82%** de la altura de la pantalla (`STATE_EXPANDED`, arrastrable, `skipCollapsed = true`), con tema en vivo mediante `HubThemeSnapshot.load(activity)`. Contiene **7 acordeones desplegables independientes** (los hermanos no se contraen automáticamente) con rotación animada de la flecha (`0°↔180°`) y desplazamiento automático suave. Mientras `BackupRestoreEngine.isBusy()`, la sección 7 se abre automáticamente. El sondeo en vivo se ejecuta cada **5 segundos** (`AntigravityResourceMonitor.capture`).

### Encabezado, acciones rápidas y pie
- **Filas de estado:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`; `Antigravity Hub (4400): Online` / `Offline` (o `Remote Hub: Online/Offline (<origin>)`); `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **Acciones rápidas en 1 fila:** `Reload` (`sheet_btn_reload`), `Restart` (`sheet_btn_restart`), `Terminal` (`sheet_btn_terminal`), `Files` (`sheet_btn_browse_files`).
- **Pie:** `Donate (Gram / TON)` (`sheet_btn_donate` → copia la dirección de la cartera / abre la URI), `Antigravity v<ver> • What's New` (`sheet_txt_app_version` → diálogo de novedades).

### Las 7 secciones de acordeón (cada botón, interruptor y clave de preferencia)

1. **`Accounts & Quota` (`header_accounts`)**
   - Visualización del correo activo (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - Filas de cuentas guardadas (`sheet_accounts_list`): correo aislado LTR (`\u200E`), `Active` o tiempo de enfriamiento restante (`Xm left` / `Xh Ym left`), botón `Switch`, `✕` eliminar con diálogo de confirmación.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (predeterminado `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (predeterminado `false`; al activarlo abre un diálogo de advertencia explícito y se revierte si se rechaza; al desactivarlo cierra la hoja inmediatamente).

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — 10 opciones: `System`, `English`, `فارسی`, `Русский`, `简体中文`, `العربية`, `Español`, `Türkçe`, `עברית`, `हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (predeterminado `true`, también escribe `bidi_rtl_user_override = !checked`).
   - `switch_floating_pill` — `use_floating_pill` (predeterminado `false`; alterna entre el botón en la barra superior y la píldora arrastrable).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (predeterminado `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`, rango **`75%–150%`**, paso de **`5%`** (16 pasos), predeterminado **`100%`**.

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`, `Biometric` (se muestra solo si está disponible con respaldo de credencial del dispositivo), `Numeric PIN`, `Pattern Lock` (todos los cambios verifican primero el bloqueo actual).
   - `row_lock_timeout` (oculto si es `NONE`) — `Immediate` (`0s`), `15 seconds` (predeterminado), `1 minute` (`60s`), `5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (predeterminado `true`, visible para PIN/Patrón cuando existe hardware biométrico).
   - `sheet_btn_change_credential` (solo PIN/Patrón) y `sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (predeterminado `false`, alterna `FLAG_SECURE`).

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (predeterminado `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (predeterminado `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (predeterminado `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (predeterminado), 30, 60]`** min (sincronizado con `idle_sleep_enabled`).
   - `switch_notify_done` — `notify_agent_done` (predeterminado `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (predeterminado `false`).
   - `sheet_btn_test_notif` — envía una notificación de prueba.

5. **`V2Ray / Proxy` (`header_proxy`)** — ver [Capítulo 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`, `btn_proxy_install_core` / Actualizar Core, `btn_proxy_import_core`, `btn_proxy_paste`, `btn_proxy_scan_qr`, `btn_proxy_sub`, `btn_proxy_ping` (toque = ping al activo o en lote si está detenido; **pulsación larga** = ping en lote a todos, elegir el más rápido y reiniciar), `list_proxy_profiles` (toque = seleccionar; pulsación larga = Copiar URI / Renombrar / Probar todos y ordenar por más rápido / Eliminar inalcanzables; `✕` = eliminar).
   - 4 interruptores de ámbito de enrutamiento: `switch_proxy_scope_hub`, `switch_proxy_scope_downloads`, `switch_proxy_scope_webview`, `switch_proxy_scope_terminal`.

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`, `sheet_btn_logs`, `sheet_btn_clear_cache`, `sheet_btn_check_update`, `sheet_btn_reinstall_cli` (con diálogo de confirmación), `sheet_btn_phantom_fix` (copia `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"`), `sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`, predeterminado `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`, predeterminado `false`).
   - `sheet_btn_report_bug` — abre el diálogo transparente Vista previa y envío de reporte de errores.

7. **`Offline Backup & Restore` (`header_backup`)** — ver [Capítulo 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`, `sheet_btn_backup_packages`, `sheet_btn_backup_workspace`, `sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`, predeterminado `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`, predeterminado `false`).
   - `sheet_btn_restore` + barra de progreso, texto de estado y `Cancel`.

![Sección de copias de seguridad y actualizaciones](../assets/es/05-backup-updates.webp)

---

## 2. Píldora flotante (`FloatingPillController.kt`)

- **Preferencias (`antigravity_prefs`):** `pill_x_frac` (predeterminado `1f` = borde derecho), `pill_y_frac` (predeterminado `0.5f`), `pill_collapsed` (predeterminado `false`).
- **Acciones:** tocar abre el Centro de control; **pulsación larga** abre el menú de Acciones rápidas; el botón chevron alterna el estado contraído (`‹`/`›`).
- **Arrastre y ajuste al borde:** se activa superando `scaledTouchSlop`, escala a `1.04f`, se restringe al área visible, se ajusta horizontalmente al borde más cercano (`200ms` decelerate; margen `6dp` contraída / `10dp` expandida) y guarda `y_frac` en `[0.05f, 0.92f]`. Opacidad en reposo `0.92f` expandida / `0.72f` contraída. Registra `setSystemGestureExclusionRects` de límites completos para que el gesto de retroceso de Android no intercepte los arrastres.
- **Transformación de encabezado a píldora:** anima escala `0.84f→1f` (`220ms`) al mostrar y se reduce a `0.28f` (`260ms`) desplazándose hacia el botón del encabezado al ocultar.

---

## 3. Terminal integrada con múltiples pestañas y teclado físico

![Terminal integrada con múltiples pestañas](../assets/es/07-terminal.webp)

- **Zoom de fuente (`term_text_size`):** predeterminado **`28`**, rango **`16–56`**. Los botones de la barra varían `±3`; el zoom por pellizco limita la escala a `[0.5f, 2.0f]`.
- **12 teclas adicionales:** `ESC`, `TAB`, `CTRL` (fijable), `ALT` (fijable), `↑`, `↓`, `←`, `→`, `/`, `-`, `|`, `~`.
- **Barra de herramientas:** `Paste`, `Clear` (envía Ctrl+L `\u000c`), Alejar, Acercar, Cerrar, Nueva pestaña (`%d: <title>`, máx. 14 caracteres).
- **Ciclo de vida de pestañas:** las sesiones que finalizan limpiamente con código `0` o `130` se eliminan automáticamente; las salidas distintas de cero permanecen abiertas (pulsa `ENTER` para reiniciar).
- **Atajos de teclado físico (`AntigravityKeyboardHandler.kt`, solo Ctrl, sin Alt/Shift):**
  - ``Ctrl + ` `` — Alternar terminal (funciona también dentro de la terminal)
  - `Ctrl + K` — Abrir Centro de control
  - `Ctrl + R` — Recargar interfaz del Hub
  - `Ctrl + =` / `+` — Acercar · `Ctrl + -` — Alejar · `Ctrl + 0` — Restablecer zoom

---

## 4. `AntigravityJsBridge` (`agent_bridge.js`)

Prefiere `window.AntigravityBridge.postMessage(...)` con ámbito de origen (alternativa: `window.AntigravityAndroid.*`):
- **Caché de metadatos de blobs:** retrasa `URL.revokeObjectURL` `10s` tras los clics; guarda metadatos en caché (podada a 64 entradas / 5 min) para que las descargas de blobs conserven nombres de archivo correctos.
- **Guardia de reanudación de transmisión (`__agyNotifyHostResume`):** al volver tras `>= 2500ms` oculto (o `>= 1500ms` llamada del host) emite `online`/`focus`/`visibilitychange`; recarga solo si está a mitad de transmisión con 3.5s sin actividad en el DOM y sin texto de borrador (enfriamiento de `20s`).
- **Detección de agente ocupado/finalizado:** observa `[aria-busy="true"]` y botones Detener visibles; dispara `agent_done` tras ejecuciones `>= 2500ms` una vez inactivo `>= 2200ms` (enfriamiento de notificación de `5s`).
- **Detección de cuota y región:** envuelve solo `fetch`/`XHR` (lee hasta `64 KB` en errores, `16 KB` en JSON correcto, enfriamiento de `15s`); distingue bloqueos de ubicación IP (`"user location is not supported"`) de respuestas de cuenta no elegible.
- **Instantánea de tema:** observador `<html>`/`<body>` con rebote suprimido (`250ms+`); extrae colores para `HubThemeSnapshot`.
- **Botón Controles del encabezado (`#agy-header-controls-btn`):** montado junto a los botones de la barra superior del Hub cuando el modo Píldora flotante está desactivado.
- **Probador de micrófono integrado (`#agy-mic-tester-card`):** medidor en vivo `AudioContext` `AnalyserNode` + `MediaRecorder` (`audio/webm;codecs=opus` alternativa `audio/webm`) con **detención automática a los 10s** y reproducción.
- **Elemento Adjuntar desde galería:** inyecta `"Photos & Gallery"` en los menús de subida, estableciendo temporalmente `accept="image/*"` durante `300–350ms`.
- **Gesto de deslizar a Proyectos:** listener táctil en fase de captura (`dx >= 85px`, `dt <= 650ms`, ignora `clientX < 28px` del retroceso lateral del sistema y entradas/código/diffs).
- **Pegado de imágenes (`buildPasteImageJs`):** decodifica Base64 → `File` → `DataTransfer` → emite `ClipboardEvent('paste')`.

---

## 5. Gestión de archivos, bandeja del menú Compartir y ventanas emergentes de WebView

### Límites y reducción de imágenes (`AntigravityFileHelper.kt`)
- **Tope de descarga Base64 / `blob:`:** `25 MB` (transmitido en bloques de 64 KB).
- **Tope de descarga HTTP local:** `250 MB`.
- **Tope de imagen pegada:** `15 MB`; las imágenes `> 2048px` (no GIF) se reducen a `2048px` (`1536px` en dispositivos con poca RAM, JPEG q90).
- **Seguridad de nombres de archivo:** decodificación RFC 5987 `filename*=...`, preserva Unicode/RTL, elimina recorridos de directorio y caracteres de control, máx. `120` caracteres, sufijos únicos ` (1)`..` (9999)` preservando `.tar.zst`.
- **Reparación MIME por bytes mágicos:** detecta PDF, PNG, JPEG, GIF, WebP, ZIP, ZST, GZIP, SVG, HTML; elimina sufijos `.bin` espurios.
- **Cadena alternativa de descargas:** `Downloads/` público (si tiene permiso de escritura) → `MediaStore.Downloads` en Android 10+ (`IS_PENDING=1→0`) → `Downloads/` externo de la app.
- **Menú Compartir (`TermuxOpenReceiver.java`):** guarda archivos compartidos en `~/storage/shared/Download/AntigravityInbox/` (o `~/inbox/` sin acceso público). `ContentProvider` valida rutas canónicas dentro de files/storage y fuerza solo lectura para archivos de propiedades.

### Seguridad de ventanas emergentes de WebView (`WebViewPopupHelper.kt`)
- Tamaño `94% × 88%` con barra `Browser` + `✕`; `allowFileAccess=false`, `allowContentAccess=false`, `MIXED_CONTENT_NEVER_ALLOW`, elimina `; wv)` / `Version/4.0 `.
- Redirige URIs de Hub de confianza de vuelta al WebView principal; bloquea esquemas que no sean `http`/`https`/`about`; permite ventanas emergentes de OAuth/complementos (`linear.app`, `github.com`, `slack.com`, `notion.so`, `figma.com`, `vercel.com`, `gitlab.com`, `atlassian.com`, `jira.com`, `accounts.google.com`, `apis.google.com`).

---

## 6. Suspensión por inactividad, wake locks, notificaciones, mosaicos y sincronización de tema

- **Suspensión por inactividad (`AntigravityBackgroundController.kt`):** detiene el Hub local **y** el proxy Xray cuando `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (predeterminado `15 min`). Cadencia de sondeo: `60s` remoto, `30s` primer plano inactivo / `5s` primer plano ocupado, `60s`/`120s` segundo plano detenido, `min(60s, remaining)` segundo plano en espera.
- **Wake Locks:** Auto WakeLock (`auto_cpu_wakelock`, predeterminado `true`) mantiene `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` solo mientras el agente está ocupado; WakeLock manual (`cpu_wakelock`, predeterminado `false`) es independiente.
- **Notificaciones (`AntigravityNotifier.kt`):** canal único `antigravity_agent_done` (`IMPORTANCE_HIGH`, vibración activada); IDs rotativos `4402..4417` para finalización de tareas, ID `4418` para URLs de inicio de sesión (ignora interruptores).
- **Mosaicos de Ajustes rápidos (Quick Settings):**
  - `AntigravityTileService` (`Antigravity Hub`) — abre la app o envía `ACTION_STOP_SERVICE`.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — alterna el proxy Xray (`startWithFailover`) o abre el Centro de control si falta el core o un perfil.
- **Sincronización de tema (`HubThemeSnapshot.kt`):** deriva `isDark` de la luminancia de `surfaceBg` (`<0.5`); aplica contraste mínimo (`>=7.0` primario, `>=4.5` secundario, croma `>=35` con respaldo de acento `#3B82F6`).
- **Icono temático de Android 13+:** `ic_antigravity_monochrome.xml` enlazado mediante `<monochrome>` en ambos XML de icono adaptable.
- **Monitor de recursos:** PSS de la app en MB, RSS del Hub en MB (`/proc/<hub.pid>/status`), `agy --version` en caché (tiempo de espera de 2s).
