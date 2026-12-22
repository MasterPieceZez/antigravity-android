# 04 — अकाउंट, बैकअप और अपडेट (पूर्ण संदर्भ)

[← V2Ray प्रॉक्सी और रिमोट Hub](03-V2Ray-Proxy-and-Remote-Hub.md) | [Wiki होम](README.md) | [अगला: भाषाएँ, सुरक्षा और डायग्नोस्टिक्स →](05-Languages-Security-and-Diagnostics.md)

![Backup & Updates Panel](../assets/hi/05-backup-updates.webp)

## 1. मल्टी-अकाउंट स्विचिंग और कोटा फ़ेलओवर (`AntigravityAccountManager.kt`, `AccountAddition.kt`)

### स्नैपशॉट स्टोरेज और क्रेडेंशियल खोज
- **रूट:** `~/.agy_bridge/accounts/` (डायरेक्ट्री मोड `0700`, फ़ाइलें एटॉमिक `.tmp`→रीनेम मोड `0600`)।
- **अकाउंट ID:** `SHA-256(lowercase(trimmed(email)))` के पहले 12 बाइट्स (24 लोअरकेस हेक्स अक्षर)।
- **5 मानक क्रेडेंशियल फ़ाइलें:**
  1. `.gemini/antigravity-cli/antigravity-oauth-token`
  2. `.gemini/jetski-standalone-oauth-token`
  3. `.gemini/oauth_creds.json`
  4. `.gemini/google_accounts.json`
  5. `.config/antigravity/credential-user-scope`
- **अतिरिक्त टोकन खोज:** `~/.gemini` और `~/.config/antigravity` को रिकर्सिव रूप से स्कैन करता है (`maxDepth=2`, आकार `16..65536` बाइट्स), `conversations/brain/skills/tmp/cache/logs/plugins/extensions` और कॉन्फ़िग फ़ाइलों को छोड़ते हुए, `"refresh_token"`, `"access_token"`, `"id_token"`, या `"id_token_email"` से मिलान करता है।
- **ईमेल रिज़ॉल्यूशन क्रम:** प्राइमरी टोकन → jetski टोकन → `oauth_creds.json` → `google_accounts.json` (`active`) → अतिरिक्त टोकन → `credential-user-scope` → सहेजे गए स्नैपशॉट्स के साथ रिफ़्रेश-टोकन मिलान → `GET https://www.googleapis.com/oauth2/v2/userinfo` (मुख्य थ्रेड के बाहर, 3s टाइमआउट, कैश्ड)।
- **अकाउंट जोड़ने का फ़्लो (`AccountAddition.kt`):** Hub रोकता है → सक्रिय अकाउंट का बैकअप लेता है और सक्रिय टोकन फ़ाइलें हटाता है → `180s` तक हर `350ms` में `getActiveEmail()` पोल करता है → नया अकाउंट कैप्चर करता है; विफलता/रद्द करने पर, `NonCancellable` रोलबैक पिछले अकाउंट को साफ़ तरीके से पुनर्स्थापित करता है।
- **सुरक्षा:** `restoreSavedAccount()` किसी भी लाइव फ़ाइल को हटाने/ओवरराइट करने से पहले **सभी** स्नैपशॉट फ़ाइलों को मेमोरी में डिक्रिप्ट करता है। `removeAccount()` सक्रिय अकाउंट को हटाने से इनकार करता है।

### `ResilientCredentialCipher` (Android Keystore + फ़ॉलबैक)
- **प्राइमरी (`AndroidKeystoreCredentialCipher`):** अलियास `agy_account_snapshot_v1`, AES-256-GCM (128-बिट टैग), हेडर `AGYENC1\0 || ivLen || iv || ct`। पुरानी अनएन्क्रिप्टेड फ़ाइलों के लिए लीगेसी प्लेनटेक्स्ट पासथ्रू।
- **फ़ॉलबैक (`ResilientCredentialCipher`):** यदि प्राइमरी एन्क्रिप्शन विफल होता है, तो Keystore अलियास रीसेट करके एक बार पुनः प्रयास करता है; दूसरी विफलता पर, `<noBackupFilesDir>/agy_account_fallback.key` (`0600`) पर सहेजी गई 32-बाइट रैंडम AES की से एन्क्रिप्ट करता है, हेडर `AGYENC2\0 || ivLen(12) || iv || ct`।
- **लॉकिंग:** इन-प्रोसेस `synchronized(FALLBACK_KEY_LOCK)` सभी मैनेजर इंस्टेंस में फ़ॉलबैक की निर्माण की सुरक्षा करता है; प्रति-इंस्टेंस `lock` अकाउंट ऑपरेशंस को क्रमित करता है।

### कोटा-समाप्ति फ़ेलओवर
- **प्रीफ़:** `auto_switch_quota_exhausted` (डिफ़ॉल्ट `true`)।
- **कूलडाउन:** **`30 min`** (`DEFAULT_QUOTA_COOLDOWN_MS`); न्यूनतम ट्रिगर अंतराल **`15s`**।
- **पहचान:** `agent_bridge.js` विफल `fetch`/`XHR` प्रतिक्रियाओं (`15s` JS थ्रॉटल) में `resource_exhausted`, `quota exhausted/exceeded`, `usage limit reached`, `rate limit exceeded`, `model quota`, `capacity exhausted`, या `429` + quota/rate/limit/too many requests की जाँच करता है।
- **चयन:** `cooldownUntil = now + 30m` सेट करता है, कूलडाउन से बाहर के गैर-सक्रिय अकाउंट को सबसे पुराने `quotaExhaustedAt` और फिर नवीनतम `lastUsedAt` के क्रम में चुनता है। यदि सभी अकाउंट कूलडाउन में हों तो `null` लौटाता है (कोई थ्रैशिंग नहीं)।
- **रीकॉन्साइल (`reconcileAccountsAfterUpdateOrRestore`):** यदि कोई टोकन मौजूद न हो तो अनाथ स्कोप/अकाउंट फ़ाइलें हटाता है; अन्यथा सक्रिय अकाउंट को पुनः एन्क्रिप्ट करता है और भ्रष्ट/खाली निष्क्रिय स्नैपशॉट्स को हटा देता है।

---

## 2. ऑफ़लाइन बैकअप और रीस्टोर (`BackupRestoreEngine.kt`, `tools/agy_patch.c`)

बंडल किए गए नेटिव **`zstd 1.5.7`** (`libzstd_cli.so`) + Termux GNU `tar` का उपयोग करता है। 100% ऑफ़लाइन काम करता है।

### सभी 3 `BackupMode` मान
- **`FULL` (`slug: "full"`):** `./usr` और `./home` को आर्काइव करता है। अकाउंट्स केवल तभी एक्सपोर्ट करता है जब `backup_include_accounts == true` हो।
- **`PACKAGES_ONLY` (`slug: "packages"`):** `./usr`, `./home/.local`, और `./home/.agents` को आर्काइव करता है। अकाउंट्स **कभी भी** एक्सपोर्ट नहीं करता।
- **`CONFIG_PROJECTS` (`slug: "workspace"`):** `./home` को आर्काइव करता है (`./home/.local`, `./home/.agents`, `./home/.agy_bridge`, और `**/node_modules`, `**/.venv`, `**/build`, `**/.gradle` को छोड़कर)। ऑप्ट-इन करने पर अकाउंट्स एक्सपोर्ट करता है।

**सामान्य अपवर्जन (सभी मोड्स):** `usr/var/cache/*`, `usr/tmp/*`, `home/.cargo`, `home/.cache`, `home/.npm`, `home/.agy_bridge/{agy.log*,bridge.token,hub.url,hub.pid,accounts}`, `home/.agy_proxy/{config.json,xray.log,xray.pid}`, `home/storage`, और सक्रिय टोकन फ़ाइलें (जब तक `includeAccounts == true` न हो)।

### कमांड, सत्यापन और स्पेस जाँच
- **बैकअप पाइपलाइन:** `tar -cf - -C <FILES_DIR> <excludes> <targets> | zstd -6 -T2 -f -o <outFile>` (`tar` एग्ज़िट `1` चेतावनी की अनुमति देता है)। इसके बाद **`zstd -t <archive>`** सत्यापन चलता है।
- **खाली स्थान की जाँच:** बैकअप के लिए `max(raw / 3, 128 MB)` आवश्यक; रीस्टोर के लिए `max(archive * 2, 128 MB)` आवश्यक।
- **प्री-रीस्टोर TOCTOU जाँच:** SHA-256 की गणना करते हुए `zstd -dc | libagy_patch.so --check-tar` स्ट्रीम करता है; एक्सट्रैक्शन के दौरान पुनः हैश करता है और मेल न खाने पर `SecurityException("Archive changed during restore (TOCTOU detected)")` के साथ रोक देता है।
- **फ़ाइलनाम और MediaStore:** डिफ़ॉल्ट `antigravity-<slug>-yyyyMMdd-HHmm.tar.zst` (कोई `export_` प्रीफ़िक्स नहीं)। सार्वजनिक `Download/` → Android 10+ `MediaStore.Downloads` (`IS_PENDING=1→0`, `application/octet-stream` छोड़ देता है ताकि `.bin` न जुड़े) → ऐप-एक्सटर्नल `Downloads/` में सहेजता है। कंपाउंड `.tar.zst` डिडुप्लीकेशन (` (1)`, ` (2)`...)।
- **अनुस्मारक:** `BACKUP_REMINDER_INTERVAL_MS = 7 days` (`24h` कूलडाउन), `auto_backup_before_reinstall` (डिफ़ॉल्ट `false`)।

### एटॉमिक रीस्टोर, क्रैश रिकवरी और `chmod` रिपेयर
1. चल रहे **Xray-core** और **Hub** को रोकता है।
2. `zstd -dc | libagy_patch.so --tar | tar -xf - --preserve-permissions` के ज़रिए `<FILES_DIR>/restore-staging` में एक्सट्रैक्ट करता है।
3. `swapStagedDirs()` (`inAtomicSwap = true`) के दौरान Cancel अक्षम करता है: लाइव टारगेट्स को `.restore-bak` में रीनेम करता है, स्टेज्ड डायरेक्ट्रियाँ अंदर लाता है, `.restore-bak` हटाता है (त्रुटि होने पर अपने-आप रोलबैक करता है)।
4. **स्टार्टअप क्रैश रिकवरी (`recoverInterruptedRestoreIfNeeded`):** सिमलिंक-सेफ़ नॉन-फ़ॉलोइंग डिलीट (`Os.lstat` + `Os.remove`) का उपयोग करके बाधित `*.restore-bak` और `restore-staging` की मरम्मत या सफ़ाई करता है।
5. **`fixPostRestorePermissions()`:** `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, `~/.agy_proxy/xray`, और `$PREFIX/bin/*` पर `chmod 0755` करता है। ब्रिज एसेट्स पुनः प्रोविज़न करता है, पोर्टेबल अकाउंट्स/प्रॉक्सी प्रोफ़ाइल इम्पोर्ट करता है (`finally` में अस्थायी डायरेक्ट्री हटाता है), अकाउंट्स रीकॉन्साइल करता है, और `FileObserver` पुनः शुरू करता है।

### Termux पोर्टिंग और `libagy_patch.so` सुरक्षा
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
- **`--tar`:** टार हेडर्स (`name`, `linkname`, ustar `prefix`, GNU `L` longname, PAX `x` मेटाडेटा) और गैर-बाइनरी/गैर-उपयोगकर्ता पेलोड्स में `com.termux`→`com.agy.os` (दोनों 10 बाइट्स) पुनः लिखता है (`home/<non-dot>*` और एक्सटेंशन व मैजिक बाइट्स द्वारा संकुचित/बाइनरी फ़ॉर्मेट्स को छोड़ता है)।
- **`--check-tar`:** कंट्रोल अक्षरों, बैकस्लैश, एब्सोल्यूट पथ, `..` ट्रैवर्सल, ग्लोबल PAX `g` पाथ ओवरराइड, सिमलिंक के माध्यम से राइट्स, असुरक्षित हार्डलिंक्स, और `{/data/data/com.termux/files/, /data/data/com.agy.os/files/, /storage/, /sdcard/}` के बाहर के एब्सोल्यूट सिमलिंक्स को ब्लॉक करता है।

---

## 3. इन-ऐप अपडेटर (`InAppUpdater.kt`)

- **सख्त URL अलाउलिस्ट:** प्रारंभिक URL `https://github.com/MasterPieceZez/antigravity-android/releases/download/...` होना चाहिए (कोई `..` या `\` नहीं)। रीडायरेक्ट्स (अधिकतम `5`) `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com` की अनुमति देते हैं।
- **अनिवार्य `SHA256SUMS.txt`:** APK डाउनलोड करने से **पहले** फ़ेच किया जाता है (`^([0-9a-fA-F]{64})\s+\*?(.+)$`)। SHA-256 को लाइव अपडेट करते हुए `<cacheDir>/updates/<name>.part` में स्ट्रीम करता है; मेल न खाने पर `.part` हटाता है, नॉन-फ़ेटल `"updater"` बग रिपोर्ट दर्ज करता है, और `SecurityException` फेंकता है।
- **एसेट प्राथमिकता:** `universal`+`lite` → `<primaryAbi>`+`lite` → `<primaryAbi>` स्टैंडअलोन → `universal` स्टैंडअलोन।
- **लॉन्च थ्रॉटल और ETag कैशिंग:** `If-None-Match` (`release_etag` / `release_beta_etag` / `announcement_etag`) का उपयोग करके हर **`6 घंटे`** में जाँच करता है। बीटा चैनल (`beta_update_channel`, डिफ़ॉल्ट `false`) `/releases?per_page=10` क्वेरी करता है। हॉटफ़िक्स रिलीज़ `dismissed_update_tag` को बाईपास कर देते हैं।
- **इंस्टॉल इंटेंट:** `FileProvider` (`${APPLICATION_ID}.fileprovider`) के साथ `ACTION_VIEW`।

---

## 4. प्रयोगात्मक क्षेत्र पात्रता बाईपास

- टॉगल `region_eligibility_bypass` (डिफ़ॉल्ट `false`), एक स्पष्ट अस्वीकरण डायलॉग के पीछे सुरक्षित।
- `~/.local/bin/agy`, `$PREFIX/bin/agy.va39`, और `language_server*` (`> 4096 bytes`, गैर-सिमलिंक, `.local`/`.antigravity` के अंतर्गत गहराई 5 तक) पर `"ineligible"` ↔ `"inexigible"` बदलने के लिए `replaceSameLengthInFile()` (`1 MB` चंक ओवरलैप) का उपयोग करता है। `st_mode` सुरक्षित रखते हुए एटॉमिक अस्थायी फ़ाइल राइट; CLI इंस्टॉल के बाद स्वचालित रूप से पुनः लागू होता है; बंद करने पर वापस पहले जैसा हो जाता है।
