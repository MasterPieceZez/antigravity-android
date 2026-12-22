# 03 — Proxy V2Ray y Hub remoto

[← Interfaz, Centro de control y terminal](02-UI-Control-Center-and-Terminal.md) | [Inicio de la wiki](README.md) | [Siguiente: Cuentas, copias de seguridad y actualizaciones →](04-Accounts-Backup-and-Updates.md)

## Proxy V2Ray / Xray-Core integrado (sin `VpnService`)

Implementado en **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`** y **`AntigravityProxyTileService.kt`**.

A diferencia de las aplicaciones VPN del sistema, el proxy ejecuta un **proceso local de Xray-core propio de la app** (`~/.agy_proxy/xray`) sin ocupar la ranura `VpnService` de Android. Tus otras aplicaciones y VPNs del sistema siguen funcionando sin interrupciones.

### Protocolos y transportes compatibles
- **`VLESS`** — TCP, WebSocket (con `host` WS independiente), gRPC, XHTTP, REALITY, TLS, IPv6.
- **`VMess`** — configuraciones estándar JSON en Base64 `vmess://`.
- **`Trojan`** — TLS/WS/gRPC/TCP.
- **`Shadowsocks`** — estándar y SIP002 (admite `@` dentro de la contraseña).
- **JSON sin procesar de Xray** — pega directamente outbounds personalizados de Xray o configuraciones JSON completas.

### Compatibilidad con `Xray-core v26.12.22+`
- `V2RayConfigBuilder` genera **`settings` de outbound planos** en los 4 protocolos (compatible con `Xray-core v26.12.22+`, que eliminó los envoltorios heredados `vnext`/`servers`).
- Las configuraciones JSON personalizadas antiguas se **aplanan automáticamente** de forma segura y el `host` de WebSocket se escribe por separado.
- Los archivos descargados de Xray se verifican contra los resúmenes oficiales `SHA2-256` antes de descomprimirlos.

### Añadir y gestionar perfiles
- **URI única / JSON sin procesar:** pega `vless://`, `vmess://`, `trojan://`, `ss://` o JSON sin procesar.
- **Escaneo de código QR:** escanea directamente con la cámara.
- **URLs de suscripción:** admite `http://` y `https://` (sigue redirecciones y pasa por el proxy activo si está habilitado), tanto en **listas URI de texto plano** como en listas **codificadas en Base64**.
  - Hasta **40 perfiles** (`MAX_PROFILES = 40`), deduplicados automáticamente y guardados en una sola escritura cifrada por lotes en Keystore.
  - Recuerda la última URL de suscripción para reimportarla rápidamente.
  - *Aún no compatible:* suscripciones YAML de Clash/Mihomo o JSON de Sing-box, ni actualización automática en segundo plano.
- **Prueba de latencia y ordenamiento:** prueba nodos activos/guardados y los ordena por menor ping.
- **Seguridad del ciclo de vida:** el inicio/detención protegidos por mutex evitan condiciones de carrera y procesos `xray` huérfanos; además, Xray se detiene automáticamente antes de restaurar copias de seguridad.

### Interruptores de enrutamiento por componente (`ProxyRoutingScope`)
Enruta únicamente las partes de Antigravity que necesites:
- **Hub (`hubEnabled`):** pasa las variables de entorno del proxy (`HTTP_PROXY`, `HTTPS_PROXY`, `ALL_PROXY`, `NO_PROXY`) a `agy --hub`.
- **Descargas y actualizaciones (`downloadsEnabled`):** dirige el instalador de la CLI, el descargador de Xray-core y las descargas de APK de `InAppUpdater` a través del proxy.
- **WebView (`webViewEnabled`):** aplica la configuración de proxy estrictamente al WebView de la app mediante AndroidX `ProxyController`.
- **Terminal (`terminalEnabled`):** exporta las variables de entorno del proxy dentro de las nuevas sesiones de la Terminal integrada (`false` por defecto).

`NO_PROXY` siempre omite `localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`.

### Nota sobre `armeabi-v7a` (`arm7`)
`XTLS/Xray-core` publica actualmente solo `Xray-android-arm64-v8a.zip` y `Xray-android-amd64.zip` (sin paquete `android-arm32`), por lo que el proxy Xray integrado no está disponible por ahora en dispositivos `armeabi-v7a`.

---

## Hub remoto / personalizado (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

Conecta la interfaz Android a pantalla completa con un Hub que se ejecute en otro lugar: tu PC, VPS, servidor doméstico o Google Remote Control:
- **Hub local (predeterminado):** `http://localhost:4400` dentro del teléfono.
- **Google Remote Control:** `https://antigravity.google.com/` (estrictamente HTTPS; admite OAuth de Google dentro del WebView).
- **Hub remoto personalizado:** LAN (`192.168.x.x:4400`), IP de Tailscale/MagicDNS, proxy inverso (`https://hub.example.com`) o túnel SSH (`http://localhost:4400`).
- **Perfiles guardados:** almacena varios puntos finales de Hub remoto con etiquetas y alterna entre ellos con un toque.
- **Emparejamiento por QR:** escanea la URL de un Hub directamente desde la cámara.
- **Interruptor de exposición LAN:** opcionalmente define `ANTIGRAVITY_CDE=true` al iniciar el Hub local para que otros dispositivos en tu LAN puedan acceder a él.
- **Autenticación y SSL:** admite solicitudes de autenticación HTTP Basic y avisos explícitos de aprobación por sesión para certificados HTTPS autofirmados en Hubs personalizados que no sean de Google. Las URLs remotas sin HTTPS muestran una advertencia de seguridad explícita.
- **Integración con diagnósticos:** el estado activo del Hub remoto/personalizado se refleja automáticamente en **Ver registros del Hub** y en los **Reportes de errores**.
