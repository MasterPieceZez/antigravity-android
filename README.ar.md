<div dir="rtl">

# أنتيغرافيتي لنظام أندرويد (Antigravity for Android)

[English](README.md) | [فارسی](README.fa.md) | **العربية** | [עברית](README.he.md) | [Español](README.es.md) | [Русский](README.ru.md) | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

تطبيق أندرويد مستقل وغير رسمي لـ **Google Antigravity (`agy`)**. يجمع بيئة Linux المتوافقة مع Termux داخل ملف APK واحد (`com.agy.os`)، ويشغّل `agy --hub` محليًا دون الحاجة إلى صلاحيات الروت أو PRoot، ويفتح واجهة الويب الخاصة بـ Antigravity في WebView بملء الشاشة.

> غير تابع لشركة Google LLC أو لمشروع Termux.
>
> **ويكي التوثيق الكامل:** [تصفّح الويكي (جميع اللغات الـ 9)](docs/wiki/README.md) · [الويكي العربية](docs/wiki/ar/README.md)

## معاينة

![معاينة واجهة Antigravity for Android](docs/preview.png)

## ما يتضمنه التطبيق

- **بيئة Linux مستقلة (`com.agy.os`):** تضم حزمة تشغيل Termux الأولية (bootstrap)، وخدمة تعمل في المقدمة، وطرفية متعددة التبويبات داخل ملف APK واحد — وتُثبَّت بسلاسة إلى جانب Termux الأصلي.
- **عرض Hub WebView بملء الشاشة + مراكز Hub البعيدة:** يشغّل `agy --hub` محليًا (`localhost:4400`) أو يتصل بمراكز Hub بعيدة/مخصّصة (LAN، Tailscale، نفق SSH، Google Remote Control) مع دعم النوافذ المنبثقة لـ OAuth والإضافات، ومصادقة HTTP Basic Auth، ومطالبات شهادات SSL الموقّعة ذاتيًا، والاقتران عبر QR، وإدخال الميكروفون، والرفع/التنزيل الأصلي للملفات (RFC 5987 + إصلاح نوع MIME عبر البايتات السحرية).
- **وكيل V2Ray / Xray-core مدمج (دون `VpnService`):** يدعم بروتوكولات `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6)، و`VMess`، و`Trojan`، و`Shadowsocks` (بما في ذلك SIP002)، وروابط الاشتراك النصية العادية أو بترميز Base64 (حتى 40 ملف تعريف)، ومسح رمز QR، وملفات Xray JSON الخام، واختبار زمن الاستجابة وفرز أسرع العُقد، والتوافق مع صيغة الإخراج المسطّحة (flat outbound) في `Xray-core v26.12.22+`، ومفاتيح توجيه لكل مكوّن (Hub، التنزيلات والتحديثات، WebView، الطرفية)، ولوحة وكيل في الإعدادات السريعة.
- **9 لغات + دعم ذكي لاتجاه النص BiDi/RTL:** ترجمة كاملة لواجهة أندرويد وواجهة Hub عبر **English (`en`)، Persian (`fa`)، Arabic (`ar`)، Hebrew (`he`)، Spanish (`es`)، Russian (`ru`)، Turkish (`tr`)، Hindi (`hi`)، وSimplified Chinese (`zh-CN`)**، مع خط **Vazirmatn** المدمج للعمل دون إنترنت، وتثبيت صارم لاتجاه LTR لكتل الشيفرة البرمجية، والفروقات (diffs)، ومعاينات JSON، والطرفيات.
- **التبديل بين عدة حسابات والتبديل التلقائي عند نفاد الحصة:** لقطات بيانات اعتماد مشفّرة باستخدام Android Keystore مع تبديل تلقائي إلى حساب آخر محفوظ عند استنفاد الحصة.
- **قفل التطبيق والخصوصية:** قفل ببصمة حيوية، أو رمز PIN رقمي، أو نمط 3×3، مع مهلة قفل تلقائي قابلة للضبط، وخصوصية شاشة التطبيقات الأخيرة (`FLAG_SECURE`).
- **مركز التحكم والكبسولة العائمة (Floating Pill):** مركز تحكم بأسلوب القوائم المنسدلة (Accordion) متناغم مع ألوان واجهة Hub، ومربعات إعدادات سريعة، ووضع سكون/قفل استيقاظ تلقائي لـ Hub عند الخمول، وإشعارات عند اكتمال مهام الوكيل، وصندوق وارد لقائمة المشاركة Share Sheet (`~/inbox` أو `Download/AntigravityInbox`).
- **طرفية مدمجة متعددة التبويبات:** إجراءات اللصق/المسح (Paste/Clear)، وصف مفاتيح إضافية (`ESC`، `TAB`، ومفتاحَا `CTRL`/`ALT` الثابتان، والأسهم، والرموز)، وعناصر تحكم لتكبير/تصغير الخط.
- **نسخ احتياطي دون إنترنت والترحيل من Termux:** أداة `zstd 1.5.7` مدمجة لإنشاء نسخ احتياطية كاملة أو انتقائية بصيغة `.tar.zst`، وفحص سلامة الأرشيف عبر `zstd -t`، واستعادة النسخ مع إصلاح صلاحيات `0755`، ونقل تثبيتات Termux الأصلية.
- **مُحدِّث داخل التطبيق:** روابط إصدارات GitHub مثبّتة، وتحقق من `SHA256SUMS.txt`، وقناة بيتا اختيارية، وتحديثات `lite` خفيفة الوزن تحافظ على بيئة Linux الخاصة بك.
- **إبلاغ مشفّر عن الأخطاء بموافقة اختيارية:** **معطّل تمامًا افتراضيًا**، ويُعرض طلب واحد فقط، مع معاينة دقيقة لبيانات JSON وخيارات تحكم، وتنقيح عميق للبيانات الحساسة، وتشفير `RSA-OAEP-256 + AES-256-GCM` (`https://bugs.plazix.xyz/v1/report`، دون تسجيل عناوين IP، وحذف تلقائي بعد 14 يومًا). راجع [`docs/PRIVACY.md`](docs/PRIVACY.md).
- **أيقونة متناسقة مع السمة على Android 13+:** دعم أيقونة المُشغِّل التكيفية أحادية اللون.
- **دعم هجين تجريبي لـ `arm7`:** ملف `armeabi-v7a` APK للهواتف الاقتصادية المزوّدة بـ **نواة AArch64 بمعمارية 64 بت ونظام أندرويد 32 بت** (`zygote32` / `armv8l`)، باستخدام `glibc 2.44` المعزولة + `agy.va39`.

## الإعداد والتثبيت

### تثبيت جديد
1. نزّل ملف APK المناسب من صفحة [الإصدارات](https://github.com/MasterPieceZez/antigravity-android/releases):
   - **الهواتف القياسية بمعمارية 64 بت:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (موصى به)
   - **محاكيات `x86_64` / أجهزة Chromebook:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **الهواتف التجريبية ذات روم 32 بت + نواة 64 بت (مثل Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (راجع [ويكي المعمارية والإعداد](docs/wiki/ar/01-Architecture-and-Setup.md))
   - **تحديث مباشر للتطبيق (يحتفظ ببيئتك):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. افتح التطبيق، وامنح الأذونات الاختيارية إذا طُلب منك، ثم اضغط على **Install Antigravity Automatically**.

### النقل من تثبيت Termux حالي
في تطبيق Termux الحالي، نفّذ الأمر التالي:

</div>

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

<div dir="rtl">

ثم افتح Antigravity واختر **Import Backup / Port Termux (.tar.zst)**. تُعاد تهيئة مسارات الأرشيف تلقائيًا إلى `com.agy.os`.

## ويكي التوثيق

| الموضوع | الوصف |
|---|---|
| [الصفحة الرئيسية للويكي](docs/wiki/ar/README.md) | نظرة عامة وتنقل سريع |
| [01 — المعمارية والإعداد](docs/wiki/ar/01-Architecture-and-Setup.md) | البنية الداخلية، `com.agy.os`، التثبيت الجديد، الوضع الهجين `arm7`، الترحيل من Termux |
| [02 — الواجهة ومركز التحكم والطرفية](docs/wiki/ar/02-UI-Control-Center-and-Terminal.md) | WebView، مركز التحكم، الكبسولة العائمة، الطرفية، المربعات السريعة، الإشعارات |
| [03 — وكيل V2Ray ومركز Hub البعيد](docs/wiki/ar/03-V2Ray-Proxy-and-Remote-Hub.md) | وكيل Xray-core، مفاتيح التوجيه، الاشتراكات، مراكز Hub عبر LAN/Tailscale/SSH |
| [04 — الحسابات والنسخ الاحتياطي والتحديثات](docs/wiki/ar/04-Accounts-Backup-and-Updates.md) | Keystore لعدة حسابات، النسخ الاحتياطي/الاستعادة `.tar.zst`، `InAppUpdater` |
| [05 — اللغات والأمان والتشخيص](docs/wiki/ar/05-Languages-Security-and-Diagnostics.md) | اللغات الـ 9، محرك RTL/BiDi، قفل التطبيق، الإبلاغ المشفّر عن الأخطاء، استكشاف الأخطاء |

## ملاحظات أمنية
- يتحقق الجسر المحلي على `127.0.0.1:4401` من ترويسات `Origin` ويتطلب رمزًا عشوائيًا خاصًا بكل تثبيت في المسار `~/.agy_bridge/bridge.token` (`0600`).
- يفرض ملف `network_security_config.xml` استخدام HTTPS لنطاقات Google Remote Control وOAuth وGitHub، مع السماح بـ HTTP لـ `localhost`/`127.0.0.1` ومراكز Hub عبر LAN/Tailscale/SSH التي يضبطها المستخدم (مع تحذير داخل التطبيق للروابط البعيدة التي لا تستخدم HTTPS). الوصول عبر `file://` في WebView معطّل.
- الإبلاغ الاختياري عن الأخطاء **معطّل افتراضيًا**، وقابل للمعاينة قبل الإرسال، ومنقّح بعمق، ومشفّر من طرف إلى طرف (`RSA-OAEP-256 + AES-256-GCM`). راجع [`docs/PRIVACY.md`](docs/PRIVACY.md).

## الدعم والتبرعات

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **الشبكة:** TON (The Open Network)
- **الأصل:** Gram (`GRAM`)
- **عنوان المحفظة:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## الترخيص
- **GPL-3.0**، متفرّع من [termux/termux-app](https://github.com/termux/termux-app).
- طُوِّر بمساعدة الذكاء الاصطناعي واختُبر على أجهزة حقيقية (POCO X3 NFC، وPOCO X3 GT، وPOCO X6 PRO، وSamsung Galaxy A55، وSamsung Galaxy A36، وجهاز المرجع الهجين `arm7` Samsung Galaxy A13 `SM-A137F`).

</div>
