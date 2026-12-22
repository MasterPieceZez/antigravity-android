<div dir="rtl">

# ویکی آنتی‌گرویتی برای اندروید (فارسی)

[English](../en/README.md) | **فارسی** | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

مرجع فنی و کاربری کامل و راستی‌آزمایی‌شده از روی کد منبع برای **تمام زیرسیستم‌ها، تنظیمات، مسیرها، پورت‌ها، کلیدهای ترجیحات (preference keys)، محدودیت‌ها، کدهای خطا و موارد مرزی** در **آنتی‌گرویتی برای اندروید** (`com.agy.os`، نسخه فعلی سورس `v1.3.3-beta1` / `versionCode 144`، نسخه پایدار `v1.3.2` / `versionCode 143`).

![رابط کاربری هاب آنتی‌گرویتی](../assets/fa/01-hub.webp)

## فصل‌ها

1. **[۰۱ — معماری و راه‌اندازی](01-Architecture-and-Setup.md)**
   چیدمان کامل بسته (`com.agy.os`)، پورت‌ها (`4400`، `4401`، `20808`، `20809`)، API و امنیت `LocalBridgeServer`، اسکریپت‌های `start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`، وصله‌کاری ۳ لایه `com.termux` به `com.agy.os`، چرخه حیات دقیق از اجرای سرد تا خواب بیکاری، انواع فایل‌های APK، حالت رسمی در برابر هیبریدی تجربی `arm7` (`glibc 2.44` + `agy.va39` + کاوشگر ۱۳۲ بایتی ELF)، نکته مهم `x86_64` و مهاجرت از Termux.
2. **[۰۲ — رابط کاربری، مرکز کنترل و ترمینال](02-UI-Control-Center-and-Terminal.md)**
   تک‌تک دکمه‌ها، کلیدها، اسلایدرها، خلاصه‌ها، دیالوگ‌ها و کلیدهای ترجیحات در هر **۷ آکاردئون مرکز کنترل**، نوار عملیات سریع، مکانیک کشیدن/چسبیدن به لبه/تغییر شکل دکمه شناور متغیر (Floating Pill)، ترمینال داخلی چندتبه‌ای (۱۲ کلید کمکی، زوم فونت `16..56`)، میانبرهای صفحه‌کلید سخت‌افزاری، `AntigravityJsBridge` (`agent_bridge.js`، تستر میکروفون، پیوست از گالری، کشیدن برای رفتن به پروژه‌ها، محافظ بازیابی جریان پاسخ)، محدودیت‌های فایل/بایت‌های جادویی/صندوق ورودی Share Sheet، خواب بیکاری، قفل بیداری (wake locks)، نوتیفیکیشن‌ها، کاشی‌های Quick Settings و همگام‌سازی تم.
3. **[۰۳ — پروکسی V2Ray و هاب ریموت](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Xray-core محلی (`20808`/`20809`، بدون `VpnService`)، هر ۴ پروتکل URI + ترنسپورت‌ها + پارامترهای REALITY/XHTTP/gRPC/WS، روند دانلود/وارد کردن با SHA2-256، مسطح‌سازی خودکار outbound در `v26.12.22+`، محدودیت‌های تجزیه اشتراک (Base64/متن ساده، `MAX_PROFILES=40`، سقف 2 MiB، مواردی که پشتیبانی نمی‌شوند)، متغیرهای محیطی `ProxyRoutingScope` و قوانین `ProxyController` در WebView، تست تاخیر و failover، کاشی پروکسی در Quick Settings، نکته مهم `armeabi-v7a`، به همراه قوانین آدرس هاب ریموت/سفارشی، Google Remote Control، جفت‌سازی QR در LAN (`ANTIGRAVITY_CDE=true`)، احراز هویت Basic Auth، گواهی SSL خودامضا و هشدارهای متن ساده (cleartext).
4. **[۰۴ — حساب‌های کاربری، پشتیبان‌گیری و به‌روزرسانی](04-Accounts-Backup-and-Updates.md)**
   ذخیره‌سازی تصویر لحظه‌ای (snapshot) چندحسابه (۵ فایل استاندارد + کشف بازگشتی)، `ResilientCredentialCipher` (`AGYENC1`/`AGYENC2` با Keystore + کلید پشتیبان)، تریگرها و دوره استراحت failover سهمیه (`30m`)، منطق آشتی‌دهی (reconcile)، هر ۳ حالت `BackupMode` (`FULL`، `PACKAGES_ONLY`، `CONFIG_PROJECTS`)، فلگ‌های `zstd 1.5.7` و بررسی TOCTOU با SHA-256، جابه‌جایی اتمی و بازیابی از کرش، ترمیم `chmod 0755`، انتقال از Termux (`libagy_patch.so` با `--tar`/`--check-tar`)، لیست مجاز و جریان `SHA256SUMS.txt` در `InAppUpdater`، اولویت فایل‌های نصبی، کانال بتا، کش کردن ETag و دور زدن محدودیت منطقه.
5. **[۰۵ — زبان‌ها، امنیت و عیب‌یابی](05-Languages-Security-and-Diagnostics.md)**
   هر ۹ زبان (`en`، `fa`، `ar`، `he`/`values-iw`، `es`، `ru`، `tr`، `hi`، `zh-CN`)، تعداد رشته‌ها و کلیدهای JSON (`599`/`530`/`1018`)، محدوده `unicode-range` فونت Vazirmatn در `persian_bidi.js` و قفل LTR، قفل برنامه (`BIOMETRIC`/`PIN`/`PATTERN`، ۴ تا ۸ رقم، ۱۰۰۰ دور SHA-256، ۵ تلاش ناموفق/۳۰ ثانیه قفل موقت، `FLAG_SECURE`)، تمام ۱۴ مجوز `AndroidManifest`، فایل `network_security_config.xml`، طرح کامل گزارش باگ رمزنگاری‌شده (`RSA-OAEP-256+A256GCM`، تمام ۱۲ regex پنهان‌‌سازی، فیلتر نویز، فرمول اثرانگشت، بخش‌های `v1.3.3-beta1` شامل `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS`)، باگ‌ها/ناهنجاری‌های شناخته‌شده رابط کاربری و عیب‌یابی گام‌به‌گام.

## لینک‌های مرتبط
- [README اصلی](../../../README.md)
- [سیاست حریم خصوصی و گزارش باگ](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [تمام زبان‌های ویکی](../README.md)

</div>
