<div dir="rtl">

# 01 — المعمارية والإعداد

[→ الصفحة الرئيسية للويكي](README.md) | [التالي: الواجهة ومركز التحكم والطرفية ←](02-UI-Control-Center-and-Terminal.md)

## المعمارية العامة

يحزم Antigravity for Android بيئة Linux متوافقة مع Termux بالكامل داخل ملف APK واحد بمعرّف تطبيق أندرويد خاص به (`com.agy.os`)، لذلك يُثبَّت بسلاسة جنبًا إلى جنب مع Termux الأصلي (`com.termux`).

### المكوّنات الأساسية
- **`AntigravityMainActivity.kt`:** النشاط المضيف الرئيسي بملء الشاشة الذي يدير Hub WebView، وشاشة البداية (splash)، والإعداد الأولي (onboarding)، وواجهة الطرفية المتراكبة، والكبسولة العائمة (Floating Pill)، وواجهة قفل التطبيق، وأحداث دورة الحياة.
- **`AntigravityEngine.kt`:** يدير المسارات (`FILES_DIR`، `PREFIX_DIR`، `HOME_DIR`، `BRIDGE_DIR`)، وجاهزية الحزمة الأولية (bootstrap)، والتثبيت التلقائي لـ CLI، وبدء تشغيل/إعادة تشغيل/فحص Hub، والتشخيصات، وفحص إصدارات GitHub، والإعلانات العامة.
- **`AntigravityHubViewModel.kt`:** يتتبع مراحل الواجهة (`Initializing`، `SetupPermissions`، `Onboarding`، `Booting`، `Running`، `Error`) واستعادة مُصيِّر WebView بعد الأعطال.
- **`LocalBridgeServer.kt`:** جسر HTTP محلي خفيف الوزن مرتبط بصرامة بـ `127.0.0.1:4401` لإجراءات الحالة والإشعارات والتحكم الأصلية. محمي بفحص ترويسة `Origin` ورمز فريد لكل تثبيت (`~/.agy_bridge/bridge.token`، بصلاحيات `0600`).
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** استخراج حزمة Linux الأولية المدمجة، والخدمة الأمامية، وأقفال الاستيقاظ (wake locks)، وجلسات الطرفية.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** مُشغِّل Hub متسلسل يستخدم مجلد قفل (`~/.agy_bridge/hub.lock`)، و`stdbuf -oL -eL`، و`setsid`/`nohup`، وتدوير السجلات (`agy.log` / `agy.log.prev`)، وإصلاح إدخال `localhost` في ملف hosts، وإعداد الرابط الرمزي `~/storage/shared`.
- **`SplashWebViewController.kt`:** شاشة تحميل متحركة تعمل دون إنترنت وتظهر أثناء التشغيل أو التثبيت.
- **`ShizukuHelper.kt` & `RunCommandService.java`:** تكاملات مساعدة اختيارية موروثة/مكيّفة من Termux.

### المسارات الرئيسية على الجهاز
- جذر ملفات التطبيق: `/data/data/com.agy.os/files`
- بادئة Linux (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- مجلد المستخدم (`$HOME`): `/data/data/com.agy.os/files/home`
- الملف التنفيذي الرسمي لـ CLI (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- الملف التنفيذي والمحمّل الهجين لـ `arm7`: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + مُشغِّل من مرحلتين في `~/.local/bin/agy`
- حالة الجسر والسجلات: `~/.agy_bridge/` (`agy.log`، `agy.log.prev`، `install.log`، `hub.url`، `hub.pid`، `bridge.token`)
- مجلد الوكيل المحلي: `~/.agy_proxy/` (`xray`، الإعدادات، السجلات)
- صندوق وارد المشاركة: `~/inbox` (البديل `Download/AntigravityInbox`)

### المنافذ المحلية
- **`127.0.0.1:4400` / `localhost:4400`:** واجهة الويب وخادم API الخاص بـ `agy --hub --hub-port=4400`.
- **`127.0.0.1:4401`:** الجسر الأصلي `LocalBridgeServer`.
- **`127.0.0.1:10808` / `10809` (افتراضيًا عند تفعيل الوكيل):** مدخلا SOCKS5 / HTTP المحليان لـ Xray-core.

### لماذا `targetSdkVersion=28`؟
يستهدف التطبيق أندرويد 9 (`targetSdkVersion=28`، `minSdkVersion=24`، `compileSdkVersion=36`) كي يمكن تنفيذ الملفات التنفيذية المخزّنة في مساحة التخزين الخاصة بالتطبيق (`$PREFIX/bin`، `~/.local/bin`) مباشرةً دون أن تمنع قيود W^X في أندرويد 10+ تشغيل ثنائيات Termux الأصلية.

---

## نُسخ APK والمعماريات (ABIs) المدعومة

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — موصى به لهواتف ARM الحديثة بمعمارية 64 بت.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — لمحاكيات أندرويد `x86_64`، وChromeOS، وحاويات Linux.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — نسخة **تجريبية هجينة `arm7`** للأجهزة الاقتصادية ذات **معالج 64 بت + نواة AArch64 بمعمارية 64 بت تشغّل روم أندرويد 32 بت** (`zygote32` / `armv8l`).
- **`AntigravityStandalone-v<ver>-universal.apk`** — تجمع جميع المعماريات في ملف APK واحد (حجم تنزيل أكبر).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — أداة تحديث موضعية صغيرة الحجم (~5 ميجابايت) بدون حزمة Termux الأولية المدمجة؛ تحافظ على بيئة Linux المثبّتة وملفاتك.

---

## تثبيت جديد

1. نزّل ملف APK المطابق من [إصدارات GitHub](https://github.com/MasterPieceZez/antigravity-android/releases).
2. ثبّت التطبيق وافتحه.
3. امنح الأذونات الاختيارية عند الطلب (الإشعارات، والاستثناء من تحسين البطارية، والوصول إلى جميع الملفات — كما تستخدم التنزيلات والمشاركات البديل MediaStore / `~/inbox`).
4. اضغط على **Install Antigravity Automatically**.
   - على **`arm64-v8a` / `x86_64`**: ينزّل ويشغّل السكربت الرسمي من Google على `https://antigravity.google/cli/install.sh` مع عرض نسبة التقدم `%` وسرعة النقل مباشرةً.
   - ملاحظة: لا ينشر المُحدِّث التلقائي من Google ملف `android_amd64.json`، لذلك يمكنك على محاكيات `x86_64` الاتصال بـ `agy --hub` خارجي أو على الجهاز المضيف عبر **Remote / Custom Hub**.
5. بعد التثبيت، يشغّل التطبيق `start_hub.sh`، ويفحص `http://127.0.0.1:4400/`، ويحلّل رابط `#t=<token>` من `agy.log`، ثم يفتح واجهة الويب تلقائيًا.

---

## الوضع الهجين التجريبي `arm7` (نواة 64 بت / روم 32 بت)

تأتي العديد من الهواتف الاقتصادية (مثل Samsung Galaxy A03/A04/A12/A13 وبعض طرازات Helio G35/G80/G85 وUnisoc وRedmi/Realme/Moto E & G بنظام أندرويد 11–14) بـ **معالج 64 بت ونواة Linux 64 بت**، لكنها تعمل بـ **روم أندرويد 32 بت (`armeabi-v7a`، بدون `/system/bin/linker64`)**.

### مصفوفة التوافق
- **مدعوم:** نواة AArch64 بمعمارية 64 بت + روم 32 بت (`armv8l`) + **تعليمات ARMv8.1+ LSE atomics**.
  - تم التحقق من تشغيل `CLI 1.6.2 / Server 2.42.0` فعليًا على جهاز **Samsung Galaxy A13 (`SM-A137F`، MediaTek Helio G80، أندرويد 14)**.
- **غير مدعوم:** معالجات 32 بت الحقيقية (`armv7l`)، أو معالجات 64 بت تعمل بـ **نواة 32 بت**، أو المعالجات التي تفتقر إلى LSE atomics (`SIGILL`).

### كيف يعمل الوضع الهجين
1. قبل التثبيت، ينفّذ `AntigravityEngine.isAarch64KernelCapable()` **مسبار ELF ثابتًا لـ AArch64 بحجم 132 بايت يستدعي `exit(42)`**. إذا لم يُرجع `42`، يتوقف التثبيت بأمان مع رسالة توضيحية.
2. يتطلب **>= 600 ميجابايت من مساحة التخزين الداخلية الحرة** أثناء التثبيت.
3. ينزّل حزمة **Termux `glibc 2.44` (`aarch64`)** الرسمية من `packages-cf.termux.dev` (مع التحقق عبر SHA-256)، ويفكّها في `$PREFIX/glibc`، ويزيل الملفات غير الضرورية (`include`/`share/i18n`/`share/locale`)، ويرقّع `com.termux` ← `com.agy.os` في موضعها، ويكتب ملفات `etc/hosts` و`etc/nsswitch.conf` و`etc/host.conf` و`etc/resolv.conf`.
4. ينزّل `agy.va39` من `wallentx/antigravity-cli-termux` إلى `$PREFIX/bin/agy.va39` (مع إمكانية التراجع عبر `.bak` والتحقق بـ `--version`؛ ويُشير رمز الخروج `132` إلى غياب LSE atomics).
5. يكتب **مُشغِّلًا نظيفًا من مرحلتين** في `~/.local/bin/agy` (مع رابط رمزي في `$PREFIX/bin/agy`) يقوم بإلغاء تعيين `LD_PRELOAD` و`LD_LIBRARY_PATH`، وإعادة تنفيذ `$PREFIX/bin/sh` لطرد مكتبة 32 بت `libtermux-exec.so` من الذاكرة، وضبط `GODEBUG=netdns=cgo` و`SSL_CERT_FILE`، ثم تنفيذ `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39`.
6. يضبط `AGY_CLI_DISABLE_AUTO_UPDATE=1` حتى لا يستبدل `agy` المُشغِّل ذا المرحلتين أبدًا.
7. قيد حالي: وكيل Xray-core المدمج غير متاح بعد على `armeabi-v7a` لأن XTLS لا ينشر ملفًا ثنائيًا لـ `android-arm32`.

---

## الترحيل من Termux الأصلي

في تطبيق Termux الأصلي الحالي:

</div>

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

<div dir="rtl">

ثم افتح Antigravity واختر **Import Backup / Port Termux (.tar.zst)**. تُعاد تهيئة المسارات الداخلية من `com.termux` إلى `com.agy.os` أثناء الاستعادة.

</div>
