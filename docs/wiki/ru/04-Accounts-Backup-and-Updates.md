# 04 — Аккаунты, резервное копирование и обновления (Полный справочник)

[← Прокси V2Ray и удалённый Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Главная Вики](README.md) | [Далее: Языки, безопасность и диагностика →](05-Languages-Security-and-Diagnostics.md)

![Панель резервного копирования и обновлений](../assets/ru/05-backup-updates.webp)

## 1. Переключение нескольких аккаунтов и failover квоты (`AntigravityAccountManager.kt`, `AccountAddition.kt`)

### Хранение снимков и обнаружение учётных данных
- **Корень:** `~/.agy_bridge/accounts/` (права каталога `0700`, файлы пишутся атомарно `.tmp`→rename с правами `0600`).
- **ID аккаунта:** первые 12 байт (24 строчных hex-символа) от `SHA-256(lowercase(trimmed(email)))`.
- **5 стандартных файлов учётных данных:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **Поиск дополнительных токенов:** рекурсивно сканирует `~/.gemini` и `~/.config/antigravity` (`maxDepth=2`, размер `16..65536` байт), пропуская `conversations/brain/skills/tmp/cache/logs/plugins/extensions` и конфиг-файлы, ищет `"refresh_token"`, `"access_token"`, `"id_token"` или `"id_token_email"`.
- **Порядок определения email:** основной токен → jetski токен → `oauth_creds.json` → `google_accounts.json` (`active`) → доп. токены → `credential-user-scope` → совпадение refresh-токена с сохранёнными снимками → `GET https://www.googleapis.com/oauth2/v2/userinfo` (не в главном потоке, таймаут 3 с, с кэшем).
- **Добавление аккаунта (`AccountAddition.kt`):** останавливает Hub → сохраняет активный аккаунт и удаляет активные файлы токенов → опрашивает `getActiveEmail()` каждые `350ms` до `180s` → сохраняет новый аккаунт; при ошибке/отмене блок `NonCancellable` чисто откатывает предыдущий аккаунт.
- **Безопасность:** `restoreSavedAccount()` расшифровывает **все** файлы снимка в память перед удалением/перезаписью любого рабочего файла. `removeAccount()` запрещает удалять активный аккаунт.

### `ResilientCredentialCipher` (Android Keystore + резервный ключ)
- **Основной (`AndroidKeystoreCredentialCipher`):** алиас `agy_account_snapshot_v1`, AES-256-GCM (128-битный тег), заголовок `AGYENC1\0 || ivLen || iv || ct`. Устаревшие незашифрованные файлы читаются напрямую как plaintext.
- **Резервный (`ResilientCredentialCipher`):** если основное шифрование не удалось, сбрасывает алиас Keystore и повторяет один раз; при повторной ошибке шифрует случайным 32-байтным AES-ключом из `<noBackupFilesDir>/agy_account_fallback.key` (`0600`), заголовок `AGYENC2\0 || ivLen(12) || iv || ct`.
- **Блокировки:** межэкземплярный `synchronized(FALLBACK_KEY_LOCK)` защищает создание резервного ключа; `lock` внутри экземпляра сериализует операции с аккаунтами.

### Failover при исчерпании квоты
- **Настройка:** `auto_switch_quota_exhausted` (по умолчанию `true`).
- **Пауза (cooldown):** **`30 min`** (`DEFAULT_QUOTA_COOLDOWN_MS`); минимальный интервал срабатывания **`15s`**.
- **Определение:** `agent_bridge.js` отслеживает ошибочные ответы `fetch`/`XHR` (пауза JS `15s`) на наличие `resource_exhausted`, `quota exhausted/exceeded`, `usage limit reached`, `rate limit exceeded`, `model quota`, `capacity exhausted` или `429` + quota/rate/limit/too many requests.
- **Выбор:** устанавливает `cooldownUntil = now + 30m`, выбирает неактивный аккаунт вне паузы с самым старым `quotaExhaustedAt`, затем самым свежим `lastUsedAt`. Возвращает `null` (без «прыжков»), если все аккаунты на паузе.
- **Согласование (`reconcileAccountsAfterUpdateOrRestore`):** удаляет осиротевшие файлы scope/аккаунтов при отсутствии токенов; иначе перешифровывает активный аккаунт и очищает повреждённые/пустые неактивные снимки.

---

## 2. Офлайн-копирование и восстановление (`BackupRestoreEngine.kt`, `tools/agy_patch.c`)

Использует встроенный нативный **`zstd 1.5.7`** (`libzstd_cli.so`) + Termux GNU `tar`. Работает на 100% офлайн.

### Все 3 значения `BackupMode`
- **`FULL` (`slug: "full"`):** архивирует `./usr` и `./home`. Экспортирует аккаунты только если `backup_include_accounts == true`.
- **`PACKAGES_ONLY` (`slug: "packages"`):** архивирует `./usr`, `./home/.local` и `./home/.agents`. **Никогда** не экспортирует аккаунты.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** архивирует `./home`, исключая `./home/.local`, `./home/.agents`, `./home/.agy_bridge` и `**/node_modules`, `**/.venv`, `**/build`, `**/.gradle`. Экспортирует аккаунты при включённой опции.

**Общие исключения (все режимы):** `usr/var/cache/*`, `usr/tmp/*`, `home/.cargo`, `home/.cache`, `home/.npm`, `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`, `home/.agy_proxy/{config.json,xray.log,xray.pid}`, `home/storage` и активные файлы токенов, если не задано `includeAccounts == true`.

### Команды, проверка и контроль свободного места
- **Конвейер бэкапа:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (допускается код предупреждения `tar` `1`). После чего выполняется проверка **`zstd -t <archive>`**.
- **Проверка свободного места:** для бэкапа нужно `max(raw / 3, 128 MB)`; для восстановления — `max(archive * 2, 128 MB)`.
- **Проверка TOCTOU перед восстановлением:** пропускает поток `zstd -dc | libagy_patch.so --check-tar` с подсчётом SHA-256; пересчитывает хеш при распаковке и прерывает с `SecurityException("Archive changed during restore (TOCTOU detected)")` при несовпадении.
- **Имя файла и MediaStore:** по умолчанию `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (без префикса `export_`). Сохраняет в публичный `Download/` → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`, не задаёт `application/octet-stream`, чтобы не дописывался `.bin`) → `Downloads/` приложения. Дедупликация составного `.tar.zst` (` (1)`, ` (2)`...).
- **Напоминания:** `BACKUP_REMINDER_INTERVAL_MS = 7 days` (пауза `24h`), `auto_backup_before_reinstall` (по умолчанию `false`).

### Атомарное восстановление, восстановление после сбоев и исправление `chmod`
1. Останавливает работающие **Xray-core** и **Hub**.
2. Распаковывает в `<FILES_DIR>/restore-staging` через `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions`.
3. Отключает отмену на время `swapStagedDirs()` (`inAtomicSwap = true`): переименовывает текущие каталоги в `.restore-bak`, переносит подготовленные, удаляет `.restore-bak` (автоматически откатывается при ошибке).
4. **Восстановление при запуске (`recoverInterruptedRestoreIfNeeded`):** чинит или удаляет прерванные `*.restore-bak` и `restore-staging` с безопасным удалением без перехода по симлинкам (`Os.lstat` + `Os.remove`).
5. **`fixPostRestorePermissions()`:** выставляет `chmod 0755` на `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, `~/.agy_proxy/xray` и `$PREFIX/bin/*`. Пересоздаёт ассеты моста, импортирует переносимые профили аккаунтов/прокси (удаляя временный каталог в `finally`), согласовывает аккаунты и перезапускает `FileObserver`.

### Перенос из Termux и защита `libagy_patch.so`
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
- **`--tar`:** заменяет `com.termux`→`com.agy.os` (оба по 10 байт) в заголовках tar (`name`, `linkname`, ustar `prefix`, GNU `L` longname, метаданные PAX `x`) и в небинарных/непользовательских данных (пропускает `home/<non-dot>*` и сжатые/бинарные форматы по расширению и магическим байтам).
- **`--check-tar`:** блокирует управляющие символы, обратные слеши, абсолютные пути, обход `..`, глобальные переопределения путей PAX `g`, запись через симлинки, небезопасные жёсткие ссылки и абсолютные симлинки вне `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}`.

---

## 3. Встроенное обновление (`InAppUpdater.kt`)

- **Строгий белый список URL:** начальный URL должен быть `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` (без `..` или `\`). Редиректы (макс. `5`) разрешены на `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`.
- **Обязательный `SHA256SUMS.txt`:** загружается **до** скачивания APK (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). Пишет поток в `<cacheDir>/updates/<name>.part`, считая SHA-256 на лету; при несовпадении удаляет `.part`, записывает некритический баг-репорт `"updater"` и выбрасывает `SecurityException`.
- **Приоритет артефактов:** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` standalone → `universal` standalone.
- **Ограничение проверок и кэширование ETag:** проверяет каждые **`6 hours`** с `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`). Бета-канал (`beta_update_channel`, по умолчанию `false`) запрашивает `/releases?per_page=10`. Hotfix-релизы игнорируют `dismissed_update_tag`.
- **Интент установки:** `ACTION_VIEW` с `FileProvider` (`${APPLICATION_ID}.fileprovider`).

---

## 4. Экспериментальный обход региональных ограничений

- Переключатель `region_eligibility_bypass` (по умолчанию `false`), защищён явным диалогом предупреждения.
- Использует `replaceSameLengthInFile()` (перекрытие чанков `1 MB`) для замены `"ineligible"` ↔ `"inexigible"` в `~/.local/bin/agy`, `$PREFIX/bin/agy.va39` и `language_server*` (`> 4096 bytes`, не симлинк, глубина до 5 в `.local`/`.antigravity`). Атомарная запись во временный файл с сохранением `st_mode`; автоматически применяется повторно после установки CLI; обратимо при выключении.
