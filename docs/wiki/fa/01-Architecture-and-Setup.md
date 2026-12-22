<div dir="rtl">

# ۰۱ — معماری و راه‌اندازی

[← صفحه اصلی ویکی](README.md) | [بعدی: رابط کاربری، مرکز کنترل و ترمینال →](02-UI-Control-Center-and-Terminal.md)

## معماری سطح بالا

آنتی‌گرویتی برای اندروید یک محیط لینوکسی کامل سازگار با Termux را درون یک فایل APK با شناسه برنامه اندروید اختصاصی خود (`com.agy.os`) بسته‌بندی می‌کند، بنابراین بدون هیچ تداخلی در کنار Termux اصلی (`com.termux`) نصب می‌شود.

### اجزای اصلی
- **`AntigravityMainActivity.kt`:** اکتیویتی میزبان تمام‌صفحه اصلی که WebView هاب، صفحه اسپلش، مراحل راه‌اندازی اولیه (onboarding)، لایه ترمینال، Floating Pill، لایه قفل برنامه و رویدادهای چرخه حیات را مدیریت می‌کند.
- **`AntigravityEngine.kt`:** مدیریت مسیرها (`FILES_DIR`، `PREFIX_DIR`، `HOME_DIR`، `BRIDGE_DIR`)، آمادگی bootstrap، نصب خودکار CLI، شروع/راه‌اندازی مجدد/پایش هاب، عیب‌یابی، بررسی نسخه‌های GitHub و اعلانات عمومی.
- **`AntigravityHubViewModel.kt`:** پیگیری فازهای رابط کاربری (`Initializing`، `SetupPermissions`، `Onboarding`، `Booting`، `Running`، `Error`) و بازیابی از کرش رندرر WebView.
- **`LocalBridgeServer.kt`:** پل ارتباطی سبک HTTP محلی که به‌طور اکید روی `127.0.0.1:4401` مقید شده و برای وضعیت بومی/نوتیفیکیشن/عملیات کنترلی به‌کار می‌رود. محافظت‌شده با بررسی هدر `Origin` و توکن اختصاصی هر نصب (`~/.agy_bridge/bridge.token`، با مجوز `0600`).
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** استخراج bootstrap لینوکس توکار، سرویس پیش‌زمینه (foreground service)، قفل‌های بیداری (wake locks) و نشست‌های ترمینال.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** راه‌انداز سریال‌شده هاب با استفاده از دایرکتوری قفل (`~/.agy_bridge/hub.lock`)، دستورات `stdbuf -oL -eL` و `setsid`/`nohup`، چرخش لاگ (`agy.log` / `agy.log.prev`)، ترمیم `localhost` در فایل hosts و ایجاد symlink مسیر `~/storage/shared`.
- **`SplashWebViewController.kt`:** صفحه اسپلش انیمیشنی آفلاین که هنگام راه‌اندازی یا نصب نمایش داده می‌شود.
- **`ShizukuHelper.kt` & `RunCommandService.java`:** یکپارچه‌سازی‌های کمکی اختیاری به ارث رسیده و تطبیق‌یافته از Termux.

### مسیرهای کلیدی روی دستگاه
- ریشه فایل‌های برنامه: `/data/data/com.agy.os/files`
- پیشوند لینوکس (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- پوشه خانگی کاربر (`$HOME`): `/data/data/com.agy.os/files/home`
- باینری رسمی CLI (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- باینری و لودر هیبریدی `arm7`: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + لانچر ۲ مرحله‌ای در `~/.local/bin/agy`
- وضعیت و لاگ‌های پل ارتباطی: `~/.agy_bridge/` (`agy.log`، `agy.log.prev`، `install.log`، `hub.url`، `hub.pid`، `bridge.token`)
- دایرکتوری پروکسی محلی: `~/.agy_proxy/` (`xray`، فایل پیکربندی، لاگ‌ها)
- صندوق ورودی اشتراک‌گذاری: `~/inbox` (جایگزین: `Download/AntigravityInbox`)

### پورت‌های محلی
- **`127.0.0.1:4400` / `localhost:4400`:** رابط وب و سرور API دستور `agy --hub --hub-port=4400`.
- **`127.0.0.1:4401`:** پل بومی `LocalBridgeServer`.
- **`127.0.0.1:10808` / `10809` (پیش‌فرض هنگام فعال بودن پروکسی):** ورودی محلی SOCKS5 / HTTP هسته Xray-core.

### چرا `targetSdkVersion=28`؟
این برنامه اندروید ۹ (`targetSdkVersion=28`، `minSdkVersion=24`، `compileSdkVersion=36`) را هدف قرار می‌دهد تا فایل‌های اجرایی ذخیره‌شده در حافظه خصوصی برنامه (`$PREFIX/bin`، `~/.local/bin`) بتوانند بدون محدودیت‌های W^X اندروید ۱۰+ (که مانع اجرای باینری‌های بومی Termux می‌شوند) مستقیماً اجرا گردند.

---

## نسخه‌های APK و معماری‌های (ABI) پشتیبانی‌شده

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — پیشنهادی برای گوشی‌های مدرن ARM ۶۴ بیتی.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — برای شبیه‌سازهای اندروید `x86_64`، سیستم‌عامل ChromeOS و کانتینرهای لینوکس.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — بیلد **تجربی هیبریدی `arm7`** برای دستگاه‌های اقتصادی دارای **پردازنده ۶۴ بیتی + کرنل ۶۴ بیتی AArch64 با رام اندروید ۳۲ بیتی** (`zygote32` / `armv8l`).
- **`AntigravityStandalone-v<ver>-universal.apk`** — ترکیب همه ABIها در یک APK (حجم دانلود بیشتر).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — آپدیتر درجای کم‌حجم (حدود ۵ مگابایت) بدون bootstrap توکار Termux؛ محیط لینوکسی و فایل‌های نصب‌شده شما را حفظ می‌کند.

---

## نصب تازه

1. فایل APK منطبق را از [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases) دانلود کنید.
2. آنتی‌گرویتی را نصب و باز کنید.
3. در صورت نمایش درخواست، مجوزهای اختیاری را اعطا کنید (اعلان‌ها، معافیت بهینه‌سازی باتری، دسترسی به همه فایل‌ها — دانلودها و اشتراک‌گذاری‌ها به MediaStore / `~/inbox` نیز متکی می‌شوند).
4. روی **Install Antigravity Automatically** بزنید.
   - روی **`arm64-v8a` / `x86_64`**: اسکریپت رسمی گوگل یعنی `https://antigravity.google/cli/install.sh` را همراه با درصد پیشرفت `%` و سرعت انتقال لحظه‌ای دانلود و اجرا می‌کند.
   - توجه: آپدیتر خودکار گوگل فایل `android_amd64.json` را منتشر نمی‌کند، بنابراین در شبیه‌سازهای `x86_64` می‌توانید از طریق **Remote / Custom Hub** به یک `agy --hub` خارجی/میزبان متصل شوید.
5. پس از نصب، برنامه اسکریپت `start_hub.sh` را اجرا می‌کند، آدرس `http://127.0.0.1:4400/` را پایش کرده و URL دارای `#t=<token>` را از `agy.log` استخراج می‌کند و سپس رابط وب را به‌طور خودکار باز می‌کند.

---

## حالت تجربی هیبریدی `arm7` (کرنل ۶۴ بیتی / رام ۳۲ بیتی)

بسیاری از گوشی‌های اقتصادی (مثلاً Samsung Galaxy A03/A04/A12/A13، برخی مدل‌های Helio G35/G80/G85، پردازنده‌های Unisoc و مدل‌های Redmi/Realme/Moto E & G با اندروید ۱۱ تا ۱۴) دارای **پردازنده ۶۴ بیتی و کرنل لینوکس ۶۴ بیتی** هستند، اما روی یک **رام اندروید ۳۲ بیتی (`armeabi-v7a`، بدون `/system/bin/linker64`)** اجرا می‌شوند.

### ماتریس سازگاری
- **پشتیبانی‌شده:** کرنل ۶۴ بیتی AArch64 + رام ۳۲ بیتی (`armv8l`) + **دستورالعمل‌های اتمیک ARMv8.1+ LSE**.
  - تاییدشده هنگام اجرای `CLI 1.6.2 / Server 2.42.0` روی گوشی واقعی **Samsung Galaxy A13 (`SM-A137F`، پردازنده MediaTek Helio G80، اندروید ۱۴)**.
- **پشتیبانی‌نشده:** پردازنده‌های ۳۲ بیتی واقعی (`armv7l`)، پردازنده‌های ۶۴ بیتی با **کرنل ۳۲ بیتی**، یا پردازنده‌های فاقد دستورالعمل‌های اتمیک LSE (`SIGILL`).

### نحوه عملکرد حالت هیبریدی
1. پیش از نصب، `AntigravityEngine.isAarch64KernelCapable()` یک **پروب استاتیک ۱۳۲ بایتی ELF معماری AArch64 از نوع `exit(42)`** را اجرا می‌کند. اگر خروجی `42` نباشد، نصب با یک توضیح شفاف متوقف می‌شود.
2. نیازمند **حداقل ۶۰۰ مگابایت فضای آزاد حافظه داخلی** در حین نصب است.
3. نسخه رسمی **Termux `glibc 2.44` (`aarch64`)** را از `packages-cf.termux.dev` دانلود می‌کند (با راستی‌آزمایی SHA-256)، در `$PREFIX/glibc` استخراج می‌کند، فایل‌های غیرضروری `include`/`share/i18n`/`share/locale` را حذف می‌کند، `com.termux` را درجا به `com.agy.os` پچ می‌کند و فایل‌های `etc/hosts`، `etc/nsswitch.conf`، `etc/host.conf` و `etc/resolv.conf` را می‌نویسد.
4. فایل `agy.va39` را از `wallentx/antigravity-cli-termux` درون `$PREFIX/bin/agy.va39` دانلود می‌کند (همراه با بازگشت نسخه پشتیبان `.bak` و بررسی `--version`؛ کد خروج `132` نشانه نبود دستورالعمل‌های اتمیک LSE است).
5. یک **لانچر ۲ مرحله‌ای clean-exec** در مسیر `~/.local/bin/agy` (با symlink در `$PREFIX/bin/agy`) می‌نویسد که `LD_PRELOAD` و `LD_LIBRARY_PATH` را پاک می‌کند، `$PREFIX/bin/sh` را مجدداً اجرا (re-exec) می‌کند تا کتابخانه ۳۲ بیتی `libtermux-exec.so` را از حافظه خارج کند، `GODEBUG=netdns=cgo` و `SSL_CERT_FILE` را تنظیم می‌کند و سپس `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39` را اجرا می‌کند.
6. متغیر `AGY_CLI_DISABLE_AUTO_UPDATE=1` را تنظیم می‌کند تا `agy` هیچ‌گاه روی لانچر ۲ مرحله‌ای بازنویسی نکند.
7. محدودیت فعلی: پروکسی داخلی Xray-core هنوز روی `armeabi-v7a` در دسترس نیست زیرا XTLS باینری `android-arm32` منتشر نمی‌کند.

---

## مهاجرت از Termux اصلی

در برنامه Termux اصلی فعلی خود دستور زیر را اجرا کنید:

</div>

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

<div dir="rtl">

سپس آنتی‌گرویتی را باز کرده و گزینه **Import Backup / Port Termux (.tar.zst)** را انتخاب کنید. مسیرهای داخلی در حین بازیابی از `com.termux` به `com.agy.os` نگاشت می‌شوند.

</div>
