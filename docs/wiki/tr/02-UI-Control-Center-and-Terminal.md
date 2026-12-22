# 02 — Arayüz, Kontrol Merkezi ve Terminal

[← Mimari ve Kurulum](01-Architecture-and-Setup.md) | [Wiki Ana Sayfası](README.md) | [Sonraki: V2Ray Proxy ve Uzak Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

## Tam Ekran WebView ve JS Köprüsü

- **`AntigravityWebView.kt`:** Antigravity'nin tam ekran arayüzü, yenilemek için çekme (`SwipeRefreshLayout`), yakınlaştırma ayarları ve uçtan uca (edge-to-edge) yerleşim için ayarlanmış özel WebView.
- **`AntigravityJsBridge.kt`:** yalnızca güvenilir Hub kaynaklarında (`isTrustedHubUri`) JavaScript enjekte eder:
  - Yerel Android bildirimlerine iletilen ajan tamamlanma bildirimleri.
  - Üst çubuk Kontroller düğmesi enjeksiyonu ve yerel Kontrol Merkezi ile senkronizasyon.
  - Görsel yapıştırma köprüsü (`DataTransfer` / `ClipboardEvent`).
  - Sesten metne (STT) sorun giderme için dahili mikrofon test kartı (`MediaRecorder`).
  - Akıllı BiDi/RTL motoru ve isteğe bağlı Hub UI çevirisi (bkz. [Bölüm 05](05-Languages-Security-and-Diagnostics.md)).
- **`WebViewPopupHelper.kt`:** OAuth/eklenti açılır pencerelerini güvenli biçimde yönetir, harici alt çerçeveleri (subframe) kısıtlar, HTTP Basic Auth iletişim kutularını işler ve özel Hub kendinden imzalı SSL onaylarını (oturum bazlı) yönetir.
- **`AntigravityFileHelper.kt`:** `blob:`/`data:` Base64 akışlı indirmeler (25 MB sınırı), RFC 5987 dosya adı çözme, magic-byte MIME onarımı, üzerine yazmayan benzersiz dosya adları ve katı `isTrustedHubUri` kontrolleri dahil yerel dosya yükleme/indirme yönetimi.

## Kontrol Merkezi (`ControlCenterSheetController.kt`)

Canlı Hub renk paletinden (`HubThemeSnapshot.kt`) otomatik olarak temalandırılan akordeon tarzı bir alt paneldir. Bölümleri:
- **Hub ve Durum:** Hub çalışma durumu, ABI/RAM/sürüm bilgisi, Hub'ı Yeniden Başlat, Terminalde Aç, Hub Günlüklerini Görüntüle, Sansürlenmiş Tanılamayı Dışa Aktar.
- **Hesaplar:** çoklu hesap değiştirici, şifrelenmiş anlık görüntü ekleme/kaldırma, aktif e-posta, kota otomatik geçişi (failover).
- **V2Ray / Proxy:** profil seçici, abonelikler, QR tarama, ham JSON içe aktarma, gecikme testi, en hızlı düğüm sıralaması, bölüm bazlı yönlendirme anahtarları (`Hub`, `Downloads & Updates`, `WebView`, `Terminal`).
- **Uzak / Özel Hub:** Yerel Hub, Google Remote Control veya kayıtlı LAN/Tailscale/SSH-tüneli Hub'ları arasında geçiş.
- **Görünüm ve Deneyim:** Dil seçici (9 dil), Akıllı BiDi/RTL anahtarı, Kayan Hap modu, Yenilemek için Çekme anahtarı, WebView metin yakınlaştırması, Ekranı Açık Tut.
- **Güç ve Arka Plan:** CPU wake lock, yapılandırılabilir boşta Hub uyku zamanlayıcısı, arka plan bildirimleri.
- **Güvenlik ve Gizlilik:** Uygulama Kilidi (Biyometrik / PIN / 3×3 Desen), otomatik kilit süresi, Son Uygulamalar gizliliği (`FLAG_SECURE`), isteğe bağlı Bölge Uygunluğu Atlatma (açık feragatname ile), isteğe bağlı Şifrelenmiş Hata Raporlama anahtarı + **Hata Raporunu Önizle ve Gönder**.
- **Yedekleme ve Güncellemeler:** Tam/Seçmeli `.tar.zst` yedekleme ve geri yükleme, Son yedekleme göstergesi, Güncellemeleri Kontrol Et, Beta Güncelleme Kanalı anahtarı.

## Kayan Hap (`FloatingPillController.kt`)

- Sohbet ekranını kalabalıklaştırmadan **Kontrol Merkezi**, **Dahili Terminal** ve daraltma/genişletme işlemlerine anında erişim sağlayan şekil değiştiren, sürüklenebilir kayan hap (floating pill).
- WebView, Terminal, Açılış Ekranı (Splash) ve Uygulama Kilidi görünümleri arasında geçiş yaparken konumunu ve görünürlüğünü otomatik olarak ayarlar.

## Çok Sekmeli Dahili Terminal (`EmbeddedTerminalController.kt`)

- Uygulamadan ayrılmadan doğrudan Hub üzerinde gerçek Termux kabuk oturumları başlatır.
- **Çoklu sekme desteği:** birden fazla terminal oturumu oluşturun, geçiş yapın ve kapatın.
- **Hızlı eylemler:** **Yapıştır**, **Temizle** ve yazı tipi büyütme/küçültme kontrolleri.
- **Ek tuşlar satırı (`AntigravityKeyboardHandler.kt`):** `ESC`, `TAB`, yapışkan `CTRL` / `ALT`, yön tuşları ve yaygın geliştirici sembolleri.
- Proxy etkinken V2Ray / Proxy içindeki **Terminal** yönlendirme anahtarına uyar.

## Hızlı Ayarlar Kutucukları

- **`AntigravityTileService.kt`:** Android Hızlı Ayarlar panelinden doğrudan Antigravity'yi başlatın veya uygulamaya dönün.
- **`AntigravityProxyTileService.kt`:** uygulamayı açmadan Hızlı Ayarlar üzerinden uygulama içi Xray-core proxy'yi açıp kapatın.

## Paylaşım Menüsü Gelen Kutusu, Mikrofon ve Bildirimler

- **Paylaşım Menüsü (`TermuxOpenReceiver.java`):** herhangi bir Android uygulamasından dosya, metin veya görselleri doğrudan Antigravity'ye paylaşın (`~/inbox`, yedek konum `Download/AntigravityInbox`).
- **Mikrofon / Sesten Metne:** WebView, `RESOURCE_AUDIO_CAPTURE` iznini yalnızca güvenilir Hub kaynakları için ister ve Android'in çalışma zamanı `RECORD_AUDIO` izin istemini temiz şekilde iletir.
- **Bildirimler (`AntigravityNotifier.kt`):** arka plan ajan görevleri tamamlandığında ve güncelleme/durum uyarılarında Android bildirimleri gönderir.
- **Arka Plan ve Boşta Uyku (`AntigravityBackgroundController.kt`):** yapılandırılabilir boşta dakika sonrasında Hub uyku modunu, aktif görevler sırasında otomatik wake lock'ları ve pil optimizasyonu durumunu yönetir.
- **Ağ İzleyicisi (`AntigravityNetworkMonitor.kt`):** bağlantı değişikliklerini izler ve otomatik Hub/WebView yeniden bağlanma afişlerini tetikler.
- **Kaynak İzleyicisi (`AntigravityResourceMonitor.kt`):** uygulama PSS RAM, Hub RSS RAM ve CLI sürümünü ölçer (5s zaman aşımı + pipe boşaltma ile `probeBinaryVersion()`).

## Tema Senkronizasyonu ve Android 13+ Tek Renkli Simge

- **`HubThemeSnapshot.kt` & `AntigravityDialogHelper.kt`:** Kontrol Merkezi panellerinin ve iletişim kutularının kusursuz uyum sağlaması için Hub'dan açık/koyu renkleri çıkarır.
- **Android 13+ Temalı Simge:** `ic_antigravity_monochrome.xml`, her iki uyarlanabilir başlatıcı simge XML dosyasında `<monochrome>` üzerinden bağlanmıştır.
