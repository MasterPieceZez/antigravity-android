<div dir="rtl">

# 04 — חשבונות, גיבוי ועדכונים (תיעוד מלא)

[← פרוקסי V2Ray ו-Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [דף הבית של הוויקי](README.md) | [הבא: שפות, אבטחה ואבחון →](05-Languages-Security-and-Diagnostics.md)

![חלונית גיבוי ועדכונים](../assets/he/05-backup-updates.webp)

## 1. החלפת חשבונות מרובים ו-Failover של מכסה (`AntigravityAccountManager.kt`, `AccountAddition.kt`)

### אחסון Snapshots וגילוי אישורים
- **שורש:** `~/.agy_bridge/accounts/` (הרשאות תיקייה `0700`, קבצים אטומיים `.tmp`→שינוי שם בהרשאות `0600`).
- **מזהה חשבון:** 12 הבתים הראשונים (24 תווים הקסדצימליים באותיות קטנות) של `SHA-256(lowercase(trimmed(email)))`.
- **5 קובצי אישורים סטנדרטיים:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **גילוי טוקנים נוספים:** סורק רקורסיבית את `~/.gemini` ו-`~/.config/antigravity` (`maxDepth=2`, גודל `16..65536` בתים), מדלג על `conversations/brain/skills/tmp/cache/logs/plugins/extensions` וקובצי תצורה, ומתאים ל-`"refresh_token"`, `"access_token"`, `"id_token"`, או `"id_token_email"`.
- **סדר פתרון אימייל:** טוקן ראשי → טוקן jetski → `oauth_creds.json` → `google_accounts.json` (`active`) → טוקנים נוספים → `credential-user-scope` → התאמת refresh-token מול snapshots שמורים → `GET https://www.googleapis.com/oauth2/v2/userinfo` (מחוץ ל-main thread, timeout של 3s, נשמר במטמון).
- **תהליך הוספת חשבון (`AccountAddition.kt`):** עוצר את ה-Hub → מגבה את החשבון הפעיל ומוחק קובצי טוקן פעילים → דוגם את `getActiveEmail()` כל `350ms` עד `180s` → לוכד את החשבון החדש; בכישלון/ביטול, rollback של `NonCancellable` משחזר את החשבון הקודם בצורה נקייה.
- **בטיחות:** `restoreSavedAccount()` מפענח את **כל** קובצי ה-snapshot לזיכרון לפני מחיקה/דריסה של כל קובץ חי. `removeAccount()` מסרב למחוק את החשבון הפעיל.

### `ResilientCredentialCipher` (Android Keystore + גיבוי)
- **ראשי (`AndroidKeystoreCredentialCipher`):** כינוי `agy_account_snapshot_v1`, AES-256-GCM (תג 128 סיביות), כותרת `AGYENC1\0 || ivLen || iv || ct`. מעביר קובצי טקסט רגיל ישנים שלא הוצפנו (legacy plaintext passthrough).
- **גיבוי (`ResilientCredentialCipher`):** אם הצפנה ראשית נכשלת, מאפס את כינוי ה-Keystore ומנסה שוב פעם אחת; בכישלון שני, מצפין באמצעות מפתח AES אקראי של 32 בתים השמור ב-`<noBackupFilesDir>/agy_account_fallback.key` (`0600`), כותרת `AGYENC2\0 || ivLen(12) || iv || ct`.
- **נעילה:** `synchronized(FALLBACK_KEY_LOCK)` בתהליך מגן על יצירת מפתח הגיבוי בין מופעי מנהל; `lock` לכל מופע מסדרת פעולות חשבון.

### Failover במיצוי מכסה
- **העדפה:** `auto_switch_quota_exhausted` (ברירת מחדל `true`).
- **צינון:** **`30 דקות`** (`DEFAULT_QUOTA_COOLDOWN_MS`); מרווח טריגר מינימלי **`15s`**.
- **זיהוי:** `agent_bridge.js` עוקב אחר תגובות `fetch`/`XHR` כושלות (הגבלת JS של `15s`) עבור `resource_exhausted`, `quota exhausted/exceeded`, `usage limit reached`, `rate limit exceeded`, `model quota`, `capacity exhausted`, או `429` + quota/rate/limit/too many requests.
- **בחירה:** מגדיר `cooldownUntil = now + 30m`, בוחר חשבון לא פעיל מחוץ לצינון ממוין לפי `quotaExhaustedAt` הישן ביותר ואז `lastUsedAt` החדש ביותר. מחזיר `null` (ללא החלפות אינסופיות) אם כל החשבונות בצינון.
- **Reconcile (`reconcileAccountsAfterUpdateOrRestore`):** מוחק קובצי scope/חשבונות יתומים אם לא קיימים טוקנים; אחרת מצפין מחדש את החשבון הפעיל ומנקה snapshots לא פעילים פגומים/ריקים.

---

## 2. גיבוי ושחזור אופליין (`BackupRestoreEngine.kt`, `tools/agy_patch.c`)

משתמש ב-**`zstd 1.5.7`** מקורי מובנה (`libzstd_cli.so`) + Termux GNU `tar`. עובד 100% אופליין.

### כל 3 ערכי `BackupMode`
- **`FULL` (`slug: "full"`):** אורז את `./usr` ו-`./home`. מייצא חשבונות רק אם `backup_include_accounts == true`.
- **`PACKAGES_ONLY` (`slug: "packages"`):** אורז את `./usr`, `./home/.local`, ו-`./home/.agents`. **לעולם** לא מייצא חשבונות.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** אורז את `./home` ללא `./home/.local`, `./home/.agents`, `./home/.agy_bridge`, ו-`**/node_modules`, `**/.venv`, `**/build`, `**/.gradle`. מייצא חשבונות אם נבחרה הסכמה.

**החרגות משותפות (כל המצבים):** `usr/var/cache/*`, `usr/tmp/*`, `home/.cargo`, `home/.cache`, `home/.npm`, `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`, `home/.agy_proxy/{config.json,xray.log,xray.pid}`, `home/storage`, וקובצי טוקן פעילים אלא אם `includeAccounts == true`.

### פקודות, אימות ובדיקות שטח
- **צינור גיבוי:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (מאפשר אזהרת יציאה `1` של `tar`). לאחריו אימות **`zstd -t <archive>`**.
- **בדיקות שטח פנוי:** גיבוי דורש `max(raw / 3, 128 MB)`; שחזור דורש `max(archive * 2, 128 MB)`.
- **בדיקת TOCTOU לפני שחזור:** מזרים `zstd -dc | libagy_patch.so --check-tar` תוך חישוב SHA-256; מחשב מחדש את הגיבוב בזמן החילוץ ומפסיק עם `SecurityException("Archive changed during restore (TOCTOU detected)")` במקרה של אי-התאמה.
- **שם קובץ ו-MediaStore:** ברירת מחדל `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (ללא קידומת `export_`). נשמר ב-`Download/` ציבורי → אנדרואיד 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`, משמיט `application/octet-stream` כדי ש-`.bin` לא יתווסף) → `Downloads/` חיצוני של האפליקציה. מניעת כפילויות מורכבת של `.tar.zst` (` (1)`, ` (2)`...).
- **תזכורות:** `BACKUP_REMINDER_INTERVAL_MS = 7 days` (צינון `24h`), ‏`auto_backup_before_reinstall` (ברירת מחדל `false`).

### שחזור אטומי, התאוששות מקריסה ותיקון `chmod`
1. עוצר תהליכים רצים של **Xray-core** ו-**Hub**.
2. מחלץ אל `<FILES_DIR>/restore-staging` דרך `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions`.
3. משבית ביטול בזמן `swapStagedDirs()` (`inAtomicSwap = true`): משנה שם של יעדים חיים ל-`.restore-bak`, מעביר את התיקיות שב-staging פנימה, ומוחק את `.restore-bak` (מבצע rollback אוטומטי בשגיאה).
4. **התאוששות מקריסה בהפעלה (`recoverInterruptedRestoreIfNeeded`):** מתקן או מנקה `*.restore-bak` ו-`restore-staging` קטועים באמצעות מחיקה בטוחה שאינה עוקבת אחר סימלינקים (`Os.lstat` + `Os.remove`).
5. **`fixPostRestorePermissions()`:** מריץ `chmod 0755` על `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, `~/.agy_proxy/xray`, ו-`$PREFIX/bin/*`. מפריס מחדש נכסי גשר, מייבא חשבונות/פרופילי פרוקסי ניידים (מוחק תיקייה זמנית ב-`finally`), מבצע reconcile לחשבונות, ומפעיל מחדש את `FileObserver`.

### הסבה מ-Termux ובטיחות `libagy_patch.so`

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

- **`--tar`:** משכתב `com.termux`→`com.agy.os` (שניהם 10 בתים) לאורך כותרות tar (`name`, `linkname`, ustar `prefix`, GNU `L` longname, מטא-דאטה PAX `x`) ותוכן לא-בינארי/לא-משתמש (מדלג על `home/<non-dot>*` ועל פורמטים דחוסים/בינאריים לפי סיומת ו-magic bytes).
- **`--check-tar`:** חוסם תווי בקרה, לוכסנים אחוריים, נתיבים מוחלטים, traversal של `..`, דריסות נתיב PAX `g` גלובליות, כתיבות דרך סימלינקים, hardlinks לא בטוחים, וסימלינקים מוחלטים מחוץ ל-`{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}`.

---

## 3. מעדכן מובנה (`InAppUpdater.kt`)

- **רשימת היתרים מחמירה ל-URL:** הכתובת הראשונית חייבת להיות `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` (ללא `..` או `\`). הפניות (מקסימום `5`) מתירות את `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`.
- **`SHA256SUMS.txt` חובה:** נשלף **לפני** הורדת ה-APK (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). מוזרם אל `<cacheDir>/updates/<name>.part` תוך עדכון SHA-256 חי; אי-התאמה מוחקת את `.part`, מתעדת דיווח באג לא-קטלני `"updater"`, וזורקת `SecurityException`.
- **עדיפות נכסים:** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` standalone → `universal` standalone.
- **מגבלת הפעלה ומטמון ETag:** בודק כל **`6 שעות`** באמצעות `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`). ערוץ בטא (`beta_update_channel`, ברירת מחדל `false`) פונה ל-`/releases?per_page=10`. מהדורות Hotfix עוקפות את `dismissed_update_tag`.
- **Intent התקנה:** `ACTION_VIEW` עם `FileProvider` (`${APPLICATION_ID}.fileprovider`).

---

## 4. עקיפה ניסיונית של כשירות אזורית

- מתג `region_eligibility_bypass` (ברירת מחדל `false`), נעול מאחורי דיאלוג הבהרה מפורש.
- משתמש ב-`replaceSameLengthInFile()` (חפיפת מקטע של `1 MB`) כדי להחליף `"ineligible"` ↔ `"inexigible"` בתוך `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, ו-`language_server*` (`> 4096 bytes`, לא סימלינק, עד עומק 5 תחת `.local`/`.antigravity`). כתיבת קובץ זמני אטומית תוך שמירת `st_mode`; מוחל מחדש אוטומטית אחרי התקנות CLI; הפיך בכיבוי.

</div>
