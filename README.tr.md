# Android için Antigravity

[English](README.md) | [فارسی](README.fa.md) | [العربية](README.ar.md) | [עברית](README.he.md) | [Español](README.es.md) | [Русский](README.ru.md) | **Türkçe** | [हिन्दी](README.hi.md) | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

**Google Antigravity (`agy`)** için resmi olmayan bağımsız bir Android uygulamasıdır. Termux Linux ortamını tek bir APK (`com.agy.os`) içinde paketler, root veya PRoot olmadan `agy --hub` sürecini yerel olarak çalıştırır ve Antigravity Web UI arayüzünü tam ekran WebView içinde açar.

> Google LLC veya Termux projesiyle herhangi bir bağlantısı yoktur.
>
> **Tam Dokümantasyon Wiki'si:** [Wiki'ye Göz At (9 Dil)](docs/wiki/README.md) · [Türkçe Wiki](docs/wiki/tr/README.md) · [English Wiki](docs/wiki/en/README.md)

## Önizleme

![Antigravity for Android UI Preview](docs/preview.png)

## Neler Dahil?

- **Bağımsız Linux ortamı (`com.agy.os`):** Termux bootstrap yapısını, ön plan hizmetini ve çok sekmeli terminali tek bir APK içinde sunar — standart Termux ile yan yana sorunsuz kurulur.
- **Tam Ekran Hub WebView + Uzak Hub'lar:** yerel `agy --hub` (`localhost:4400`) çalıştırır veya OAuth/eklenti açılır pencereleri, HTTP Basic Auth, kendinden imzalı SSL onayları, QR eşleştirme, mikrofon girişi ve yerel dosya yükleme/indirme (RFC 5987 + magic-byte MIME onarımı) desteğiyle Uzak/Özel Hub'lara (LAN, Tailscale, SSH tüneli, Google Remote Control) bağlanır.
- **Uygulama İçi V2Ray / Xray-core Proxy (`VpnService` Yok):** `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6), `VMess`, `Trojan` ve `Shadowsocks` (SIP002 dahil), düz metin/Base64 abonelik URL'leri (en fazla 40 profil), QR tarama, ham Xray JSON, gecikme testi ve en hızlı düğüm sıralaması, `Xray-core v26.12.22+` düz outbound uyumluluğu, bölüm bazlı yönlendirme anahtarları (Hub, İndirmeler ve Güncellemeler, WebView, Terminal) ve Hızlı Ayarlar Proxy kutucuğunu destekler.
- **9 Dil + Akıllı BiDi/RTL:** **English (`en`), فارسی (`fa`), العربية (`ar`), עברית (`he`), Español (`es`), Русский (`ru`), Türkçe (`tr`), हिन्दी (`hi`) ve 简体中文 (`zh-CN`)** dillerinde tam Android UI ve Hub UI çevirisi, çevrimdışı **Vazirmatn** yazı tipi ve kod blokları, diff'ler, JSON önizlemeleri ve terminaller için katı LTR kilidi.
- **Çoklu Hesap Geçişi ve Otomatik Geçiş (Failover):** şifrelenmiş Android Keystore kimlik bilgisi anlık görüntüleri ve kayıtlı hesaplar arasında otomatik kota dolumu geçişi.
- **Uygulama Kilidi ve Gizlilik:** Biyometrik, Sayısal PIN veya 3×3 Desen kilidi, yapılandırılabilir otomatik kilit gecikmesi ve Son Uygulamalar gizliliği (`FLAG_SECURE`).
- **Kontrol Merkezi ve Kayan Hap (Floating Pill):** Hub temasına otomatik uyum sağlayan akordeon Kontrol Merkezi, Hızlı Ayarlar kutucukları, boşta Hub uyku modu/otomatik wake lock, ajan tamamlanma bildirimleri ve Paylaşım Menüsü gelen kutusu (`~/inbox` veya `Download/AntigravityInbox`).
- **Çok Sekmeli Dahili Terminal:** Yapıştır/Temizle eylemleri, ek tuşlar (`ESC`, `TAB`, yapışkan `CTRL`/`ALT`, yön tuşları, semboller) ve yazı tipi yakınlaştırma kontrolleri.
- **Çevrimdışı Yedekleme ve Termux Taşıma:** seçmeli veya tam `.tar.zst` yedeklemeleri, `zstd -t` bütünlük doğrulaması, `0755` izin onarımıyla geri yükleme ve standart Termux kurulumlarını taşıma için yerleşik `zstd 1.5.7`.
- **Uygulama İçi Güncelleyici:** sabitlenmiş GitHub sürüm URL'leri, `SHA256SUMS.txt` doğrulaması, isteğe bağlı beta kanalı ve Linux ortamınızı koruyan hafif `lite` güncellemeleri.
- **İsteğe Bağlı Şifrelenmiş Hata Raporlama:** kesinlikle **varsayılan olarak kapalıdır**, tek seferlik sorar, anahtarlarla özelleştirilebilen birebir JSON önizlemesi, kapsamlı veri sansürleme ve `RSA-OAEP-256 + AES-256-GCM` şifrelemesi (`https://bugs.plazix.xyz/v1/report`, IP kaydı yok, 14 gün sonra otomatik silme). Bkz. [`docs/PRIVACY.md`](docs/PRIVACY.md).
- **Android 13+ Temalı Simge:** tek renkli uyarlanabilir başlatıcı simgesi desteği.
- **Deneysel `arm7` Hibrit Desteği:** **64-bit AArch64 çekirdekli ve 32-bit Android ROM'lu** (`zygote32` / `armv8l`) bütçe dostu telefonlar için yalıtılmış `glibc 2.44` + `agy.va39` kullanan `armeabi-v7a` APK.

## Kurulum

### Temiz Kurulum
1. [Releases](https://github.com/MasterPieceZez/antigravity-android/releases) sayfasından doğru APK'yı indirin:
   - **Standart 64-bit telefonlar:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (önerilen)
   - **x86_64 emülatörler / Chromebook'lar:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **Deneysel 32-bit ROM + 64-bit çekirdekli telefonlar (ör. Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (bkz. [Mimari ve Kurulum Wiki](docs/wiki/tr/01-Architecture-and-Setup.md))
   - **Yerinde uygulama güncellemesi (ortamınızı korur):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. Uygulamayı açın, istenirse isteğe bağlı izinleri verin ve **Install Antigravity Automatically** (Antigravity'yi Otomatik Kur) seçeneğine dokunun.

### Mevcut Termux Kurulumundan Taşıma
Mevcut Termux uygulamanızda şu komutu çalıştırın:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Ardından Antigravity'yi açın ve **Import Backup / Port Termux (.tar.zst)** seçeneğini belirleyin. Arşiv yolları otomatik olarak `com.agy.os` hedefine yeniden eşlenir.

## Dokümantasyon Wiki'si

| Konu | Açıklama |
|---|---|
| [Wiki Ana Sayfası](docs/wiki/tr/README.md) | Genel bakış ve hızlı gezinme |
| [01 — Mimari ve Kurulum](docs/wiki/tr/01-Architecture-and-Setup.md) | İç yapı, `com.agy.os`, temiz kurulum, `arm7` hibrit, Termux taşıma |
| [02 — Arayüz, Kontrol Merkezi ve Terminal](docs/wiki/tr/02-UI-Control-Center-and-Terminal.md) | WebView, Kontrol Merkezi, Kayan Hap, Terminal, kutucuklar, bildirimler |
| [03 — V2Ray Proxy ve Uzak Hub](docs/wiki/tr/03-V2Ray-Proxy-and-Remote-Hub.md) | Xray-core proxy, yönlendirme anahtarları, abonelikler, LAN/Tailscale/SSH Hub'ları |
| [04 — Hesaplar, Yedekleme ve Güncellemeler](docs/wiki/tr/04-Accounts-Backup-and-Updates.md) | Çoklu hesap Keystore, `.tar.zst` yedekleme/geri yükleme, `InAppUpdater` |
| [05 — Diller, Güvenlik ve Tanılama](docs/wiki/tr/05-Languages-Security-and-Diagnostics.md) | 9 yerel dil, RTL/BiDi, Uygulama Kilidi, şifrelenmiş hata raporlama, sorun giderme |

## Güvenlik Notları
- `127.0.0.1:4401` üzerindeki yerel köprü (local bridge) `Origin` başlıklarını doğrular ve `~/.agy_bridge/bridge.token` (`0600`) konumunda kurulum başına rastgele bir belirteç (token) gerektirir.
- `network_security_config.xml`, Google Remote Control, OAuth ve GitHub alan adları için HTTPS zorunlu kılarken `localhost`/`127.0.0.1` ve kullanıcı tarafından yapılandırılan LAN/Tailscale/SSH Hub'ları için HTTP'ye izin verir (HTTPS olmayan uzak URL'ler için uygulama içi uyarı gösterir). WebView `file://` erişimi devre dışıdır.
- İsteğe bağlı hata raporlama **varsayılan olarak kapalıdır**, göndermeden önce önizlenebilir, kapsamlı şekilde sansürlenir ve uçtan uca şifrelenir (`RSA-OAEP-256 + AES-256-GCM`). Bkz. [`docs/PRIVACY.md`](docs/PRIVACY.md).

## Destek ve Bağışlar

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **Ağ:** TON (The Open Network)
- **Varlık:** Gram (`GRAM`)
- **Cüzdan Adresi:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## Lisans
- **GPL-3.0**, [termux/termux-app](https://github.com/termux/termux-app) projesinden çatallanmıştır (forked).
- Yapay zeka desteğiyle geliştirilmiş ve gerçek donanımlarda test edilmiştir (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36 ve `arm7` hibrit referans cihazı Samsung Galaxy A13 `SM-A137F`).
