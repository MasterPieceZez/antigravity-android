<div dir="rtl">

# آنتی‌گرویتی برای اندروید

[English](README.md) | **فارسی** | [العربية](README.ar.md) | [עברית](README.he.md) | [Español](README.es.md) | [Русский](README.ru.md) | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

یک اپلیکیشن مستقل و غیررسمی اندروید برای **Google Antigravity (`agy`)**. این برنامه محیط لینوکسی Termux را درون یک فایل APK یکپارچه (`com.agy.os`) بسته‌بندی می‌کند، سرویس `agy --hub` را به‌صورت محلی و بدون نیاز به روت یا PRoot اجرا می‌کند و رابط وب آنتی‌گرویتی را در یک WebView تمام‌صفحه نمایش می‌دهد.

> وابستگی رسمی به Google LLC یا پروژه Termux ندارد.
>
> **ویکی کامل مستندات:** [مشاهده ویکی (هر ۹ زبان)](docs/wiki/README.md) · [ویکی فارسی](docs/wiki/fa/README.md)

## پیش‌نمایش

![پیش‌نمایش رابط کاربری آنتی‌گرویتی برای اندروید](docs/preview.png)

## امکانات موجود

- **محیط لینوکسی مستقل (`com.agy.os`):** bootstrap پروژه Termux، سرویس پیش‌زمینه (foreground service) و ترمینال چندتبه‌ای را در یک APK جمع می‌کند — و بدون تداخل در کنار Termux اصلی نصب می‌شود.
- **WebView تمام‌صفحه هاب + هاب‌های ریموت:** سرویس محلی `agy --hub` (`localhost:4400`) را اجرا می‌کند یا به هاب‌های ریموت/سفارشی (LAN، Tailscale، تونل SSH، Google Remote Control) متصل می‌شود؛ همراه با پنجره‌های بازشو OAuth/افزونه، احراز هویت HTTP Basic Auth، تایید SSL خودامضا، جفت‌سازی QR، ورودی میکروفون و آپلود/دانلود بومی (RFC 5987 + اصلاح MIME بر اساس magic-byte).
- **پروکسی داخلی V2Ray / Xray-core (بدون `VpnService`):** پشتیبانی از `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6)، `VMess`، `Trojan` و `Shadowsocks` (شامل SIP002)، لینک‌های اشتراک ساده/Base64 (تا ۴۰ پروفایل)، اسکن QR، JSON خام Xray، تست تاخیر (latency) و مرتب‌سازی بر اساس سریع‌ترین نود، سازگاری با فرمت مسطح outbound در `Xray-core v26.12.22+`، کلیدهای مسیریابی مجزا برای هر بخش (هاب، دانلودها و آپدیت‌ها، WebView، ترمینال) و کاشی پروکسی در Quick Settings.
- **۹ زبان + Smart BiDi/RTL:** ترجمه کامل رابط کاربری اندروید و رابط وب هاب به **انگلیسی (`en`)، فارسی (`fa`)، عربی (`ar`)، عبری (`he`)، اسپانیایی (`es`)، روسی (`ru`)، ترکی (`tr`)، هندی (`hi`) و چینی ساده‌شده (`zh-CN`)**، فونت آفلاین **Vazirmatn** و قفل اکید چپ‌به‌راست (LTR) برای بلوک‌های کد، diffها، پیش‌نمایش JSON و ترمینال‌ها.
- **جابه‌جایی چندحسابه و Failover خودکار:** اسنپ‌شات‌های رمزنگاری‌شده اطلاعات ورود با Android Keystore همراه با انتقال خودکار بین حساب‌های ذخیره‌شده هنگام اتمام سهمیه.
- **قفل برنامه و حریم خصوصی:** قفل بیومتریک، پین عددی یا الگوی ۳×۳، تاخیر قابل تنظیم برای قفل خودکار و مخفی‌سازی صفحه در برنامه‌های اخیر (`FLAG_SECURE`).
- **مرکز کنترل و دکمه شناور (Floating Pill):** مرکز کنترل آکاردئونی هماهنگ با تم هاب، کاشی‌های Quick Settings، خواب خودکار هاب در زمان بیکاری/wake-lock خودکار، نوتیفیکیشن اتمام کار ایجنت و صندوق ورودی Share Sheet (`~/inbox` یا `Download/AntigravityInbox`).
- **ترمینال داخلی چندتبه‌ای:** دکمه‌های Paste/Clear، کلیدهای کمکی (`ESC`، `TAB`، کلیدهای چسبان `CTRL`/`ALT`، جهت‌نماها، نمادها) و کنترل بزرگ‌نمایی فونت.
- **پشتیبان‌گیری آفلاین و مهاجرت از Termux:** مجهز به `zstd 1.5.7` برای پشتیبان‌گیری انتخابی یا کامل با فرمت `.tar.zst`، بررسی سلامت با `zstd -t`، بازیابی همراه با اصلاح مجوز `0755` و انتقال نصب‌های Termux اصلی.
- **آپدیتر درون‌برنامه‌ای:** آدرس‌های پین‌شده GitHub Releases، راستی‌آزمایی `SHA256SUMS.txt`، کانال اختیاری بتا و آپدیت‌های سبک `lite` که محیط لینوکسی شما را حفظ می‌کنند.
- **گزارش باگ رمزنگاری‌شده اختیاری (Opt-In):** به‌صورت اکید **خاموش در حالت پیش‌فرض**، پرسش یک‌باره، پیش‌نمایش دقیق JSON با کلیدهای انتخاب، سانسور عمیق اطلاعات حساس و رمزنگاری `RSA-OAEP-256 + AES-256-GCM` (`https://bugs.plazix.xyz/v1/report`، بدون ثبت IP، حذف خودکار پس از ۱۴ روز). فایل [`docs/PRIVACY.md`](docs/PRIVACY.md) را ببینید.
- **آیکون تم‌دار اندروید ۱۳+:** پشتیبانی از آیکون لانچر تطبیقی تک‌رنگ (monochrome).
- **پشتیبانی تجربی هیبریدی `arm7`:** فایل APK با معماری `armeabi-v7a` برای گوشی‌های اقتصادی دارای **کرنل ۶۴ بیتی AArch64 و رام اندروید ۳۲ بیتی** (`zygote32` / `armv8l`) با استفاده از `glibc 2.44` ایزوله + `agy.va39`.

## نصب و راه‌اندازی

### نصب تازه
1. فایل APK مناسب را از بخش [Releases](https://github.com/MasterPieceZez/antigravity-android/releases) دانلود کنید:
   - **گوشی‌های استاندارد ۶۴ بیتی:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (پیشنهادی)
   - **شبیه‌سازهای x86_64 / کروم‌بوک‌ها:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **گوشی‌های تجربی با رام ۳۲ بیتی + کرنل ۶۴ بیتی (مثل Galaxy A13 مدل `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` ([ویکی معماری و راه‌اندازی](docs/wiki/fa/01-Architecture-and-Setup.md) را ببینید)
   - **آپدیت درجا (با حفظ محیط لینوکسی شما):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. برنامه را باز کنید، در صورت درخواست مجوزهای اختیاری را تایید کنید و روی **Install Antigravity Automatically** بزنید.

### انتقال از نصب موجود Termux
در برنامه Termux فعلی خود دستور زیر را اجرا کنید:

</div>

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

<div dir="rtl">

سپس آنتی‌گرویتی را باز کنید و گزینه **Import Backup / Port Termux (.tar.zst)** را انتخاب نمایید. مسیرهای داخلی آرشیو به‌صورت خودکار به `com.agy.os` نگاشت می‌شوند.

## ویکی مستندات

| موضوع | توضیحات |
|---|---|
| [صفحه اصلی ویکی](docs/wiki/fa/README.md) | معرفی کلی و دسترسی سریع |
| [۰۱ — معماری و راه‌اندازی](docs/wiki/fa/01-Architecture-and-Setup.md) | ساختار داخلی، `com.agy.os`، نصب تازه، حالت هیبریدی `arm7`، مهاجرت از Termux |
| [۰۲ — رابط کاربری، مرکز کنترل و ترمینال](docs/wiki/fa/02-UI-Control-Center-and-Terminal.md) | WebView، مرکز کنترل، Floating Pill، ترمینال، کاشی‌ها، نوتیفیکیشن‌ها |
| [۰۳ — پروکسی V2Ray و هاب ریموت](docs/wiki/fa/03-V2Ray-Proxy-and-Remote-Hub.md) | پروکسی Xray-core، کلیدهای مسیریابی، اشتراک‌ها، هاب‌های LAN/Tailscale/SSH |
| [۰۴ — حساب‌های کاربری، پشتیبان‌گیری و به‌روزرسانی](docs/wiki/fa/04-Accounts-Backup-and-Updates.md) | چندحسابه با Keystore، پشتیبان‌گیری/بازیابی `.tar.zst`، `InAppUpdater` |
| [۰۵ — زبان‌ها، امنیت و عیب‌یابی](docs/wiki/fa/05-Languages-Security-and-Diagnostics.md) | ۹ زبان، RTL/BiDi، قفل برنامه، گزارش باگ رمزنگاری‌شده، رفع اشکال |

## نکات امنیتی
- پل ارتباطی محلی روی `127.0.0.1:4401` هدرهای `Origin` را اعتبارسنجی می‌کند و نیازمند توکن تصادفی اختصاصی هر نصب در مسیر `~/.agy_bridge/bridge.token` (با مجوز `0600`) است.
- فایل `network_security_config.xml` پروتکل HTTPS را برای دامنه‌های Google Remote Control، OAuth و GitHub الزامی می‌کند، اما اتصال HTTP را برای `localhost`/`127.0.0.1` و هاب‌های LAN/Tailscale/SSH تنظیم‌شده توسط کاربر مجاز می‌داند (همراه با هشدار درون‌برنامه‌ای برای آدرس‌های ریموت غیرHTTPS). دسترسی `file://` در WebView غیرفعال است.
- گزارش باگ اختیاری **به‌صورت پیش‌فرض خاموش** است، پیش از ارسال قابل پیش‌نمایش است، به‌طور عمیق سانسور می‌شود و به‌صورت سرتاسری رمزنگاری می‌گردد (`RSA-OAEP-256 + AES-256-GCM`). فایل [`docs/PRIVACY.md`](docs/PRIVACY.md) را ببینید.

## حمایت و دونیت

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **شبکه:** TON (The Open Network)
- **دارایی:** Gram (`GRAM`)
- **آدرس کیف پول:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## مجوز
- **GPL-3.0**، منشعب از [termux/termux-app](https://github.com/termux/termux-app).
- ساخته‌شده با کمک هوش مصنوعی و تست‌شده روی سخت‌افزار واقعی (POCO X3 NFC، POCO X3 GT، POCO X6 PRO، Samsung Galaxy A55، Samsung Galaxy A36 و دستگاه مرجع هیبریدی `arm7` یعنی Samsung Galaxy A13 `SM-A137F`).

</div>
