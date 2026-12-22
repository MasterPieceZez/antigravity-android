# 01 — Архитектура и установка

[← Главная вики](README.md) | [Далее: Интерфейс, Центр управления и терминал →](02-UI-Control-Center-and-Terminal.md)

## Общая архитектура

Antigravity for Android упаковывает полноценную Termux-совместимую среду Linux в один APK с собственным идентификатором приложения Android (`com.agy.os`), благодаря чему он чисто устанавливается параллельно с обычным Termux (`com.termux`).

### Основные компоненты
- **`AntigravityMainActivity.kt`:** главная полноэкранная Activity, управляющая WebView хаба, экраном загрузки, первоначальной настройкой, оверлеем терминала, плавающей пилюлей, экраном блокировки приложения и событиями жизненного цикла.
- **`AntigravityEngine.kt`:** управляет путями (`FILES_DIR`, `PREFIX_DIR`, `HOME_DIR`, `BRIDGE_DIR`), готовностью bootstrap, автоматической установкой CLI, запуском/перезапуском/опросом хаба, диагностикой, проверкой релизов GitHub и публичными объявлениями.
- **`AntigravityHubViewModel.kt`:** отслеживает состояния интерфейса (`Initializing`, `SetupPermissions`, `Onboarding`, `Booting`, `Running`, `Error`) и восстановление после сбоев рендерера WebView.
- **`LocalBridgeServer.kt`:** лёгкий локальный HTTP-мост, привязанный строго к `127.0.0.1:4401`, для нативных действий статуса, уведомлений и управления. Защищён проверками `Origin` и индивидуальным токеном установки (`~/.agy_bridge/bridge.token`, права `0600`).
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** распаковка встроенного Linux bootstrap, foreground-сервис, wake lock и сессии терминала.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** сериализованный скрипт запуска хаба с использованием каталога блокировки (`~/.agy_bridge/hub.lock`), `stdbuf -oL -eL`, `setsid`/`nohup`, ротацией логов (`agy.log` / `agy.log.prev`), исправлением `localhost` в hosts и созданием символьной ссылки `~/storage/shared`.
- **`SplashWebViewController.kt`:** анимированный офлайн-экран загрузки, отображаемый во время запуска или установки.
- **`ShizukuHelper.kt` & `RunCommandService.java`:** необязательные вспомогательные интеграции, унаследованные и адаптированные из Termux.

### Ключевые пути на устройстве
- Корень файлов приложения: `/data/data/com.agy.os/files`
- Префикс Linux (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- Домашний каталог (`$HOME`): `/data/data/com.agy.os/files/home`
- Официальный бинарник CLI (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- Гибридный бинарник и загрузчик `arm7`: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + двухступенчатый лаунчер в `~/.local/bin/agy`
- Состояние и логи моста: `~/.agy_bridge/` (`agy.log`, `agy.log.prev`, `install.log`, `hub.url`, `hub.pid`, `bridge.token`)
- Каталог локального прокси: `~/.agy_proxy/` (`xray`, конфигурация, логи)
- Входящая папка «Поделиться»: `~/inbox` (резервный вариант `Download/AntigravityInbox`)

### Локальные порты
- **`127.0.0.1:4400` / `localhost:4400`:** веб-интерфейс и API-сервер `agy --hub --hub-port=4400`.
- **`127.0.0.1:4401`:** нативный мост `LocalBridgeServer`.
- **`127.0.0.1:10808` / `10809` (по умолчанию при включённом прокси):** локальные входящие SOCKS5 / HTTP порты Xray-core.

### Зачем используется `targetSdkVersion=28`?
Приложение нацелено на Android 9 (`targetSdkVersion=28`, `minSdkVersion=24`, `compileSdkVersion=36`), чтобы исполняемые файлы в закрытом хранилище приложения (`$PREFIX/bin`, `~/.local/bin`) могли запускаться напрямую без ограничений W^X в Android 10+, блокирующих нативные бинарники Termux.

---

## Варианты APK и поддерживаемые ABI

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — рекомендуется для современных 64-битных ARM-смартфонов.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — для эмуляторов Android `x86_64`, ChromeOS и Linux-контейнеров.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — **экспериментальная гибридная сборка `arm7`** для бюджетных устройств с **64-битным процессором и 64-битным ядром AArch64, работающих на 32-битной прошивке Android** (`zygote32` / `armv8l`).
- **`AntigravityStandalone-v<ver>-universal.apk`** — объединяет все ABI в одном APK (больший размер загрузки).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — компактное (~5 МБ) обновление на месте без встроенного bootstrap Termux; сохраняет установленную среду Linux и файлы.

---

## Чистая установка

1. Скачайте подходящий APK со страницы [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases).
2. Установите и откройте Antigravity.
3. При запросе предоставьте опциональные разрешения (Уведомления, Исключение из оптимизации батареи, Доступ ко всем файлам — загрузки и отправка файлов также имеют резервный вариант через MediaStore / `~/inbox`).
4. Нажмите **Установить Antigravity автоматически**.
   - На **`arm64-v8a` / `x86_64`**: скачивает и запускает официальный скрипт Google `https://antigravity.google/cli/install.sh` с отображением прогресса `%` и скорости передачи в реальном времени.
   - Примечание: автообновление Google не публикует `android_amd64.json`, поэтому на эмуляторах `x86_64` можно подключиться к внешнему/хостовому `agy --hub` через **Удалённый / пользовательский хаб**.
5. После установки приложение запускает `start_hub.sh`, опрашивает `http://127.0.0.1:4400/`, извлекает URL с `#t=<token>` из `agy.log` и автоматически открывает веб-интерфейс.

---

## Экспериментальный гибридный режим `arm7` (64-битное ядро / 32-битная прошивка)

Многие бюджетные смартфоны (например, Samsung Galaxy A03/A04/A12/A13, некоторые модели на Helio G35/G80/G85, Unisoc, Redmi/Realme/Moto E и G с Android 11–14) оснащены **64-битным процессором и 64-битным ядром Linux**, но работают с **32-битной прошивкой Android (`armeabi-v7a`, без `/system/bin/linker64`)**.

### Матрица совместимости
- **Поддерживается:** 64-битное ядро AArch64 + 32-битная прошивка (`armv8l`) + **атомарные инструкции ARMv8.1+ LSE**.
  - Проверена работа `CLI 1.6.2 / Server 2.42.0` на реальном **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14)**.
- **Не поддерживается:** настоящие 32-битные процессоры (`armv7l`), 64-битные процессоры с **32-битным ядром**, а также процессоры без LSE-атомарности (`SIGILL`).

### Как работает гибридный режим
1. Перед установкой `AntigravityEngine.isAarch64KernelCapable()` запускает **132-байтный статический ELF-зонд AArch64 `exit(42)`**. Если он не возвращает `42`, установка корректно останавливается с объяснением причины.
2. Во время установки требуется **>= 600 МБ свободной внутренней памяти**.
3. Скачивается официальный пакет **Termux `glibc 2.44` (`aarch64`)** с `packages-cf.termux.dev` (с проверкой SHA-256), распаковывается в `$PREFIX/glibc`, удаляются ненужные каталоги `include`/`share/i18n`/`share/locale`, выполняется замена `com.termux` → `com.agy.os` на месте и создаются `etc/hosts`, `etc/nsswitch.conf`, `etc/host.conf` и `etc/resolv.conf`.
4. Скачивается `agy.va39` из `wallentx/antigravity-cli-termux` в `$PREFIX/bin/agy.va39` (с откатом `.bak` и проверкой `--version`; код выхода `132` означает отсутствие LSE-атомарности).
5. Создаётся **двухступенчатый лаунчер с чистым окружением** в `~/.local/bin/agy` (с символьной ссылкой `$PREFIX/bin/agy`), который снимает `LD_PRELOAD` и `LD_LIBRARY_PATH`, перезапускает `$PREFIX/bin/sh` для выгрузки 32-битного `libtermux-exec.so` из памяти, задаёт `GODEBUG=netdns=cgo` и `SSL_CERT_FILE`, и выполняет `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39`.
6. Задаётся `AGY_CLI_DISABLE_AUTO_UPDATE=1`, чтобы `agy` никогда не перезаписал двухступенчатый лаунчер.
7. Текущее ограничение: встроенный прокси Xray-core пока недоступен на `armeabi-v7a`, так как XTLS не публикует бинарник `android-arm32`.

---

## Миграция из обычного Termux

В вашем существующем приложении Termux выполните:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Затем откройте Antigravity и выберите **Импорт бэкапа / перенос из Termux (.tar.zst)**. Внутренние пути будут переназначены с `com.termux` на `com.agy.os` во время восстановления.
