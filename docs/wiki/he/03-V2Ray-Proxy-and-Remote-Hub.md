<div dir="rtl">

# 03 — פרוקסי V2Ray ו-Remote Hub

[← ממשק משתמש, מרכז בקרה וטרמינל](02-UI-Control-Center-and-Terminal.md) | [דף הבית של הוויקי](README.md) | [הבא: חשבונות, גיבוי ועדכונים →](04-Accounts-Backup-and-Updates.md)

## פרוקסי V2Ray / Xray-Core מובנה (ללא `VpnService`)

מיושם בתוך **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`**, ו-**`AntigravityProxyTileService.kt`**.

בשונה מאפליקציות VPN מערכתיות, הפרוקסי מריץ **תהליך Xray-core מקומי לאפליקציה** (`~/.agy_proxy/xray`) מבלי לתפוס את ממשק ה-`VpnService` של אנדרואיד. האפליקציות האחרות וה-VPN המערכתי שלך ממשיכים לפעול ללא שינוי.

### פרוטוקולים ותחבורה נתמכים
- **`VLESS`** — TCP, WebSocket (עם `host` עצמאי ל-WS), gRPC, XHTTP, REALITY, TLS, IPv6.
- **`VMess`** — תצורות JSON סטנדרטיות בפורמט `vmess://` מקודד ב-Base64.
- **`Trojan`** — TLS/WS/gRPC/TCP.
- **`Shadowsocks`** — סטנדרטי ו-SIP002 (נתמך התו `@` בתוך סיסמאות).
- **JSON גולמי של Xray** — הדבקה ישירה של outbound מותאם אישית או תצורת JSON מלאה של Xray.

### תאימות ל-`Xray-core v26.12.22+`
- `V2RayConfigBuilder` מייצר **`settings` שטוחים של outbound** בכל 4 הפרוטוקולים (תואם ל-`Xray-core v26.12.22+`, שהסירה את המעטפות הישנות `vnext`/`servers`).
- תצורות JSON מותאמות אישית ישנות **משוטחות אוטומטית** בבטחה והשדה `host` של WebSocket נכתב באופן עצמאי.
- ארכיוני Xray שהורדו מאומתים מול קובצי התקציר הרשמיים מסוג `SHA2-256` לפני החילוץ.

### הוספה וניהול פרופילים
- **URI יחיד / JSON גולמי:** הדבקת `vless://`, `vmess://`, `trojan://`, `ss://`, או JSON גולמי.
- **סריקת קוד QR:** סריקה ישירה מהמצלמה.
- **קישורי מנוי:** תומך ב-`http://` ו-`https://` (עוקב אחר הפניות ומנתב דרך הפרוקסי הפעיל אם מופעל), הן **רשימות URI בטקסט רגיל** והן רשימות **מקודדות ב-Base64**.
  - עד **40 פרופילים** (`MAX_PROFILES = 40`), סינון כפילויות אוטומטי, ושמירה בכתיבת אצווה (batch) מוצפנת אחת ב-Keystore.
  - זוכר את כתובת המנוי האחרונה לייבוא חוזר מהיר.
  - *לא נתמך עדיין:* מנויי Clash/Mihomo YAML או Sing-box JSON, או רענון רקע אוטומטי.
- **בדיקת השהיה ומיון:** בודק צמתים פעילים/שמורים וממיין לפי ה-ping הנמוך ביותר.
- **בטיחות מחזור חיים:** הפעלה/עצירה המוגנת באמצעות mutex מונעת תנאי מרוץ (race conditions) ותהליכי `xray` יתומים; עצירת Xray נאכפת אוטומטית גם לפני שחזור גיבויים.

### מתגי ניתוב פרטניים (`ProxyRoutingScope`)
נתבו אך ורק את חלקי Antigravity שאתם צריכים:
- **Hub (`hubEnabled`):** מעביר משתני סביבה של פרוקסי (`HTTP_PROXY`, `HTTPS_PROXY`, `ALL_PROXY`, `NO_PROXY`) אל `agy --hub`.
- **הורדות ועדכונים (`downloadsEnabled`):** מנתב דרך הפרוקסי את מתקין ה-CLI, מוריד Xray-core והורדות APK של `InAppUpdater`.
- **WebView (`webViewEnabled`):** מחיל הגדרות פרוקסי אך ורק על ה-WebView של האפליקציה באמצעות AndroidX `ProxyController`.
- **טרמינל (`terminalEnabled`):** מייצא משתני סביבה של פרוקסי בתוך סשנים חדשים של הטרמינל המובנה (ברירת מחדל `false`).

`NO_PROXY` תמיד עוקף את `localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`.

### הערה עבור `armeabi-v7a` (`arm7`)
`XTLS/Xray-core` מפרסם כיום רק את `Xray-android-arm64-v8a.zip` ו-`Xray-android-amd64.zip` (ללא קובץ zip עבור `android-arm32`), ולכן פרוקסי Xray המובנה אינו זמין בשלב זה במכשירי `armeabi-v7a`.

---

## Hub מרוחק / מותאם אישית (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

חברו את ממשק האנדרואיד במסך מלא ל-Hub שרץ במקום אחר — המחשב האישי, VPS, שרת ביתי (homelab), או Google Remote Control:
- **Hub מקומי (ברירת מחדל):** `http://localhost:4400` בתוך הטלפון.
- **Google Remote Control:** `https://antigravity.google.com/` (HTTPS בלבד, תומך ב-Google OAuth בתוך ה-WebView).
- **Hub מרוחק מותאם אישית:** LAN (`192.168.x.x:4400`), כתובת IP או MagicDNS של Tailscale, reverse proxy (`https://hub.example.com`), או מנהרת SSH (`http://localhost:4400`).
- **פרופילים שמורים:** שמרו מספר נקודות קצה מרוחקות של Hub עם תוויות והחליפו ביניהן בהקשה אחת.
- **צימוד QR:** סריקת כתובת Hub ישירות מהמצלמה.
- **מתג חשיפה ל-LAN:** מגדיר אופציונלית את `ANTIGRAVITY_CDE=true` בעת הפעלת ה-Hub המקומי כדי שמכשירים אחרים ברשת ה-LAN שלכם יוכלו לגשת אליו.
- **אימות ו-SSL:** תומך באתגרי HTTP Basic Auth ובקשות אישור מפורשות לכל הפעלה עבור תעודות HTTPS חתומות-עצמית ב-Hubs מותאמים אישית שאינם של Google. כתובות מרוחקות שאינן HTTPS מציגות אזהרת אבטחה מפורשת.
- **שילוב באבחון:** סטטוס ה-Hub המרוחק/מותאם אישית הפעיל משוקף אוטומטית ב-**View Hub Logs** וב-**Bug Reports**.

</div>
