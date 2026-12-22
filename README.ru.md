# Antigravity for Android

[English](README.md) | [فارسی](README.fa.md) | [العربية](README.ar.md) | [עברית](README.he.md) | [Español](README.es.md) | **Русский** | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

Неофициальное автономное Android-приложение для **Google Antigravity (`agy`)**. Оно объединяет среду Linux на базе Termux в одном APK (`com.agy.os`), запускает `agy --hub` локально без root и PRoot и открывает веб-интерфейс Antigravity в полноэкранном WebView.

> Не связано с Google LLC или проектом Termux.
>
> **Полная документация (Вики):** [Обзор вики (все 9 языков)](docs/wiki/README.md) · [Вики на русском](docs/wiki/ru/README.md)

## Предварительный просмотр

![Antigravity for Android UI Preview](docs/preview.png)

## Что входит в комплект

- **Автономная среда Linux (`com.agy.os`):** объединяет bootstrap Termux, foreground-сервис и многовкладочный терминал в одном APK — устанавливается без конфликтов рядом с обычным Termux.
- **Полноэкранный Hub WebView + удалённые хабы:** запускает локальный `agy --hub` (`localhost:4400`) или подключается к удалённым/пользовательским хабам (LAN, Tailscale, SSH-туннель, Google Remote Control) с поддержкой всплывающих окон OAuth и расширений, HTTP Basic Auth, запросов для самоподписанных SSL-сертификатов, сопряжения по QR-коду, ввода с микрофона и нативной загрузки/выгрузки файлов (RFC 5987 + восстановление MIME по магическим байтам).
- **Встроенный прокси V2Ray / Xray-core (без `VpnService`):** поддерживает `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6), `VMess`, `Trojan` и `Shadowsocks` (включая SIP002), обычные и Base64-подписки по URL (до 40 профилей), сканирование QR-кодов, прямой импорт JSON Xray, тест задержки и сортировку по самому быстрому узлу, совместимость с плоскими outbound в `Xray-core v26.12.22+`, раздельные переключатели маршрутизации (Hub, Загрузки и обновления, WebView, Терминал) и плитку прокси в быстрых настройках.
- **9 языков + умный BiDi/RTL:** полный перевод интерфейса Android и веб-интерфейса Hub на **английский (`en`), персидский (`fa`), арабский (`ar`), иврит (`he`), испанский (`es`), русский (`ru`), турецкий (`tr`), хинди (`hi`) и упрощённый китайский (`zh-CN`)**, встроенный офлайн-шрифт **Vazirmatn** и строгая фиксация LTR для блоков кода, диффов, предпросмотра JSON и терминалов.
- **Несколько аккаунтов и переключение при квоте:** зашифрованные в Android Keystore снимки учётных данных с автоматическим переключением между сохранёнными аккаунтами при исчерпании квоты.
- **Блокировка приложения и приватность:** разблокировка по биометрии, числовому PIN-коду или графическому ключу 3×3, настраиваемая задержка автоблокировки и защита экрана в списке недавних приложений (`FLAG_SECURE`).
- **Центр управления и плавающая пилюля:** Центр управления в формате аккордеона с темой, подстроенной под Hub, плитки быстрых настроек, сон неактивного хаба и автоматический wake lock, уведомления о завершении задач агента и папка приёма из меню «Поделиться» (`~/inbox` или `Download/AntigravityInbox`).
- **Встроенный многовкладочный терминал:** кнопки «Вставить»/«Очистить», дополнительный ряд клавиш (`ESC`, `TAB`, залипающие `CTRL`/`ALT`, стрелки, символы) и масштабирование шрифта.
- **Офлайн-резервное копирование и перенос из Termux:** встроенный `zstd 1.5.7` для выборочных и полных бэкапов `.tar.zst`, проверки целостности `zstd -t`, восстановления с исправлением прав `0755` и переноса существующих установок Termux.
- **Встроенное обновление:** жёстко закреплённые URL релизов GitHub, проверка `SHA256SUMS.txt`, опциональный бета-канал и лёгкие `lite`-обновления, сохраняющие вашу среду Linux.
- **Добровольная зашифрованная отправка отчётов об ошибках:** строго **выключена по умолчанию**, однократный запрос, точный предпросмотр JSON с переключателями, глубокая фильтрация секретов и шифрование `RSA-OAEP-256 + AES-256-GCM` (`https://bugs.plazix.xyz/v1/report`, без логирования IP, автоудаление через 14 дней). См. [`docs/PRIVACY.md`](docs/PRIVACY.md).
- **Тематическая иконка Android 13+:** поддержка монохромной адаптивной иконки рабочего стола.
- **Экспериментальная гибридная поддержка `arm7`:** APK `armeabi-v7a` для бюджетных телефонов с **64-битным ядром AArch64 и 32-битной прошивкой Android** (`zygote32` / `armv8l`), использующий изолированную `glibc 2.44` + `agy.va39`.

## Установка

### Чистая установка
1. Скачайте подходящий APK со страницы [Releases](https://github.com/MasterPieceZez/antigravity-android/releases):
   - **Стандартные 64-битные смартфоны:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (рекомендуется)
   - **Эмуляторы x86_64 / Chromebook:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **Экспериментальные устройства с 32-битной прошивкой и 64-битным ядром (например, Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (см. [вики «Архитектура и установка»](docs/wiki/ru/01-Architecture-and-Setup.md))
   - **Обновление приложения на месте (сохраняет ваше окружение):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. Откройте приложение, при запросе предоставьте опциональные разрешения и нажмите **Установить Antigravity автоматически**.

### Перенос из существующего Termux
В вашем текущем приложении Termux выполните:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Затем откройте Antigravity и выберите **Импорт бэкапа / перенос из Termux (.tar.zst)**. Пути внутри архива будут автоматически переназначены на `com.agy.os`.

## Документация (Вики)

| Раздел | Описание |
|---|---|
| [Главная вики](docs/wiki/ru/README.md) | Обзор и быстрая навигация |
| [01 — Архитектура и установка](docs/wiki/ru/01-Architecture-and-Setup.md) | Внутреннее устройство, `com.agy.os`, чистая установка, гибрид `arm7`, перенос из Termux |
| [02 — Интерфейс, Центр управления и терминал](docs/wiki/ru/02-UI-Control-Center-and-Terminal.md) | WebView, Центр управления, плавающая пилюля, терминал, плитки, уведомления |
| [03 — Прокси V2Ray и удалённый хаб](docs/wiki/ru/03-V2Ray-Proxy-and-Remote-Hub.md) | Прокси Xray-core, переключатели маршрутизации, подписки, хабы LAN/Tailscale/SSH |
| [04 — Аккаунты, резервное копирование и обновления](docs/wiki/ru/04-Accounts-Backup-and-Updates.md) | Мультиаккаунт Keystore, бэкап/восстановление `.tar.zst`, `InAppUpdater` |
| [05 — Языки, безопасность и диагностика](docs/wiki/ru/05-Languages-Security-and-Diagnostics.md) | 9 локалей, RTL/BiDi, блокировка приложения, шифрованные баг-репорты, устранение неполадок |

## Замечания по безопасности
- Локальный мост на `127.0.0.1:4401` проверяет заголовки `Origin` и требует случайный токен на каждую установку в `~/.agy_bridge/bridge.token` (`0600`).
- `network_security_config.xml` принудительно требует HTTPS для доменов Google Remote Control, OAuth и GitHub, но разрешает HTTP для `localhost`/`127.0.0.1` и настроенных пользователем хабов LAN/Tailscale/SSH (с предупреждением в приложении для удалённых URL без HTTPS). Доступ к `file://` в WebView отключён.
- Необязательная отправка отчётов об ошибках **выключена по умолчанию**, позволяет просмотреть содержимое перед отправкой, проходит глубокую фильтрацию и защищена сквозным шифрованием (`RSA-OAEP-256 + AES-256-GCM`). См. [`docs/PRIVACY.md`](docs/PRIVACY.md).

## Поддержка и пожертвования

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **Сеть:** TON (The Open Network)
- **Актив:** Gram (`GRAM`)
- **Адрес кошелька:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## Лицензия
- **GPL-3.0**, форк [termux/termux-app](https://github.com/termux/termux-app).
- Создано с помощью ИИ и протестировано на реальных устройствах (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36 и эталонном гибридном устройстве `arm7` Samsung Galaxy A13 `SM-A137F`).
