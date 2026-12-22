# Android के लिए Antigravity Wiki (हिन्दी)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | **हिन्दी** | [简体中文](../zh-CN/README.md)

**Antigravity for Android** (`com.agy.os`, वर्तमान सोर्स `v1.3.3-beta1` / `versionCode 144`, स्थिर `v1.3.2` / `versionCode 143`) के **हर सबसिस्टम, सेटिंग, पथ, पोर्ट, प्रीफ़रेंस की (pref key), सीमा, त्रुटि कोड और एज केस** के लिए पूर्ण, सोर्स-सत्यापित तकनीकी और उपयोगकर्ता संदर्भ।

![Antigravity Hub UI](../assets/hi/01-hub.webp)

## अध्याय

1. **[01 — आर्किटेक्चर और सेटअप](01-Architecture-and-Setup.md)**
   पूर्ण पैकेज लेआउट (`com.agy.os`), पोर्ट्स (`4400`, `4401`, `20808`, `20809`), `LocalBridgeServer` API और सुरक्षा, `start_hub.sh`/`xdg-open`/`dpkg_wrap.sh`, `com.termux`→`com.agy.os` 3-लेयर पैचिंग, कोल्ड लॉन्च से निष्क्रिय स्लीप तक सटीक लाइफ़साइकल, APK वेरिएंट, आधिकारिक बनाम प्रयोगात्मक `arm7` हाइब्रिड (`glibc 2.44` + `agy.va39` + 132-बाइट ELF प्रोब), `x86_64` सीमा (caveat), और Termux माइग्रेशन।
2. **[02 — UI, कंट्रोल सेंटर और टर्मिनल](02-UI-Control-Center-and-Terminal.md)**
   सभी **7 कंट्रोल सेंटर अकॉर्डियन** के हर बटन, स्विच, स्लाइडर, सारांश, डायलॉग और प्रीफ़रेंस की, Quick Actions बार, फ़्लोटिंग पिल ड्रैग/स्नैप/मॉर्फ़ मैकेनिक्स, बिल्ट-इन मल्टी-टैब टर्मिनल (12 अतिरिक्त कुंजियाँ, फ़ॉन्ट ज़ूम `16..56`), हार्डवेयर कीबोर्ड शॉर्टकट, `AntigravityJsBridge` (`agent_bridge.js`, माइक टेस्टर, गैलरी अटैच, स्वाइप-टू-प्रोजेक्ट्स, स्ट्रीम-रिज़्यूम गार्ड), फ़ाइल सीमाएँ/मैजिक बाइट्स/Share Sheet इनबॉक्स, निष्क्रिय स्लीप, वेक लॉक, नोटिफ़िकेशन, Quick Settings टाइल्स, और थीम सिंक।
3. **[03 — V2Ray प्रॉक्सी और रिमोट Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   लोकल Xray-core (`20808`/`20809`, बिना `VpnService`), सभी 4 URI प्रोटोकॉल + ट्रांसपोर्ट + REALITY/XHTTP/gRPC/WS पैरामीटर, SHA2-256 डाउनलोड/इम्पोर्ट फ़्लो, `v26.12.22+` फ़्लैट आउटबाउंड ऑटो-फ़्लैटनिंग, सब्सक्रिप्शन पार्सिंग सीमाएँ (Base64/प्लेन, `MAX_PROFILES=40`, 2 MiB कैप, क्या समर्थित नहीं है), `ProxyRoutingScope` env वेरिएबल्स और WebView `ProxyController` नियम, लेटेंसी और फ़ेलओवर, Quick Settings Proxy टाइल, `armeabi-v7a` सीमा (caveat), साथ ही Remote/Custom Hub URL नियम, Google Remote Control, LAN QR पेयरिंग (`ANTIGRAVITY_CDE=true`), Basic Auth, सेल्फ़-साइन्ड SSL, और क्लीयरटेक्स्ट चेतावनियाँ।
4. **[04 — अकाउंट, बैकअप और अपडेट](04-Accounts-Backup-and-Updates.md)**
   मल्टी-अकाउंट स्नैपशॉट स्टोरेज (5 मानक फ़ाइलें + रिकर्सिव खोज), `ResilientCredentialCipher` (`AGYENC1`/`AGYENC2` Keystore + फ़ॉलबैक की), कोटा फ़ेलओवर ट्रिगर/कूलडाउन (`30m`), रीकॉन्साइल लॉजिक, सभी 3 `BackupMode` (`FULL`, `PACKAGES_ONLY`, `CONFIG_PROJECTS`), `zstd 1.5.7` फ़्लैग्स और TOCTOU SHA-256 जाँच, एटॉमिक स्वैप और क्रैश रिकवरी, `chmod 0755` रिपेयर, Termux पोर्टिंग (`libagy_patch.so` `--tar`/`--check-tar`), `InAppUpdater` अलाउलिस्ट और `SHA256SUMS.txt` फ़्लो, एसेट प्राथमिकता, बीटा चैनल, ETag कैशिंग, और क्षेत्र पात्रता बाईपास।
5. **[05 — भाषाएँ, सुरक्षा और डायग्नोस्टिक्स](05-Languages-Security-and-Diagnostics.md)**
   सभी 9 लोकेल (`en`, `fa`, `ar`, `he`/`values-iw`, `es`, `ru`, `tr`, `hi`, `zh-CN`), स्ट्रिंग और JSON पैरिटी संख्या (`599`/`530`/`1018`), `persian_bidi.js` Vazirmatn `unicode-range` और LTR लॉकिंग, ऐप लॉक (`BIOMETRIC`/`PIN`/`PATTERN`, 4–8 अंक, 1000-राउंड SHA-256, 5-प्रयास/30s कूलडाउन, `FLAG_SECURE`), सभी 14 `AndroidManifest` अनुमतियाँ, `network_security_config.xml`, पूर्ण एन्क्रिप्टेड बग रिपोर्टिंग स्कीमा (`RSA-OAEP-256+A256GCM`, सभी 12 रिडक्शन रेजेक्स, नॉइज़ फ़िल्टर, फ़िंगरप्रिंट फ़ॉर्मूला, `v1.3.3-beta1` `diagnostics`/`hub_probe`/`webview_events`/`WEBVIEW_DIAG_JS`/`DOM_PROBE_JS`), ज्ञात UI खामियाँ/बग्स, और चरण-दर-चरण समस्या निवारण।

## संबंधित लिंक
- [मुख्य README](../../../README.md)
- [गोपनीयता और बग रिपोर्टिंग नीति](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [सभी Wiki भाषाएँ](../README.md)
