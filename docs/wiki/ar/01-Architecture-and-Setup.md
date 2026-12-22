<div dir="rtl">

# 01 — البنية والإعداد (المرجع الكامل)

[→ الرئيسية](README.md) | [التالي: الواجهة ومركز التحكم والطرفية ←](02-UI-Control-Center-and-Terminal.md)

![واجهة Antigravity Hub](../assets/ar/01-hub.webp)

## 1. الهوية الأساسية وأهداف SDK وإعدادات البناء

- **معرّف التطبيق / `sharedUserId`:** `com.agy.os` (يُثبَّت بسلاسة جنباً إلى جنب مع Termux الأصلي `com.termux`)
- **مستويات SDK (`gradle.properties`):** `minSdkVersion=24` (Android 7.0)، **`targetSdkVersion=28`** (Android 9 — ضروري حتى تعمل الملفات التنفيذية داخل التخزين الخاص بالتطبيق مباشرةً دون قيود W^X في `linker` على Android 10+)، `compileSdkVersion=36`، `ndkVersion=29.0.14206865`
- **إعدادات Gradle:** `org.gradle.jvmargs=-Xmx3072M`، `parallel=true`، `caching=true`، `android.useAndroidX=true`، `markwonVersion=4.6.2`
- **مرشحات وتقسيمات ABI (`app/build.gradle`):** `arm64-v8a`، `x86_64`، `armeabi-v7a`، بالإضافة إلى `universalApk true` (تُعطَّل التقسيمات عند تمرير `-PagyLiteUpdate=true`)
- **التحزيم الأصلي (Native):** `jniLibs.useLegacyPackaging = true`، يبني `ndkBuild` المكتبة `libtermux-bootstrap.so` (يدمج `termux-bootstrap-zip.S` أحد الملفات `bootstrap-aarch64.zip` أو `bootstrap-x86_64.zip` أو `bootstrap-arm.zip`؛ أما بناءات lite فتُخرج ملفاً نائبًا بحجم 1 بايت)
- **أدوات سطر الأوامر المدمجة (Native CLI):**
  - `libzstd_cli.so` — أداة `zstd 1.5.7` مترجمة تقطعياً (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`، رايات `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — مترجمة من `tools/agy_patch.c` (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **بناء الإصدار (Release):** `minifyEnabled true`، `shrinkResources true`، توقيع V1+V2+V3 (عبر `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD`)

### أرشيفات التمهيد الأساسية (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. المسارات والمنافذ الدقيقة على الجهاز

### المنافذ المحلية
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** واجهة الويب وخادم API لـ `agy --hub --hub-port=4400`
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** جسر HTTP الأصلي `LocalBridgeServer`
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** منفذ الاستقبال SOCKS5 لنواة Xray-core (`auth: "noauth"`، `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** منفذ الاستقبال HTTP لنواة Xray-core

### الملفات والمجلدات (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (الملف التنفيذي الرسمي على `arm64-v8a`/`x86_64`؛ مُشغّل من مرحلتين على الوضع الهجين `arm7`)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (الملف التنفيذي الحقيقي للوضع الهجين `arm7`؛ مرتبط رمزياً عبر `$PREFIX/bin/agy → $HOME/.local/bin/agy`)
- `GLIBC_DIR`: `$PREFIX/glibc` (المحمّل `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`، العلامة `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- السجلات وحالة التشغيل في `$BRIDGE_DIR`: `agy.log` (يدور إلى `agy.log.prev`)، `install.log`، `hub.url` (`0600`)، `hub.pid`، `bridge.token` (`0600`، 32 بايت عشوائي = 64 محرفاً ست عشرياً)، `pending_notify.json`، `pending_open_url`، `hub.lock/pid`
- سكربتات الجسر: `$BRIDGE_DIR/start_hub.sh`، `$BRIDGE_DIR/dpkg_wrap.sh`، `$BRIDGE_DIR/agy_patch` (رابط رمزي أو نسخة من `libagy_patch.so` بصلاحية `0755`)، `$HOME/.local/bin/xdg-open` (`0755`)
- خطاف APT/dpkg: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`، `$PREFIX/bin/dpkg` ← `$BRIDGE_DIR/dpkg_wrap.sh` (الأصل محفوظ في `$PREFIX/bin/dpkg.real`)
- إعدادات Hub الافتراضية (`$HOME/.gemini/config/config.json`، صلاحية `0600`، تُزرع **فقط** عند التثبيت النظيف): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`، `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`، `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`، `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`، `enableTerminalSandbox=false`، `permissionGrantsV2Migrated=true`
- مجلد الحسابات: `$BRIDGE_DIR/accounts/` (`0700`)
- مجلد الوكيل: `$HOME/.agy_proxy/` (`xray`، `config.json`، `xray.log`، `xray.pid`، `version`، `geoip.dat`، `geosite.dat`)
- الرابط الرمزي للتخزين: `$HOME/storage/shared` ← `/storage/emulated/0`
- صندوق قائمة المشاركة: `$HOME/inbox` (أو `<Downloads>/AntigravityInbox` عند توفر صلاحية التنزيلات العامة)
- مجلدات التثبيت المؤقتة تحت `$PREFIX/tmp/`: `agy_a64_probe_<pid>`، `agy_glibc_setup`، `agy_arm7_upd`، `agy_curl_wrap`، `agy_install.sh`، `agydpkg.XXXXXX`

---

## 3. متغيرات البيئة وسكربتات الجسر المدمجة

### `buildTermuxEnv()`
- `PREFIX`، `HOME`، `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`، `TMPDIR="$PREFIX/tmp"`، `TERM="xterm-256color"`، `LANG="en_US.UTF-8"`، `AGY_ENABLE_HUB="1"`، `AGY_CLI_DISABLE_AUTO_UPDATE="1"`، `BROWSER="$HOME/.local/bin/xdg-open"`، `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (إن وُجد)
- تضاف بواسطة `startHubAndBridge()`: `ANTIGRAVITY_CDE="true"` (عند تفعيل `expose_hub_lan`)، `AGY_FORCE_RESTART="1"` (عند إعادة التشغيل الإجباري)، إضافةً إلى متغيرات وكيل Xray عند تفعيل توجيه Hub.
- تضاف بواسطة `start_hub.sh`: `RES_OPTIONS="attempts:2 timeout:2"`.
- تضاف بواسطة المثبّتات: `DEBIAN_FRONTEND=noninteractive`، `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (3 سكربتات)
1. **`start_hub.sh`:** يضمن وجود `127.0.0.1 localhost` و`::1 localhost ip6-localhost` في `$PREFIX/etc/hosts`؛ ينشئ `~/storage/shared`؛ ينهي عملية `bridge_server.py` القديمة؛ يستحوذ على قفل `mkdir` ذري `$BRIDGE_DIR/hub.lock` (15 محاولة × `0.2s` = `3s`؛ يُعد القفل قديماً إن كان PID ميتاً أو ملف PID فارغاً أقدم من `5s`)؛ يتجاهل عمليات الزومبي (`Z` في `/proc/$p/stat`)؛ يدير `agy.log` ← `agy.log.prev`؛ يعالج `AGY_FORCE_RESTART=1` (انتظار SIGTERM لمدة `1s` ثم SIGKILL)؛ يطلق `agy --hub --hub-port=4400` عبر `stdbuf -oL -eL` مع `setsid`/`nohup` ويكتب `hub.pid`.
2. **`xdg-open`:** يقبل روابط `http://`/`https://` فقط، ويكتب ذرياً إلى `$BRIDGE_DIR/pending_open_url` (يُراقب عبر `FileObserver` و`pollForHubUrl` لتمرير OAuth أو المتصفح الخارجي)، ويسجّل `[xdg-open] <url>` في `agy.log`.
3. **`dpkg_wrap.sh`:** يستبدل `$PREFIX/bin/dpkg` (الملف الحقيقي في `dpkg.real`). للاستدعاءات غير المتعلقة بـ `.deb` يمررها مباشرةً. بالنسبة لملفات `.deb` أو المجلدات الحاوية لها، يفك كل حزمة، يعدّل `DEBIAN/*` (`agy_patch --file`) وتدفق أرشيف نظام الملفات (`agy_patch --tar`) من `com.termux` إلى `com.agy.os`، يعيد حساب `DEBIAN/md5sums`، يضبط صلاحية سكربتات الصيانة على `0755`، يعيد الحزم عبر `dpkg-deb -Znone`، ينفّذ `dpkg.real`، ثم يستدعي `repair_wrapper_link` حتى لا يزيل `apt upgrade dpkg` الغلاف.

---

## 4. واجهة `LocalBridgeServer` HTTP API (`127.0.0.1:4401`)

### فحوصات الأمان وتأطير الطلبات
- **محاولات الربط (Bind):** 3 محاولات (تأخير تصاعدي `500ms × attempt`)، طابور `16`، سيمافور لـ `16` عميلاً متزامناً، `soTimeout=5000ms`، أقصى ترويسة `16 KB`، أقصى جسم `32 KB` (`413 payload_too_large`).
- **التحقق من `Host`:** يجب أن يكون `127.0.0.1` أو `localhost` أو `127.0.0.1:4401` أو `localhost:4401` (وإلا `403 forbidden_host`).
- **التحقق من `Origin` (عند وجوده):** `http`/`https`، المضيف `localhost`/`127.0.0.1`، المنفذ `4400` أو `4401` (وإلا `403 forbidden_origin`).
- **`OPTIONS *`:** استجابة `204 No Content` لطلبات CORS التمهيدية (دون اشتراط رمز، `Max-Age: 600`).
- **المصادقة في بقية الأساليب:** فحص ثابت الزمن `MessageDigest.isEqual` لترويسة `X-Bridge-Token` مقابل `~/.agy_bridge/bridge.token` (وإلا `403 unauthorized`).
- **التأطير:** يرفض النقل المجزأ `chunked` (`501 chunked_unsupported`)، قيم `Content-Length` السالبة/غير الصالحة (`400`)، الأجسام المبتورة (`400`)، وأسطر الطلب المشوهة (`400`). تتضمن الاستجابات `Cache-Control: no-store` و`Connection: close`.

### نقاط النهاية
- **`GET /health` ← `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** يُعيد `409 restart_in_progress` إن كانت إعادة التشغيل جارية؛ وإلا ينفّذ `restartHub()`، ويبث `com.agy.os.ACTION_HUB_URL_UPDATED` عند النجاح، ويُعيد `200` (`ok:true`) أو `503` (`ok:false`).
- **`POST /notify`:** يحلل JSON (`title` الافتراضي `"Antigravity"` بحد أقصى 120 محرفاً، `body` الافتراضي `"Agent task finished"` بحد أقصى 500 محرف)، يعرض إشعاراً أصلياً، ويُعيد `200 {"ok":true}`.
- **الاستجابة البديلة ← `404 {"ok":false,"error":"not_found"}`.**

---

## 5. دورة الحياة الدقيقة من الإقلاع البارد حتى التشغيل

1. **`AntigravityMainActivity.onCreate`:** `initPaths`، `BugReportManager.installCrashHandler`، `syncCustomHubOrigin`، استدعاء غير متزامن لـ `AntigravityJsBridge.warmup` و`InAppUpdater.cleanupCachedUpdates`، `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`، تحميل التفضيلات (`setup_dismissed`، `keep_screen_on`، خصوصية التطبيقات الأخيرة)، تشغيل وربط `TermuxService`.
2. **`TermuxService`:** يشغّل `AntigravityBackgroundController` ← يطلق `LocalBridgeServer` (`4401`)، ومراقب inotify `FileObserver` على `$BRIDGE_DIR` (`CLOSE_WRITE | MOVED_TO` لملفي `pending_notify.json` و`pending_open_url`)، وحلقة مراقبة Hub.
3. **التمهيد (`runBootstrapSequence`):** يتوقف برسالة `agy_splash_lite_error` إن كان `AGY_LITE_UPDATE && !isBootstrapReady()`. ينفّذ `TermuxInstaller.setupBootstrapIfNeeded()`، يوسم اكتمال التمهيد، ويستدعي `provisionBridgeAssets()` (الرمز، المجلدات، رابط التخزين، `config.json` جديد، السكربتات، `agy_patch`، غلاف `dpkg`).
4. **شاشة الإعداد:** تظهر فقط إذا كان إذن الوصول لجميع الملفات أو استثناء تحسين البطارية مفقوداً مع `!setup_dismissed`.
5. **فحص CLI:** إن كان `isCustomHubMode` أو `isAgyInstalled()`، يستدعي `bootAntigravityHub()`؛ وإلا يعرض شاشة الترحيب.
6. **إقلاع Hub والاستطلاع:** يشغّل/يطبق الوكيل ← في الوضع المحلي يسوّي الحسابات وينفّذ `start_hub.sh` ← `pollForHubUrl(20000L)` (استطلاع كل `150ms`؛ يمدد المهلة `+180s` عند ظهور رابط Google OAuth؛ يطابق `HUB_URL_REGEX` مع `isHubHttpReady()` استجابة HTTP `100..499`؛ وإن كان HTTP جاهزاً بدون رمز `#t=` لمدة `>= 4s` يرتد إلى `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"`).
   - يستخدم `restartHub()` مهلة `35000ms`؛ ويستخدم مسار إعادة الاتصال `12000ms`.
7. **يحمل WebView الرابط** ← تختفي شاشة البداية، تتحدث الفقاعة العائمة، ويُشغَّل فحص الإطلاق المقيد كل 6 ساعات للإعلانات والتحديثات.
8. **بثوث Intents:** `com.agy.os.ACTION_HUB_URL_UPDATED`، `com.agy.os.ACTION_SERVICE_STOPPED`، والاختصارات `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### التعديل ثلاثي الطبقات من `com.termux` إلى `com.agy.os`
كلا النصين يتألفان من **10 بايتات ASCII بالضبط**، لذا لا تتزحزح الإزاحات أبداً:
1. **وقت البناء (`patchBootstrapZip`):** يعدّل كل الإدخالات غير المضغوطة داخل `bootstrap-*.zip`.
2. **وقت التشغيل لـ APT (`dpkg_wrap.sh` + `libagy_patch.so`):** يعدّل البيانات الوصفية للتحكم في `.deb` وتدفقات tar لنظام الملفات تلقائياً عند كل تثبيت `apt`/`dpkg`.
3. **وقت التشغيل للوضع الهجين `arm7` (`patchGlibcPaths`):** يعدّل الملفات العادية غير الرمزية داخل `$PREFIX/glibc`.

---

## 6. التثبيت الجديد ونسخ ملفات APK

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — لهواتف ARM 64 بت القياسية (يستخدم المثبّت الرسمي من Google `https://antigravity.google/cli/install.sh`؛ يتطلب `>= 150 MB` مساحة حرة).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — للمحاكيات وChromeOS و`x86_64`. *ملاحظة:* لا تنشر Google ملف `android_amd64.json` (فقط `android_arm64` و`linux_amd64`)، لذلك يُعيد `install.sh` الخطأ 404؛ استخدم **Hub البعيد / المخصص** للاتصال بـ `agy --hub` على مضيف خارجي.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — الوضع الهجين التجريبي `arm7` (نواة 64 بت / روم 32 بت فقط؛ يتطلب `>= 600 MB` مساحة حرة).
- **`AntigravityStandalone-v<ver>-universal.apk`** — يضم جميع المعماريات معاً.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — محدّث موضعي بحجم ~5 MB بدون حزمة bootstrap (يحتفظ ببيئة Linux كما هي).

أثناء التثبيت، يفرض غلاف `curl` في `$TMPDIR/agy_curl_wrap` الخيار `--progress-meter` كي يحلّل التطبيق النسبة المئوية `%` وسرعة النقل مباشرةً (بحد تقييد `150ms`، وتحذير توقف بعد `25s`). يعمل تحت `setsid` مطلقاً `__AGY_INSTALL_PID__=$$` حتى ينهي زر الإلغاء مجموعة العمليات كاملةً بنظافة.

---

## 7. الوضع الهجين التجريبي `arm7` (نواة 64 بت / روم 32 بت)

تشحن العديد من الأجهزة الاقتصادية (2019–2023) **معالج 64 بت + نواة Linux AArch64 64 بت** مع **روم Android 32 بت (`armeabi-v7a` / `armv8l`، بدون `/system/bin/linker64`)**.

### توافق الأجهزة
- **يعمل على:** نواة AArch64 64 بت + روم 32 بت + **تعليمات ذرية ARMv8.1+ LSE**.
  - جرى التحقق منه عملياً أثناء تشغيل **CLI `1.6.2` / الخادم `2.42.0`** على **Samsung Galaxy A13 (`SM-A137F`، MediaTek Helio G80، Android 14، النواة `4.19.191`)**.
  - أجهزة أخرى مرجّحة التوافق: Samsung Galaxy A03/A04/A12/A13 (نسخ روم 32 بت)، وبعض أجهزة Helio G35/G80/G85 وUnisoc وطرازات Redmi/Realme/Moto E & G الاقتصادية.
- **لا يعمل على:** معالجات 32 بت الحقيقية (`armv7l`)، أو معالجات 64 بت بنواة 32 بت، أو معالجات تفتقر إلى تعليمات LSE الذرية (`SIGILL` برمز خروج `132`).

### مسار التثبيت الهجين الدقيق
1. **مسبار نواة ELF بحجم 132 بايت (`isAarch64KernelCapable`):** يكتب ملف ELF ثابتاً لـ AArch64 ينفذ `exit(42)` (`AARCH64_EXIT42_PROBE_HEX`) في `$PREFIX/tmp/agy_a64_probe_<pid>`، يجرد `LD_PRELOAD`/`LD_LIBRARY_PATH`، يشغّله، ويشترط رمز الخروج **`42`**.
2. **فحص التخزين:** يشترط توفر **`>= 600 MB`** حرة (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **مكتبة `glibc 2.44` معزولة (`aarch64`):** ينزّل `glibc_2.44_aarch64.deb` من `packages-cf.termux.dev`، يتحقق من `SHA-256` `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6`، يفكها في `$PREFIX/glibc`، يحذف `include`/`share/i18n`/`share/locale` لتوفير المساحة، يعدّل `com.termux`→`com.agy.os` عبر `patchGlibcPaths()`، يكتب `etc/hosts` (`127.0.0.1 localhost`، `::1 localhost ip6-localhost`) و`etc/nsswitch.conf` (`hosts: files dns`) و`etc/host.conf` (`order hosts,bind`)، يربط `etc/resolv.conf` رمزياً، ويكتب `.agy_patched_v244`.
4. **الملف التنفيذي `agy.va39`:** ينزّل `antigravity-termux-standalone.tar.gz` من `wallentx/antigravity-cli-termux` (`releases/latest`)، يستخرج `agy.va39` إلى `$PREFIX/bin/agy.va39` (مع أخذ نسخة احتياطية `.bak` من الملف السابق)، ويسجّل SHA-256 في `install.log`.
5. **مُشغّل نظيف من مرحلتين (`~/.local/bin/agy`، مرتبط رمزياً في `$PREFIX/bin/agy`):**
   - المرحلة 1 تتحقق من `_AGY_CLEAN != 1`، وتلغي ضبط `LD_PRELOAD` و`LD_LIBRARY_PATH`، ثم تعيد تشغيل `$PREFIX/bin/sh` لإخراج `libtermux-exec.so` ذات الـ 32 بت من الذاكرة.
   - المرحلة 2 تصدّر `GODEBUG=netdns=cgo` و`SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"`، ثم تنفّذ `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"`.
6. **التحقق والتراجع:** يشغّل `agy --version`؛ رمز الخروج `132` يسترجع `.bak` ويبلّغ عن غياب تعليمات LSE الذرية.
7. **حماية التحديث التلقائي:** يمنع `AGY_CLI_DISABLE_AUTO_UPDATE=1` أداة `agy` من الكتابة فوق المُشغّل المخصص.
8. **القيد الحالي:** لا تنشر `XTLS/Xray-core` أرشيف `android-arm32`، لذا فإن الوكيل المدمج غير متاح على `armeabi-v7a`.

---

## 8. الترحيل من Termux الأصلي

داخل تطبيق Termux الأصلي الحالي:

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

افتح Antigravity ← مركز التحكم ← **النسخ الاحتياطي والاستعادة دون إنترنت** ← **استعادة نسخة احتياطية (.tar.zst)**. تُعاد تعيين جميع المسارات بأمان من `com.termux` إلى `com.agy.os`.

</div>
