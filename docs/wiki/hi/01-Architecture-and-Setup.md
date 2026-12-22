# 01 — आर्किटेक्चर और सेटअप (पूर्ण संदर्भ)

[← Wiki होम](README.md) | [अगला: UI, कंट्रोल सेंटर और टर्मिनल →](02-UI-Control-Center-and-Terminal.md)

![Antigravity Hub UI](../assets/hi/01-hub.webp)

## 1. मुख्य पहचान, SDK लक्ष्य और बिल्ड कॉन्फ़िगरेशन

- **Application ID / `sharedUserId`:** `com.agy.os` (स्टॉक Termux `com.termux` के साथ बिना किसी टकराव के इंस्टॉल होता है)
- **SDK स्तर (`gradle.properties`):** `minSdkVersion=24` (Android 7.0), **`targetSdkVersion=28`** (Android 9 — आवश्यक ताकि ऐप-प्राइवेट स्टोरेज के अंदर के एग्जीक्यूटेबल्स बिना Android 10+ W^X `linker` प्रतिबंधों के सीधे चल सकें), `compileSdkVersion=36`, `ndkVersion=29.0.14206865`
- **Gradle सेटिंग्स:** `org.gradle.jvmargs=-Xmx3072M`, `parallel=true`, `caching=true`, `android.useAndroidX=true`, `markwonVersion=4.6.2`
- **ABI फ़िल्टर और स्प्लिट्स (`app/build.gradle`):** `arm64-v8a`, `x86_64`, `armeabi-v7a`, साथ ही `universalApk true` (`-PagyLiteUpdate=true` होने पर स्प्लिट्स अक्षम हो जाते हैं)
- **नेटिव पैकेजिंग:** `jniLibs.useLegacyPackaging = true`, `ndkBuild` द्वारा `libtermux-bootstrap.so` बनता है (`termux-bootstrap-zip.S` में `bootstrap-aarch64.zip`, `bootstrap-x86_64.zip`, या `bootstrap-arm.zip` एम्बेड होता है; लाइट बिल्ड में 1-बाइट स्टब निकलता है)
- **बंडल किए गए नेटिव CLI टूल:**
  - `libzstd_cli.so` — क्रॉस-कंपाइल्ड `zstd 1.5.7` (`SHA-256: eb33e51f49a15e023950cd7825ca74a4a2b43db8354825ac24fc1b7ee09e6fa3`, `-DZSTD_MULTITHREAD -DZSTD_NOBENCH -DZSTD_NODICT -DZSTD_DISABLE_ASM -fPIE -pie`)
  - `libagy_patch.so` — `tools/agy_patch.c` से कंपाइल्ड (`-O2 -std=c11 -Wall -Wextra -Werror -fPIE -pie`)
- **रिलीज़ बिल्ड:** `minifyEnabled true`, `shrinkResources true`, V1+V2+V3 साइनिंग (`AGY_KEYSTORE_PATH` / `_ALIAS` / `_PASSWORD` के ज़रिए)

### अपस्ट्रीम बूटस्ट्रैप आर्काइव (`bootstrap-2026.02.12-r1+apt.android-7`)
- `aarch64`: `ea2aeba8819e517db711f8c32369e89e7c52cee73e07930ff91185e1ab93f4f3`
- `x86_64`: `b7fd0f2e3a4de534be3144f9f91acc768630fc463eaf134ab2e64c545e834f7a`
- `arm`: `a38f4d3b2f735f83be2bf54eff463e86dc32a3e2f9f861c1557c4378d249c018`

---

## 2. सटीक ऑन-डिवाइस पथ और पोर्ट्स

### लोकल पोर्ट्स
- **`127.0.0.1:4400` / `localhost:4400` (`HUB_PORT`):** `agy --hub --hub-port=4400` Web UI और API सर्वर
- **`127.0.0.1:4401` (`BRIDGE_PORT`):** `LocalBridgeServer` नेटिव HTTP ब्रिज
- **`127.0.0.1:20808` (`DEFAULT_SOCKS_PORT`):** Xray-core SOCKS5 इनबाउंड (`auth: "noauth"`, `udp: true`)
- **`127.0.0.1:20809` (`DEFAULT_HTTP_PORT`):** Xray-core HTTP इनबाउंड

### फ़ाइलें और डायरेक्ट्रियाँ (`DEFAULT_FILES_DIR = /data/data/com.agy.os/files`)
- `$PREFIX` (`PREFIX_DIR`): `$FILES_DIR/usr`
- `$HOME` (`HOME_DIR`): `$FILES_DIR/home`
- `BRIDGE_DIR`: `$HOME/.agy_bridge`
- `AGY_BIN`: `$HOME/.local/bin/agy` (`arm64-v8a`/`x86_64` पर आधिकारिक बाइनरी; हाइब्रिड `arm7` पर 2-स्टेज लॉन्चर)
- `AGY_VA39_BIN`: `$PREFIX/bin/agy.va39` (हाइब्रिड `arm7` वास्तविक बाइनरी; `$PREFIX/bin/agy → $HOME/.local/bin/agy` के ज़रिए सिमलिंक्ड)
- `GLIBC_DIR`: `$PREFIX/glibc` (लोडर `GLIBC_LOADER`: `$PREFIX/glibc/lib/ld-linux-aarch64.so.1`, मार्कर `GLIBC_PATCH_MARKER`: `$PREFIX/glibc/.agy_patched_v244`)
- `BASH_BIN`: `$PREFIX/bin/bash`
- `$BRIDGE_DIR` में लॉग्स और रनटाइम स्टेट: `agy.log` (`agy.log.prev` में रोटेट किया जाता है), `install.log`, `hub.url` (`0600`), `hub.pid`, `bridge.token` (`0600`, 32 रैंडम बाइट्स = 64 हेक्स अक्षर), `pending_notify.json`, `pending_open_url`, `hub.lock/pid`
- ब्रिज स्क्रिप्ट्स: `$BRIDGE_DIR/start_hub.sh`, `$BRIDGE_DIR/dpkg_wrap.sh`, `$BRIDGE_DIR/agy_patch` (`libagy_patch.so` का सिमलिंक या कॉपी, `0755`), `$HOME/.local/bin/xdg-open` (`0755`)
- APT/dpkg हुक: `$PREFIX/etc/apt/apt.conf.d/99agy-dpkg`, `$PREFIX/bin/dpkg` → `$BRIDGE_DIR/dpkg_wrap.sh` (मूल बाइनरी `$PREFIX/bin/dpkg.real` पर सहेजी गई)
- डिफ़ॉल्ट Hub कॉन्फ़िगरेशन (`$HOME/.gemini/config/config.json`, `0600`, **केवल** नए इंस्टॉल पर सीड किया जाता है): `permissionPreset="AGENT_PERMISSION_PRESET_TURBO"`, `autoExecutionPolicy="CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"`, `browserJsExecutionPolicy="BROWSER_JS_EXECUTION_POLICY_TURBO"`, `nonWorkspaceFileAccessPolicy="AGENT_SETTING_POLICY_ALLOW"`, `enableTerminalSandbox=false`, `permissionGrantsV2Migrated=true`
- अकाउंट्स डायरेक्ट्री: `$BRIDGE_DIR/accounts/` (`0700`)
- प्रॉक्सी डायरेक्ट्री: `$HOME/.agy_proxy/` (`xray`, `config.json`, `xray.log`, `xray.pid`, `version`, `geoip.dat`, `geosite.dat`)
- स्टोरेज सिमलिंक: `$HOME/storage/shared` → `/storage/emulated/0`
- शेयर इनबॉक्स: `$HOME/inbox` (या सार्वजनिक Downloads एक्सेस के साथ `<Downloads>/AntigravityInbox`)
- `$PREFIX/tmp/` के अंतर्गत अस्थायी इंस्टॉल डायरेक्ट्रियाँ: `agy_a64_probe_<pid>`, `agy_glibc_setup`, `agy_arm7_upd`, `agy_curl_wrap`, `agy_install.sh`, `agydpkg.XXXXXX`

---

## 3. एनवायरनमेंट वेरिएबल्स और बंडल की गई ब्रिज स्क्रिप्ट्स

### `buildTermuxEnv()`
- `PREFIX`, `HOME`, `PATH="$HOME/.local/bin:$PREFIX/bin:/system/bin:/system/xbin"`, `TMPDIR="$PREFIX/tmp"`, `TERM="xterm-256color"`, `LANG="en_US.UTF-8"`, `AGY_ENABLE_HUB="1"`, `AGY_CLI_DISABLE_AUTO_UPDATE="1"`, `BROWSER="$HOME/.local/bin/xdg-open"`, `LD_PRELOAD="$PREFIX/lib/libtermux-exec.so"` (यदि मौजूद हो)
- `startHubAndBridge()` द्वारा जोड़ा गया: `ANTIGRAVITY_CDE="true"` (जब `expose_hub_lan` चालू हो), `AGY_FORCE_RESTART="1"` (फ़ोर्स्ड रीस्टार्ट पर), और जब Hub रूटिंग सक्षम हो तो Xray प्रॉक्सी वेरिएबल्स।
- `start_hub.sh` द्वारा जोड़ा गया: `RES_OPTIONS="attempts:2 timeout:2"`।
- इंस्टॉलर द्वारा जोड़ा गया: `DEBIAN_FRONTEND=noninteractive`, `APT_LISTCHANGES_FRONTEND=none`।

### `app/src/main/assets/agy_bridge/` (3 स्क्रिप्ट्स)
1. **`start_hub.sh`:** `$PREFIX/etc/hosts` में `127.0.0.1 localhost` और `::1 localhost ip6-localhost` सुनिश्चित करती है; `~/storage/shared` बनाती है; लीगेसी `bridge_server.py` को बंद करती है; एटॉमिक `mkdir` लॉक `$BRIDGE_DIR/hub.lock` प्राप्त करती है (15 पुनः प्रयास × `0.2s` = `3s`; यदि PID मृत हो या खाली PID फ़ाइल `5s` से पुरानी हो तो स्टेल माना जाता है); ज़ॉम्बी PIDs (`/proc/$p/stat` में `Z`) को अनदेखा करती है; `agy.log` → `agy.log.prev` रोटेट करती है; `AGY_FORCE_RESTART=1` को हैंडल करती है (SIGTERM के बाद `1s` प्रतीक्षा, फिर SIGKILL); `stdbuf -oL -eL` + `setsid`/`nohup` के ज़रिए `agy --hub --hub-port=4400` लॉन्च करती है और `hub.pid` लिखती है।
2. **`xdg-open`:** केवल `http://`/`https://` URL स्वीकार करती है, `$BRIDGE_DIR/pending_open_url` को एटॉमिक रूप से लिखती है (OAuth/बाहरी ब्राउज़र हैंडऑफ़ के लिए `FileObserver` और `pollForHubUrl` द्वारा देखा जाता है), और `agy.log` में `[xdg-open] <url>` लॉग करती है।
3. **`dpkg_wrap.sh`:** `$PREFIX/bin/dpkg` को प्रतिस्थापित करती है (मूल बाइनरी `dpkg.real` पर रहती है)। गैर-`.deb` कॉल्स के लिए सीधे आगे पास कर देती है। `.deb` फ़ाइलों या `.deb` वाली डायरेक्ट्रियों के लिए प्रत्येक पैकेज को अनपैक करती है, `DEBIAN/*` (`agy_patch --file`) और फ़ाइलसिस्टम टार स्ट्रीम (`agy_patch --tar`) को `com.termux`→`com.agy.os` में पैच करती है, `DEBIAN/md5sums` की पुनः गणना करती है, मेंटेनर स्क्रिप्ट्स को `0755` chmod करती है, `dpkg-deb -Znone` से रिपैक करती है, `dpkg.real` चलाती है, और `repair_wrapper_link` कॉल करती है ताकि `apt upgrade dpkg` रैपर को हटा न सके।

---

## 4. `LocalBridgeServer` HTTP API (`127.0.0.1:4401`)

### सुरक्षा और फ़्रेमिंग जाँच
- **बाइंड पुनः प्रयास:** 3 प्रयास (`500ms × attempt` बैकऑफ़), बैकलॉग `16`, सेमाफ़ोर `16` समवर्ती क्लाइंट्स, `soTimeout=5000ms`, अधिकतम हेडर `16 KB`, अधिकतम बॉडी `32 KB` (`413 payload_too_large`)।
- **`Host` सत्यापन:** `127.0.0.1`, `localhost`, `127.0.0.1:4401`, या `localhost:4401` होना चाहिए (अन्यथा `403 forbidden_host`)।
- **`Origin` सत्यापन (यदि मौजूद हो):** `http`/`https`, होस्ट `localhost`/`127.0.0.1`, पोर्ट `4400` या `4401` (अन्यथा `403 forbidden_origin`)।
- **`OPTIONS *`:** `204 No Content` CORS प्रीफ़्लाइट (कोई टोकन आवश्यक नहीं, `Max-Age: 600`)।
- **अन्य सभी विधियों पर प्रमाणीकरण:** `X-Bridge-Token` बनाम `~/.agy_bridge/bridge.token` पर कॉन्स्टेंट-टाइम `MessageDigest.isEqual` जाँच (अन्यथा `403 unauthorized`)।
- **फ़्रेमिंग:** चंक्ड ट्रांसफ़र (`501 chunked_unsupported`), नकारात्मक/अमान्य `Content-Length` (`400`), कटी हुई बॉडी (`400`), गलत फ़ॉर्मेट वाली रिक्वेस्ट लाइन (`400`) को अस्वीकार करता है। प्रतिक्रियाओं में `Cache-Control: no-store`, `Connection: close` शामिल होते हैं।

### एंडपॉइंट्स
- **`GET /health` → `200`:** `{"bridge":true,"agy_installed":<bool>,"hub_ready":<bool>,"hub_url":<string|null>,"auto_update_disabled":true}`
- **`POST /restart-agy`:** यदि पहले से रीस्टार्ट हो रहा हो तो `409 restart_in_progress` लौटाता है; अन्यथा `restartHub()` चलाता है, सफलता पर `com.agy.os.ACTION_HUB_URL_UPDATED` ब्रॉडकास्ट करता है, और `200` (`ok:true`) या `503` (`ok:false`) लौटाता है।
- **`POST /notify`:** JSON पार्स करता है (`title` डिफ़ॉल्ट `"Antigravity"` अधिकतम 120 अक्षर, `body` डिफ़ॉल्ट `"Agent task finished"` अधिकतम 500 अक्षर), नेटिव नोटिफ़िकेशन पोस्ट करता है, `200 {"ok":true}` लौटाता है।
- **फ़ॉलबैक → `404 {"ok":false,"error":"not_found"}`।**

---

## 5. कोल्ड लॉन्च से रनिंग तक का सटीक लाइफ़साइकल

1. **`AntigravityMainActivity.onCreate`:** `initPaths`, `BugReportManager.installCrashHandler`, `syncCustomHubOrigin`, एसिंक `AntigravityJsBridge.warmup` + `InAppUpdater.cleanupCachedUpdates`, `BackupRestoreEngine.recoverInterruptedRestoreIfNeeded`, प्रीफ़्स लोड करता है (`setup_dismissed`, `keep_screen_on`, रीसेंट्स प्राइवेसी), `TermuxService` को स्टार्ट और बाइंड करता है।
2. **`TermuxService`:** `AntigravityBackgroundController` शुरू करता है → `LocalBridgeServer` (`4401`), `$BRIDGE_DIR` पर inotify `FileObserver` (`pending_notify.json` और `pending_open_url` के लिए `CLOSE_WRITE | MOVED_TO`), और Hub मॉनिटर लूप लॉन्च करता है।
3. **बूटस्ट्रैप (`runBootstrapSequence`):** यदि `AGY_LITE_UPDATE && !isBootstrapReady()` हो तो `agy_splash_lite_error` के साथ रोकता है। `TermuxInstaller.setupBootstrapIfNeeded()` चलाता है, बूटस्ट्रैप पूर्ण चिह्नित करता है, `provisionBridgeAssets()` कॉल करता है (टोकन, डायरेक्ट्रियाँ, स्टोरेज सिमलिंक, नया `config.json`, स्क्रिप्ट्स, `agy_patch`, `dpkg` रैपर)।
4. **सेटअप स्क्रीन:** केवल तब दिखाई जाती है जब All Files Access या Battery Optimization छूट न हो और `!setup_dismissed` हो।
5. **CLI जाँच:** यदि `isCustomHubMode` या `isAgyInstalled()` हो, तो `bootAntigravityHub()` कॉल करता है; अन्यथा ऑनबोर्डिंग दिखाता है।
6. **Hub बूट और पोलिंग:** प्रॉक्सी शुरू/लागू करता है → यदि लोकल मोड हो, तो अकाउंट्स रीकॉन्साइल करता है और `start_hub.sh` चलाता है → `pollForHubUrl(20000L)` (हर `150ms` में पोल; यदि Google OAuth URL दिखे तो समय-सीमा `+180s` बढ़ाता है; `HUB_URL_REGEX` + `isHubHttpReady()` HTTP `100..499` से मेल करता है; यदि बिना `#t=` टोकन के `>= 4s` तक HTTP तैयार रहे तो `parseAnyHubUrlFromLog() ?: "http://localhost:4400/"` पर फ़ॉलबैक करता है)।
   - `restartHub()` `35000ms` टाइमआउट का उपयोग करता है; रीकनेक्ट फ़्लो `12000ms` का।
7. **WebView URL लोड करता है** → स्प्लैश छिपता है, पिल अपडेट होती है, घोषणाओं और अपडेट के लिए 6-घंटे की थ्रॉटल्ड लॉन्च जाँच चलती है।
8. **ब्रॉडकास्ट इंटेंट्स:** `com.agy.os.ACTION_HUB_URL_UPDATED`, `com.agy.os.ACTION_SERVICE_STOPPED`, और शॉर्टकट्स `ACTION_SHORTCUT_{TERMINAL,REMOTE_HUB,CONTROLS,RESTART_HUB,TOGGLE_PROXY}`।

### 3-लेयर `com.termux` → `com.agy.os` पैचिंग
दोनों स्ट्रिंग्स **ठीक 10 ASCII बाइट्स** की हैं, इसलिए ऑफ़सेट कभी नहीं खिसकते:
1. **बिल्ड समय (`patchBootstrapZip`):** `bootstrap-*.zip` के भीतर सभी गैर-संकुचित प्रविष्टियों को पैच करता है।
2. **रनटाइम APT (`dpkg_wrap.sh` + `libagy_patch.so`):** हर `apt`/`dpkg` इंस्टॉल पर `.deb` कंट्रोल मेटाडेटा और फ़ाइलसिस्टम टार स्ट्रीम को स्वचालित रूप से पैच करता है।
3. **हाइब्रिड `arm7` रनटाइम (`patchGlibcPaths`):** `$PREFIX/glibc` के भीतर नियमित गैर-सिमलिंक फ़ाइलों को पैच करता है।

---

## 6. नया इंस्टॉल और APK वेरिएंट

- **`AntigravityStandalone-v<ver>-arm64-v8a.apk`** — मानक 64-बिट ARM फ़ोन (Google के आधिकारिक `https://antigravity.google/cli/install.sh` का उपयोग करता है; `>= 150 MB` खाली स्थान चाहिए)।
- **`AntigravityStandalone-v<ver>-x86_64.apk`** — एमुलेटर/ChromeOS/x86_64। *सीमा (caveat):* Google `android_amd64.json` प्रकाशित नहीं करता (केवल `android_arm64` और `linux_amd64`), इसलिए `install.sh` 404 लौटाता है; होस्ट `agy --hub` से कनेक्ट करने के लिए **Remote / Custom Hub** का उपयोग करें।
- **`AntigravityStandalone-v<ver>-armeabi-v7a.apk`** — प्रयोगात्मक `arm7` हाइब्रिड (केवल 64-बिट कर्नेल / 32-बिट ROM; `>= 600 MB` खाली स्थान चाहिए)।
- **`AntigravityStandalone-v<ver>-universal.apk`** — सभी ABIs एक साथ बंडल किए गए।
- **`AntigravityUpdate-v<ver>-universal-lite.apk`** — बिना बूटस्ट्रैप के ~5 MB इन-प्लेस अपडेटर (आपके Linux एनवायरनमेंट को सुरक्षित रखता है)।

इंस्टॉल के दौरान, `$TMPDIR/agy_curl_wrap` में एक `curl` रैपर `--progress-meter` को लागू करता है ताकि ऐप लाइव `%` और ट्रांसफ़र गति को पार्स कर सके (`150ms` पर थ्रॉटल्ड, `25s` के बाद स्टॉल चेतावनी)। यह `setsid` के अंतर्गत `__AGY_INSTALL_PID__=$$` आउटपुट करते हुए चलता है ताकि Cancel पूरा प्रोसेस ग्रुप साफ़ तरीके से समाप्त कर सके।

---

## 7. प्रयोगात्मक `arm7` हाइब्रिड मोड (64-बिट कर्नेल / 32-बिट ROM)

कई 2019–2023 बजट डिवाइस में **64-बिट CPU + 64-बिट AArch64 Linux कर्नेल** के साथ **32-बिट Android ROM (`armeabi-v7a` / `armv8l`, बिना `/system/bin/linker64`)** होता है।

### डिवाइस संगतता
- **काम करता है:** 64-बिट AArch64 कर्नेल + 32-बिट ROM + **ARMv8.1+ LSE एटॉमिक्स**।
  - **Samsung Galaxy A13 (`SM-A137F`, MediaTek Helio G80, Android 14, कर्नेल `4.19.191`)** पर लाइव **CLI `1.6.2` / Server `2.42.0`** चलता हुआ सत्यापित।
  - अन्य संभावित रूप से संगत मॉडल: Samsung Galaxy A03/A04/A12/A13 (32-बिट ROM वेरिएंट), चुनिंदा Helio G35/G80/G85, Unisoc, और बजट Redmi/Realme/Moto E एवं G मॉडल।
- **काम नहीं करता:** असली 32-बिट CPU (`armv7l`), 32-बिट कर्नेल वाले 64-बिट CPU, या बिना LSE एटॉमिक्स वाले CPU (`SIGILL` एग्ज़िट `132`)।

### सटीक हाइब्रिड इंस्टॉल पाइपलाइन
1. **132-बाइट ELF कर्नेल प्रोब (`isAarch64KernelCapable`):** `$PREFIX/tmp/agy_a64_probe_<pid>` पर एक स्टैटिक AArch64 `exit(42)` ELF (`AARCH64_EXIT42_PROBE_HEX`) लिखता है, `LD_PRELOAD`/`LD_LIBRARY_PATH` हटाता है, चलाता है, और एग्ज़िट कोड **`42`** की अपेक्षा करता है।
2. **स्टोरेज जाँच:** **`>= 600 MB`** खाली स्थान आवश्यक (`MIN_HYBRID_INSTALL_FREE_BYTES`)।
3. **आइसोलेटेड `glibc 2.44` (`aarch64`):** `packages-cf.termux.dev` से `glibc_2.44_aarch64.deb` डाउनलोड करता है, SHA-256 `5392d254e84c436e96783bcb6ffffe429d6b24c7ad00490f23f06f66c4769fb6` सत्यापित करता है, `$PREFIX/glibc` में अनपैक करता है, स्टोरेज बचाने के लिए `include`/`share/i18n`/`share/locale` हटाता है, `patchGlibcPaths()` से `com.termux`→`com.agy.os` पैच करता है, `etc/hosts` (`127.0.0.1 localhost`, `::1 localhost ip6-localhost`), `etc/nsswitch.conf` (`hosts: files dns`), `etc/host.conf` (`order hosts,bind`) लिखता है, `etc/resolv.conf` सिमलिंक करता है, `.agy_patched_v244` लिखता है।
4. **`agy.va39` बाइनरी:** `wallentx/antigravity-cli-termux` (`releases/latest`) से `antigravity-termux-standalone.tar.gz` डाउनलोड करता है, `agy.va39` को `$PREFIX/bin/agy.va39` में एक्सट्रैक्ट करता है (पिछली बाइनरी को `.bak` के रूप में बैकअप करते हुए), SHA-256 को `install.log` में लॉग करता है।
5. **2-स्टेज क्लीन-exec लॉन्चर (`~/.local/bin/agy`, `$PREFIX/bin/agy` पर सिमलिंक्ड):**
   - स्टेज 1 `_AGY_CLEAN != 1` जाँचता है, `LD_PRELOAD` और `LD_LIBRARY_PATH` अनसेट करता है, मेमोरी से 32-बिट `libtermux-exec.so` हटाने के लिए `$PREFIX/bin/sh` को री-exec करता है।
   - स्टेज 2 `GODEBUG=netdns=cgo` और `SSL_CERT_FILE="$PREFIX/etc/tls/cert.pem"` एक्सपोर्ट करता है, फिर `$PREFIX/glibc/lib/ld-linux-aarch64.so.1 --library-path $PREFIX/glibc/lib $PREFIX/bin/agy.va39 "$@"` exec करता है।
6. **सत्यापन और रोलबैक:** `agy --version` चलाता है; एग्ज़िट `132` पर `.bak` रोलबैक करता है और LSE एटॉमिक्स की कमी रिपोर्ट करता है।
7. **ऑटो-अपडेट सुरक्षा:** `AGY_CLI_DISABLE_AUTO_UPDATE=1` `agy` को कस्टम लॉन्चर ओवरराइट करने से रोकता है।
8. **वर्तमान सीमा:** `XTLS/Xray-core` कोई `android-arm32` zip प्रकाशित नहीं करता, इसलिए `armeabi-v7a` पर बिल्ट-इन प्रॉक्सी अनुपलब्ध है।

---

## 8. स्टॉक Termux से माइग्रेशन

अपने मौजूदा स्टॉक Termux ऐप में चलाएँ:
```bash
pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst
```
Antigravity खोलें → कंट्रोल सेंटर → **Offline Backup & Restore** → **Restore Backup (.tar.zst)**। सभी पथ सुरक्षित रूप से `com.termux` से `com.agy.os` पर रीमैप हो जाते हैं।
