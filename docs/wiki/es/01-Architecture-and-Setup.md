# 01 — Arquitectura e instalación

[← Inicio de la wiki](README.md) | [Siguiente: Interfaz, Centro de control y terminal →](02-UI-Control-Center-and-Terminal.md)

## Arquitectura de alto nivel

Antigravity for Android empaqueta un entorno Linux completo compatible con Termux dentro de un único APK con su propio ID de aplicación Android (`com.agy.os`), por lo que se instala limpiamente en paralelo con el Termux estándar (`com.termux`).

### Componentes principales
- **`AntigravityMainActivity.kt`:** actividad principal a pantalla completa que gestiona el WebView del Hub, la pantalla de carga, la incorporación inicial (onboarding), la superposición de la terminal, la píldora flotante, el bloqueo de aplicación y los eventos del ciclo de vida.
- **`AntigravityEngine.kt`:** gestiona rutas (`FILES_DIR`, `PREFIX_DIR`, `HOME_DIR`, `BRIDGE_DIR`), disponibilidad del bootstrap, instalación automática de la CLI, inicio/reinicio/sondeo del Hub, diagnósticos, comprobación de versiones en GitHub y anuncios públicos.
- **`AntigravityHubViewModel.kt`:** controla las fases de la interfaz (`Initializing`, `SetupPermissions`, `Onboarding`, `Booting`, `Running`, `Error`) y la recuperación ante cierres del renderizador del WebView.
- **`LocalBridgeServer.kt`:** puente HTTP local ligero vinculado estrictamente a `127.0.0.1:4401` para acciones nativas de estado, notificación y control. Protegido por validaciones de `Origin` y un token único por instalación (`~/.agy_bridge/bridge.token`, modo `0600`).
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** extracción del bootstrap Linux integrado, servicio en primer plano, wake locks y sesiones de terminal.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** lanzador serializado del Hub que utiliza un directorio de bloqueo (`~/.agy_bridge/hub.lock`), `stdbuf -oL -eL`, `setsid`/`nohup`, rotación de registros (`agy.log` / `agy.log.prev`), reparación de `localhost` en hosts y configuración del enlace simbólico `~/storage/shared`.
- **`SplashWebViewController.kt`:** pantalla de carga animada sin conexión que se muestra durante el arranque o la instalación.
- **`ShizukuHelper.kt` & `RunCommandService.java`:** integraciones auxiliares opcionales heredadas/adaptadas de Termux.

### Rutas clave en el dispositivo
- Raíz de archivos de la app: `/data/data/com.agy.os/files`
- Prefijo Linux (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- Directorio personal del usuario (`$HOME`): `/data/data/com.agy.os/files/home`
- Binario oficial de la CLI (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- Binario y cargador híbridos `arm7` de la CLI: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + lanzador en 2 etapas en `~/.local/bin/agy`
- Estado y registros del puente: `~/.agy_bridge/` (`agy.log`, `agy.log.prev`, `install.log`, `hub.url`, `hub.pid`, `bridge.token`)
- Directorio del proxy local: `~/.agy_proxy/` (`xray`, configuración, registros)
- Bandeja de entrada de Compartir: `~/inbox` (alternativa: `Download/AntigravityInbox`)

### Puertos locales
- **`127.0.0.1:4400` / `localhost:4400`:** interfaz web y servidor API de `agy --hub --hub-port=4400`.
- **`127.0.0.1:4401`:** puente nativo `LocalBridgeServer`.
- **`127.0.0.1:10808` / `10809` (predeterminados con el proxy activo):** entradas locales SOCKS5 / HTTP de Xray-core.

### ¿Por qué `targetSdkVersion=28`?
La aplicación apunta a Android 9 (`targetSdkVersion=28`, `minSdkVersion=24`, `compileSdkVersion=36`) para que los ejecutables guardados en el almacenamiento privado de la app (`$PREFIX/bin`, `~/.local/bin`) puedan ejecutarse directamente sin que las restricciones W^X de Android 10+ bloqueen los binarios nativos de Termux.

---

## Variantes de APK y ABIs compatibles

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Recomendado para teléfonos modernos ARM de 64 bits.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — Para emuladores Android `x86_64`, ChromeOS y contenedores Linux.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — Compilación **híbrida experimental `arm7`** para dispositivos económicos con **CPU de 64 bits + kernel AArch64 de 64 bits ejecutando una ROM Android de 32 bits** (`zygote32` / `armv8l`).
- **`AntigravityStandalone-v<ver>-universal.apk`** — Combina todas las ABIs en un solo APK (descarga más grande).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — Actualizador local ligero (~5 MB) sin el bootstrap de Termux integrado; conserva tu entorno Linux y archivos instalados.

---

## Instalación nueva

1. Descarga el APK correspondiente desde [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases).
2. Instala y abre Antigravity.
3. Concede los permisos opcionales si se solicitan (Notificaciones, Exención de optimización de batería, Acceso a todos los archivos; las descargas y archivos compartidos también recurren a MediaStore / `~/inbox`).
4. Toca **Instalar Antigravity automáticamente**.
   - En **`arm64-v8a` / `x86_64`**: descarga y ejecuta el script oficial de Google `https://antigravity.google/cli/install.sh` con `%` de progreso y velocidad de transferencia en vivo.
   - Nota: el actualizador automático de Google no publica `android_amd64.json`, así que en emuladores `x86_64` puedes conectarte a un `agy --hub` externo/anfitrión mediante **Hub remoto / personalizado**.
5. Una vez instalado, la aplicación ejecuta `start_hub.sh`, sondea `http://127.0.0.1:4400/` y extrae la URL con `#t=<token>` de `agy.log`, y después abre la interfaz web automáticamente.

---

## Modo híbrido experimental `arm7` (kernel de 64 bits / ROM de 32 bits)

Muchos teléfonos económicos (p. ej., Samsung Galaxy A03/A04/A12/A13, algunos modelos Helio G35/G80/G85, Unisoc, Redmi/Realme/Moto E y G con Android 11–14) incluyen una **CPU de 64 bits y un kernel Linux de 64 bits**, pero ejecutan una **ROM Android de 32 bits (`armeabi-v7a`, sin `/system/bin/linker64`)**.

### Matriz de compatibilidad
- **Compatible:** kernel AArch64 de 64 bits + ROM de 32 bits (`armv8l`) + **instrucciones atómicas LSE de ARMv8.1+**.
  - Verificado ejecutando `CLI 1.6.2 / Server 2.42.0` en un **Samsung Galaxy A13 real (`SM-A137F`, MediaTek Helio G80, Android 14)**.
- **No compatible:** CPUs reales de 32 bits (`armv7l`), CPUs de 64 bits ejecutando un **kernel de 32 bits** o CPUs sin instrucciones atómicas LSE (`SIGILL`).

### Cómo funciona el modo híbrido
1. Antes de instalar, `AntigravityEngine.isAarch64KernelCapable()` ejecuta una **sonda ELF estática AArch64 `exit(42)` de 132 bytes**. Si no devuelve `42`, la instalación se detiene limpiamente con una explicación.
2. Requiere **>= 600 MB de almacenamiento interno libre** durante la instalación.
3. Descarga el paquete oficial **Termux `glibc 2.44` (`aarch64`)** desde `packages-cf.termux.dev` (verificado con SHA-256), lo descomprime en `$PREFIX/glibc`, elimina los archivos innecesarios de `include`/`share/i18n`/`share/locale`, parchea `com.termux` → `com.agy.os` en el lugar y escribe `etc/hosts`, `etc/nsswitch.conf`, `etc/host.conf` y `etc/resolv.conf`.
4. Descarga `agy.va39` desde `wallentx/antigravity-cli-termux` en `$PREFIX/bin/agy.va39` (con reversión `.bak` y verificación `--version`; la salida `132` indica ausencia de atómicas LSE).
5. Escribe un **lanzador clean-exec en 2 etapas** en `~/.local/bin/agy` (enlazado simbólicamente en `$PREFIX/bin/agy`) que elimina `LD_PRELOAD` y `LD_LIBRARY_PATH`, vuelve a ejecutar `$PREFIX/bin/sh` para expulsar `libtermux-exec.so` de 32 bits de la memoria, define `GODEBUG=netdns=cgo` y `SSL_CERT_FILE`, y ejecuta `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39`.
6. Configura `AGY_CLI_DISABLE_AUTO_UPDATE=1` para que `agy` nunca sobrescriba el lanzador en 2 etapas.
7. Limitación actual: el proxy Xray-core integrado aún no está disponible en `armeabi-v7a` porque XTLS no publica un binario `android-arm32`.

---

## Migración desde el Termux estándar

En tu aplicación Termux estándar existente:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Luego abre Antigravity y elige **Importar copia / Migrar desde Termux (.tar.zst)**. Las rutas internas se reasignan automáticamente de `com.termux` a `com.agy.os` durante la restauración.
