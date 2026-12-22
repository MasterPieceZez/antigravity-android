<div dir="rtl">

# ויקי Antigravity לאנדרואיד (עברית)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | **עברית** | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

ברוכים הבאים לוויקי התיעוד המלא של **Antigravity לאנדרואיד** (`com.agy.os`), אפליקציית אנדרואיד עצמאית ולא רשמית המריצה את **Google Antigravity (`agy`)** באופן מקורי (natively) על אנדרואיד ללא צורך ב-root או PRoot.

## פרקים

1. **[01 — ארכיטקטורה והתקנה](01-Architecture-and-Setup.md)**
   כיצד סביבת Termux המובנית, `agy --hub`, `start_hub.sh` ו-`LocalBridgeServer` פועלים יחד — בנוסף להתקנה נקייה, תמיכת `arm7` היברידית ניסיונית (קרנל 64 סיביות / ROM של 32 סיביות), והגירה מ-Termux הרגיל.
2. **[02 — ממשק משתמש, מרכז בקרה וטרמינל](02-UI-Control-Center-and-Terminal.md)**
   WebView במסך מלא, `AntigravityJsBridge`, מרכז בקרה, Floating Pill משתנה, אריחי הגדרות מהירות (Quick Settings), טרמינל מובנה מרובה לשוניות, תיבת Share Sheet, מיקרופון/STT, התראות, מצב שינה בחוסר פעילות, וסמל מונוכרומטי לאנדרואיד 13+.
3. **[03 — פרוקסי V2Ray ו-Remote Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   פרוקסי Xray-core מובנה (ללא `VpnService`), פרוטוקולים נתמכים, פורמט outbound שטוח של `Xray-core v26.12.22+`, מנויים, סריקת QR, מתגי ניתוב פרטניים, בדיקות השהיה, וכן Remote/LAN/Tailscale/SSH/Google Remote Control Hubs.
4. **[04 — חשבונות, גיבוי ועדכונים](04-Accounts-Backup-and-Updates.md)**
   החלפת חשבונות מרובים מוצפנת ו-failover של מכסה, גיבוי ושחזור אופליין בפורמט `.tar.zst` (`zstd 1.5.7`), `InAppUpdater` עם אימות `SHA256SUMS.txt`, ערוץ בטא, ועקיפה ניסיונית של מגבלות אזוריות.
5. **[05 — שפות, אבטחה ואבחון](05-Languages-Security-and-Diagnostics.md)**
   כל 9 השפות הנתמכות, מנוע Smart BiDi/RTL, נעילת אפליקציה (ביומטרי/PIN/תבנית), ארכיטקטורת אבטחה, דיווח באגים מוצפן בהסכמה מראש (`bugs.plazix.xyz`), ושלבי פתרון תקלות נפוצות.

## קישורים קשורים
- [README ראשי](../../../README.md)
- [מדיניות פרטיות ודיווח באגים](../../PRIVACY.md)
- [מהדורות ב-GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [כל שפות הוויקי](../README.md)

</div>
