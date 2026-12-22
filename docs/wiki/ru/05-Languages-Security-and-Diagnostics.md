# 05 — Языки, безопасность и диагностика (Полный справочник)

[← Аккаунты, резервное копирование и обновления](04-Accounts-Backup-and-Updates.md) | [Главная Вики](README.md)

![Предпросмотр отчёта об ошибке (LTR JSON)](../assets/ru/06-bug-report.webp)

## 1. Все 9 языков и умный BiDi/RTL (`AntigravityLocaleHelper.kt`, `persian_bidi.js`)

Настройка: `antigravity_prefs` / `app_locale` (`""` = системный по умолчанию). Применяется через `wrapContext()` (`Locale`, `LocaleList`, `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()`.

### Сопоставление ресурсов и количество строк
- **`en`** → `res/values/` (LTR) — `163` базовых + `436` `antigravity_strings.xml` = **`599` Android-строк**
- **`fa` (فارسی)** → `res/values-fa/` (**RTL**) — **`531`** Android + **`1,018`** ключей JSON Hub
- **`ar` (العربية)** → `res/values-ar/` (**RTL**) — **`530`** Android + **`1,018`** ключей JSON Hub
- **`he` (עברית)** → `res/values-iw/` (**RTL**; `normalizeTag` сопоставляет `he`/`iw`) — **`530`** Android + **`1,018`** ключей JSON Hub
- **`es` (Español)** → `res/values-es/` (LTR) — **`530`** Android + **`1,018`** ключей JSON Hub
- **`ru` (Русский)** → `res/values-ru/` (LTR) — **`530`** Android + **`1,018`** ключей JSON Hub
- **`tr` (Türkçe)** → `res/values-tr/` (LTR) — **`530`** Android + **`1,018`** ключей JSON Hub
- **`hi` (हिन्दी)** → `res/values-hi/` (LTR) — **`530`** Android + **`1,018`** ключей JSON Hub
- **`zh-CN` (简体中文)** → `res/values-zh-rCN/` (LTR) — **`530`** Android + **`1,018`** ключей JSON Hub

### Умный BiDi/RTL и область действия шрифта (`persian_bidi.js`)
- **Офлайн-шрифт:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`, начертания `100..900`, `font-display: block`), строго ограничен **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`**, чтобы латиница/кириллица/иврит и т.д. сохраняли родную типографику.
- **BiDi-текст (`enableBidi`, по умолчанию `true`):** `unicode-bidi: plaintext` для абзацев/полей ввода + `[data-agy-bidi="1"]`.
- **Строгая блокировка LTR:** `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;` для `pre, code, kbd, samp, .monaco-editor, .xterm`, диффов, терминалов, значков клавиш, hex-цветов, единиц CSS и предпросмотра JSON отчёта об ошибке (`TEXT_DIRECTION_LTR` + `Gravity.START`).
- **Безопасный для React перевод:** хранит оригиналы в `WeakMap` (`origText`, `origAttr`, `origDir`, `origChromeDir`), поэтому переключение языка на лету сначала восстанавливает исходные значения. Новые не-текстовые поддеревья DOM переводятся синхронно в `MutationObserver` (без «мигания»); обычный текст обновляется с задержкой `110ms` + `requestAnimationFrame`.

---

## 2. Блокировка приложения (`AntigravityLockController.kt`, `AntigravityLockStore.kt`)

- **Методы (`app_lock_method`):** `NONE`, `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`, + `DEVICE_CREDENTIAL` на API 30+), `PIN` (**4–8 цифр**), `PATTERN` (сетка 3×3, **`>= 4` уникальных узлов `0..8`**).
- **Хеширование:** 16-байтная соль `SecureRandom` + **`1,000` раундов `SHA-256`** (`"$salt:${method}:$secret"`), сравнение за постоянное время `MessageDigest.isEqual()`.
- **Таймауты повторной блокировки (`app_lock_relock_timeout_sec`):** `0` (сразу), **`15`** (по умолчанию), `60`, `300` секунд. Отсчитывается через `SystemClock.elapsedRealtime()`; пропускает смену конфигурации и одиночные переходы по внешним интентам.
- **Защита от перебора:** **`5` неудачных попыток → блокировка на `30s`** (обновление UI каждые `500ms`, клавиатура отключена с `alpha=0.45f`).
- **Приватность в «Недавних» (`app_lock_recents_privacy`, по умолчанию `false`):** переключает `WindowManager.LayoutParams.FLAG_SECURE`.

---

## 3. Разрешения и сетевая безопасность

### `AndroidManifest.xml` (14 разрешений и ключевые флаги)
- Флаги: `allowBackup="false"`, `installLocation="internalOnly"`, `supportsRtl="true"`, `requestLegacyExternalStorage="true"`, `FileProvider` `exported="false"`.
- Собственное опасное разрешение: `com.agy.os.permission.RUN_COMMAND`.
- Разрешения: `ACCESS_NETWORK_STATE`, `INTERNET`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, `api.github.com`.
- **Базовая конфигурация:** `cleartextTrafficPermitted="true"` с системными корневыми сертификатами (позволяет работу `localhost`/`127.0.0.1` и пользовательских HTTP-Hub через LAN/Tailscale/SSH-туннель).

---

## 4. Добровольная зашифрованная отправка отчётов об ошибках (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

Полная политика: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **Строго ВЫКЛЮЧЕНА по умолчанию** (`agy_bug_reports` / `opt_in_enabled`), запрашивается один раз после обновления, больше не беспокоит.
- **Очередь ожидания:** `<noBackupFilesDir>/agy_bug_reports_pending/` (макс. `3` снимка; пауза `24h` на отпечаток для некритических ошибок; сбои/crash обходят паузу).
- **Эндпоинт:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`, `read 8s`, без редиректов, при запущенном локальном прокси Xray идёт через него). Сервер не хранит IP/логи доступа и **автоматически удаляет данные через 14 дней**.
- **Шифрование:** gzip UTF-8 JSON → **AES-256-GCM** (случайный 32-байтный ключ, 12-байтный IV, 128-битный тег, AAD `"agy-bug-report-v1"`) → ключ обёрнут через **RSA-2048 OAEP-SHA-256**. Лимит конверта: **`64 KB`** (лимит распаковки на сервере: `256 KB`).
- **Категории:** `crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`.
- **Отпечаток (Fingerprint):** первые 12 hex-символов `SHA-256(category|errorClass|topAppFrame)`.
- **Лимиты схемы:** `MAX_LOG_LINES = 240`, строка `<= 850` символов, `message <= 1000`, `user_note <= 1000`, `stacktrace <= 18000` (диалог предпросмотра обрезает показ на `6000` символах; отправляется полный JSON).

### Все 12 регулярных выражений редактирования
- **Этап 1 (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`, (2) URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`, (3) заголовки `Authorization` / `Bearer`, (4) секретные поля JSON (`access_token`, `password`, `privateKey`, `publicKey`, `shortId` и др.), (5) JSON UUID `"id"`, (6) известные префиксы (`ya29.`, `AIza`, `gh[pousr]_`, `sk-`, JWT `eyJ...`), (7) адреса email.
- **Этап 2 (`BugReportPayloadBuilder.redactDeep`):** (8) заголовки `Cookie`/`Set-Cookie`/`X-API-Key`, (9) общие URL `http(s)://...` → `[REDACTED_URL]`, (10) адреса IPv4 → `[REDACTED_IP]`, (11) адреса email, (12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`.

### Фильтр шума (`isLikelyNoise`)
Никогда не фильтрует `crash` или `manual`. Отбрасывает `CancellationException`, `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `NoRouteToHostException`, `SocketException`, `InterruptedIOException`, `SSLException`, `IllegalArgumentException` (для `proxy`/`backup`), а также ожидаемые пользовательские/дисковые ошибки (`enospc`, `permission denied`, `malformed`, `user cancelled` и т.д.).

### Секции диагностики `v1.3.3-beta1` внутри `logs[]`
1. **`=== diagnostics ===`:** `abis`, `is64bit`, `hw`/`board`/`soc` (API 31+), `kernel`, `webviewPkg`/`ver`/`vc`, `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`), `appHeap`/`disk`, `net` (`wifi`/`cell`/`vpn`/`validated`), `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`), `bin` (включая `k64`/`glibc`/`glibcPatched`/`va39` на `arm7`), `hubProc` (`pid`, `State`, `VmRSS`, `VmSize`, `Threads`), `uname -a`.
2. **`=== hub_probe ===`:** `port4400`, очищенный `parsedHubUrl`, 4 живые GET-пробы (`127.0.0.1:4400/` и `/main.js` identity, `localhost:4400/` и `/main.js` gzip — статус, байты, cl, enc, ms), `lastDomProbe`.
3. **`=== webview_events ===`** (последние 50 из кольцевого буфера на 80 записей UTC): `PAGE_START`, `PAGE_DONE`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `RENDER_GONE` (`didCrash`, `priorityAtExit`), `JS_ERR`, `JS_WARN`, `DOM`.
4. **`WEBVIEW_DIAG_JS` (document-start):** перехватывает до `25` необработанных `error`, неудачных загрузок `<script>`/`<link>` и событий `unhandledrejection` до загрузки `/main.js`.
5. **`DOM_PROBE_JS` (`t+2s` и `t+7s`):** только для чтения `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (никогда не собирает текст чатов или токены).
6. **Хвосты логов:** `agy.log` (55 строк), `agy.log.prev` (20 строк), `xray.log` (25 строк), `install.log` (20 строк).

---

## 5. Известные нюансы и ошибки (по аудиту исходного кода)

1. **`agent_bridge.js` `isFaUi()`:** сейчас проверяет `enablePersianUi` (`norm != "en"`), поэтому неанглийские и неперсидские локали (`ar`, `he`, `es`, `ru`, `tr`, `hi`, `zh-CN`) могут отображать персидский текст на встроенной кнопке управления в заголовке, карточке тестера микрофона и пункте вложения из галереи.
2. **Контрастность диалога выбора языка:** радиокнопки могут отображаться тёмным текстом на тёмном фоне в тёмной теме (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** `btn_proxy_*`, `sheet_btn_report_bug`, `summary_proxy` и `chevron_proxy` отсутствуют в явных списках ID для вторичной стилизации.
4. **Запасной вариант `agent_busy` в старом WebView:** откат на `window.AntigravityAndroid` теряет переходы `agent_busy` (автоматический wake lock и защита от сна при занятом агенте требуют `AntigravityBridge.postMessage`).
5. **Регулярные выражения `persian_bidi.js`:** динамические регулярные выражения для имён моделей и переключателя кредитов сейчас работают только для `lang === 'fa'`.
6. **Цвета встроенного терминала:** оверлей терминала использует жёстко заданную тёмную палитру вместо `HubThemeSnapshot`.

---

## 6. Пошаговое устранение неполадок

- **Hub работает в терминале (`hub_running: true`), но WebView пустой и тёмный:**
  1. Проверьте во встроенном терминале:
     ```bash
     curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
     ```
     Ожидается: `200 15879908 ...` (подтверждает, что `agy` исправен!).
  2. Проверьте `curl -sS --compressed ... http://localhost:4400/main.js` (выявляет проблемы FakeIP VPN / gzip).
  3. Закройте тяжёлые вкладки/приложения (разбор `15.9 MB` `main.js` требует ~80–150 МБ кучи V8).
  4. Попробуйте `127.0.0.1:4400/#t=...`, ненадолго отключив VPN, или отправьте отчёт об ошибке **`v1.3.3-beta1+`**, чтобы изучить `webview_events` + `hub_probe`.
- **Android 12+ Phantom Process Killer (`signal 9`):** Центр управления → `Hub, Logs & Updates` → **Android 12+ Fix** и один раз выполните скопированную команду `adb shell`.
- **Ошибка 32-битного ядра на `arm7`:** устройство загрузило 32-битное ядро Linux или имеет настоящий 32-битный CPU (`armv7l`). Нативный `agy.va39` не может выполниться.
- **Выход с кодом `132` (`SIGILL`) на `arm7`:** процессор не поддерживает атомарные инструкции ARMv8.1+ LSE.
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** убедитесь, что `$PREFIX/etc/hosts` и (на `arm7`) `$PREFIX/glibc/etc/hosts` содержат `127.0.0.1 localhost` и `::1 localhost`.
- **Ошибка устаревшего JSON в Xray:** импортируйте профиль заново, чтобы `flattenLegacyOutbound()` преобразовал `vnext`/`servers` в плоский `settings`.
- **404 для `android_amd64` на эмуляторе `x86_64`:** ожидаемое поведение — используйте **Удалённый / пользовательский Hub** для подключения к хостовому `agy --hub`.
