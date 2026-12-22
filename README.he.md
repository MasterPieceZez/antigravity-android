<div dir="rtl">

# Antigravity לאנדרואיד

[English](README.md) | [فارسی](README.fa.md) | [العربية](README.ar.md) | **עברית** | [Español](README.es.md) | [Русский](README.ru.md) | [Türkçe](README.tr.md) | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

אפליקציית אנדרואיד עצמאית ולא רשמית עבור **Google Antigravity (`agy`)**. היא אורזת את סביבת הלינוקס של Termux בתוך APK אחד (`com.agy.os`), מריצה את `agy --hub` מקומית ללא צורך ב-root או PRoot, ופותחת את ממשק האינטרנט של Antigravity ב-WebView במסך מלא.

> ללא שיוך או זיקה ל-Google LLC או לפרויקט Termux.
>
> **ויקי תיעוד מלא:** [עיון בוויקי (כל 9 השפות)](docs/wiki/README.md) · [ויקי בעברית](docs/wiki/he/README.md)

## תצוגה מקדימה

![תצוגה מקדימה של ממשק המשתמש של Antigravity לאנדרואיד](docs/preview.png)

## מה כלול

- **סביבת לינוקס עצמאית (`com.agy.os`):** כוללת את ה-bootstrap של Termux, שירות קדמי (foreground service) וטרמינל מרובה לשוניות בתוך APK אחד — מותקנת בצורה נקייה לצד Termux הרגיל.
- **WebView של Hub במסך מלא + Remote Hubs:** מריצה `agy --hub` מקומי (`localhost:4400`) או מתחברת ל-Hub מרוחק/מותאם אישית (LAN, Tailscale, מנהרת SSH, Google Remote Control) עם חלונות קופצים של OAuth ותוספים, HTTP Basic Auth, אישור תעודות SSL חתומות-עצמית, צימוד QR, קלט מיקרופון, והעלאות/הורדות מובנות (RFC 5987 + תיקון MIME לפי magic-byte).
- **פרוקסי V2Ray / Xray-core מובנה באפליקציה (ללא `VpnService`):** תומך ב-`VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6), `VMess`, `Trojan`, ו-`Shadowsocks` (כולל SIP002), קישורי מנוי בטקסט רגיל/Base64 (עד 40 פרופילים), סריקת QR, JSON גולמי של Xray, בדיקת השהיה ומיון לפי השרת המהיר ביותר, תאימות outbound שטוח עבור `Xray-core v26.12.22+`, מתגי ניתוב פרטניים (Hub, הורדות ועדכונים, WebView, טרמינל), ואריח Proxy בהגדרות מהירות (Quick Settings).
- **9 שפות + BiDi/RTL חכם:** תרגום מלא של ממשק אנדרואיד וממשק ה-Hub ב-**English (`en`), Persian (`fa`), Arabic (`ar`), Hebrew (`he`), Spanish (`es`), Russian (`ru`), Turkish (`tr`), Hindi (`hi`), ו-Simplified Chinese (`zh-CN`)**, גופן **Vazirmatn** מובנה לעבודה אופליין, ונעילת LTR קפדנית לבלוקי קוד, diffs, תצוגות JSON מקדימות וטרמינלים.
- **החלפה בין חשבונות מרובים ו-Failover:** צילומי הרשאות מוצפנים ב-Android Keystore עם מעבר אוטומטי בין חשבונות שמורים בעת מיצוי מכסה.
- **נעילת אפליקציה ופרטיות:** נעילה ביומטרית, קוד PIN מספרי או תבנית 3×3, השהיית נעילה אוטומטית ניתנת להגדרה, והגנת פרטיות באפליקציות אחרונות (`FLAG_SECURE`).
- **מרכז בקרה וכפתור צף (Floating Pill):** מרכז בקרה בתצורת אקורדיון המעוצב בהתאמה לצבעי ה-Hub, אריחי הגדרות מהירות (Quick Settings), מצב שינה ל-Hub בחוסר פעילות / auto-wakelock, התראות על סיום משימות סוכן, ותיבת Share Sheet (`~/inbox` או `Download/AntigravityInbox`).
- **טרמינל מובנה מרובה לשוניות:** פעולות הדבקה/ניקוי (Paste/Clear), מקשי עזר (`ESC`, `TAB`, `CTRL`/`ALT` נדבקים, חצים, סמלים), ושליטה בגודל הגופן.
- **גיבוי אופליין והגירה מ-Termux:** כולל `zstd 1.5.7` מובנה לגיבויים סלקטיביים או מלאים מסוג `.tar.zst`, בדיקות תקינות עם `zstd -t`, שחזור עם תיקון הרשאות `0755`, וייבוא התקנות Termux רגילות.
- **מעדכן מובנה באפליקציה:** קישורי שחרור נעולים ל-GitHub, אימות `SHA256SUMS.txt`, ערוץ בטא בהסכמה מראש (opt-in), ועדכוני `lite` קלי משקל השומרים על סביבת הלינוקס שלך.
- **דיווח באגים מוצפן בהסכמה מראש (Opt-In):** **כבוי לחלוטין כברירת מחדל**, בקשה חד-פעמית, תצוגה מקדימה מדויקת של ה-JSON עם מתגים, מיסוך עמוק של מידע רגיש, והצפנת `RSA-OAEP-256 + AES-256-GCM` (`https://bugs.plazix.xyz/v1/report`, ללא רישום IP, מחיקה אוטומטית לאחר 14 יום). ראו [`docs/PRIVACY.md`](docs/PRIVACY.md).
- **סמל מותאם אישית (Themed Icon) באנדרואיד 13+:** תמיכה בסמל הפעלה מונוכרומטי אדפטיבי.
- **תמיכת `arm7` היברידית ניסיונית:** קובץ APK מסוג `armeabi-v7a` לטלפונים חסכוניים בעלי **קרנל AArch64 של 64 סיביות ו-ROM אנדרואיד של 32 סיביות** (`zygote32` / `armv8l`), באמצעות `glibc 2.44` מבודד + `agy.va39`.

## התקנה

### התקנה נקייה
1. הורידו את קובץ ה-APK המתאים מדף [Releases](https://github.com/MasterPieceZez/antigravity-android/releases):
   - **טלפוני 64 סיביות רגילים:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (מומלץ)
   - **אמולטורים של x86_64 / מכשירי Chromebook:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **טלפונים ניסיוניים עם ROM של 32 סיביות + קרנל של 64 סיביות (למשל Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (ראו [ויקי ארכיטקטורה והתקנה](docs/wiki/he/01-Architecture-and-Setup.md))
   - **עדכון אפליקציה במקום (שומר על הסביבה שלך):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. פתחו את האפליקציה, העניקו הרשאות אופציונליות אם תתבקשו, והקישו על **Install Antigravity Automatically**.

### ייבוא מהתקנת Termux קיימת
באפליקציית Termux הקיימת שלכם, הריצו:

</div>

<div dir="ltr">

```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```

</div>

<div dir="rtl">

לאחר מכן פתחו את Antigravity ובחרו ב-**Import Backup / Port Termux (.tar.zst)**. נתיבי הארכיון ממופים מחדש אוטומטית אל `com.agy.os`.

## ויקי התיעוד

| נושא | תיאור |
|---|---|
| [דף הבית של הוויקי](docs/wiki/he/README.md) | סקירה כללית וניווט מהיר |
| [01 — ארכיטקטורה והתקנה](docs/wiki/he/01-Architecture-and-Setup.md) | רכיבים פנימיים, `com.agy.os`, התקנה נקייה, מצב `arm7` היברידי, הגירה מ-Termux |
| [02 — ממשק משתמש, מרכז בקרה וטרמינל](docs/wiki/he/02-UI-Control-Center-and-Terminal.md) | WebView, מרכז בקרה, Floating Pill, טרמינל, אריחים והתראות |
| [03 — פרוקסי V2Ray ו-Remote Hub](docs/wiki/he/03-V2Ray-Proxy-and-Remote-Hub.md) | פרוקסי Xray-core, מתגי ניתוב, מנויים, LAN/Tailscale/SSH Hubs |
| [04 — חשבונות, גיבוי ועדכונים](docs/wiki/he/04-Accounts-Backup-and-Updates.md) | Keystore לחשבונות מרובים, גיבוי/שחזור `.tar.zst`, `InAppUpdater` |
| [05 — שפות, אבטחה ואבחון](docs/wiki/he/05-Languages-Security-and-Diagnostics.md) | 9 שפות, RTL/BiDi, נעילת אפליקציה, דיווח באגים מוצפן, פתרון תקלות |

## הערות אבטחה
- הגשר המקומי בכתובת `127.0.0.1:4401` מאמת כותרות `Origin` ודורש אסימון אקראי ייחודי לכל התקנה בנתיב `~/.agy_bridge/bridge.token` (`0600`).
- `network_security_config.xml` אוכף HTTPS עבור דומיינים של Google Remote Control, OAuth ו-GitHub, תוך התרת HTTP עבור `localhost`/`127.0.0.1` ו-Hubs מסוג LAN/Tailscale/SSH שהוגדרו על ידי המשתמש (עם אזהרה בתוך האפליקציה עבור כתובות מרוחקות שאינן HTTPS). גישת `file://` ב-WebView מושבתת.
- דיווח באגים אופציונלי הוא **כבוי כברירת מחדל**, ניתן לתצוגה מקדימה לפני השליחה, ממוסך לעומק ומוצפן מקצה לקצה (`RSA-OAEP-256 + AES-256-GCM`). ראו [`docs/PRIVACY.md`](docs/PRIVACY.md).

## תמיכה ותרומות

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **רשת:** TON (The Open Network)
- **נכס:** Gram (`GRAM`)
- **כתובת ארנק:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## רישיון
- **GPL-3.0**, פוצל (forked) מתוך [termux/termux-app](https://github.com/termux/termux-app).
- נבנה בסיוע AI ונבדק על חומרה אמיתית (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36, ומכשיר הייחוס ההיברידי ל-`arm7` מסוג Samsung Galaxy A13 `SM-A137F`).

</div>
