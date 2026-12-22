<div dir="rtl">

# 04 — الحسابات والنسخ الاحتياطي والتحديثات (المرجع الكامل)

[→ وكيل V2Ray ومركز Hub البعيد](03-V2Ray-Proxy-and-Remote-Hub.md) | [الرئيسية](README.md) | [التالي: اللغات والأمان والتشخيص ←](05-Languages-Security-and-Diagnostics.md)

![لوحة النسخ الاحتياطي والتحديثات](../assets/ar/05-backup-updates.webp)

## 1. التبديل بين الحسابات وتجاوز فشل الحصة (`AntigravityAccountManager.kt`، `AccountAddition.kt`)

### تخزين اللقطات واكتشاف بيانات الاعتماد
- **المجلد الجذري:** `~/.agy_bridge/accounts/` (صلاحية المجلد `0700`، الملفات تُكتب ذرياً عبر `.tmp` ثم إعادة التسمية بصلاحية `0600`).
- **معرّف الحساب:** أول 12 بايت (24 محرفاً ست عشرياً بأحرف صغيرة) من `SHA-256(lowercase(trimmed(email)))`.
- **ملفات بيانات الاعتماد القياسية الـ 5:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **اكتشاف الرموز الإضافية:** يفحص تكرارياً `~/.gemini` و`~/.config/antigravity` (`maxDepth=2`، الحجم `16..65536` بايت)، متجاهلاً `conversations/brain/skills/tmp/cache/logs/plugins/extensions` وملفات الإعداد، باحثاً عن `"refresh_token"` أو `"access_token"` أو `"id_token"` أو `"id_token_email"`.
- **ترتيب حسم البريد الإلكتروني:** الرمز الأساسي ← رمز jetski ← `oauth_creds.json` ← `google_accounts.json` (`active`) ← الرموز الإضافية ← `credential-user-scope` ← مطابقة refresh-token مقابل اللقطات المحفوظة ← `GET https://www.googleapis.com/oauth2/v2/userinfo` (خارج الخيط الرئيسي، مهلة 3s، مخزّن مؤقتاً).
- **مسار إضافة حساب (`AccountAddition.kt`):** يوقف Hub ← ينسخ الحساب النشط احتياطياً ويحذف ملفات الرموز النشطة ← يستطلع `getActiveEmail()` كل `350ms` حتى `180s` ← يلتقط الحساب الجديد؛ وعند الفشل/الإلغاء يسترجع تراجع `NonCancellable` الحساب السابق بنظافة.
- **الأمان:** تفك `restoreSavedAccount()` تشفير **جميع** ملفات اللقطة إلى الذاكرة قبل حذف أو استبدال أي ملف حي. وترفض `removeAccount()` حذف الحساب النشط.

### `ResilientCredentialCipher` (Android Keystore + مفتاح احتياطي)
- **الأساسي (`AndroidKeystoreCredentialCipher`):** الاسم المستعار `agy_account_snapshot_v1`، خوارزمية AES-256-GCM (وسم 128 بت)، الترويسة `AGYENC1\0 || ivLen || iv || ct`. تمرير مباشر للملفات النصية القديمة غير المشفرة.
- **الاحتياطي (`ResilientCredentialCipher`):** إذا فشل التشفير الأساسي، يعيد ضبط الاسم المستعار في Keystore ويحاول مرة واحدة؛ وعند الفشل الثاني يشفّر بمفتاح AES عشوائي بحجم 32 بايت محفوظ في `<noBackupFilesDir>/agy_account_fallback.key` (`0600`)، بالترويسة `AGYENC2\0 || ivLen(12) || iv || ct`.
- **الأقفال:** يحمي `synchronized(FALLBACK_KEY_LOCK)` داخل العملية إنشاء المفتاح الاحتياطي عبر نسخ المدير؛ ويُسلسل `lock` الخاص بكل نسخة عمليات الحساب.

### التجاوز التلقائي عند نفاد الحصة
- **التفضيل:** `auto_switch_quota_exhausted` (الافتراضي `true`).
- **فترة التهدئة:** **`30 min`** (`DEFAULT_QUOTA_COOLDOWN_MS`)؛ أقل فاصل بين محفزين **`15s`**.
- **الاكتشاف:** يراقب `agent_bridge.js` استجابات `fetch`/`XHR` الفاشلة (تقييد JS لمدة `15s`) بحثاً عن `resource_exhausted` أو `quota exhausted/exceeded` أو `usage limit reached` أو `rate limit exceeded` أو `model quota` أو `capacity exhausted` أو `429` مع quota/rate/limit/too many requests.
- **الاختيار:** يضبط `cooldownUntil = now + 30m`، ويختار حساباً غير نشط خارج التهدئة مرتباً حسب أقدم `quotaExhaustedAt` ثم أحدث `lastUsedAt`. يُعيد `null` (دون تخبّط) إن كانت جميع الحسابات في التهدئة.
- **التسوية (`reconcileAccountsAfterUpdateOrRestore`):** يحذف ملفات النطاق/الحساب اليتيمة إن لم توجد رموز؛ وإلا يعيد تشفير الحساب النشط ويُقلّم اللقطات التالفة/الفارغة غير النشطة.

---

## 2. النسخ الاحتياطي والاستعادة دون إنترنت (`BackupRestoreEngine.kt`، `tools/agy_patch.c`)

يستخدم الأداة الأصلية المدمجة **`zstd 1.5.7`** (`libzstd_cli.so`) + أداة GNU `tar` من Termux. يعمل دون إنترنت بنسبة 100%.

### جميع أوضاع `BackupMode` الثلاثة
- **`FULL` (`slug: "full"`):** يؤرشف `./usr` و`./home`. يصدّر الحسابات فقط إذا كان `backup_include_accounts == true`.
- **`PACKAGES_ONLY` (`slug: "packages"`):** يؤرشف `./usr` و`./home/.local` و`./home/.agents`. **لا** يصدّر الحسابات أبداً.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** يؤرشف `./home` باستثناء `./home/.local` و`./home/.agents` و`./home/.agy_bridge` و`**/node_modules` و`**/.venv` و`**/build` و`**/.gradle`. يصدّر الحسابات عند التفعيل الاختياري.

**الاستثناءات المشتركة (في جميع الأوضاع):** `usr/var/cache/*`، `usr/tmp/*`، `home/.cargo`، `home/.cache`، `home/.npm`، `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`، `home/.agy_proxy/{config.json,xray.log,xray.pid}`، `home/storage`، وملفات الرموز النشطة إلا عند `includeAccounts == true`.

### الأوامر والتحقق وفحص المساحة
- **مسار النسخ الاحتياطي:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (يسمح بتحذير `tar` برمز الخروج `1`). يتبعه التحقق عبر **`zstd -t <archive>`**.
- **فحوصات المساحة الحرة:** النسخ الاحتياطي يشترط `max(raw / 3, 128 MB)`؛ الاستعادة تشترط `max(archive * 2, 128 MB)`.
- **فحص TOCTOU قبل الاستعادة:** يبث `zstd -dc | libagy_patch.so --check-tar` أثناء حساب SHA-256؛ يعيد حساب التجزئة أثناء الاستخراج ويلغي بـ `SecurityException("Archive changed during restore (TOCTOU detected)")` عند عدم التطابق.
- **اسم الملف وMediaStore:** الافتراضي `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (بدون بادئة `export_`). يُحفظ في `Download/` العام ← `MediaStore.Downloads` في Android 10+ (`IS_PENDING=1→0`، يحذف `application/octet-stream` حتى لا تُلحَق `.bin`) ← `Downloads/` الخاص بالتطبيق. يزيل تكرار الامتداد المركّب `.tar.zst` (` (1)`، ` (2)`...).
- **التذكيرات:** `BACKUP_REMINDER_INTERVAL_MS = 7 days` (تهدئة `24h`)، و`auto_backup_before_reinstall` (الافتراضي `false`).

### الاستعادة الذرية والاسترداد بعد الانهيار وإصلاح `chmod`
1. يوقف عمليات **Xray-core** و**Hub** الجارية.
2. يستخرج إلى `<FILES_DIR>/restore-staging` عبر `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions`.
3. يعطّل الإلغاء أثناء `swapStagedDirs()` (`inAtomicSwap = true`): يعيد تسمية الأهداف الحية إلى `.restore-bak`، ينقل المجلدات المؤقتة مكانها، يحذف `.restore-bak` (يتراجع تلقائياً عند حدوث خطأ).
4. **الاسترداد بعد الانهيار عند الإقلاع (`recoverInterruptedRestoreIfNeeded`):** يصلح أو ينظف `*.restore-bak` و`restore-staging` المتبقية بحذف آمن لا يتتبع الروابط الرمزية (`Os.lstat` + `Os.remove`).
5. **`fixPostRestorePermissions()`:** يطبق `chmod 0755` على `~/.local/bin/agy`، و`$PREFIX/bin/agy.va39`، و`$PREFIX/glibc/lib/ld-linux-aarch64.so.1`، و`~/.agy_proxy/xray`، و`$PREFIX/bin/*`. يعيد تجهيز أصول الجسر، يستورد الحسابات وملفات الوكيل المحمولة (يحذف المجلد المؤقت داخل `finally`)، يسوّي الحسابات، ويعيد تشغيل `FileObserver`.

### النقل من Termux وأمان `libagy_patch.so`

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

- **`--tar`:** يعيد كتابة `com.termux`←`com.agy.os` (كلاهما 10 بايت) عبر ترويسات tar (`name`، `linkname`، بادئة ustar `prefix`، اسم GNU الطويل `L`، البيانات الوصفية PAX `x`) والحمولات غير الثنائية/غير الخاصة بالمستخدم (يتجاهل `home/<non-dot>*` والصيغ المضغوطة/الثنائية حسب الامتداد والبايتات السحرية).
- **`--check-tar`:** يحجب محارف التحكم، الشرطات المائلة العكسية، المسارات المطلقة، اجتياز `..`، تجاوزات المسار في ترويسات PAX العامة `g`، الكتابة عبر الروابط الرمزية، الروابط الصلبة غير الآمنة، والروابط الرمزية المطلقة خارج `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}`.

---

## 3. المحدّث داخل التطبيق (`InAppUpdater.kt`)

- **قائمة سماح صارمة للروابط:** يجب أن يبدأ الرابط الأولي بـ `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` (بدون `..` أو `\`). تسمح عمليات إعادة التوجيه (بحد أقصى `5`) بنطاقات `objects.githubusercontent.com` و`release-assets.githubusercontent.com` و`github-releases.githubusercontent.com`.
- **ملف `SHA256SUMS.txt` إلزامي:** يُجلب **قبل** تنزيل APK (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). يُبث التنزيل إلى `<cacheDir>/updates/<name>.part` مع تحديث SHA-256 حياً؛ عند عدم التطابق يُحذف `.part`، ويُسجّل تقرير خطأ غير قاتل بفئة `"updater"`، ويُطلق `SecurityException`.
- **أولوية الأصول:** `universal`+`lite` ← `<primaryAbi>`+`lite` ← `<primaryAbi>` مستقل ← `universal` مستقل.
- **تقييد الإطلاق والتخزين المؤقت بـ ETag:** يفحص كل **`6 hours`** باستخدام `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`). تستعلم القناة التجريبية (`beta_update_channel`، الافتراضي `false`) المسار `/releases?per_page=10`. تتجاوز الإصدارات العاجلة (hotfix) القيمة `dismissed_update_tag`.
- **قصد التثبيت (Intent):** `ACTION_VIEW` عبر `FileProvider` (`${APPLICATION_ID}.fileprovider`).

---

## 4. التجاوز التجريبي لأهلية المنطقة

- مفتاح التبديل `region_eligibility_bypass` (الافتراضي `false`)، محمي خلف حوار إخلاء مسؤولية صريح.
- يستخدم `replaceSameLengthInFile()` (بتداخل مقطع `1 MB`) لاستبدال `"ineligible"` ↔ `"inexigible"` في `~/.local/bin/agy` و`$PREFIX/bin/agy.va39` و`language_server*` (`> 4096 bytes`، غير رمزي، حتى عمق 5 تحت `.local`/`.antigravity`). كتابة ذرية عبر ملف مؤقت تحافظ على `st_mode`؛ يُعاد تطبيقه تلقائياً بعد تثبيتات CLI؛ وقابل للعكس عند إيقاف المفتاح.

</div>
