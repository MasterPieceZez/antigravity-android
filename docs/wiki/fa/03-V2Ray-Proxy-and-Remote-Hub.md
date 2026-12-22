<div dir="rtl">

# ۰۳ — پروکسی V2Ray و هاب ریموت (مرجع کامل)

[→ رابط کاربری، مرکز کنترل و ترمینال](02-UI-Control-Center-and-Terminal.md) | [صفحه اصلی ویکی](README.md) | [بعدی: حساب‌های کاربری، پشتیبان‌گیری و به‌روزرسانی ←](04-Accounts-Backup-and-Updates.md)

![پنل V2Ray / پروکسی](../assets/fa/03-proxy.webp)

## ۱. پروکسی داخلی V2Ray / Xray-Core (بدون `VpnService`)

پیاده‌سازی‌شده در **`AntigravityProxyConfig.kt`**، **`AntigravityProxyManager.kt`** و **`AntigravityProxyTileService.kt`**. یک باینری محلی Xray-core (`~/.agy_proxy/xray`) را بدون اشغال جایگاه `VpnService` اندروید اجرا می‌کند، بنابراین سایر اپلیکیشن‌ها و VPNهای سیستمی شما دست‌نخورده باقی می‌مانند.

### پورت‌ها، مسیرها، متغیرهای محیطی و کلیدهای ترجیحات
- **ورودی محلی SOCKS5:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`، `auth: "noauth"`، `udp: true`)
- **ورودی محلی HTTP:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **اسنیفینگ روی هر دو ورودی:** `enabled: true`، `destOverride: ["http","tls","quic"]`، `routeOnly: true`
- **فایل‌های داخل `~/.agy_proxy/`:** `xray` (در صورت حجم `> 100 KB` نصب می‌شود، `0755`)، `config.json` (`0600`)، `xray.log` (`0600`)، `xray.pid`، `version`، و فایل‌های اختیاری `geoip.dat` / `geosite.dat`
- **متغیرهای محیطی پردازش فرزند Xray:** `XRAY_LOCATION_ASSET=$PROXY_DIR`، `GOMEMLIMIT=48MiB`، `GOGC=50`
- **رمزنگاری Keystore:** نام مستعار `antigravity_proxy_profiles_v1` از طریق `ResilientCredentialCipher`
- **SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`)، `agy_proxy_active_id`، `agy_proxy_profiles_enc`، `agy_proxy_scope_hub` (`true`)، `agy_proxy_scope_downloads` (`true`)، `agy_proxy_scope_webview` (`true`)، `agy_proxy_scope_terminal` (`false`)، `agy_proxy_last_sub_url` (`""`)

### محدودیت‌ها و تایم‌اوت‌ها
- **`MAX_PROFILES = 40`** (اعمال‌شده در افزودن، ذخیره‌سازی، خروجی، ورودی و ادغام اشتراک)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`، `read 15s`، ریدایرکت‌ها را دنبال می‌کند)
- **بررسی تگ انتشار Xray:** `connect 6s`، `read 8s` (ثابت جایگزین: `v26.11.9`)
- **اتصال دانلود:** `connect 10s`، `read 30s`، حداکثر `5` ریدایرکت (لیست مجاز HTTPS: `github.com`، `api.github.com`، `objects.githubusercontent.com`، `release-assets.githubusercontent.com`، `github-releases.githubusercontent.com`)
- **بررسی نسخه باینری:** `xray version`، تایم‌اوت `5s`
- **انتظار اتصال (bind) در شروع:** `35 × 100ms` (`3.5s`) با بررسی پورت `127.0.0.1:20809`
- **توالی توقف:** `SIGTERM` (پس از تایید اینکه `/proc/<pid>/cmdline` شامل `"xray"` است)، انتظار `3 × 50ms`، سپس `SIGKILL`
- **پینگ HTTP فعال (`testLatencyMs`):** درخواست `GET https://www.gstatic.com/generate_204` از طریق `127.0.0.1:20809` (تایم‌اوت `5s`، کد HTTP `200..399`)
- **پینگ TCP دسته‌ای (`testAllProfilesLatencyAndPickFastest`):** اتصال خام TCP از طریق `Socket.connect` با `Semaphore(6)` و تایم‌اوت `3s` (دست‌تکانی کامل TLS/REALITY را تست **نمی‌کند**)؛ مقدار نشانه غیرقابل دسترس `-2L`، تست‌نشده `-1L`

### طرح‌ها و پروتکل‌های URI پشتیبانی‌شده
- **`vless://`** — پورت پیش‌فرض `443`، مقدار پیش‌فرض `encryption` برابر `"none"`، فیلد اختیاری `flow`، امنیت پیش‌فرض `"none"`
- **`vmess://`** — JSON با رمزگذاری Base64 (فیلدهای `add`، `port`، `id`، `aid`، `scy`، `ps`، `net`، `tls`، `sni`، `host`، `path`، `alpn`، `fp`)
- **`trojan://`** — پورت پیش‌فرض `443`، رمز عبور از userInfo، امنیت پیش‌فرض `"tls"`
- **`ss://`** — فرمت SIP002 (`base64(method:password)@host:port` یا متن ساده، از کاراکتر `@` درون رمز عبور پشتیبانی می‌کند) و فرمت قدیمی `base64(method:password@host:port)`؛ پشتیبانی از IPv6 به شکل `[host]:port`؛ پارامتر `?plugin=...` نادیده گرفته می‌شود
- **JSON خام Xray** — فقط از طریق چسباندن مستقیم (باید با `{` شروع شود و شامل `outbounds[]` غیرخالی باشد)

### بلوک‌های ترنسپورت و امنیت (`buildStreamSettings`)
- **امنیت:** `tls` (`serverName`، `fingerprint`، `alpn[]`، `allowInsecure`) و `reality` (`serverName`، `fingerprint` پیش‌فرض `"chrome"`، `publicKey`/`pbk`، `shortId`/`sid`، `spiderX`/`spx`، `mldsa65Verify`/`pqv`)
- **ترنسپورت‌ها:** `tcp`/`raw` (`headerType=http`)، `ws` (`path`، `host` مستقل)، `grpc` (`serviceName`، `authority`، `multiMode`)، `httpupgrade` (`path`، `host`)، `xhttp`/`splithttp` (`path`، `host`، `mode`، فیلد JSON `extra`)، `http`/`h2` (`path`، آرایه `host[]` جداشده با کاما)
- **DNS پیش‌فرض (پیکربندی لینک اشتراک‌گذاری):** `https://1.1.1.1/dns-query`، `https://8.8.8.8/dns-query`، `localhost` (`queryStrategy: "UseIPv4"`)

### تنظیمات مسطح Outbound و مسطح‌سازی خودکار JSON قدیمی
- تجزیه‌گرهای لینک اشتراک‌گذاری مستقیماً **تنظیمات مسطح (`settings`)** تولید می‌کنند (سازگار با `Xray-core v26.12.22+` مدرن):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (در حین `buildFullXrayConfigJson` به‌صورت خودکار اجرا می‌شود) ساختار قدیمی `settings.vnext[0].users[0]` (`vless`/`vmess`) و `settings.servers[0]` (`trojan`/`shadowsocks`) را به `settings` مسطح تبدیل می‌کند.
- **`ensurePrivateBypassRouting()`** یک قانون دور زدن loopback (`127.0.0.0/8`، `::1/128` → `direct`) را به ابتدای `routing.rules` موجود اضافه می‌کند، یا یک قانون دور زدن کامل محدوده خصوصی (`127/8`، `::1/128`، `10/8`، `172.16/12`، `192.168/16`) می‌سازد.

### دانلود و وارد کردن محلی Xray-Core
- ابتدا `Xray-android-arm64-v8a.zip` یا `Xray-android-amd64.zip` + `.dgst` را دانلود می‌کند؛ قبل از استخراج، مقدار `SHA2-256 = <64 hex>` را تایید می‌کند (در صورت عدم تطابق، `SecurityException` پرتاب می‌کند).
- **وارد کردن دستی (`importCoreFromUri`):** فایل `.zip` (`PK`) یا ELF خام (`\x7fELF`) را می‌پذیرد و نسخه را با `xray version` بررسی می‌کند.
- **محدودیت `armeabi-v7a` (`arm7`):** مخزن `XTLS/Xray-core` هیچ آرشیو `android-arm32` منتشر نمی‌کند، بنابراین `selectXrayAssetName` مقدار `null` برمی‌گرداند.

### لینک‌های اشتراک (مواردی که پشتیبانی می‌شوند و نمی‌شوند)
- **پشتیبانی می‌شود:** آدرس‌های `http://` و `https://`، لیست‌های URI به شکل متن ساده **یا** Base64 (استاندارد یا URL-safe)، حذف خودکار موارد تکراری بر اساس URI کوتاه‌شده (تا ۴۰ پروفایل)، به خاطر سپردن آخرین لینک.
- **پشتیبانی نمی‌شود:** پروتکل‌های `hysteria2://`، `tuic://`، `wireguard://`، `socks://`، `ssr://`، فایل YAML کلش/میهومو، JSON سینگ‌باکس، JSON استاندارد SIP008، JSON خام Xray درون بدنه لینک اشتراک، بدنه‌های بزرگ‌تر از `2 MiB` یا تازه‌سازی خودکار در پس‌زمینه.

### محدوده‌های `ProxyRoutingScope` و Failover
- **`hubEnabled` (`true`):** متغیرهای `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`)، `ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`) و `NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) را به `agy --hub` تزریق می‌کند.
- **`downloadsEnabled` (`true`):** نصب‌کننده CLI، دانلودکننده Xray و `InAppUpdater` را از طریق `getJavaNetProxy` مسیریابی می‌کند.
- **`webViewEnabled` (`true`):** از AndroidX `ProxyController` استفاده می‌کند (`127.0.0.1:20809`، با دور زدن `<-loopback>`، `localhost`، `127.0.0.1`، `[::1]` و محدوده‌های RFC1918).
- **`terminalEnabled` (`false`):** متغیرهای محیطی پروکسی را در تب‌های **جدید** ترمینال داخلی export می‌کند.
- **Failover (`startWithFailover`):** اگر نود فعال با شکست مواجه شود و `profiles.size > 1` باشد، بقیه را پینگ دسته‌ای کرده و سریع‌ترین را یک بار امتحان می‌کند. `lifecycleMutex` متدهای `start()`، جایگزینی دانلود و جایگزینی واردات دستی را محافظت می‌کند.

---

## ۲. هاب ریموت / سفارشی (`RemoteHubController.kt`، `RemoteHubProfileStore.kt`)

![دیالوگ هاب ریموت / سفارشی](../assets/fa/04-remote-hub.webp)

- **ذخیره‌سازی پروفایل:** `antigravity_prefs` / `remote_hub_profiles_json`، **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`)، حذف تکراری بر اساس `id` یا `url` غیرحساس به حروف بزرگ و کوچک، مرتب‌شده بر اساس نزولی `lastUsedAt`.
- **نرمال‌سازی آدرس (`normalizeCustomHubUrl`):** آدرس‌های `http://`/`https://` یا فرم ساده `host:port[/path]` را می‌پذیرد (تطبیق با `^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`، اضافه کردن `http://`)، پورت `1..65535`، حفظ قطعه توکن `#t=`.
- **Google Remote Control:** آدرس `https://antigravity.google.com/` (اکیداً HTTPS، میزبان‌های احراز هویت گوگل را درون WebView مجاز می‌کند، هرگز به‌عنوان پروفایل سفارشی ذخیره خودکار نمی‌شود، هرگز اجازه دور زدن گواهی SSL خودامضا را نمی‌دهد).
- **در دسترس قرار دادن در LAN (`expose_hub_lan`):** هنگام اجرای هاب محلی مقدار `ANTIGRAVITY_CDE=true` را تنظیم می‌کند و دکمه **Show LAN QR** را فعال می‌سازد (`http://<lanIp>:4400/[#<fragment>]` را به‌شکل QR کد `560×560` با ZXing کدگذاری می‌کند).
- **جفت‌سازی QR:** اسکن کد وقتی دیالوگ باز است فیلد URL را پر می‌کند، یا وقتی بسته است درخواست ذخیره و اتصال می‌دهد.
- **بررسی اندپوینت و Origin (`probeHubEndpoint`، تایم‌اوت 4s):** درخواست `GET` (`100..599` قابل دسترس) به همراه `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat` ارسال می‌کند؛ پاسخ HTTP `401`/`403` بدون هدر `Access-Control-Allow-Origin` / `WWW-Authenticate` هشدار `ORIGIN_BLOCKED` می‌دهد (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`). همچنین اگر توکن `/#t=` غایب باشد هشدار می‌دهد.
- **احراز هویت HTTP Basic Auth:** اطلاعات ذخیره‌شده در `WebViewDatabase` را بررسی می‌کند؛ دیالوگ تم‌بندی‌شده نام کاربری/رمز عبور را نمایش می‌دهد؛ دکمه **Clear saved logins** پس از تایید، `WebViewDatabase` را پاک می‌کند.
- **تایید گواهی SSL خودامضا:** لغو می‌شود مگر اینکه **همه** این شروط برقرار باشند: هاب سفارشی غیرگوگل، آدرس غیرخالی، نبودن آدرس احراز هویت گوگل/Remote Control و برقرار بودن `isTrustedHubUri(url)`. تایید **فقط در حافظه برای همان نشست** است (`sessionApprovedSslKeys` با کلید `"$origin#${error.primaryError}"`).
- **هشدار HTTP بدون رمزنگاری (Cleartext):** هر زمان که به یک میزبان `http://` غیر از `localhost`، `127.0.0.1` یا `::1` متصل شوید، یک هشدار غیرمسدودکننده `Toast.LENGTH_LONG` نمایش می‌دهد.

</div>
