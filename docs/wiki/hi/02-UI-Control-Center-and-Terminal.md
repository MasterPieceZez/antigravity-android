# 02 — UI, कंट्रोल सेंटर और टर्मिनल

[← आर्किटेक्चर और सेटअप](01-Architecture-and-Setup.md) | [Wiki होम](README.md) | [अगला: V2Ray प्रॉक्सी और रिमोट Hub →](03-V2Ray-Proxy-and-Remote-Hub.md)

## फुलस्क्रीन WebView और JS ब्रिज

- **`AntigravityWebView.kt`:** Antigravity के फुलस्क्रीन इंटरफ़ेस, पुल-टू-रिफ़्रेश (`SwipeRefreshLayout`), ज़ूम सेटिंग्स और एज-टू-एज लेआउट के लिए अनुकूलित कस्टम WebView।
- **`AntigravityJsBridge.kt`:** सख्ती से विश्वसनीय Hub ओरिजिन (`isTrustedHubUri`) पर JavaScript इंजेक्ट करता है:
  - एजेंट पूर्णता सूचनाएँ जो नेटिव Android नोटिफ़िकेशन में फ़ॉरवर्ड होती हैं।
  - हेडर Controls बटन इंजेक्शन और नेटिव कंट्रोल सेंटर के साथ सिंक।
  - इमेज पेस्ट ब्रिज (`DataTransfer` / `ClipboardEvent`)।
  - स्पीच-टू-टेक्स्ट समस्या निवारण के लिए बिल्ट-इन माइक्रोफ़ोन टेस्टर कार्ड (`MediaRecorder`)।
  - स्मार्ट BiDi/RTL इंजन और वैकल्पिक Hub UI अनुवाद (देखें [अध्याय 05](05-Languages-Security-and-Diagnostics.md))।
- **`WebViewPopupHelper.kt`:** OAuth/addon पॉपअप विंडो को सुरक्षित रूप से संभालता है, बाहरी सबफ़्रेम को सीमित करता है, HTTP Basic Auth डायलॉग संभालता है, और कस्टम Hub सेल्फ-साइन्ड SSL अनुमोदन (प्रति सेशन) प्रबंधित करता है।
- **`AntigravityFileHelper.kt`:** नेटिव फ़ाइल अपलोड/डाउनलोड प्रबंधन, जिसमें `blob:`/`data:` Base64 स्ट्रीमिंग डाउनलोड (25 MB सीमा), RFC 5987 फ़ाइल नाम डिकोडिंग, magic-byte MIME रिपेयर, बिना ओवरराइट वाले अद्वितीय फ़ाइल नाम और सख्त `isTrustedHubUri` जाँच शामिल हैं।

## कंट्रोल सेंटर (`ControlCenterSheetController.kt`)

एक एकॉर्डियन-स्टाइल बॉटम शीट जो लाइव Hub पैलेट (`HubThemeSnapshot.kt`) से स्वचालित रूप से थीम होती है। इसमें ये अनुभाग शामिल हैं:
- **Hub और स्थिति:** Hub चलने की स्थिति, ABI/RAM/संस्करण जानकारी, Restart Hub, Open in Terminal, View Hub Logs, Export Redacted Diagnostics।
- **अकाउंट:** मल्टी-अकाउंट स्विचर, एन्क्रिप्टेड स्नैपशॉट जोड़ें/हटाएँ, सक्रिय ईमेल, कोटा फ़ेलओवर।
- **V2Ray / प्रॉक्सी:** प्रोफ़ाइल पिकर, सब्सक्रिप्शन, QR स्कैन, रॉ JSON इम्पोर्ट, लेटेंसी टेस्ट, सबसे तेज़ नोड सॉर्ट, अलग-अलग हिस्सों के रूटिंग स्विच (`Hub`, `Downloads & Updates`, `WebView`, `Terminal`)।
- **Remote / Custom Hub:** Local Hub, Google Remote Control या सेव किए गए LAN/Tailscale/SSH-tunnel Hubs के बीच स्विच करें।
- **डिस्प्ले और अनुभव:** भाषा पिकर (9 भाषाएँ), स्मार्ट BiDi/RTL टॉगल, फ़्लोटिंग पिल मोड, पुल-टू-रिफ़्रेश टॉगल, WebView टेक्स्ट ज़ूम, Keep Screen On।
- **पावर और बैकग्राउंड:** CPU वेक लॉक, कॉन्फ़िगर करने योग्य निष्क्रिय Hub स्लीप टाइमर, बैकग्राउंड नोटिफ़िकेशन।
- **सुरक्षा और गोपनीयता:** ऐप लॉक (Biometric / PIN / 3×3 पैटर्न), ऑटो-लॉक टाइमआउट, Recent Apps गोपनीयता (`FLAG_SECURE`), वैकल्पिक Region Eligibility Bypass (स्पष्ट अस्वीकरण के साथ), ऑप्ट-इन एन्क्रिप्टेड बग रिपोर्टिंग टॉगल + **Preview & Send Bug Report**।
- **बैकअप और अपडेट:** पूर्ण/चयनात्मक `.tar.zst` बैकअप और रीस्टोर, Last backup संकेतक, Check for Updates, Beta Update Channel टॉगल।

## फ़्लोटिंग पिल (`FloatingPillController.kt`)

- चैट स्क्रीन को अव्यवस्थित किए बिना **Control Center**, **Built-in Terminal**, और कोलैप्स/एक्सपैंड तक त्वरित पहुँच के लिए मॉर्फिंग और ड्रैगेबल फ़्लोटिंग पिल।
- WebView, Terminal, Splash और App Lock दृश्यों के बीच स्विच करते समय स्वचालित रूप से अपनी स्थिति और दृश्यता समायोजित करती है।

## बिल्ट-इन मल्टी-टैब टर्मिनल (`EmbeddedTerminalController.kt`)

- ऐप छोड़े बिना सीधे Hub के ऊपर वास्तविक Termux शेल सेशन लॉन्च करता है।
- **मल्टी-टैब सपोर्ट:** एकाधिक टर्मिनल सेशन बनाएँ, स्विच करें और बंद करें।
- **त्वरित एक्शन:** **Paste**, **Clear**, और फ़ॉन्ट ज़ूम इन/आउट कंट्रोल।
- **अतिरिक्त कुंजी पंक्ति (`AntigravityKeyboardHandler.kt`):** `ESC`, `TAB`, स्टिकी `CTRL` / `ALT`, एरो कीज़ और सामान्य डेवलपर सिंबल्स।
- जब प्रॉक्सी सक्षम हो, तो V2Ray / Proxy में मौजूद **Terminal** रूटिंग स्विच का पालन करता है।

## Quick Settings टाइल्स

- **`AntigravityTileService.kt`:** Android की Quick Settings शेड से सीधे Antigravity लॉन्च करें या उस पर वापस लौटें।
- **`AntigravityProxyTileService.kt`:** ऐप खोले बिना Quick Settings से इन-ऐप Xray-core प्रॉक्सी चालू/बंद करें।

## Share Sheet इनबॉक्स, माइक्रोफ़ोन और नोटिफ़िकेशन

- **Share Sheet (`TermuxOpenReceiver.java`):** किसी भी Android ऐप से फ़ाइलें, टेक्स्ट या इमेज सीधे Antigravity में शेयर करें (`~/inbox`, फ़ॉलबैक `Download/AntigravityInbox`)।
- **माइक्रोफ़ोन / स्पीच-टू-टेक्स्ट:** WebView केवल विश्वसनीय Hub ओरिजिन के लिए `RESOURCE_AUDIO_CAPTURE` माँगता है और Android के रनटाइम `RECORD_AUDIO` अनुमति प्रॉम्प्ट को साफ़ तरीके से फ़ॉरवर्ड करता है।
- **नोटिफ़िकेशन (`AntigravityNotifier.kt`):** बैकग्राउंड एजेंट कार्य समाप्त होने पर Android सूचनाएँ, साथ ही अपडेट/स्टेटस अलर्ट भेजता है।
- **बैकग्राउंड और निष्क्रिय स्लीप (`AntigravityBackgroundController.kt`):** कॉन्फ़िगर किए गए निष्क्रिय मिनटों के बाद Hub स्लीप, सक्रिय कार्यों के दौरान स्वचालित वेक लॉक और बैटरी ऑप्टिमाइज़ेशन स्थिति को प्रबंधित करता है।
- **नेटवर्क मॉनिटर (`AntigravityNetworkMonitor.kt`):** कनेक्टिविटी परिवर्तनों पर नज़र रखता है और स्वचालित Hub/WebView रीकनेक्ट बैनर ट्रिगर करता है।
- **रिसोर्स मॉनिटर (`AntigravityResourceMonitor.kt`):** ऐप PSS RAM, Hub RSS RAM और CLI संस्करण (`probeBinaryVersion()`, 5s टाइमआउट + पाइप ड्रेन के साथ) मापता है।

## थीम सिंक और Android 13+ मोनोक्रोम आइकन

- **`HubThemeSnapshot.kt` & `AntigravityDialogHelper.kt`:** Hub से लाइट/डार्क रंग निकालता है ताकि कंट्रोल सेंटर शीट्स और डायलॉग सहजता से मेल खाएँ।
- **Android 13+ थीम्ड आइकन:** दोनों अडैप्टिव लॉन्चर आइकन XML में `<monochrome>` के ज़रिए `ic_antigravity_monochrome.xml` जोड़ा गया है।
