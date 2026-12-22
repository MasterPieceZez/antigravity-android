<div dir="rtl">

# ۰۱ — معماری و راه‌اندازی (مرجع کامل)

[→ صفحه اصلی ویکی](README.md) | [بعدی: رابط کاربری، مرکز کنترل و ترمینال ←](02-UI-Control-Center-and-Terminal.md)

![رابط کاربری هاب آنتی‌گرویتی](../assets/fa/01-hub.webp)

## ۱. هویت هسته، اهداف SDK و پیکربندی بیلد

- **شناسه برنامه / `sharedUserId`:** `com.agy.os` (به‌صورت تمیز در کنار Termux اصلی با شناسه `com.termux` نصب می‌شود)
- **سطوح SDK (`gradle.properties`):** `minSdkVersion=24` (اندروید 7.0)، **`targetSdkVersion=28`** (اندروید 9 — ضروری است تا فایل‌های اجرایی درون حافظه خصوصی اپلیکیشن مستقیماً و بدون محدودیت‌های W^X در `linker` اندروید 10+ اجرا شوند)، `compileSdkVersion=36`، `ndkVersion=29.0.14206865`
- **تنظیمات Gradle:** `org.gradle.jvmargs=-Xmx3072M`، `parallel=true`، `caching=true`، `android.useAndroidX=true`، `markwonVersion=4.6.2`
- **فیلترهای ABI و تقسیم‌بندی‌ها (`app/build.gradle`):** `arm64-v8a`، `x86_64`، `armeabi-v7a` و همچنین `universalApk true` (وقتی `-PagyLiteUpdate=true` باشد تقسیم‌بندی‌ها غیرفعال می‌شوند)
- **بسته‌بندی بومی (Native):** `jniLibs.useLegacyPackaging = true`، دستور `ndkBuild` فایل `libtermux-bootstrap.so` را می‌سازد (`termux-bootstrap-zip.S` آرشیوهای `bootstrap-aarch64.zip`، `bootstrap-x86_64.zip` یا `bootstrap-arm.zip` را تعبیه می‌کند؛ بیلدهای lite یک استاب ۱ بایتی تولید می‌کنند)
- **ابزارهای CLI بومی تعبیه‌شده:**
  - `libzstd_cli.so` — نسخه کامپایل‌متقاطع `zstd 1.5.7` (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`، با فلگ‌های `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — کامپایل‌شده از `tools/agy_patch.c` (با فلگ‌های `-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **بیلد نهایی (Release):** `minifyEnabled true`، `shrinkResources true`، امضای V1+V2+V3 (از طریق `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD`)

### آرشیوهای بوت‌استرپ بالادستی (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## ۲. مسیرها و پورت‌های دقیق روی دستگاه

### پورت‌های محلی
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** رابط وب و سرور API حاصل از `agy --hub --hub-port=4400`
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** پل HTTP بومی `LocalBridgeServer`
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** ورودی SOCKS5 در Xray-core (`auth: "noauth"`، `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** ورودی HTTP در Xray-core

### فایل‌ها و دایرکتوری‌ها (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (باینری رسمی روی `arm64-v8a`/`x86_64`؛ راه‌انداز ۲ مرحله‌ای روی `arm7` هیبریدی)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (باینری واقعی در حالت `arm7` هیبریدی؛ لینک نمادین از `$PREFIX/bin/agy → $HOME/.local/bin/agy`)
- `GLIBC_DIR`: `$PREFIX/glibc` (لودر `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`، نشانگر `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- لاگ‌ها و وضعیت اجرایی در `$BRIDGE_DIR`: `agy.log` (چرخانده‌شده به `agy.log.prev`)، `install.log`، `hub.url` (`0600`)، `hub.pid`، `bridge.token` (`0600`، ۳۲ بایت تصادفی = ۶۴ کاراکتر هگز)، `pending_notify.json`، `pending_open_url`، `hub.lock/pid`
- اسکریپت‌های پل: `$BRIDGE_DIR/start_hub.sh`، `$BRIDGE_DIR/dpkg_wrap.sh`، `$BRIDGE_DIR/agy_patch` (لینک نمادین یا کپی از `libagy_patch.so` با مجوز `0755`)، `$HOME/.local/bin/xdg-open` (`0755`)
- هوک APT/dpkg: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`، `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (نسخه اصلی در `$PREFIX/bin/dpkg.real` ذخیره می‌شود)
- پیکربندی پیش‌فرض هاب (`$HOME/.gemini/config/config.json`، `0600`، **فقط** در نصب تازه ساخته می‌شود): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`، `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`، `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`، `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`، `enableTerminalSandbox=false`، `permissionGrantsV2Migrated=true`
- دایرکتوری حساب‌ها: `$BRIDGE_DIR/accounts/` (`0700`)
- دایرکتوری پروکسی: `$HOME/.agy_proxy/` (`xray`، `config.json`، `xray.log`، `xray.pid`، `version`، `geoip.dat`، `geosite.dat`)
- لینک نمادین حافظه: `$HOME/storage/shared` → `/storage/emulated/0`
- صندوق ورودی اشتراک‌گذاری: `$HOME/inbox` (یا `<Downloads>/AntigravityInbox` با دسترسی عمومی Downloads)
- دایرکتوری‌های موقت نصب در `$PREFIX/tmp/`: `agy_a64_probe_<pid>`، `agy_glibc_setup`، `agy_arm7_upd`، `agy_curl_wrap`، `agy_install.sh`، `agydpkg.XXXXXX`

---

## ۳. متغیرهای محیطی و اسکریپت‌های پل تعبیه‌شده

### `buildTermuxEnv()`
- `PREFIX`، `HOME`، `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`، `TMPDIR="$PREFIX/tmp"`، `TERM="xterm-256color"`، `LANG="en_US.UTF-8"`، `AGY_ENABLE_HUB="1"`، `AGY_CLI_DISABLE_AUTO_UPDATE="1"`، `BROWSER="$HOME/.local/bin/xdg-open"`، `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (در صورت وجود)
- اضافه‌شده توسط `startHubAndBridge()`: `ANTIGRAVITY_CDE="true"` (وقتی `expose_hub_lan` روشن است)، `AGY_FORCE_RESTART="1"` (در راه‌اندازی مجدد اجباری) و همچنین متغیرهای پروکسی Xray وقتی مسیریابی هاب فعال است.
- اضافه‌شده توسط `start_hub.sh`: `RES_OPTIONS="attempts:2 timeout:2"`.
- اضافه‌شده توسط نصب‌کننده‌ها: `DEBIAN_FRONTEND=noninteractive`، `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (۳ اسکریپت)
1. **`start_hub.sh`:** از وجود `127.0.0.1 localhost` و `::1 localhost ip6-localhost` در `$PREFIX/etc/hosts` مطمئن می‌شود؛ `~/storage/shared` را می‌سازد؛ `bridge_server.py` قدیمی را می‌کشد؛ قفل اتمی `mkdir` را در `$BRIDGE_DIR/hub.lock` می‌گیرد (۱۵ تلاش × `0.2s` = `3s`؛ اگر PID مرده باشد یا فایل PID خالی قدیمی‌تر از `5s` باشد، قفل کهنه محسوب می‌شود)؛ PIDهای زامبی (`Z` در `/proc/$p/stat`) را نادیده می‌گیرد؛ `agy.log` را به `agy.log.prev` می‌چرخاند؛ مقدار `AGY_FORCE_RESTART=1` را مدیریت می‌کند (ارسال SIGTERM و انتظار `1s`، سپس SIGKILL)؛ دستور `agy --hub --hub-port=4400` را از طریق `stdbuf -oL -eL` + `setsid`/`nohup` اجرا کرده و `hub.pid` را می‌نویسد.
2. **`xdg-open`:** فقط آدرس‌های `http://`/`https://` را می‌پذیرد، به‌صورت اتمی در `$BRIDGE_DIR/pending_open_url` می‌نویسد (که توسط `FileObserver` و `pollForHubUrl` برای تحویل OAuth/مرورگر خارجی پایش می‌شود) و `[xdg-open] <url>` را در `agy.log` ثبت می‌کند.
3. **`dpkg_wrap.sh`:** جایگزین `$PREFIX/bin/dpkg` می‌شود (باینری اصلی در `dpkg.real` قرار دارد). برای فراخوانی‌های غیر `.deb` مستقیماً عبور می‌دهد. برای فایل‌های `.deb` یا دایرکتوری‌های حاوی `.deb`، هر بسته را باز می‌کند، `DEBIAN/*` (`agy_patch --file`) و جریان tar فایل‌سیستم (`agy_patch --tar`) را از `com.termux` به `com.agy.os` وصله می‌کند، `DEBIAN/md5sums` را دوباره محاسبه می‌کند، مجوز اسکریپت‌های maintainer را روی `0755` می‌گذارد، با `dpkg-deb -Znone` دوباره بسته‌بندی می‌کند، `dpkg.real` را اجرا می‌کند و `repair_wrapper_link` را صدا می‌زند تا `apt upgrade dpkg` نتواند wrapper را حذف کند.

---

## ۴. رابط HTTP در `LocalBridgeServer` (`127.0.0.1:4401`)

### بررسی‌های امنیتی و قالب‌بندی (Framing)
- **تلاش مجدد برای Bind:** ۳ تلاش (تأخیر `500ms × attempt`)، backlog برابر `16`، سمافور `16` کلاینت همزمان، `soTimeout=5000ms`، حداکثر هدر `16 KB`، حداکثر بدنه `32 KB` (`413 payload_too_large`).
- **اعتبارسنجی `Host`:** باید یکی از `127.0.0.1`، `localhost`، `127.0.0.1:4401` یا `localhost:4401` باشد (در غیر این صورت `403 forbidden_host`).
- **اعتبارسنجی `Origin` (در صورت وجود):** `http`/`https`، میزبان `localhost`/`127.0.0.1`، پورت `4400` یا `4401` (در غیر این صورت `403 forbidden_origin`).
- **`OPTIONS *`:** پاسخ `204 No Content` برای CORS preflight (بدون نیاز به توکن، `Max-Age: 600`).
- **احراز هویت روی تمام متدهای دیگر:** بررسی زمان‌ثابت `MessageDigest.isEqual` روی هدر `X-Bridge-Token` در برابر `~/.agy_bridge/bridge.token` (در غیر این صورت `403 unauthorized`).
- **قالب‌بندی:** انتقال chunked را رد می‌کند (`501 chunked_unsupported`)، `Content-Length` منفی/نامعتبر (`400`)، بدنه‌های ناقص (`400`) و خطوط درخواست خراب (`400`). پاسخ‌ها شامل `Cache-Control: no-store` و `Connection: close` هستند.

### اندپوینت‌ها
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** اگر راه‌اندازی مجدد در حال انجام باشد `409 restart_in_progress` برمی‌گرداند؛ در غیر این صورت `restartHub()` را اجرا می‌کند، در صورت موفقیت `com.agy.os.ACTION_HUB_URL_UPDATED` را پخش (broadcast) می‌کند و `200` (`ok:true`) یا `503` (`ok:false`) برمی‌گرداند.
- **`POST /notify`:** JSON را تجزیه می‌کند (`title` پیش‌فرض `"Antigravity"` حداکثر ۱۲۰ کاراکتر، `body` پیش‌فرض `"Agent task finished"` حداکثر ۵۰۰ کاراکتر)، نوتیفیکیشن بومی ارسال می‌کند و `200 {"ok":true}` برمی‌گرداند.
- **حالت پیش‌فرض (Fallback) → `404 {"ok":false,"error":"not_found"}`.**

---

## ۵. چرخه حیات دقیق از اجرای سرد تا اجرا

1. **`AntigravityMainActivity.onCreate`:** فراخوانی `initPaths`، `BugReportManager.installCrashHandler`، `syncCustomHubOrigin`، اجرای ناهمزمان `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`، `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`، بارگذاری ترجیحات (`setup_dismissed`، `keep_screen_on`، حریم خصوصی صفحه برنامه‌های اخیر)، شروع و اتصال (bind) به `TermuxService`.
2. **`TermuxService`:** `AntigravityBackgroundController` را راه‌اندازی می‌کند ← `LocalBridgeServer` (`4401`)، ناظر inotify از نوع `FileObserver` روی `$BRIDGE_DIR` (`CLOSE_WRITE | MOVED_TO` برای `pending_notify.json` و `pending_open_url`) و حلقه پایش هاب را اجرا می‌کند.
3. **بوت‌استرپ (`runBootstrapSequence`):** اگر `AGY_LITE_UPDATE && !isBootstrapReady()` باشد با `agy_splash_lite_error` متوقف می‌شود. `TermuxInstaller.setupBootstrapIfNeeded()` را اجرا می‌کند، تکمیل بوت‌استرپ را علامت می‌زند، `provisionBridgeAssets()` را صدا می‌زند (توکن، دایرکتوری‌ها، لینک نمادین حافظه، `config.json` تازه، اسکریپت‌ها، `agy_patch` و wrapper مربوط به `dpkg`).
4. **صفحه راه‌اندازی:** فقط در صورتی نمایش داده می‌شود که دسترسی All Files Access یا معافیت Battery Optimization وجود نداشته باشد و `!setup_dismissed` باشد.
5. **بررسی CLI:** اگر `isCustomHubMode` یا `isAgyInstalled()` برقرار باشد، `bootAntigravityHub()` را صدا می‌زند؛ در غیر این صورت صفحه آشنایی (onboarding) را نمایش می‌دهد.
6. **بوت و پایش هاب:** پروکسی را راه‌اندازی/اعمال می‌کند ← اگر در حالت محلی باشد، حساب‌ها را آشتی‌دهی کرده و `start_hub.sh` را اجرا می‌کند ← `pollForHubUrl(20000L)` (بررسی هر `150ms`؛ در صورت ظاهر شدن لینک Google OAuth مهلت را `+180s` تمدید می‌کند؛ با `HUB_URL_REGEX` + `isHubHttpReady()` کد HTTP در بازه `100..499` تطبیق می‌دهد؛ اگر HTTP به مدت `>= 4s` بدون توکن `#t=` آماده باشد، به `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"` برمی‌گردد).
   - `restartHub()` از تایم‌اوت `35000ms` استفاده می‌کند؛ جریان اتصال مجدد از `12000ms`.
7. **WebView آدرس را بارگذاری می‌کند** ← صفحه اسپلش مخفی می‌شود، دکمه شناور به‌روزرسانی می‌شود و بررسی شروع با وقفه ۶ ساعته برای اطلاعیه‌ها و به‌روزرسانی‌ها اجرا می‌شود.
8. **Broadcast Intentها:** `com.agy.os.ACTION_HUB_URL_UPDATED`، `com.agy.os.ACTION_SERVICE_STOPPED` و میانبرهای `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### وصله‌کاری ۳ لایه `com.termux` → `com.agy.os`
هر دو رشته **دقیقاً ۱۰ بایت ASCII** هستند، بنابراین آفست‌ها هرگز جابه‌جا نمی‌شوند:
1. **زمان بیلد (`patchBootstrapZip`):** تمام ورودی‌های غیرفشرده داخل `bootstrap-*.zip` را وصله می‌کند.
2. **زمان اجرا در APT (`dpkg_wrap.sh` + `libagy_patch.so`):** فراداده کنترل `.deb` و جریان‌های tar فایل‌سیستم را در هر نصب `apt`/`dpkg` به‌صورت خودکار وصله می‌کند.
3. **زمان اجرا در `arm7` هیبریدی (`patchGlibcPaths`):** فایل‌های معمولی (غیر لینک نمادین) درون `$PREFIX/glibc` را وصله می‌کند.

---

## ۶. نصب تازه و انواع فایل‌های APK

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — گوشی‌های استاندارد ARM ۶۴ بیتی (از اسکریپت رسمی گوگل `https://antigravity.google/cli/install.sh` استفاده می‌کند؛ به `>= 150 MB` فضای آزاد نیاز دارد).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — شبیه‌سازها/ChromeOS/x86_64. *نکته مهم:* گوگل فایل `android_amd64.json` را منتشر نمی‌کند (فقط `android_arm64` و `linux_amd64`)، بنابراین `install.sh` خطای 404 برمی‌گرداند؛ از **هاب ریموت / سفارشی** برای اتصال به `agy --hub` روی سیستم میزبان استفاده کنید.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — نسخه تجربی `arm7` هیبریدی (فقط کرنل ۶۴ بیتی / رام ۳۲ بیتی؛ به `>= 600 MB` فضای آزاد نیاز دارد).
- **`AntigravityStandalone-v<ver>-universal.apk`** — شامل تمام ABIها در یک فایل.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — به‌روزرسان‌کننده درجا با حجم حدود ۵ مگابایت بدون بوت‌استرپ (محیط لینوکس شما را دست‌نخورده نگه می‌دارد).

در طول نصب، یک wrapper برای `curl` در `$TMPDIR/agy_curl_wrap` فلگ `--progress-meter` را تحمیل می‌کند تا برنامه درصد (`%`) و سرعت انتقال را به‌صورت زنده تجزیه کند (محدودشده به `150ms`، هشدار توقف پس از `25s`). تحت `setsid` اجرا شده و `__AGY_INSTALL_PID__=$$` را چاپ می‌کند تا لغو نصب کل گروه پردازش را به‌تمیزی ببندد.

---

## ۷. حالت تجربی هیبریدی `arm7` (کرنل ۶۴ بیتی / رام ۳۲ بیتی)

بسیاری از دستگاه‌های اقتصادی ۲۰۱۹ تا ۲۰۲۳ دارای **پردازنده ۶۴ بیتی + کرنل لینوکس ۶۴ بیتی AArch64** همراه با **رام اندروید ۳۲ بیتی (`armeabi-v7a` / `armv8l`، بدون `/system/bin/linker64`)** هستند.

### سازگاری دستگاه
- **روی این موارد کار می‌کند:** کرنل ۶۴ بیتی AArch64 + رام ۳۲ بیتی + **دستورالعمل‌های اتمی ARMv8.1+ LSE**.
  - به‌صورت زنده با **CLI `1.6.2` / Server `2.42.0`** روی **Samsung Galaxy A13 (`SM-A137F`، MediaTek Helio G80، اندروید 14، کرنل `4.19.191`)** تایید شده است.
  - سایر مدل‌های احتمالاً سازگار: Samsung Galaxy A03/A04/A12/A13 (نسخه‌های با رام ۳۲ بیتی)، برخی مدل‌های Helio G35/G80/G85، Unisoc و مدل‌های اقتصادی Redmi/Realme/Moto E و G.
- **روی این موارد کار نمی‌کند:** پردازنده‌های تماماً ۳۲ بیتی (`armv7l`)، پردازنده‌های ۶۴ بیتی با کرنل ۳۲ بیتی، یا پردازنده‌های فاقد اتمیک‌های LSE (`SIGILL` با کد خروج `132`).

### خط لوله دقیق نصب هیبریدی
1. **کاوشگر کرنل ۱۳۲ بایتی ELF (`isAarch64KernelCapable`):** یک ELF استاتیک AArch64 از نوع `exit(42)` (`AARCH64_EXIT42_PROBE_HEX`) را در `$PREFIX/tmp/agy_a64_probe_<pid>` می‌نویسد، `LD_PRELOAD`/`LD_LIBRARY_PATH` را حذف می‌کند، اجرا می‌کند و کد خروج **`42`** را می‌طلبد.
2. **بررسی حافظه:** به **`>= 600 MB`** فضای آزاد نیاز دارد (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **پکیج ایزوله `glibc 2.44` (`aarch64`):** فایل `glibc_2.44_aarch64.deb` را از `packages-cf.termux.dev` دانلود می‌کند، هش SHA-256 برابر `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6` را راستی‌آزمایی می‌کند، در `$PREFIX/glibc` استخراج می‌کند، `include`/`share/i18n`/`share/locale` را برای صرفه‌جویی در فضا حذف می‌کند، مسیرهای `com.termux`→`com.agy.os` را با `patchGlibcPaths()` وصله می‌کند، فایل‌های `etc/hosts` (`127.0.0.1 localhost`، `::1 localhost ip6-localhost`)، `etc/nsswitch.conf` (`hosts: files dns`) و `etc/host.conf` (`order hosts,bind`) را می‌نویسد، به `etc/resolv.conf` لینک نمادین می‌زند و `.agy_patched_v244` را می‌نویسد.
4. **باینری `agy.va39`:** فایل `antigravity-termux-standalone.tar.gz` را از `wallentx/antigravity-cli-termux` (`releases/latest`) دانلود می‌کند، `agy.va39` را در `$PREFIX/bin/agy.va39` استخراج می‌کند (با پشتیبان‌گیری از باینری قبلی به `.bak`) و SHA-256 را در `install.log` ثبت می‌کند.
5. **راه‌انداز پاک‌اجرای ۲ مرحله‌ای (`~/.local/bin/agy`، لینک نمادین‌شده در `$PREFIX/bin/agy`):**
   - مرحله ۱ شرط `_AGY_CLEAN != 1` را بررسی می‌کند، `LD_PRELOAD` و `LD_LIBRARY_PATH` را unset می‌کند و `$PREFIX/bin/sh` را دوباره exec می‌کند تا فایل ۳۲ بیتی `libtermux-exec.so` از حافظه خارج شود.
   - مرحله ۲ متغیرهای `GODEBUG=netdns=cgo` و `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"` را export کرده و سپس `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"` را exec می‌کند.
6. **تایید و بازگردانی (Rollback):** دستور `agy --version` را اجرا می‌کند؛ کد خروج `132` فایل `.bak` را بازگردانی کرده و نبود اتمیک‌های LSE را گزارش می‌دهد.
7. **محافظت در برابر به‌روزرسانی خودکار:** `AGY_CLI_DISABLE_AUTO_UPDATE=1` مانع از بازنویسی راه‌انداز سفارشی توسط `agy` می‌شود.
8. **محدودیت فعلی:** مخزن `XTLS/Xray-core` فایل zip برای `android-arm32` منتشر نمی‌کند، بنابراین پروکسی داخلی روی `armeabi-v7a` در دسترس نیست.

---

## ۸. مهاجرت از Termux اصلی

در اپلیکیشن Termux اصلی فعلی خود اجرا کنید:

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

آنتی‌گرویتی را باز کنید ← مرکز کنترل ← **پشتیبان‌گیری و بازیابی آفلاین** ← **بازیابی پشتیبان (.tar.zst)**. تمام مسیرها به‌صورت ایمن از `com.termux` به `com.agy.os` نگاشت مجدد می‌شوند.

</div>
