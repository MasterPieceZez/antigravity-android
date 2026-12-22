# 01 — आर्किटेक्चर और सेटअप

[← Wiki होम](README.md) | [अगला: UI, कंट्रोल सेंटर और टर्मिनल →](02-UI-Control-Center-and-Terminal.md)

## उच्च-स्तरीय आर्किटेक्चर

Antigravity for Android अपने स्वयं के Android एप्लिकेशन ID (`com.agy.os`) का उपयोग करके एक ही APK के भीतर एक पूर्ण Termux-संगत Linux एनवायरनमेंट पैक करता है, इसलिए यह स्टॉक Termux (`com.termux`) के साथ साफ़-सुथरे तरीके से साइड-बाय-साइड इंस्टॉल हो जाता है।

### मुख्य घटक
- **`AntigravityMainActivity.kt`:** मुख्य फुलस्क्रीन होस्ट एक्टिविटी जो Hub WebView, स्प्लैश स्क्रीन, ऑनबोर्डिंग, टर्मिनल ओवरले, फ़्लोटिंग पिल, ऐप लॉक ओवरले और लाइफसाइकल इवेंट्स को प्रबंधित करती है।
- **`AntigravityEngine.kt`:** पाथ (`FILES_DIR`, `PREFIX_DIR`, `HOME_DIR`, `BRIDGE_DIR`), bootstrap तैयारी, स्वचालित CLI इंस्टॉल, Hub स्टार्टअप/रीस्टार्ट/पोलिंग, डायग्नोस्टिक्स, GitHub रिलीज़ जाँच और सार्वजनिक घोषणाओं का प्रबंधन करता है।
- **`AntigravityHubViewModel.kt`:** UI चरणों (`Initializing`, `SetupPermissions`, `Onboarding`, `Booting`, `Running`, `Error`) और WebView रेंडर क्रैश रिकवरी को ट्रैक करता है।
- **`LocalBridgeServer.kt`:** नेटिव स्टेटस/नोटिफ़िकेशन/कंट्रोल एक्शन के लिए सख्ती से `127.0.0.1:4401` पर बाउंड हल्का लोकल HTTP ब्रिज। यह `Origin` जाँच और प्रति-इंस्टॉल टोकन (`~/.agy_bridge/bridge.token`, मोड `0600`) से सुरक्षित है।
- **`TermuxService.java` / `TermuxInstaller.java` / `TermuxActivity.java`:** एम्बेडेड Linux bootstrap एक्सट्रैक्शन, फ़ोरग्राउंड सर्विस, वेक लॉक और टर्मिनल सेशन।
- **`start_hub.sh` (`app/src/main/assets/agy_bridge/`):** लॉक डायरेक्टरी (`~/.agy_bridge/hub.lock`), `stdbuf -oL -eL`, `setsid`/`nohup`, लॉग रोटेशन (`agy.log` / `agy.log.prev`), `localhost` hosts सुधार और `~/storage/shared` सिमलिंक सेटअप का उपयोग करने वाला सीरियलाइज़्ड Hub लॉन्चर।
- **`SplashWebViewController.kt`:** बूट या इंस्टॉल करते समय दिखाया जाने वाला ऑफ़लाइन एनिमेटेड लोडिंग स्प्लैश।
- **`ShizukuHelper.kt` & `RunCommandService.java`:** Termux से विरासत में मिले / अनुकूलित वैकल्पिक हेल्पर इंटीग्रेशन।

### डिवाइस पर मुख्य पाथ
- ऐप फ़ाइलों का रूट: `/data/data/com.agy.os/files`
- Linux प्रीफ़िक्स (`$PREFIX`): `/data/data/com.agy.os/files/usr`
- उपयोगकर्ता होम (`$HOME`): `/data/data/com.agy.os/files/home`
- आधिकारिक CLI बाइनरी (`arm64-v8a` / `x86_64`): `~/.local/bin/agy`
- हाइब्रिड `arm7` CLI बाइनरी और लोडर: `$PREFIX/bin/agy.va39` + `$PREFIX/glibc/lib/ld-linux-aarch64.so.1` + `~/.local/bin/agy` पर 2-स्टेज लॉन्चर
- ब्रिज स्टेट और लॉग: `~/.agy_bridge/` (`agy.log`, `agy.log.prev`, `install.log`, `hub.url`, `hub.pid`, `bridge.token`)
- लोकल प्रॉक्सी डायरेक्टरी: `~/.agy_proxy/` (`xray`, कॉन्फ़िग, लॉग)
- शेयर इनबॉक्स: `~/inbox` (फ़ॉलबैक `Download/AntigravityInbox`)

### लोकल पोर्ट्स
- **`127.0.0.1:4400` / `localhost:4400`:** `agy --hub --hub-port=4400` Web UI और API सर्वर।
- **`127.0.0.1:4401`:** `LocalBridgeServer` नेटिव ब्रिज।
- **`127.0.0.1:10808` / `10809` (प्रॉक्सी सक्षम होने पर डिफ़ॉल्ट):** लोकल Xray-core SOCKS5 / HTTP इनबाउंड।

### `targetSdkVersion=28` क्यों?
ऐप Android 9 (`targetSdkVersion=28`, `minSdkVersion=24`, `compileSdkVersion=36`) को लक्षित करता है ताकि ऐप-प्राइवेट स्टोरेज (`$PREFIX/bin`, `~/.local/bin`) में मौजूद एक्ज़ीक्यूटेबल को सीधे चलाया जा सके और Android 10+ की W^X पाबंदियाँ नेटिव Termux बाइनरी को ब्लॉक न करें।

---

## APK वेरिएंट और समर्थित ABIs

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — आधुनिक 64-बिट ARM फ़ोन के लिए अनुशंसित।
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — `x86_64` Android एम्यूलेटर, ChromeOS और Linux कंटेनरों के लिए।
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — उन बजट डिवाइसों के लिए **प्रयोगात्मक `arm7` हाइब्रिड** बिल्ड जिनमें **64-बिट CPU + 64-बिट AArch64 कर्नेल पर 32-बिट Android ROM** (`zygote32` / `armv8l`) चलती है।
- **`AntigravityStandalone-v<ver>-universal.apk`** — सभी ABIs को एक ही APK में जोड़ता है (बड़ा डाउनलोड)।
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — बिना एम्बेडेड Termux bootstrap के छोटा (~5 MB) इन-प्लेस अपडेटर; आपके इंस्टॉल किए गए Linux एनवायरनमेंट और फ़ाइलों को सुरक्षित रखता है।

---

## नया इंस्टॉल (Fresh Installation)

1. [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases) से अपने डिवाइस के अनुकूल APK डाउनलोड करें।
2. Antigravity को इंस्टॉल करें और खोलें।
3. माँगे जाने पर वैकल्पिक अनुमतियाँ दें (Notifications, Battery Optimization छूट, All Files Access — डाउनलोड और शेयर MediaStore / `~/inbox` पर भी फ़ॉलबैक करते हैं)।
4. **Install Antigravity Automatically** पर टैप करें।
   - **`arm64-v8a` / `x86_64` पर:** लाइव प्रगति `%` और ट्रांसफ़र गति के साथ Google की आधिकारिक `https://antigravity.google/cli/install.sh` डाउनलोड और रन करता है।
   - नोट: Google का ऑटो-अपडेटर `android_amd64.json` प्रकाशित नहीं करता है, इसलिए `x86_64` एम्यूलेटर पर आप **Remote / Custom Hub** के ज़रिए किसी बाहरी/होस्ट `agy --hub` से कनेक्ट कर सकते हैं।
5. इंस्टॉल हो जाने के बाद ऐप `start_hub.sh` चलाता है, `http://127.0.0.1:4400/` को पोल करता है और `agy.log` से `#t=<token>` URL पार्स करके अपने-आप Web UI खोलता है।

---

## प्रयोगात्मक `arm7` हाइब्रिड मोड (64-बिट कर्नेल / 32-बिट ROM)

कई बजट फ़ोन (जैसे Android 11–14 पर Samsung Galaxy A03/A04/A12/A13, कुछ Helio G35/G80/G85, Unisoc, Redmi/Realme/Moto E & G मॉडल) **64-बिट CPU और 64-बिट Linux कर्नेल** के साथ आते हैं, लेकिन उनमें **32-बिट Android ROM (`armeabi-v7a`, कोई `/system/bin/linker64` नहीं)** चलती है।

### संगतता मैट्रिक्स
- **समर्थित:** 64-बिट AArch64 कर्नेल + 32-बिट ROM (`armv8l`) + **ARMv8.1+ LSE atomics**।
  - वास्तविक **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14)** पर `CLI 1.6.2 / Server 2.42.0` चलते हुए सत्यापित।
- **असमर्थित:** वास्तविक 32-बिट CPU (`armv7l`), **32-बिट कर्नेल** चलाने वाले 64-बिट CPU, या वे CPU जिनमें LSE atomics (`SIGILL`) नहीं हैं।

### हाइब्रिड मोड कैसे काम करता है
1. इंस्टॉल से पहले `AntigravityEngine.isAarch64KernelCapable()` एक **132-बाइट स्टैटिक AArch64 `exit(42)` ELF प्रोब** चलाता है। यदि यह `42` वापस नहीं करता है, तो इंस्टॉलेशन स्पष्टीकरण के साथ साफ़ तरीके से रुक जाता है।
2. इंस्टॉल के दौरान **>= 600 MB मुक्त इंटरनल स्टोरेज** आवश्यक है।
3. `packages-cf.termux.dev` से आधिकारिक **Termux `glibc 2.44` (`aarch64`)** डाउनलोड करता है (SHA-256 सत्यापित), `$PREFIX/glibc` में अनपैक करता है, अनावश्यक `include`/`share/i18n`/`share/locale` फ़ाइलें हटाता है, इन-प्लेस `com.termux` → `com.agy.os` पैच करता है, और `etc/hosts`, `etc/nsswitch.conf`, `etc/host.conf` तथा `etc/resolv.conf` लिखता है।
4. `wallentx/antigravity-cli-termux` से `agy.va39` को `$PREFIX/bin/agy.va39` में डाउनलोड करता है (`.bak` रोलबैक और `--version` सत्यापन के साथ; एग्ज़िट `132` का अर्थ है कि LSE atomics मौजूद नहीं हैं)।
5. `~/.local/bin/agy` पर एक **2-स्टेज क्लीन-एक्ज़ेक लॉन्चर** लिखता है (`$PREFIX/bin/agy` पर सिमलिंक किया हुआ) जो `LD_PRELOAD` और `LD_LIBRARY_PATH` अनसेट करता है, मेमोरी से 32-बिट `libtermux-exec.so` हटाने के लिए `$PREFIX/bin/sh` को पुनः exec करता है, `GODEBUG=netdns=cgo` और `SSL_CERT_FILE` सेट करता है, और `ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39` को exec करता है।
6. `AGY_CLI_DISABLE_AUTO_UPDATE=1` सेट करता है ताकि `agy` कभी भी 2-स्टेज लॉन्चर को ओवरराइट न करे।
7. वर्तमान सीमा: `armeabi-v7a` पर बिल्ट-इन Xray-core प्रॉक्सी अभी उपलब्ध नहीं है क्योंकि XTLS कोई `android-arm32` बाइनरी प्रकाशित नहीं करता।

---

## स्टॉक Termux से माइग्रेट करना

अपने मौजूदा स्टॉक Termux ऐप में यह चलाएँ:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
इसके बाद Antigravity खोलें और **Import Backup / Port Termux (.tar.zst)** चुनें। रीस्टोर के दौरान आंतरिक पाथ अपने-आप `com.termux` से `com.agy.os` पर रीमैप हो जाते हैं।
