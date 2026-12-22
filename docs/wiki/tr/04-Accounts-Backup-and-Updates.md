# 04 — Hesaplar, Yedekleme ve Güncellemeler

[← V2Ray Proxy ve Uzak Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki Ana Sayfası](README.md) | [Sonraki: Diller, Güvenlik ve Tanılama →](05-Languages-Security-and-Diagnostics.md)

## Çoklu Hesap Geçişi ve Kota Otomatik Geçişi (Failover)

**`AntigravityAccountManager.kt`** ve **`AccountAddition.kt`** içinde uygulanmıştır.

- **Şifrelenmiş Kimlik Bilgisi Anlık Görüntüleri:** oturum açılmış Google hesabı kimlik bilgisi anlık görüntülerini, **Android Keystore** destekli **`ResilientCredentialCipher`** kullanarak (güncellemelerin/geri yüklemelerin kayıtlı profilleri asla bozmaması için örnekler arası yedek anahtar kilidiyle) durağan halde şifrelenmiş olarak saklar.
- **Hızlı Geçiş:** aktif hesapları doğrudan Kontrol Merkezi üzerinden değiştirin; uygulama, Hub'ı seçili hesabın kimlik bilgileriyle temiz şekilde yeniden başlatır/yeniler.
- **Otomatik Kota Geçişi:** kota dolumunu algılar ve kayıtlı başka bir hesaba otomatik geçiş yapabilir.
- **Güncelleme/Geri Yükleme Uzlaştırması:** `reconcileAccountsAfterUpdateOrRestore()`, disk durumunu ve kayıtlı hesap anlık görüntülerini uygulama yükseltmeleri ve yedek geri yüklemeleri boyunca tutarlı tutar.

---

## Çevrimdışı Yedekleme ve Geri Yükleme (`BackupRestoreEngine.kt`)

Yerel çapraz derlenmiş **`zstd 1.5.7`** (`libzstd_cli.so`) ile paketlenmiştir — ek kurulum gerektirmeden tamamen çevrimdışı çalışır.

### Yedekleme Modları
- **Tam Yedekleme:** hem `./usr` hem de `./home` dizinlerini arşivler (tüm Linux ortamınız, paketleriniz, CLI, ayarlarınız ve projeleriniz).
- **Seçmeli Yedekleme:** daha küçük ve hızlı arşivler için belirli bölümleri (ör. çalışma alanı/ev dizini, kimlik bilgileri, dotfile dosyaları) seçin.
- **Temiz Çıktı Dosya Adları:** `.tar.zst` arşivlerini MediaStore aracılığıyla doğrudan Android İndirilenler klasörüne dışa aktarır (`export_` öneki karmaşası yoktur).
- **Bütünlük Doğrulaması:** arşivleri `zstd -t` ile doğrular ve Kontrol Merkezi'ndeki satır içi **Son yedekleme** zaman damgasını anında günceller.

### Geri Yükleme ve Termux Taşıma Güvenliği
- Geri yüklemeden önce çalışan **Hub** ve **Xray-core** süreçlerini otomatik olarak durdurur.
- Atomik hazırlama/değiştirme (staging/swap) kullanır ve `~/.local/bin/agy`, `$PREFIX/bin/*`, `~/.agy_proxy/xray` ile hibrit `arm7` dosyalarında (`$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`) çalıştırma izinlerini (`chmod 0755`) onarır.
- Standart Termux'ta oluşturulan bir yedeği içe aktarırken `com.termux` → `com.agy.os` yollarını otomatik olarak yeniden eşler.
- Eski belirteçlerin sonraki açılışı karıştırmaması için `~/.agy_bridge/hub.url` gibi geçici çalışma zamanı dosyalarını hariç tutar.

---

## Uygulama İçi Güncelleyici (`InAppUpdater.kt`)

- **Sabitlenmiş Sürüm Kaynağı:** yalnızca `https://github.com/MasterPieceZez/antigravity-android/releases/download/` adresinden (ve doğrulanmış GitHub sürüm CDN yönlendirme sunucularından) HTTPS indirmelerini kabul eder.
- **Zorunlu Sağlama Toplamı Doğrulaması:** önce `SHA256SUMS.txt` dosyasını indirir, hedef APK girdisinin var olduğunu doğrular, APK'yı canlı `%`/MB/hız ilerlemesiyle akış halinde indirir ve Android'in paket yükleyicisini başlatmadan önce SHA-256 değerini doğrular.
- **Akıllı Varlık Seçimi:** mevcutsa hafif **`universal-lite.apk`** (~5 MB, Linux ortamınızı korur) sürümünü tercih eder; aksi halde eşleşen ABI bağımsız APK'sını (`arm64-v8a`, `x86_64`, `armeabi-v7a` veya `universal`) seçer.
- **İsteğe Bağlı Beta Kanalı:** ön sürüm derlemelerini (ör. `v1.3.3-beta1`) almak için Kontrol Merkezi'ndeki anahtarı açın. Varsayılan olarak kapalıdır — kararlı kullanıcılar yalnızca kararlı sürümleri görür.
- **ETag Önbellekleme:** sürümleri ve duyuruları (`announcement.json`) kontrol ederken HTTP `ETag` önbellekleme kullanır.

---

## Deneysel Bölge Uygunluğu Atlatma

- Kontrol Merkezi içinde açık bir feragatname iletişim kutusunun arkasında yer alan isteğe bağlı anahtardır.
- Algılanan CLI hedeflerinde (`~/.local/bin/agy`, `language_server*` ve hibrit `$PREFIX/bin/agy.va39`) yerel **`libagy_patch.so`** (`tools/agy_patch.c`) / aynı uzunlukta ikili yama (`ineligible` ↔ `inexigible`) kullanır.
- Etkinleştirildiğinde CLI kurulumundan sonra otomatik olarak yeniden uygulanır; anahtar kapatılarak geri alınabilir.
