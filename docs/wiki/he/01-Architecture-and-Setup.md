<div dir="rtl">

# 01 — ארכיטקטורה והתקנה (תיעוד מלא)

[← דף הבית של הוויקי](README.md) | [הבא: ממשק משתמש, מרכז בקרה וטרמינל →](02-UI-Control-Center-and-Terminal.md)

![ממשק Antigravity Hub](../assets/he/01-hub.webp)

## 1. זהות ליבה, יעדי SDK ותצורת בנייה

- **מזהה אפליקציה / `sharedUserId`:** `com.agy.os` (מותקנת בצורה נקייה לצד Termux הרגיל `com.termux`)
- **רמות SDK (`gradle.properties`):** `minSdkVersion=24` (אנדרואיד 7.0), **`targetSdkVersion=28`** (אנדרואיד 9 — נדרש כדי שקבצי הרצה בתוך האחסון הפרטי של האפליקציה ירוצו ישירות ללא הגבלות W^X של ה-`linker` באנדרואיד 10+), `compileSdkVersion=36`, `ndkVersion=29.0.14206865`
- **הגדרות Gradle:** `org.gradle.jvmargs=-Xmx3072M`, `parallel=true`, `caching=true`, `android.useAndroidX=true`, `markwonVersion=4.6.2`
- **סינוני ABI ופיצולים (`app/build.gradle`):** `arm64-v8a`, `x86_64`, `armeabi-v7a`, בנוסף `universalApk true` (הפיצולים מבוטלים כאשר `-PagyLiteUpdate=true`)
- **אריזה מקורית (native):** `jniLibs.useLegacyPackaging = true`, ‏`ndkBuild` בונה את `libtermux-bootstrap.so` (`termux-bootstrap-zip.S` מטמיע את `bootstrap-aarch64.zip`, `bootstrap-x86_64.zip` או `bootstrap-arm.zip`; גרסאות lite מייצרות stub בגודל בית 1)
- **כלי CLI מקוריים מובנים:**
  - `libzstd_cli.so` — `zstd 1.5.7` בקומפילציה צולבת (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`, `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — מקומפל מתוך `tools/agy_patch.c` (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **בניית Release:** `minifyEnabled true`, `shrinkResources true`, חתימת V1+V2+V3 (דרך `AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD`)

### ארכיוני Bootstrap ממקור חיצוני (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. נתיבים ופורטים מדויקים במכשיר

### פורטים מקומיים
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** ממשק ה-Web ושרת ה-API של `agy --hub --hub-port=4400`
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** גשר HTTP מקורי `LocalBridgeServer`
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** כניסת SOCKS5 של Xray-core (`auth: "noauth"`, `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** כניסת HTTP של Xray-core

### קבצים ותיקיות (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (הקובץ הבינארי הרשמי ב-`arm64-v8a`/`x86_64`; מפעיל דו-שלבי ב-`arm7` היברידי)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (הקובץ הבינארי האמיתי של `arm7` היברידי; מקושר בסימלינק דרך `$PREFIX/bin/agy → $HOME/.local/bin/agy`)
- `GLIBC_DIR`: `$PREFIX/glibc` (טוען `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, סמן `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- לוגים ומצב זמן ריצה בתוך `$BRIDGE_DIR`: `agy.log` (מוחלף ברוטציה ל-`agy.log.prev`), `install.log`, `hub.url` (`0600`), `hub.pid`, `bridge.token` (`0600`, 32 בתים אקראיים = 64 תווים הקסדצימליים), `pending_notify.json`, `pending_open_url`, `hub.lock/pid`
- סקריפטי גשר: `$BRIDGE_DIR/start_hub.sh`, `$BRIDGE_DIR/dpkg_wrap.sh`, `$BRIDGE_DIR/agy_patch` (סימלינק או עותק של `libagy_patch.so`, הרשאות `0755`), `$HOME/.local/bin/xdg-open` (`0755`)
- הוק APT/dpkg: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`, `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (המקור שמור ב-`$PREFIX/bin/dpkg.real`)
- תצורת ברירת מחדל של Hub (`$HOME/.gemini/config/config.json`, `0600`, נוצרת **רק** בהתקנה נקייה): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`, `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`, `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`, `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`, `enableTerminalSandbox=false`, `permissionGrantsV2Migrated=true`
- תיקיית חשבונות: `$BRIDGE_DIR/accounts/` (`0700`)
- תיקיית פרוקסי: `$HOME/.agy_proxy/` (`xray`, `config.json`, `xray.log`, `xray.pid`, `version`, `geoip.dat`, `geosite.dat`)
- סימלינק אחסון: `$HOME/storage/shared` → `/storage/emulated/0`
- תיבת שיתוף (Share inbox): `$HOME/inbox` (או `<Downloads>/AntigravityInbox` עם גישה ציבורית לתיקיית ההורדות)
- תיקיות התקנה זמניות תחת `$PREFIX/tmp/`: `agy_a64_probe_<pid>`, `agy_glibc_setup`, `agy_arm7_upd`, `agy_curl_wrap`, `agy_install.sh`, `agydpkg.XXXXXX`

---

## 3. משתני סביבה וסקריפטי גשר מובנים

### `buildTermuxEnv()`
- `PREFIX`, `HOME`, `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`, `TMPDIR="$PREFIX/tmp"`, `TERM="xterm-256color"`, `LANG="en_US.UTF-8"`, `AGY_ENABLE_HUB="1"`, `AGY_CLI_DISABLE_AUTO_UPDATE="1"`, `BROWSER="$HOME/.local/bin/xdg-open"`, `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (אם קיים)
- נוסף על ידי `startHubAndBridge()`: `ANTIGRAVITY_CDE="true"` (כאשר `expose_hub_lan` מופעל), `AGY_FORCE_RESTART="1"` (בהפעלה מחדש מאולצת), ובנוסף משתני פרוקסי של Xray כאשר ניתוב Hub מופעל.
- נוסף על ידי `start_hub.sh`: `RES_OPTIONS="attempts:2 timeout:2"`.
- נוסף על ידי תוכניות ההתקנה: `DEBIAN_FRONTEND=noninteractive`, `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (3 סקריפטים)
1. **`start_hub.sh`:** מוודא ש-`127.0.0.1 localhost` ו-`::1 localhost ip6-localhost` נמצאים ב-`$PREFIX/etc/hosts`; יוצר את `~/storage/shared`; הורג תהליך `bridge_server.py` ישן; תופס נעילת `mkdir` אטומית `$BRIDGE_DIR/hub.lock` (15 ניסיונות × `0.2s` = `3s`; נחשבת מיושנת אם ה-PID מת או קובץ PID ריק ישן יותר מ-`5s`); מתעלם מתהליכי זומבי (`Z` ב-`/proc/$p/stat`); מחליף ברוטציה את `agy.log` → `agy.log.prev`; מטפל ב-`AGY_FORCE_RESTART=1` (המתנת SIGTERM של `1s`, ולאחר מכן SIGKILL); מפעיל `agy --hub --hub-port=4400` דרך `stdbuf -oL -eL` + `setsid`/`nohup` וכותב את `hub.pid`.
2. **`xdg-open`:** מקבל רק כתובות `http://`/`https://`, כותב באופן אטומי ל-`$BRIDGE_DIR/pending_open_url` (מנוטר על ידי `FileObserver` ו-`pollForHubUrl` להעברת OAuth/דפדפן חיצוני), ומתעד `[xdg-open] <url>` ב-`agy.log`.
3. **`dpkg_wrap.sh`:** מחליף את `$PREFIX/bin/dpkg` (הבינארי האמיתי ב-`dpkg.real`). עבור קריאות שאינן `.deb` מעביר הלאה ישירות. עבור קובצי `.deb` או תיקיות המכילות `.deb`, פורס כל חבילה, מטליא את `DEBIAN/*` (`agy_patch --file`) ואת זרם ה-tar של מערכת הקבצים (`agy_patch --tar`) מ-`com.termux`→`com.agy.os`, מחשב מחדש את `DEBIAN/md5sums`, משנה הרשאות של סקריפטי תחזוקה ל-`0755`, אורז מחדש עם `dpkg-deb -Znone`, מריץ את `dpkg.real`, וקורא ל-`repair_wrapper_link` כדי ש-`apt upgrade dpkg` לא יוכל להסיר את המעטפת.

---

## 4. ממשק HTTP API של `LocalBridgeServer` (`127.0.0.1:4401`)

### בדיקות אבטחה ומסגור (Framing)
- **ניסיונות קשירה (Bind):** 3 ניסיונות (השהיה של `500ms × attempt`), backlog `16`, semaphore של `16` לקוחות במקביל, `soTimeout=5000ms`, כותרת מקסימלית `16 KB`, גוף בקשה מקסימלי `32 KB` (`413 payload_too_large`).
- **אימות `Host`:** חייב להיות `127.0.0.1`, `localhost`, `127.0.0.1:4401`, או `localhost:4401` (אחרת `403 forbidden_host`).
- **אימות `Origin` (כאשר קיים):** `http`/`https`, מארח `localhost`/`127.0.0.1`, פורט `4400` או `4401` (אחרת `403 forbidden_origin`).
- **`OPTIONS *`:** `204 No Content` CORS preflight (ללא צורך בטוקן, `Max-Age: 600`).
- **אימות בכל שאר השיטות:** בדיקת זמן-קבוע `MessageDigest.isEqual` על `X-Bridge-Token` מול `~/.agy_bridge/bridge.token` (אחרת `403 unauthorized`).
- **מסגור:** דוחה chunked transfer (`501 chunked_unsupported`), `Content-Length` שלילי/לא תקין (`400`), גופים קטועים (`400`), ושורות בקשה פגומות (`400`). התגובות כוללות `Cache-Control: no-store`, `Connection: close`.

### נקודות קצה (Endpoints)
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** מחזיר `409 restart_in_progress` אם כבר בתהליך הפעלה מחדש; אחרת מריץ `restartHub()`, משדר `com.agy.os.ACTION_HUB_URL_UPDATED` בהצלחה, ומחזיר `200` (`ok:true`) או `503` (`ok:false`).
- **`POST /notify`:** מנתח JSON (`title` ברירת מחדל `"Antigravity"` עד 120 תווים, `body` ברירת מחדל `"Agent task finished"` עד 500 תווים), מפרסם התראה מקורית, ומחזיר `200 {"ok":true}`.
- **ברירת מחדל (Fallback) → `404 {"ok":false,"error":"not_found"}`.**

---

## 5. מחזור חיים מדויק מהפעלה קרה ועד ריצה

1. **`AntigravityMainActivity.onCreate`:** `initPaths`, `BugReportManager.installCrashHandler`, `syncCustomHubOrigin`, קריאה אסינכרונית ל-`AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`, `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`, טעינת העדפות (`setup_dismissed`, `keep_screen_on`, פרטיות מסך אחרונים), הפעלה וקישור (bind) של `TermuxService`.
2. **`TermuxService`:** מפעיל את `AntigravityBackgroundController` → מרים את `LocalBridgeServer` (`4401`), `FileObserver` מבוסס inotify על `$BRIDGE_DIR` (`CLOSE_WRITE | MOVED_TO` עבור `pending_notify.json` ו-`pending_open_url`), ולולאת הניטור של ה-Hub.
3. **Bootstrap (`runBootstrapSequence`):** חוסם עם `agy_splash_lite_error` אם `AGY_LITE_UPDATE && !isBootstrapReady()`. מריץ את `TermuxInstaller.setupBootstrapIfNeeded()`, מסמן שה-bootstrap הושלם, וקורא ל-`provisionBridgeAssets()` (טוקן, תיקיות, סימלינק אחסון, `config.json` נקי, סקריפטים, `agy_patch`, מעטפת `dpkg`).
4. **מסך הגדרה:** מוצג רק אם חסרה גישה לכל הקבצים (All Files Access) או החרגה ממיטוב סוללה ו-`!setup_dismissed`.
5. **בדיקת CLI:** אם `isCustomHubMode` או `isAgyInstalled()`, קורא ל-`bootAntigravityHub()`; אחרת מציג מסך פתיחה (onboarding).
6. **אתחול Hub ודגימה (polling):** מפעיל/מחיל פרוקסי → אם במצב מקומי, מבצע reconcile לחשבונות ומריץ את `start_hub.sh` → `pollForHubUrl(20000L)` (דוגם כל `150ms`; מאריך דדליין ב-`+180s` אם מופיע URL של Google OAuth; מתאים ל-`HUB_URL_REGEX` + `isHubHttpReady()` עם HTTP `100..499`; אם HTTP מוכן ללא טוקן `#t=` במשך `>= 4s`, חוזר ל-`parseAnyHubUrlFromLog() ?: "http://localhost:4400/"`).
   - `restartHub()` משתמש ב-timeout של `35000ms`; תהליך התחברות מחדש משתמש ב-`12000ms`.
7. **WebView טוען את ה-URL** → מסך הפתיחה נעלם, ה-pill מתעדכן, ורצה בדיקת הפעלה מוגבלת ל-6 שעות עבור הודעות ועדכונים.
8. **Broadcast Intents:** `com.agy.os.ACTION_HUB_URL_UPDATED`, `com.agy.os.ACTION_SERVICE_STOPPED`, וקיצורי הדרך `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### הטלאת 3 שכבות של `com.termux` → `com.agy.os`
שתי המחרוזות הן **בדיוק 10 בתים של ASCII**, כך שהיסטים (offsets) לעולם לא זזים:
1. **זמן בנייה (`patchBootstrapZip`):** מטליא את כל הרשומות הלא-דחוסות בתוך `bootstrap-*.zip`.
2. **APT בזמן ריצה (`dpkg_wrap.sh` + `libagy_patch.so`):** מטליא אוטומטית מטא-דאטה של בקרת `.deb` וזרמי tar של מערכת הקבצים בכל התקנת `apt`/`dpkg`.
3. **זמן ריצה `arm7` היברידי (`patchGlibcPaths`):** מטליא קבצים רגילים שאינם סימלינק בתוך `$PREFIX/glibc`.

---

## 6. התקנה נקייה וגרסאות APK

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — טלפוני ARM 64 סיביות סטנדרטיים (משתמש ב-`https://antigravity.google/cli/install.sh` הרשמי של גוגל; דורש `>= 150 MB` מקום פנוי).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — אמולטורים/ChromeOS/x86_64. *הערה:* גוגל אינה מפרסמת `android_amd64.json` (רק `android_arm64` ו-`linux_amd64`), כך ש-`install.sh` מחזיר 404; השתמשו ב-**Remote / Custom Hub** כדי להתחבר ל-`agy --hub` מארח.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — מצב `arm7` היברידי ניסיוני (קרנל 64 סיביות / ROM של 32 סיביות בלבד; דורש `>= 600 MB` מקום פנוי).
- **`AntigravityStandalone-v<ver>-universal.apk`** — כל ה-ABI ארוזים יחד.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — עדכון במקום בגודל ~5 MB ללא bootstrap (שומר על סביבת הלינוקס שלכם ללא פגע).

במהלך ההתקנה, מעטפת `curl` ב-`$TMPDIR/agy_curl_wrap` מאלצת `--progress-meter` כדי שהאפליקציה תפענח `%` ומהירות העברה בזמן אמת (מוגבל ל-`150ms`, אזהרת תקיעה אחרי `25s`). רץ תחת `setsid` ופולט `__AGY_INSTALL_PID__=$$` כך שביטול (Cancel) הורג בצורה נקייה את כל קבוצת התהליכים.

---

## 7. מצב `arm7` היברידי ניסיוני (קרנל 64 סיביות / ROM של 32 סיביות)

מכשירים תקציביים רבים משנות 2019–2023 מגיעים עם **מעבד 64 סיביות + קרנל לינוקס AArch64 64 סיביות** ועם **ROM אנדרואיד 32 סיביות (`armeabi-v7a` / `armv8l`, ללא `/system/bin/linker64`)**.

### תאימות מכשירים
- **עובד על:** קרנל AArch64 64 סיביות + ROM 32 סיביות + **הוראות אטומיות ARMv8.1+ LSE**.
  - אומת חי עם **CLI `1.6.2` / שרת `2.42.0`** על **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, אנדרואיד 14, קרנל `4.19.191`)**.
  - דגמים אחרים שצפויים להיות תואמים: Samsung Galaxy A03/A04/A12/A13 (גרסאות ROM 32 סיביות), דגמי Helio G35/G80/G85 נבחרים, Unisoc, ודגמי Redmi/Realme/Moto E & G תקציביים.
- **לא עובד על:** מעבדי 32 סיביות אמיתיים (`armv7l`), מעבדי 64 סיביות עם קרנל 32 סיביות, או מעבדים ללא LSE atomics (`SIGILL` קוד יציאה `132`).

### צינור ההתקנה ההיברידי המדויק
1. **בדיקת קרנל ELF של 132 בתים (`isAarch64KernelCapable`):** כותב ELF סטטי של AArch64 המבצע `exit(42)` (`AARCH64_EXIT42_PROBE_HEX`) אל `$PREFIX/tmp/agy_a64_probe_<pid>`, מסיר `LD_PRELOAD`/`LD_LIBRARY_PATH`, מריץ, ודורש קוד יציאה **`42`**.
2. **בדיקת אחסון:** דורש **`>= 600 MB`** פנויים (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **`glibc 2.44` מבודד (`aarch64`):** מוריד את `glibc_2.44_aarch64.deb` מ-`packages-cf.termux.dev`, מאמת SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6`, פורס ל-`$PREFIX/glibc`, מסיר את `include`/`share/i18n`/`share/locale` לחיסכון במקום, מטליא `com.termux`→`com.agy.os` דרך `patchGlibcPaths()`, כותב `etc/hosts` (`127.0.0.1 localhost`, `::1 localhost ip6-localhost`), `etc/nsswitch.conf` (`hosts: files dns`), `etc/host.conf` (`order hosts,bind`), יוצר סימלינק ל-`etc/resolv.conf`, וכותב `.agy_patched_v244`.
4. **קובץ בינארי `agy.va39`:** מוריד את `antigravity-termux-standalone.tar.gz` מ-`wallentx/antigravity-cli-termux` (`releases/latest`), מחלץ את `agy.va39` אל `$PREFIX/bin/agy.va39` (מגבה בינארי קודם ל-`.bak`), ומתעד SHA-256 ב-`install.log`.
5. **מפעיל clean-exec דו-שלבי (`~/.local/bin/agy`, עם סימלינק ב-`$PREFIX/bin/agy`):**
   - שלב 1 בודק `_AGY_CLEAN != 1`, מבטל את `LD_PRELOAD` ו-`LD_LIBRARY_PATH`, ומריץ מחדש את `$PREFIX/bin/sh` כדי לסלק את `libtermux-exec.so` (32 סיביות) מהזיכרון.
   - שלב 2 מייצא `GODEBUG=netdns=cgo` ו-`SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"`, ואז מריץ exec על `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"`.
6. **אימות ו-rollback:** מריץ `agy --version`; קוד יציאה `132` מחזיר לאחור את `.bak` ומדווח על היעדר LSE atomics.
7. **הגנה מעדכון אוטומטי:** `AGY_CLI_DISABLE_AUTO_UPDATE=1` מונע מ-`agy` לדרוס את המפעיל המותאם אישית.
8. **מגבלה נוכחית:** `XTLS/Xray-core` אינו מפרסם zip של `android-arm32`, ולכן הפרוקסי המובנה אינו זמין ב-`armeabi-v7a`.

---

## 8. הגירה מ-Termux הרגיל

באפליקציית Termux הרגילה הקיימת שלכם:

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

פתחו את Antigravity ← מרכז בקרה ← **Offline Backup & Restore** ← **Restore Backup (.tar.zst)**. כל הנתיבים ממופים מחדש בבטחה מ-`com.termux` אל `com.agy.os`.

</div>
