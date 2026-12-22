# 04 — Cuentas, copias de seguridad y actualizaciones

[← Proxy V2Ray y Hub remoto](03-V2Ray-Proxy-and-Remote-Hub.md) | [Inicio de la wiki](README.md) | [Siguiente: Idiomas, seguridad y diagnóstico →](05-Languages-Security-and-Diagnostics.md)

## Cambio multicuenta y conmutación por cuota

Implementado en **`AntigravityAccountManager.kt`** y **`AccountAddition.kt`**.

- **Instantáneas de credenciales cifradas:** almacena instantáneas de credenciales de cuentas de Google con sesión iniciada cifradas en reposo mediante **`ResilientCredentialCipher`** respaldado por **Android Keystore** (con bloqueo de clave alternativo entre instancias para que las actualizaciones o restauraciones nunca dañen los perfiles guardados).
- **Cambio rápido:** cambia de cuenta activa directamente desde el Centro de control; la aplicación reinicia/recarga limpiamente el Hub con las credenciales de la cuenta seleccionada.
- **Conmutación automática por cuota:** detecta el agotamiento de cuota y puede rotar a otra cuenta guardada.
- **Conciliación tras actualización/restauración:** `reconcileAccountsAfterUpdateOrRestore()` mantiene coherentes el estado en disco y las instantáneas de cuentas guardadas tras actualizaciones de la app y restauraciones de copias de seguridad.

---

## Copias de seguridad y restauración sin conexión (`BackupRestoreEngine.kt`)

Incluye **`zstd 1.5.7`** nativo compilado de forma cruzada (`libzstd_cli.so`): funciona completamente sin conexión y sin instalaciones adicionales.

### Modos de copia de seguridad
- **Copia completa:** archiva tanto `./usr` como `./home` (todo tu entorno Linux, paquetes, CLI, ajustes y proyectos).
- **Copia selectiva:** elige partes específicas (p. ej., espacio de trabajo/home, credenciales, dotfiles) para obtener archivos más pequeños y rápidos.
- **Nombres de archivo limpios:** exporta archivos `.tar.zst` directamente a Descargas de Android mediante MediaStore (sin el prefijo innecesario `export_`).
- **Verificación de integridad:** comprueba los archivos con `zstd -t` y actualiza inmediatamente la marca de tiempo **Última copia** en el Centro de control.

### Seguridad en restauración y migración desde Termux
- Detiene automáticamente los procesos activos de **Hub** y **Xray-core** antes de restaurar.
- Utiliza preparación/intercambio atómico y repara los permisos de ejecución (`chmod 0755`) en `~/.local/bin/agy`, `$PREFIX/bin/*`, `~/.agy_proxy/xray` y los archivos híbridos `arm7` (`$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`).
- Reasigna automáticamente las rutas `com.termux` → `com.agy.os` al importar una copia creada en el Termux estándar.
- Excluye archivos transitorios de ejecución como `~/.agy_bridge/hub.url` para que los tokens antiguos no interfieran en el siguiente arranque.

---

## Actualizador integrado (`InAppUpdater.kt`)

- **Origen de lanzamientos fijado:** solo acepta descargas HTTPS desde `https://github.com/MasterPieceZez/antigravity-android/releases/download/` (y dominios verificados de redirección CDN de lanzamientos de GitHub).
- **Verificación obligatoria de suma de comprobación:** descarga primero `SHA256SUMS.txt`, comprueba que exista la entrada del APK de destino, transmite el APK con progreso en vivo de `%`/MB/velocidad y valida SHA-256 antes de abrir el instalador de paquetes de Android.
- **Selección inteligente del paquete:** prefiere **`universal-lite.apk`** ligero (~5 MB, conserva intacto tu entorno Linux) cuando está disponible; de lo contrario elige el APK independiente de tu ABI (`arm64-v8a`, `x86_64`, `armeabi-v7a` o `universal`).
- **Canal beta opcional:** actívalo en el Centro de control para recibir versiones preliminares (p. ej., `v1.3.3-beta1`). Desactivado por defecto: quienes usan la rama estable solo ven lanzamientos estables.
- **Caché ETag:** utiliza almacenamiento en caché HTTP `ETag` al comprobar versiones y anuncios (`announcement.json`).

---

## Omisión experimental de elegibilidad regional

- Interruptor opcional dentro del Centro de control protegido por un diálogo explícito de descargo de responsabilidad.
- Utiliza la biblioteca nativa **`libagy_patch.so`** (`tools/agy_patch.c`) / parche binario de la misma longitud (`ineligible` ↔ `inexigible`) en los objetivos de CLI detectados (`~/.local/bin/agy`, `language_server*` y el binario híbrido `$PREFIX/bin/agy.va39`).
- Se reaplica automáticamente tras instalar la CLI cuando está habilitado; es reversible desactivando el interruptor.
