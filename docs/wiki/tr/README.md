# Android için Antigravity Wiki (Türkçe)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | **Türkçe** | [हिन्दी](../hi/README.md) | [简体中文](../zh-CN/README.md)

**Google Antigravity (`agy`)** yazılımını Android üzerinde root veya PRoot olmadan yerel olarak çalıştıran resmi olmayan bağımsız Android uygulaması **Antigravity for Android** (`com.agy.os`) için tam dokümantasyon wiki'sine hoş geldiniz.

## Bölümler

1. **[01 — Mimari ve Kurulum](01-Architecture-and-Setup.md)**
   Dahili Termux ortamı, `agy --hub`, `start_hub.sh` ve `LocalBridgeServer` bileşenlerinin birlikte nasıl çalıştığı — ayrıca temiz kurulum, deneysel `arm7` hibrit desteği (64-bit çekirdek / 32-bit ROM) ve standart Termux'tan geçiş.
2. **[02 — Arayüz, Kontrol Merkezi ve Terminal](02-UI-Control-Center-and-Terminal.md)**
   Tam ekran WebView, `AntigravityJsBridge`, Kontrol Merkezi, şekil değiştiren Kayan Hap (Floating Pill), Hızlı Ayarlar kutucukları, çok sekmeli dahili terminal, Paylaşım Menüsü gelen kutusu, mikrofon/STT, bildirimler, boşta uyku modu ve Android 13+ tek renkli simge.
3. **[03 — V2Ray Proxy ve Uzak Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   Dahili Xray-core proxy (`VpnService` yok), desteklenen protokoller, `Xray-core v26.12.22+` düz outbound biçimi, abonelikler, QR tarama, bölüm bazlı yönlendirme anahtarları, gecikme testleri ve Uzak/LAN/Tailscale/SSH/Google Remote Control Hub'ları.
4. **[04 — Hesaplar, Yedekleme ve Güncellemeler](04-Accounts-Backup-and-Updates.md)**
   Şifrelenmiş çoklu hesap geçişi ve kota otomatik geçişi, çevrimdışı `.tar.zst` yedekleme ve geri yükleme (`zstd 1.5.7`), `SHA256SUMS.txt` doğrulamalı `InAppUpdater`, beta kanalı ve deneysel bölge uygunluğu atlatma.
5. **[05 — Diller, Güvenlik ve Tanılama](05-Languages-Security-and-Diagnostics.md)**
   Desteklenen 9 dilin tamamı, Akıllı BiDi/RTL motoru, Uygulama Kilidi (Biyometrik/PIN/Desen), güvenlik mimarisi, isteğe bağlı şifrelenmiş hata raporlama (`bugs.plazix.xyz`) ve yaygın sorun giderme adımları.

## İlgili Bağlantılar
- [Ana README](../../../README.md)
- [Gizlilik ve Hata Raporlama Politikası](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [Tüm Wiki Dilleri](../README.md)
