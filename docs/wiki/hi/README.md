# Android के लिए Antigravity Wiki (हिन्दी)

[English](../en/README.md) | [فارسی](../fa/README.md) | [العربية](../ar/README.md) | [עברית](../he/README.md) | [Español](../es/README.md) | [Русский](../ru/README.md) | [Türkçe](../tr/README.md) | **हिन्दी** | [简体中文](../zh-CN/README.md)

**Antigravity for Android** (`com.agy.os`) के पूर्ण दस्तावेज़ीकरण Wiki में आपका स्वागत है। यह एक अनौपचारिक, स्वतंत्र (standalone) Android ऐप है जो बिना root या PRoot के **Google Antigravity (`agy`)** को मूल रूप से Android पर चलाता है।

## अध्याय

1. **[01 — आर्किटेक्चर और सेटअप](01-Architecture-and-Setup.md)**
   बंडल किया गया Termux एनवायरनमेंट, `agy --hub`, `start_hub.sh` और `LocalBridgeServer` कैसे एक साथ काम करते हैं — साथ ही नया इंस्टॉल, प्रयोगात्मक `arm7` हाइब्रिड सपोर्ट (64-बिट कर्नेल / 32-बिट ROM), और स्टॉक Termux से माइग्रेशन।
2. **[02 — UI, कंट्रोल सेंटर और टर्मिनल](02-UI-Control-Center-and-Terminal.md)**
   फुलस्क्रीन WebView, `AntigravityJsBridge`, कंट्रोल सेंटर, मॉर्फिंग फ़्लोटिंग पिल, Quick Settings टाइल्स, मल्टी-टैब बिल्ट-इन टर्मिनल, Share Sheet इनबॉक्स, माइक्रोफ़ोन/STT, नोटिफ़िकेशन, निष्क्रिय स्लीप, और Android 13+ मोनोक्रोम आइकन।
3. **[03 — V2Ray प्रॉक्सी और रिमोट Hub](03-V2Ray-Proxy-and-Remote-Hub.md)**
   बिल्ट-इन Xray-core प्रॉक्सी (बिना `VpnService`), समर्थित प्रोटोकॉल, `Xray-core v26.12.22+` फ़्लैट आउटबाउंड फ़ॉर्मैट, सब्सक्रिप्शन, QR स्कैनिंग, अलग-अलग हिस्सों के रूटिंग स्विच, लेटेंसी टेस्ट, साथ ही Remote/LAN/Tailscale/SSH/Google Remote Control Hubs।
4. **[04 — अकाउंट, बैकअप और अपडेट](04-Accounts-Backup-and-Updates.md)**
   एन्क्रिप्टेड मल्टी-अकाउंट स्विचिंग और कोटा फ़ेलओवर, ऑफ़लाइन `.tar.zst` बैकअप और रीस्टोर (`zstd 1.5.7`), `SHA256SUMS.txt` सत्यापन के साथ `InAppUpdater`, बीटा चैनल, और प्रयोगात्मक क्षेत्र पात्रता बाईपास।
5. **[05 — भाषाएँ, सुरक्षा और डायग्नोस्टिक्स](05-Languages-Security-and-Diagnostics.md)**
   सभी 9 समर्थित भाषाएँ, स्मार्ट BiDi/RTL इंजन, ऐप लॉक (Biometric/PIN/Pattern), सुरक्षा आर्किटेक्चर, ऑप्ट-इन एन्क्रिप्टेड बग रिपोर्टिंग (`bugs.plazix.xyz`), और सामान्य समस्या निवारण चरण।

## संबंधित लिंक
- [मुख्य README](../../../README.md)
- [गोपनीयता और बग रिपोर्टिंग नीति](../../PRIVACY.md)
- [GitHub Releases](https://github.com/MasterPieceZez/antigravity-android/releases)
- [सभी Wiki भाषाएँ](../README.md)
