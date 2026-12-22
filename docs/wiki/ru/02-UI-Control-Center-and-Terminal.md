# 02 — Интерфейс, Центр управления и терминал (Полный справочник)

[← Архитектура и установка](01-Architecture-and-Setup.md) | [Главная Вики](README.md) | [Далее: Прокси V2Ray и удалённый Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

![Обзор Центра управления](../assets/ru/02-control-center.webp)

## 1. Центр управления (`ControlCenterSheetController.kt`)

`BottomSheetDialog` высотой **82%** экрана (`STATE_EXPANDED`, перетаскиваемый, `skipCollapsed = true`), автоматически окрашивается по `HubThemeSnapshot.load(activity)`. Содержит **7 независимых аккордеонов** (соседние секции не сворачиваются сами) с плавным поворотом стрелки (`0°↔180°`) и мягкой автопрокруткой. Пока `BackupRestoreEngine.isBusy()`, секция 7 открывается автоматически. Живой опрос выполняется каждые **5 секунд** (`AntigravityResourceMonitor.capture`).

### Заголовок, быстрые действия и подвал
- **Строки статуса:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`; `Antigravity Hub (4400): Online` / `Offline` (или `Remote Hub: Online/Offline (<origin>)`); `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **Однострочная панель быстрых действий:** `Reload` (`sheet_btn_reload`), `Restart` (`sheet_btn_restart`), `Terminal` (`sheet_btn_terminal`), `Files` (`sheet_btn_browse_files`).
- **Подвал:** `Donate (Gram / TON)` (`sheet_btn_donate` → копирует адрес кошелька / открывает URI), `Antigravity v<ver> • What's New` (`sheet_txt_app_version` → диалог изменений).

### Все 7 аккордеонов (каждая кнопка, переключатель и ключ настроек)

1. **`Accounts & Quota` (`header_accounts`)**
   - Отображение активного email (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - Строки сохранённых аккаунтов (`sheet_accounts_list`): email с LTR-изоляцией (`\u200E`), `Active` или остаток паузы (`Xm left` / `Xh Ym left`), кнопка `Switch`, удаление `✕` с диалогом подтверждения.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (по умолчанию `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (по умолчанию `false`; включение открывает явный диалог предупреждения и откатывается при отказе; выключение сразу закрывает шторку).

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — 10 вариантов: `System`, `English`, `فارسی`, `Русский`, `简体中文`, `العربية`, `Español`, `Türkçe`, `עברית`, `हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (по умолчанию `true`, также пишет `bidi_rtl_user_override = !checked`).
   - `switch_floating_pill` — `use_floating_pill` (по умолчанию `false`; переключает между кнопкой в верхней панели и перетаскиваемой пилюлей).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (по умолчанию `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`, диапазон **`75%–150%`**, шаг **`5%`** (16 шагов), по умолчанию **`100%`**.

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`, `Biometric` (показывается только если доступно с откатом на учётные данные устройства), `Numeric PIN`, `Pattern Lock` (все изменения сначала проверяют текущую блокировку).
   - `row_lock_timeout` (скрыто при `NONE`) — `Immediate` (`0s`), `15 seconds` (по умолчанию), `1 minute` (`60s`), `5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (по умолчанию `true`, видимо для PIN/Pattern при наличии биометрии).
   - `sheet_btn_change_credential` (только PIN/Pattern) и `sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (по умолчанию `false`, переключает `FLAG_SECURE`).

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (по умолчанию `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (по умолчанию `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (по умолчанию `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (default), 30, 60]`** мин (синхронизировано с `idle_sleep_enabled`).
   - `switch_notify_done` — `notify_agent_done` (по умолчанию `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (по умолчанию `false`).
   - `sheet_btn_test_notif` — отправляет тестовое уведомление.

5. **`V2Ray / Proxy` (`header_proxy`)** — см. [Главу 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`, `btn_proxy_install_core` / Update Core, `btn_proxy_import_core`, `btn_proxy_paste`, `btn_proxy_scan_qr`, `btn_proxy_sub`, `btn_proxy_ping` (нажатие = пинг активного или пакетный при остановке; **долгое нажатие** = пакетный пинг всех, выбор самого быстрого, перезапуск), `list_proxy_profiles` (нажатие = выбор; долгое нажатие = Копировать URI / Переименовать / Проверить все и отсортировать / Удалить недоступные; `✕` = удалить).
   - 4 переключателя области маршрутизации: `switch_proxy_scope_hub`, `switch_proxy_scope_downloads`, `switch_proxy_scope_webview`, `switch_proxy_scope_terminal`.

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`, `sheet_btn_logs`, `sheet_btn_clear_cache`, `sheet_btn_check_update`, `sheet_btn_reinstall_cli` (с диалогом подтверждения), `sheet_btn_phantom_fix` (копирует `adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"`), `sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`, по умолчанию `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`, по умолчанию `false`).
   - `sheet_btn_report_bug` — открывает прозрачный диалог предпросмотра и отправки отчёта об ошибке.

7. **`Offline Backup & Restore` (`header_backup`)** — см. [Главу 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`, `sheet_btn_backup_packages`, `sheet_btn_backup_workspace`, `sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`, по умолчанию `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`, по умолчанию `false`).
   - `sheet_btn_restore` + шкала прогресса, текст статуса и кнопка `Cancel`.

![Раздел резервного копирования и обновлений](../assets/ru/05-backup-updates.webp)

---

## 2. Плавающая кнопка / Floating Pill (`FloatingPillController.kt`)

- **Настройки (`antigravity_prefs`):** `pill_x_frac` (по умолчанию `1f` = правый край), `pill_y_frac` (по умолчанию `0.5f`), `pill_collapsed` (по умолчанию `false`).
- **Действия:** нажатие открывает Центр управления; **долгое нажатие** открывает меню быстрых действий; стрелка переключает свёрнутый режим (`‹`/`›`).
- **Перетаскивание и прилипание к краю:** срабатывает за пределами `scaledTouchSlop`, увеличивается до `1.04f`, ограничивается экраном, прилипает по горизонтали к ближайшему краю (`200ms` decelerate; отступ `6dp` в свёрнутом / `10dp` в развёрнутом виде), сохраняет `y_frac` в `[0.05f, 0.92f]`. Прозрачность в покое: `0.92f` развёрнута / `0.72f` свёрнута. Регистрирует `setSystemGestureExclusionRects` на всю область кнопки, чтобы системный жест «Назад» с края экрана не перехватывал перетаскивание.
- **Морфинг «заголовок ↔ пилюля»:** масштабируется `0.84f→1f` (`220ms`) при появлении и сжимается до `0.28f` (`260ms`), перемещаясь к кнопке в заголовке при скрытии.

---

## 3. Встроенный многовкладочный терминал и аппаратная клавиатура

![Встроенный многовкладочный терминал](../assets/ru/07-terminal.webp)

- **Масштаб шрифта (`term_text_size`):** по умолчанию **`28`**, диапазон **`16–56`**. Кнопки панели меняют на `±3`; щипок (pinch) ограничен диапазоном `[0.5f, 2.0f]`.
- **12 дополнительных клавиш:** `ESC`, `TAB`, `CTRL` (залипающая), `ALT` (залипающая), `↑`, `↓`, `←`, `→`, `/`, `-`, `|`, `~`.
- **Панель инструментов:** `Paste`, `Clear` (отправляет Ctrl+L `\u000c`), Zoom Out, Zoom In, Close, New Tab (`%d: <title>`, макс. 14 символов).
- **Жизненный цикл вкладок:** сессии с чистым выходом (`0` или `130`) закрываются автоматически; при ненулевом коде остаются открытыми (нажмите `ENTER` для перезапуска).
- **Сочетания клавиш аппаратной клавиатуры (`AntigravityKeyboardHandler.kt`, только Ctrl, без Alt/Shift):**
  - ``Ctrl + ` `` — Переключить терминал (работает и внутри терминала)
  - `Ctrl + K` — Открыть Центр управления
  - `Ctrl + R` — Перезагрузить интерфейс Hub
  - `Ctrl + =` / `+` — Увеличить масштаб · `Ctrl + -` — Уменьшить масштаб · `Ctrl + 0` — Сбросить масштаб

---

## 4. `AntigravityJsBridge` (`agent_bridge.js`)

Предпочитает ограниченный по origin канал `window.AntigravityBridge.postMessage(...)` (запасной вариант: `window.AntigravityAndroid.*`):
- **Кэш метаданных Blob:** откладывает `URL.revokeObjectURL` на `10s` после кликов; кэширует метаданные (очистка при 64 записях / 5 мин), чтобы скачиваемые blob-файлы сохраняли правильные имена.
- **Защита возобновления потока (`__agyNotifyHostResume`):** при возврате после `>= 2500ms` в фоне (или `>= 1500ms` по вызову хоста) отправляет `online`/`focus`/`visibilitychange`; перезагружает страницу только в середине стрима при 3.5 с нулевой активности DOM и отсутствии черновика (`20s` пауза).
- **Определение занятости/завершения агента:** следит за `[aria-busy="true"]` и видимыми кнопками Stop; отправляет `agent_done` после задач `>= 2500ms`, когда простой достигает `>= 2200ms` (`5s` пауза уведомлений).
- **Определение квоты и региона:** оборачивает только `fetch`/`XHR` (читает до `64 KB` при ошибках, `16 KB` при успешном JSON, пауза `15s`); отличает блокировки IP-геолокации (`"user location is not supported"`) от ответов о недоступности аккаунта.
- **Снимок темы:** наблюдатель с задержкой (`250ms+`) на `<html>`/`<body>`; извлекает цвета для `HubThemeSnapshot`.
- **Кнопка управления в заголовке (`#agy-header-controls-btn`):** монтируется рядом с кнопками верхней панели Hub, когда режим Floating Pill выключен.
- **Встроенный тестер микрофона (`#agy-mic-tester-card`):** живой индикатор `AudioContext` `AnalyserNode` + `MediaRecorder` (`audio/webm;codecs=opus`, запасной `audio/webm`) с **автоостановкой через 10 с** и воспроизведением.
- **Пункт вложения из галереи:** вставляет `"Photos & Gallery"` в меню загрузки, временно задавая `accept="image/*"` на `300–350ms`.
- **Жест свайпа к проектам:** перехватывающий слушатель касаний (`dx >= 85px`, `dt <= 650ms`, игнорирует `clientX < 28px` для системного свайпа «Назад», а также поля ввода/код/диффы).
- **Вставка изображений (`buildPasteImageJs`):** декодирует Base64 → `File` → `DataTransfer` → вызывает `ClipboardEvent('paste')`.

---

## 5. Работа с файлами, входящие «Поделиться» и всплывающие окна WebView

### Лимиты и уменьшение изображений (`AntigravityFileHelper.kt`)
- **Лимит загрузки Base64 / `blob:`:** `25 MB` (потоковая запись блоками по 64 KB).
- **Лимит локальной HTTP-загрузки:** `250 MB`.
- **Лимит вставляемого изображения:** `15 MB`; изображения `> 2048px` (не GIF) уменьшаются до `2048px` (`1536px` на устройствах с малым объёмом ОЗУ, JPEG q90).
- **Безопасность имён файлов:** декодирование RFC 5987 `filename*=...`, сохранение Unicode/RTL, удаление обхода каталогов и управляющих символов, макс. `120` символов, уникальные суффиксы ` (1)`..` (9999)` с сохранением `.tar.zst`.
- **Исправление MIME по магическим байтам:** определяет PDF, PNG, JPEG, GIF, WebP, ZIP, ZST, GZIP, SVG, HTML; удаляет ошибочные расширения `.bin`.
- **Цепочка запасных путей загрузки:** публичная `Downloads/` (если есть право записи) → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`) → `Downloads/` приложения.
- **Меню «Поделиться» (`TermuxOpenReceiver.java`):** сохраняет переданные файлы в `~/storage/shared/Download/AntigravityInbox/` (или `~/inbox/` без публичного доступа). `ContentProvider` проверяет канонические пути внутри каталогов файлов/хранилища и принудительно открывает файлы свойств только для чтения.

### Безопасность всплывающего WebView (`WebViewPopupHelper.kt`)
- Размер `94% × 88%` с панелью `Browser` + `✕`; `allowFileAccess=false`, `allowContentAccess=false`, `MIXED_CONTENT_NEVER_ALLOW`, удаляет `; wv)` / `Version/4.0 `.
- Перенаправляет доверенные URI Hub обратно в основной WebView; блокирует схемы, отличные от `http`/`https`/`about`; разрешает OAuth/расширения во всплывающих окнах (`linear.app`, `github.com`, `slack.com`, `notion.so`, `figma.com`, `vercel.com`, `gitlab.com`, `atlassian.com`, `jira.com`, `accounts.google.com`, `apis.google.com`).

---

## 6. Сон в простое, wake lock, уведомления, плитки и синхронизация темы

- **Сон в простое (`AntigravityBackgroundController.kt`):** останавливает локальный Hub **и** прокси Xray, когда `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (по умолчанию `15 min`). Интервал опроса: `60s` удалённый, `30s` фон/экран в простое / `5s` при занятом агенте, `60s`/`120s` в фоне при мёртвом Hub, `min(60s, remaining)` в фоне в ожидании сна.
- **Wake Lock:** авто WakeLock (`auto_cpu_wakelock`, по умолчанию `true`) удерживает `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` только пока агент занят; ручной WakeLock (`cpu_wakelock`, по умолчанию `false`) работает независимо.
- **Уведомления (`AntigravityNotifier.kt`):** единый канал `antigravity_agent_done` (`IMPORTANCE_HIGH`, вибрация ВКЛ); ротируемые ID `4402..4417` для завершения задач, ID `4418` для ссылок входа (игнорирует переключатели).
- **Плитки быстрых настроек (Quick Settings):**
  - `AntigravityTileService` (`Antigravity Hub`) — открывает приложение или отправляет `ACTION_STOP_SERVICE`.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — переключает прокси Xray (`startWithFailover`) или открывает Центр управления при отсутствии ядра/профиля.
- **Синхронизация темы (`HubThemeSnapshot.kt`):** вычисляет `isDark` по яркости `surfaceBg` (`<0.5`); контролирует контрастность (`>=7.0` основной, `>=4.5` вторичный, насыщенность акцента `>=35`, иначе запасной `#3B82F6`).
- **Тематическая иконка Android 13+:** `ic_antigravity_monochrome.xml` подключён через `<monochrome>` в обоих XML адаптивной иконки.
- **Монитор ресурсов:** PSS приложения (МБ), RSS Hub (МБ, из `/proc/<hub.pid>/status`), кэшированная версия `agy --version` (таймаут 2 с).
