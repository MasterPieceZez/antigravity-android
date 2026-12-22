<div dir="rtl">

# ויקי Antigravity לאנדרואיד (עברית)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | **עברית** | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

תיעוד טכני ומדריך משתמש מלא ומאומת מול קוד המקור עבור **כל תת-מערכת, הגדרה, נתיב, פורט, מפתח העדפות, מגבלה, קוד שגיאה ומקרה קצה** ב-**Antigravity לאנדרואיד** (`com.agy.os`, מקור נוכחי `v1.3.3-beta1` / `versionCode 144`, גרסה יציבה `v1.3.2` / `versionCode 143`).

![ממשק Antigravity Hub](../assets/he/01-hub.webp)

## פרקים

1. **[01 — ארכיטקטורה והתקנה](01-Architecture-and-Setup.md)**
   פריסת חבילה מלאה (`com.agy.os`), פורטים (`4400`, `4401`, `20808`, `20809`), API ואבטחה של `LocalBridgeServer`, ‏`start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`, הטלאת 3 שכבות של `com.termux`→`com.agy.os`, מחזור חיים מדויק מהפעלה קרה ועד שינה בחוסר פעילות, גרסאות APK, מצב רשמי מול `arm7` היברידי ניסיוני (`glibc 2.44` + `agy.va39` + בדיקת ELF של 132 בתים), הערה לגבי `x86_64`, והגירה מ-Termux.
2. **[02 — ממשק משתמש, מרכז בקרה וטרמינל](02-UI-Control-Center-and-Terminal.md)**
   כל כפתור, מתג, מחוון, סיכום, דיאלוג ומפתח העדפות לאורך כל **7 אקורדיוני מרכז הבקרה**, סרגל הפעולות המהירות, מכניקת גרירה/הצמדה/מעבר צורה של ה-Floating Pill, טרמינל מובנה מרובה לשוניות (12 מקשי עזר, זום גופן `16..56`), קיצורי מקלדת חומרה, `AntigravityJsBridge` (`agent_bridge.js`, בודק מיקרופון, צירוף מהגלריה, החלקה לפרויקטים, הגנת חידוש סטרים), מגבלות קבצים/magic bytes/תיבת Share Sheet, שינה בחוסר פעילות, wake locks, התראות, אריחי הגדרות מהירות, וסנכרון ערכת נושא.
3. **[03 — פרוקסי V2Ray ו-Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Xray-core מקומי (`20808`/`20809`, ללא `VpnService`), כל 4 פרוטוקולי ה-URI + שכבות תעבורה + פרמטרי REALITY/XHTTP/gRPC/WS, תהליך הורדה/ייבוא מאומת SHA2-256, השטחה אוטומטית של outbound שטוח עבור `v26.12.22+`, מגבלות פענוח מנויים (Base64/טקסט רגיל, `MAX_PROFILES=40`, תקרה של 2 MiB, מה לא נתמך), משתני סביבה של `ProxyRoutingScope` וכללי `ProxyController` של WebView, השהיה ו-failover, אריח פרוקסי בהגדרות מהירות, הערת `armeabi-v7a`, וכן כללי כתובת Remote/Custom Hub, Google Remote Control, צימוד QR ברשת מקומית (`ANTIGRAVITY_CDE=true`), אימות Basic Auth, SSL חתום-עצמית, ואזהרות cleartext.
4. **[04 — חשבונות, גיבוי ועדכונים](04-Accounts-Backup-and-Updates.md)**
   אחסון snapshots של חשבונות מרובים (5 קבצים סטנדרטיים + גילוי רקורסיבי), `ResilientCredentialCipher` (`AGYENC1`/`AGYENC2` ב-Keystore + מפתח גיבוי), טריגרים וצינון של failover מכסה (`30m`), לוגיקת reconcile, כל 3 מצבי `BackupMode` (`FULL`, `PACKAGES_ONLY`, `CONFIG_PROJECTS`), דגלי `zstd 1.5.7` ובדיקת TOCTOU SHA-256, החלפה אטומית ושחזור מקריסה, תיקון `chmod 0755`, הסבה מ-Termux (`libagy_patch.so` עם `--tar`/`--check-tar`), רשימות היתרים של `InAppUpdater` ותהליך `SHA256SUMS.txt`, עדיפות נכסים, ערוץ בטא, מטמון ETag, ועקיפת כשירות אזורית.
5. **[05 — שפות, אבטחה ואבחון](05-Languages-Security-and-Diagnostics.md)**
   כל 9 השפות (`en`, `fa`, `ar`, `he`/`values-iw`, `es`, `ru`, `tr`, `hi`, `zh-CN`), ספירות תאימות מחרוזות ו-JSON (`599`/`530`/`1018`), `persian_bidi.js` עם `unicode-range` של Vazirmatn ונעילת LTR, נעילת אפליקציה (`BIOMETRIC`/`PIN`/`PATTERN`, 4–8 ספרות, 1000 סבבי SHA-256, צינון 5 ניסיונות/30s, `FLAG_SECURE`), כל 14 הרשאות `AndroidManifest`, `network_security_config.xml`, סכמה מלאה של דיווח באגים מוצפן (`RSA-OAEP-256+A256GCM`, כל 12 ביטויי ה-regex לצנזור, מסנן רעשים, נוסחת טביעת אצבע, `v1.3.3-beta1` עם `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS`), מוזרויות/באגים ידועים בממשק, ופתרון תקלות שלב אחר שלב.

## קישורים קשורים
- [README ראשי](../../../README.md)
- [מדיניות פרטיות ודיווח באגים](../../PRIVACY.md)
- [מהדורות ב-GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [כל שפות הוויקי](../README.md)

</div>
