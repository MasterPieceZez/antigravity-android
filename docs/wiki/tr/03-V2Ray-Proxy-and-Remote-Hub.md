# 03 — V2Ray Proxy ve Uzak Hub (Tam Başvuru)

[← Arayüz, Kontrol Merkezi ve Terminal](02-UI-Control-Center-and-Terminal.md) | [Wiki Ana Sayfa](README.md) | [Sonraki: Hesaplar, Yedekleme ve Güncellemeler →](04-Accounts-Backup-and-Updates.md)

![V2Ray / Proxy Paneli](../assets/tr/03-proxy.webp)

## 1. Dahili V2Ray / Xray-Core Proxy (`VpnService` Yok)

**`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`** ve **`AntigravityProxyTileService.kt`** içinde uygulanmıştır. Android'in `VpnService` yuvasını işgal etmeden uygulama içi yerel bir Xray-core ikili dosyası (`~/.agy_proxy/xray`) çalıştırır; böylece diğer uygulamalarınıza ve sistem VPN'lerinize dokunulmaz.

### Portlar, Yollar, Ortam Değişkenleri ve Tercih Anahtarları
- **Yerel SOCKS5 inbound:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`, `auth: "noauth"`, `udp: true`)
- **Yerel HTTP inbound:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **Her iki inbound'da sniffing:** `enabled: true`, `destOverride: ["http","tls","quic"]`, `routeOnly: true`
- **`~/.agy_proxy/` altındaki dosyalar:** `xray` (`> 100 KB` ise kurulur, `0755`), `config.json` (`0600`), `xray.log` (`0600`), `xray.pid`, `version`, isteğe bağlı `geoip.dat` / `geosite.dat`
- **Xray alt süreç ortamı:** `XRAY_LOCATION_ASSET=$PROXY_DIR`, `GOMEMLIMIT=48MiB`, `GOGC=50`
- **Keystore şifrelemesi:** `ResilientCredentialCipher` üzerinden `antigravity_proxy_profiles_v1` takma adı
- **SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`), `agy_proxy_active_id`, `agy_proxy_profiles_enc`, `agy_proxy_scope_hub` (`true`), `agy_proxy_scope_downloads` (`true`), `agy_proxy_scope_webview` (`true`), `agy_proxy_scope_terminal` (`false`), `agy_proxy_last_sub_url` (`""`)

### Limitler ve Zaman Aşımları
- **`MAX_PROFILES = 40`** (ekleme, kalıcılık, dışa aktarma, içe aktarma ve abonelik birleştirmede uygulanır)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`, `read 15s`, yönlendirmeleri takip eder)
- **Xray sürüm etiketi sorgulama:** `connect 6s`, `read 8s` (yedek sabit: `v26.11.9`)
- **İndirme bağlantısı:** `connect 10s`, `read 30s`, maks `5` yönlendirme (HTTPS izin listesi: `github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`)
- **İkili dosya sürüm probu:** `xray version`, zaman aşımı `5s`
- **Başlangıç port bekleme:** `127.0.0.1:20809` yoklanarak `35 × 100ms` (`3.5s`)
- **Durdurma sırası:** `SIGTERM` (`/proc/<pid>/cmdline` içinde `"xray"` doğrulanır), `3 × 50ms`, ardından `SIGKILL`
- **Etkin HTTP ping (`testLatencyMs`):** `127.0.0.1:20809` üzerinden `GET https://www.gstatic.com/generate_204` (`5s` zaman aşımı, HTTP `200..399`)
- **Toplu TCP ping (`testAllProfilesLatencyAndPickFastest`):** `Semaphore(6)` ile ham TCP `Socket.connect`, `3s` zaman aşımı (tam TLS/REALITY el sıkışmasını **test etmez**); ulaşılamayan işaretleyici `-2L`, test edilmemiş `-1L`

### Desteklenen URI Şemaları ve Protokoller
- **`vless://`** — varsayılan port `443`, `encryption` varsayılan `"none"`, isteğe bağlı `flow`, varsayılan güvenlik `"none"`
- **`vmess://`** — Base64 JSON (`add`, `port`, `id`, `aid`, `scy`, `ps`, `net`, `tls`, `sni`, `host`, `path`, `alpn`, `fp`)
- **`trojan://`** — varsayılan port `443`, parola userInfo'dan alınır, varsayılan güvenlik `"tls"`
- **`ss://`** — SIP002 (`base64(method:password)@host:port` veya düz metin, parolada `@` desteklenir) ve eski `base64(method:password@host:port)`; IPv6 `[host]:port` desteklenir; `?plugin=...` yok sayılır
- **Ham Xray JSON** — yalnızca doğrudan yapıştırma (`{` ile başlamalı ve boş olmayan `outbounds[]` içermelidir)

### Aktarım Katmanları ve Güvenlik Blokları (`buildStreamSettings`)
- **Güvenlik:** `tls` (`serverName`, `fingerprint`, `alpn[]`, `allowInsecure`) ve `reality` (`serverName`, `fingerprint` varsayılan `"chrome"`, `publicKey`/`pbk`, `shortId`/`sid`, `spiderX`/`spx`, `mldsa65Verify`/`pqv`)
- **Aktarımlar:** `tcp`/`raw` (`headerType=http`), `ws` (`path`, bağımsız `host`), `grpc` (`serviceName`, `authority`, `multiMode`), `httpupgrade` (`path`, `host`), `xhttp`/`splithttp` (`path`, `host`, `mode`, JSON `extra`), `http`/`h2` (`path`, virgülle ayrılmış `host[]`)
- **Varsayılan DNS (paylaşım bağlantısı yapılandırmaları):** `https://1.1.1.1/dns-query`, `https://8.8.8.8/dns-query`, `localhost` (`queryStrategy: "UseIPv4"`)

### Düz Outbound Ayarları ve Eski JSON Otomatik Düzleştirme
- Paylaşım bağlantısı ayrıştırıcıları doğrudan **düz `settings`** üretir (modern `Xray-core v26.12.22+` ile uyumlu):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (`buildFullXrayConfigJson` sırasında otomatik çalışır), eski `settings.vnext[0].users[0]` (`vless`/`vmess`) ve `settings.servers[0]` (`trojan`/`shadowsocks`) yapılarını düz `settings` biçimine dönüştürür.
- **`ensurePrivateBypassRouting()`** mevcut `routing.rules` başına bir yerel döngü (loopback) atlama kuralı (`127.0.0.0/8`, `::1/128` → `direct`) ekler veya tam özel aralık atlaması oluşturur (`127/8`, `::1/128`, `10/8`, `172.16/12`, `192.168/16`).

### Xray-Core İndirme ve Yerel İçe Aktarma
- Önce `Xray-android-arm64-v8a.zip` veya `Xray-android-amd64.zip` + `.dgst` indirir; çıkarmadan önce `SHA2-256 = <64 hex>` doğrular (uyuşmazlıkta `SecurityException` fırlatır).
- **Manuel içe aktarma (`importCoreFromUri`):** `.zip` (`PK`) veya ham ELF (`\x7fELF`) kabul eder, sürümü `xray version` ile yoklar.
- **`armeabi-v7a` (`arm7`) sınırlaması:** `XTLS/Xray-core` bir `android-arm32` arşivi yayınlamadığından `selectXrayAssetName` `null` döndürür.

### Abonelikler (Desteklenenler ve Desteklenmeyenler)
- **Desteklenenler:** `http://` ve `https://` URL'leri, düz metin URI listeleri **veya** Base64 kodlu URI listeleri (standart veya URL güvenli Base64), kırpılmış URI'ye göre otomatik tekilleştirme (40 profile kadar), son URL hatırlanır.
- **Desteklenmeyenler:** `hysteria2://`, `tuic://`, `wireguard://`, `socks://`, `ssr://`, Clash/Mihomo YAML, Sing-box JSON, SIP008 JSON, abonelik gövdeleri içindeki ham Xray JSON, `> 2 MiB` boyutundaki yükler veya otomatik arka plan yenileme.

### `ProxyRoutingScope` ve Yük Devretme (Failover)
- **`hubEnabled` (`true`):** `agy --hub` içine `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`), `ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`) ve `NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) ekler.
- **`downloadsEnabled` (`true`):** CLI kurucusunu, Xray indiricisini ve `InAppUpdater` aracını `getJavaNetProxy` üzerinden yönlendirir.
- **`webViewEnabled` (`true`):** AndroidX `ProxyController` kullanır (`127.0.0.1:20809`, `<-loopback>`, `localhost`, `127.0.0.1`, `[::1]`, RFC1918 aralıklarını atlar).
- **`terminalEnabled` (`false`):** **yeni** Dahili Terminal sekmelerinde proxy ortam değişkenlerini dışa aktarır.
- **Yük devretme (`startWithFailover`):** etkin düğüm başarısız olursa ve `profiles.size > 1` ise diğerlerine toplu ping atar ve en hızlı olanı bir kez dener. `lifecycleMutex`, `start()`, indirme değiştirme ve içe aktarma değiştirme işlemlerini korur.

---

## 2. Uzak / Özel Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

![Uzak / Özel Hub İletişim Kutusu](../assets/tr/04-remote-hub.webp)

- **Profil deposu:** `antigravity_prefs` / `remote_hub_profiles_json`, **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`), `id` veya büyük/küçük harf duyarsız `url` ile tekilleştirilir, `lastUsedAt` azalan sırasına göre dizilir.
- **URL normalleştirme (`normalizeCustomHubUrl`):** `http://`/`https://` veya çıplak `host:port[/path]` kabul eder (`^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$` ile eşleşir, başına `http://` ekler), port `1..65535`, `#t=` token parçasını korur.
- **Google Remote Control:** `https://antigravity.google.com/` (kesinlikle HTTPS, WebView içinde Google kimlik doğrulama sunucularına izin verir, asla özel profil olarak otomatik kaydedilmez, asla kendinden imzalı SSL atlatmaya izin vermez).
- **LAN Erişimi (`expose_hub_lan`):** yerel Hub başlatılırken `ANTIGRAVITY_CDE=true` ayarlar ve **LAN QR Göster** özelliğini açar (`http://<lanIp>:4400/[#<fragment>]` adresini `560×560` ZXing QR olarak kodlar).
- **QR Eşleştirme:** tarama, iletişim kutusu açıkken URL girişini doldurur; kapalıyken kaydetme ve bağlanma istemi açar.
- **Uç Nokta Probu ve Origin Kontrolü (`probeHubEndpoint`, 4s zaman aşımı):** `GET` (`100..599` ulaşılabilir) artı `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat` gönderir; `Access-Control-Allow-Origin` / `WWW-Authenticate` olmadan gelen HTTP `401`/`403` yanıtları `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`) uyarısı verir. `/#t=` tokenı eksikse uyarır.
- **HTTP Basic Auth:** `WebViewDatabase` kayıtlı kimlik bilgilerini kontrol eder; temalı kullanıcı adı/parola iletişim kutusunu açar; **Kayıtlı oturumları temizle**, onaydan sonra `WebViewDatabase` içeriğini temizler.
- **Kendinden İmzalı SSL Onayı:** aşağıdakilerin TÜMÜ doğru değilse iptal eder: Google dışı özel Hub, boş olmayan URL, Google auth/Remote Control URL'si değil, `isTrustedHubUri(url)`. Onay **yalnızca bellek içi oturum süresincedir** (`sessionApprovedSslKeys`, anahtar biçimi `"$origin#${error.primaryError}"`).
- **Şifresiz HTTP Uyarısı:** `localhost`, `127.0.0.1` veya `::1` dışındaki herhangi bir `http://` sunucusuna bağlanırken engellemeyen `Toast.LENGTH_LONG` uyarısı gösterir.
