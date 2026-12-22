# Android için Antigravity Wiki (Türkçe)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | **Türkçe** | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

**Antigravity for Android** (`com.agy.os`, güncel kaynak `v1.3.3-beta1` / `versionCode 144`, kararlı `v1.3.2` / `versionCode 143`) için **her alt sistem, ayar, dosya yolu, port, tercih anahtarı, limit, hata kodu ve uç durumu** kapsayan eksiksiz, kaynak kodla doğrulanmış teknik ve kullanıcı başvurusu.

![Antigravity Hub Arayüzü](../assets/tr/01-hub.webp)

## Bölümler

1. **[01 — Mimari ve Kurulum](01-Architecture-and-Setup.md)**
   Tam paket yapısı (`com.agy.os`), portlar (`4400`, `4401`, `20808`, `20809`), `LocalBridgeServer` API ve güvenliği, `start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`, `com.termux`→`com.agy.os` 3 katmanlı yama, soğuk başlatmadan boşta uykuya kadar tam yaşam döngüsü, APK çeşitleri, resmi ve deneysel `arm7` hibrit (`glibc 2.44` + `agy.va39` + 132 baytlık ELF probu), `x86_64` uyarısı ve Termux'tan geçiş.
2. **[02 — Arayüz, Kontrol Merkezi ve Terminal](02-UI-Control-Center-and-Terminal.md)**
   **7 Kontrol Merkezi akordeonu**nun tamamındaki her düğme, anahtar, kaydırıcı, özet, iletişim kutusu ve tercih anahtarı; Hızlı Eylemler çubuğu, Kayan Hap (Floating Pill) sürükleme/kenara yaslama/şekil değiştirme mekaniği, çok sekmeli dahili terminal (12 ek tuş, yazı tipi yakınlaştırma `16..56`), donanım klavye kısayolları, `AntigravityJsBridge` (`agent_bridge.js`, mikrofon test aracı, galeri eki, projelere kaydırma, akış devam ettirme koruması), dosya limitleri/sihirli baytlar/Paylaşım Menüsü gelen kutusu, boşta uyku, uyandırma kilitleri, bildirimler, Hızlı Ayarlar kutucukları ve tema senkronizasyonu.
3. **[03 — V2Ray Proxy ve Uzak Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Yerel Xray-core (`20808`/`20809`, `VpnService` yok), 4 URI protokolünün tamamı + aktarım katmanları + REALITY/XHTTP/gRPC/WS parametreleri, SHA2-256 indirme/içe aktarma akışı, `v26.12.22+` düz outbound otomatik düzleştirme, abonelik ayrıştırma limitleri (Base64/düz metin, `MAX_PROFILES=40`, 2 MiB sınırı, desteklenmeyenler), `ProxyRoutingScope` ortam değişkenleri ve WebView `ProxyController` kuralları, gecikme ve yük devretme (failover), Hızlı Ayarlar Proxy kutucuğu, `armeabi-v7a` uyarısı; ayrıca Uzak/Özel Hub URL kuralları, Google Remote Control, LAN QR eşleştirme (`ANTIGRAVITY_CDE=true`), Basic Auth, kendinden imzalı SSL ve şifresiz HTTP uyarıları.
4. **[04 — Hesaplar, Yedekleme ve Güncellemeler](04-Accounts-Backup-and-Updates.md)**
   Çoklu hesap anlık görüntü depolama (5 standart dosya + özyinelemeli keşif), `ResilientCredentialCipher` (`AGYENC1`/`AGYENC2` Keystore + yedek anahtar), kota aşımı yük devretme tetikleyicileri/bekleme süresi (`30m`), mutabakat (reconcile) mantığı, 3 `BackupMode` türünün tamamı (`FULL`, `PACKAGES_ONLY`, `CONFIG_PROJECTS`), `zstd 1.5.7` bayrakları ve TOCTOU SHA-256 kontrolü, atomik takas ve çökme kurtarma, `chmod 0755` onarımı, Termux taşıma (`libagy_patch.so` `--tar`/`--check-tar`), `InAppUpdater` izin listeleri ve `SHA256SUMS.txt` akışı, varlık önceliği, beta kanalı, ETag önbellekleme ve bölge uygunluğu atlatma.
5. **[05 — Diller, Güvenlik ve Tanılama](05-Languages-Security-and-Diagnostics.md)**
   9 dilin tamamı (`en`, `fa`, `ar`, `he`/`values-iw`, `es`, `ru`, `tr`, `hi`, `zh-CN`), metin ve JSON eşlik sayıları (`599`/`530`/`1018`), `persian_bidi.js` Vazirmatn `unicode-range` ve LTR kilitleme, Uygulama Kilidi (`BIOMETRIC`/`PIN`/`PATTERN`, 4–8 hane, 1000 turlu SHA-256, 5 deneme/30s bekleme, `FLAG_SECURE`), 14 `AndroidManifest` izninin tamamı, `network_security_config.xml`, eksiksiz şifrelenmiş Hata Raporlama şeması (`RSA-OAEP-256+A256GCM`, 12 sansürleme regex'inin tamamı, gürültü filtresi, parmak izi formülü, `v1.3.3-beta1` `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS`), bilinen arayüz tuhaflıkları/hataları ve adım adım sorun giderme.

## İlgili Bağlantılar
- [Ana README](../../../README.md)
- [Gizlilik ve Hata Raporlama Politikası](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [Tüm Wiki Dilleri](../README.md)
