# 05 — भाषाएँ, सुरक्षा और डायग्नोस्टिक्स

[← अकाउंट, बैकअप और अपडेट](04-Accounts-Backup-and-Updates.md) | [Wiki होम](README.md)

## 9 भाषाएँ और स्मार्ट BiDi/RTL इंजन

यह **`AntigravityLocaleHelper.kt`** और **`AntigravityJsBridge.kt`** में कार्यान्वित है।

### समर्थित भाषाएँ
- **English** (`en`) — डिफ़ॉल्ट LTR
- **Persian / فارسی** (`fa`) — RTL
- **Arabic / العربية** (`ar`) — RTL
- **Hebrew / עברית** (`he`, Android रिसोर्स फ़ोल्डर `values-iw`) — RTL
- **Spanish / Español** (`es`) — LTR
- **Russian / Русский** (`ru`) — LTR
- **Turkish / Türkçe** (`tr`) — LTR
- **Hindi / हिन्दी** (`hi`) — LTR
- **Simplified Chinese / 简体中文** (`zh-CN`) — LTR

### विशेषताएँ
- **पूर्ण समानता (parity):** 430+ Android ऐप स्ट्रिंग्स + 58 बेस `agy_*` स्ट्रिंग्स + **1,018 Hub UI स्ट्रिंग्स**, सभी 8 अनूदित लोकेल में शून्य फ़ॉर्मैट-प्लेसहोल्डर त्रुटियों के साथ सत्यापित।
- **रनटाइम प्रगति स्थानीयकरण:** बैकअप और रीस्टोर, Xray-core डाउनलोडर, इन-ऐप अपडेटर और बग रिपोर्टिंग डायलॉग सभी स्थानीयकृत हैं।
- **तत्काल `document-start` स्मार्ट BiDi/RTL:** डिफ़ॉल्ट रूप से चालू, फ़ारसी/अरबी यूनिकोड रेंज तक सीमित ऑफ़लाइन **Vazirmatn** फ़ॉन्ट इंजेक्ट करता है ताकि अंग्रेज़ी और मोनोस्पेस टाइपोग्राफी अप्रभावित रहे।
- **सख्त LTR लॉकिंग:** कोड ब्लॉक, diff, टर्मिनल और बग रिपोर्ट JSON प्रीव्यू (`TEXT_DIRECTION_LTR` + `Gravity.START`) फ़ारसी, अरबी और हिब्रू में भी साफ़ और बाईं ओर संरेखित रहते हैं।

---

## ऐप लॉक और सुरक्षा आर्किटेक्चर

यह **`AntigravityLockController.kt`**, **`AntigravityLockStore.kt`**, और **`PatternLockView.kt`** में कार्यान्वित है।

### ऐप लॉक
- **3 अनलॉक विधियाँ:** Android **Biometric**, **न्यूमेरिक PIN**, या **3×3 पैटर्न**।
- बैकग्राउंड से लौटते समय **कॉन्फ़िगर करने योग्य ऑटो-लॉक देरी**।
- **Recent Apps गोपनीयता (`FLAG_SECURE`):** Android के ऐप स्विचर में संवेदनशील चैट/टर्मिनल सामग्री को छिपाता है।

### सुरक्षा सख्ती नियम (Hardening Rules)
- **लोकल ब्रिज ऑथ (`LocalBridgeServer.kt`):** `127.0.0.1:4401` पर बाउंड, `Origin` सत्यापित करता है, प्रति-इंस्टॉल 32-बाइट रैंडम टोकन (`~/.agy_bridge/bridge.token`, मोड `0600`) की आवश्यकता होती है।
- **नेटवर्क सुरक्षा (`network_security_config.xml`):** `antigravity.google.com`, `antigravity.google`, `accounts.google.com`, `github.com` और `api.github.com` के लिए HTTPS अनिवार्य करता है। `localhost`/`127.0.0.1` और उपयोगकर्ता द्वारा कॉन्फ़िगर किए गए LAN/Tailscale/SSH Hubs के लिए HTTP की अनुमति देता है।
- **WebView आइसोलेशन:** `file://` एक्सेस अक्षम; JS ब्रिज और फ़ाइल/माइक अनुमतियाँ सख्ती से `isTrustedHubUri` ओरिजिन तक सीमित।
- **एन्क्रिप्टेड स्टोरेज:** प्रॉक्सी प्रोफ़ाइल, अकाउंट स्नैपशॉट और लॉक सीक्रेट Android Keystore एन्क्रिप्शन (`ResilientCredentialCipher`) का उपयोग करते हैं।
- **लॉग रिडैक्शन (`AntigravityLogRedactor.kt`):** प्रॉक्सी URI, टोकन, API कुंजियाँ, कुकीज़, URL, IPv4 पते, ईमेल और निजी फ़ाइल पाथ को हटा देता है।

---

## ऑप्ट-इन एन्क्रिप्टेड बग रिपोर्टिंग (`BugReportManager.kt`, `BugReportPayloadBuilder.kt`)

पूरी नीति **[`docs/PRIVACY.md`](../../PRIVACY.md)** में देखें।

- **डिफ़ॉल्ट रूप से सख्ती से बंद** — अपडेट करने के बाद पहली बार लॉन्च होने पर केवल एक बार पूछता है और फिर कभी परेशान नहीं करता।
- **पारदर्शी JSON प्रीव्यू:** भेजने से पहले सटीक रिडैक्टेड JSON दिखाता है, जिसमें **डिवाइस मॉडल** और **लॉग** के लिए टॉगल तथा एक वैकल्पिक उपयोगकर्ता नोट शामिल होता है।
- **एंड-टू-एंड एन्क्रिप्शन:** gzip + **`RSA-OAEP-256 + AES-256-GCM`**, HTTPS पर `https://bugs.plazix.xyz/v1/report` को भेजा जाता है (यदि लोकल Xray प्रॉक्सी चल रही हो तो उसके माध्यम से रूट होता है)।
- **ज़ीरो IP लॉगिंग और ऑटो-डिलीट:** रिसीवर कोई IP या एक्सेस लॉग स्टोर नहीं करता; रिपोर्ट **14 दिनों** के बाद स्वतः डिलीट हो जाती हैं।

### कैप्चर किए गए डायग्नोस्टिक अनुभाग (जब Logs टॉगल चेक किया गया हो)
- **`=== diagnostics ===`:** `SUPPORTED_ABIS`, `is64bit`, हार्डवेयर/बोर्ड/SoC, `uname -a`, WebView पैकेज/संस्करण/versionCode, RAM (`totalMB`/`availMB`/`lowMem`), ऐप हीप और मुक्त डिस्क, सक्रिय नेटवर्क + VPN ट्रांसपोर्ट बूलियन, प्रॉक्सी रूटिंग स्कोप, Hub प्रोसेस `VmRSS`/`VmSize`/`Threads`, और `arm7` हाइब्रिड जाँचें (`k64`, `glibc`, `agy.va39`)।
- **`=== hub_probe ===`:** पोर्ट `4400` जाँच, सैनिटाइज़्ड `parsedHubUrl`, `127.0.0.1:4400` और `localhost:4400` के लिए लाइव HTTP प्रोब (`/` और `/main.js`, identity + gzip — स्टेटस, बाइट संख्या, समय), साथ ही नवीनतम DOM प्रोब।
- **`=== webview_events ===`:** प्रारंभिक `DOCUMENT_START_SCRIPT` हुक (`window.onerror`, `unhandledrejection`, विफल `<script>`/`<link>` टैग), `JS_ERR`/`JS_WARN` कंसोल इवेंट्स, `NET_ERR`, `HTTP_ERR`, `SSL_ERR`, `PAGE_START`/`PAGE_DONE`, `RENDER_GONE` (`rendererPriorityAtExit` सहित), और रीड-ओनली DOM/ResourceTiming प्रोब (`t+2s`, `t+7s`: `rootLen`, `readyState`, `hasHashTok`, `/main.js` टाइमिंग/बाइट्स, JS हीप `usedMB`/`limitMB`)।
- **लॉग टेल्स:** `agy.log`, `agy.log.prev`, `xray.log`, `install.log` (कुल अधिकतम `240` रिडैक्टेड लाइनें)।

**कभी नहीं भेजा जाता:** ईमेल, OAuth टोकन, कुकीज़, `#t=` Hub टोकन, प्रॉक्सी कॉन्फ़िग, सब्सक्रिप्शन URL, टर्मिनल हिस्ट्री, चैट टेक्स्ट, प्रोजेक्ट फ़ाइलें, हार्डवेयर ID या IP पते।

---

## समस्या निवारण (Troubleshooting)

- **Hub टर्मिनल में शुरू होता है लेकिन WebView खाली और काला दिखता है:**
  1. VPN/FakeIP सेटिंग्स जाँचें (कुछ समय के लिए VPN बंद करके देखें या `127.0.0.1:4400/#t=...` खोलने का प्रयास करें)।
  2. बिल्ट-इन टर्मिनल के अंदर `curl -sS -o /dev/null -w "%{http_code} %{size_download} %{time_total}s\n" http://127.0.0.1:4400/main.js` चलाकर टेस्ट करें (अपेक्षित आउटपुट: `200 15879908 ...`)।
  3. भारी बैकग्राउंड ऐप/टैब बंद करें (कम RAM होने पर ~16 MB `main.js` बंडल पार्स करते समय WebView रेंडरर बंद हो सकता है)।
  4. **`v1.3.3-beta1+`** पर एक रिडैक्टेड बग रिपोर्ट भेजें ताकि `webview_events` + `hub_probe` सटीक समस्या की पहचान कर सकें।
- **`arm7` इंस्टॉल कहता है कि 32-बिट कर्नेल असमर्थित है:** आपके फ़ोन में 32-बिट Linux कर्नेल या वास्तविक 32-बिट CPU (`armv7l`) है। 64-बिट AArch64 कर्नेल के बिना नेटिव `agy.va39` नहीं चल सकता।
- **`arm7` कोड `132` (`SIGILL`) के साथ बंद होता है:** आपके CPU में `agy.va39` द्वारा आवश्यक ARMv8.1+ LSE atomics नहीं हैं।
- **FakeIP `198.18.x.x:0: bind: cannot assign requested address`:** सुनिश्चित करें कि `$PREFIX/etc/hosts` और (`arm7` पर) `$PREFIX/glibc/etc/hosts` में `127.0.0.1 localhost` और `::1 localhost` मौजूद हैं।
- **Xray-core पुराने कस्टम JSON के साथ विफल होता है:** प्रोफ़ाइल अपडेट करें या पुनः इम्पोर्ट करें ताकि `V2RayConfigBuilder` `Xray-core v26.12.22+` के लिए आउटबाउंड `settings` को ऑटो-फ़्लैटन कर दे।
- **`x86_64` एम्यूलेटर पर कोई `android_amd64` CLI बाइनरी नहीं है:** यह अपेक्षित है (Google केवल `android_arm64` और `linux_amd64` प्रकाशित करता है)। ऐप को होस्ट `agy --hub` से जोड़ने के लिए **Remote / Custom Hub** का उपयोग करें।
