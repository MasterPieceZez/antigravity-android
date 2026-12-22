<div dir="rtl">

# 03 — وكيل V2Ray ومركز Hub البعيد (المرجع الكامل)

[→ الواجهة ومركز التحكم والطرفية](02-UI-Control-Center-and-Terminal.md) | [الرئيسية](README.md) | [التالي: الحسابات والنسخ الاحتياطي والتحديثات ←](04-Accounts-Backup-and-Updates.md)

![لوحة V2Ray / الوكيل](../assets/ar/03-proxy.webp)

## 1. وكيل V2Ray / Xray-Core المدمج (بدون `VpnService`)

مُنفَّذ في **`AntigravityProxyConfig.kt`** و**`AntigravityProxyManager.kt`** و**`AntigravityProxyTileService.kt`**. يشغّل ملف Xray-core التنفيذي محلياً داخل التطبيق (`~/.agy_proxy/xray`) دون حجز خانة `VpnService` في Android، لذا تبقى تطبيقاتك الأخرى وشبكات VPN الخاصة بالنظام دون أي مساس.

### المنافذ والمسارات ومتغيرات البيئة ومفاتيح التفضيل
- **منفذ الاستقبال SOCKS5 المحلي:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`، `auth: "noauth"`، `udp: true`)
- **منفذ الاستقبال HTTP المحلي:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **التنصت (Sniffing) على كلا المنفذين:** `enabled: true`، `destOverride: ["http","tls","quic"]`، `routeOnly: true`
- **الملفات تحت `~/.agy_proxy/`:** `xray` (يُثبّت إن كان `> 100 KB`، بصلاحية `0755`)، `config.json` (`0600`)، `xray.log` (`0600`)، `xray.pid`، `version`، وملفا `geoip.dat` / `geosite.dat` اختيارياً
- **متغيرات بيئة عملية Xray الفرعية:** `XRAY_LOCATION_ASSET=$PROXY_DIR`، `GOMEMLIMIT=48MiB`، `GOGC=50`
- **تشفير Keystore:** الاسم المستعار `antigravity_proxy_profiles_v1` عبر `ResilientCredentialCipher`
- **تفضيلات SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`)، `agy_proxy_active_id`، `agy_proxy_profiles_enc`، `agy_proxy_scope_hub` (`true`)، `agy_proxy_scope_downloads` (`true`)، `agy_proxy_scope_webview` (`true`)، `agy_proxy_scope_terminal` (`false`)، `agy_proxy_last_sub_url` (`""`)

### الحدود والمهل الزمنية
- **`MAX_PROFILES = 40`** (مطبّق عند الإضافة والحفظ والتصدير والاستيراد ودمج الاشتراكات)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (مهلة الاتصال `connect 8s`، القراءة `read 15s`، يتتبع إعادة التوجيه)
- **البحث عن وسم إصدار Xray:** `connect 6s`، `read 8s` (الثابت الاحتياطي: `v26.11.9`)
- **اتصال التنزيل:** `connect 10s`، `read 30s`، بحد أقصى `5` إعادة توجيه (قائمة سماح HTTPS: `github.com`، `api.github.com`، `objects.githubusercontent.com`، `release-assets.githubusercontent.com`، `github-releases.githubusercontent.com`)
- **فحص إصدار الملف التنفيذي:** `xray version`، بمهلة `5s`
- **انتظار الربط عند الإقلاع:** `35 × 100ms` (`3.5s`) عبر استطلاع `127.0.0.1:20809`
- **تسلسل الإيقاف:** `SIGTERM` (مع التحقق أن `/proc/<pid>/cmdline` يحتوي `"xray"`)، ثم `3 × 50ms`، ثم `SIGKILL`
- **اختبار الكمون النشط عبر HTTP (`testLatencyMs`):** `GET https://www.gstatic.com/generate_204` عبر `127.0.0.1:20809` (مهلة `5s`، استجابة HTTP `200..399`)
- **اختبار الكمون الدفعي عبر TCP (`testAllProfilesLatencyAndPickFastest`):** اتصال `Socket.connect` خام بـ `Semaphore(6)` ومهلة `3s` (لا يختبر مصافحة TLS/REALITY الكاملة)؛ القيمة الدالة على عدم إمكانية الوصول `-2L`، وغير المختبر `-1L`

### مخططات الروابط والبروتوكولات المدعومة
- **`vless://`** — المنفذ الافتراضي `443`، التشفير الافتراضي `encryption` `"none"`، `flow` اختياري، الأمان الافتراضي `"none"`
- **`vmess://`** — JSON مرمّز بـ Base64 (`add`، `port`، `id`، `aid`، `scy`، `ps`، `net`، `tls`، `sni`، `host`، `path`، `alpn`، `fp`)
- **`trojan://`** — المنفذ الافتراضي `443`، كلمة المرور من userInfo، الأمان الافتراضي `"tls"`
- **`ss://`** — صيغة SIP002 (`base64(method:password)@host:port` أو نص عادي، يدعم وجود `@` داخل كلمة المرور) والصيغة القديمة `base64(method:password@host:port)`؛ يدعم IPv6 `[host]:port`؛ يتجاهل `?plugin=...`
- **JSON خام لـ Xray** — باللصق المباشر فقط (يجب أن يبدأ بـ `{` ويحتوي على `outbounds[]` غير فارغة)

### وسائل النقل وكتل الأمان (`buildStreamSettings`)
- **الأمان:** `tls` (`serverName`، `fingerprint`، `alpn[]`، `allowInsecure`) و`reality` (`serverName`، الافتراضي `fingerprint` `"chrome"`، `publicKey`/`pbk`، `shortId`/`sid`، `spiderX`/`spx`، `mldsa65Verify`/`pqv`)
- **وسائل النقل:** `tcp`/`raw` (`headerType=http`)، `ws` (`path`، حقل `host` مستقل)، `grpc` (`serviceName`، `authority`، `multiMode`)، `httpupgrade` (`path`، `host`)، `xhttp`/`splithttp` (`path`، `host`، `mode`، JSON `extra`)، `http`/`h2` (`path`، قائمة `host[]` مفصولة بفواصل)
- **DNS الافتراضي (لإعدادات روابط المشاركة):** `https://1.1.1.1/dns-query`، `https://8.8.8.8/dns-query`، `localhost` (`queryStrategy: "UseIPv4"`)

### إعدادات الصادر المسطحة والتسوية التلقائية لـ JSON القديم
- تُخرج محللات روابط المشاركة **`settings` مسطحة** مباشرةً (متوافقة مع `Xray-core v26.12.22+` الحديث):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- تقوم الدالة **`flattenLegacyOutbound()`** (تعمل تلقائياً أثناء `buildFullXrayConfigJson`) بتسطيح `settings.vnext[0].users[0]` القديم (`vless`/`vmess`) و`settings.servers[0]` (`trojan`/`shadowsocks`) إلى `settings` مسطحة.
- تسبق الدالة **`ensurePrivateBypassRouting()`** قواعد `routing.rules` الحالية بقاعدة تجاوز حلقة الاسترجاع (`127.0.0.0/8`، `::1/128` ← `direct`)، أو تنشئ قاعدة تجاوز كاملة للنطاقات الخاصة (`127/8`، `::1/128`، `10/8`، `172.16/12`، `192.168/16`).

### تنزيل نواة Xray-Core والاستيراد المحلي
- ينزّل `Xray-android-arm64-v8a.zip` أو `Xray-android-amd64.zip` + ملف `.dgst` أولاً؛ يتحقق من `SHA2-256 = <64 hex>` قبل الاستخراج (يطلق `SecurityException` عند عدم التطابق).
- **الاستيراد اليدوي (`importCoreFromUri`):** يقبل `.zip` (`PK`) أو ELF خام (`\x7fELF`)، ويفحص الإصدار عبر `xray version`.
- **قيد `armeabi-v7a` (`arm7`):** لا تنشر `XTLS/Xray-core` أرشيف `android-arm32`، لذلك تُعيد `selectXrayAssetName` القيمة `null`.

### الاشتراكات (ما يُدعم وما لا يُدعم)
- **المدعوم:** روابط `http://` و`https://`، قوائم روابط نصية عادية **أو** مرمّزة بـ Base64 (قياسي أو آمن للروابط URL-safe)، إزالة التكرار تلقائياً حسب الرابط بعد إزالة المسافات (حتى 40 ملفاً)، مع تذكّر آخر رابط.
- **غير المدعوم:** `hysteria2://`، `tuic://`، `wireguard://`، `socks://`، `ssr://`، ملفات Clash/Mihomo YAML، وSing-box JSON، وSIP008 JSON، وJSON الخام لـ Xray داخل أجسام الاشتراكات، والحمولات الأكبر من `2 MiB`، والتحديث التلقائي في الخلفية.

### `ProxyRoutingScope` وتجاوز الفشل
- **`hubEnabled` (`true`):** يحقن `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`)، و`ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`)، و`NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) في عملية `agy --hub`.
- **`downloadsEnabled` (`true`):** يوجّه مثبّت CLI ومنزّل Xray و`InAppUpdater` عبر `getJavaNetProxy`.
- **`webViewEnabled` (`true`):** يستخدم AndroidX `ProxyController` (`127.0.0.1:20809`، مع استثناء `<-loopback>`، `localhost`، `127.0.0.1`، `[::1]`، ونطاقات RFC1918).
- **`terminalEnabled` (`false`):** يصدّر متغيرات الوكيل في تبويبات الطرفية المدمجة **الجديدة**.
- **تجاوز الفشل (`startWithFailover`):** إن فشلت العقدة النشطة وكان `profiles.size > 1`، يجري قياساً دفعياً للعقد الأخرى ويحاول الأسرع مرة واحدة. يحمي `lifecycleMutex` دالة `start()` واستبدال التنزيل واستبدال الاستيراد.

---

## 2. مركز Hub البعيد / المخصص (`RemoteHubController.kt`، `RemoteHubProfileStore.kt`)

![حوار Hub البعيد / المخصص](../assets/ar/04-remote-hub.webp)

- **مخزن الملفات:** `antigravity_prefs` / `remote_hub_profiles_json`، **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`)، يُزال التكرار حسب `id` أو `url` (دون حساسية لحالة الأحرف)، ويُرتّب تنازلياً حسب `lastUsedAt`.
- **تطبيع الرابط (`normalizeCustomHubUrl`):** يقبل `http://`/`https://` أو الصيغة المختصرة `host:port[/path]` (تطابق `^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$`، وتضيف `http://`)، المنفذ `1..65535`، مع الحفاظ على جزء الرمز `#t=`.
- **التحكم عن بُعد من Google:** `https://antigravity.google.com/` (HTTPS حصراً، يسمح بمضيفات مصادقة Google داخل WebView، لا يُحفظ تلقائياً كملف مخصص، ولا يسمح أبداً بتجاوز شهادات SSL الموقعة ذاتياً).
- **إتاحة الشبكة المحلية (`expose_hub_lan`):** يضبط `ANTIGRAVITY_CDE=true` عند تشغيل Hub المحلي ويفعّل خيار **Show LAN QR** (يرمّز `http://<lanIp>:4400/[#<fragment>]` كرمز QR بمقاس `560×560` عبر ZXing).
- **الاقتران بـ QR:** يملأ المسح حقل الرابط إذا كان الحوار مفتوحاً، أو يعرض الحفظ والاتصال إذا كان مغلقاً.
- **فحص نقطة النهاية والتحقق من الأصل (`probeHubEndpoint`، مهلة 4s):** يرسل `GET` (يُعدّ `100..599` قابلاً للوصول) إضافةً إلى `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat`؛ استجابة HTTP `401`/`403` بدون `Access-Control-Allow-Origin` / `WWW-Authenticate` تحذّر بـ `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`). يحذّر كذلك عند غياب رمز `/#t=`.
- **مصادقة HTTP Basic Auth:** يفحص بيانات الاعتماد المحفوظة في `WebViewDatabase`؛ يفتح حوار اسم المستخدم/كلمة المرور المتناغم مع السمة؛ ويمسح **Clear saved logins** بيانات `WebViewDatabase` بعد التأكيد.
- **الموافقة على SSL الموقّع ذاتياً:** تُلغى إلا إذا تحققت **جميع** الشروط: Hub مخصص وليس Google، رابط غير فارغ، ليس رابط مصادقة Google أو Remote Control، و`isTrustedHubUri(url)`. تكون الموافقة **في الذاكرة للجلسة الحالية فقط** (`sessionApprovedSslKeys` مفهرس بـ `"$origin#${error.primaryError}"`).
- **تحذير HTTP غير المشفر:** تنبيه غير معيق `Toast.LENGTH_LONG` عند الاتصال بأي مضيف `http://` بخلاف `localhost` أو `127.0.0.1` أو `::1`.

</div>
