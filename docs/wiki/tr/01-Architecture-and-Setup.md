# 01 — Mimari ve Kurulum

[← Wiki Ana Sayfası](README.md) | [Sonraki: Arayüz, Kontrol Merkezi ve Terminal →](02-UI-Control-Center-and-Terminal.md)

## Üst Düzey Mimari

Antigravity for Android, kendi Android uygulama kimliğini (`com.agy.os`) kullanarak Termux uyumlu eksiksiz bir Linux ortamını tek bir APK içinde paketler; bu sayede standart Termux (`com.termux`) ile yan yana sorunsuz şekilde kurulabilir.

### Temel Bileşenler
- **`AntigravityMainActivity.kt`:** Hub WebView, açılış ekranı (splash), ilk kurulum (onboarding), terminal katmanı, Kayan Hap, Uygulama Kilidi katmanı ve yaşam döngüsü olaylarını yöneten ana tam ekran etkinlik.
- **`AntigravityEngine.kt`:** dosya yollarını (`FILES_DIR`, `PREFIX_DIR`, `HOME_DIR`, `BRIDGE_DIR`), bootstrap hazırlığını, otomatik CLI kurulumunu, Hub başlatma/yeniden başlatma/yoklama işlemlerini, tanılamayı, GitHub sürüm kontrollerini ve herkese açık duyuruları yönetir.
- **`AntigravityHubViewModel.kt`:** arayüz aşamalarını (`Initializing`, `SetupPermissions`, `Onboarding`, `Booting`, `Running`, `Error`) ve WebView oluşturucu (renderer) çökme kurtarma sürecini takip eder.
- **`LocalBridgeServer.kt`:** yerel durum/bildirim/kontrol eylemleri için kesinlikle `127.0.0.1:4401` adresine bağlı hafif yerel HTTP köprüsü. `Origin` kontrolleri ve kurulum başına benzersiz bir belirteçle (`~/.agy_bridge/bridge.token`, izin `0600`) korunur.
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** gömülü Linux bootstrap çıkartma işlemi, ön plan hizmeti, wake lock yönetimi ve terminal oturumları.
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** kilit dizini (`~/.agy_bridge/hub.lock`), `stdbuf -oL -eL`, `setsid`/`nohup`, günlük döndürme (`agy.log` / `agy.log.prev`), `localhost` hosts onarımı ve `~/storage/shared` sembolik bağlantı kurulumu kullanan sıralı Hub başlatıcı.
- **`SplashWebViewController.kt`:** önyükleme veya kurulum sırasında gösterilen çevrimdışı animasyonlu yükleme ekranı.
- **`ShizukuHelper.kt` & `RunCommandService.java`:** Termux'tan devralınan/uyarlanan isteğe bağlı yardımcı entegrasyonlar.

### Cihaz Üzerindeki Temel Yollar
- Uygulama dosyaları kökü: `/data/data/com.agy.os/files`
- Linux öneki (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- Kullanıcı ev dizini (`$HOME`): `/data/data/com.agy.os/files/home`
- Resmi CLI ikili dosyası (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- Hibrit `arm7` CLI ikili dosyası ve yükleyicisi: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + `~/.local/bin/agy` konumunda 2 aşamalı başlatıcı
- Köprü durumu ve günlükler: `~/.agy_bridge/` (`agy.log`, `agy.log.prev`, `install.log`, `hub.url`, `hub.pid`, `bridge.token`)
- Yerel proxy dizini: `~/.agy_proxy/` (`xray`, yapılandırma, günlükler)
- Paylaşım gelen kutusu: `~/inbox` (yedek konum `Download/AntigravityInbox`)

### Yerel Bağlantı Noktaları (Portlar)
- **`127.0.0.1:4400` / `localhost:4400`:** `agy --hub --hub-port=4400` Web UI ve API sunucusu.
- **`127.0.0.1:4401`:** `LocalBridgeServer` yerel köprüsü.
- **`127.0.0.1:10808` / `10809` (proxy etkinken varsayılan):** yerel Xray-core SOCKS5 / HTTP gelen bağlantısı (inbound).

### Neden `targetSdkVersion=28`?
Uygulama, Android 10+ W^X kısıtlamalarının yerel Termux ikili dosyalarını engellemesi olmadan uygulamaya özel depolamada (`$PREFIX/bin`, `~/.local/bin`) tutulan çalıştırılabilir dosyaların doğrudan yürütülebilmesi için Android 9'u (`targetSdkVersion=28`, `minSdkVersion=24`, `compileSdkVersion=36`) hedefler.

---

## APK Çeşitleri ve Desteklenen ABI'lar

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Modern 64-bit ARM telefonlar için önerilir.
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — `x86_64` Android emülatörleri, ChromeOS ve Linux konteynerleri için.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — **64-bit işlemci + 64-bit AArch64 çekirdekli ancak 32-bit Android ROM** (`zygote32` / `armv8l`) çalıştıran bütçe dostu cihazlar için **deneysel `arm7` hibrit** derlemesi.
- **`AntigravityStandalone-v<ver>-universal.apk`** — Tüm ABI'ları tek APK'da birleştirir (daha büyük indirme boyutu).
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — Gömülü Termux bootstrap içermeyen küçük (~5 MB) yerinde güncelleyici; kurulu Linux ortamınızı ve dosyalarınızı korur.

---

## Temiz Kurulum

1. [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases) sayfasından uygun APK'yı indirin.
2. Antigravity'yi kurun ve açın.
3. İstenirse isteğe bağlı izinleri verin (Bildirimler, Pil Optimizasyonu muafiyeti, Tüm Dosyalara Erişim — indirmeler ve paylaşımlar ayrıca MediaStore / `~/inbox` konumuna geri düşebilir).
4. **Install Antigravity Automatically** seçeneğine dokunun.
   - **`arm64-v8a` / `x86_64` üzerinde:** Google'ın resmi `https://antigravity.google/cli/install.sh` betiğini canlı yüzde (`%`) ve aktarım hızı göstergesiyle indirir ve çalıştırır.
   - Not: Google'ın otomatik güncelleyicisi `android_amd64.json` yayınlamaz; bu nedenle `x86_64` emülatörlerde **Remote / Custom Hub** üzerinden harici/ana makine `agy --hub` sunucusuna bağlanabilirsiniz.
5. Kurulum tamamlandığında uygulama `start_hub.sh` betiğini çalıştırır, `http://127.0.0.1:4400/` adresini yoklar, `agy.log` içinden `#t=<token>` URL'sini ayrıştırır ve Web UI'ı otomatik olarak açar.

---

## Deneysel `arm7` Hibrit Modu (64-bit Çekirdek / 32-bit ROM)

Birçok bütçe dostu telefon (ör. Android 11–14 çalıştıran Samsung Galaxy A03/A04/A12/A13, belirli Helio G35/G80/G85, Unisoc, Redmi/Realme/Moto E ve G modelleri) **64-bit işlemci ve 64-bit Linux çekirdeğiyle** gelir ancak **32-bit Android ROM (`armeabi-v7a`, `/system/bin/linker64` yok)** çalıştırır.

### Uyumluluk Matrisi
- **Desteklenen:** 64-bit AArch64 çekirdek + 32-bit ROM (`armv8l`) + **ARMv8.1+ LSE atomikleri**.
  - Gerçek **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14)** cihazında `CLI 1.6.2 / Server 2.42.0` çalıştırarak doğrulanmıştır.
- **Desteklenmeyen:** gerçek 32-bit işlemciler (`armv7l`), **32-bit çekirdek** çalıştıran 64-bit işlemciler veya LSE atomiklerinden yoksun işlemciler (`SIGILL`).

### Hibrit Mod Nasıl Çalışır?
1. Kurulumdan önce `AntigravityEngine.isAarch64KernelCapable()`, **132 baytlık statik bir AArch64 `exit(42)` ELF yoklaması** çalıştırır. `42` döndürmezse kurulum net bir açıklamayla güvenli şekilde durur.
2. Kurulum sırasında **>= 600 MB boş dahili depolama alanı** gerekir.
3. `packages-cf.termux.dev` adresinden resmi **Termux `glibc 2.44` (`aarch64`)** paketini (SHA-256 doğrulamalı) indirir, `$PREFIX/glibc` dizinine açar, gereksiz `include`/`share/i18n`/`share/locale` dosyalarını temizler, yerinde `com.termux` → `com.agy.os` yaması yapar ve `etc/hosts`, `etc/nsswitch.conf`, `etc/host.conf` ile `etc/resolv.conf` dosyalarını oluşturur.
4. `wallentx/antigravity-cli-termux` kaynağından `agy.va39` dosyasını `$PREFIX/bin/agy.va39` konumuna indirir (`.bak` geri alma ve `--version` doğrulamasıyla; `132` çıkış kodu eksik LSE atomiklerini bildirir).
5. `~/.local/bin/agy` konumunda (`$PREFIX/bin/agy` üzerinde sembolik bağlantılı) **2 aşamalı temiz-exec başlatıcısı** oluşturur; bu başlatıcı `LD_PRELOAD` ve `LD_LIBRARY_PATH` değişkenlerini temizler, 32-bit `libtermux-exec.so` kütüphanesini bellekten atmak için `$PREFIX/bin/sh` yeniden yürütür, `GODEBUG=netdns=cgo` ile `SSL_CERT_FILE` ayarlar ve `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39` komutunu çalıştırır.
6. `agy` uygulamasının 2 aşamalı başlatıcının üzerine yazmaması için `AGY_CLI_DISABLE_AUTO_UPDATE=1` ayarlar.
7. Güncel sınırlama: XTLS bir `android-arm32` ikili dosyası yayınlamadığı için dahili Xray-core proxy henüz `armeabi-v7a` üzerinde kullanılamaz.

---

## Standart Termux'tan Geçiş

Mevcut standart Termux uygulamanızda:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Ardından Antigravity'yi açın ve **Import Backup / Port Termux (.tar.zst)** seçeneğini belirleyin. Geri yükleme sırasında dahili yollar otomatik olarak `com.termux` konumundan `com.agy.os` konumuna yeniden eşlenir.
