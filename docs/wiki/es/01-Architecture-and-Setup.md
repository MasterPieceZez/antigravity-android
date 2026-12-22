# 01 — Arquitectura e instalación (Referencia completa)

[← Inicio de la wiki](README.md) | [Siguiente: Interfaz, Centro de control y terminal →](02-UI-Control-Center-and-Terminal.md)

![Interfaz de Antigravity Hub](../assets/es/01-hub.webp)

## 1. Identidad principal, objetivos de SDK y configuración de compilación

- **ID de aplicación / `sharedUserId`:** `com.agy.os` (se instala limpiamente junto al Termux estándar `com.termux`)
- **Niveles de SDK (`gradle.properties`):** `minSdkVersion=24` (Android 7.0), **`targetSdkVersion=28`** (Android 9 — necesario para que los ejecutables dentro del almacenamiento privado de la app se ejecuten directamente sin las restricciones W^X del `linker` de Android 10+), `compileSdkVersion=36`, `ndkVersion=29.0.14206865`
- **Ajustes de Gradle:** `org.gradle.jvmargs=-Xmx3072M`, `parallel=true`, `caching=true`, `android.useAndroidX=true`, `markwonVersion=4.6.2`
- **Filtros de ABI y divisiones (`app/build.gradle`):** `arm64-v8a`, `x86_64`, `armeabi-v7a`, más `universalApk true` (las divisiones se desactivan cuando `-PagyLiteUpdate=true`)
- **Empaquetado nativo:** `jniLibs.useLegacyPackaging = true`, `ndkBuild` compila `libtermux-bootstrap.so` (`termux-bootstrap-zip.S` incrusta `bootstrap-aarch64.zip`, `bootstrap-x86_64.zip` o `bootstrap-arm.zip`; las compilaciones lite emiten un stub de 1 byte)
- **Herramientas CLI nativas incluidas:**
  - `libzstd_cli.so` — `zstd 1.5.7` con compilación cruzada (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`, `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — compilada desde `tools/agy_patch.c` (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **Compilación de lanzamiento (release):** `minifyEnabled true`, `shrinkResources true`, firma V1+V2+V3 (mediante `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD`)

### Archivos bootstrap originales (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. Rutas y puertos exactos en el dispositivo

### Puertos locales
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** servidor de interfaz web y API `agy --hub --hub-port=4400`
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** puente HTTP nativo `LocalBridgeServer`
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** entrada SOCKS5 de Xray-core (`auth: "noauth"`, `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** entrada HTTP de Xray-core

### Archivos y directorios (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (binario oficial en `arm64-v8a`/`x86_64`; lanzador de 2 etapas en `arm7` híbrido)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (binario real en `arm7` híbrido; enlace simbólico mediante `$PREFIX/bin/agy → $HOME/.local/bin/agy`)
- `GLIBC_DIR`: `$PREFIX/glibc` (cargador `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, marcador `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- Registros y estado en ejecución en `$BRIDGE_DIR`: `agy.log` (rotado a `agy.log.prev`), `install.log`, `hub.url` (`0600`), `hub.pid`, `bridge.token` (`0600`, 32 bytes aleatorios = 64 caracteres hexadecimales), `pending_notify.json`, `pending_open_url`, `hub.lock/pid`
- Scripts del puente: `$BRIDGE_DIR/start_hub.sh`, `$BRIDGE_DIR/dpkg_wrap.sh`, `$BRIDGE_DIR/agy_patch` (enlace simbólico o copia de `libagy_patch.so`, `0755`), `$HOME/.local/bin/xdg-open` (`0755`)
- Gancho APT/dpkg: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`, `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (original guardado en `$PREFIX/bin/dpkg.real`)
- Configuración predeterminada del Hub (`$HOME/.gemini/config/config.json`, `0600`, inicializada **solo** en una instalación nueva): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`, `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`, `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`, `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`, `enableTerminalSandbox=false`, `permissionGrantsV2Migrated=true`
- Directorio de cuentas: `$BRIDGE_DIR/accounts/` (`0700`)
- Directorio del proxy: `$HOME/.agy_proxy/` (`xray`, `config.json`, `xray.log`, `xray.pid`, `version`, `geoip.dat`, `geosite.dat`)
- Enlace simbólico de almacenamiento: `$HOME/storage/shared` → `/storage/emulated/0`
- Bandeja de entrada de Compartir: `$HOME/inbox` (o `<Downloads>/AntigravityInbox` con acceso público a Descargas)
- Directorios temporales de instalación en `$PREFIX/tmp/`: `agy_a64_probe_<pid>`, `agy_glibc_setup`, `agy_arm7_upd`, `agy_curl_wrap`, `agy_install.sh`, `agydpkg.XXXXXX`

---

## 3. Variables de entorno y scripts de puente integrados

### `buildTermuxEnv()`
- `PREFIX`, `HOME`, `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`, `TMPDIR="$PREFIX/tmp"`, `TERM="xterm-256color"`, `LANG="en_US.UTF-8"`, `AGY_ENABLE_HUB="1"`, `AGY_CLI_DISABLE_AUTO_UPDATE="1"`, `BROWSER="$HOME/.local/bin/xdg-open"`, `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (si existe)
- Añadidas por `startHubAndBridge()`: `ANTIGRAVITY_CDE="true"` (cuando `expose_hub_lan` está activo), `AGY_FORCE_RESTART="1"` (en reinicio forzado), más las variables de proxy de Xray cuando el enrutamiento del Hub está habilitado.
- Añadidas por `start_hub.sh`: `RES_OPTIONS="attempts:2 timeout:2"`.
- Añadidas por los instaladores: `DEBIAN_FRONTEND=noninteractive`, `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (3 scripts)
1. **`start_hub.sh`:** garantiza `127.0.0.1 localhost` y `::1 localhost ip6-localhost` en `$PREFIX/etc/hosts`; crea `~/storage/shared`; finaliza el proceso heredado `bridge_server.py`; adquiere el bloqueo atómico con `mkdir` en `$BRIDGE_DIR/hub.lock` (15 reintentos × `0.2s` = `3s`; obsoleto si el PID murió o el archivo PID está vacío y tiene más de `5s`); ignora PIDs zombis (`Z` en `/proc/$p/stat`); rota `agy.log` → `agy.log.prev`; gestiona `AGY_FORCE_RESTART=1` (espera `1s` tras SIGTERM, luego SIGKILL); inicia `agy --hub --hub-port=4400` mediante `stdbuf -oL -eL` + `setsid`/`nohup` y escribe `hub.pid`.
2. **`xdg-open`:** acepta únicamente URLs `http://`/`https://`, escribe atómicamente `$BRIDGE_DIR/pending_open_url` (observado por `FileObserver` y `pollForHubUrl` para redirección a OAuth/navegador externo) y registra `[xdg-open] <url>` en `agy.log`.
3. **`dpkg_wrap.sh`:** reemplaza `$PREFIX/bin/dpkg` (el binario real está en `dpkg.real`). Para invocaciones sin `.deb`, pasa directamente. Para archivos `.deb` o directorios que contienen `.deb`, desempaqueta cada paquete, parchea `DEBIAN/*` (`agy_patch --file`) y el flujo tar del sistema de archivos (`agy_patch --tar`) de `com.termux`→`com.agy.os`, recalcula `DEBIAN/md5sums`, aplica `chmod 0755` a los scripts del mantenedor, reempaqueta con `dpkg-deb -Znone`, ejecuta `dpkg.real` y llama a `repair_wrapper_link` para que `apt upgrade dpkg` no pueda eliminar el wrapper.

---

## 4. API HTTP de `LocalBridgeServer` (`127.0.0.1:4401`)

### Comprobaciones de seguridad y entramado
- **Reintentos de enlace (bind):** 3 intentos (espera exponencial `500ms × intento`), backlog `16`, semáforo de `16` clientes simultáneos, `soTimeout=5000ms`, encabezado máximo `16 KB`, cuerpo máximo `32 KB` (`413 payload_too_large`).
- **Validación de `Host`:** debe ser `127.0.0.1`, `localhost`, `127.0.0.1:4401` o `localhost:4401` (si no, `403 forbidden_host`).
- **Validación de `Origin` (cuando está presente):** `http`/`https`, host `localhost`/`127.0.0.1`, puerto `4400` o `4401` (si no, `403 forbidden_origin`).
- **`OPTIONS *`:** `204 No Content` preflight CORS (sin token requerido, `Max-Age: 600`).
- **Autenticación en todos los demás métodos:** comprobación en tiempo constante `MessageDigest.isEqual` de `X-Bridge-Token` frente a `~/.agy_bridge/bridge.token` (si no, `403 unauthorized`).
- **Entramado (framing):** rechaza transferencia en bloques (`501 chunked_unsupported`), `Content-Length` negativo o inválido (`400`), cuerpos truncados (`400`) y líneas de solicitud mal formadas (`400`). Las respuestas incluyen `Cache-Control: no-store` y `Connection: close`.

### Endpoints
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** devuelve `409 restart_in_progress` si ya se está reiniciando; en caso contrario ejecuta `restartHub()`, emite `com.agy.os.ACTION_HUB_URL_UPDATED` si tiene éxito y devuelve `200` (`ok:true`) o `503` (`ok:false`).
- **`POST /notify`:** analiza JSON (`title` predeterminado `"Antigravity"` máx. 120 caracteres, `body` predeterminado `"Agent task finished"` máx. 500 caracteres), publica una notificación nativa y devuelve `200 {"ok":true}`.
- **Alternativa → `404 {"ok":false,"error":"not_found"}`.**

---

## 5. Ciclo de vida exacto desde el arranque en frío hasta la ejecución

1. **`AntigravityMainActivity.onCreate`:** `initPaths`, `BugReportManager.installCrashHandler`, `syncCustomHubOrigin`, `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates` asíncronos, `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`, carga de preferencias (`setup_dismissed`, `keep_screen_on`, privacidad en recientes), inicia y vincula `TermuxService`.
2. **`TermuxService`:** inicia `AntigravityBackgroundController` → lanza `LocalBridgeServer` (`4401`), `FileObserver` inotify sobre `$BRIDGE_DIR` (`CLOSE_WRITE | MOVED_TO` para `pending_notify.json` y `pending_open_url`), y el bucle de monitoreo del Hub.
3. **Bootstrap (`runBootstrapSequence`):** bloquea con `agy_splash_lite_error` si `AGY_LITE_UPDATE && !isBootstrapReady()`. Ejecuta `TermuxInstaller.setupBootstrapIfNeeded()`, marca bootstrap como completado y llama a `provisionBridgeAssets()` (token, directorios, enlace de almacenamiento, `config.json` nuevo, scripts, `agy_patch`, wrapper de `dpkg`).
4. **Pantalla de configuración:** se muestra solo si falta el permiso de acceso a todos los archivos o la exención de optimización de batería y `!setup_dismissed`.
5. **Comprobación de CLI:** si `isCustomHubMode` o `isAgyInstalled()`, llama a `bootAntigravityHub()`; si no, muestra la pantalla de bienvenida.
6. **Arranque y sondeo del Hub:** inicia/aplica proxy → si está en modo local, concilia cuentas y ejecuta `start_hub.sh` → `pollForHubUrl(20000L)` (sondea cada `150ms`; extiende el plazo `+180s` si aparece una URL de Google OAuth; coincide con `HUB_URL_REGEX` + `isHubHttpReady()` HTTP `100..499`; si HTTP responde sin token `#t=` durante `>= 4s`, usa `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"`).
   - `restartHub()` usa un tiempo de espera de `35000ms`; el flujo de reconexión usa `12000ms`.
7. **WebView carga la URL** → se oculta la pantalla de bienvenida, se actualiza la píldora y se ejecuta la comprobación de arranque limitada a cada 6 horas para anuncios y actualizaciones.
8. **Intents de difusión (broadcast):** `com.agy.os.ACTION_HUB_URL_UPDATED`, `com.agy.os.ACTION_SERVICE_STOPPED`, y los atajos `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### Parcheo en 3 capas `com.termux` → `com.agy.os`
Ambas cadenas tienen **exactamente 10 bytes ASCII**, por lo que los desplazamientos nunca cambian:
1. **Tiempo de compilación (`patchBootstrapZip`):** parchea todas las entradas no comprimidas dentro de `bootstrap-*.zip`.
2. **APT en tiempo de ejecución (`dpkg_wrap.sh` + `libagy_patch.so`):** parchea metadatos de control `.deb` y flujos tar del sistema de archivos automáticamente en cada instalación con `apt`/`dpkg`.
3. **Tiempo de ejecución `arm7` híbrido (`patchGlibcPaths`):** parchea archivos regulares (no enlaces simbólicos) dentro de `$PREFIX/glibc`.

---

## 6. Instalación nueva y variantes de APK

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Teléfonos ARM estándar de 64 bits (usa el script oficial de Google `https://antigravity.google/cli/install.sh`; requiere `>= 150 MB` de espacio libre).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — Emuladores/ChromeOS/x86_64. *Advertencia:* Google no publica `android_amd64.json` (solo `android_arm64` y `linux_amd64`), por lo que `install.sh` devuelve 404; usa **Hub remoto / personalizado** para conectarte a un `agy --hub` en un equipo anfitrión.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — Modo híbrido experimental `arm7` (solo kernel de 64 bits / ROM de 32 bits; requiere `>= 600 MB` de espacio libre).
- **`AntigravityStandalone-v<ver>-universal.apk`** — Todas las ABIs empaquetadas juntas.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — Actualizador local de ~5 MB sin bootstrap (mantiene intacto tu entorno Linux).

Durante la instalación, un wrapper de `curl` en `$TMPDIR/agy_curl_wrap` fuerza `--progress-meter` para que la app analice `%` y velocidad de transferencia en vivo (limitado a `150ms`, aviso de estancamiento tras `25s`). Se ejecuta bajo `setsid` emitiendo `__AGY_INSTALL_PID__=$$` para que Cancelar finalice limpiamente todo el grupo de procesos.

---

## 7. Modo híbrido experimental `arm7` (kernel de 64 bits / ROM de 32 bits)

Muchos dispositivos económicos de 2019–2023 incorporan una **CPU de 64 bits + kernel Linux AArch64 de 64 bits** con una **ROM Android de 32 bits (`armeabi-v7a` / `armv8l`, sin `/system/bin/linker64`)**.

### Compatibilidad de dispositivos
- **Funciona en:** kernel AArch64 de 64 bits + ROM de 32 bits + **atómicas LSE ARMv8.1+**.
  - Verificado en funcionamiento con **CLI `1.6.2` / Server `2.42.0`** en **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14, kernel `4.19.191`)**.
  - Otros modelos probablemente compatibles: Samsung Galaxy A03/A04/A12/A13 (variantes de ROM de 32 bits), algunos Helio G35/G80/G85, Unisoc y modelos económicos Redmi/Realme/Moto E y G.
- **NO funciona en:** CPUs verdaderas de 32 bits (`armv7l`), CPUs de 64 bits con kernel de 32 bits o CPUs sin atómicas LSE (`SIGILL` salida `132`).

### Flujo exacto de instalación híbrida
1. **Sonda de kernel ELF de 132 bytes (`isAarch64KernelCapable`):** escribe un ELF estático AArch64 `exit(42)` (`AARCH64_EXIT42_PROBE_HEX`) en `$PREFIX/tmp/agy_a64_probe_<pid>`, limpia `LD_PRELOAD`/`LD_LIBRARY_PATH`, lo ejecuta y exige el código de salida **`42`**.
2. **Comprobación de almacenamiento:** requiere **`>= 600 MB`** libres (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **`glibc 2.44` aislado (`aarch64`):** descarga `glibc_2.44_aarch64.deb` desde `packages-cf.termux.dev`, verifica SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6`, desempaqueta en `$PREFIX/glibc`, elimina `include`/`share/i18n`/`share/locale` para ahorrar espacio, parchea `com.termux`→`com.agy.os` mediante `patchGlibcPaths()`, escribe `etc/hosts` (`127.0.0.1 localhost`, `::1 localhost ip6-localhost`), `etc/nsswitch.conf` (`hosts: files dns`), `etc/host.conf` (`order hosts,bind`), enlaza simbólicamente `etc/resolv.conf` y escribe `.agy_patched_v244`.
4. **Binario `agy.va39`:** descarga `antigravity-termux-standalone.tar.gz` desde `wallentx/antigravity-cli-termux` (`releases/latest`), extrae `agy.va39` en `$PREFIX/bin/agy.va39` (respaldando el binario anterior en `.bak`) y registra el SHA-256 en `install.log`.
5. **Lanzador de ejecución limpia en 2 etapas (`~/.local/bin/agy`, con enlace simbólico en `$PREFIX/bin/agy`):**
   - Etapa 1 comprueba `_AGY_CLEAN != 1`, elimina `LD_PRELOAD` y `LD_LIBRARY_PATH` y vuelve a ejecutar `$PREFIX/bin/sh` para expulsar `libtermux-exec.so` de 32 bits de la memoria.
   - Etapa 2 exporta `GODEBUG=netdns=cgo` y `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"`, y luego ejecuta `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"`.
6. **Verificación y reversión:** ejecuta `agy --version`; la salida `132` revierte `.bak` e informa la ausencia de atómicas LSE.
7. **Protección contra actualización automática:** `AGY_CLI_DISABLE_AUTO_UPDATE=1` impide que `agy` sobrescriba el lanzador personalizado.
8. **Limitación actual:** `XTLS/Xray-core` no publica ningún zip `android-arm32`, por lo que el proxy integrado no está disponible en `armeabi-v7a`.

---

## 8. Migración desde el Termux estándar

En tu aplicación Termux estándar existente:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Abre Antigravity → Centro de control → **Copia de seguridad y restauración sin conexión** → **Restaurar copia (.tar.zst)**. Todas las rutas se reasignan de forma segura de `com.termux` a `com.agy.os`.
