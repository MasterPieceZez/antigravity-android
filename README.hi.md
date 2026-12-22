# Android के लिए Antigravity

[English](README.md) | [فارسی](README.fa.md) | [العربية](README.ar.md) | [עברית](README.he.md) | [Español](README.es.md) | [Русский](README.ru.md) | [Türkçe](README.tr.md) | **हिन्दी** | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/MasterPieceZez/antigravity-android?color=3B82F6&label=release)](https://github.com/MasterPieceZez/antigravity-android/releases) [![Build](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml/badge.svg?branch=main)](https://github.com/MasterPieceZez/antigravity-android/actions/workflows/build-release.yml) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%20x86__64%20%7C%20armeabi--v7a%20(exp)%20%7C%20universal-14171D) ![License](https://img.shields.io/badge/license-GPL--3.0-22C55E)

**Google Antigravity (`agy`)** के लिए एक अनौपचारिक, स्वतंत्र (standalone) Android ऐप। यह Termux Linux एनवायरनमेंट को एक ही APK (`com.agy.os`) में बंडल करता है, बिना root या PRoot के स्थानीय रूप से `agy --hub` चलाता है, और Antigravity Web UI को फुलस्क्रीन WebView में खोलता है।

> यह Google LLC या Termux प्रोजेक्ट से संबद्ध नहीं है।
>
> **पूर्ण दस्तावेज़ीकरण Wiki:** [Wiki ब्राउज़ करें (सभी 9 भाषाएँ)](docs/wiki/README.md) · [हिन्दी Wiki](docs/wiki/hi/README.md)

## प्रीव्यू

![Antigravity for Android UI Preview](docs/preview.png)

## इसमें क्या शामिल है

- **स्टैंडअलोन Linux एनवायरनमेंट (`com.agy.os`):** Termux bootstrap, foreground service और मल्टी-टैब टर्मिनल को एक ही APK में बंडल करता है — मूल (stock) Termux के साथ बिना किसी टकराव के इंस्टॉल होता है।
- **फुलस्क्रीन Hub WebView + Remote Hubs:** लोकल `agy --hub` (`localhost:4400`) चलाता है या Remote/Custom Hubs (LAN, Tailscale, SSH tunnel, Google Remote Control) से कनेक्ट होता है; इसमें OAuth/addon popups, HTTP Basic Auth, सेल्फ-साइन्ड SSL प्रॉम्प्ट, QR पेयरिंग, माइक्रोफ़ोन इनपुट और नेटिव अपलोड/डाउनलोड (RFC 5987 + magic-byte MIME रिपेयर) शामिल हैं।
- **इन-ऐप V2Ray / Xray-core प्रॉक्सी (बिना `VpnService`):** `VLESS` (REALITY / XHTTP / gRPC / WS / TCP / IPv6), `VMess`, `Trojan` और `Shadowsocks` (SIP002 सहित), प्लेन/Base64 सब्सक्रिप्शन URL (अधिकतम 40 प्रोफ़ाइल), QR स्कैन, रॉ Xray JSON, लेटेंसी टेस्टिंग और सबसे तेज़ नोड सॉर्टिंग, `Xray-core v26.12.22+` फ़्लैट आउटबाउंड कम्पैटिबिलिटी, अलग-अलग हिस्सों के लिए रूटिंग स्विच (Hub, Downloads & Updates, WebView, Terminal), और Quick Settings प्रॉक्सी टाइल को सपोर्ट करता है।
- **9 भाषाएँ + स्मार्ट BiDi/RTL:** **English (`en`), Persian (`fa`), Arabic (`ar`), Hebrew (`he`), Spanish (`es`), Russian (`ru`), Turkish (`tr`), Hindi (`hi`) और Simplified Chinese (`zh-CN`)** में पूर्ण Android UI और Hub UI अनुवाद, ऑफ़लाइन **Vazirmatn** फ़ॉन्ट, और कोड ब्लॉक, diff, JSON प्रीव्यू व टर्मिनल के लिए सख्त LTR लॉकिंग।
- **मल्टी-अकाउंट स्विचिंग और फ़ेलओवर:** Android Keystore द्वारा एन्क्रिप्टेड क्रेडेंशियल स्नैपशॉट और कोटा समाप्त होने पर सेव किए गए खातों के बीच स्वचालित फ़ेलओवर।
- **ऐप लॉक और गोपनीयता:** Biometric, न्यूमेरिक PIN या 3×3 पैटर्न लॉक, कॉन्फ़िगर करने योग्य ऑटो-लॉक देरी, और Recent Apps गोपनीयता (`FLAG_SECURE`)।
- **कंट्रोल सेंटर और फ़्लोटिंग पिल:** Hub थीम से मेल खाने वाला एकॉर्डियन कंट्रोल सेंटर, Quick Settings टाइल्स, निष्क्रिय Hub स्लीप/ऑटो-वेकलॉक, एजेंट पूर्णता सूचनाएँ, और Share Sheet इनबॉक्स (`~/inbox` या `Download/AntigravityInbox`)।
- **मल्टी-टैब बिल्ट-इन टर्मिनल:** Paste/Clear एक्शन, अतिरिक्त कुंजियाँ (`ESC`, `TAB`, स्टिकी `CTRL`/`ALT`, एरो कीज़, सिंबल्स), और फ़ॉन्ट ज़ूम कंट्रोल।
- **ऑफ़लाइन बैकअप और Termux माइग्रेशन:** चयनात्मक या पूर्ण `.tar.zst` बैकअप के लिए बंडल किया गया `zstd 1.5.7`, `zstd -t` अखंडता (integrity) जाँच, `0755` अनुमति सुधार के साथ रीस्टोर, और स्टॉक Termux इंस्टॉल को पोर्ट करने की सुविधा।
- **इन-ऐप अपडेटर:** पिन किए गए GitHub रिलीज़ URL, `SHA256SUMS.txt` सत्यापन, ऑप्ट-इन बीटा चैनल, और हल्के `lite` अपडेट जो आपके Linux एनवायरनमेंट को सुरक्षित रखते हैं।
- **ऑप्ट-इन एन्क्रिप्टेड बग रिपोर्टिंग:** डिफ़ॉल्ट रूप से सख्ती से **बंद**, केवल एक बार प्रॉम्प्ट, टॉगल के साथ सटीक JSON प्रीव्यू, गहरी रिडैक्शन (deep redaction), और `RSA-OAEP-256 + AES-256-GCM` एन्क्रिप्शन (`https://bugs.plazix.xyz/v1/report`, ज़ीरो IP लॉगिंग, 14 दिनों में स्वतः विलोपन)। देखें [`docs/PRIVACY.md`](docs/PRIVACY.md)।
- **Android 13+ थीम्ड आइकन:** मोनोक्रोम अडैप्टिव लॉन्चर आइकन सपोर्ट।
- **प्रयोगात्मक `arm7` हाइब्रिड सपोर्ट:** **64-बिट AArch64 कर्नेल और 32-बिट Android ROM** (`zygote32` / `armv8l`) वाले बजट फ़ोन के लिए `armeabi-v7a` APK, जो आइसोलेटेड `glibc 2.44` + `agy.va39` का उपयोग करता है।

## सेटअप

### नया इंस्टॉल (Fresh Install)
1. [Releases](https://github.com/MasterPieceZez/antigravity-android/releases) से सही APK डाउनलोड करें:
   - **सामान्य 64-बिट फ़ोन:** `AntigravityStandalone-v<version>-arm64-v8a.apk` (अनुशंसित)
   - **x86_64 एम्यूलेटर / Chromebook:** `AntigravityStandalone-v<version>-x86_64.apk`
   - **प्रयोगात्मक 32-बिट ROM + 64-बिट कर्नेल वाले फ़ोन (जैसे Galaxy A13 `SM-A137F`):** `AntigravityStandalone-v<version>-armeabi-v7a.apk` (देखें [आर्किटेक्चर और सेटअप Wiki](docs/wiki/hi/01-Architecture-and-Setup.md))
   - **इन-प्लेस ऐप अपडेट (आपका एनवायरनमेंट सुरक्षित रहता है):** `AntigravityUpdate-v<version>-universal-lite.apk`
2. ऐप खोलें, माँगे जाने पर वैकल्पिक अनुमतियाँ दें, और **Install Antigravity Automatically** पर टैप करें।

### मौजूदा Termux इंस्टॉल से पोर्ट करें
अपने मौजूदा Termux ऐप में यह कमांड चलाएँ:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
इसके बाद Antigravity खोलें और **Import Backup / Port Termux (.tar.zst)** चुनें। आर्काइव के पाथ अपने-आप `com.agy.os` पर रीमैप हो जाते हैं।

## दस्तावेज़ीकरण Wiki

| विषय | विवरण |
|---|---|
| [Wiki होम](docs/wiki/hi/README.md) | अवलोकन और त्वरित नेविगेशन |
| [01 — आर्किटेक्चर और सेटअप](docs/wiki/hi/01-Architecture-and-Setup.md) | आंतरिक कार्यप्रणाली, `com.agy.os`, नया इंस्टॉल, `arm7` हाइब्रिड, Termux माइग्रेशन |
| [02 — UI, कंट्रोल सेंटर और टर्मिनल](docs/wiki/hi/02-UI-Control-Center-and-Terminal.md) | WebView, कंट्रोल सेंटर, फ़्लोटिंग पिल, टर्मिनल, टाइल्स, नोटिफ़िकेशन |
| [03 — V2Ray प्रॉक्सी और रिमोट Hub](docs/wiki/hi/03-V2Ray-Proxy-and-Remote-Hub.md) | Xray-core प्रॉक्सी, रूटिंग स्विच, सब्सक्रिप्शन, LAN/Tailscale/SSH Hubs |
| [04 — अकाउंट, बैकअप और अपडेट](docs/wiki/hi/04-Accounts-Backup-and-Updates.md) | मल्टी-अकाउंट Keystore, `.tar.zst` बैकअप/रीस्टोर, `InAppUpdater` |
| [05 — भाषाएँ, सुरक्षा और डायग्नोस्टिक्स](docs/wiki/hi/05-Languages-Security-and-Diagnostics.md) | 9 भाषाएँ, RTL/BiDi, ऐप लॉक, एन्क्रिप्टेड बग रिपोर्टिंग, समस्या निवारण |

## सुरक्षा नोट्स
- `127.0.0.1:4401` पर मौजूद लोकल ब्रिज `Origin` हेडर को सत्यापित करता है और `~/.agy_bridge/bridge.token` (`0600`) पर प्रति-इंस्टॉल रैंडम टोकन माँगता है।
- `network_security_config.xml` Google Remote Control, OAuth और GitHub डोमेन के लिए HTTPS अनिवार्य करता है, जबकि `localhost`/`127.0.0.1` और उपयोगकर्ता द्वारा कॉन्फ़िगर किए गए LAN/Tailscale/SSH Hubs के लिए HTTP की अनुमति देता है (गैर-HTTPS रिमोट URL के लिए इन-ऐप चेतावनी के साथ)। WebView में `file://` एक्सेस अक्षम है।
- वैकल्पिक बग रिपोर्टिंग **डिफ़ॉल्ट रूप से बंद** है, भेजने से पहले प्रीव्यू की जा सकती है, गहराई से रिडैक्ट की जाती है और एंड-टू-एंड एन्क्रिप्टेड (`RSA-OAEP-256 + AES-256-GCM`) होती है। देखें [`docs/PRIVACY.md`](docs/PRIVACY.md)।

## समर्थन और दान

- **Daramet:** [@Masterpiecezez](https://daramet.com/Masterpiecezez) (`https://daramet.com/Masterpiecezez`)
- **नेटवर्क:** TON (The Open Network)
- **एसेट:** Gram (`GRAM`)
- **वॉलेट पता:** `UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM`

## लाइसेंस
- **GPL-3.0**, [termux/termux-app](https://github.com/termux/termux-app) से फ़ोर्क किया गया।
- AI की सहायता से निर्मित और वास्तविक हार्डवेयर पर परीक्षित (POCO X3 NFC, POCO X3 GT, POCO X6 PRO, Samsung Galaxy A55, Samsung Galaxy A36, और `arm7` हाइब्रिड रेफ़रेंस Samsung Galaxy A13 `SM-A137F`)।
