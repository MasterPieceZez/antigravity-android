<div dir="rtl">

# ويكي Antigravity for Android (العربية)

[English](../en/README.md) | [فارسی](../fa/README.md) | **العربية** | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

مرحبًا بك في ويكي التوثيق الكامل لتطبيق **Antigravity for Android** (`com.agy.os`)، وهو تطبيق أندرويد مستقل وغير رسمي يشغّل **Google Antigravity (`agy`)** أصليًا على أندرويد دون الحاجة إلى صلاحيات الروت أو PRoot.

## الفصول

1. **[01 — المعمارية والإعداد](01-Architecture-and-Setup.md)**
   كيف تعمل بيئة Termux المدمجة، و`agy --hub`، و`start_hub.sh`، و`LocalBridgeServer` معًا — بالإضافة إلى التثبيت الجديد، والدعم الهجين التجريبي لـ `arm7` (نواة 64 بت / روم 32 بت)، والترحيل من Termux الأصلي.
2. **[02 — الواجهة ومركز التحكم والطرفية](02-UI-Control-Center-and-Terminal.md)**
   عرض WebView بملء الشاشة، و`AntigravityJsBridge`، ومركز التحكم، والكبسولة العائمة المتحوّلة، ومربعات الإعدادات السريعة، والطرفية المدمجة متعددة التبويبات، وصندوق وارد Share Sheet، والميكروفون/STT، والإشعارات، ووضع السكون عند الخمول، والأيقونة أحادية اللون في Android 13+.
3. **[03 — وكيل V2Ray ومركز Hub البعيد](03-V2Ray-Proxy-and-Remote-Hub.md)**
   وكيل Xray-core المدمج (دون `VpnService`)، والبروتوكولات المدعومة، وصيغة الإخراج المسطّحة في `Xray-core v26.12.22+`، والاشتراكات، ومسح QR، ومفاتيح التوجيه لكل مكوّن، واختبارات زمن الاستجابة، بالإضافة إلى مراكز Hub البعيدة وعبر LAN/Tailscale/SSH/Google Remote Control.
4. **[04 — الحسابات والنسخ الاحتياطي والتحديثات](04-Accounts-Backup-and-Updates.md)**
   التبديل المشفّر بين عدة حسابات والتبديل التلقائي عند نفاد الحصة، والنسخ الاحتياطي والاستعادة دون إنترنت بصيغة `.tar.zst` (`zstd 1.5.7`)، و`InAppUpdater` مع التحقق من `SHA256SUMS.txt`، وقناة بيتا، وتجاوز أهلية المنطقة التجريبي.
5. **[05 — اللغات والأمان والتشخيص](05-Languages-Security-and-Diagnostics.md)**
   جميع اللغات الـ 9 المدعومة، ومحرك Smart BiDi/RTL، وقفل التطبيق (بصمة حيوية/PIN/نمط)، وبنية الأمان، والإبلاغ المشفّر عن الأخطاء بموافقة اختيارية (`bugs.plazix.xyz`)، وخطوات استكشاف الأخطاء الشائعة.

## روابط ذات صلة
- [ملف README الرئيسي](../../../README.md)
- [سياسة الخصوصية والإبلاغ عن الأخطاء](../../PRIVACY.md)
- [إصدارات GitHub](https://github.com/MasterPieceZez/antigravity-android/releases)
- [جميع لغات الويكي](../README.md)

</div>
