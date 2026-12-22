# 03 — V2Ray Proxy ve Uzak Hub

[← Arayüz, Kontrol Merkezi ve Terminal](02-UI-Control-Center-and-Terminal.md) | [Wiki Ana Sayfası](README.md) | [Sonraki: Hesaplar, Yedekleme ve Güncellemeler →](04-Accounts-Backup-and-Updates.md)

## Dahili V2Ray / Xray-Core Proxy (`VpnService` Yok)

**`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`** ve **`AntigravityProxyTileService.kt`** içinde uygulanmıştır.

Sistem VPN uygulamalarının aksine, proxy Android'in `VpnService` yuvasını kullanmadan **uygulamaya özel yerel bir Xray-core süreci** (`~/.agy_proxy/xray`) çalıştırır. Diğer uygulamalarınız ve sistem VPN'leriniz etkilenmeden çalışmaya devam eder.

### Desteklenen Protokoller ve Taşıma Katmanları
- **`VLESS`** — TCP, WebSocket (bağımsız WS `host` desteğiyle), gRPC, XHTTP, REALITY, TLS, IPv6.
- **`VMess`** — standart `vmess://` Base64 JSON yapılandırmaları.
- **`Trojan`** — TLS/WS/gRPC/TCP.
- **`Shadowsocks`** — standart ve SIP002 (parolalar içinde `@` desteklenir).
- **Ham Xray JSON** — özel Xray outbound veya tam JSON yapılandırmalarını doğrudan yapıştırın.

### `Xray-core v26.12.22+` Uyumluluğu
- `V2RayConfigBuilder`, 4 protokolün tamamında **düz outbound `settings`** üretir (eski `vnext`/`servers` sarmalayıcılarını kaldıran `Xray-core v26.12.22+` ile uyumludur).
- Eski özel JSON yapılandırmaları güvenli biçimde **otomatik olarak düzleştirilir** ve WebSocket `host` bağımsız olarak yazılır.
- İndirilen Xray arşivleri çıkartılmadan önce kaynak `SHA2-256` özet dosyalarına karşı doğrulanır.

### Profil Ekleme ve Yönetme
- **Tekil URI / Ham JSON:** `vless://`, `vmess://`, `trojan://`, `ss://` veya ham JSON yapıştırın.
- **QR Kod Tarama:** doğrudan kameradan tarayın.
- **Abonelik URL'leri:** `http://` ve `https://` destekler (yönlendirmeleri takip eder ve etkinse aktif proxy üzerinden geçer), hem **düz metin URI listelerini** hem de **Base64 kodlu** listeleri kabul eder.
  - En fazla **40 profil** (`MAX_PROFILES = 40`), otomatik yinelenen kaldırma ve tek bir şifrelenmiş Keystore toplu yazma işlemiyle kaydedilir.
  - Hızlı yeniden içe aktarma için son abonelik URL'sini hatırlar.
  - *Henüz desteklenmeyenler:* Clash/Mihomo YAML veya Sing-box JSON abonelikleri ya da otomatik arka plan yenileme.
- **Gecikme Testi ve Sıralama:** etkin/kayıtlı düğümleri test eder ve en düşük ping değerine göre sıralar.
- **Yaşam Döngüsü Güvenliği:** mutex korumalı başlatma/durdurma, yarış koşullarını (race condition) ve sahipsiz `xray` süreçlerini önler; Xray'in durdurulması ayrıca yedek geri yükleme öncesinde otomatik olarak zorlanır.

### Bölüm Bazlı Yönlendirme Anahtarları (`ProxyRoutingScope`)
Antigravity'nin yalnızca ihtiyacınız olan bölümlerini proxy üzerinden yönlendirin:
- **Hub (`hubEnabled`):** `agy --hub` sürecine proxy ortam değişkenlerini (`HTTP_PROXY`, `HTTPS_PROXY`, `ALL_PROXY`, `NO_PROXY`) iletir.
- **İndirmeler ve Güncellemeler (`downloadsEnabled`):** CLI yükleyicisini, Xray-core indiricisini ve `InAppUpdater` APK indirmelerini proxy üzerinden yönlendirir.
- **WebView (`webViewEnabled`):** AndroidX `ProxyController` aracılığıyla proxy ayarlarını yalnızca uygulamanın WebView bileşenine uygular.
- **Terminal (`terminalEnabled`):** yeni Dahili Terminal oturumlarında proxy ortam değişkenlerini dışa aktarır (varsayılan `false`).

`NO_PROXY` her zaman `localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16` adreslerini atlar.

### `armeabi-v7a` (`arm7`) Notu
`XTLS/Xray-core` şu anda yalnızca `Xray-android-arm64-v8a.zip` ve `Xray-android-amd64.zip` yayınlamaktadır (`android-arm32` zip yoktur); bu nedenle uygulama içi Xray proxy şimdilik `armeabi-v7a` cihazlarda kullanılamaz.

---

## Uzak / Özel Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

Tam ekran Android arayüzünü başka bir yerde — bilgisayarınızda, VPS'nizde, ev sunucunuzda veya Google Remote Control üzerinde — çalışan bir Hub'a bağlayın:
- **Yerel Hub (varsayılan):** telefon içindeki `http://localhost:4400`.
- **Google Remote Control:** `https://antigravity.google.com/` (yalnızca HTTPS, WebView içinde Google OAuth destekler).
- **Özel Uzak Hub:** LAN (`192.168.x.x:4400`), Tailscale IP/MagicDNS, ters proxy (`https://hub.example.com`) veya SSH tüneli (`http://localhost:4400`).
- **Kayıtlı Profiller:** birden fazla uzak Hub uç noktasını etiketleriyle saklayın ve tek dokunuşla geçiş yapın.
- **QR Eşleştirme:** bir Hub URL'sini doğrudan kameradan tarayın.
- **LAN Erişime Açma Anahtarı:** yerel Hub başlatılırken isteğe bağlı olarak `ANTIGRAVITY_CDE=true` ayarlar, böylece LAN'ınızdaki diğer cihazlar Hub'a ulaşabilir.
- **Kimlik Doğrulama ve SSL:** özel Google dışı Hub'lar için HTTP Basic Auth isteklerini ve kendinden imzalı HTTPS sertifikalarına yönelik açık oturum bazlı onay istemlerini destekler. HTTPS olmayan uzak URL'ler açık bir güvenlik uyarısı gösterir.
- **Tanılama Entegrasyonu:** aktif Uzak/Özel Hub durumu **Hub Günlüklerini Görüntüle** ve **Hata Raporları** içinde otomatik olarak yansıtılır.
