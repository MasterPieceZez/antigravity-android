# 04 — Cuentas, copias de seguridad y actualizaciones (Referencia completa)

[← Proxy V2Ray y Hub remoto](03-V2Ray-Proxy-and-Remote-Hub.md) | [Inicio de la wiki](README.md) | [Siguiente: Idiomas, seguridad y diagnóstico →](05-Languages-Security-and-Diagnostics.md)

![Panel de copias de seguridad y actualizaciones](../assets/es/05-backup-updates.webp)

## 1. Cambio multicuenta y conmutación por cuota (`AntigravityAccountManager.kt`, `AccountAddition.kt`)

### Almacenamiento de instantáneas y descubrimiento de credenciales
- **Raíz:** `~/.agy_bridge/accounts/` (modo de directorio `0700`, archivos escritos de forma atómica `.tmp`→renombrar con modo `0600`).
- **ID de cuenta:** primeros 12 bytes (24 caracteres hexadecimales en minúscula) de `SHA-256(lowercase(trimmed(email)))`.
- **5 archivos de credenciales estándar:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **Descubrimiento adicional de tokens:** escanea recursivamente `~/.gemini` y `~/.config/antigravity` (`maxDepth=2`, tamaño `16..65536` bytes), omitiendo `conversations/brain/skills/tmp/cache/logs/plugins/extensions` y archivos de configuración, buscando `"refresh_token"`, `"access_token"`, `"id_token"` o `"id_token_email"`.
- **Orden de resolución de correo electrónico:** token principal → token jetski → `oauth_creds.json` → `google_accounts.json` (`active`) → tokens adicionales → `credential-user-scope` → coincidencia de refresh-token frente a instantáneas guardadas → `GET https://www.googleapis.com/oauth2/v2/userinfo` (fuera del hilo principal, tiempo de espera de 3s, en caché).
- **Flujo de añadir cuenta (`AccountAddition.kt`):** detiene el Hub → respalda la cuenta activa y elimina los archivos de token activos → sondea `getActiveEmail()` cada `350ms` hasta `180s` → captura la nueva cuenta; en caso de error o cancelación, la reversión `NonCancellable` restaura limpiamente la cuenta anterior.
- **Seguridad:** `restoreSavedAccount()` descifra **todos** los archivos de instantánea en memoria antes de eliminar o sobrescribir cualquier archivo activo. `removeAccount()` se niega a eliminar la cuenta activa.

### `ResilientCredentialCipher` (Android Keystore + respaldo)
- **Principal (`AndroidKeystoreCredentialCipher`):** alias `agy_account_snapshot_v1`, AES-256-GCM (etiqueta de 128 bits), encabezado `AGYENC1\0 || ivLen || iv || ct`. Paso directo en texto plano heredado para archivos antiguos sin cifrar.
- **Respaldo (`ResilientCredentialCipher`):** si falla el cifrado principal, restablece el alias de Keystore y reintenta una vez; en el segundo fallo, cifra con una clave AES aleatoria de 32 bytes guardada en `<noBackupFilesDir>/agy_account_fallback.key` (`0600`), encabezado `AGYENC2\0 || ivLen(12) || iv || ct`.
- **Bloqueo:** `synchronized(FALLBACK_KEY_LOCK)` en proceso protege la creación de la clave de respaldo entre instancias del gestor; `lock` por instancia serializa las operaciones de cuentas.

### Conmutación por agotamiento de cuota
- **Preferencia:** `auto_switch_quota_exhausted` (predeterminado `true`).
- **Enfriamiento:** **`30 min`** (`DEFAULT_QUOTA_COOLDOWN_MS`); intervalo mínimo de disparo **`15s`**.
- **Detección:** `agent_bridge.js` vigila respuestas fallidas de `fetch`/`XHR` (límite JS de `15s`) buscando `resource_exhausted`, `quota exhausted/exceeded`, `usage limit reached`, `rate limit exceeded`, `model quota`, `capacity exhausted`, o `429` + quota/rate/limit/too many requests.
- **Selección:** establece `cooldownUntil = now + 30m`, elige una cuenta no activa fuera de enfriamiento ordenada por `quotaExhaustedAt` más antiguo y luego `lastUsedAt` más reciente. Devuelve `null` (sin oscilaciones) si todas las cuentas están en enfriamiento.
- **Conciliación (`reconcileAccountsAfterUpdateOrRestore`):** elimina archivos de ámbito/cuenta huérfanos si no existen tokens; en caso contrario vuelve a cifrar la cuenta activa y depura instantáneas inactivas corruptas o vacías.

---

## 2. Copia de seguridad y restauración sin conexión (`BackupRestoreEngine.kt`, `tools/agy_patch.c`)

Usa el binario nativo integrado **`zstd 1.5.7`** (`libzstd_cli.so`) + GNU `tar` de Termux. Funciona 100% sin conexión.

### Los 3 valores de `BackupMode`
- **`FULL` (`slug: "full"`):** archiva `./usr` y `./home`. Exporta cuentas solo si `backup_include_accounts == true`.
- **`PACKAGES_ONLY` (`slug: "packages"`):** archiva `./usr`, `./home/.local` y `./home/.agents`. **Nunca** exporta cuentas.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** archiva `./home` excluyendo `./home/.local`, `./home/.agents`, `./home/.agy_bridge` y `**/node_modules`, `**/.venv`, `**/build`, `**/.gradle`. Exporta cuentas si se activó la opción.

**Exclusiones comunes (todos los modos):** `usr/var/cache/*`, `usr/tmp/*`, `home/.cargo`, `home/.cache`, `home/.npm`, `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`, `home/.agy_proxy/{config.json,xray.log,xray.pid}`, `home/storage`, y archivos de token activos salvo que `includeAccounts == true`.

### Comandos, verificación y comprobaciones de espacio
- **Canalización de copia:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (admite la advertencia de salida `1` de `tar`). Seguida de verificación **`zstd -t <archive>`**.
- **Comprobaciones de espacio libre:** la copia requiere `max(raw / 3, 128 MB)`; la restauración requiere `max(archive * 2, 128 MB)`.
- **Comprobación TOCTOU previa a restauración:** transmite `zstd -dc | libagy_patch.so --check-tar` mientras calcula SHA-256; vuelve a calcular el hash durante la extracción y aborta con `SecurityException("Archive changed during restore (TOCTOU detected)")` si no coincide.
- **Nombre de archivo y MediaStore:** por defecto `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (sin prefijo `export_`). Guarda en `Download/` público → `MediaStore.Downloads` en Android 10+ (`IS_PENDING=1→0`, omite `application/octet-stream` para evitar que se añada `.bin`) → `Downloads/` externo de la app. Deduplicación compuesta de `.tar.zst` (` (1)`, ` (2)`...).
- **Recordatorios:** `BACKUP_REMINDER_INTERVAL_MS = 7 días` (enfriamiento de `24h`), `auto_backup_before_reinstall` (predeterminado `false`).

### Restauración atómica, recuperación ante fallos y reparación de permisos `chmod`
1. Detiene **Xray-core** y el **Hub** en ejecución.
2. Extrae en `<FILES_DIR>/restore-staging` mediante `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions`.
3. Desactiva la cancelación durante `swapStagedDirs()` (`inAtomicSwap = true`): renombra los destinos activos a `.restore-bak`, mueve los directorios preparados a su sitio y elimina `.restore-bak` (revierte automáticamente en caso de error).
4. **Recuperación ante fallos en el arranque (`recoverInterruptedRestoreIfNeeded`):** repara o limpia `*.restore-bak` y `restore-staging` interrumpidos usando borrado seguro sin seguir enlaces simbólicos (`Os.lstat` + `Os.remove`).
5. **`fixPostRestorePermissions()`:** `chmod 0755` en `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, `~/.agy_proxy/xray` y `$PREFIX/bin/*`. Reaprovisiona los recursos del puente, importa cuentas/perfiles de proxy portables (elimina el directorio temporal en `finally`), concilia cuentas y reinicia `FileObserver`.

### Migración desde Termux y seguridad de `libagy_patch.so`
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
- **`--tar`:** reescribe `com.termux`→`com.agy.os` (ambos de 10 bytes) en encabezados tar (`name`, `linkname`, ustar `prefix`, GNU `L` longname, metadatos PAX `x`) y cargas no binarias ni de usuario (omite `home/<non-dot>*` y formatos comprimidos/binarios por extensión y bytes mágicos).
- **`--check-tar`:** bloquea caracteres de control, barras invertidas, rutas absolutas, recorridos `..`, anulaciones globales de ruta PAX `g`, escrituras a través de enlaces simbólicos, enlaces duros inseguros y enlaces simbólicos absolutos fuera de `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}`.

---

## 3. Actualizador integrado (`InAppUpdater.kt`)

- **Lista estricta de URL permitidas:** la URL inicial debe ser `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` (sin `..` ni `\`). Las redirecciones (máx. `5`) permiten `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`.
- **`SHA256SUMS.txt` obligatorio:** se descarga **antes** del APK (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). Transmite a `<cacheDir>/updates/<name>.part` actualizando el SHA-256 en vivo; si no coincide elimina `.part`, registra un reporte de errores no fatal `"updater"` y lanza `SecurityException`.
- **Prioridad de artefactos:** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` independiente → `universal` independiente.
- **Límite de arranque y caché ETag:** comprueba cada **`6 horas`** usando `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`). El canal beta (`beta_update_channel`, predeterminado `false`) consulta `/releases?per_page=10`. Las versiones hotfix omiten `dismissed_update_tag`.
- **Intent de instalación:** `ACTION_VIEW` con `FileProvider` (`${APPLICATION_ID}.fileprovider`).

---

## 4. Omisión experimental de elegibilidad regional

- Interruptor `region_eligibility_bypass` (predeterminado `false`), protegido tras un diálogo de advertencia explícito.
- Usa `replaceSameLengthInFile()` (solapamiento de bloques de `1 MB`) para intercambiar `"ineligible"` ↔ `"inexigible"` en `~/.local/bin/agy`, `$PREFIX/bin/agy.va39` y `language_server*` (`> 4096 bytes`, no enlace simbólico, hasta profundidad 5 en `.local`/`.antigravity`). Escritura atómica mediante archivo temporal conservando `st_mode`; se vuelve a aplicar automáticamente tras instalaciones de CLI; reversible al desactivar.
