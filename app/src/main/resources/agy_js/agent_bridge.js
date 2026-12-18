(function() {
    if (window.__agyNotifBridgeInstalled) return;
    window.__agyNotifBridgeInstalled = true;

    // Cache blob: URL MIME types & <a download> filenames before WebView DownloadListener fires
    var __agyBlobMeta = Object.create(null);
    var __agyBlobMetaCount = 0;
    function __agyPruneBlobMeta() {
        if (__agyBlobMetaCount < 64) return;
        var cutoff = Date.now() - 300000;
        var keys = Object.keys(__agyBlobMeta);
        for (var i = 0; i < keys.length; i++) {
            if ((__agyBlobMeta[keys[i]].createdAt || 0) < cutoff) {
                delete __agyBlobMeta[keys[i]];
                __agyBlobMetaCount--;
            }
        }
    }
    function __agyRecordBlobClick(anchor) {
        if (!anchor || !anchor.getAttribute) return;
        var href = anchor.href || anchor.getAttribute('href') || '';
        if (typeof href !== 'string' || href.indexOf('blob:') !== 0) return;
        if (!__agyBlobMeta[href]) __agyBlobMetaCount++;
        var entry = __agyBlobMeta[href] || (__agyBlobMeta[href] = { createdAt: Date.now() });
        entry.clickedAt = Date.now();
        var dl = anchor.getAttribute('download');
        if (dl && String(dl).trim()) {
            entry.filename = String(dl).trim();
        }
    }
    window.__agyGetBlobMeta = function(url) {
        return (url && __agyBlobMeta[url]) ? __agyBlobMeta[url] : null;
    };
    try {
        if (window.URL && typeof URL.createObjectURL === 'function' && !URL.__agyWrappedCreate) {
            URL.__agyWrappedCreate = true;
            var origCreateObjectURL = URL.createObjectURL.bind(URL);
            URL.createObjectURL = function(obj) {
                var url = origCreateObjectURL(obj);
                try {
                    if (typeof url === 'string' && url.indexOf('blob:') === 0) {
                        __agyPruneBlobMeta();
                        if (!__agyBlobMeta[url]) __agyBlobMetaCount++;
                        __agyBlobMeta[url] = {
                            mimeType: (obj && typeof obj.type === 'string') ? obj.type : '',
                            createdAt: Date.now()
                        };
                    }
                } catch (e) {}
                return url;
            };
        }
        if (window.URL && typeof URL.revokeObjectURL === 'function' && !URL.__agyWrappedRevoke) {
            URL.__agyWrappedRevoke = true;
            var origRevokeObjectURL = URL.revokeObjectURL.bind(URL);
            URL.revokeObjectURL = function(url) {
                try {
                    var meta = (typeof url === 'string') ? __agyBlobMeta[url] : null;
                    if (meta && meta.clickedAt && (Date.now() - meta.clickedAt) < 10000) {
                        setTimeout(function() {
                            try { origRevokeObjectURL(url); } catch (e) {}
                            try {
                                if (__agyBlobMeta[url]) {
                                    delete __agyBlobMeta[url];
                                    __agyBlobMetaCount = Math.max(0, __agyBlobMetaCount - 1);
                                }
                            } catch (e) {}
                        }, 10000);
                        return;
                    }
                    if (typeof url === 'string' && __agyBlobMeta[url]) {
                        delete __agyBlobMeta[url];
                        __agyBlobMetaCount = Math.max(0, __agyBlobMetaCount - 1);
                    }
                } catch (e) {}
                return origRevokeObjectURL(url);
            };
        }
        if (window.HTMLAnchorElement && HTMLAnchorElement.prototype && !HTMLAnchorElement.prototype.__agyClickWrapped) {
            HTMLAnchorElement.prototype.__agyClickWrapped = true;
            var origAnchorClick = HTMLAnchorElement.prototype.click;
            HTMLAnchorElement.prototype.click = function() {
                try { __agyRecordBlobClick(this); } catch (e) {}
                return origAnchorClick.apply(this, arguments);
            };
        }
        document.addEventListener('click', function(ev) {
            try {
                var target = ev && ev.target;
                var anchor = target && target.closest ? target.closest('a[download], a[href^="blob:"]') : null;
                if (anchor) __agyRecordBlobClick(anchor);
            } catch (e) {}
        }, true);
    } catch (e) {}

    function sendNative(action, payload) {
        try {
            if (window.AntigravityBridge && typeof window.AntigravityBridge.postMessage === 'function') {
                var msg = Object.assign({ action: action }, payload || {});
                window.AntigravityBridge.postMessage(JSON.stringify(msg));
                return;
            }
            if (!window.AntigravityAndroid) return;
            if (action === 'notify') {
                window.AntigravityAndroid.notify(String(payload.title || 'Antigravity'), String(payload.body || ''));
            } else if (action === 'agent_done') {
                window.AntigravityAndroid.onAgentJobFinished(String(payload.summary || 'Agent finished its task'));
            } else if (action === 'quota_exhausted' && typeof window.AntigravityAndroid.onQuotaExhausted === 'function') {
                window.AntigravityAndroid.onQuotaExhausted(String(payload.reason || 'quota_exhausted'));
            } else if (action === 'region_blocked' && typeof window.AntigravityAndroid.onRegionBlocked === 'function') {
                window.AntigravityAndroid.onRegionBlocked(String(payload.reason || 'region_blocked'), Boolean(payload.isIpBlock));
            } else if (action === 'theme_snapshot' && typeof window.AntigravityAndroid.onThemeSnapshot === 'function') {
                window.AntigravityAndroid.onThemeSnapshot(JSON.stringify(payload || {}));
            } else if (action === 'open_controls' && typeof window.AntigravityAndroid.openControls === 'function') {
                window.AntigravityAndroid.openControls();
            } else if (action === 'header_controls_state' && typeof window.AntigravityAndroid.onHeaderControlsState === 'function') {
                window.AntigravityAndroid.onHeaderControlsState(Boolean(payload.mounted));
            } else if (action === 'download_error' && typeof window.AntigravityAndroid.notifyDownloadError === 'function') {
                window.AntigravityAndroid.notifyDownloadError(String(payload.message || 'Download failed'));
            }
        } catch (e) {}
    }

    try {
        function AgyNotification(title, options) {
            var body = (options && options.body) ? String(options.body) : '';
            sendNative('notify', { title: String(title || 'Antigravity'), body: body });
        }
        AgyNotification.permission = 'granted';
        AgyNotification.requestPermission = function(cb) {
            if (typeof cb === 'function') cb('granted');
            return Promise.resolve('granted');
        };
        window.Notification = AgyNotification;
    } catch (e) {}

    var busySince = 0;
    var idleTimer = null;
    var checkScheduled = false;
    var lastNotifAt = 0;

    // Stream-Resume Guard: wakes stalled HTTP/2 & WebSocket streams when returning from background
    var __agyLastHiddenAt = 0;
    var __agyLastResumeReloadAt = 0;
    var __agyLastDomActivityAt = Date.now();
    try {
        document.addEventListener('visibilitychange', function() {
            if (document.hidden) {
                __agyLastHiddenAt = Date.now();
            } else if (__agyLastHiddenAt > 0) {
                var hiddenMs = Date.now() - __agyLastHiddenAt;
                __agyLastHiddenAt = 0;
                if (hiddenMs >= 2500 && typeof window.__agyNotifyHostResume === 'function') {
                    window.__agyNotifyHostResume(hiddenMs);
                }
            }
        });
    } catch (e) {}

    function __agyHasDraft() {
        try {
            // The keyboard or the app switcher may blur the composer before resume.
            var active = document.activeElement;
            if (active && active.tagName === 'INPUT' && active.value.trim()) return true;
            var editors = document.querySelectorAll(
                'textarea, input[role="textbox"], [contenteditable]:not([contenteditable="false"])'
            );
            for (var i = 0; i < editors.length; i++) {
                var editor = editors[i];
                if (editor.readOnly || editor.disabled) continue;
                var value = editor.isContentEditable ? editor.textContent : editor.value;
                if (String(value || '').trim()) return true;
            }
        } catch (e) { return true; }
        return false;
    }

    window.__agyNotifyHostResume = function(backgroundMs) {
        try {
            var bg = Number(backgroundMs || 0);
            if (bg < 1500) return;
            // Nudge SPA/SDK reconnect listeners immediately
            try { window.dispatchEvent(new Event('online')); } catch (e) {}
            try { window.dispatchEvent(new Event('focus')); } catch (e) {}
            try { document.dispatchEvent(new Event('visibilitychange')); } catch (e) {}

            // If an agent turn was mid-stream and produces zero DOM updates for 3.5s after resume,
            // recycle the stalled stream cleanly without interrupting active user input.
            var resumeAt = Date.now();
            setTimeout(function() {
                try {
                    if (document.hidden) return;
                    if (Date.now() - __agyLastResumeReloadAt < 20000) return;
                    if (__agyLastDomActivityAt < resumeAt && isAgentBusy() && !__agyHasDraft()) {
                        __agyLastResumeReloadAt = Date.now();
                        window.location.reload();
                    }
                } catch (e) {}
            }, 3500);
        } catch (e) {}
    };

    var cachedStopBtn = null;
    function matchesStopButton(b) {
        if (!b) return false;
        var label = ((b.getAttribute('aria-label') || '') + ' ' + (b.getAttribute('title') || '') + ' ' + (b.textContent || '')).trim().toLowerCase();
        return label === 'stop' || label === 'توقف' ||
            label.indexOf('stop generating') !== -1 ||
            label.indexOf('stop agent') !== -1 ||
            label.indexOf('stop response') !== -1;
    }
    function isAgentBusy() {
        if (document.querySelector('[aria-busy="true"]')) return true;
        if (cachedStopBtn && cachedStopBtn.isConnected !== false && cachedStopBtn.offsetParent !== null && matchesStopButton(cachedStopBtn)) {
            return true;
        }
        cachedStopBtn = null;
        var directStop = document.querySelectorAll(
            'button[aria-label*="Stop" i], button[aria-label*="توقف"], button[title*="Stop" i], [role="button"][aria-label*="Stop" i], [role="button"][aria-label*="توقف"]'
        );
        for (var d = 0; d < directStop.length; d++) {
            var db = directStop[d];
            if (matchesStopButton(db) && db.offsetParent !== null) {
                cachedStopBtn = db;
                return true;
            }
        }
        var btns = document.querySelectorAll('form button, footer button, [class*="composer"] button, [class*="composer"] [role="button"]');
        for (var i = 0; i < btns.length; i++) {
            var b = btns[i];
            if (matchesStopButton(b) && b.offsetParent !== null) {
                cachedStopBtn = b;
                return true;
            }
        }
        return false;
    }

    var lastReportedBusy = false;
    function reportBusyState(busy) {
        if (busy === lastReportedBusy) return;
        lastReportedBusy = busy;
        sendNative('agent_busy', { busy: busy });
    }

    function checkState() {
        checkScheduled = false;
        var busy = isAgentBusy();
        var now = Date.now();
        if (busy) {
            if (busySince === 0) busySince = now;
            if (idleTimer) { clearTimeout(idleTimer); idleTimer = null; }
            reportBusyState(true);
        } else if (busySince > 0) {
            var runDuration = now - busySince;
            if (runDuration >= 2500 && !idleTimer) {
                idleTimer = setTimeout(function() {
                    idleTimer = null;
                    if (!isAgentBusy() && busySince > 0) {
                        busySince = 0;
                        reportBusyState(false);
                        if (Date.now() - lastNotifAt > 5000) {
                            lastNotifAt = Date.now();
                            sendNative('agent_done', { summary: 'Agent finished its task' });
                        }
                    }
                }, 2200);
            } else if (runDuration < 2500) {
                busySince = 0;
                reportBusyState(false);
            }
        }
    }

    function scheduleCheck() {
        if (document.hidden && busySince === 0) return;
        if (!checkScheduled) {
            checkScheduled = true;
            var delayMs = busySince > 0 ? 1000 : 600;
            if (typeof window.requestIdleCallback === 'function') {
                window.requestIdleCallback(checkState, { timeout: delayMs });
            } else {
                setTimeout(checkState, delayMs);
            }
        }
    }

    // Quota exhaustion detection strictly from failed network responses (fetch & XHR)
    // to avoid false positives from chat text or rendered code snippets.
    var lastQuotaSignalAt = 0;
    function isQuotaText(txt) {
        if (!txt) return false;
        var lower = String(txt).toLowerCase();
        return lower.indexOf('resource_exhausted') !== -1 ||
            lower.indexOf('quota exhausted') !== -1 ||
            lower.indexOf('quota exceeded') !== -1 ||
            lower.indexOf('exceeded your current quota') !== -1 ||
            lower.indexOf('you have reached your') !== -1 ||
            lower.indexOf('usage limit reached') !== -1 ||
            lower.indexOf('rate limit exceeded') !== -1 ||
            lower.indexOf('model quota') !== -1 ||
            lower.indexOf('capacity exhausted') !== -1 ||
            (lower.indexOf('429') !== -1 && (lower.indexOf('quota') !== -1 || lower.indexOf('rate') !== -1 || lower.indexOf('limit') !== -1));
    }
    function signalQuota(reason) {
        var now = Date.now();
        if (now - lastQuotaSignalAt < 15000) return;
        lastQuotaSignalAt = now;
        sendNative('quota_exhausted', { reason: String(reason || 'quota_exhausted').slice(0, 240) });
    }

    var lastRegionSignalAt = 0;
    function classifyRegionBlock(txt) {
        if (!txt) return null;
        var lower = String(txt).toLowerCase();
        if (lower.indexOf('18 years old or older') !== -1 ||
            lower.indexOf('verified your age') !== -1) {
            return null;
        }
        if (lower.indexOf('user location is not supported') !== -1) {
            return { isIpBlock: true, reason: 'User location is not supported' };
        }
        if (lower.indexOf('"ineligible":true') !== -1 ||
            lower.indexOf('"ineligible": true') !== -1 ||
            lower.indexOf('"ineligible_tiers"') !== -1 ||
            lower.indexOf('"ineligibletiers"') !== -1 ||
            lower.indexOf('region is not supported') !== -1 ||
            lower.indexOf('not available in your region') !== -1 ||
            lower.indexOf('not available in your country') !== -1 ||
            lower.indexOf('account is not eligible') !== -1 ||
            lower.indexOf('unsupported region') !== -1) {
            return { isIpBlock: false, reason: String(txt).slice(0, 240) };
        }
        return null;
    }
    function signalRegionIfMatched(txt) {
        var hit = classifyRegionBlock(txt);
        if (!hit) return;
        var now = Date.now();
        if (now - lastRegionSignalAt < 15000) return;
        lastRegionSignalAt = now;
        sendNative('region_blocked', hit);
    }

    if (window.fetch && !window.__agyFetchWrapped) {
        window.__agyFetchWrapped = true;
        var origFetch = window.fetch;
        window.fetch = function() {
            return origFetch.apply(this, arguments).then(function(resp) {
                try {
                    var ct = (resp && resp.headers && resp.headers.get('content-type')) || '';
                    if (resp && (resp.status === 429 || (!resp.ok && resp.status >= 400) || ct.indexOf('application/json') !== -1)) {
                        var cl = parseInt((resp.headers && resp.headers.get('content-length')) || '0', 10);
                        var maxLen = (resp.status === 429 || !resp.ok) ? 65536 : 16384;
                        if (!cl || cl <= maxLen) {
                            resp.clone().text().then(function(body) {
                                if (resp.status === 429) {
                                    if (!body || isQuotaText(body)) {
                                        signalQuota(body || 'HTTP 429 rate limit');
                                    }
                                } else if (!resp.ok && isQuotaText(body)) {
                                    signalQuota(body);
                                }
                                signalRegionIfMatched(body);
                            }).catch(function() {
                                if (resp.status === 429) signalQuota('HTTP 429 rate limit');
                            });
                        } else if (resp.status === 429) {
                            signalQuota('HTTP 429 rate limit');
                        }
                    }
                } catch (e) {}
                return resp;
            });
        };
    }

    if (window.XMLHttpRequest && !window.__agyXhrWrapped) {
        window.__agyXhrWrapped = true;
        var origOpen = XMLHttpRequest.prototype.open;
        XMLHttpRequest.prototype.open = function() {
            if (!this.__agyXhrTracked) {
                this.__agyXhrTracked = true;
                this.addEventListener('load', function() {
                    try {
                        if (this.status === 429) {
                            var txt429 = (typeof this.responseText === 'string') ? this.responseText : '';
                            if (!txt429 || isQuotaText(txt429)) {
                                signalQuota(txt429 || 'XHR 429 rate limit');
                            }
                        } else if (typeof this.responseText === 'string' && this.responseText.length <= 65536) {
                            if (this.status >= 400 && isQuotaText(this.responseText)) {
                                signalQuota(this.responseText);
                            }
                            signalRegionIfMatched(this.responseText);
                        }
                    } catch (e) {}
                });
            }
            return origOpen.apply(this, arguments);
        };
    }

    // Snapshot Hub CSS theme (surfaces, bevel borders, radius, drop shadow, text)
    // Stable 1.2.0 fix: the old version throttled snapshots to one
    // per 10s and DROPPED any theme change that arrived inside the
    // window (the observer fired once, hit the throttle, and never
    // retried), observed only <html> attributes, and never told
    // native whether the theme was dark — so the floating pill and
    // Control Center kept stale colours, and the stale cached
    // snapshot in SharedPreferences made the wrong colours survive
    // restarts. Now: requests are debounced with a trailing call
    // (never dropped), <html> and <body> are observed, an explicit
    // isDark is detected and sent, and extra snapshots after page
    // load catch a persisted theme applied late on restart.
    var lastThemeSnapAt = 0;
    var themeSnapTimer = null;
    var lastSentThemeJson = '';
    function isOpaqueColor(c) {
        return c && c !== 'transparent' && c !== 'rgba(0, 0, 0, 0)';
    }
    function requestThemeSnapshot() {
        if (themeSnapTimer) return;
        var wait = Math.max(0, 1200 - (Date.now() - lastThemeSnapAt));
        themeSnapTimer = setTimeout(function() {
            themeSnapTimer = null;
            snapshotHubTheme();
        }, 250 + wait);
    }
    function detectIsDark(rootCs, bodyCs, surfaceBg) {
        if (isOpaqueColor(surfaceBg)) {
            var m = String(surfaceBg || '').match(/[\d.]+/g);
            if (m && m.length >= 3) {
                var lum = (0.299 * (+m[0]) + 0.587 * (+m[1]) + 0.114 * (+m[2])) / 255;
                return lum < 0.5;
            }
        }
        try {
            var cls = String(document.documentElement.className || '') + ' ' +
                String((document.body && document.body.className) || '');
            if (/(^|\s)dark(\s|$)/.test(cls)) return true;
            if (/(^|\s)light(\s|$)/.test(cls)) return false;
            var dt = String(
                document.documentElement.getAttribute('data-theme') ||
                document.documentElement.getAttribute('data-color-mode') || ''
            ).toLowerCase();
            if (dt.indexOf('dark') >= 0) return true;
            if (dt.indexOf('light') >= 0) return false;
            var scheme = String(rootCs.colorScheme || bodyCs.colorScheme || '').toLowerCase();
            if (scheme.indexOf('dark') >= 0 && scheme.indexOf('light') < 0) return true;
            if (scheme.indexOf('light') >= 0 && scheme.indexOf('dark') < 0) return false;
        } catch (e) {}
        return true;
    }
    function snapshotHubTheme() {
        if (!document.body) return;
        lastThemeSnapAt = Date.now();
        try {
            var bodyCs = getComputedStyle(document.body);
            var rootCs = getComputedStyle(document.documentElement);
            var surfaceBg = isOpaqueColor(bodyCs.backgroundColor) ? bodyCs.backgroundColor : rootCs.backgroundColor;
            var cardEl = document.querySelector('[class*="bg-card"], [class*="bg-popover"], [class*="card"], [class*="panel"], header, nav, aside, button');
            var cardCs = cardEl ? getComputedStyle(cardEl) : bodyCs;
            var cardBg = isOpaqueColor(cardCs.backgroundColor) ? cardCs.backgroundColor : surfaceBg;
            var borderColor = isOpaqueColor(cardCs.borderColor) ? cardCs.borderColor : (isOpaqueColor(cardCs.borderTopColor) ? cardCs.borderTopColor : '');
            var borderW = parseFloat(cardCs.borderTopWidth || cardCs.borderWidth || '1') || 1;
            var radius = parseFloat(cardCs.borderRadius || '18') || 18;
            var hasShadow = (cardCs.boxShadow && cardCs.boxShadow !== 'none');
            var btnEl = document.querySelector('button[class*="bg-primary"], [class*="bg-primary"], button[class*="primary"], a[class*="primary"]');
            var btnCs = btnEl ? getComputedStyle(btnEl) : cardCs;
            var rawAccent = isOpaqueColor(btnCs.backgroundColor) ? btnCs.backgroundColor : '';
            var accentColor = '';
            if (rawAccent) {
                var rgbM = rawAccent.match(/\d+/g);
                if (rgbM && rgbM.length >= 3) {
                    var r = +rgbM[0], g = +rgbM[1], b = +rgbM[2];
                    if (Math.max(r, g, b) - Math.min(r, g, b) >= 35) {
                        accentColor = rawAccent;
                    }
                }
            }
            var textPrimary = bodyCs.color || '';
            var mutedEl = document.querySelector('[class*="text-muted"], [class*="muted"], [class*="secondary"], small');
            var textSecondary = mutedEl ? getComputedStyle(mutedEl).color : textPrimary;
            var themePayload = {
                surfaceBg: surfaceBg || '',
                cardBg: cardBg || '',
                borderColor: borderColor || '',
                borderWidthDp: borderW,
                cornerRadiusDp: radius,
                shadowDp: hasShadow ? 14 : 10,
                accentColor: accentColor || '',
                textPrimary: textPrimary,
                textSecondary: textSecondary,
                isDark: detectIsDark(rootCs, bodyCs, surfaceBg)
            };
            var themeKey = JSON.stringify(themePayload);
            if (themeKey === lastSentThemeJson) return;
            lastSentThemeJson = themeKey;
            sendNative('theme_snapshot', themePayload);
        } catch (e) {}
    }
    setTimeout(snapshotHubTheme, 900);
    setTimeout(requestThemeSnapshot, 3000);
    setTimeout(requestThemeSnapshot, 7000);
    try {
        var themeObs = new MutationObserver(function() {
            requestThemeSnapshot();
        });
        themeObs.observe(document.documentElement, {
            attributes: true,
            attributeFilter: ['class', 'style', 'data-theme', 'data-color-mode']
        });
        if (document.body) {
            themeObs.observe(document.body, {
                attributes: true,
                attributeFilter: ['class', 'style', 'data-theme', 'data-color-mode']
            });
        }
    } catch (e) {}

    // 1:1 Theme-matched Control Center button burned into Hub top header bar
    function isFaUi() {
        return !!(window.__agyBidiCfg && window.__agyBidiCfg.enablePersianUi);
    }
    var lastHeaderMounted = null;
    var headerMountedAtLeastOnce = false;
    var headerBootStartedAt = Date.now();
    function reportHeaderMounted(mounted) {
        if (mounted) headerMountedAtLeastOnce = true;
        if (!mounted && !headerMountedAtLeastOnce && (Date.now() - headerBootStartedAt) < 1800) {
            return;
        }
        if (lastHeaderMounted === mounted) return;
        lastHeaderMounted = mounted;
        var payload = { mounted: mounted };
        if (mounted) {
            try {
                var btn = document.getElementById('agy-header-controls-btn');
                if (btn && btn.getBoundingClientRect && window.innerWidth > 0 && window.innerHeight > 0) {
                    var r = btn.getBoundingClientRect();
                    if (r.width > 0 && r.height > 0) {
                        payload.xFrac = Math.max(0, Math.min(1, (r.left + r.width / 2) / window.innerWidth));
                        payload.yFrac = Math.max(0, Math.min(1, (r.top + r.height / 2) / window.innerHeight));
                    }
                }
            } catch (_) {}
        }
        sendNative('header_controls_state', payload);
    }
    function findHeaderActionButton() {
        var directSelectors = [
            'button[data-testid="mobile-open-settings"]',
            'button[data-testid="mobile-toggle-aux-sidebar"]',
            'button[data-testid="mobile-search-conversations"]'
        ];
        for (var s = 0; s < directSelectors.length; s++) {
            var direct = document.querySelector(directSelectors[s]);
            if (direct && direct.offsetParent !== null && direct.parentNode) {
                return direct;
            }
        }
        var candidates = document.querySelectorAll('header button, button[aria-label="Settings"], button[aria-label="تنظیمات"], button[aria-label="Toggle Side Panel"]');
        for (var i = 0; i < candidates.length; i++) {
            var c = candidates[i];
            if (c.id === 'agy-header-controls-btn' || c.offsetParent === null || !c.parentNode) continue;
            var r = c.getBoundingClientRect();
            if (r.top >= 0 && r.top <= 120 && r.left > (window.innerWidth * 0.45) && r.width > 0 && r.height > 0) {
                return c;
            }
        }
        return null;
    }
    function ensureHeaderControlsButton() {
        try {
            var existing = document.getElementById('agy-header-controls-btn');
            if (window.__agyUseFloatingPill) {
                if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
                reportHeaderMounted(false);
                return;
            }
            var fa = isFaUi();
            var aria = fa ? 'مرکز کنترل' : 'Control Center';
            var title = fa ? 'مرکز کنترل آنتی‌گرویتی' : 'Antigravity Control Center';
            if (existing && existing.isConnected !== false && existing.offsetParent !== null) {
                if (existing.getAttribute('aria-label') !== aria) existing.setAttribute('aria-label', aria);
                if (existing.getAttribute('title') !== title) existing.setAttribute('title', title);
                reportHeaderMounted(true);
                return;
            }
            var refBtn = findHeaderActionButton();
            if (!refBtn || !refBtn.parentNode) {
                if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
                reportHeaderMounted(false);
                return;
            }
            var container = refBtn.parentNode;
            if (!existing) {
                var btn = document.createElement('button');
                btn.id = 'agy-header-controls-btn';
                btn.type = 'button';
                btn.setAttribute('data-testid', 'agy-header-controls');
                btn.setAttribute('aria-label', aria);
                btn.setAttribute('title', title);
                btn.className = refBtn.className || '';
                btn.style.webkitAppRegion = 'no-drag';
                var refSvg = refBtn.querySelector('svg');
                var svgW = (refSvg && refSvg.getAttribute('width')) || '20';
                var svgH = (refSvg && refSvg.getAttribute('height')) || '20';
                var svgCls = (refSvg && refSvg.getAttribute('class')) || '';
                btn.innerHTML =
                    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="' + svgW + '" height="' + svgH + '" fill="currentColor" aria-hidden="true" class="' + svgCls + '">' +
                    '<path d="M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z"/>' +
                    '</svg>';
                btn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    sendNative('open_controls', {});
                });
                container.appendChild(btn);
            } else {
                if (existing.className !== (refBtn.className || '')) {
                    existing.className = refBtn.className || '';
                }
                if (existing.parentNode !== container || container.lastElementChild !== existing) {
                    container.appendChild(existing);
                }
                existing.setAttribute('aria-label', aria);
                existing.setAttribute('title', title);
            }
            reportHeaderMounted(true);
        } catch (e) {}
    }

    // Inline Microphone Level Meter & Record/Playback Tester inside Settings -> Voice Mode
    var micState = window.__agyMicTester || (window.__agyMicTester = {
        stream: null,
        audioCtx: null,
        analyser: null,
        rafId: 0,
        recorder: null,
        chunks: [],
        recTimer: 0,
        recAutoStop: 0,
        recStartedAt: 0,
        mode: 'idle', // 'idle' | 'meter' | 'recording' | 'playing'
        audio: null,
        blobUrl: null,
        abortPlayback: false
    });
    function stopMicTracksAndAudioCtx() {
        if (micState.rafId) {
            cancelAnimationFrame(micState.rafId);
            micState.rafId = 0;
        }
        if (micState.stream) {
            try {
                micState.stream.getTracks().forEach(function(t) { try { t.stop(); } catch (e) {} });
            } catch (e) {}
            micState.stream = null;
        }
        if (micState.audioCtx) {
            try { micState.audioCtx.close().catch(function(){}); } catch (e) {}
            micState.audioCtx = null;
        }
        micState.analyser = null;
        var fill = document.getElementById('agy-mic-meter-fill');
        if (fill) fill.style.width = '0%';
    }
    function stopMicPlayback() {
        if (micState.audio) {
            try { micState.audio.pause(); micState.audio.src = ''; } catch (e) {}
            micState.audio = null;
        }
        if (micState.blobUrl) {
            try { URL.revokeObjectURL(micState.blobUrl); } catch (e) {}
            micState.blobUrl = null;
        }
    }
    function stopAllMicActivity(abortRecPlayback) {
        if (micState.recTimer) { clearInterval(micState.recTimer); micState.recTimer = 0; }
        if (micState.recAutoStop) { clearTimeout(micState.recAutoStop); micState.recAutoStop = 0; }
        if (micState.recorder && micState.recorder.state !== 'inactive') {
            micState.abortPlayback = !!abortRecPlayback;
            try { micState.recorder.stop(); } catch (e) {}
        } else {
            stopMicTracksAndAudioCtx();
        }
        if (abortRecPlayback) {
            stopMicPlayback();
        }
        if (abortRecPlayback || micState.mode !== 'recording') {
            micState.mode = 'idle';
        }
        updateMicTesterUi();
    }
    function updateMicTesterUi(customStatus) {
        var card = document.getElementById('agy-mic-tester-card');
        if (!card) return;
        var fa = isFaUi();
        card.setAttribute('dir', fa ? 'rtl' : 'ltr');
        var titleEl = document.getElementById('agy-mic-tester-title');
        var statusEl = document.getElementById('agy-mic-tester-status');
        var liveBtn = document.getElementById('agy-mic-live-btn');
        var recBtn = document.getElementById('agy-mic-rec-btn');
        if (titleEl) titleEl.textContent = fa ? 'تست میکروفون' : 'Test Mic';
        if (liveBtn) {
            liveBtn.textContent = (micState.mode === 'meter')
                ? (fa ? 'توقف تست' : 'Stop Meter')
                : (fa ? 'تست سطح صدا' : 'Live Meter');
        }
        if (recBtn) {
            if (micState.mode === 'recording') {
                recBtn.textContent = fa ? 'توقف و پخش' : 'Stop & Play';
            } else if (micState.mode === 'playing') {
                recBtn.textContent = fa ? 'توقف پخش' : 'Stop Playback';
            } else {
                recBtn.textContent = fa ? 'ضبط و پخش' : 'Record & Play';
            }
        }
        if (statusEl) {
            if (customStatus) {
                statusEl.textContent = customStatus;
            } else if (micState.mode === 'meter') {
                statusEl.textContent = fa ? 'در حال دریافت صدا...' : 'Listening...';
            } else if (micState.mode === 'playing') {
                statusEl.textContent = fa ? 'در حال پخش صدای ضبط‌شده...' : 'Playing back...';
            } else if (micState.mode === 'idle') {
                statusEl.textContent = fa ? 'آماده' : 'Ready';
            }
        }
    }
    function startAnalyserLoop(stream) {
        try {
            var AudioCtx = window.AudioContext || window.webkitAudioContext;
            if (!AudioCtx) return;
            var ctx = new AudioCtx();
            if (ctx.state === 'suspended') {
                ctx.resume().catch(function(){});
            }
            var src = ctx.createMediaStreamSource(stream);
            var analyser = ctx.createAnalyser();
            analyser.fftSize = 256;
            analyser.smoothingTimeConstant = 0.72;
            src.connect(analyser);
            micState.audioCtx = ctx;
            micState.analyser = analyser;
            var data = new Uint8Array(analyser.frequencyBinCount);
            function tick() {
                if (!micState.analyser || (micState.mode !== 'meter' && micState.mode !== 'recording')) return;
                analyser.getByteTimeDomainData(data);
                var sum = 0;
                for (var i = 0; i < data.length; i++) {
                    var v = (data[i] - 128) / 128;
                    sum += v * v;
                }
                var rms = Math.sqrt(sum / data.length);
                var pct = Math.min(100, Math.max(2, Math.round(rms * 320)));
                var fill = document.getElementById('agy-mic-meter-fill');
                if (fill) fill.style.width = pct + '%';
                micState.rafId = requestAnimationFrame(tick);
            }
            micState.rafId = requestAnimationFrame(tick);
        } catch (e) {}
    }
    function handleMicError(err) {
        stopAllMicActivity(true);
        var fa = isFaUi();
        var msg = (err && err.name === 'NotAllowedError')
            ? (fa ? 'دسترسی میکروفون رد شد' : 'Mic permission denied')
            : (fa ? 'خطا در دسترسی به میکروفون' : 'Microphone unavailable');
        updateMicTesterUi(msg);
    }
    function startLiveMicMeter() {
        if (micState.mode === 'meter') {
            stopAllMicActivity(true);
            return;
        }
        stopAllMicActivity(true);
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
            handleMicError(null);
            return;
        }
        micState.mode = 'meter';
        updateMicTesterUi();
        navigator.mediaDevices.getUserMedia({ audio: true }).then(function(stream) {
            if (micState.mode !== 'meter' || !document.getElementById('agy-mic-tester-card')) {
                stream.getTracks().forEach(function(t) { try { t.stop(); } catch (e) {} });
                return;
            }
            micState.stream = stream;
            startAnalyserLoop(stream);
            updateMicTesterUi();
        }).catch(handleMicError);
    }
    function startRecordAndPlay() {
        if (micState.mode === 'recording') {
            micState.abortPlayback = false;
            if (micState.recTimer) { clearInterval(micState.recTimer); micState.recTimer = 0; }
            if (micState.recAutoStop) { clearTimeout(micState.recAutoStop); micState.recAutoStop = 0; }
            if (micState.recorder && micState.recorder.state !== 'inactive') {
                try { micState.recorder.stop(); } catch (e) { stopAllMicActivity(true); }
            } else {
                stopAllMicActivity(true);
            }
            return;
        }
        if (micState.mode === 'playing') {
            stopAllMicActivity(true);
            return;
        }
        stopAllMicActivity(true);
        if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia || typeof MediaRecorder === 'undefined') {
            handleMicError(null);
            return;
        }
        micState.mode = 'recording';
        micState.abortPlayback = false;
        micState.chunks = [];
        var fa = isFaUi();
        updateMicTesterUi(fa ? 'در حال ضبط (۰ / ۱۰ ثانیه)...' : 'Recording (0s / 10s)...');
        navigator.mediaDevices.getUserMedia({ audio: true }).then(function(stream) {
            if (micState.mode !== 'recording' || !document.getElementById('agy-mic-tester-card')) {
                stream.getTracks().forEach(function(t) { try { t.stop(); } catch (e) {} });
                return;
            }
            micState.stream = stream;
            startAnalyserLoop(stream);
            var opts = {};
            if (typeof MediaRecorder.isTypeSupported === 'function') {
                if (MediaRecorder.isTypeSupported('audio/webm;codecs=opus')) opts.mimeType = 'audio/webm;codecs=opus';
                else if (MediaRecorder.isTypeSupported('audio/webm')) opts.mimeType = 'audio/webm';
            }
            var rec = new MediaRecorder(stream, opts);
            micState.recorder = rec;
            micState.recStartedAt = Date.now();
            rec.ondataavailable = function(ev) {
                if (ev.data && ev.data.size > 0) micState.chunks.push(ev.data);
            };
            rec.onstop = function() {
                if (micState.recTimer) { clearInterval(micState.recTimer); micState.recTimer = 0; }
                if (micState.recAutoStop) { clearTimeout(micState.recAutoStop); micState.recAutoStop = 0; }
                stopMicTracksAndAudioCtx();
                var aborted = micState.abortPlayback;
                var chunks = micState.chunks;
                micState.chunks = [];
                micState.recorder = null;
                if (aborted || !chunks || chunks.length === 0) {
                    micState.mode = 'idle';
                    updateMicTesterUi();
                    return;
                }
                var blob = new Blob(chunks, { type: rec.mimeType || 'audio/webm' });
                stopMicPlayback();
                var url = URL.createObjectURL(blob);
                micState.blobUrl = url;
                var audio = new Audio(url);
                micState.audio = audio;
                micState.mode = 'playing';
                updateMicTesterUi();
                audio.onended = function() {
                    stopMicPlayback();
                    micState.mode = 'idle';
                    updateMicTesterUi();
                };
                audio.onerror = function() {
                    stopMicPlayback();
                    micState.mode = 'idle';
                    updateMicTesterUi(isFaUi() ? 'خطا در پخش صدا' : 'Playback failed');
                };
                audio.play().catch(function() {
                    stopMicPlayback();
                    micState.mode = 'idle';
                    updateMicTesterUi(isFaUi() ? 'خطا در پخش صدا' : 'Playback failed');
                });
            };
            rec.start(200);
            micState.recTimer = setInterval(function() {
                if (micState.mode !== 'recording') return;
                var sec = Math.min(10, Math.floor((Date.now() - micState.recStartedAt) / 1000));
                updateMicTesterUi(isFaUi() ? ('در حال ضبط (' + sec + ' / ۱۰ ثانیه)...') : ('Recording (' + sec + 's / 10s)...'));
            }, 250);
            micState.recAutoStop = setTimeout(function() {
                if (micState.mode === 'recording' && micState.recorder && micState.recorder.state !== 'inactive') {
                    micState.abortPlayback = false;
                    try { micState.recorder.stop(); } catch (e) {}
                }
            }, 10000);
        }).catch(handleMicError);
    }
    function ensureMicTesterCard() {
        try {
            var micCtrl = document.querySelector('[data-testid="voice-settings-mic"]');
            var micLabel = document.getElementById('voice-microphone-label');
            var anchor = micCtrl || micLabel;
            if (!anchor || anchor.offsetParent === null) {
                if (micState.mode !== 'idle' || micState.stream) {
                    stopAllMicActivity(true);
                }
                return;
            }
            var micRow = (micLabel && micLabel.closest('[class*="justify-between"]')) ||
                (micCtrl && micCtrl.closest('[class*="justify-between"]'));
            if (!micRow || !micRow.parentNode) return;
            var existing = document.getElementById('agy-mic-tester-card');
            if (existing) {
                if (existing.parentNode !== micRow.parentNode || existing.previousSibling !== micRow) {
                    micRow.parentNode.insertBefore(existing, micRow.nextSibling);
                }
                updateMicTesterUi();
                return;
            }
            var card = document.createElement('div');
            card.id = 'agy-mic-tester-card';
            card.className = 'rounded-lg border text-sm';
            card.style.cssText = 'box-sizing:border-box;width:auto;max-width:100%;margin:6px 12px 10px 12px;padding:10px 12px;background:var(--secondary,rgba(128,128,128,0.08));border-color:var(--border,rgba(128,128,128,0.24));';
            card.innerHTML =
                '<div style="display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:8px;flex-wrap:wrap;">' +
                    '<span id="agy-mic-tester-title" style="font-weight:600;font-size:13px;">Test Mic</span>' +
                    '<span id="agy-mic-tester-status" style="font-size:11.5px;opacity:0.75;">Ready</span>' +
                '</div>' +
                '<div style="height:6px;width:100%;border-radius:999px;background:rgba(128,128,128,0.24);overflow:hidden;margin-bottom:9px;">' +
                    '<div id="agy-mic-meter-fill" style="height:100%;width:0%;border-radius:999px;background:var(--primary,#3B82F6);transition:width 60ms linear;"></div>' +
                '</div>' +
                '<div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">' +
                    '<button id="agy-mic-live-btn" type="button" class="px-2.5 py-1.5 rounded-md border text-xs font-medium bg-background hover:bg-muted transition-colors" style="border-color:var(--border,rgba(128,128,128,0.3));cursor:pointer;">Live Meter</button>' +
                    '<button id="agy-mic-rec-btn" type="button" class="px-2.5 py-1.5 rounded-md border text-xs font-medium bg-background hover:bg-muted transition-colors" style="border-color:var(--border,rgba(128,128,128,0.3));cursor:pointer;">Record & Play</button>' +
                '</div>';
            micRow.parentNode.insertBefore(card, micRow.nextSibling);
            var liveBtn = document.getElementById('agy-mic-live-btn');
            var recBtn = document.getElementById('agy-mic-rec-btn');
            if (liveBtn) liveBtn.addEventListener('click', function(e) { e.preventDefault(); startLiveMicMeter(); });
            if (recBtn) recBtn.addEventListener('click', function(e) { e.preventDefault(); startRecordAndPlay(); });
            updateMicTesterUi();
        } catch (e) {}
    }
    if (!window.__agyMicLifecycleHooked) {
        window.__agyMicLifecycleHooked = true;
        document.addEventListener('visibilitychange', function() {
            if (document.hidden) stopAllMicActivity(true);
        });
        window.addEventListener('pagehide', function() {
            stopAllMicActivity(true);
        });
    }

    function replaceBtnIconAndLabel(btn, labelTxt, labelAttr) {
        var svg = btn.querySelector('svg');
        if (svg) {
            var svgCls = svg.getAttribute('class') || '';
            var svgW = svg.getAttribute('width') || '16';
            var svgH = svg.getAttribute('height') || '16';
            var newSvg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
            newSvg.setAttribute('viewBox', '0 0 24 24');
            newSvg.setAttribute('width', svgW);
            newSvg.setAttribute('height', svgH);
            newSvg.setAttribute('fill', 'currentColor');
            newSvg.setAttribute('aria-hidden', 'true');
            if (svgCls) newSvg.setAttribute('class', svgCls);
            newSvg.innerHTML = '<path d="M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z"/>';
            svg.parentNode.replaceChild(newSvg, svg);
        }
        var walker = document.createTreeWalker(btn, NodeFilter.SHOW_TEXT, null);
        var tn;
        var replacedLabel = false;
        while ((tn = walker.nextNode())) {
            if (tn.nodeValue && tn.nodeValue.trim().length > 0) {
                tn.nodeValue = labelTxt;
                if (tn.parentElement) tn.parentElement.setAttribute(labelAttr, '1');
                replacedLabel = true;
                break;
            }
        }
        if (!replacedLabel) {
            var span = document.createElement('span');
            span.setAttribute(labelAttr, '1');
            span.textContent = labelTxt;
            btn.appendChild(span);
        }
    }
    function ensureGalleryAttachMenuItem() {
        try {
            var fa = isFaUi();
            var labelTxt = fa ? 'گالری و تصاویر' : 'Photos & Gallery';

            // 1. Project / desktop "Upload Files" menu
            var uploadInput = document.querySelector('input[data-testid="upload-project-files-input"]');
            if (uploadInput && uploadInput.parentElement && uploadInput.parentElement.parentNode) {
                var wrapper = uploadInput.parentElement;
                var uploadBtn = wrapper.querySelector('button, [role="button"]');
                if (uploadBtn) {
                    var existingWrap = document.getElementById('agy-upload-gallery-wrap');
                    if (existingWrap) {
                        var existingLabel = existingWrap.querySelector('[data-agy-gallery-label="1"]');
                        if (existingLabel && existingLabel.textContent !== labelTxt) existingLabel.textContent = labelTxt;
                        if (existingWrap.previousSibling !== wrapper) wrapper.parentNode.insertBefore(existingWrap, wrapper.nextSibling);
                    } else {
                        var galleryWrap = document.createElement('div');
                        galleryWrap.id = 'agy-upload-gallery-wrap';
                        galleryWrap.className = wrapper.className || 'relative';
                        var pBtn = uploadBtn.cloneNode(true);
                        pBtn.id = 'agy-upload-gallery-btn';
                        pBtn.setAttribute('type', 'button');
                        pBtn.setAttribute('data-testid', 'agy-upload-gallery-button');
                        replaceBtnIconAndLabel(pBtn, labelTxt, 'data-agy-gallery-label');
                        pBtn.addEventListener('click', function(e) {
                            e.preventDefault();
                            e.stopPropagation();
                            try {
                                uploadInput.setAttribute('accept', 'image/*');
                                uploadInput.click();
                            } finally {
                                setTimeout(function() {
                                    try { uploadInput.removeAttribute('accept'); } catch (err) {}
                                }, 300);
                            }
                        });
                        galleryWrap.appendChild(pBtn);
                        wrapper.parentNode.insertBefore(galleryWrap, wrapper.nextSibling);
                    }
                }
            }

            // 2. Mobile "+" ("Add Context" / "افزودن زمینه") bottom sheet or popover menu
            // Restricted strictly to newly added / open dialog/menu/popover containers (never full-DOM scan).
            var sheets = [];
            var overlays = document.querySelectorAll('[role="dialog"], [role="menu"], [data-state="open"], [data-radix-popper-content-wrapper]');
            for (var o = 0; o < overlays.length; o++) {
                var overlay = overlays[o];
                if (!overlay || overlay.offsetParent === null) continue;
                var candidates = overlay.querySelectorAll('div, span, p, h1, h2, h3, [role="heading"]');
                for (var h = 0; h < candidates.length; h++) {
                    var hdr = candidates[h];
                    if (!hdr || hdr.childElementCount > 1) continue;
                    var hTxt = (hdr.textContent || '').replace(/\s+/g, ' ').trim();
                    if (hTxt === 'Add Context' || hTxt === 'Add context' || hTxt === 'افزودن زمینه') {
                        var container = hdr.parentElement;
                        for (var up = 0; up < 3 && container && container !== overlay.parentElement; up++) {
                            if (container.querySelectorAll('svg').length >= 3) break;
                            container = container.parentElement;
                        }
                        if (container) sheets.push(container);
                    }
                }
            }
            for (var i = 0; i < sheets.length; i++) {
                var sheet = sheets[i];
                if (!sheet || sheet.offsetParent === null) continue;
                var items = sheet.querySelectorAll('button, [role="menuitem"], [role="button"], div, a');
                var filesBtn = null;
                for (var j = 0; j < items.length; j++) {
                    var it = items[j];
                    if (it.id === 'agy-mobile-gallery-btn' || it.id === 'agy-upload-gallery-btn') continue;
                    var itTxt = (it.textContent || '').replace(/\s+/g, ' ').trim();
                    if ((itTxt === 'Files' || itTxt === 'فایل‌ها') && it.querySelector('svg')) {
                        if (it.matches && it.matches('button, [role="menuitem"], [role="button"]')) {
                            filesBtn = it;
                            break;
                        }
                        if (!filesBtn) filesBtn = it;
                    }
                }
                if (!filesBtn || !filesBtn.parentNode) continue;
                var existingMob = document.getElementById('agy-mobile-gallery-btn');
                if (existingMob) {
                    var mobLbl = existingMob.querySelector('[data-agy-mobile-gallery-label="1"]');
                    if (mobLbl && mobLbl.textContent !== labelTxt) mobLbl.textContent = labelTxt;
                    if (existingMob.parentNode !== filesBtn.parentNode || existingMob.previousSibling !== filesBtn) {
                        filesBtn.parentNode.insertBefore(existingMob, filesBtn.nextSibling);
                    }
                } else {
                    var mBtn = filesBtn.cloneNode(true);
                    mBtn.id = 'agy-mobile-gallery-btn';
                    mBtn.setAttribute('data-testid', 'agy-mobile-gallery-button');
                    replaceBtnIconAndLabel(mBtn, labelTxt, 'data-agy-mobile-gallery-label');
                    mBtn.addEventListener('click', function(e) {
                        e.preventDefault();
                        e.stopPropagation();
                        var fileInputs = document.querySelectorAll('input[type="file"]');
                        var prevAccepts = [];
                        for (var k = 0; k < fileInputs.length; k++) {
                            prevAccepts.push(fileInputs[k].getAttribute('accept'));
                            fileInputs[k].setAttribute('accept', 'image/*');
                        }
                        try {
                            filesBtn.click();
                        } finally {
                            setTimeout(function() {
                                for (var k = 0; k < fileInputs.length; k++) {
                                    try {
                                        if (prevAccepts[k] === null) fileInputs[k].removeAttribute('accept');
                                        else fileInputs[k].setAttribute('accept', prevAccepts[k]);
                                    } catch (err) {}
                                }
                            }, 350);
                        }
                    });
                    filesBtn.parentNode.insertBefore(mBtn, filesBtn.nextSibling);
                }
            }
        } catch (e) {}
    }

    var uiInjectScheduled = false;
    var uiDirty = true;
    var checkDirty = true;
    function runUiInjections() {
        uiInjectScheduled = false;
        if (document.hidden) return;
        uiDirty = false;
        ensureHeaderControlsButton();
        ensureMicTesterCard();
        ensureGalleryAttachMenuItem();
    }
    window.__agyRunUiInjections = runUiInjections;
    function scheduleUiInjections() {
        if (uiInjectScheduled || document.hidden) return;
        uiInjectScheduled = true;
        if (typeof window.requestIdleCallback === 'function') {
            window.requestIdleCallback(runUiInjections, { timeout: 250 });
        } else {
            setTimeout(runUiInjections, 250);
        }
    }
    var OVERLAY_TRIGGER_SEL = '[role="dialog"], [role="menu"], [data-state="open"], [data-radix-popper-content-wrapper], [data-testid="voice-settings-mic"], input[data-testid="upload-project-files-input"], header';
    function nodeMayNeedUiInjection(node) {
        if (!node || node.nodeType !== 1) return false;
        if (node.matches && node.matches(OVERLAY_TRIGGER_SEL)) return true;
        return !!(node.querySelector && node.querySelector(OVERLAY_TRIGGER_SEL));
    }
    var sharedObs = new MutationObserver(function(records) {
        // Text nodes can stream in place. Count that activity without rescanning
        // every button or reinjecting controls for each token.
        __agyLastDomActivityAt = Date.now();
        var needsCheck = false;
        var needsUi = false;
        var headerBtn = document.getElementById('agy-header-controls-btn');
        var headerMissing = !window.__agyUseFloatingPill && (!headerBtn || headerBtn.isConnected === false);
        for (var i = 0; i < records.length; i++) {
            var r = records[i];
            if (r.type === 'characterData') continue;
            needsCheck = true;
            if (headerMissing) {
                needsUi = true;
            } else if (r.type === 'attributes' && r.target && r.target.nodeType === 1) {
                if (r.target.matches && r.target.matches(OVERLAY_TRIGGER_SEL)) needsUi = true;
            } else if (r.type === 'childList' && r.addedNodes && r.addedNodes.length > 0) {
                for (var j = 0; j < r.addedNodes.length; j++) {
                    if (nodeMayNeedUiInjection(r.addedNodes[j])) {
                        needsUi = true;
                        break;
                    }
                }
            }
            if (needsCheck && needsUi) break;
        }
        if (needsCheck) {
            checkDirty = true;
            scheduleCheck();
        }
        if (needsUi) {
            uiDirty = true;
            scheduleUiInjections();
        }
    });
    function attachSharedObserver() {
        if (document.body) {
            sharedObs.observe(document.body, {
                childList: true,
                characterData: true,
                subtree: true,
                attributes: true,
                attributeFilter: ['aria-busy', 'aria-label', 'title', 'disabled', 'data-state']
            });
            runUiInjections();
        } else {
            setTimeout(attachSharedObserver, 300);
        }
    }
    attachSharedObserver();
    setTimeout(runUiInjections, 700);
    setTimeout(runUiInjections, 1900);
    document.addEventListener('visibilitychange', function() {
        if (!document.hidden) {
            uiDirty = true;
            checkDirty = true;
            runUiInjections();
            checkState();
            checkDirty = false;
        }
    });
    // Left-to-right swipe gesture -> navigate to Projects tab / list view
    // Skips Android system edge-back zone, open modals, code blocks, editors, and horizontal scrollers.
    function __agyHasHorizontalScroller(el) {
        var cur = el;
        while (cur && cur !== document.body && cur !== document.documentElement) {
            if (cur.nodeType === 1) {
                var sw = cur.scrollWidth || 0;
                var cw = cur.clientWidth || 0;
                if (sw > cw + 6) {
                    var cs = getComputedStyle(cur);
                    var ox = cs.overflowX;
                    if (ox === 'auto' || ox === 'scroll' || ox === 'overlay') {
                        return true;
                    }
                }
            }
            cur = cur.parentNode;
        }
        return false;
    }
    function __agyNavigateToProjects() {
        try {
            // 1. Direct visible Projects tab / nav item
            var directSel = 'button[data-testid*="project" i], a[data-testid*="project" i], [role="tab"][aria-label*="Project" i], [role="tab"][aria-label*="پروژه"], button[aria-label="Projects"], button[aria-label="پروژه‌ها"], a[aria-label="Projects"], a[aria-label="پروژه‌ها"], a[href="/projects"], a[href$="/projects"], a[href*="#/projects"]';
            var direct = document.querySelectorAll(directSel);
            for (var i = 0; i < direct.length; i++) {
                var el = direct[i];
                if (el && el.offsetParent !== null) {
                    var sel = el.getAttribute('aria-selected') === 'true' || el.getAttribute('aria-current') === 'page';
                    if (sel) return false;
                    el.click();
                    return true;
                }
            }
            // 2. Visible text button matching "Projects" / "پروژه‌ها" in nav/header/aside
            var navBtns = document.querySelectorAll('nav button, nav a, header button, header a, [role="tablist"] button, [role="tablist"] [role="tab"]');
            for (var j = 0; j < navBtns.length; j++) {
                var nb = navBtns[j];
                if (!nb || nb.offsetParent === null) continue;
                var txt = (nb.textContent || '').trim();
                if (txt === 'Projects' || txt === 'پروژه‌ها') {
                    var isSel = nb.getAttribute('aria-selected') === 'true' || nb.getAttribute('aria-current') === 'page';
                    if (isSel) return false;
                    nb.click();
                    return true;
                }
            }
            // 3. Conversation view top-left Back button (returns to Projects / conversations list)
            var backSel = 'button[data-testid*="back" i], button[aria-label="Back"], button[aria-label="Go back"], button[aria-label="بازگشت"], header button[aria-label*="back" i]';
            var backBtn = document.querySelector(backSel);
            if (backBtn && backBtn.offsetParent !== null) {
                backBtn.click();
                return true;
            }
            if (window.location && window.location.pathname && window.location.pathname !== '/' && window.history && window.history.length > 1) {
                window.history.back();
                return true;
            }
        } catch (e) {}
        return false;
    }
    window.__agyNavigateToProjects = __agyNavigateToProjects;
    if (!window.__agySwipeProjectsInstalled) {
        window.__agySwipeProjectsInstalled = true;
        var swipeStart = null;
        var SWIPE_SKIP_SEL = 'pre, code, .monaco-editor, .xterm, table, input, textarea, select, [contenteditable="true"], [role="slider"], [role="dialog"], [role="menu"], [role="listbox"], [aria-modal="true"], [class*="diffEditor"], [class*="diff-"]';
        document.addEventListener('touchstart', function(ev) {
            swipeStart = null;
            if (!ev.touches || ev.touches.length !== 1) return;
            var t = ev.touches[0];
            // Avoid competing with Android's system edge-back gesture
            if (t.clientX < 28) return;
            var target = ev.target;
            if (!target || (target.closest && target.closest(SWIPE_SKIP_SEL))) return;
            if (__agyHasHorizontalScroller(target)) return;
            swipeStart = { x: t.clientX, y: t.clientY, time: Date.now(), target: target };
        }, { passive: true, capture: true });
        document.addEventListener('touchcancel', function() {
            swipeStart = null;
        }, { passive: true, capture: true });
        document.addEventListener('touchend', function(ev) {
            if (!swipeStart || !ev.changedTouches || ev.changedTouches.length !== 1) {
                swipeStart = null;
                return;
            }
            var t = ev.changedTouches[0];
            var dx = t.clientX - swipeStart.x;
            var dy = t.clientY - swipeStart.y;
            var dt = Date.now() - swipeStart.time;
            swipeStart = null;
            // Strict left-to-right horizontal swipe threshold
            if (dx >= 85 && dt <= 650 && Math.abs(dy) <= Math.min(55, dx * 0.55)) {
                __agyNavigateToProjects();
            }
        }, { passive: true, capture: true });
    }

    setInterval(function() {
        if (document.hidden && busySince === 0) return;
        if (busySince > 0 || checkDirty) {
            checkDirty = false;
            checkState();
        }
        if (!document.hidden) {
            var hb = document.getElementById('agy-header-controls-btn');
            var headerMissing = !window.__agyUseFloatingPill && (!hb || hb.isConnected === false);
            if (uiDirty || headerMissing) {
                runUiInjections();
            }
        }
    }, 8000);
})();
