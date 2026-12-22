<div dir="rtl">

# 01 — ארכיטקטורה והתקנה

[← דף הבית של הוויקי](README.md) | [הבא: ממשק משתמש, מרכז בקרה וטרמינל →](02-UI-Control-Center-and-Terminal.md)

## ארכיטקטורה ברמה גבוהה

Antigravity לאנדרואיד אורזת סביבת לינוקס מלאה תואמת Termux בתוך קובץ APK אחד עם מזהה אפליקציה ייעודי באנדרואיד (`com.agy.os`), כך שהיא מותקנת בצורה נקייה לצד Termux הרגיל (`com.termux`).

### רכיבי ליבה
- **`AntigravityMainActivity.kt`:** ה-Activity הראשית במסך מלא שמנהלת את ה-WebView של ה-Hub, מסך הפתיחה (splash), תהליך ההיכרות (onboarding), שכבת הטרמינל, הכפתור הצף (Floating Pill), שכבת נעילת האפליקציה ואירועי מחזור החיים.
- **`AntigravityEngine.kt`:** מנהל נתיבים (`FILES_DIR`, `PREFIX_DIR`, `HOME_DIR`, `BRIDGE_DIR`), מוכנות ה-bootstrap, התקנת CLI אוטומטית, הפעלה/הפעלה מחדש/דגימה (polling) של ה-Hub, אבחון, בדיקות מהדורות ב-GitHub והודעות ציבוריות.
- **`AntigravityHubViewModel.kt`:** עוקב אחר שלבי ממשק המשתמש (`Initializing`, `SetupPermissions`, `Onboarding`, `Booting`, `Running`, `Error`) והתאוששות מקריסות רינדור של WebView.
- **`LocalBridgeServer.kt`:** גשר HTTP מקומי קל משקל המאזין אך ורק לכתובת `127.0.0.1:4401` עבור פעולות סטטוס/התראות/שליטה מקומיות. מוגן באמצעות בדיקות `Origin` ואסימון ייחודי לכל התקנה (`~/.agy_bridge/bridge.token`, הרשאות `0600`).
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** חילוץ bootstrap מובנה של לינוקס, שירות קדמי (foreground service), נעילות ערות (wake locks) והפעלות טרמינל.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** משגר Hub סדרתי המשתמש בתיקיית נעילה (`~/.agy_bridge/hub.lock`), `stdbuf -oL -eL`, `setsid`/`nohup`, רוטציית יומנים (`agy.log` / `agy.log.prev`), תיקון hosts עבור `localhost`, והגדרת הקישור הסימבולי `~/storage/shared`.
- **`SplashWebViewController.kt`:** מסך טעינה מונפש הפועל אופליין ומוצג בזמן עלייה או התקנה.
- **`ShizukuHelper.kt` ו-`RunCommandService.java`:** אינטגרציות עזר אופציונליות שהועברו/הותאמו מ-Termux.

### נתיבי מפתח במכשיר
- שורש קבצי האפליקציה: `/data/data/com.agy.os/files`
- תחילית לינוקס (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- תיקיית בית של המשתמש (`$HOME`): `/data/data/com.agy.os/files/home`
- קובץ בינארי רשמי של CLI (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- קובץ בינארי וטוען של CLI היברידי (`arm7`): `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + משגר דו-שלבי בנתיב `~/.local/bin/agy`
- מצב ויומני גשר: `~/.agy_bridge/` (`agy.log`, `agy.log.prev`, `install.log`, `hub.url`, `hub.pid`, `bridge.token`)
- תיקיית פרוקסי מקומי: `~/.agy_proxy/` (`xray`, קובץ הגדרות, יומנים)
- תיבת שיתוף (Share inbox): `~/inbox` (חלופה: `Download/AntigravityInbox`)

### פורטים מקומיים
- **`127.0.0.1:4400` / `localhost:4400`:** ממשק האינטרנט ושרת ה-API של `agy --hub --hub-port=4400`.
- **`127.0.0.1:4401`:** הגשר המקומי `LocalBridgeServer`.
- **`127.0.0.1:10808` / `10809` (ברירת מחדל כשהפרוקסי מופעל):** כניסת SOCKS5 / HTTP מקומית של Xray-core.

### מדוע `targetSdkVersion=28`?
האפליקציה ממוקדת לאנדרואיד 9 (`targetSdkVersion=28`, `minSdkVersion=24`, `compileSdkVersion=36`) כך שקבצי הפעלה השמורים באחסון הפרטי של האפליקציה (`$PREFIX/bin`, `~/.local/bin`) ניתנים להרצה ישירה ללא מגבלות W^X של אנדרואיד 10+ החוסמות קבצים בינאריים מקומיים של Termux.

---

## גרסאות APK וארכיטקטורות (ABI) נתמכות

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — מומלץ לטלפוני ARM מודרניים של 64 סיביות.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — עבור אמולטורי אנדרואיד מסוג `x86_64`, ChromeOS ומכולות לינוקס.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — גרסה **ניסיונית היברידית `arm7`** למכשירים חסכוניים בעלי **מעבד 64 סיביות + קרנל AArch64 של 64 סיביות המריצים ROM אנדרואיד של 32 סיביות** (`zygote32` / `armv8l`).
- **`AntigravityStandalone-v<ver>-universal.apk`** — מאחדת את כל הארכיטקטורות ב-APK אחד (הורדה גדולה יותר).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — מעדכן קטן (~5 MB) להתקנה במקום ללא bootstrap מובנה של Termux; שומר על סביבת הלינוקס והקבצים המותקנים שלך.

---

## התקנה נקייה

1. הורידו את ה-APK המתאים מדף [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases).
2. התקינו ופתחו את Antigravity.
3. העניקו הרשאות אופציונליות אם תתבקשו (התראות, החרגה מאופטימיזציית סוללה, גישה לכל הקבצים — הורדות ושיתופים נסוגים אוטומטית גם ל-MediaStore / `~/inbox`).
4. הקישו על **Install Antigravity Automatically**.
   - ב-**`arm64-v8a` / `x86_64`**: מוריד ומריץ את הסקריפט הרשמי של Google בכתובת `https://antigravity.google/cli/install.sh` עם הצגת אחוז התקדמות ומהירות העברה בזמן אמת.
   - הערה: המעדכן האוטומטי של Google אינו מפרסם `android_amd64.json`, לכן באמולטורי `x86_64` ניתן להתחבר ל-`agy --hub` חיצוני/מארח דרך **Remote / Custom Hub**.
5. לאחר ההתקנה, האפליקציה מריצה את `start_hub.sh`, דוגמת את `http://127.0.0.1:4400/`, מנתחת את כתובת ה-`#t=<token>` מתוך `agy.log`, ופותחת את ממשק האינטרנט באופן אוטומטי.

---

## מצב `arm7` היברידי ניסיוני (קרנל 64 סיביות / ROM של 32 סיביות)

טלפונים חסכוניים רבים (למשל Samsung Galaxy A03/A04/A12/A13, דגמים נבחרים עם Helio G35/G80/G85, Unisoc, ודגמי Redmi/Realme/Moto E & G עם אנדרואיד 11–14) מגיעים עם **מעבד 64 סיביות וקרנל לינוקס של 64 סיביות**, אך מריצים **ROM אנדרואיד של 32 סיביות (`armeabi-v7a`, ללא `/system/bin/linker64`)**.

### טבלת תאימות
- **נתמך:** קרנל AArch64 של 64 סיביות + ROM של 32 סיביות (`armv8l`) + **פקודות אטומיות ARMv8.1+ LSE**.
  - אומת בריצה של `CLI 1.6.2 / Server 2.42.0` על מכשיר **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14)** אמיתי.
- **לא נתמך:** מעבדי 32 סיביות אמיתיים (`armv7l`), מעבדי 64 סיביות המריצים **קרנל של 32 סיביות**, או מעבדים החסרים פקודות LSE אטומיות (`SIGILL`).

### כיצד עובד המצב ההיברידי
1. לפני ההתקנה, `AntigravityEngine.isAarch64KernelCapable()` מריץ **בדיקת ELF סטטית של AArch64 בגודל 132 בתים מסוג `exit(42)`**. אם הבדיקה אינה מחזירה `42`, ההתקנה נעצרת בצורה מסודרת עם הסבר.
2. נדרשים **לפחות 600 MB של אחסון פנימי פנוי** במהלך ההתקנה.
3. מוריד **Termux `glibc 2.44` (`aarch64`)** רשמי מ-`packages-cf.termux.dev` (מאומת באמצעות SHA-256), מחלץ אל `$PREFIX/glibc`, מוחק קבצי `include`/`share/i18n`/`share/locale` מיותרים, מתקן את `com.termux` → `com.agy.os` במקום, וכותב את `etc/hosts`, `etc/nsswitch.conf`, `etc/host.conf` ו-`etc/resolv.conf`.
4. מוריד את `agy.va39` מתוך `wallentx/antigravity-cli-termux` אל `$PREFIX/bin/agy.va39` (עם חזרה לאחור `.bak` ואימות `--version`; קוד יציאה `132` מדווח על חוסר בפקודות LSE אטומיות).
5. כותב **משגר דו-שלבי (clean-exec)** בנתיב `~/.local/bin/agy` (עם קישור סימבולי ב-`$PREFIX/bin/agy`) שמבטל את `LD_PRELOAD` ו-`LD_LIBRARY_PATH`, מריץ מחדש את `$PREFIX/bin/sh` כדי לסלק את `libtermux-exec.so` של 32 סיביות מהזיכרון, מגדיר `GODEBUG=netdns=cgo` ו-`SSL_CERT_FILE`, ומריץ ב-exec את `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39`.
6. מגדיר `AGY_CLI_DISABLE_AUTO_UPDATE=1` כדי ש-`agy` לעולם לא ידרוס את המשגר הדו-שלבי.
7. מגבלה נוכחית: פרוקסי Xray-core המובנה אינו זמין עדיין ב-`armeabi-v7a` מאחר ש-XTLS אינו מפרסם קובץ בינארי עבור `android-arm32`.

---

## הגירה מ-Termux הרגיל

באפליקציית Termux הרגילה הקיימת שלכם:

</div>

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

<div dir="rtl">

לאחר מכן פתחו את Antigravity ובחרו ב-**Import Backup / Port Termux (.tar.zst)**. נתיבים פנימיים ממופים מחדש מ-`com.termux` אל `com.agy.os` במהלך השחזור.

</div>
