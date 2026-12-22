# 01 — Mimari ve Kurulum (Tam Başvuru)

[← Wiki Ana Sayfa](README.md) | [Sonraki: Arayüz, Kontrol Merkezi ve Terminal →](02-UI-Control-Center-and-Terminal.md)

![Antigravity Hub Arayüzü](../assets/tr/01-hub.webp)

## 1. Temel Kimlik, SDK Hedefleri ve Derleme Yapılandırması

- **Uygulama Kimliği / `sharedUserId`:** `com.agy.os` (standart Termux `com.termux` ile çakışmadan yan yana kurulur)
- **SDK düzeyleri (`gradle.properties`):** `minSdkVersion=24` (Android 7.0), **`targetSdkVersion=28`** (Android 9 — uygulama içi özel depolamadaki yürütülebilir dosyaların Android 10+ W^X `linker` kısıtlamaları olmadan doğrudan çalışması için gereklidir), `compileSdkVersion=36`, `ndkVersion=29.0.14206865`
- **Gradle ayarları:** `org.gradle.jvmargs=-Xmx3072M`, `parallel=true`, `caching=true`, `android.useAndroidX=true`, `markwonVersion=4.6.2`
- **ABI filtreleri ve bölmeleri (`app/build.gradle`):** `arm64-v8a`, `x86_64`, `armeabi-v7a`, ayrıca `universalApk true` (`-PagyLiteUpdate=true` verildiğinde bölmeler devre dışı bırakılır)
- **Yerel (native) paketleme:** `jniLibs.useLegacyPackaging = true`, `ndkBuild` ile `libtermux-bootstrap.so` derlenir (`termux-bootstrap-zip.S`, `bootstrap-aarch64.zip`, `bootstrap-x86_64.zip` veya `bootstrap-arm.zip` arşivlerini gömer; lite derlemeler 1 baytlık bir stub üretir)
- **Dahili yerel CLI araçları:**
  - `libzstd_cli.so` — çapraz derlenmiş `zstd 1.5.7` (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`, `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — `tools/agy_patch.c` dosyasından derlenir (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **Release derlemesi:** `minifyEnabled true`, `shrinkResources true`, V1+V2+V3 imzalama (`AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD` üzerinden)

### Kaynak Bootstrap Arşivleri (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. Cihaz Üzerindeki Tam Dosya Yolları ve Portlar

### Yerel Portlar
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** `agy --hub --hub-port=4400` Web arayüzü ve API sunucusu
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** `LocalBridgeServer` yerel HTTP köprüsü
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** Xray-core SOCKS5 inbound (`auth: "noauth"`, `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** Xray-core HTTP inbound

### Dosyalar ve Dizinler (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (`arm64-v8a`/`x86_64` üzerinde resmi ikili dosya; hibrit `arm7` üzerinde 2 aşamalı başlatıcı)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (hibrit `arm7` gerçek ikili dosyası; `$PREFIX/bin/agy → $HOME/.local/bin/agy` sembolik bağı ile bağlı)
- `GLIBC_DIR`: `$PREFIX/glibc` (yükleyici `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, işaretleyici `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- `$BRIDGE_DIR` içindeki günlükler ve çalışma zamanı durumu: `agy.log` (`agy.log.prev` olarak döndürülür), `install.log`, `hub.url` (`0600`), `hub.pid`, `bridge.token` (`0600`, 32 rastgele bayt = 64 hex karakter), `pending_notify.json`, `pending_open_url`, `hub.lock/pid`
- Köprü betikleri: `$BRIDGE_DIR/start_hub.sh`, `$BRIDGE_DIR/dpkg_wrap.sh`, `$BRIDGE_DIR/agy_patch` (`libagy_patch.so` dosyasının sembolik bağı veya kopyası, `0755`), `$HOME/.local/bin/xdg-open` (`0755`)
- APT/dpkg kancası: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`, `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (orijinal dosya `$PREFIX/bin/dpkg.real` konumunda saklanır)
- Varsayılan Hub yapılandırması (`$HOME/.gemini/config/config.json`, `0600`, **yalnızca** temiz kurulumda oluşturulur): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`, `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`, `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`, `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`, `enableTerminalSandbox=false`, `permissionGrantsV2Migrated=true`
- Hesaplar dizini: `$BRIDGE_DIR/accounts/` (`0700`)
- Proxy dizini: `$HOME/.agy_proxy/` (`xray`, `config.json`, `xray.log`, `xray.pid`, `version`, `geoip.dat`, `geosite.dat`)
- Depolama sembolik bağı: `$HOME/storage/shared` → `/storage/emulated/0`
- Paylaşım gelen kutusu: `$HOME/inbox` (veya genel İndirilenler erişimiyle `<Downloads>/AntigravityInbox`)
- `$PREFIX/tmp/` altındaki geçici kurulum dizinleri: `agy_a64_probe_<pid>`, `agy_glibc_setup`, `agy_arm7_upd`, `agy_curl_wrap`, `agy_install.sh`, `agydpkg.XXXXXX`

---

## 3. Ortam Değişkenleri ve Dahili Köprü Betikleri

### `buildTermuxEnv()`
- `PREFIX`, `HOME`, `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`, `TMPDIR="$PREFIX/tmp"`, `TERM="xterm-256color"`, `LANG="en_US.UTF-8"`, `AGY_ENABLE_HUB="1"`, `AGY_CLI_DISABLE_AUTO_UPDATE="1"`, `BROWSER="$HOME/.local/bin/xdg-open"`, `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (varsa)
- `startHubAndBridge()` tarafından eklenenler: `ANTIGRAVITY_CDE="true"` (`expose_hub_lan` açıkken), `AGY_FORCE_RESTART="1"` (zorunlu yeniden başlatmada), ayrıca Hub yönlendirmesi açıkken Xray proxy değişkenleri.
- `start_hub.sh` tarafından eklenen: `RES_OPTIONS="attempts:2 timeout:2"`.
- Kurulum betikleri tarafından eklenenler: `DEBIAN_FRONTEND=noninteractive`, `APT_LISTCHANGES_FRONTEND=none`.

### `app/src/main/assets/agy_bridge/` (3 Betik)
1. **`start_hub.sh`:** `$PREFIX/etc/hosts` içinde `127.0.0.1 localhost` ve `::1 localhost ip6-localhost` kayıtlarının bulunmasını sağlar; `~/storage/shared` bağını oluşturur; eski `bridge_server.py` sürecini sonlandırır; atomik `mkdir` kilidi `$BRIDGE_DIR/hub.lock` edinir (15 deneme × `0.2s` = `3s`; ölü PID veya `5s`'den eski boş PID dosyası varsa bayat sayılır); zombi PID'leri (`/proc/$p/stat` içinde `Z`) yok sayar; `agy.log` → `agy.log.prev` rotasyonunu yapar; `AGY_FORCE_RESTART=1` durumunu işler (`1s` SIGTERM beklemesi, ardından SIGKILL); `agy --hub --hub-port=4400` komutunu `stdbuf -oL -eL` + `setsid`/`nohup` ile başlatır ve `hub.pid` dosyasına yazar.
2. **`xdg-open`:** yalnızca `http://`/`https://` URL'lerini kabul eder, `$BRIDGE_DIR/pending_open_url` dosyasını atomik olarak yazar (OAuth/harici tarayıcı devri için `FileObserver` ve `pollForHubUrl` tarafından izlenir), `agy.log` içine `[xdg-open] <url>` kaydını düşer.
3. **`dpkg_wrap.sh`:** `$PREFIX/bin/dpkg` yerine geçer (gerçek ikili dosya `dpkg.real` konumundadır). `.deb` olmayan çağrıları doğrudan iletir. `.deb` dosyaları veya `.deb` içeren dizinler için her paketi açar, `DEBIAN/*` (`agy_patch --file`) ve dosya sistemi tar akışını (`agy_patch --tar`) `com.termux`→`com.agy.os` olacak şekilde yamalar, `DEBIAN/md5sums` değerlerini yeniden hesaplar, bakım betiklerine `0755` izni verir, `dpkg-deb -Znone` ile yeniden paketler, `dpkg.real` çalıştırır ve `apt upgrade dpkg` işleminin sarmalayıcıyı kaldırmaması için `repair_wrapper_link` çağırır.

---

## 4. `LocalBridgeServer` HTTP API (`127.0.0.1:4401`)

### Güvenlik ve Çerçeveleme (Framing) Kontrolleri
- **Bind denemeleri:** 3 deneme (`500ms × deneme` bekleme), backlog `16`, semafor `16` eşzamanlı istemci, `soTimeout=5000ms`, maks başlık `16 KB`, maks gövde `32 KB` (`413 payload_too_large`).
- **`Host` doğrulaması:** `127.0.0.1`, `localhost`, `127.0.0.1:4401` veya `localhost:4401` olmalıdır (aksi halde `403 forbidden_host`).
- **`Origin` doğrulaması (varsa):** `http`/`https`, sunucu `localhost`/`127.0.0.1`, port `4400` veya `4401` olmalıdır (aksi halde `403 forbidden_origin`).
- **`OPTIONS *`:** `204 No Content` CORS preflight (token gerekmez, `Max-Age: 600`).
- **Diğer tüm metotlarda kimlik doğrulama:** `X-Bridge-Token` ile `~/.agy_bridge/bridge.token` arasında sabit zamanlı `MessageDigest.isEqual` kontrolü (aksi halde `403 unauthorized`).
- **Çerçeveleme:** chunked transfer (`501 chunked_unsupported`), negatif/geçersiz `Content-Length` (`400`), kesik gövdeler (`400`), bozuk istek satırları (`400`) reddedilir. Yanıtlar `Cache-Control: no-store`, `Connection: close` içerir.

### Uç Noktalar
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** zaten yeniden başlatılıyorsa `409 restart_in_progress` döndürür; aksi halde `restartHub()` çalıştırır, başarılıysa `com.agy.os.ACTION_HUB_URL_UPDATED` yayını yapar, `200` (`ok:true`) veya `503` (`ok:false`) döndürür.
- **`POST /notify`:** JSON ayrıştırır (`title` varsayılan `"Antigravity"` maks 120 karakter, `body` varsayılan `"Agent task finished"` maks 500 karakter), yerel bildirim gönderir, `200 {"ok":true}` döndürür.
- **Diğer yollar → `404 {"ok":false,"error":"not_found"}`.**

---

## 5. Soğuk Başlatmadan Çalışmaya Kadar Tam Yaşam Döngüsü

1. **`AntigravityMainActivity.onCreate`:** `initPaths`, `BugReportManager.installCrashHandler`, `syncCustomHubOrigin`, eşzamansız `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`, `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`, tercihleri yükleme (`setup_dismissed`, `keep_screen_on`, son kullanılanlar gizliliği), `TermuxService` başlatma ve bağlama.
2. **`TermuxService`:** `AntigravityBackgroundController` başlatır → `LocalBridgeServer` (`4401`), `$BRIDGE_DIR` üzerinde inotify `FileObserver` (`pending_notify.json` ve `pending_open_url` için `CLOSE_WRITE | MOVED_TO`) ve Hub izleme döngüsünü açar.
3. **Bootstrap (`runBootstrapSequence`):** `AGY_LITE_UPDATE && !isBootstrapReady()` ise `agy_splash_lite_error` ile engeller. `TermuxInstaller.setupBootstrapIfNeeded()` çalıştırır, bootstrap tamamlandı olarak işaretler, `provisionBridgeAssets()` çağırır (token, dizinler, depolama bağı, temiz `config.json`, betikler, `agy_patch`, `dpkg` sarmalayıcısı).
4. **Kurulum ekranı:** yalnızca Tüm Dosyalara Erişim veya Pil Optimizasyonu muafiyeti eksikse ve `!setup_dismissed` ise gösterilir.
5. **CLI kontrolü:** `isCustomHubMode` veya `isAgyInstalled()` doğruysa `bootAntigravityHub()` çağırır; aksi halde başlangıç (onboarding) ekranını gösterir.
6. **Hub başlatma ve yoklama:** proxy'yi başlatır/uygular → yerel moddaysa hesapları mutabakatlaştırır ve `start_hub.sh` çalıştırır → `pollForHubUrl(20000L)` (her `150ms`'de yoklar; Google OAuth URL'si görünürse süreyi `+180s` uzatır; `HUB_URL_REGEX` + `isHubHttpReady()` HTTP `100..499` eşleşmesini arar; `#t=` tokenı olmadan HTTP `>= 4s` hazırsa `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"` değerine geri döner).
   - `restartHub()` `35000ms` zaman aşımı kullanır; yeniden bağlanma akışı `12000ms` kullanır.
7. **WebView URL'yi yükler** → açılış ekranı gizlenir, hap güncellenir, duyurular ve güncellemeler için 6 saatte bir kısıtlanan başlatma kontrolü çalışır.
8. **Yayın Intent'leri (Broadcast):** `com.agy.os.ACTION_HUB_URL_UPDATED`, `com.agy.os.ACTION_SERVICE_STOPPED` ve kısayollar `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`.

### 3 Katmanlı `com.termux` → `com.agy.os` Yamalama
Her iki dize de **tam olarak 10 ASCII bayt** uzunluğundadır, dolayısıyla ofsetler asla kaymaz:
1. **Derleme zamanı (`patchBootstrapZip`):** `bootstrap-*.zip` içindeki sıkıştırılmamış tüm girdileri yamalar.
2. **Çalışma zamanı APT (`dpkg_wrap.sh` + `libagy_patch.so`):** her `apt`/`dpkg` kurulumunda `.deb` denetim meta verilerini ve dosya sistemi tar akışlarını otomatik olarak yamalar.
3. **Hibrit `arm7` çalışma zamanı (`patchGlibcPaths`):** `$PREFIX/glibc` içindeki sembolik bağ olmayan normal dosyaları yamalar.

---

## 6. Temiz Kurulum ve APK Çeşitleri

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — Standart 64-bit ARM telefonlar (Google'ın resmi `https://antigravity.google/cli/install.sh` betiğini kullanır; `>= 150 MB` boş alan gerekir).
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — Emülatörler/ChromeOS/x86_64. *Uyarı:* Google `android_amd64.json` yayınlamaz (yalnızca `android_arm64` ve `linux_amd64`), bu nedenle `install.sh` 404 döndürür; bir ana makinedeki `agy --hub` örneğine bağlanmak için **Uzak / Özel Hub** kullanın.
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — Deneysel `arm7` hibrit (yalnızca 64-bit çekirdek / 32-bit ROM; `>= 600 MB` boş alan gerekir).
- **`AntigravityStandalone-v<ver>-universal.apk`** — Tüm ABI'ler tek pakette.
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — Bootstrap içermeyen ~5 MB yerinde güncelleyici (Linux ortamınızı korur).

Kurulum sırasında `$TMPDIR/agy_curl_wrap` içindeki bir `curl` sarmalayıcısı `--progress-meter` parametresini zorlar; böylece uygulama `%` ve aktarım hızını canlı ayrıştırır (`150ms` kısıtlama, `25s` sonra durma uyarısı). İptal işleminin tüm süreç grubunu temizce sonlandırabilmesi için `setsid` altında `__AGY_INSTALL_PID__=$$` çıktısıyla çalışır.

---

## 7. Deneysel `arm7` Hibrit Modu (64-bit Çekirdek / 32-bit ROM)

2019–2023 arası birçok bütçe dostu cihaz, **32-bit Android ROM (`armeabi-v7a` / `armv8l`, `/system/bin/linker64` yok)** ile birlikte **64-bit işlemci + 64-bit AArch64 Linux çekirdeği** içerir.

### Cihaz Uyumluluğu
- **Çalıştığı cihazlar:** 64-bit AArch64 çekirdek + 32-bit ROM + **ARMv8.1+ LSE atomikleri**.
  - **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14, çekirdek `4.19.191`)** üzerinde canlı olarak **CLI `1.6.2` / Sunucu `2.42.0`** çalışırken doğrulanmıştır.
  - Muhtemelen uyumlu diğer modeller: Samsung Galaxy A03/A04/A12/A13 (32-bit ROM sürümleri), seçili Helio G35/G80/G85, Unisoc ve bütçe dostu Redmi/Realme/Moto E & G modelleri.
- **Çalışmadığı cihazlar:** gerçek 32-bit işlemciler (`armv7l`), 32-bit çekirdekli 64-bit işlemciler veya LSE atomikleri olmayan işlemciler (`SIGILL` çıkış kodu `132`).

### Tam Hibrit Kurulum Hattı
1. **132 baytlık ELF çekirdek probu (`isAarch64KernelCapable`):** statik bir AArch64 `exit(42)` ELF dosyasını (`AARCH64_EXIT42_PROBE_HEX`) `$PREFIX/tmp/agy_a64_probe_<pid>` konumuna yazar, `LD_PRELOAD`/`LD_LIBRARY_PATH` değişkenlerini temizler, çalıştırır ve **`42`** çıkış kodunu şart koşar.
2. **Depolama kontrolü:** **`>= 600 MB`** boş alan gerektirir (`MIN_HYBRID_INSTALL_FREE_BYTES`).
3. **Yalıtılmış `glibc 2.44` (`aarch64`):** `packages-cf.termux.dev` üzerinden `glibc_2.44_aarch64.deb` indirir, SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6` değerini doğrular, `$PREFIX/glibc` dizinine açar, yer kazanmak için `include`/`share/i18n`/`share/locale` dizinlerini siler, `patchGlibcPaths()` ile `com.termux`→`com.agy.os` yaması yapar, `etc/hosts` (`127.0.0.1 localhost`, `::1 localhost ip6-localhost`), `etc/nsswitch.conf` (`hosts: files dns`), `etc/host.conf` (`order hosts,bind`) yazar, `etc/resolv.conf` sembolik bağını oluşturur ve `.agy_patched_v244` işaretleyicisini yazar.
4. **`agy.va39` ikili dosyası:** `wallentx/antigravity-cli-termux` (`releases/latest`) deposundan `antigravity-termux-standalone.tar.gz` indirir, `agy.va39` dosyasını `$PREFIX/bin/agy.va39` konumuna çıkarır (önceki ikiliyi `.bak` olarak yedekler), SHA-256 özetini `install.log` dosyasına kaydeder.
5. **2 aşamalı temiz çalıştırma başlatıcısı (`~/.local/bin/agy`, `$PREFIX/bin/agy` konumunda sembolik bağlı):**
   - 1. Aşama `_AGY_CLEAN != 1` kontrolü yapar, `LD_PRELOAD` ve `LD_LIBRARY_PATH` değişkenlerini kaldırır, 32-bit `libtermux-exec.so` kütüphanesini bellekten atmak için `$PREFIX/bin/sh` ile yeniden çalıştırır (`re-exec`).
   - 2. Aşama `GODEBUG=netdns=cgo` ve `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"` değişkenlerini dışa aktarır, ardından `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"` komutunu çalıştırır (`exec`).
6. **Doğrulama ve geri alma:** `agy --version` çalıştırılır; çıkış kodu `132` ise `.bak` geri yüklenir ve LSE atomiklerinin eksik olduğu bildirilir.
7. **Otomatik güncelleme koruması:** `AGY_CLI_DISABLE_AUTO_UPDATE=1`, `agy` aracının özel başlatıcının üzerine yazmasını engeller.
8. **Mevcut sınırlama:** `XTLS/Xray-core` bir `android-arm32` arşivi yayınlamadığı için dahili proxy `armeabi-v7a` üzerinde kullanılamaz.

---

## 8. Standart Termux'tan Geçiş

Mevcut standart Termux uygulamanızda:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Antigravity → Kontrol Merkezi → **Çevrimdışı Yedekleme ve Geri Yükleme** → **Yedeği Geri Yükle (.tar.zst)** yolunu açın. Tüm yollar güvenli biçimde `com.termux` yerine `com.agy.os` olarak yeniden eşlenir.
