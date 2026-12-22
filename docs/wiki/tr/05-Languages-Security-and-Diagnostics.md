# 05 — Diller, Güvenlik ve Tanılama

[← Hesaplar, Yedekleme ve Güncellemeler](04-Accounts-Backup-and-Updates.md) | [Wiki Ana Sayfası](README.md)

## 9 Dil ve Akıllı BiDi/RTL Motoru

**`AntigravityLocaleHelper.kt`** ve **`AntigravityJsBridge.kt`** içinde uygulanmıştır.

### Desteklenen Diller
- **English** (`en`) — varsayılan LTR
- **Persian / فارسی** (`fa`) — RTL
- **Arabic / العربية** (`ar`) — RTL
- **Hebrew / עברית** (`he`, Android kaynak klasörü `values-iw`) — RTL
- **Spanish / Español** (`es`) — LTR
- **Russian / Русский** (`ru`) — LTR
- **Turkish / Türkçe** (`tr`) — LTR
- **Hindi / हिन्दी** (`hi`) — LTR
- **Simplified Chinese / 简体中文** (`zh-CN`) — LTR

### Özellikler
- **Tam eşitlik:** 430+ Android uygulama dizesi + 58 temel `agy_*` dizesi + **1.018 Hub UI dizesi**; çevrilen 8 yerel dilin tamamında sıfır biçim yer tutucu (format-placeholder) uyumsuzluğuyla doğrulanmıştır.
- **Çalışma zamanı ilerleme yerelleştirmesi:** Yedekleme ve Geri Yükleme, Xray-core indiricisi, Uygulama İçi Güncelleyici ve Hata Raporlama iletişim kutularının tümü yerelleştirilmiştir.
- **Anında `document-start` Akıllı BiDi/RTL:** varsayılan olarak AÇIKTIR, İngilizce ve eş aralıklı (monospace) tipografinin bozulmaması için Farsça/Arapça Unicode aralıklarıyla sınırlandırılmış çevrimdışı **Vazirmatn** yazı tipini enjekte eder.
- **Katı LTR kilidi:** kod blokları, diff'ler, terminaller ve Hata Raporu JSON önizlemeleri (`TEXT_DIRECTION_LTR` + `Gravity.START`) Farsça, Arapça ve İbranice'de bile net ve sola hizalı kalır.

---

## Uygulama Kilidi ve Güvenlik Mimarisi

**`AntigravityLockController.kt`**, **`AntigravityLockStore.kt`** ve **`PatternLockView.kt`** içinde uygulanmıştır.

### Uygulama Kilidi
- **3 kilit açma yöntemi:** Android **Biyometrik**, **Sayısal PIN** veya **3×3 Desen**.
- Arka plandan dönerken **yapılandırılabilir otomatik kilit gecikmesi**.
- **Son Uygulamalar gizliliği (`FLAG_SECURE`):** Android uygulama değiştiricide hassas sohbet/terminal içeriklerini gizler.

### Sertleştirme Kuralları
- **Yerel Köprü Kimlik Doğrulaması (`LocalBridgeServer.kt`):** `127.0.0.1:4401` adresine bağlıdır, `Origin` doğrulaması yapar ve kurulum başına 32 baytlık rastgele belirteç (`~/.agy_bridge/bridge.token`, izin `0600`) gerektirir.
- **Ağ Güvenliği (`network_security_config.xml`):** `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com` ve `api.github.com` için HTTPS'i zorunlu kılar. `localhost`/`127.0.0.1` ve kullanıcı tarafından yapılandırılan LAN/Tailscale/SSH Hub'ları için HTTP'ye izin verir.
- **WebView Yalıtımı:** `file://` erişimi devre dışıdır; JS köprüsü ve dosya/mikrofon izinleri kesinlikle `isTrustedHubUri` kaynaklarıyla sınırlandırılmıştır.
- **Şifrelenmiş Depolama:** proxy profilleri, hesap anlık görüntüleri ve kilit gizli bilgileri Android Keystore şifrelemesi (`ResilientCredentialCipher`) kullanır.
- **Günlük Sansürleme (`AntigravityLogRedactor.kt`):** proxy URI'larını, belirteçleri, API anahtarlarını, çerezleri, URL'leri, IPv4 adreslerini, e-postaları ve özel dosya yollarını temizler.

---

## İsteğe Bağlı Şifrelenmiş Hata Raporlama (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

Tam politikayı **[`docs/PRIVACY.md`](../../PRIVACY.md)** dosyasında bulabilirsiniz.

- **Kesinlikle varsayılan olarak KAPALIDIR** — güncellemeden sonraki ilk açılışta bir kez sorar ve bir daha rahatsız etmez.
- **Şeffaf JSON önizlemesi:** göndermeden önce birebir sansürlenmiş JSON'u gösterir; **cihaz modeli** ve **günlükler** için anahtarların yanı sıra isteğe bağlı kullanıcı notu alanı sunar.
- **Uçtan uca şifreleme:** gzip + **`RSA-OAEP-256 + AES-256-GCM`** ile HTTPS üzerinden `https://bugs.plazix.xyz/v1/report` adresine gönderilir (çalışıyorsa yerel Xray proxy üzerinden yönlendirilir).
- **IP kaydı yok ve otomatik silme:** alıcı sunucu hiçbir IP veya erişim günlüğü saklamaz; raporlar **14 gün** sonra otomatik olarak silinir.

### Yakalanan Tanılama Bölümleri (Günlükler Anahtarı İşaretlendiğinde)
- **`=== diagnostics ===`:** `SUPPORTED_ABIS`, `is64bit`, donanım/kart/SoC, `uname -a`, WebView paketi/sürümü/versionCode, RAM (`totalMB`/`availMB`/`lowMem`), uygulama yığını (heap) ve boş disk alanı, etkin ağ + VPN taşıma mantıksal değeri, proxy yönlendirme kapsamı, Hub süreci `VmRSS`/`VmSize`/`Threads` ve `arm7` hibrit kontrolleri (`k64`, `glibc`, `agy.va39`).
- **`=== hub_probe ===`:** `4400` bağlantı noktası kontrolü, temizlenmiş `parsedHubUrl`, `127.0.0.1:4400` ve `localhost:4400` için canlı HTTP yoklamaları (`/` ve `/main.js`, identity + gzip — durum, bayt sayısı, zamanlama) ve en son DOM yoklaması.
- **`=== webview_events ===`:** erken `DOCUMENT_START_SCRIPT` kancası (`window.onerror`, `unhandledrejection`, başarısız `<script>`/`<link>` etiketleri), `JS_ERR`/`JS_WARN` konsol olayları, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `PAGE_START`/`PAGE_DONE`, `RENDER_GONE` (`rendererPriorityAtExit` dahil) ve salt okunur DOM/ResourceTiming yoklamaları (`t+2s`, `t+7s`: `rootLen`, `readyState`, `hasHashTok`, `/main.js` zamanlaması/baytları, JS yığını `usedMB`/`limitMB`).
- **Günlük sonları (log tails):** `agy.log`, `agy.log.prev`, `xray.log`, `install.log` (toplamda en fazla `240` sansürlenmiş satır).

**Asla gönderilmez:** e-postalar, OAuth belirteçleri, çerezler, `#t=` Hub belirteçleri, proxy yapılandırmaları, abonelik URL'leri, terminal geçmişi, sohbet metni, proje dosyaları, donanım kimlikleri veya IP adresleri.

---

## Sorun Giderme

- **Hub Terminalde başlıyor ancak WebView boş koyu ekran kalıyor:**
  1. VPN/FakeIP ayarlarını kontrol edin (VPN'i kısa süreli kapatmayı veya `127.0.0.1:4400/#t=...` açmayı deneyin).
  2. Dahili Terminal içinde `curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js` komutunu test edin (beklenen: `200 15879908 ...`).
  3. Ağır arka plan uygulamalarını/sekmelerini kapatın (düşük RAM, ~16 MB `main.js` paketini ayrıştırırken WebView oluşturucusunu sonlandırabilir).
  4. `webview_events` + `hub_probe` verilerinin tam hatayı saptaması için **`v1.3.3-beta1+`** üzerinde sansürlenmiş bir Hata Raporu gönderin.
- **`arm7` kurulumu 32-bit çekirdeğin desteklenmediğini söylüyor:** telefonunuzda 32-bit Linux çekirdeği veya gerçek 32-bit işlemci (`armv7l`) vardır. Yerel `agy.va39`, 64-bit AArch64 çekirdek olmadan çalıştırılamaz.
- **`arm7` `132` (`SIGILL`) koduyla çıkıyor:** işlemciniz `agy.va39` için gerekli ARMv8.1+ LSE atomiklerinden yoksundur.
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** `$PREFIX/etc/hosts` ve (`arm7` üzerinde) `$PREFIX/glibc/etc/hosts` dosyalarının `127.0.0.1 localhost` ve `::1 localhost` içerdiğinden emin olun.
- **Xray-core eski özel JSON ile başarısız oluyor:** `V2RayConfigBuilder` aracının outbound `settings` bölümünü `Xray-core v26.12.22+` için otomatik düzleştirmesi amacıyla profili güncelleyin veya yeniden içe aktarın.
- **`x86_64` emülatörde `android_amd64` CLI ikili dosyası yok:** bu beklenen bir durumdur (Google yalnızca `android_arm64` ve `linux_amd64` yayınlar). Uygulamayı bir ana makine `agy --hub` sunucusuna yönlendirmek için **Remote / Custom Hub** kullanın.
