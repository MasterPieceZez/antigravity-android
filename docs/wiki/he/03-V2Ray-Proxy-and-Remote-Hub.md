<div dir="rtl">

# 03 — פרוקסי V2Ray ו-Remote Hub (תיעוד מלא)

[← ממשק משתמש, מרכז בקרה וטרמינל](02-UI-Control-Center-and-Terminal.md) | [דף הבית של הוויקי](README.md) | [הבא: חשבונות, גיבוי ועדכונים →](04-Accounts-Backup-and-Updates.md)

![חלונית פרוקסי V2Ray](../assets/he/03-proxy.webp)

## 1. פרוקסי V2Ray / Xray-Core מובנה (ללא `VpnService`)

ממומש ב-**`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`**, ו-**`AntigravityProxyTileService.kt`**. מריץ קובץ בינארי מקומי של Xray-core (`~/.agy_proxy/xray`) מבלי לתפוס את משבצת ה-`VpnService` של אנדרואיד, כך ששאר האפליקציות וה-VPN של המערכת נשארים ללא שינוי.

### פורטים, נתיבים, משתני סביבה ומפתחות העדפות
- **כניסת SOCKS5 מקומית:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`, `auth: "noauth"`, `udp: true`)
- **כניסת HTTP מקומית:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **Sniffing בשתי הכניסות:** `enabled: true`, `destOverride: ["http","tls","quic"]`, `routeOnly: true`
- **קבצים תחת `~/.agy_proxy/`:** `xray` (מותקן אם `> 100 KB`, הרשאות `0755`), `config.json` (`0600`), `xray.log` (`0600`), `xray.pid`, `version`, ואופציונלית `geoip.dat` / `geosite.dat`
- **סביבת תהליך בן של Xray:** `XRAY_LOCATION_ASSET=$PROXY_DIR`, `GOMEMLIMIT=48MiB`, `GOGC=50`
- **הצפנת Keystore:** כינוי `antigravity_proxy_profiles_v1` דרך `ResilientCredentialCipher`
- **`SharedPreferences` (`antigravity_prefs`):** `agy_proxy_enabled` (`false`), `agy_proxy_active_id`, `agy_proxy_profiles_enc`, `agy_proxy_scope_hub` (`true`), `agy_proxy_scope_downloads` (`true`), `agy_proxy_scope_webview` (`true`), `agy_proxy_scope_terminal` (`false`), `agy_proxy_last_sub_url` (`""`)

### מגבלות וזמני המתנה (Timeouts)
- **`MAX_PROFILES = 40`** (נאכף בהוספה, שמירה, ייצוא, ייבוא ומיזוג מנוי)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`, `read 15s`, עוקב אחר הפניות)
- **שליפת תג גרסה של Xray:** `connect 6s`, `read 8s` (קבוע fallback: `v26.11.9`)
- **חיבור הורדה:** `connect 10s`, `read 30s`, מקסימום `5` הפניות (רשימת היתרים של HTTPS: `github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`)
- **בדיקת גרסה בינארית:** `xray version`, timeout של `5s`
- **המתנה לקשירת פורט בהפעלה:** `35 × 100ms` (`3.5s`) דוגם את `127.0.0.1:20809`
- **רצף עצירה:** `SIGTERM` (מאומת ש-`/proc/<pid>/cmdline` מכיל `"xray"`), ‏`3 × 50ms`, ואז `SIGKILL`
- **בדיקת HTTP ping פעילה (`testLatencyMs`):** `GET https://www.gstatic.com/generate_204` דרך `127.0.0.1:20809` (timeout של `5s`, HTTP `200..399`)
- **בדיקת TCP ping קבוצתית (`testAllProfilesLatencyAndPickFastest`):** `Socket.connect` גולמי עם `Semaphore(6)`, timeout של `3s` (**לא** בודק לחיצת יד TLS/REALITY מלאה); סמן בלתי נגיש `-2L`, לא נבדק `-1L`

### סכמות URI ופרוטוקולים נתמכים
- **`vless://`** — פורט ברירת מחדל `443`, `encryption` ברירת מחדל `"none"`, `flow` אופציונלי, `security` ברירת מחדל `"none"`
- **`vmess://`** — Base64 JSON (`add`, `port`, `id`, `aid`, `scy`, `ps`, `net`, `tls`, `sni`, `host`, `path`, `alpn`, `fp`)
- **`trojan://`** — פורט ברירת מחדל `443`, סיסמה מ-userInfo, `security` ברירת מחדל `"tls"`
- **`ss://`** — SIP002 (`base64(method:password)@host:port` או טקסט רגיל, תומך ב-`@` בתוך סיסמאות) ופורמט ישן `base64(method:password@host:port)`; תומך ב-IPv6 `[host]:port`; מתעלם מ-`?plugin=...`
- **JSON גולמי של Xray** — הדבקה ישירה בלבד (חייב להתחיל ב-`{` ולהכיל `outbounds[]` לא ריק)

### שכבות תעבורה ובלוקי אבטחה (`buildStreamSettings`)
- **אבטחה:** `tls` (`serverName`, `fingerprint`, `alpn[]`, `allowInsecure`) ו-`reality` (`serverName`, `fingerprint` ברירת מחדל `"chrome"`, `publicKey`/`pbk`, `shortId`/`sid`, `spiderX`/`spx`, `mldsa65Verify`/`pqv`)
- **שכבות תעבורה:** `tcp`/`raw` (`headerType=http`), `ws` (`path`, `host` בלתי תלוי), `grpc` (`serviceName`, `authority`, `multiMode`), `httpupgrade` (`path`, `host`), `xhttp`/`splithttp` (`path`, `host`, `mode`, `extra` ב-JSON), `http`/`h2` (`path`, `host[]` מופרד בפסיקים)
- **DNS ברירת מחדל (תצורות קישור שיתוף):** `https://1.1.1.1/dns-query`, `https://8.8.8.8/dns-query`, `localhost` (`queryStrategy: "UseIPv4"`)

### הגדרות Outbound שטוחות והשטחה אוטומטית של JSON ישן
- מנתחי קישורי שיתוף פולטים **`settings` שטוחים** ישירות (תואם ל-`Xray-core v26.12.22+` מודרני):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (רץ אוטומטית במהלך `buildFullXrayConfigJson`) משטח את `settings.vnext[0].users[0]` הישן (`vless`/`vmess`) ואת `settings.servers[0]` (`trojan`/`shadowsocks`) אל `settings` שטוחים.
- **`ensurePrivateBypassRouting()`** מוסיף בהתחלה כלל עקיפת loopback (`127.0.0.0/8`, `::1/128` → `direct`) ל-`routing.rules` קיימים, או יוצר עקיפת טווחים פרטיים מלאה (`127/8`, `::1/128`, `10/8`, `172.16/12`, `192.168/16`).

### הורדת Xray-Core וייבוא מקומי
- מוריד קודם את `Xray-android-arm64-v8a.zip` או `Xray-android-amd64.zip` + `.dgst`; מאמת `SHA2-256 = <64 hex>` לפני חילוץ (זורק `SecurityException` במקרה של אי-התאמה).
- **ייבוא ידני (`importCoreFromUri`):** מקבל `.zip` (`PK`) או ELF גולמי (`\x7fELF`), בודק גרסה באמצעות `xray version`.
- **מגבלת `armeabi-v7a` (`arm7`):** `XTLS/Xray-core` אינו מפרסם ארכיון `android-arm32`, ולכן `selectXrayAssetName` מחזיר `null`.

### מנויים (מה כן ומה לא נתמך)
- **נתמך:** כתובות `http://` ו-`https://`, רשימות URI בטקסט רגיל **או** בקידוד Base64 (סטנדרטי או URL-safe Base64), מניעת כפילויות אוטומטית לפי URI חתוך (עד 40 פרופילים), שמירת ה-URL האחרון.
- **לא נתמך:** `hysteria2://`, `tuic://`, `wireguard://`, `socks://`, `ssr://`, Clash/Mihomo YAML, Sing-box JSON, SIP008 JSON, JSON גולמי של Xray בתוך גוף מנוי, קבצים `> 2 MiB`, או רענון אוטומטי ברקע.

### `ProxyRoutingScope` ו-Failover
- **`hubEnabled` (`true`):** מזריק את `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`), ‏`ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`), ו-`NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) לתוך `agy --hub`.
- **`downloadsEnabled` (`true`):** מנתב את מתקין ה-CLI, מוריד Xray, ו-`InAppUpdater` דרך `getJavaNetProxy`.
- **`webViewEnabled` (`true`):** משתמש ב-AndroidX `ProxyController` (`127.0.0.1:20809`, עוקף `<-loopback>`, `localhost`, `127.0.0.1`, `[::1]`, וטווחי RFC1918).
- **`terminalEnabled` (`false`):** מייצא משתני סביבה של פרוקסי בלשוניות טרמינל מובנה **חדשות**.
- **Failover (`startWithFailover`):** אם הצומת הפעיל נכשל ו-`profiles.size > 1`, מבצע ping קבוצתי לאחרים ומנסה פעם אחת את המהיר ביותר. `lifecycleMutex` מגן על `start()`, החלפת הורדה, והחלפת ייבוא.

---

## 2. Remote / Custom Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

![דיאלוג Remote / Custom Hub](../assets/he/04-remote-hub.webp)

- **מאגר פרופילים:** `antigravity_prefs` / `remote_hub_profiles_json`, ‏**`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`), מניעת כפילויות לפי `id` או `url` לא תלוי רישיות, ממוין לפי `lastUsedAt` בסדר יורד.
- **נורמליזציית URL (`normalizeCustomHubUrl`):** מקבל `http://`/`https://` או `host:port[/path]` חשוף (מתאים ל-`^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`, מוסיף `http://` בהתחלה), פורט `1..65535`, שומר על מקטע טוקן `#t=`.
- **Google Remote Control:** `https://antigravity.google.com/` (HTTPS בלבד, מאפשר מארחי אימות של גוגל בתוך WebView, לעולם אינו נשמר אוטומטית כפרופיל מותאם, לעולם אינו מתיר עקיפת SSL חתום-עצמית).
- **חשיפה ברשת מקומית (`expose_hub_lan`):** מגדיר `ANTIGRAVITY_CDE=true` בהפעלת ה-Hub המקומי ופותח את **Show LAN QR** (מקודד `http://<lanIp>:4400/[#<fragment>]` כקוד QR של ZXing בגודל `560×560`).
- **צימוד QR:** סריקה ממלאת את שדה ה-URL כשהדיאלוג פתוח, או מציעה לשמור ולהתחבר כשהוא סגור.
- **בדיקת נקודת קצה ומקור (`probeHubEndpoint`, timeout של 4s):** שולח `GET` (`100..599` נגיש) ובנוסף `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat`; HTTP `401`/`403` ללא `Access-Control-Allow-Origin` / `WWW-Authenticate` מתריע `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`). מתריע אם חסר טוקן `/#t=`.
- **אימות HTTP Basic Auth:** בודק אישורים שמורים ב-`WebViewDatabase`; מציג דיאלוג שם משתמש/סיסמה מותאם לערכת הנושא; **Clear saved logins** מנקה את `WebViewDatabase` לאחר אישור.
- **אישור SSL חתום-עצמית:** מבטל אלא אם כל התנאים מתקיימים: Hub מותאם שאינו גוגל, URL לא ריק, אינו URL של אימות גוגל/Remote Control, ו-`isTrustedHubUri(url)`. האישור הוא **בזיכרון למשך הסשן בלבד** (`sessionApprovedSslKeys` עם מפתח `"$origin#${error.primaryError}"`).
- **אזהרת Cleartext HTTP:** אזהרת `Toast.LENGTH_LONG` שאינה חוסמת בכל התחברות למארח `http://` שאינו `localhost`, `127.0.0.1`, או `::1`.

</div>
