# 01 — Архитектура и установка (Полный справочник)

[← Главная Вики](README.md) | [Далее: Интерфейс, Центр управления и терминал →](02-UI-Control-Center-and-Terminal.md)

![Интерфейс Antigravity Hub](../assets/ru/01-hub.webp)

## 1. Идентичность ядра, цели SDK и конфигурация сборки

- **Application ID / `sharedUserId`:** `com.agy.os` (чисто устанавливается рядом с обычным Termux `com.termux`)
- **Уровни SDK (`gradle.properties`):** `minSdkVersion=24` (Android 7.0), **`targetSdkVersion=28`** (Android 9 — необходимо, чтобы исполняемые файлы в приватном хранилище приложения запускались напрямую без ограничений W^X `linker` в Android 10+), `compileSdkVersion=36`, `ndkVersion=29.0.14206865`
- **Настройки Gradle:** `org.gradle.jvmargs=-Xmx3072M`, `parallel=true`, `caching=true`, `android.useAndroidX=true`, `markwonVersion=4.6.2`
- **Фильтры ABI и разделение (`app/build.gradle`):** `arm64-v8a`, `x86_64`, `armeabi-v7a`, плюс `universalApk true` (сплиты отключаются при `-PagyLiteUpdate=true`)
- **Упаковка нативных библиотек:** `jniLibs.useLegacyPackaging = true`, `ndkBuild` собирает `libtermux-bootstrap.so` (`termux-bootstrap-zip.S` встраивает `bootstrap-aarch64.zip`, `bootstrap-x86_64.zip` или `bootstrap-arm.zip`; в lite-сборках создаётся 1-байтная заглушка)
- **Встроенные нативные CLI-инструменты:**
  - `libzstd_cli.so` — кросс-компилированный `zstd 1.5.7` (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`, `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — скомпилирован из `tools/agy_patch.c` (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **Релизная сборка:** `minifyEnabled true`, `shrinkResources true`, подпись V1+V2+V3 (через `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD`)

### Исходные архивы Bootstrap (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. Точные пути и порты на устройстве

### Локальные порты
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** веб-интерфейс и API-сервер `agy --hub --hub-port=4400`
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** нативный HTTP-мост `LocalBridgeServer`
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** входящий SOCKS5 Xray-core (`auth: "noauth"`, `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** входящий HTTP Xray-core

### Файлы и каталоги (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (официальный бинарник на `arm64-v8a`/`x86_64`; 2-этапный лаунчер на гибридном `arm7`)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (реальный бинарник гибридного `arm7`; символическая ссылка через `$PREFIX/bin/agy → $HOME/.local/bin/agy`)
- `GLIBC_DIR`: `$PREFIX/glibc` (загрузчик `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, маркер `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- Логи и состояние рантайма в `$BRIDGE_DIR`: `agy.log` (ротируется в `agy.log.prev`), `install.log`, `hub.url` (`0600`), `hub.pid`, `bridge.token` (`0600`, 32 случайных байта = 64 hex-символа), `pending_notify.json`, `pending_open_url`, `hub.lock/pid`
- Скрипты моста: `$BRIDGE_DIR/start_hub.sh`, `$BRIDGE_DIR/dpkg_wrap.sh`, `$BRIDGE_DIR/agy_patch` (симлинк или копия `libagy_patch.so`, `0755`), `$HOME/.local/bin/xdg-open` (`0755`)
- Хук APT/dpkg: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`, `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (оригинал сохранён как `$PREFIX/bin/dpkg.real`)
- Конфигурация Hub по умолчанию (`$HOME/.gemini/config/config.json`, `0600`, записывается **только** при чистой установке): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`, `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`, `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`, `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`, `enableTerminalSandbox=false`, `permissionGrantsV2Migrated=true`
- Каталог аккаунтов: `$BRIDGE_DIR/accounts/` (`0700`)
- Каталог прокси: `$HOME/.agy_proxy/` (`xray`, `config.json`, `xray.log`, `xray.pid`, `version`, `geoip.dat`, `geosite.dat`)
- Симлинк хранилища: `$HOME/storage/shared` → `/storage/emulated/0`
- Папка входящих файлов «Поделиться»: `$HOME/inbox` (или `<Downloads>/AntigravityInbox` при наличии публичного доступа к «Загрузкам»)
- Временные каталоги установки в `$PREFIX/tmp/`: `agy_a64_probe_<pid>`, `agy_glibc_setup`, `agy_arm7_upd`, `agy_curl_wrap`, `agy_install.sh`, `agydpkg.XXXXXX`

---

## 3. Переменные окружения и встроенные скрипты моста

### `buildTermuxEnv()`
- `PREFIX`, `HOME`, `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`, `TMPDIR="$PREFIX/tmp"`, `TERM="xterm-256color"`, `LANG="en_US.UTF-8"`, `AGY_ENABLE_HUB="1"`, `AGY_CLI_DISABLE_AUTO_UPDATE="1"`, `BROWSER="$HOME/.local/bin/xdg-open"`, `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (если существует)
- Добавляется в `startHubAndBridge()`: `ANTIGRAVITY_CDE="true"` (когда включён `expose_hub_lan`), `AGY_FORCE_RESTART="1"` (при принудительном перезапуске), а также переменные прокси Xray, когда включена маршрутизация Hub.
- Добавляется в `start_hub.sh`: `RES_OPTIONS="attempts:2 timeout:2"`.
- Добавляется установщиками: `DEBIAN_FRONTEND=noninteractive`, `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (3 скрипта)
1. **`start_hub.sh`:** гарантирует наличие `127.0.0.1 localhost` и `::1 localhost ip6-localhost` в `$PREFIX/etc/hosts`; создаёт `~/storage/shared`; завершает устаревший `bridge_server.py`; захватывает атомарную блокировку `mkdir` `$BRIDGE_DIR/hub.lock` (15 попыток × `0.2s` = `3s`; считается устаревшей при мёртвом PID или пустом PID-файле старше `5s`); игнорирует зомби-процессы (`Z` в `/proc/$p/stat`); ротирует `agy.log` → `agy.log.prev`; обрабатывает `AGY_FORCE_RESTART=1` (ожидание `1s` после SIGTERM, затем SIGKILL); запускает `agy --hub --hub-port=4400` через `stdbuf -oL -eL` + `setsid`/`nohup` и записывает `hub.pid`.
2. **`xdg-open`:** принимает только URL `http://`/`https://`, атомарно записывает `$BRIDGE_DIR/pending_open_url` (отслеживается через `FileObserver` и `pollForHubUrl` для передачи OAuth/ссылок во внешний браузер), пишет `[xdg-open] <url>` в `agy.log`.
3. **`dpkg_wrap.sh`:** заменяет `$PREFIX/bin/dpkg` (настоящий бинарник лежит в `dpkg.real`). Вызовы без `.deb` передаёт напрямую. Для `.deb`-файлов или каталогов с `.deb` распаковывает каждый пакет, патчит `DEBIAN/*` (`agy_patch --file`) и tar-поток файловой системы (`agy_patch --tar`) с `com.termux`→`com.agy.os`, пересчитывает `DEBIAN/md5sums`, выставляет `0755` скриптам сопровождения, перепаковывает с `dpkg-deb -Znone`, запускает `dpkg.real` и вызывает `repair_wrapper_link`, чтобы `apt upgrade dpkg` не удалил обёртку.

---

## 4. HTTP API `LocalBridgeServer` (`127.0.0.1:4401`)

### Проверки безопасности и фрейминга
- **Повторы привязки (bind):** 3 попытки (задержка `500ms × attempt`), backlog `16`, семафор `16` одновременных клиентов, `soTimeout=5000ms`, макс. заголовок `16 KB`, макс. тело `32 KB` (`413 payload_too_large`).
- **Проверка `Host`:** должен быть `127.0.0.1`, `localhost`, `127.0.0.1:4401` или `localhost:4401` (иначе `403 forbidden_host`).
- **Проверка `Origin` (если присутствует):** `http`/`https`, хост `localhost`/`127.0.0.1`, порт `4400` или `4401` (иначе `403 forbidden_origin`).
- **`OPTIONS *`:** `204 No Content` CORS preflight (токен не требуется, `Max-Age: 600`).
- **Аутентификация для остальных методов:** проверка с постоянным временем `MessageDigest.isEqual` заголовка `X-Bridge-Token` против `~/.agy_bridge/bridge.token` (иначе `403 unauthorized`).
- **Фрейминг:** отклоняет chunked transfer (`501 chunked_unsupported`), отрицательный/неверный `Content-Length` (`400`), усечённое тело (`400`), некорректную строку запроса (`400`). Ответы содержат `Cache-Control: no-store`, `Connection: close`.

### Эндпоинты
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** возвращает `409 restart_in_progress`, если перезапуск уже идёт; иначе вызывает `restartHub()`, при успехе рассылает `com.agy.os.ACTION_HUB_URL_UPDATED`, возвращает `200` (`ok:true`) или `503` (`ok:false`).
- **`POST /notify`:** разбирает JSON (`title` по умолчанию `"Antigravity"` макс. 120 символов, `body` по умолчанию `"Agent task finished"` макс. 500 символов), показывает системное уведомление, возвращает `200 {"ok":true}`.
- **Остальные пути → `404 {"ok":false,"error":"not_found"}`.**

---

## 5. Точный жизненный цикл: от холодного запуска до работы

1. **`AntigravityMainActivity.onCreate`:** `initPaths`, `BugReportManager.installCrashHandler`, `syncCustomHubOrigin`, асинхронно `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`, `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`, загрузка настроек (`setup_dismissed`, `keep_screen_on`, приватность в недавних), запуск и привязка `TermuxService`.
2. **`TermuxService`:** запускает `AntigravityBackgroundController` → стартует `LocalBridgeServer` (`4401`), inotify `FileObserver` на `$BRIDGE_DIR` (`CLOSE_WRITE | MOVED_TO` для `pending_notify.json` и `pending_open_url`) и цикл мониторинга Hub.
3. **Bootstrap (`runBootstrapSequence`):** блокирует запуск с `agy_splash_lite_error`, если `AGY_LITE_UPDATE && !isBootstrapReady()`. Выполняет `TermuxInstaller.setupBootstrapIfNeeded()`, помечает bootstrap завершённым, вызывает `provisionBridgeAssets()` (токен, каталоги, симлинк хранилища, свежий `config.json`, скрипты, `agy_patch`, обёртка `dpkg`).
4. **Экран настройки:** показывается только если не выданы доступ ко всем файлам или исключение из оптимизации батареи и `!setup_dismissed`.
5. **Проверка CLI:** если `isCustomHubMode` или `isAgyInstalled()`, вызывает `bootAntigravityHub()`; иначе показывает онбординг.
6. **Запуск Hub и опрос:** запускает/применяет прокси → в локальном режиме согласовывает аккаунты и запускает `start_hub.sh` → `pollForHubUrl(20000L)` (опрос каждые `150ms`; продлевает дедлайн на `+180s` при появлении URL Google OAuth; проверяет `HUB_URL_REGEX` + `isHubHttpReady()` HTTP `100..499`; если HTTP готов без токена `#t=` в течение `>= 4s`, откатывается к `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"`).
   - `restartHub()` использует таймаут `35000ms`; сценарий переподключения — `12000ms`.
7. **WebView загружает URL** → заставка скрывается, плавающая кнопка обновляется, выполняется проверка объявлений и обновлений (не чаще раза в 6 часов).
8. **Broadcast-интенты:** `com.agy.os.ACTION_HUB_URL_UPDATED`, `com.agy.os.ACTION_SERVICE_STOPPED` и ярлыки `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### 3-уровневый патчинг `com.termux` → `com.agy.os`
Обе строки имеют длину **ровно 10 ASCII-байт**, поэтому смещения не сдвигаются:
1. **Во время сборки (`patchBootstrapZip`):** патчит все несжатые записи внутри `bootstrap-*.zip`.
2. **Во время работы APT (`dpkg_wrap.sh` + `libagy_patch.so`):** автоматически патчит метаданные `.deb` и tar-потоки файловой системы при каждой установке через `apt`/`dpkg`.
3. **В гибридном рантайме `arm7` (`patchGlibcPaths`):** патчит обычные файлы (не симлинки) внутри `$PREFIX/glibc`.

---

## 6. Чистая установка и варианты APK

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Стандартные 64-битные ARM-телефоны (использует официальный скрипт Google `https://antigravity.google/cli/install.sh`; требуется `>= 150 MB` свободного места).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — Эмуляторы/ChromeOS/x86_64. *Примечание:* Google не публикует `android_amd64.json` (только `android_arm64` и `linux_amd64`), поэтому `install.sh` возвращает 404; используйте **Удалённый / пользовательский Hub** для подключения к хостовому `agy --hub`.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — Экспериментальный гибрид `arm7` (только 64-битное ядро / 32-битная прошивка; требуется `>= 600 MB` свободного места).
- **`AntigravityStandalone-v<ver>-universal.apk`** — Все ABI, объединённые в один пакет.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — Обновление «на месте» размером ~5 МБ без bootstrap (сохраняет ваше Linux-окружение нетронутым).

Во время установки обёртка `curl` в `$TMPDIR/agy_curl_wrap` принудительно включает `--progress-meter`, чтобы приложение отображало `%` и скорость загрузки в реальном времени (обновление не чаще `150ms`, предупреждение о зависании через `25s`). Запускается через `setsid` с выводом `__AGY_INSTALL_PID__=$$`, поэтому кнопка отмены чисто завершает всю группу процессов.

---

## 7. Экспериментальный гибридный режим `arm7` (64-битное ядро / 32-битная прошивка)

Многие бюджетные устройства 2019–2023 гг. поставляются с **64-битным процессором + 64-битным ядром Linux AArch64**, но с **32-битной прошивкой Android (`armeabi-v7a` / `armv8l`, без `/system/bin/linker64`)**.

### Совместимость устройств
- **Работает на:** 64-битном ядре AArch64 + 32-битной прошивке + **атомарных инструкциях ARMv8.1+ LSE**.
  - Проверено вживую с **CLI `1.6.2` / Server `2.42.0`** на **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14, ядро `4.19.191`)**.
  - Другие вероятно совместимые модели: Samsung Galaxy A03/A04/A12/A13 (варианты с 32-битной прошивкой), некоторые Helio G35/G80/G85, Unisoc и бюджетные модели Redmi/Realme/Moto E и G.
- **НЕ работает на:** настоящих 32-битных CPU (`armv7l`), 64-битных CPU с 32-битным ядром или CPU без поддержки LSE (`SIGILL`, код выхода `132`).

### Точный конвейер гибридной установки
1. **132-байтный ELF-зонд ядра (`isAarch64KernelCapable`):** записывает статический AArch64 ELF `exit(42)` (`AARCH64_EXIT42_PROBE_HEX`) в `$PREFIX/tmp/agy_a64_probe_<pid>`, очищает `LD_PRELOAD`/`LD_LIBRARY_PATH`, запускает и требует код выхода **`42`**.
2. **Проверка памяти:** требуется **`>= 600 MB`** свободного места (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **Изолированный `glibc 2.44` (`aarch64`):** скачивает `glibc_2.44_aarch64.deb` с `packages-cf.termux.dev`, сверяет SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6`, распаковывает в `$PREFIX/glibc`, удаляет `include`/`share/i18n`/`share/locale` для экономии места, патчит `com.termux`→`com.agy.os` через `patchGlibcPaths()`, записывает `etc/hosts` (`127.0.0.1 localhost`, `::1 localhost ip6-localhost`), `etc/nsswitch.conf` (`hosts: files dns`), `etc/host.conf` (`order hosts,bind`), создаёт симлинк `etc/resolv.conf`, записывает `.agy_patched_v244`.
4. **Бинарник `agy.va39`:** скачивает `antigravity-termux-standalone.tar.gz` из `wallentx/antigravity-cli-termux` (`releases/latest`), извлекает `agy.va39` в `$PREFIX/bin/agy.va39` (сохраняя предыдущий бинарник в `.bak`), записывает SHA-256 в `install.log`.
5. **2-этапный чистый лаунчер (`~/.local/bin/agy`, симлинк в `$PREFIX/bin/agy`):**
   - Этап 1 проверяет `_AGY_CLEAN != 1`, сбрасывает `LD_PRELOAD` и `LD_LIBRARY_PATH`, перезапускает через `$PREFIX/bin/sh`, чтобы выгрузить 32-битный `libtermux-exec.so` из памяти.
   - Этап 2 экспортирует `GODEBUG=netdns=cgo` и `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"`, затем выполняет `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"`.
6. **Проверка и откат:** запускает `agy --version`; при коде `132` откатывает `.bak` и сообщает об отсутствии инструкций LSE.
7. **Защита от автообновления:** `AGY_CLI_DISABLE_AUTO_UPDATE=1` не даёт `agy` перезаписать кастомный лаунчер.
8. **Текущее ограничение:** `XTLS/Xray-core` не публикует zip для `android-arm32`, поэтому встроенный прокси недоступен на `armeabi-v7a`.

---

## 8. Миграция из стандартного Termux

В вашем текущем приложении Termux выполните:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Откройте Antigravity → Центр управления → **Офлайн-копирование и восстановление** → **Восстановить копию (.tar.zst)**. Все пути будут безопасно переназначены с `com.termux` на `com.agy.os`.
