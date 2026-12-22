# 03 — Прокси V2Ray и удалённый Hub (Полный справочник)

[← Интерфейс, Центр управления и терминал](02-UI-Control-Center-and-Terminal.md) | [Главная Вики](README.md) | [Далее: Аккаунты, резервное копирование и обновления →](04-Accounts-Backup-and-Updates.md)

![Панель V2Ray / Прокси](../assets/ru/03-proxy.webp)

## 1. Встроенный прокси V2Ray / Xray-Core (без `VpnService`)

Реализован в **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`** и **`AntigravityProxyTileService.kt`**. Запускает локальный для приложения бинарник Xray-core (`~/.agy_proxy/xray`), не занимая слот Android `VpnService`, поэтому другие ваши приложения и системные VPN остаются нетронутыми.

### Порты, пути, переменные окружения и ключи настроек
- **Локальный входящий SOCKS5:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`, `auth: "noauth"`, `udp: true`)
- **Локальный входящий HTTP:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **Sniffing на обоих входах:** `enabled: true`, `destOverride: ["http","tls","quic"]`, `routeOnly: true`
- **Файлы в `~/.agy_proxy/`:** `xray` (устанавливается если `> 100 KB`, `0755`), `config.json` (`0600`), `xray.log` (`0600`), `xray.pid`, `version`, опционально `geoip.dat` / `geosite.dat`
- **Окружение дочернего процесса Xray:** `XRAY_LOCATION_ASSET=$PROXY_DIR`, `GOMEMLIMIT=48MiB`, `GOGC=50`
- **Шифрование Keystore:** алиас `antigravity_proxy_profiles_v1` через `ResilientCredentialCipher`
- **SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`), `agy_proxy_active_id`, `agy_proxy_profiles_enc`, `agy_proxy_scope_hub` (`true`), `agy_proxy_scope_downloads` (`true`), `agy_proxy_scope_webview` (`true`), `agy_proxy_scope_terminal` (`false`), `agy_proxy_last_sub_url` (`""`)

### Лимиты и таймауты
- **`MAX_PROFILES = 40`** (действует при добавлении, сохранении, экспорте, импорте и объединении подписок)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`, `read 15s`, следует редиректам)
- **Запрос тега релиза Xray:** `connect 6s`, `read 8s` (резервная константа: `v26.11.9`)
- **Подключение при загрузке:** `connect 10s`, `read 30s`, макс. `5` редиректов (HTTPS-список разрешённых доменов: `github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`)
- **Проверка версии бинарника:** `xray version`, таймаут `5s`
- **Ожидание привязки при старте:** `35 × 100ms` (`3.5s`) опрос `127.0.0.1:20809`
- **Последовательность остановки:** `SIGTERM` (проверяет, что `/proc/<pid>/cmdline` содержит `"xray"`), `3 × 50ms`, затем `SIGKILL`
- **Активный HTTP-пинг (`testLatencyMs`):** `GET https://www.gstatic.com/generate_204` через `127.0.0.1:20809` (таймаут `5s`, HTTP `200..399`)
- **Пакетный TCP-пинг (`testAllProfilesLatencyAndPickFastest`):** сырой TCP `Socket.connect` с `Semaphore(6)`, таймаут `3s` (**не** проверяет полное рукопожатие TLS/REALITY); метка недоступного `-2L`, непроверенного `-1L`

### Поддерживаемые схемы URI и протоколы
- **`vless://`** — порт по умолчанию `443`, `encryption` по умолчанию `"none"`, опциональный `flow`, security по умолчанию `"none"`
- **`vmess://`** — Base64 JSON (`add`, `port`, `id`, `aid`, `scy`, `ps`, `net`, `tls`, `sni`, `host`, `path`, `alpn`, `fp`)
- **`trojan://`** — порт по умолчанию `443`, пароль из userInfo, security по умолчанию `"tls"`
- **`ss://`** — SIP002 (`base64(method:password)@host:port` или открытый текст, поддерживается `@` внутри пароля) и устаревший `base64(method:password@host:port)`; поддерживается IPv6 `[host]:port`; `?plugin=...` игнорируется
- **Сырой JSON Xray** — только при прямой вставке (должен начинаться с `{` и содержать непустой массив `outbounds[]`)

### Транспорты и блоки безопасности (`buildStreamSettings`)
- **Безопасность:** `tls` (`serverName`, `fingerprint`, `alpn[]`, `allowInsecure`) и `reality` (`serverName`, `fingerprint` по умолчанию `"chrome"`, `publicKey`/`pbk`, `shortId`/`sid`, `spiderX`/`spx`, `mldsa65Verify`/`pqv`)
- **Транспорты:** `tcp`/`raw` (`headerType=http`), `ws` (`path`, независимый `host`), `grpc` (`serviceName`, `authority`, `multiMode`), `httpupgrade` (`path`, `host`), `xhttp`/`splithttp` (`path`, `host`, `mode`, JSON `extra`), `http`/`h2` (`path`, разделённый запятыми `host[]`)
- **DNS по умолчанию (конфиги из ссылок):** `https://1.1.1.1/dns-query`, `https://8.8.8.8/dns-query`, `localhost` (`queryStrategy: "UseIPv4"`)

### Плоский формат Outbound и автопреобразование устаревшего JSON
- Парсеры ссылок сразу формируют **плоский `settings`** (совместимый с современным `Xray-core v26.12.22+`):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (запускается автоматически в `buildFullXrayConfigJson`) преобразует старые `settings.vnext[0].users[0]` (`vless`/`vmess`) и `settings.servers[0]` (`trojan`/`shadowsocks`) в плоский `settings`.
- **`ensurePrivateBypassRouting()`** добавляет в начало существующего `routing.rules` правило обхода loopback (`127.0.0.0/8`, `::1/128` → `direct`) либо создаёт полный обход приватных диапазонов (`127/8`, `::1/128`, `10/8`, `172.16/12`, `192.168/16`).

### Загрузка ядра Xray-Core и локальный импорт
- Сначала загружает `Xray-android-arm64-v8a.zip` или `Xray-android-amd64.zip` + `.dgst`; проверяет `SHA2-256 = <64 hex>` до распаковки (выбрасывает `SecurityException` при несовпадении).
- **Ручной импорт (`importCoreFromUri`):** принимает `.zip` (`PK`) или сырой ELF (`\x7fELF`), определяет версию через `xray version`.
- **Ограничение `armeabi-v7a` (`arm7`):** `XTLS/Xray-core` не публикует архив `android-arm32`, поэтому `selectXrayAssetName` возвращает `null`.

### Подписки (что поддерживается и что НЕ поддерживается)
- **Поддерживается:** URL `http://` и `https://`, списки URI в виде обычного текста **или** в Base64 (стандартный или URL-safe Base64), автодедупликация по обрезанному URI (до 40 профилей), запоминание последнего URL.
- **НЕ поддерживается:** `hysteria2://`, `tuic://`, `wireguard://`, `socks://`, `ssr://`, Clash/Mihomo YAML, Sing-box JSON, SIP008 JSON, сырой Xray JSON внутри тела подписки, ответы `> 2 MiB`, автоматическое фоновое обновление.

### `ProxyRoutingScope` и отработка отказов (Failover)
- **`hubEnabled` (`true`):** передаёт `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`), `ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`) и `NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) в `agy --hub`.
- **`downloadsEnabled` (`true`):** направляет установщик CLI, загрузчик Xray и `InAppUpdater` через `getJavaNetProxy`.
- **`webViewEnabled` (`true`):** использует AndroidX `ProxyController` (`127.0.0.1:20809`, обходя `<-loopback>`, `localhost`, `127.0.0.1`, `[::1]`, диапазоны RFC1918).
- **`terminalEnabled` (`false`):** экспортирует переменные прокси в **новых** вкладках встроенного терминала.
- **Failover (`startWithFailover`):** если активный узел не запускается и `profiles.size > 1`, выполняет пакетный пинг остальных и один раз пробует самый быстрый. `lifecycleMutex` защищает `start()`, замену при загрузке и при импорте.

---

## 2. Удалённый / пользовательский Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

![Диалог удалённого / пользовательского Hub](../assets/ru/04-remote-hub.webp)

- **Хранилище профилей:** `antigravity_prefs` / `remote_hub_profiles_json`, **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`), дедупликация по `id` или регистронезависимому `url`, сортировка по убыванию `lastUsedAt`.
- **Нормализация URL (`normalizeCustomHubUrl`):** принимает `http://`/`https://` или голый `host:port[/path]` (соответствует `^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`, дописывает `http://`), порт `1..65535`, сохраняет фрагмент токена `#t=`.
- **Google Remote Control:** `https://antigravity.google.com/` (строго HTTPS, разрешает хосты авторизации Google внутри WebView, никогда не сохраняется автоматически как пользовательский профиль, никогда не разрешает обход самоподписанного SSL).
- **Доступ из LAN (`expose_hub_lan`):** задаёт `ANTIGRAVITY_CDE=true` при запуске локального Hub и открывает кнопку **Show LAN QR** (кодирует `http://<lanIp>:4400/[#<fragment>]` в QR-код ZXing `560×560`).
- **Сопряжение по QR:** сканирование заполняет поле URL при открытом диалоге либо предлагает сохранить и подключиться при закрытом.
- **Проверка эндпоинта и Origin (`probeHubEndpoint`, таймаут 4 с):** отправляет `GET` (`100..599` считается доступным) и `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat`; HTTP `401`/`403` без `Access-Control-Allow-Origin` / `WWW-Authenticate` выводит предупреждение `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`). Предупреждает при отсутствии токена `/#t=`.
- **HTTP Basic Auth:** проверяет сохранённые учётные данные в `WebViewDatabase`; открывает диалог логина/пароля в теме приложения; **Clear saved logins** очищает `WebViewDatabase` после подтверждения.
- **Одобрение самоподписанного SSL:** отклоняет, если не выполнены ВСЕ условия: не Google пользовательский Hub, непустой URL, не URL авторизации Google / Remote Control, `isTrustedHubUri(url)`. Одобрение действует **только в памяти текущей сессии** (`sessionApprovedSslKeys` с ключом `"$origin#${error.primaryError}"`).
- **Предупреждение о незашифрованном HTTP:** неблокирующий `Toast.LENGTH_LONG` при каждом подключении к `http://`-хосту, отличному от `localhost`, `127.0.0.1` или `::1`.
