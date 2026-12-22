<div dir="rtl">

# ویکی آنتی‌گرویتی برای اندروید (فارسی)

[English](../en/README.md) | **فارسی** | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

به ویکی کامل مستندات **آنتی‌گرویتی برای اندروید** (`com.agy.os`) خوش آمدید؛ یک اپلیکیشن مستقل و غیررسمی اندروید که **Google Antigravity (`agy`)** را به‌صورت بومی و بدون نیاز به روت یا PRoot روی اندروید اجرا می‌کند.

## فصل‌ها

1. **[۰۱ — معماری و راه‌اندازی](01-Architecture-and-Setup.md)**
   نحوه همکاری محیط بسته‌بندی‌شده Termux، دستور `agy --hub`، اسکریپت `start_hub.sh` و `LocalBridgeServer` — به همراه نصب تازه، پشتیبانی تجربی هیبریدی `arm7` (کرنل ۶۴ بیتی / رام ۳۲ بیتی) و مهاجرت از Termux اصلی.
2. **[۰۲ — رابط کاربری، مرکز کنترل و ترمینال](02-UI-Control-Center-and-Terminal.md)**
   WebView تمام‌صفحه، `AntigravityJsBridge`، مرکز کنترل، دکمه شناور متغیر (Floating Pill)، کاشی‌های Quick Settings، ترمینال داخلی چندتبه‌ای، صندوق ورودی Share Sheet، میکروفون/STT، نوتیفیکیشن‌ها، خواب در زمان بیکاری و آیکون تک‌رنگ اندروید ۱۳+.
3. **[۰۳ — پروکسی V2Ray و هاب ریموت](03-V2Ray-Proxy-and-Remote-Hub.md)**
   پروکسی داخلی Xray-core (بدون `VpnService`)، پروتکل‌های پشتیبانی‌شده، فرمت مسطح outbound در `Xray-core v26.12.22+`، لینک‌های اشتراک، اسکن QR، کلیدهای مسیریابی مجزا، تست تاخیر، به همراه هاب‌های ریموت/LAN/Tailscale/SSH/Google Remote Control.
4. **[۰۴ — حساب‌های کاربری، پشتیبان‌گیری و به‌روزرسانی](04-Accounts-Backup-and-Updates.md)**
   جابه‌جایی چندحسابه رمزنگاری‌شده و failover سهمیه، پشتیبان‌گیری و بازیابی آفلاین `.tar.zst` (`zstd 1.5.7`)، `InAppUpdater` همراه با راستی‌آزمایی `SHA256SUMS.txt`، کانال بتا و دور زدن تجربی محدودیت منطقه.
5. **[۰۵ — زبان‌ها، امنیت و عیب‌یابی](05-Languages-Security-and-Diagnostics.md)**
   هر ۹ زبان پشتیبانی‌شده، موتور Smart BiDi/RTL، قفل برنامه (بیومتریک/پین/الگو)، معماری امنیتی، گزارش باگ رمزنگاری‌شده اختیاری (`bugs.plazix.xyz`) و مراحل رایج عیب‌یابی.

## لینک‌های مرتبط
- [README اصلی](../../../README.md)
- [سیاست حریم خصوصی و گزارش باگ](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [تمام زبان‌های ویکی](../README.md)

</div>
