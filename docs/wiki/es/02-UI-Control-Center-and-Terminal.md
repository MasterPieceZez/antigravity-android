# 02 — Interfaz, Centro de control y terminal

[← Arquitectura e instalación](01-Architecture-and-Setup.md) | [Inicio de la wiki](README.md) | [Siguiente: Proxy V2Ray y Hub remoto →](03-V2Ray-Proxy-and-Remote-Hub.md)

## WebView a pantalla completa y puente JS

- **`AntigravityWebView.kt`:** WebView personalizado optimizado para la interfaz a pantalla completa de Antigravity, con deslizar para actualizar (`SwipeRefreshLayout`), ajustes de zoom y diseño de borde a borde.
- **`AntigravityJsBridge.kt`:** inyecta JavaScript estrictamente en orígenes confiables del Hub (`isTrustedHubUri`) para:
  - Notificaciones de finalización del agente reenviadas como notificaciones nativas de Android.
  - Inyección del botón de Controles en la cabecera y sincronización con el Centro de control nativo.
  - Puente para pegar imágenes (`DataTransfer` / `ClipboardEvent`).
  - Tarjeta integrada de prueba de micrófono (`MediaRecorder`) para depurar voz a texto.
  - Motor BiDi/RTL inteligente y traducción opcional de la interfaz web del Hub (consulta el [Capítulo 05](05-Languages-Security-and-Diagnostics.md)).
- **`WebViewPopupHelper.kt`:** gestiona ventanas emergentes de OAuth/complementos de forma segura, restringe subframes externos, muestra cuadros de autenticación HTTP Basic y gestiona la aprobación de certificados SSL autofirmados en Hubs personalizados (por sesión).
- **`AntigravityFileHelper.kt`:** gestión nativa de cargas/descargas de archivos, incluidas descargas en streaming `blob:`/`data:` Base64 (límite de 25 MB), decodificación de nombres RFC 5987, reparación MIME mediante magic bytes, nombres únicos sin sobrescritura y comprobaciones estrictas de `isTrustedHubUri`.

## Centro de control (`ControlCenterSheetController.kt`)

Panel inferior de estilo acordeón que toma su tema automáticamente de la paleta activa del Hub (`HubThemeSnapshot.kt`). Incluye las siguientes secciones:
- **Hub y estado:** estado de ejecución del Hub, información de ABI/RAM/versión, Reiniciar Hub, Abrir en terminal, Ver registros del Hub, Exportar diagnósticos censurados.
- **Cuentas:** selector multicuenta, añadir/eliminar instantáneas cifradas, correo activo y conmutación automática por cuota.
- **V2Ray / Proxy:** selector de perfiles, suscripciones, escaneo QR, importación JSON sin procesar, prueba de latencia, ordenamiento por nodo más rápido e interruptores de enrutamiento por componente (`Hub`, `Descargas y actualizaciones`, `WebView`, `Terminal`).
- **Hub remoto / personalizado:** alterna entre el Hub local, Google Remote Control o Hubs guardados en LAN/Tailscale/túnel SSH.
- **Pantalla y experiencia:** selector de idioma (9 idiomas), interruptor de BiDi/RTL inteligente, modo de píldora flotante, deslizar para actualizar, zoom de texto del WebView y Mantener pantalla encendida.
- **Energía y segundo plano:** wake lock de CPU, temporizador configurable de suspensión del Hub por inactividad y notificaciones en segundo plano.
- **Seguridad y privacidad:** bloqueo de aplicación (biométrico / PIN / patrón 3×3), tiempo de bloqueo automático, privacidad en aplicaciones recientes (`FLAG_SECURE`), omisión opcional de elegibilidad regional (con aviso explícito), interruptor de reporte de errores cifrado opcional y **Previsualizar y enviar reporte de errores**.
- **Copias y actualizaciones:** copia de seguridad y restauración `.tar.zst` completa/selectiva, indicador de última copia, Buscar actualizaciones y canal beta de actualizaciones.

## Píldora flotante (`FloatingPillController.kt`)

- Píldora flotante adaptable y arrastrable para acceder al instante al **Centro de control**, a la **Terminal integrada** y contraer/expandir sin recargar la pantalla de chat.
- Ajusta automáticamente su posición y visibilidad al alternar entre WebView, Terminal, pantalla de carga y bloqueo de aplicación.

## Terminal integrada con múltiples pestañas (`EmbeddedTerminalController.kt`)

- Inicia sesiones reales de shell de Termux directamente sobre el Hub sin salir de la aplicación.
- **Compatibilidad multipestaña:** crea, cambia y cierra varias sesiones de terminal.
- **Acciones rápidas:** **Pegar**, **Limpiar** y controles para aumentar o reducir el tamaño de la fuente.
- **Fila de teclas adicionales (`AntigravityKeyboardHandler.kt`):** `ESC`, `TAB`, `CTRL` / `ALT` fijas, flechas de dirección y símbolos habituales para desarrollo.
- Respeta el interruptor de enrutamiento **Terminal** en V2Ray / Proxy cuando el proxy está habilitado.

## Accesos rápidos (Quick Settings)

- **`AntigravityTileService.kt`:** abre o vuelve a Antigravity directamente desde el panel de Ajustes rápidos de Android.
- **`AntigravityProxyTileService.kt`:** activa o desactiva el proxy Xray-core integrado desde los Ajustes rápidos sin abrir la aplicación.

## Bandeja de entrada de Compartir, micrófono y notificaciones

- **Menú Compartir (`TermuxOpenReceiver.java`):** comparte archivos, texto o imágenes desde cualquier app de Android directamente hacia Antigravity (`~/inbox`, con alternativa en `Download/AntigravityInbox`).
- **Micrófono / voz a texto:** el WebView solicita `RESOURCE_AUDIO_CAPTURE` únicamente para orígenes confiables del Hub y reenvía de forma limpia el permiso en tiempo de ejecución `RECORD_AUDIO` de Android.
- **Notificaciones (`AntigravityNotifier.kt`):** publica notificaciones en Android cuando terminan tareas del agente en segundo plano, además de avisos de actualización y estado.
- **Segundo plano y suspensión por inactividad (`AntigravityBackgroundController.kt`):** gestiona la suspensión del Hub tras minutos configurables de inactividad, wake locks automáticos durante tareas activas y el estado de optimización de batería.
- **Monitor de red (`AntigravityNetworkMonitor.kt`):** supervisa los cambios de conectividad y muestra avisos automáticos de reconexión del Hub/WebView.
- **Monitor de recursos (`AntigravityResourceMonitor.kt`):** mide la RAM PSS de la app, la RAM RSS del Hub y la versión de la CLI (`probeBinaryVersion()` con tiempo de espera de 5s y vaciado de tuberías).

## Sincronización de tema e icono monocromático de Android 13+

- **`HubThemeSnapshot.kt` & `AntigravityDialogHelper.kt`:** extrae los colores claros/oscuros del Hub para que las hojas del Centro de control y los diálogos coincidan con total coherencia.
- **Icono temático de Android 13+:** `ic_antigravity_monochrome.xml` enlazado mediante `<monochrome>` en ambos archivos XML de icono adaptativo del lanzador.
