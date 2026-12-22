# 02 — Arayüz, Kontrol Merkezi ve Terminal (Tam Başvuru)

[← Mimari ve Kurulum](01-Architecture-and-Setup.md) | [Wiki Ana Sayfa](README.md) | [Sonraki: V2Ray Proxy ve Uzak Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

![Kontrol Merkezi Genel Bakış](../assets/tr/02-control-center.webp)

## 1. Kontrol Merkezi (`ControlCenterSheetController.kt`)

Ekran yüksekliğinin **%82**'sine sabitlenen (`STATE_EXPANDED`, sürüklenebilir, `skipCollapsed = true`), `HubThemeSnapshot.load(activity)` ile canlı temalanan bir `BottomSheetDialog`. Animasyonlu ok döndürme (`0°↔180°`) ve yumuşak otomatik kaydırmaya sahip **7 bağımsız açılır-kapanır akordeon** içerir (kardeş bölümler otomatik kapanmaz). `BackupRestoreEngine.isBusy()` doğruyken 7. bölüm otomatik açılır. Canlı yoklama her **5 saniyede** bir çalışır (`AntigravityResourceMonitor.capture`).

### Üst Bilgi, Hızlı Eylemler ve Alt Bilgi
- **Durum satırları:** `Embedded Engine: Active (<primaryAbi>)` / `Initializing`; `Antigravity Hub (4400): Online` / `Offline` (veya `Remote Hub: Online/Offline (<origin>)`); `App: <PSS> MB • Hub: <RSS> MB • CLI: <ver> • WakeLock: ON/OFF`.
- **Tek Satır Hızlı Eylemler:** `Reload` (`sheet_btn_reload`), `Restart` (`sheet_btn_restart`), `Terminal` (`sheet_btn_terminal`), `Files` (`sheet_btn_browse_files`).
- **Alt Bilgi:** `Donate (Gram / TON)` (`sheet_btn_donate` → cüzdan adresini kopyalar / URI açar), `Antigravity v<ver> • What's New` (`sheet_txt_app_version` → değişiklik günlüğü iletişim kutusu).

### 7 Akordeon Bölümünün Tamamı (Her Düğme, Anahtar ve Tercih Anahtarı)

1. **`Accounts & Quota` (`header_accounts`)**
   - Etkin e-posta göstergesi (`txt_active_account`) + `+ Add Account` (`sheet_btn_add_account`).
   - Kayıtlı hesap satırları (`sheet_accounts_list`): LTR yalıtılmış e-posta (`\u200E`), `Active` veya kalan bekleme süresi (`Xm left` / `Xh Ym left`), `Switch` düğmesi, onay kutulu `✕` silme.
   - `switch_auto_switch_quota` — `auto_switch_quota_exhausted` (varsayılan `true`).
   - `switch_region_bypass` — `region_eligibility_bypass` (varsayılan `false`; açmak açık bir feragatname iletişim kutusu gösterir ve reddedilirse geri alır; kapatmak sayfayı hemen kapatır).

2. **`Display & Language` (`header_display`)**
   - `row_app_language` — 10 seçenek: `System`, `English`, `فارسی`, `Русский`, `简体中文`, `العربية`, `Español`, `Türkçe`, `עברית`, `हिन्दी` (`app_locale`).
   - `switch_bidi_rtl` — `bidi_rtl_enabled` (varsayılan `true`, ayrıca `bidi_rtl_user_override = !checked` yazar).
   - `switch_floating_pill` — `use_floating_pill` (varsayılan `false`; üst çubuk düğmesi ile sürüklenebilir hap arasında geçiş yapar).
   - `switch_pull_to_refresh` — `pull_to_refresh_enabled` (varsayılan `false`).
   - `seekbar_webview_zoom` — `webview_text_zoom`, aralık **`%75–%150`**, adım **`%5`** (16 adım), varsayılan **`%100`**.

3. **`Security & App Lock` (`header_security`)**
   - `row_lock_mode` — `Off`, `Biometric` (yalnızca cihaz kimlik bilgisi geri dönüşüyle kullanılabiliyorsa görünür), `Numeric PIN`, `Pattern Lock` (tüm değişiklikler önce mevcut kilidi doğrular).
   - `row_lock_timeout` (`NONE` ise gizli) — `Immediate` (`0s`), `15 seconds` (varsayılan), `1 minute` (`60s`), `5 minutes` (`300s`).
   - `switch_lock_biometric_unlock` — `app_lock_biometric_quick` (varsayılan `true`, biyometrik donanım varsa PIN/Desen için görünür).
   - `sheet_btn_change_credential` (yalnızca PIN/Desen) ve `sheet_btn_lock_now`.
   - `switch_lock_recents_privacy` — `app_lock_recents_privacy` (varsayılan `false`, `FLAG_SECURE` açar/kapatır).

4. **`Power & Agent Alerts` (`header_power`)**
   - `switch_auto_wakelock` — `auto_cpu_wakelock` (varsayılan `true`).
   - `switch_cpu_wakelock` — `cpu_wakelock` (varsayılan `false`).
   - `switch_keep_screen_on` — `keep_screen_on` (varsayılan `false`).
   - `row_idle_sleep` — `idle_sleep_minutes`: **`[0 (Off), 5, 15 (default), 30, 60]`** dk (`idle_sleep_enabled` ile senkronize).
   - `switch_notify_done` — `notify_agent_done` (varsayılan `true`).
   - `switch_notify_foreground` — `notify_when_foreground` (varsayılan `false`).
   - `sheet_btn_test_notif` — test bildirimi gönderir.

5. **`V2Ray / Proxy` (`header_proxy`)** — bkz. [Bölüm 03](03-V2Ray-Proxy-and-Remote-Hub.md)
   - `switch_proxy_enabled`, `btn_proxy_install_core` / Update Core, `btn_proxy_import_core`, `btn_proxy_paste`, `btn_proxy_scan_qr`, `btn_proxy_sub`, `btn_proxy_ping` (dokunma = etkin düğümü veya durdurulduysa toplu pingler; **uzun basma** = tümüne toplu ping atar, en hızlıyı seçer ve yeniden başlatır), `list_proxy_profiles` (dokunma = seç; uzun basma = URI Kopyala / Yeniden Adlandır / Tümünü test et ve en hızlıya göre sırala / Ulaşılamayanları kaldır; `✕` = sil).
   - 4 yönlendirme kapsamı anahtarı: `switch_proxy_scope_hub`, `switch_proxy_scope_downloads`, `switch_proxy_scope_webview`, `switch_proxy_scope_terminal`.

6. **`Hub, Logs & Updates` (`header_hub_tools`)**
   - `sheet_btn_remote_hub`, `sheet_btn_logs`, `sheet_btn_clear_cache`, `sheet_btn_check_update`, `sheet_btn_reinstall_cli` (onay iletişim kutusu ile), `sheet_btn_phantom_fix` (`adb shell "/system/bin/device_config put activity_manager max_phantom_processes 2147483647"` komutunu kopyalar), `sheet_btn_export_diagnostics`.
   - `switch_beta_updates` (`beta_update_channel`, varsayılan `false`).
   - `switch_bug_reports` (`agy_bug_reports` / `opt_in_enabled`, varsayılan `false`).
   - `sheet_btn_report_bug` — şeffaf Hata Raporu Önizleme ve Gönderme iletişim kutusunu açar.

7. **`Offline Backup & Restore` (`header_backup`)** — bkz. [Bölüm 04](04-Accounts-Backup-and-Updates.md)
   - `sheet_btn_backup_full`, `sheet_btn_backup_packages`, `sheet_btn_backup_workspace`, `sheet_btn_backup_save_as`.
   - `switch_backup_include_accounts` (`backup_include_accounts`, varsayılan `false`).
   - `switch_auto_backup_reinstall` (`auto_backup_before_reinstall`, varsayılan `false`).
   - `sheet_btn_restore` + ilerleme çubuğu, durum metni ve `Cancel`.

![Yedekleme ve Güncellemeler Bölümü](../assets/tr/05-backup-updates.webp)

---

## 2. Kayan Hap — Floating Pill (`FloatingPillController.kt`)

- **Tercihler (`antigravity_prefs`):** `pill_x_frac` (varsayılan `1f` = sağ kenar), `pill_y_frac` (varsayılan `0.5f`), `pill_collapsed` (varsayılan `false`).
- **Eylemler:** dokunma Kontrol Merkezini açar; **uzun basma** Hızlı Eylemler menüsünü açar; ok düğmesi daraltılmış durumu açar/kapatır (`‹`/`›`).
- **Sürükleme ve kenara yaslama:** `scaledTouchSlop` eşiğinden sonra etkinleşir, `1.04f` ölçeğine büyür, görünüm alanına sabitlenir, en yakın kenara yatay yaslanır (`200ms` yavaşlama; daraltılmışta `6dp` / açıkta `10dp` kenar boşluğu), `y_frac` değerini `[0.05f, 0.92f]` aralığında kaydeder. Bekleme saydamlığı açıkken `0.92f` / daraltılmışken `0.72f`. Android kenardan geri kaydırma hareketinin sürüklemeyi çalmaması için tam sınırda `setSystemGestureExclusionRects` kaydeder.
- **Üst çubuktan hapa şekil değiştirme (morph):** gösterilirken `0.84f→1f` (`220ms`) ölçek animasyonu yapar; gizlenirken üst çubuk düğmesine doğru ilerleyerek `0.28f` (`260ms`) boyutuna küçülür.

---

## 3. Çok Sekmeli Dahili Terminal ve Donanım Klavyesi

![Çok Sekmeli Dahili Terminal](../assets/tr/07-terminal.webp)

- **Yazı tipi yakınlaştırma (`term_text_size`):** varsayılan **`28`**, aralık **`16–56`**. Araç çubuğu düğmeleri `±3` değiştirir; kıstırarak yakınlaştırma ölçeği `[0.5f, 2.0f]` aralığına sabitler.
- **12 Ek Tuş:** `ESC`, `TAB`, `CTRL` (yapışkan), `ALT` (yapışkan), `↑`, `↓`, `←`, `→`, `/`, `-`, `|`, `~`.
- **Araç çubuğu:** `Paste`, `Clear` (Ctrl+L `\u000c` gönderir), Uzaklaştır, Yakınlaştır, Kapat, Yeni Sekme (`%d: <title>`, maks 14 karakter).
- **Sekme yaşam döngüsü:** `0` veya `130` koduyla temiz çıkan oturumlar otomatik kaldırılır; sıfır olmayan çıkışlar açık kalır (yeniden başlatmak için `ENTER` tuşuna basın).
- **Donanım Klavye Kısayolları (`AntigravityKeyboardHandler.kt`, yalnızca Ctrl, Alt/Shift yok):**
  - ``Ctrl + ` `` — Terminali Aç/Kapat (terminal içinde de çalışır)
  - `Ctrl + K` — Kontrol Merkezini Aç
  - `Ctrl + R` — Hub Arayüzünü Yeniden Yükle
  - `Ctrl + =` / `+` — Yakınlaştır · `Ctrl + -` — Uzaklaştır · `Ctrl + 0` — Yakınlaştırmayı Sıfırla

---

## 4. `AntigravityJsBridge` (`agent_bridge.js`)

Kaynak kapsamlı `window.AntigravityBridge.postMessage(...)` yöntemini tercih eder (yedek: `window.AntigravityAndroid.*`):
- **Blob meta veri önbelleği:** tıklamalardan sonra `URL.revokeObjectURL` çağrısını `10s` geciktirir; blob indirmelerinin doğru dosya adlarını koruması için meta verileri önbelleğe alır (64 girdi / 5 dk sınırında temizlenir).
- **Akış Devam Ettirme Koruması (`__agyNotifyHostResume`):** `>= 2500ms` gizli kaldıktan (veya `>= 1500ms` ana makine çağrısından) sonra dönüşte `online`/`focus`/`visibilitychange` olaylarını tetikler; yalnızca akış ortasındaysa, `3.5s` boyunca DOM etkinliği yoksa ve taslak metin yoksa sayfayı yeniden yükler (`20s` bekleme süresi).
- **Ajan meşgul/tamamlandı algılama:** `[aria-busy="true"]` ve görünür Stop düğmelerini izler; `>= 2500ms` süren görevler `>= 2200ms` boşta kalınca `agent_done` tetikler (`5s` bildirim bekleme süresi).
- **Kota ve Bölge algılama:** yalnızca `fetch`/`XHR` çağrılarını sarmalar (hatalarda `64 KB`, başarılı JSON'da `16 KB` okur, `15s` bekleme süresi); IP konumu engellerini (`"user location is not supported"`) uygun olmayan hesap yanıtlarından ayırt eder.
- **Tema anlık görüntüsü:** geciktirmeli (`250ms+`) `<html>`/`<body>` gözlemcisi; `HubThemeSnapshot` için renkleri çıkarır.
- **Üst çubuk Kontrol düğmesi (`#agy-header-controls-btn`):** Kayan Hap modu kapalıyken Hub üst çubuk düğmelerinin yanına yerleştirilir.
- **Satır İçi Mikrofon Test Aracı (`#agy-mic-tester-card`):** canlı `AudioContext` `AnalyserNode` ölçeri + **10s otomatik durdurma** ve oynatma özellikli `MediaRecorder` (`audio/webm;codecs=opus` yedek `audio/webm`).
- **Galeri Eki öğesi:** yükleme menülerine `"Photos & Gallery"` ekler, `300–350ms` boyunca geçici olarak `accept="image/*"` ayarlar.
- **Projelere Kaydırma hareketi:** yakalayan dokunma dinleyicisi (`dx >= 85px`, `dt <= 650ms`, `clientX < 28px` sistem geri kaydırmasını ve giriş/kod/diff alanlarını yok sayar).
- **Görsel yapıştırma (`buildPasteImageJs`):** Base64 kodunu çözer → `File` → `DataTransfer` → `ClipboardEvent('paste')` gönderir.

---

## 5. Dosya İşleme, Paylaşım Menüsü Gelen Kutusu ve WebView Açılır Pencereleri

### Limitler ve Görsel Küçültme (`AntigravityFileHelper.kt`)
- **Base64 / `blob:` indirme sınırı:** `25 MB` (64 KB parçalar halinde akışla yazılır).
- **Yerel HTTP indirme sınırı:** `250 MB`.
- **Yapıştırılan görsel sınırı:** `15 MB`; `> 2048px` boyutundaki görseller (GIF hariç) `2048px` boyutuna küçültülür (düşük RAM'li cihazlarda `1536px`, JPEG q90).
- **Dosya adı güvenliği:** RFC 5987 `filename*=...` çözümü, Unicode/RTL korur, dizin geçişi ve kontrol karakterlerini temizler, maks `120` karakter, `.tar.zst` uzantısını koruyarak ` (1)`..` (9999)` benzersiz ekleri ekler.
- **Sihirli bayt MIME onarımı:** PDF, PNG, JPEG, GIF, WebP, ZIP, ZST, GZIP, SVG, HTML algılar; gereksiz `.bin` uzantılarını temizler.
- **İndirme geri dönüş zinciri:** genel `Downloads/` (yazma izni varsa) → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`) → uygulama harici `Downloads/`.
- **Paylaşım Menüsü (`TermuxOpenReceiver.java`):** paylaşılan dosyaları `~/storage/shared/Download/AntigravityInbox/` (veya genel erişim yoksa `~/inbox/`) dizinine kaydeder. `ContentProvider`, files/storage altındaki kanonik yolları doğrular ve properties dosyaları için salt okunur erişim zorlar.

### Açılır Pencere WebView Güvenliği (`WebViewPopupHelper.kt`)
- `Browser` + `✕` çubuğuyla `%94 × %88` boyutunda; `allowFileAccess=false`, `allowContentAccess=false`, `MIXED_CONTENT_NEVER_ALLOW`, `; wv)` / `Version/4.0 ` dizelerini temizler.
- Güvenilen Hub URI'lerini ana WebView'a geri yönlendirir; `http`/`https`/`about` dışındaki şemaları engeller; OAuth/eklenti açılır pencerelerine izin verir (`linear.app`, `github.com`, `slack.com`, `notion.so`, `figma.com`, `vercel.com`, `gitlab.com`, `atlassian.com`, `jira.com`, `accounts.google.com`, `apis.google.com`).

---

## 6. Boşta Uyku, Uyandırma Kilitleri, Bildirimler, Kutucuklar ve Tema Senkronizasyonu

- **Boşta Uyku (`AntigravityBackgroundController.kt`):** `!isForeground && !isCustomHub && !isAgentBusy && hubAlive && away >= idle_sleep_minutes` (varsayılan `15 dk`) koşulu sağlandığında hem yerel Hub'ı **hem de** Xray proxy'yi durdurur. Yoklama sıklığı: uzak modda `60s`, ön planda boşta `30s` / meşgul `5s`, arka planda kapalıyken `60s`/`120s`, arka planda beklerken `min(60s, remaining)`.
- **Uyandırma Kilitleri (Wake Lock):** Otomatik WakeLock (`auto_cpu_wakelock`, varsayılan `true`) yalnızca ajan meşgulken `PARTIAL_WAKE_LOCK` + `WIFI_MODE_FULL_HIGH_PERF` tutar; Manuel WakeLock (`cpu_wakelock`, varsayılan `false`) bağımsızdır.
- **Bildirimler (`AntigravityNotifier.kt`):** tek kanal `antigravity_agent_done` (`IMPORTANCE_HIGH`, titreşim AÇIK); iş tamamlanması için `4402..4417` dönen ID'ler, oturum açma URL'leri için ID `4418` (anahtarları yok sayar).
- **Hızlı Ayarlar Kutucukları:**
  - `AntigravityTileService` (`Antigravity Hub`) — uygulamayı başlatır veya `ACTION_STOP_SERVICE` gönderir.
  - `AntigravityProxyTileService` (`Antigravity Proxy`) — Xray proxy'yi açar/kapatır (`startWithFailover`) veya çekirdek/profil eksikse Kontrol Merkezini açar.
- **Tema Senkronizasyonu (`HubThemeSnapshot.kt`):** `isDark` değerini `surfaceBg` parlaklığından (`<0.5`) türetir; kontrastı zorlar (birincil `>=7.0`, ikincil `>=4.5`, vurgu renk doygunluğu `>=35` geri dönüş `#3B82F6`).
- **Android 13+ Temalı Simge:** `ic_antigravity_monochrome.xml`, her iki uyarlanabilir simge XML'inde `<monochrome>` üzerinden bağlanmıştır.
- **Kaynak İzleyici:** uygulama PSS MB, Hub RSS MB (`/proc/<hub.pid>/status`), önbellekli `agy --version` (2s zaman aşımı).
