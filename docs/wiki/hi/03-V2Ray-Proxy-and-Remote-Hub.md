# 03 — V2Ray प्रॉक्सी और रिमोट Hub (पूर्ण संदर्भ)

[← UI, कंट्रोल सेंटर और टर्मिनल](02-UI-Control-Center-and-Terminal.md) | [Wiki होम](README.md) | [अगला: अकाउंट, बैकअप और अपडेट →](04-Accounts-Backup-and-Updates.md)

![V2Ray / Proxy Panel](../assets/hi/03-proxy.webp)

## 1. बिल्ट-इन V2Ray / Xray-Core प्रॉक्सी (बिना `VpnService`)

**`AntigravityProxyConfig.kt`**, **`AntigravityProxyManager.kt`**, और **`AntigravityProxyTileService.kt`** में लागू किया गया है। Android के `VpnService` स्लॉट पर कब्ज़ा किए बिना एक ऐप-लोकल Xray-core बाइनरी (`~/.agy_proxy/xray`) चलाता है, इसलिए आपके अन्य ऐप्स और सिस्टम VPN अप्रभावित रहते हैं।

### पोर्ट्स, पथ, env और प्रीफ़रेंस की
- **लोकल SOCKS5 इनबाउंड:** `127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`, `auth: "noauth"`, `udp: true`)
- **लोकल HTTP इनबाउंड:** `127.0.0.1:20809` (`DEFAULT_HTTP_PORT`)
- **दोनों इनबाउंड्स पर स्निफ़िंग:** `enabled: true`, `destOverride: ["http","tls","quic"]`, `routeOnly: true`
- **`~/.agy_proxy/` के अंतर्गत फ़ाइलें:** `xray` (यदि `> 100 KB` हो तो इंस्टॉल, `0755`), `config.json` (`0600`), `xray.log` (`0600`), `xray.pid`, `version`, वैकल्पिक `geoip.dat` / `geosite.dat`
- **Xray चाइल्ड env:** `XRAY_LOCATION_ASSET=$PROXY_DIR`, `GOMEMLIMIT=48MiB`, `GOGC=50`
- **Keystore एन्क्रिप्शन:** `ResilientCredentialCipher` के माध्यम से अलियास `antigravity_proxy_profiles_v1`
- **SharedPreferences (`antigravity_prefs`):** `agy_proxy_enabled` (`false`), `agy_proxy_active_id`, `agy_proxy_profiles_enc`, `agy_proxy_scope_hub` (`true`), `agy_proxy_scope_downloads` (`true`), `agy_proxy_scope_webview` (`true`), `agy_proxy_scope_terminal` (`false`), `agy_proxy_last_sub_url` (`""`)

### सीमाएँ और टाइमआउट
- **`MAX_PROFILES = 40`** (जोड़ने, सहेजने, एक्सपोर्ट, इम्पोर्ट, सब्सक्रिप्शन मर्ज पर लागू)
- **`MAX_SUBSCRIPTION_BYTES = 2 MiB`** (`connect 8s`, `read 15s`, रीडायरेक्ट्स का पालन करता है)
- **Xray रिलीज़ टैग लुकअप:** `connect 6s`, `read 8s` (फ़ॉलबैक कॉन्स्टेंट: `v26.11.9`)
- **डाउनलोड कनेक्शन:** `connect 10s`, `read 30s`, अधिकतम `5` रीडायरेक्ट्स (HTTPS अलाउलिस्ट: `github.com`, `api.github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`, `github-releases.githubusercontent.com`)
- **बाइनरी संस्करण प्रोब:** `xray version`, टाइमआउट `5s`
- **स्टार्टअप बाइंड प्रतीक्षा:** `127.0.0.1:20809` को पोल करते हुए `35 × 100ms` (`3.5s`)
- **स्टॉप अनुक्रम:** `SIGTERM` (सत्यापित कि `/proc/<pid>/cmdline` में `"xray"` है), `3 × 50ms`, फिर `SIGKILL`
- **सक्रिय HTTP पिंग (`testLatencyMs`):** `127.0.0.1:20809` के माध्यम से `GET https://www.gstatic.com/generate_204` (`5s` टाइमआउट, HTTP `200..399`)
- **बैच TCP पिंग (`testAllProfilesLatencyAndPickFastest`):** `Semaphore(6)` के साथ रॉ TCP `Socket.connect`, `3s` टाइमआउट (पूर्ण TLS/REALITY हैंडशेक का परीक्षण **नहीं** करता); अप्राप्य सेंटिनल `-2L`, अपरीक्षित `-1L`

### समर्थित URI स्कीम्स और प्रोटोकॉल
- **`vless://`** — डिफ़ॉल्ट पोर्ट `443`, `encryption` डिफ़ॉल्ट `"none"`, वैकल्पिक `flow`, डिफ़ॉल्ट सुरक्षा `"none"`
- **`vmess://`** — Base64 JSON (`add`, `port`, `id`, `aid`, `scy`, `ps`, `net`, `tls`, `sni`, `host`, `path`, `alpn`, `fp`)
- **`trojan://`** — डिफ़ॉल्ट पोर्ट `443`, userInfo से पासवर्ड, डिफ़ॉल्ट सुरक्षा `"tls"`
- **`ss://`** — SIP002 (`base64(method:password)@host:port` या प्लेनटेक्स्ट, पासवर्ड के अंदर `@` समर्थित) और लीगेसी `base64(method:password@host:port)`; IPv6 `[host]:port` समर्थित; `?plugin=...` अनदेखा किया जाता है
- **रॉ Xray JSON** — केवल डायरेक्ट पेस्ट (`{` से शुरू होना चाहिए और गैर-खाली `outbounds[]` होना चाहिए)

### ट्रांसपोर्ट और सुरक्षा ब्लॉक (`buildStreamSettings`)
- **सुरक्षा:** `tls` (`serverName`, `fingerprint`, `alpn[]`, `allowInsecure`) और `reality` (`serverName`, `fingerprint` डिफ़ॉल्ट `"chrome"`, `publicKey`/`pbk`, `shortId`/`sid`, `spiderX`/`spx`, `mldsa65Verify`/`pqv`)
- **ट्रांसपोर्ट:** `tcp`/`raw` (`headerType=http`), `ws` (`path`, स्वतंत्र `host`), `grpc` (`serviceName`, `authority`, `multiMode`), `httpupgrade` (`path`, `host`), `xhttp`/`splithttp` (`path`, `host`, `mode`, JSON `extra`), `http`/`h2` (`path`, कॉमा-स्प्लिट `host[]`)
- **डिफ़ॉल्ट DNS (शेयर-लिंक कॉन्फ़िग):** `https://1.1.1.1/dns-query`, `https://8.8.8.8/dns-query`, `localhost` (`queryStrategy: "UseIPv4"`)

### फ़्लैट आउटबाउंड सेटिंग्स और लीगेसी JSON ऑटो-फ़्लैटनिंग
- शेयर-लिंक पार्सर सीधे **फ़्लैट `settings`** आउटपुट करते हैं (आधुनिक `Xray-core v26.12.22+` के साथ संगत):
  - `vless`: `{address, port, id, encryption, flow?}`
  - `vmess`: `{address, port, id, alterId, security}`
  - `trojan`: `{address, port, password}`
  - `shadowsocks`: `{address, port, method, password}`
- **`flattenLegacyOutbound()`** (`buildFullXrayConfigJson` के दौरान स्वचालित रूप से चलता है) लीगेसी `settings.vnext[0].users[0]` (`vless`/`vmess`) और `settings.servers[0]` (`trojan`/`shadowsocks`) को फ़्लैट `settings` में बदल देता है।
- **`ensurePrivateBypassRouting()`** मौजूदा `routing.rules` में लूपबैक बाईपास नियम (`127.0.0.0/8`, `::1/128` → `direct`) पहले जोड़ता है, या एक पूर्ण प्राइवेट-रेंज बाईपास (`127/8`, `::1/128`, `10/8`, `172.16/12`, `192.168/16`) बनाता है।

### Xray-Core डाउनलोड और लोकल इम्पोर्ट
- पहले `Xray-android-arm64-v8a.zip` या `Xray-android-amd64.zip` + `.dgst` डाउनलोड करता है; एक्सट्रैक्ट करने से पहले `SHA2-256 = <64 hex>` सत्यापित करता है (मेल न खाने पर `SecurityException` फेंकता है)।
- **मैनुअल इम्पोर्ट (`importCoreFromUri`):** `.zip` (`PK`) या रॉ ELF (`\x7fELF`) स्वीकार करता है, `xray version` से संस्करण प्रोब करता है।
- **`armeabi-v7a` (`arm7`) सीमा:** `XTLS/Xray-core` कोई `android-arm32` आर्काइव प्रकाशित नहीं करता, इसलिए `selectXrayAssetName` `null` लौटाता है।

### सब्सक्रिप्शन (क्या समर्थित है और क्या नहीं)
- **समर्थित:** `http://` और `https://` URLs, प्लेन-टेक्स्ट URI सूचियाँ **या** Base64-एन्कोडेड URI सूचियाँ (मानक या URL-सेफ़ Base64), ट्रिम्ड URI द्वारा ऑटो-डिडुप्लीकेशन (अधिकतम 40 प्रोफ़ाइल), अंतिम URL याद रखा जाता है।
- **असमर्थित:** `hysteria2://`, `tuic://`, `wireguard://`, `socks://`, `ssr://`, Clash/Mihomo YAML, Sing-box JSON, SIP008 JSON, सब्सक्रिप्शन बॉडी के अंदर रॉ Xray JSON, `> 2 MiB` पेलोड, या स्वचालित बैकग्राउंड रिफ़्रेश।

### `ProxyRoutingScope` और फ़ेलओवर
- **`hubEnabled` (`true`):** `agy --hub` में `HTTP_PROXY`/`HTTPS_PROXY`/`http_proxy`/`https_proxy` (`http://127.0.0.1:20809`), `ALL_PROXY`/`all_proxy` (`socks5h://127.0.0.1:20808`), और `NO_PROXY`/`no_proxy` (`localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16`) इंजेक्ट करता है।
- **`downloadsEnabled` (`true`):** CLI इंस्टॉलर, Xray डाउनलोडर, और `InAppUpdater` को `getJavaNetProxy` के माध्यम से रूट करता है।
- **`webViewEnabled` (`true`):** AndroidX `ProxyController` (`127.0.0.1:20809`) का उपयोग करता है (`<-loopback>`, `localhost`, `127.0.0.1`, `[::1]`, RFC1918 रेंज को बाईपास करते हुए)।
- **`terminalEnabled` (`false`):** **नए** बिल्ट-इन टर्मिनल टैब में प्रॉक्सी env वेरिएबल्स एक्सपोर्ट करता है।
- **फ़ेलओवर (`startWithFailover`):** यदि सक्रिय नोड विफल होता है और `profiles.size > 1` है, तो दूसरों को बैच-पिंग करता है और सबसे तेज़ नोड का एक बार प्रयास करता है। `lifecycleMutex` `start()`, डाउनलोड प्रतिस्थापन, और इम्पोर्ट प्रतिस्थापन की सुरक्षा करता है।

---

## 2. रिमोट / कस्टम Hub (`RemoteHubController.kt`, `RemoteHubProfileStore.kt`)

![Remote / Custom Hub Dialog](../assets/hi/04-remote-hub.webp)

- **प्रोफ़ाइल स्टोर:** `antigravity_prefs` / `remote_hub_profiles_json`, **`MAX_PROFILES = 20`** (`{id, name, url, lastUsedAt}`), `id` या केस-इनसेंसिटिव `url` द्वारा डिडुप्लीकेटेड, `lastUsedAt` अवरोही क्रम में सॉर्ट किया गया।
- **URL नॉर्मलाइज़ेशन (`normalizeCustomHubUrl`):** `http://`/`https://` या बेयर `host:port[/path]` स्वीकार करता है (`^[A-Za-z0-9._\-\[\]]+:\d{1,5}(/.*)?$` से मेल खाता है, `http://` प्रीपेंड करता है), पोर्ट `1..65535`, `#t=` टोकन फ़्रैगमेंट सुरक्षित रखता है।
- **Google Remote Control:** `https://antigravity.google.com/` (कड़ाई से HTTPS, WebView के अंदर Google auth होस्ट्स की अनुमति देता है, कस्टम प्रोफ़ाइल के रूप में कभी स्वतः सहेजा नहीं जाता, सेल्फ़-साइन्ड SSL बाईपास की कभी अनुमति नहीं देता)।
- **LAN एक्सपोज़र (`expose_hub_lan`):** लोकल Hub लॉन्च करते समय `ANTIGRAVITY_CDE=true` सेट करता है और **Show LAN QR** अनलॉक करता है (`http://<lanIp>:4400/[#<fragment>]` को `560×560` ZXing QR के रूप में एन्कोड करता है)।
- **QR पेयरिंग:** डायलॉग खुला होने पर स्कैनिंग URL इनपुट भर देती है, या बंद होने पर सहेजने व कनेक्ट करने का संकेत देती है।
- **एंडपॉइंट प्रोब और ओरिजिन जाँच (`probeHubEndpoint`, 4s टाइमआउट):** `GET` (`100..599` रीचेबल) साथ ही `OPTIONS <origin>/exa.language_server_pb.LanguageServerService/Heartbeat` भेजता है; बिना `Access-Control-Allow-Origin` / `WWW-Authenticate` के HTTP `401`/`403` पर `ORIGIN_BLOCKED` (`ANTIGRAVITY_CDE=true` / `AGY_ALLOWED_DOMAINS`) की चेतावनी देता है। यदि `/#t=` टोकन गायब हो तो चेतावनी देता है।
- **HTTP Basic Auth:** `WebViewDatabase` में सहेजे गए क्रेडेंशियल जाँचता है; थीम्ड यूज़रनेम/पासवर्ड डायलॉग दिखाता है; **Clear saved logins** पुष्टि के बाद `WebViewDatabase` साफ़ करता है।
- **सेल्फ़-साइन्ड SSL स्वीकृति:** तब तक रद्द करता है जब तक कि सभी सत्य न हों: गैर-Google कस्टम Hub, गैर-खाली URL, Google auth/Remote Control URL नहीं, `isTrustedHubUri(url)`। स्वीकृति केवल **इन-मेमोरी सत्र-आधारित** होती है (`"$origin#${error.primaryError}"` द्वारा कुंजीबद्ध `sessionApprovedSslKeys`)।
- **क्लीयरटेक्स्ट HTTP चेतावनी:** जब भी `localhost`, `127.0.0.1`, या `::1` के अलावा किसी `http://` होस्ट से कनेक्ट किया जाता है तो नॉन-ब्लॉकिंग `Toast.LENGTH_LONG` चेतावनी दिखाता है।
