<div dir="rtl">

# 05 — שפות, אבטחה ואבחון

[← חשבונות, גיבוי ועדכונים](04-Accounts-Backup-and-Updates.md) | [דף הבית של הוויקי](README.md)

## 9 שפות ומנוע Smart BiDi/RTL

מיושם בתוך **`AntigravityLocaleHelper.kt`** ו-**`AntigravityJsBridge.kt`**.

### שפות נתמכות
- **English** (`en`) — ברירת מחדל, LTR
- **Persian / فارسی** (`fa`) — RTL
- **Arabic / العربية** (`ar`) — RTL
- **Hebrew / עברית** (`he`, תיקיית משאבי אנדרואיד `values-iw`) — RTL
- **Spanish / Español** (`es`) — LTR
- **Russian / Русский** (`ru`) — LTR
- **Turkish / Türkçe** (`tr`) — LTR
- **Hindi / हिन्दी** (`hi`) — LTR
- **Simplified Chinese / 简体中文** (`zh-CN`) — LTR

### תכונות
- **שוויון מלא:** 430+ מחרוזות אפליקציית אנדרואיד + 58 מחרוזות בסיס `agy_*` + **1,018 מחרוזות ממשק Hub**, מאומתות עם אפס אי-התאמות בממלאי מקום (placeholders) של פורמט בכל 8 השפות המתורגמות.
- **תרגום התקדמות בזמן ריצה:** דיאלוגים של גיבוי ושחזור, מוריד Xray-core, מעדכן מובנה באפליקציה ודיווח באגים מתורגמים כולם.
- **Smart BiDi/RTL מיידי ב-`document-start`:** פעיל כברירת מחדל, מזריק גופן **Vazirmatn** מובנה לעבודה אופליין הממוקד לטווחי Unicode של פרסית/ערבית כך שטיפוגרפיית אנגלית וגופני monospace נותרים ללא שינוי.
- **נעילת LTR קפדנית:** בלוקי קוד, diffs, טרמינלים ותצוגות JSON מקדימות של דיווח באגים (`TEXT_DIRECTION_LTR` + `Gravity.START`) נשארים חדים ומיושרים לשמאל גם בפרסית, ערבית ועברית.

---

## נעילת אפליקציה וארכיטקטורת אבטחה

מיושם בתוך **`AntigravityLockController.kt`**, **`AntigravityLockStore.kt`**, ו-**`PatternLockView.kt`**.

### נעילת אפליקציה
- **3 שיטות פתיחה:** **ביומטרי** של אנדרואיד, **קוד PIN מספרי**, או **תבנית 3×3**.
- **השהיית נעילה אוטומטית ניתנת להגדרה** בעת חזרה מהרקע.
- **פרטיות באפליקציות אחרונות (`FLAG_SECURE`):** מסתיר תוכן שיחה/טרמינל רגיש במחליף האפליקציות של אנדרואיד.

### כללי הקשחה
- **אימות גשר מקומי (`LocalBridgeServer.kt`):** מאזין ל-`127.0.0.1:4401`, מאמת `Origin`, דורש אסימון אקראי של 32 בתים ייחודי לכל התקנה (`~/.agy_bridge/bridge.token`, הרשאות `0600`).
- **אבטחת רשת (`network_security_config.xml`):** אוכף HTTPS עבור `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, ו-`api.github.com`. מאפשר HTTP עבור `localhost`/`127.0.0.1` ו-Hubs מסוג LAN/Tailscale/SSH שהוגדרו על ידי המשתמש.
- **בידוד WebView:** גישת `file://` מושבתת; גשר JS והרשאות קבצים/מיקרופון מוגבלים אך ורק למקורות `isTrustedHubUri`.
- **אחסון מוצפן:** פרופילי פרוקסי, צילומי חשבונות וסודות נעילה משתמשים בהצפנת Android Keystore (`ResilientCredentialCipher`).
- **מיסוך יומנים (`AntigravityLogRedactor.kt`):** מסיר כתובות URI של פרוקסי, אסימונים, מפתחות API, קובצי cookie, כתובות URL, כתובות IPv4, כתובות אימייל ונתיבי קבצים פרטיים.

---

## דיווח באגים מוצפן בהסכמה מראש (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

ראו את המדיניות המלאה בקובץ **[`docs/PRIVACY.md`](../../PRIVACY.md)**.

- **כבוי לחלוטין כברירת מחדל** — שואל פעם אחת בהפעלה הראשונה לאחר עדכון ואינו מציק שוב.
- **תצוגה מקדימה שקופה של JSON:** מציג את ה-JSON המדויק והממוסך לפני השליחה, עם מתגים עבור **דגם המכשיר** ו-**יומנים**, ובנוסף הערה אופציונלית של המשתמש.
- **הצפנה מקצה לקצה:** gzip + **`RSA-OAEP-256 + AES-256-GCM`** נשלח על גבי HTTPS אל `https://bugs.plazix.xyz/v1/report` (מנותב דרך פרוקסי Xray המקומי אם הוא פעיל).
- **אפס רישום IP ומחיקה אוטומטית:** השרת המקבל אינו שומר כתובות IP או יומני גישה; דוחות נמחקים אוטומטית לאחר **14 יום**.

### מקטעי אבחון הנאספים (כאשר מתג היומנים מסומן)
- **`=== diagnostics ===`:** `SUPPORTED_ABIS`, `is64bit`, חומרה/לוח/SoC, `uname -a`, חבילה/גרסה/versionCode של WebView, RAM (`totalMB`/`availMB`/`lowMem`), heap של האפליקציה ושטח דיסק פנוי, רשת פעילה + ערך בוליאני לתחבורת VPN, טווח ניתוב הפרוקסי, `VmRSS`/`VmSize`/`Threads` של תהליך ה-Hub, ובדיקות `arm7` היברידיות (`k64`, `glibc`, `agy.va39`).
- **`=== hub_probe ===`:** בדיקת פורט `4400`, ערך `parsedHubUrl` מחוטא, בדיקות HTTP חיות עבור `127.0.0.1:4400` ו-`localhost:4400` (`/` ו-`/main.js`, identity + gzip — סטטוס, מספר בתים, תזמון), בנוסף לבדיקת ה-DOM העדכנית ביותר.
- **`=== webview_events ===`:** חיבור `DOCUMENT_START_SCRIPT` מוקדם (`window.onerror`, `unhandledrejection`, תגיות `<script>`/`<link>` שנכשלו), אירועי קונסולה `JS_ERR`/`JS_WARN`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `PAGE_START`/`PAGE_DONE`, `RENDER_GONE` (כולל `rendererPriorityAtExit`), ובדיקות DOM/ResourceTiming לקריאה בלבד (`t+2s`, `t+7s`: `rootLen`, `readyState`, `hasHashTok`, תזמון/בתים של `/main.js`, `usedMB`/`limitMB` של JS heap).
- **זנבות יומנים (log tails):** `agy.log`, `agy.log.prev`, `xray.log`, `install.log` (עד `240` שורות ממוסכות בסך הכול).

**לעולם לא נשלח:** כתובות אימייל, אסימוני OAuth, קובצי cookie, אסימוני Hub מסוג `#t=`, תצורות פרוקסי, כתובות מנוי, היסטוריית טרמינל, טקסט שיחות, קבצי פרויקטים, מזהי חומרה או כתובות IP.

---

## פתרון תקלות

- **ה-Hub מתחיל בטרמינל אך ה-WebView ריק וכהה:**
  1. בדקו הגדרות VPN/FakeIP (נסו לכבות VPN לרגע או לפתוח את `127.0.0.1:4400/#t=...`).
  2. בדקו `curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js` בתוך הטרמינל המובנה (צפוי `200 15879908 ...`).
  3. סגרו אפליקציות/לשוניות כבדות ברקע (זיכרון RAM נמוך עלול להרוג את ה-renderer של ה-WebView בזמן ניתוח חבילת `main.js` שגודלה כ-16 MB).
  4. שלחו דיווח באגים ממוסך בגרסת **`v1.3.3-beta1+`** כדי ש-`webview_events` + `hub_probe` יאתרו במדויק את הכשל.
- **התקנת `arm7` מציינת שקרנל 32 סיביות אינו נתמך:** לטלפון שלכם יש קרנל לינוקס של 32 סיביות או מעבד 32 סיביות אמיתי (`armv7l`). `agy.va39` מקורי אינו יכול לרוץ ללא קרנל AArch64 של 64 סיביות.
- **`arm7` יוצא עם קוד `132` (`SIGILL`):** המעבד שלכם חסר פקודות אטומיות ARMv8.1+ LSE הנדרשות על ידי `agy.va39`.
- **שגיאת FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** ודאו ש-`$PREFIX/etc/hosts` ו-(ב-`arm7`) `$PREFIX/glibc/etc/hosts` מכילים `127.0.0.1 localhost` ו-`::1 localhost`.
- **Xray-core נכשל עם JSON מותאם אישית ישן:** עדכנו או ייבאו מחדש את הפרופיל כדי ש-`V2RayConfigBuilder` ישטח אוטומטית את ה-`settings` של ה-outbound עבור `Xray-core v26.12.22+`.
- **אין קובץ בינארי של CLI עבור `android_amd64` באמולטור `x86_64`:** צפוי (Google מפרסמת רק `android_arm64` ו-`linux_amd64`). השתמשו ב-**Remote / Custom Hub** כדי להפנות את האפליקציה אל `agy --hub` על מחשב מארח.

</div>
