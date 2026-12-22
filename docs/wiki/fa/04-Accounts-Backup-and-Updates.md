<div dir="rtl">

# ۰۴ — حساب‌های کاربری، پشتیبان‌گیری و به‌روزرسانی (مرجع کامل)

[→ پروکسی V2Ray و هاب ریموت](03-V2Ray-Proxy-and-Remote-Hub.md) | [صفحه اصلی ویکی](README.md) | [بعدی: زبان‌ها، امنیت و عیب‌یابی ←](05-Languages-Security-and-Diagnostics.md)

![پنل پشتیبان‌گیری و به‌روزرسانی](../assets/fa/05-backup-updates.webp)

## ۱. جابه‌جایی چندحسابه و Failover سهمیه (`AntigravityAccountManager.kt`، `AccountAddition.kt`)

### ذخیره‌سازی Snapshot و کشف اعتبارنامه
- **ریشه:** `~/.agy_bridge/accounts/` (مجوز دایرکتوری `0700`، نوشتن اتمی فایل‌ها `.tmp`→تغییر نام با مجوز `0600`).
- **شناسه حساب:** ۱۲ بایت اول (۲۴ کاراکتر هگز کوچک) از `SHA-256(lowercase(trimmed(email)))`.
- **۵ فایل استاندارد اعتبارنامه:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **کشف توکن اضافی:** دایرکتوری‌های `~/.gemini` و `~/.config/antigravity` را به‌صورت بازگشتی اسکن می‌کند (`maxDepth=2`، اندازه `16..65536` بایت)، پوشه‌های `conversations/brain/skills/tmp/cache/logs/plugins/extensions` و فایل‌های پیکربندی را رد می‌کند و رشته‌های `"refresh_token"`، `"access_token"`، `"id_token"` یا `"id_token_email"` را تطبیق می‌دهد.
- **ترتیب تشخیص ایمیل:** توکن اصلی ← توکن jetski ← `oauth_creds.json` ← `google_accounts.json` (`active`) ← توکن‌های اضافی ← `credential-user-scope` ← تطبیق refresh-token با snapshotهای ذخیره‌شده ← `GET https://www.googleapis.com/oauth2/v2/userinfo` (خارج از ترد اصلی، تایم‌اوت ۳ ثانیه، کش‌شده).
- **روند افزودن حساب (`AccountAddition.kt`):** هاب را متوقف می‌کند ← از حساب فعال پشتیبان می‌گیرد و فایل‌های توکن فعال را پاک می‌کند ← هر `350ms` تا سقف `180s` مقدار `getActiveEmail()` را بررسی می‌کند ← حساب جدید را ذخیره می‌کند؛ در صورت شکست یا لغو، عملیات rollback تحت `NonCancellable` حساب قبلی را به‌تمیزی بازیابی می‌کند.
- **ایمنی:** `restoreSavedAccount()` قبل از حذف یا بازنویسی هر فایل زنده، **تمام** فایل‌های snapshot را در حافظه رمزگشایی می‌کند. متد `removeAccount()` اجازه حذف حساب فعال را نمی‌دهد.

### `ResilientCredentialCipher` (Android Keystore + کلید پشتیبان)
- **اصلی (`AndroidKeystoreCredentialCipher`):** نام مستعار `agy_account_snapshot_v1`، الگوریتم AES-256-GCM (تگ ۱۲۸ بیتی)، هدر `AGYENC1\0 || ivLen || iv || ct`. برای فایل‌های قدیمی رمزنگاری‌نشده، عبور متن ساده (legacy plaintext passthrough) دارد.
- **پشتیبان (`ResilientCredentialCipher`):** اگر رمزنگاری اصلی شکست بخورد، نام مستعار Keystore را بازنشانی کرده و یک بار دیگر تلاش می‌کند؛ در صورت شکست دوم، با یک کلید تصادفی ۳۲ بایتی AES که در `<noBackupFilesDir>/agy_account_fallback.key` (`0600`) ذخیره شده است رمزنگاری می‌کند، با هدر `AGYENC2\0 || ivLen(12) || iv || ct`.
- **قفل‌گذاری:** دستور `synchronized(FALLBACK_KEY_LOCK)` درون پردازش، ساخت کلید پشتیبان را بین نمونه‌های مختلف manager محافظت می‌کند؛ قفل اختصاصی هر نمونه (`lock`) عملیات حساب‌ها را سریالی می‌کند.

### Failover اتمام سهمیه
- **کلید ترجیحات:** `auto_switch_quota_exhausted` (پیش‌فرض `true`).
- **دوره استراحت (Cooldown):** **`30 min`** (`DEFAULT_QUOTA_COOLDOWN_MS`)؛ حداقل فاصله بین دو تریگر **`15s`**.
- **تشخیص:** `agent_bridge.js` پاسخ‌های ناموفق `fetch`/`XHR` را (با وقفه JS برابر `15s`) برای عبارات `resource_exhausted`، `quota exhausted/exceeded`، `usage limit reached`، `rate limit exceeded`، `model quota`، `capacity exhausted` یا کد `429` به همراه quota/rate/limit/too many requests بررسی می‌کند.
- **انتخاب:** مقدار `cooldownUntil = now + 30m` را تنظیم می‌کند، حساب غیرفعال خارج از دوره استراحت را بر اساس قدیمی‌ترین `quotaExhaustedAt` و سپس جدیدترین `lastUsedAt` انتخاب می‌کند. اگر تمام حساب‌ها در دوره استراحت باشند، `null` برمی‌گرداند (بدون جابه‌جایی مداوم).
- **آشتی‌دهی (`reconcileAccountsAfterUpdateOrRestore`):** اگر هیچ توکنی وجود نداشته باشد، فایل‌های scope/account یتیم را حذف می‌کند؛ در غیر این صورت حساب فعال را دوباره رمزنگاری کرده و snapshotهای غیرفعال خراب یا خالی را هرس می‌کند.

---

## ۲. پشتیبان‌گیری و بازیابی آفلاین (`BackupRestoreEngine.kt`، `tools/agy_patch.c`)

از ابزار بومی تعبیه‌شده **`zstd 1.5.7`** (`libzstd_cli.so`) + دستور GNU `tar` مربوط به Termux استفاده می‌کند. ۱۰۰٪ آفلاین کار می‌کند.

### تمام ۳ مقدار `BackupMode`
- **`FULL` (`slug: "full"`):** دایرکتوری‌های `./usr` و `./home` را آرشیو می‌کند. حساب‌ها فقط وقتی `backup_include_accounts == true` باشد صادر می‌شوند.
- **`PACKAGES_ONLY` (`slug: "packages"`):** دایرکتوری‌های `./usr`، `./home/.local` و `./home/.agents` را آرشیو می‌کند. حساب‌ها **هرگز** صادر نمی‌شوند.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** دایرکتوری `./home` را به استثنای `./home/.local`، `./home/.agents`، `./home/.agy_bridge` و مسیرهای `**/node_modules`، `**/.venv`، `**/build`، `**/.gradle` آرشیو می‌کند. در صورت فعال بودن گزینه، حساب‌ها را نیز صادر می‌کند.

**موارد مستثنی مشترک (در همه حالت‌ها):** `usr/var/cache/*`، `usr/tmp/*`، `home/.cargo`، `home/.cache`، `home/.npm`، `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`، `home/.agy_proxy/{config.json,xray.log,xray.pid}`، `home/storage` و فایل‌های توکن فعال (مگر اینکه `includeAccounts == true` باشد).

### دستورات، تایید صحت و بررسی فضای آزاد
- **خط لوله پشتیبان‌گیری:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (کد هشدار `1` از `tar` مجاز است). پس از آن با **`zstd -t <archive>`** راستی‌آزمایی می‌شود.
- **بررسی فضای آزاد:** پشتیبان‌گیری به `max(raw / 3, 128 MB)` نیاز دارد؛ بازیابی به `max(archive * 2, 128 MB)`.
- **بررسی TOCTOU قبل از بازیابی:** جریان `zstd -dc | libagy_patch.so --check-tar` را حین محاسبه SHA-256 عبور می‌دهد؛ در حین استخراج دوباره هش می‌گیرد و در صورت عدم تطابق با `SecurityException("Archive changed during restore (TOCTOU detected)")` عملیات را متوقف می‌کند.
- **نام فایل و MediaStore:** نام پیش‌فرض `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (بدون پیشوند `export_`). در مسیر عمومی `Download/` ← `MediaStore.Downloads` اندروید 10+ (`IS_PENDING=1→0`، مقدار `application/octet-stream` را حذف می‌کند تا پسوند `.bin` اضافه نشود) ← پوشه `Downloads/` خارجی اپلیکیشن ذخیره می‌شود. جلوگیری از نام تکراری مرکب `.tar.zst` (` (1)`، ` (2)`...).
- **یادآورها:** `BACKUP_REMINDER_INTERVAL_MS = 7 days` (وقفه `24h`)، `auto_backup_before_reinstall` (پیش‌فرض `false`).

### بازیابی اتمی، بازیابی از کرش و ترمیم `chmod`
1. پردازش‌های در حال اجرای **Xray-core** و **Hub** را متوقف می‌کند.
2. محتوا را در `<FILES_DIR>/restore-staging` از طریق `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions` استخراج می‌کند.
3. در طول `swapStagedDirs()` لغو را غیرفعال می‌کند (`inAtomicSwap = true`): اهداف زنده را به `.restore-bak` تغییر نام می‌دهد، دایرکتوری‌های آماده را منتقل می‌کند و `.restore-bak` را حذف می‌کند (در صورت خطا به‌صورت خودکار rollback می‌شود).
4. **بازیابی کرش در شروع (`recoverInterruptedRestoreIfNeeded`):** پوشه‌های ناتمام `*.restore-bak` و `restore-staging` را با حذف ایمن بدون دنبال کردن لینک نمادین (`Os.lstat` + `Os.remove`) ترمیم یا پاک‌سازی می‌کند.
5. **`fixPostRestorePermissions()`:** مجوز `chmod 0755` را روی `~/.local/bin/agy`، `$PREFIX/bin/agy.va39`، `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`، `~/.agy_proxy/xray` و `$PREFIX/bin/*` اعمال می‌کند. دارایی‌های پل را دوباره تامین می‌کند، حساب‌ها و پروفایل‌های پروکسی قابل حمل را وارد می‌کند (دایرکتوری موقت در بلوک `finally` حذف می‌شود)، حساب‌ها را آشتی‌دهی کرده و `FileObserver` را دوباره راه‌اندازی می‌کند.

### انتقال از Termux و امنیت `libagy_patch.so`

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

- **`--tar`:** رشته `com.termux` را به `com.agy.os` (هر دو ۱۰ بایت) در هدرهای tar (`name`، `linkname`، ustar `prefix`، GNU `L` longname، فراداده PAX `x`) و محتواهای غیرباینری/غیرکاربری بازنویسی می‌کند (مسیرهای `home/<non-dot>*` و فرمت‌های فشرده/باینری را بر اساس پسوند و بایت‌های جادویی رد می‌کند).
- **`--check-tar`:** کاراکترهای کنترلی، بک‌اسلش‌ها، مسیرهای مطلق، پیمایش `..`، بازنویسی مسیر سراسری PAX `g`، نوشتن از طریق لینک‌های نمادین، هاردلینک‌های ناامن و لینک‌های نمادین مطلق خارج از `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}` را مسدود می‌کند.

---

## ۳. به‌روزرسانی درون‌برنامه‌ای (`InAppUpdater.kt`)

- **لیست مجاز سخت‌گیرانه URL:** آدرس اولیه باید `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` باشد (بدون `..` یا `\`). ریدایرکت‌ها (حداکثر `5`) دامنه‌های `objects.githubusercontent.com`، `release-assets.githubusercontent.com` و `github-releases.githubusercontent.com` را مجاز می‌کنند.
- **فایل اجباری `SHA256SUMS.txt`:** **قبل از** دانلود APK دریافت می‌شود (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). فایل را به شکل جریانی در `<cacheDir>/updates/<name>.part` ذخیره کرده و SHA-256 را زنده محاسبه می‌کند؛ در صورت عدم تطابق، فایل `.part` را پاک می‌کند، یک گزارش باگ غیرمرگبار با دسته `"updater"` ثبت کرده و `SecurityException` پرتاب می‌کند.
- **اولویت فایل‌های انتشار (Asset):** `universal`+`lite` ← `<primaryAbi>`+`lite` ← `<primaryAbi>` standalone ← `universal` standalone.
- **محدودیت نرخ بررسی و کش ETag:** هر **`6 hours`** با استفاده از `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`) بررسی می‌شود. کانال بتا (`beta_update_channel`، پیش‌فرض `false`) مسیر `/releases?per_page=10` را استعلام می‌کند. انتشارهای hotfix مقدار `dismissed_update_tag` را دور می‌زنند.
- **اینتنت نصب:** `ACTION_VIEW` با `FileProvider` (`${APPLICATION_ID}.fileprovider`).

---

## ۴. دور زدن تجربی محدودیت صلاحیت منطقه

- کلید `region_eligibility_bypass` (پیش‌فرض `false`)، پشت یک دیالوگ صریح سلب مسئولیت قرار دارد.
- از `replaceSameLengthInFile()` (با همپوشانی تکه `1 MB`) برای جایگزینی `"ineligible"` ↔ `"inexigible"` روی `~/.local/bin/agy`، `$PREFIX/bin/agy.va39` و فایل‌های `language_server*` (`> 4096 bytes`، غیر لینک نمادین، تا عمق ۵ زیر `.local`/`.antigravity`) استفاده می‌کند. نوشتن فایل موقت اتمی با حفظ `st_mode`؛ به‌صورت خودکار پس از نصب‌های CLI دوباره اعمال می‌شود؛ در صورت خاموش کردن قابل بازگشت است.

</div>
