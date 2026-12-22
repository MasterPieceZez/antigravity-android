# 04 — Hesaplar, Yedekleme ve Güncellemeler (Tam Başvuru)

[← V2Ray Proxy ve Uzak Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki Ana Sayfa](README.md) | [Sonraki: Diller, Güvenlik ve Tanılama →](05-Languages-Security-and-Diagnostics.md)

![Yedekleme ve Güncellemeler Paneli](../assets/tr/05-backup-updates.webp)

## 1. Çoklu Hesap Geçişi ve Kota Yük Devretme (`AntigravityAccountManager.kt`, `AccountAddition.kt`)

### Anlık Görüntü Depolama ve Kimlik Bilgisi Keşfi
- **Kök dizin:** `~/.agy_bridge/accounts/` (dizin izni `0700`, dosyalar atomik `.tmp`→yeniden adlandırma, izin `0600`).
- **Hesap ID:** `SHA-256(lowercase(trimmed(email)))` özetinin ilk 12 baytı (24 küçük harf hex karakter).
- **5 standart kimlik bilgisi dosyası:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **Ek token keşfi:** `~/.gemini` ve `~/.config/antigravity` dizinlerini özyinelemeli tarar (`maxDepth=2`, boyut `16..65536` bayt), `conversations/brain/skills/tmp/cache/logs/plugins/extensions` ve yapılandırma dosyalarını atlar; `"refresh_token"`, `"access_token"`, `"id_token"` veya `"id_token_email"` ile eşleşir.
- **E-posta çözümleme sırası:** birincil token → jetski token → `oauth_creds.json` → `google_accounts.json` (`active`) → ek tokenlar → `credential-user-scope` → kayıtlı anlık görüntülere karşı refresh-token eşleşmesi → `GET https://www.googleapis.com/oauth2/v2/userinfo` (ana iş parçacığı dışında, 3s zaman aşımı, önbellekli).
- **Hesap ekleme akışı (`AccountAddition.kt`):** Hub'ı durdurur → etkin hesabı yedekler ve etkin token dosyalarını siler → `180s` boyunca her `350ms`'de `getActiveEmail()` yoklar → yeni hesabı yakalar; hata/iptal durumunda `NonCancellable` geri alma önceki hesabı temiz biçimde geri yükler.
- **Güvenlik:** `restoreSavedAccount()`, herhangi bir canlı dosyayı silmeden/üzerine yazmadan önce **tüm** anlık görüntü dosyalarını bellekte çözer. `removeAccount()`, etkin hesabı silmeyi reddeder.

### `ResilientCredentialCipher` (Android Keystore + Yedek Anahtar)
- **Birincil (`AndroidKeystoreCredentialCipher`):** takma ad `agy_account_snapshot_v1`, AES-256-GCM (128-bit etiket), başlık `AGYENC1\0 || ivLen || iv || ct`. Eski şifresiz dosyalar için eski düz metin geçişi (passthrough) desteklenir.
- **Yedek (`ResilientCredentialCipher`):** birincil şifreleme başarısız olursa Keystore takma adını sıfırlar ve bir kez yeniden dener; ikinci hatada `<noBackupFilesDir>/agy_account_fallback.key` (`0600`) konumunda saklanan rastgele 32 baytlık AES anahtarıyla şifreler, başlık `AGYENC2\0 || ivLen(12) || iv || ct`.
- **Kilitleme:** süreç içi `synchronized(FALLBACK_KEY_LOCK)` yönetici örnekleri arasında yedek anahtar oluşturmayı korur; örnek bazlı `lock` hesap işlemlerini serileştirir.

### Kota Aşımı Yük Devretme (Failover)
- **Tercih:** `auto_switch_quota_exhausted` (varsayılan `true`).
- **Bekleme süresi (cooldown):** **`30 dk`** (`DEFAULT_QUOTA_COOLDOWN_MS`); min tetikleme aralığı **`15s`**.
- **Algılama:** `agent_bridge.js`, başarısız `fetch`/`XHR` yanıtlarını (`15s` JS kısıtlamasıyla) `resource_exhausted`, `quota exhausted/exceeded`, `usage limit reached`, `rate limit exceeded`, `model quota`, `capacity exhausted` veya `429` + quota/rate/limit/too many requests ifadeleri için izler.
- **Seçim:** `cooldownUntil = now + 30m` ayarlar, bekleme süresi dışındaki etkin olmayan hesabı önce en eski `quotaExhaustedAt`, sonra en yeni `lastUsedAt` sırasına göre seçer. Tüm hesaplar bekleme süresindeyse çırpınmayı önlemek için `null` döndürür.
- **Mutabakat (`reconcileAccountsAfterUpdateOrRestore`):** token yoksa sahipsiz scope/hesap dosyalarını siler; aksi halde etkin hesabı yeniden şifreler ve bozuk/boş etkin olmayan anlık görüntüleri temizler.

---

## 2. Çevrimdışı Yedekleme ve Geri Yükleme (`BackupRestoreEngine.kt`, `tools/agy_patch.c`)

Dahili yerel **`zstd 1.5.7`** (`libzstd_cli.so`) + Termux GNU `tar` kullanır. %100 çevrimdışı çalışır.

### 3 `BackupMode` Değerinin Tamamı
- **`FULL` (`slug: "full"`):** `./usr` ve `./home` arşivler. Hesapları yalnızca `backup_include_accounts == true` ise dışa aktarır.
- **`PACKAGES_ONLY` (`slug: "packages"`):** `./usr`, `./home/.local` ve `./home/.agents` arşivler. Hesapları **asla** dışa aktarmaz.
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** `./home/.local`, `./home/.agents`, `./home/.agy_bridge` ile `**/node_modules`, `**/.venv`, `**/build`, `**/.gradle` hariç `./home` arşivler. Seçiliyse hesapları dışa aktarır.

**Ortak hariç tutmalar (tüm modlar):** `usr/var/cache/*`, `usr/tmp/*`, `home/.cargo`, `home/.cache`, `home/.npm`, `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`, `home/.agy_proxy/{config.json,xray.log,xray.pid}`, `home/storage` ve `includeAccounts == true` değilse etkin token dosyaları.

### Komutlar, Doğrulama ve Alan Kontrolleri
- **Yedekleme hattı:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (`tar` çıkış kodu `1` uyarısına izin verir). Ardından **`zstd -t <archive>`** doğrulaması yapılır.
- **Boş alan kontrolleri:** yedekleme `max(raw / 3, 128 MB)` gerektirir; geri yükleme `max(archive * 2, 128 MB)` gerektirir.
- **Geri yükleme öncesi TOCTOU kontrolü:** SHA-256 hesaplarken `zstd -dc | libagy_patch.so --check-tar` akışını çalıştırır; çıkarma sırasında yeniden özetler ve uyuşmazlıkta `SecurityException("Archive changed during restore (TOCTOU detected)")` ile iptal eder.
- **Dosya adı ve MediaStore:** varsayılan `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (`export_` öneki yok). Genel `Download/` → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`, `.bin` eklenmemesi için `application/octet-stream` verilmez) → uygulama harici `Downloads/` konumuna kaydeder. Bileşik `.tar.zst` tekilleştirme (` (1)`, ` (2)`...).
- **Hatırlatmalar:** `BACKUP_REMINDER_INTERVAL_MS = 7 gün` (`24 saat` bekleme süresi), `auto_backup_before_reinstall` (varsayılan `false`).

### Atomik Geri Yükleme, Çökme Kurtarma ve `chmod` Onarımı
1. Çalışan **Xray-core** ve **Hub** süreçlerini durdurur.
2. `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions` ile `<FILES_DIR>/restore-staging` dizinine çıkarır.
3. `swapStagedDirs()` sırasında iptali devre dışı bırakır (`inAtomicSwap = true`): canlı hedefleri `.restore-bak` olarak yeniden adlandırır, hazırlanan dizinleri yerine taşır, `.restore-bak` dizinlerini siler (hata halinde otomatik geri alır).
4. **Başlangıç çökme kurtarma (`recoverInterruptedRestoreIfNeeded`):** sembolik bağları takip etmeyen güvenli silme (`Os.lstat` + `Os.remove`) kullanarak yarıda kalmış `*.restore-bak` ve `restore-staging` dizinlerini onarır veya temizler.
5. **`fixPostRestorePermissions()`:** `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, `~/.agy_proxy/xray` ve `$PREFIX/bin/*` dosyalarına `chmod 0755` uygular. Köprü varlıklarını yeniden sağlar, taşınabilir hesap/proxy profillerini içe aktarır (`finally` bloğunda geçici dizini siler), hesapları mutabakatlaştırır ve `FileObserver` izleyicisini yeniden başlatır.

### Termux Taşıma ve `libagy_patch.so` Güvenliği
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
- **`--tar`:** tar başlıklarında (`name`, `linkname`, ustar `prefix`, GNU `L` longname, PAX `x` meta verileri) ve ikili olmayan/kullanıcı dışı yüklerde `com.termux`→`com.agy.os` (her ikisi de 10 bayt) dönüşümü yapar (`home/<non-dot>*` ile uzantı ve sihirli bayta göre sıkıştırılmış/ikili biçimleri atlar).
- **`--check-tar`:** kontrol karakterlerini, ters eğik çizgileri, mutlak yolları, `..` geçişini, genel PAX `g` yol geçersiz kılmalarını, sembolik bağlar üzerinden yazmayı, güvensiz sabit bağları (hardlink) ve `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}` dışındaki mutlak sembolik bağları engeller.

---

## 3. Uygulama İçi Güncelleyici (`InAppUpdater.kt`)

- **Katı URL izin listesi:** ilk URL `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` olmalıdır (`..` veya `\` yasaktır). Yönlendirmeler (maks `5`) `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com` alan adlarına izin verir.
- **Zorunlu `SHA256SUMS.txt`:** APK indirilmeden **önce** getirilir (`^([0-9a-fA-F]{64})\s+\*?(.+)$`). SHA-256 canlı güncellenerek `<cacheDir>/updates/<name>.part` dosyasına akışla yazılır; uyuşmazlık `.part` dosyasını siler, ölümcül olmayan `"updater"` hata raporu kaydeder ve `SecurityException` fırlatır.
- **Varlık önceliği:** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` standalone → `universal` standalone.
- **Başlatma kısıtlaması ve ETag önbellekleme:** `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`) kullanarak her **`6 saatte`** bir kontrol eder. Beta kanalı (`beta_update_channel`, varsayılan `false`) `/releases?per_page=10` sorgular. Düzeltme (hotfix) sürümleri `dismissed_update_tag` değerini atlar.
- **Kurulum intent'i:** `FileProvider` (`${APPLICATION_ID}.fileprovider`) ile `ACTION_VIEW`.

---

## 4. Deneysel Bölge Uygunluğu Atlatma

- `region_eligibility_bypass` anahtarı (varsayılan `false`), açık bir feragatname iletişim kutusuyla korunur.
- `~/.local/bin/agy`, `$PREFIX/bin/agy.va39` ve `language_server*` (`> 4096 bayt`, sembolik bağ olmayan, `.local`/`.antigravity` altında derinlik 5'e kadar) dosyalarında `"ineligible"` ↔ `"inexigible"` değişimini yapmak için `replaceSameLengthInFile()` (`1 MB` parça örtüşmesi) kullanır. `st_mode` koruyan atomik geçici dosya yazımı yapar; CLI kurulumlarından sonra otomatik olarak yeniden uygulanır; kapatıldığında geri alınabilir.
