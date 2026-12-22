# 05 — Diller, Güvenlik ve Tanılama (Tam Başvuru)

[← Hesaplar, Yedekleme ve Güncellemeler](04-Accounts-Backup-and-Updates.md) | [Wiki Ana Sayfa](README.md)

![Hata Raporu Önizleme (LTR JSON)](../assets/tr/06-bug-report.webp)

## 1. 9 Dilin Tamamı ve Akıllı BiDi/RTL (`AntigravityLocaleHelper.kt`, `persian_bidi.js`)

Tercih: `antigravity_prefs` / `app_locale` (`""` = Sistem Varsayılanı). `wrapContext()` (`Locale`, `LocaleList`, `setLayoutDirection`) + `AppCompatDelegate.setApplicationLocales()` üzerinden uygulanır.

### Kaynak Eşlemesi ve Dize Sayıları
- **`en`** → `res/values/` (LTR) — `163` temel + `436` `antigravity_strings.xml` = **`599` Android dizesi**
- **`fa` (فارسی)** → `res/values-fa/` (**RTL**) — **`531`** Android + **`1.018`** Hub JSON anahtarı
- **`ar` (العربية)** → `res/values-ar/` (**RTL**) — **`530`** Android + **`1.018`** Hub JSON anahtarı
- **`he` (עברית)** → `res/values-iw/` (**RTL**; `normalizeTag`, `he`/`iw` eşler) — **`530`** Android + **`1.018`** Hub JSON anahtarı
- **`es` (Español)** → `res/values-es/` (LTR) — **`530`** Android + **`1.018`** Hub JSON anahtarı
- **`ru` (Русский)** → `res/values-ru/` (LTR) — **`530`** Android + **`1.018`** Hub JSON anahtarı
- **`tr` (Türkçe)** → `res/values-tr/` (LTR) — **`530`** Android + **`1.018`** Hub JSON anahtarı
- **`hi` (हिन्दी)** → `res/values-hi/` (LTR) — **`530`** Android + **`1.018`** Hub JSON anahtarı
- **`zh-CN` (简体中文)** → `res/values-zh-rCN/` (LTR) — **`530`** Android + **`1.018`** Hub JSON anahtarı

### Akıllı BiDi/RTL ve Yazı Tipi Kapsamlandırması (`persian_bidi.js`)
- **Çevrimdışı yazı tipi:** `https://appassets.androidplatform.net/assets/fonts/Vazirmatn-NL.woff2` (`AgyVazirmatn`, ağırlıklar `100..900`, `font-display: block`); Latin/Kiril/İbranice vb. yerel tipografisini korusun diye kesin olarak **`unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF`** aralığıyla sınırlandırılmıştır.
- **BiDi düzyazı (`enableBidi`, varsayılan `true`):** düzyazı/giriş alanlarında `unicode-bidi: plaintext` + `[data-agy-bidi="1"]`.
- **Katı LTR kilitleme:** `pre, code, kbd, samp, .monaco-editor, .xterm`, diff'ler, terminaller, kısayol rozetleri, hex renkler, CSS birimleri ve Hata Raporu JSON önizlemelerinde (`TEXT_DIRECTION_LTR` + `Gravity.START`) `direction: ltr !important; text-align: left !important; unicode-bidi: isolate !important;`.
- **React güvenli çeviri:** canlı dil değiştirmenin önce orijinalleri geri yükleyebilmesi için orijinalleri `WeakMap`'lerde (`origText`, `origAttr`, `origDir`, `origChromeDir`) takip eder. Yeni düzyazı dışı DOM alt ağaçları `MutationObserver` içinde eşzamanlı çevrilir (sıfır sıçrama); düzyazı `110ms` + `requestAnimationFrame` ile kısıtlanır.

---

## 2. Uygulama Kilidi (`AntigravityLockController.kt`, `AntigravityLockStore.kt`)

- **Yöntemler (`app_lock_method`):** `NONE`, `BIOMETRIC` (`BIOMETRIC_STRONG | BIOMETRIC_WEAK`, API 30+ üzerinde + `DEVICE_CREDENTIAL`), `PIN` (**4–8 hane**), `PATTERN` (3×3 ızgara, **`>= 4` benzersiz düğüm `0..8`**).
- **Özetleme (hashing):** 16 baytlık `SecureRandom` tuz + **`1.000` turlu `SHA-256`** (`"$salt:${method}:$secret"`), sabit zamanlı `MessageDigest.isEqual()`.
- **Yeniden kilitleme süreleri (`app_lock_relock_timeout_sec`):** `0` (Anında), **`15`** (varsayılan), `60`, `300` saniye. `SystemClock.elapsedRealtime()` ile ölçülür; yapılandırma değişikliklerini ve tekil harici intent gidiş-dönüşlerini atlar.
- **Kaba kuvvet bekleme süresi:** **`5` başarısız deneme → `30s` kilitleme** (`500ms` arayüz sayacı, tuş takımı `alpha=0.45f` ile devre dışı).
- **Son kullanılanlar gizliliği (`app_lock_recents_privacy`, varsayılan `false`):** `WindowManager.LayoutParams.FLAG_SECURE` açar/kapatır.

---

## 3. İzinler ve Ağ Güvenliği

### `AndroidManifest.xml` (14 İzin + Temel Bayraklar)
- Bayraklar: `allowBackup="false"`, `installLocation="internalOnly"`, `supportsRtl="true"`, `requestLegacyExternalStorage="true"`, `FileProvider` `exported="false"`.
- Özel tehlikeli izin: `com.agy.os.permission.RUN_COMMAND`.
- İzinler: `ACCESS_NETWORK_STATE`, `INTERNET`, `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS`, `POST_NOTIFICATIONS`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `WAKE_LOCK`, `VIBRATE`, `FOREGROUND_SERVICE`, `REQUEST_INSTALL_PACKAGES`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `USE_BIOMETRIC`.

### `network_security_config.xml`
- **`cleartextTrafficPermitted="false"`** (`includeSubdomains="true"`): `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com`, `api.github.com`.
- **Temel yapılandırma:** sistem CA güven çapalarıyla `cleartextTrafficPermitted="true"` (`localhost`/`127.0.0.1` ve kullanıcı tarafından yapılandırılan LAN/Tailscale/SSH-tünel HTTP Hub'larını etkinleştirir).

---

## 4. İsteğe Bağlı Şifrelenmiş Hata Raporlama (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

Tam politika: [`docs/PRIVACY.md`](../../PRIVACY.md).

- **Varsayılan olarak kesinlikle KAPALIDIR** (`agy_bug_reports` / `opt_in_enabled`), güncellemede bir kez sorulur, bir daha rahatsız etmez.
- **Bekleyen kuyruk:** `<noBackupFilesDir>/agy_bug_reports_pending/` (maks `3` anlık görüntü; ölümcül olmayanlar için parmak izi başına `24 saat` bekleme süresi; çökmeler bekleme süresini atlar).
- **Uç nokta:** `POST https://bugs.plazix.xyz/v1/report` (`connect 8s`, `read 8s`, yönlendirme yok, çalışıyorsa yerel Xray proxy üzerinden gider). Alıcı sıfır IP/erişim günlüğü tutar ve **14 gün sonra otomatik siler**.
- **Şifreleme:** gzip UTF-8 JSON → **AES-256-GCM** (rastgele 32 baytlık anahtar, 12 baytlık IV, 128-bit etiket, AAD `"agy-bug-report-v1"`) → anahtar **RSA-2048 OAEP-SHA-256** ile sarılır. Zarf sınırı: **`64 KB`** (sunucu açma sınırı: `256 KB`).
- **Kategoriler:** `crash`, `proxy`, `backup`, `bridge`, `updater`, `cipher`, `hub`, `manual`.
- **Parmak izi:** `SHA-256(category|errorClass|topAppFrame)` özetinin ilk 12 hex karakteri.
- **Şema limitleri:** `MAX_LOG_LINES = 240`, satır `<= 850` karakter, `message <= 1000`, `user_note <= 1000`, `stacktrace <= 18000` (önizleme iletişim kutusu görünümü `6000` karakterde keser; yine de tam JSON yüklenir).

### 12 Sansürleme Regex'inin Tamamı
- **1. Aşama (`AntigravityLogRedactor`):** (1) `vless|vmess|trojan|ss://...` → `[REDACTED_PROXY_URI]`, (2) URL `#?&(t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=...`, (3) `Authorization` / `Bearer` başlıkları, (4) JSON gizli alanları (`access_token`, `password`, `privateKey`, `publicKey`, `shortId`, vb.), (5) JSON UUID `"id"`, (6) bilinen önekler (`ya29.`, `AIza`, `gh[pousr]_`, `sk-`, JWT `eyJ...`), (7) e-postalar.
- **2. Aşama (`BugReportPayloadBuilder.redactDeep`):** (8) `Cookie`/`Set-Cookie`/`X-API-Key` başlıkları, (9) genel `http(s)://...` URL'leri → `[REDACTED_URL]`, (10) IPv4 adresleri → `[REDACTED_IP]`, (11) e-postalar, (12) `/data/(user/\d+|data)/<pkg>/files` → `<app_files>`.

### Gürültü Filtresi (`isLikelyNoise`)
`crash` veya `manual` raporlarını asla filtrelemez. `CancellationException`, `UnknownHostException`, `ConnectException`, `SocketTimeoutException`, `NoRouteToHostException`, `SocketException`, `InterruptedIOException`, `SSLException`, `IllegalArgumentException` (`proxy`/`backup` için) ile beklenen kullanıcı/disk hatalarını (`enospc`, `permission denied`, `malformed`, `user cancelled`, vb.) eler.

### `logs[]` İçindeki `v1.3.3-beta1` Tanılama Bölümleri
1. **`=== diagnostics ===`:** `abis`, `is64bit`, `hw`/`board`/`soc` (API 31+), `kernel`, `webviewPkg`/`ver`/`vc`, `ram` (`totalMB`/`availMB`/`threshMB`/`lowMem`/`memClass`), `appHeap`/`disk`, `net` (`wifi`/`cell`/`vpn`/`validated`), `cfg` (`hubMode`/`proxyScope`/`regionBypass`/`lan`/`beta`), `bin` (`arm7` üzerinde `k64`/`glibc`/`glibcPatched`/`va39` dahil), `hubProc` (`pid`, `State`, `VmRSS`, `VmSize`, `Threads`), `uname -a`.
2. **`=== hub_probe ===`:** `port4400`, temizlenmiş `parsedHubUrl`, 4 canlı GET probu (`127.0.0.1:4400/` ve `/main.js` identity, `localhost:4400/` ve `/main.js` gzip — status, bytes, cl, enc, ms), `lastDomProbe`.
3. **`=== webview_events ===`** (80 elemanlı UTC halka arabelleğinin son 50 kaydı): `PAGE_START`, `PAGE_DONE`, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `RENDER_GONE` (`didCrash`, `priorityAtExit`), `JS_ERR`, `JS_WARN`, `DOM`.
4. **`WEBVIEW_DIAG_JS` (document-start):** `/main.js` başlamadan önce en fazla `25` yakalanmamış `error`, başarısız `<script>`/`<link>` ve `unhandledrejection` olayını yakalar.
5. **`DOM_PROBE_JS` (`t+2s` ve `t+7s`):** salt okunur `{title, ready, path, hashTok, rootLen, rootTxtLen, scripts, bg, scheme, errs, mj:{st,ms,xfer,enc,dec}, mem:{u,t,l}}` (asla sohbet metni veya token içermez).
6. **Günlük kuyrukları:** `agy.log` (55 satır), `agy.log.prev` (20 satır), `xray.log` (25 satır), `install.log` (20 satır).

---

## 5. Bilinen Tuhaflıklar ve Hatalar (Kaynak Kod Denetiminden)

1. **`agent_bridge.js` `isFaUi()`:** şu anda `enablePersianUi` (`norm != "en"`) kontrolü yaptığından, İngilizce ve Farsça dışındaki diller (`ar`, `he`, `es`, `ru`, `tr`, `hi`, `zh-CN`) enjekte edilen Üst Çubuk Kontrol düğmesinde, Mikrofon Test Aracı kartında ve Galeri Eki öğesinde Farsça metin görebilir.
2. **Dil Seçici iletişim kutusu kontrastı:** karanlık modda radyo öğeleri koyu arka plan üzerinde koyu metin olarak çizilebilir (`AntigravityDialogHelper.applyTheme`).
3. **`HubThemeSnapshot.kt`:** `btn_proxy_*`, `sheet_btn_report_bug`, `summary_proxy` ve `chevron_proxy` açık ikincil stil ID listelerinde eksiktir.
4. **Eski WebView `agent_busy` geri dönüşü:** `window.AntigravityAndroid` geri dönüşü `agent_busy` geçişlerini düşürür (otomatik uyandırma kilidi ve boşta uyku meşgul koruması `AntigravityBridge.postMessage` gerektirir).
5. **`persian_bidi.js` regex'leri:** dinamik model adı ve kredi anahtarı regex'leri şu anda yalnızca `lang === 'fa'` için çalışır.
6. **Dahili Terminal renkleri:** terminal katmanı `HubThemeSnapshot` yerine sabit kodlanmış koyu palet kullanır.

---

## 6. Adım Adım Sorun Giderme

- **Hub Terminal'de çalışıyor (`hub_running: true`), WebView boş koyu ekran:**
  1. Dahili Terminal içinde test edin:
     ```bash
     curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js
     ```
     Beklenen: `200 15879908 ...` (`agy` sürecinin sağlıklı olduğunu kanıtlar!).
  2. `curl -sS --compressed ... http://localhost:4400/main.js` komutunu test edin (FakeIP VPN / gzip sorunlarını yakalar).
  3. Ağır sekmeleri/uygulamaları kapatın (`15.9 MB` `main.js` dosyasını ayrıştırmak ~80–150 MB V8 yığını tüketir).
  4. VPN kısa süreliğine kapalıyken `127.0.0.1:4400/#t=...` deneyin veya `webview_events` + `hub_probe` kayıtlarını incelemek için bir **`v1.3.3-beta1+`** Hata Raporu gönderin.
- **Android 12+ Hayalet Süreç Öldürücü (`signal 9`):** Kontrol Merkezi → `Hub, Logs & Updates` → **Android 12+ Fix** yolunu açın ve kopyalanan `adb shell` komutunu bir kez çalıştırın.
- **`arm7` 32-bit çekirdek hatası:** cihaz 32-bit Linux çekirdeğiyle açılmıştır veya gerçek 32-bit işlemciye (`armv7l`) sahiptir. Yerel `agy.va39` çalıştırılamaz.
- **`arm7` çıkış kodu `132` (`SIGILL`):** işlemcide ARMv8.1+ LSE atomikleri eksiktir.
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** `$PREFIX/etc/hosts` ve (`arm7` üzerinde) `$PREFIX/glibc/etc/hosts` dosyalarının `127.0.0.1 localhost` ve `::1 localhost` içerdiğinden emin olun.
- **Xray eski JSON hatası:** `flattenLegacyOutbound()` işlevinin `vnext`/`servers` yapılarını düz `settings` biçimine dönüştürmesi için profili yeniden içe aktarın.
- **`x86_64` emülatör `android_amd64` 404:** beklenen durumdur — bir ana makinedeki `agy --hub` örneğine işaret etmek için **Uzak / Özel Hub** kullanın.
