# 03 — V2Ray प्रॉक्सी और रिमोट Hub

[← UI, कंट्रोल सेंटर और टर्मिनल](02-UI-Control-Center-and-Terminal.md) | [Wiki होम](README.md) | [अगला: अकाउंट, बैकअप और अपडेट →](04-Accounts-Backup-and-Updates.md)

## बिल्ट-इन V2Ray / Xray-Core प्रॉक्सी (बिना `VpnService`)

यह **`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`**, और **`AntigravityProxyTileService.kt`** में कार्यान्वित है।

सिस्टम VPN ऐप्स के विपरीत, यह प्रॉक्सी Android के `VpnService` स्लॉट पर कब्ज़ा किए बिना एक **ऐप-लोकल Xray-core प्रोसेस** (`~/.agy_proxy/xray`) चलाती है। आपके अन्य ऐप और सिस्टम VPN बिना किसी बदलाव के काम करते रहते हैं।

### समर्थित प्रोटोकॉल और ट्रांसपोर्ट
- **`VLESS`** — TCP, WebSocket (स्वतंत्र WS `host` के साथ), gRPC, XHTTP, REALITY, TLS, IPv6।
- **`VMess`** — मानक `vmess://` Base64 JSON कॉन्फ़िग।
- **`Trojan`** — TLS/WS/gRPC/TCP।
- **`Shadowsocks`** — मानक और SIP002 (पासवर्ड में `@` समर्थित)।
- **रॉ Xray JSON** — कस्टम Xray आउटबाउंड या पूर्ण JSON कॉन्फ़िग सीधे पेस्ट करें।

### `Xray-core v26.12.22+` कम्पैटिबिलिटी
- `V2RayConfigBuilder` सभी 4 प्रोटोकॉल के लिए **फ़्लैट आउटबाउंड `settings`** जनरेट करता है (`Xray-core v26.12.22+` के अनुकूल, जिसने पुराने `vnext`/`servers` रैपर हटा दिए थे)।
- पुराने कस्टम JSON कॉन्फ़िग को सुरक्षित रूप से **ऑटो-फ़्लैटन** किया जाता है और WebSocket `host` स्वतंत्र रूप से लिखा जाता है।
- डाउनलोड किए गए Xray आर्काइव को एक्सट्रैक्ट करने से पहले अपस्ट्रीम `SHA2-256` डाइजेस्ट फ़ाइलों से सत्यापित किया जाता है।

### प्रोफ़ाइल जोड़ना और प्रबंधित करना
- **एकल URI / रॉ JSON:** `vless://`, `vmess://`, `trojan://`, `ss://` या रॉ JSON पेस्ट करें।
- **QR कोड स्कैन:** कैमरे से सीधे स्कैन करें।
- **सब्सक्रिप्शन URL:** `http://` और `https://` को सपोर्ट करता है (रीडायरेक्ट फ़ॉलो करता है और यदि सक्षम हो तो सक्रिय प्रॉक्सी से रूट होता है), दोनों **प्लेन-टेक्स्ट URI सूचियाँ** और **Base64-एन्कोडेड** सूचियाँ।
  - अधिकतम **40 प्रोफ़ाइल** (`MAX_PROFILES = 40`), ऑटो-डीडुप्लिकेटेड, और एक ही एन्क्रिप्टेड Keystore बैच राइट में सेव।
  - त्वरित पुनः-इम्पोर्ट के लिए अंतिम सब्सक्रिप्शन URL याद रखता है।
  - *अभी समर्थित नहीं:* Clash/Mihomo YAML या Sing-box JSON सब्सक्रिप्शन, या स्वचालित बैकग्राउंड रिफ़्रेश।
- **लेटेंसी टेस्टिंग और सॉर्टिंग:** सक्रिय/सेव किए गए नोड्स का टेस्ट करता है और सबसे कम पिंग के अनुसार सॉर्ट करता है।
- **लाइफसाइकल सुरक्षा:** म्युटेक्स-संरक्षित स्टार्ट/स्टॉप रेस कंडीशन और अनाथ (orphan) `xray` प्रोसेस को रोकता है; बैकअप रीस्टोर से पहले भी Xray को स्वचालित रूप से रोक दिया जाता है।

### अलग-अलग हिस्सों के रूटिंग स्विच (`ProxyRoutingScope`)
केवल Antigravity के उन हिस्सों को रूट करें जिनकी आपको ज़रूरत है:
- **Hub (`hubEnabled`):** `agy --hub` को प्रॉक्सी एनवायरनमेंट वेरिएबल (`HTTP_PROXY`, `HTTPS_PROXY`, `ALL_PROXY`, `NO_PROXY`) पास करता है।
- **Downloads & Updates (`downloadsEnabled`):** CLI इंस्टॉलर, Xray-core डाउनलोडर और `InAppUpdater` APK डाउनलोड को प्रॉक्सी के माध्यम से रूट करता है।
- **WebView (`webViewEnabled`):** AndroidX `ProxyController` के ज़रिए प्रॉक्सी सेटिंग्स सख्ती से केवल ऐप के WebView पर लागू करता है।
- **Terminal (`terminalEnabled`):** नए बिल्ट-इन टर्मिनल सेशन के अंदर प्रॉक्सी एनवायरनमेंट वेरिएबल एक्सपोर्ट करता है (डिफ़ॉल्ट `false`)।

`NO_PROXY` हमेशा `localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16` को बाईपास करता है।

### `armeabi-v7a` (`arm7`) नोट
`XTLS/Xray-core` वर्तमान में केवल `Xray-android-arm64-v8a.zip` और `Xray-android-amd64.zip` प्रकाशित करता है (कोई `android-arm32` zip नहीं), इसलिए अभी `armeabi-v7a` डिवाइस पर इन-ऐप Xray प्रॉक्सी उपलब्ध नहीं है।

---

## Remote / Custom Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

फुलस्क्रीन Android UI को कहीं और चल रहे Hub से कनेक्ट करें — आपका PC, VPS, होम-लैब, या Google Remote Control:
- **Local Hub (डिफ़ॉल्ट):** फ़ोन के भीतर `http://localhost:4400`।
- **Google Remote Control:** `https://antigravity.google.com/` (सख्ती से HTTPS, WebView के अंदर Google OAuth समर्थित)।
- **Custom Remote Hub:** LAN (`192.168.x.x:4400`), Tailscale IP/MagicDNS, रिवर्स प्रॉक्सी (`https://hub.example.com`) या SSH टनल (`http://localhost:4400`)।
- **सेव की गई प्रोफ़ाइलें:** लेबल के साथ एकाधिक रिमोट Hub एंडपॉइंट स्टोर करें और एक टैप में स्विच करें।
- **QR पेयरिंग:** कैमरे से सीधे Hub URL स्कैन करें।
- **LAN एक्सपोज़र टॉगल:** लोकल Hub लॉन्च करते समय वैकल्पिक रूप से `ANTIGRAVITY_CDE=true` सेट करता है ताकि आपके LAN के अन्य डिवाइस उस तक पहुँच सकें।
- **Auth और SSL:** HTTP Basic Auth चुनौतियों और कस्टम गैर-Google Hubs पर सेल्फ-साइन्ड HTTPS प्रमाणपत्रों के लिए स्पष्ट प्रति-सेशन अनुमोदन प्रॉम्प्ट को सपोर्ट करता है। गैर-HTTPS रिमोट URL एक स्पष्ट सुरक्षा चेतावनी दिखाते हैं।
- **डायग्नोस्टिक्स इंटीग्रेशन:** सक्रिय Remote/Custom Hub स्थिति स्वचालित रूप से **View Hub Logs** और **Bug Reports** में दिखाई देती है।
