# 03 — Proxy V2Ray y Hub remoto (Referencia completa)

[← Interfaz, Centro de control y terminal](02-UI-Control-Center-and-Terminal.md) | [Inicio de la wiki](README.md) | [Siguiente: Cuentas, copias de seguridad y actualizaciones →](04-Accounts-Backup-and-Updates.md)

![Panel de V2Ray / Proxy](../assets/es/03-proxy.webp)

## 1. Proxy V2Ray / Xray-Core integrado (sin `VpnService`)

Implementado en **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`** y **`AntigravityProxyTileService.kt`**. Ejecuta un binario local de Xray-core (`~/.agy_proxy/xray`) sin ocupar la ranura `VpnService` de Android, de modo que tus otras aplicaciones y VPNs del sistema permanecen intactas.

### Puertos, rutas, entorno y claves de preferencias
- **Entrada SOCKS5 local:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`, `auth: "noauth"`, `udp: true`)
- **Entrada HTTP local:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **Detección (sniffing) en ambas entradas:** `enabled: true`, `destOverride: ["http","tls","quic"]`, `routeOnly: true`
- **Archivos en `~/.agy_proxy/`:** `xray` (instalado si `> 100 KB`, `0755`), `config.json` (`0600`), `xray.log` (`0600`), `xray.pid`, `version`, `geoip.dat` / `geosite.dat` opcionales
- **Entorno hijo de Xray:** `XRAY_LOCATION_ASSET=$PROXY_DIR`, `GOMEMLIMIT=48MiB`, `GOGC=50`
- **Cifrado Keystore:** alias `antigravity_proxy_profiles_v1` mediante `ResilientCredentialCipher`
- **SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`), `agy_proxy_active_id`, `agy_proxy_profiles_enc`, `agy_proxy_scope_hub` (`true`), `agy_proxy_scope_downloads` (`true`), `agy_proxy_scope_webview` (`true`), `agy_proxy_scope_terminal` (`false`), `agy_proxy_last_sub_url` (`""`)

### Límites y tiempos de espera
- **`MAX_PROFILES = 40`** (aplicado al añadir, persistir, exportar, importar y fusionar suscripciones)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`, `read 15s`, sigue redirecciones)
- **Consulta de etiqueta de versión de Xray:** `connect 6s`, `read 8s` (constante alternativa: `v26.11.9`)
- **Conexión de descarga:** `connect 10s`, `read 30s`, máx. `5` redirecciones (lista HTTPS permitida: `github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`)
- **Sonda de versión del binario:** `xray version`, tiempo de espera `5s`
- **Espera de enlace (bind) al iniciar:** `35 × 100ms` (`3.5s`) sondeando `127.0.0.1:20809`
- **Secuencia de parada:** `SIGTERM` (verificando que `/proc/<pid>/cmdline` contiene `"xray"`), `3 × 50ms`, luego `SIGKILL`
- **Ping HTTP activo (`testLatencyMs`):** `GET https://www.gstatic.com/generate_204` a través de `127.0.0.1:20809` (tiempo de espera `5s`, HTTP `200..399`)
- **Ping TCP en lote (`testAllProfilesLatencyAndPickFastest`):** `Socket.connect` TCP en bruto con `Semaphore(6)`, tiempo de espera `3s` (**no** prueba el handshake completo TLS/REALITY); centinela inalcanzable `-2L`, no probado `-1L`

### Esquemas URI y protocolos compatibles
- **`vless://`** — puerto predeterminado `443`, `encryption` predeterminado `"none"`, `flow` opcional, seguridad predeterminada `"none"`
- **`vmess://`** — JSON en Base64 (`add`, `port`, `id`, `aid`, `scy`, `ps`, `net`, `tls`, `sni`, `host`, `path`, `alpn`, `fp`)
- **`trojan://`** — puerto predeterminado `443`, contraseña en userInfo, seguridad predeterminada `"tls"`
- **`ss://`** — SIP002 (`base64(method:password)@host:port` o texto plano, compatible con `@` dentro de contraseñas) y formato heredado `base64(method:password@host:port)`; compatible con IPv6 `[host]:port`; `?plugin=...` ignorado
- **JSON crudo de Xray** — solo pegado directo (debe empezar con `{` y contener `outbounds[]` no vacío)

### Transportes y bloques de seguridad (`buildStreamSettings`)
- **Seguridad:** `tls` (`serverName`, `fingerprint`, `alpn[]`, `allowInsecure`) y `reality` (`serverName`, `fingerprint` predeterminado `"chrome"`, `publicKey`/`pbk`, `shortId`/`sid`, `spiderX`/`spx`, `mldsa65Verify`/`pqv`)
- **Transportes:** `tcp`/`raw` (`headerType=http`), `ws` (`path`, `host` independiente), `grpc` (`serviceName`, `authority`, `multiMode`), `httpupgrade` (`path`, `host`), `xhttp`/`splithttp` (`path`, `host`, `mode`, JSON `extra`), `http`/`h2` (`path`, `host[]` separado por comas)
- **DNS predeterminado (configuraciones de enlace compartido):** `https://1.1.1.1/dns-query`, `https://8.8.8.8/dns-query`, `localhost` (`queryStrategy: "UseIPv4"`)

### Ajustes de outbound planos y autoaplanamiento de JSON heredado
- Los analizadores de enlaces compartidos emiten **`settings` planos** directamente (compatible con **`Xray-core v26.12.22+`** moderno):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (se ejecuta automáticamente durante `buildFullXrayConfigJson`) aplana los formatos heredados `settings.vnext[0].users[0]` (`vless`/`vmess`) y `settings.servers[0]` (`trojan`/`shadowsocks`) a `settings` planos.
- **`ensurePrivateBypassRouting()`** antepone una regla de omisión de loopback (`127.0.0.0/8`, `::1/128` → `direct`) a las `routing.rules` existentes, o crea una omisión completa de rangos privados (`127/8`, `::1/128`, `10/8`, `172.16/12`, `192.168/16`).

### Descarga e importación local de Xray-Core
- Descarga primero `Xray-android-arm64-v8a.zip` o `Xray-android-amd64.zip` + `.dgst`; verifica `SHA2-256 = <64 hex>` antes de extraer (lanza `SecurityException` si no coincide).
- **Importación manual (`importCoreFromUri`):** acepta `.zip` (`PK`) o ELF en bruto (`\x7fELF`), comprueba la versión con `xray version`.
- **Limitación en `armeabi-v7a` (`arm7`):** `XTLS/Xray-core` no publica ningún archivo `android-arm32`, por lo que `selectXrayAssetName` devuelve `null`.

### Suscripciones (qué SÍ y qué NO es compatible)
- **Compatible:** URLs `http://` y `https://`, listas URI en texto plano **o** codificadas en Base64 (Base64 estándar o URL-safe), deduplicación automática por URI recortada (hasta 40 perfiles), recuerda la última URL.
- **NO compatible:** `hysteria2://`, `tuic://`, `wireguard://`, `socks://`, `ssr://`, Clash/Mihomo YAML, Sing-box JSON, SIP008 JSON, JSON crudo de Xray dentro de cuerpos de suscripción, cargas `> 2 MiB` ni actualización automática en segundo plano.

### `ProxyRoutingScope` y conmutación por error
- **`hubEnabled` (`true`):** inyecta `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`), `ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`) y `NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) en `agy --hub`.
- **`downloadsEnabled` (`true`):** enruta el instalador de CLI, el descargador de Xray y `InAppUpdater` mediante `getJavaNetProxy`.
- **`webViewEnabled` (`true`):** usa AndroidX `ProxyController` (`127.0.0.1:20809`, omitiendo `<-loopback>`, `localhost`, `127.0.0.1`, `[::1]`, rangos RFC1918).
- **`terminalEnabled` (`false`):** exporta las variables de entorno del proxy en las **nuevas** pestañas de la terminal integrada.
- **Conmutación por error (`startWithFailover`):** si el nodo activo falla y `profiles.size > 1`, hace ping en lote a los demás e intenta una vez con el más rápido. `lifecycleMutex` protege `start()`, el reemplazo por descarga y el reemplazo por importación.

---

## 2. Hub remoto / personalizado (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

![Diálogo de Hub remoto / personalizado](../assets/es/04-remote-hub.webp)

- **Almacén de perfiles:** `antigravity_prefs` / `remote_hub_profiles_json`, **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`), deduplicado por `id` o `url` sin distinción de mayúsculas, ordenado por `lastUsedAt` desc.
- **Normalización de URL (`normalizeCustomHubUrl`):** acepta `http://`/`https://` o `host:port[/path]` sin esquema (coincide con `^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`, antepone `http://`), puerto `1..65535`, conserva el fragmento de token `#t=`.
- **Google Remote Control:** `https://antigravity.google.com/` (estrictamente HTTPS, permite hosts de autenticación de Google dentro de WebView, nunca se guarda automáticamente como perfil personalizado, nunca permite omitir SSL autofirmado).
- **Exposición en LAN (`expose_hub_lan`):** establece `ANTIGRAVITY_CDE=true` al iniciar el Hub local y desbloquea **Mostrar QR LAN** (codifica `http://<lanIp>:4400/[#<fragment>]` como QR ZXing de `560×560`).
- **Emparejamiento QR:** al escanear rellena el campo de URL si el diálogo está abierto, o pregunta si guardar y conectar cuando está cerrado.
- **Sonda de endpoint y comprobación de origen (`probeHubEndpoint`, tiempo de espera de 4s):** envía `GET` (`100..599` alcanzable) más `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat`; HTTP `401`/`403` sin `Access-Control-Allow-Origin` / `WWW-Authenticate` advierte `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`). Advierte si falta el token `/#t=`.
- **HTTP Basic Auth:** comprueba las credenciales guardadas en `WebViewDatabase`; muestra un diálogo de usuario/contraseña acorde al tema; **Borrar inicios de sesión guardados** limpia `WebViewDatabase` tras confirmación.
- **Aprobación de SSL autofirmado:** cancela salvo que se cumpla TODO lo siguiente: Hub personalizado distinto de Google, URL no vacía, no es URL de autenticación de Google/Remote Control y `isTrustedHubUri(url)`. La aprobación es **solo en memoria para la sesión** (`sessionApprovedSslKeys` indexada por `"$origin#${error.primaryError}"`).
- **Advertencia HTTP en texto plano:** `Toast.LENGTH_LONG` no bloqueante siempre que se conecte a un host `http://` distinto de `localhost`, `127.0.0.1` o `::1`.
