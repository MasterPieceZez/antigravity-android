(function() {
    var enableBidi = /*__ENABLE_BIDI__*/false;
    var enablePersianUi = /*__ENABLE_PERSIAN_UI__*/false;
    var enableRtlUi = /*__ENABLE_RTL_UI__*/false;
    var targetLang = /*__TARGET_LANG__*/"";
    var dictAssetUrl = /*__FA_DICT_URL__*/"";
    var inlineDict = /*__INLINE_DICT__*/null;
    if (window.__agyBidiInstalled && typeof window.__agyApplyBidiConfig === 'function') {
        if (window.__agyBidiState) {
            window.__agyBidiState.dictUrl = dictAssetUrl;
            window.__agyBidiState.faDict = (inlineDict && typeof inlineDict === 'object') ? inlineDict : null;
            window.__agyBidiState.faDictLoading = false;
        }
        window.__agyApplyBidiConfig(enableBidi, enablePersianUi, enableRtlUi, targetLang, dictAssetUrl);
        return;
    }
    window.__agyBidiCfg = {
        enableBidi: enableBidi,
        enablePersianUi: enablePersianUi,
        enableRtlUi: enableRtlUi,
        targetLang: targetLang || (enablePersianUi ? 'fa' : 'en')
    };

    var st = window.__agyBidiState || (window.__agyBidiState = {
        origText: new WeakMap(),
        origAttr: new WeakMap(),
        origDir: new WeakMap(),
        origChromeDir: new WeakMap(),
        faDict: null,
        faDictLoading: false,
        dictUrl: dictAssetUrl,
        observerInstalled: false,
        observer: null,
        applying: false,
        hasTranslated: false
    });
    var ASCII_ONLY_RE = /^[\x00-\x7F]*$/;

    if (inlineDict && typeof inlineDict === 'object') {
        st.faDict = inlineDict;
    }

    var STYLE_ID = 'agy-bidi-style';
    var BIDI_TARGET_SEL = 'p, li, h1, h2, h3, h4, h5, h6, blockquote, textarea, [contenteditable="true"], [class*="prose"], [class*="markdown"], [data-testid*="message"], [class*="message-content"], [class*="message-body"], [class*="chat-message"]';
    var CODE_LOCK_SEL = 'pre, code, kbd, samp, .monaco-editor, .xterm, [class*="diff-"], [class*="-diff"], [class*="diffEditor"], [class*="DiffEditor"], [class*="bg-diffEditor"], [class*="terminal-"], [class*="-terminal"], .terminal, [data-testid*="terminal"]:not([data-testid*="shortcut"]):not([data-testid*="keybind"]):not([role="dialog"] [data-testid*="terminal"]), [data-testid*="diff"]';
    var HARD_SKIP_SEL = 'pre, code, kbd, samp, script, style, noscript, svg, .monaco-editor, .xterm, [class*="diff-"], [class*="-diff"], [class*="diffEditor"], [class*="DiffEditor"], [class*="bg-diffEditor"], [class*="terminal-"], [class*="-terminal"], .terminal, [data-testid*="terminal"]:not([data-testid*="shortcut"]):not([data-testid*="keybind"]):not([role="dialog"] [data-testid*="terminal"]), [data-testid*="diff"]';
    var CHAT_PROSE_SEL = '[data-testid="live-user-turn"], [data-testid="live-agent-turn"], [data-testid*="message-content"], [class*="message-content"], [class*="message-body"], .prose, [class*="prose "], [class*=" prose"], [class*="markdown"]';
    var CHROME_CONTAINER_SEL = '[role="dialog"], [role="menu"], [role="listbox"], [role="tooltip"], [aria-modal="true"], [data-state="open"], [data-radix-popper-content-wrapper], [data-radix-menu-content], [data-radix-dropdown-menu-content], [data-radix-select-viewport], [data-radix-popover-content], nav, aside, header, [class*="settings"], [data-testid*="settings"], [class*="sidebar"], [class*="toolbar"], [class*="popover"], [class*="sheet"]';
    var PANEL_RTL_SEL = '[role="dialog"], [role="menu"], [role="listbox"], [aria-modal="true"], [data-radix-popper-content-wrapper], [data-radix-menu-content], [data-radix-dropdown-menu-content], [data-radix-select-viewport], [data-radix-popover-content], [class*="popover"], [class*="sheet"], [class*="settings"]';
    var KBD_BADGE_RE = /^(?:Ctrl|Cmd|Alt|Shift|Meta|CmdOrCtrl|Opt|⌘|⌥|⌃|⇧)(?:\s*\+\s*[^\s]+)+$/i;
    var LTR_VALUE_RE = /^(?:(?:Ctrl|Cmd|Alt|Shift|Meta|CmdOrCtrl|Opt|⌘|⌥|⌃|⇧)(?:\s*\+\s*[^\s]+)+|#[0-9a-fA-F]{3,8}|-?\d+(?:\.\d+)?(?:px|rem|em|vh|vw|%|ms|s))$/i;

    function ensureFaDictLoaded() {
        if (st.faDict || st.faDictLoading || !st.dictUrl) return;
        st.faDictLoading = true;
        fetch(st.dictUrl, { cache: 'force-cache' })
            .then(function(r) { return r.ok ? r.json() : null; })
            .then(function(dict) {
                st.faDictLoading = false;
                if (dict && typeof dict === 'object') {
                    st.faDict = dict;
                    if (window.__agyBidiCfg && window.__agyBidiCfg.enablePersianUi) {
                        applyAll();
                    }
                }
            })
            .catch(function() {
                st.faDictLoading = false;
            });
    }

    function translateDurationFa(dur) {
        var s = String(dur || '').trim()
            .replace(/(\d+)\s*d(?![a-z])/gi, '$1 روز')
            .replace(/(\d+)\s*h(?![a-z])/gi, '$1 ساعت')
            .replace(/(\d+)\s*m(?![a-z])/gi, '$1 دقیقه')
            .replace(/(\d+)\s*s(?![a-z])/gi, '$1 ثانیه')
            .replace(/\b(\d+)\s*days?\b/gi, '$1 روز')
            .replace(/\b(\d+)\s*hours?\b/gi, '$1 ساعت')
            .replace(/\b(\d+)\s*minutes?\b/gi, '$1 دقیقه')
            .replace(/\b(\d+)\s*seconds?\b/gi, '$1 ثانیه')
            .replace(/\band\b/gi, 'و')
            .replace(/,\s*/g, '، ');
        return s.replace(/(روز|ساعت|دقیقه|ثانیه)\s+(?=\d+\s*(?:روز|ساعت|دقیقه|ثانیه))/g, '$1 و ');
    }

    var GEMINI_WORD_MAP = {
        'helium': 'هلیوم',
        'hydrogen': 'هیدروژن',
        'carbon': 'کربن',
        'argon': 'آرگون',
        'neon': 'نئون',
        'lithium': 'لیتیوم',
        'nitrogen': 'نیتروژن',
        'oxygen': 'اکسیژن',
        'silicon': 'سیلیکون',
        'flash': 'فلش',
        'pro': 'پرو',
        'ultra': 'اولترا'
    };
    var MODEL_NAME_MAP = {
        'gemini helium': 'جمینای هلیوم',
        'gemini 4 helium': 'جمینای ۴ هلیوم',
        'gemini 4 hydrogen': 'جمینای ۴ هیدروژن',
        'gemini 3.8 flash': 'جمینای ۳.۸ فلش',
        'gemini 4 carbon': 'جمینای ۴ کربن',
        'gemini 4 argon': 'جمینای ۴ آرگون',
        'gemini 4 neon': 'جمینای ۴ نئون',
        'claude sonnet 4.6': 'کلود سونت ۴.۶',
        'claude opus 4.6': 'کلود اوپوس ۴.۶',
        'gpt-oss 120b': 'جی‌پی‌تی اوپن‌سورس ۱۲۰B'
    };
    var MODEL_TAG_MAP = {
        'thinking': 'استدلالی',
        'minimal': 'حداقل',
        'low': 'کم',
        'medium': 'متوسط',
        'high': 'زیاد',
        'extra high': 'خیلی زیاد',
        'very high': 'خیلی زیاد',
        'xhigh': 'خیلی زیاد',
        'extra': 'بسیار زیاد',
        'max': 'حداکثر'
    };
    var CLAUDE_FAM_MAP = { 'opus': 'اوپوس', 'sonnet': 'سونت', 'haiku': 'هایکو' };
    var SANDBOX_PRESET_MAP = { 'default': 'پیش‌فرض', 'auto': 'خودکار', 'turbo': 'توربو', 'request review': 'درخواست بررسی' };
    var RE_SEE_ALL = /^See all\s*\((\d+)\)$/i;
    var RE_SHOW_ALL = /^Show all\s*\((\d+)\)$/i;
    var RE_SHOW_MORE = /^Show more\s*\((\d+)\)$/i;
    var RE_SHOW_SUBMITTED = /^Show submitted\s*\((\d+)\)$/i;
    var RE_SIDEBAR_ITEM = /^Select Sidebar Item\s+(\d+)$/i;
    var RE_CONVERSATIONS = /^(\d+)\s+conversations?$/i;
    var RE_PINNED = /^(\d+)\s+pinned$/i;
    var RE_FILES_CHANGED = /^(\d+)\s+files?\s+changed$/i;
    var RE_FILES = /^(\d+)\s+files?$/i;
    var RE_CHANGES = /^(\d+)\s+changes?$/i;
    var RE_SEC_AGO = /^(\d+)\s*(?:s|sec|seconds?)\s+ago$/i;
    var RE_MIN_AGO = /^(\d+)\s*(?:m|min|minutes?)\s+ago$/i;
    var RE_HR_AGO = /^(\d+)\s*(?:h|hr|hours?)\s+ago$/i;
    var RE_DAY_AGO = /^(\d+)\s*(?:d|days?)\s+ago$/i;
    var RE_WK_AGO = /^(\d+)\s*(?:w|wk|weeks?)\s+ago$/i;
    var RE_AI_CREDITS = /^Available AI credits:\s*(.+)$/i;
    var RE_YOUR_PLAN = /^Your plan:\s*(.+)$/i;
    var RE_PCT_LEFT = /^(\d+(?:\.\d+)?)%\s+left$/i;
    var RE_PCT_REM = /^(\d+(?:\.\d+)?)%\s+remaining$/i;
    var RE_PCT_USED = /^(\d+(?:\.\d+)?)%\s+used$/i;
    var RE_RESETS_IN = /^Resets?\s+in\s+(.+?)\.?$/i;
    var RE_REFRESHES_IN = /^Refreshes?\s+in\s+(.+?)\.?$/i;
    var RE_EXPIRES_IN = /^Expires?\s+in\s+(.+?)\.?$/i;
    var RE_H_LIMIT = /^(\d+)\s*h\s+limit$/i;
    var RE_START_PRO = /^Start paid Pro for\s+(.+)$/i;
    var RE_WEEKLY_USED = /^You have used some of your weekly limit,\s*it will fully refresh in\s+(.+?)\.?$/i;
    var RE_5H_USED = /^You have used some of your 5-hour limit,\s*it will fully refresh in\s+(.+?)\.?$/i;
    var RE_CHOOSE_VOICE = /^Choose\s+(.+?)'s\s+Voice$/i;
    var RE_GEMINI_LIVE = /^Powered by Gemini Live\s*·\s*(.+)$/i;
    var RE_SANDBOX_NEEDS = /^(Default|Auto|Turbo|Request Review)(?:\s+and\s+(Default|Auto|Turbo|Request Review))?\s+needs?\s+the\s+terminal\s+sandbox,\s+which\s+isn't\s+available\s+on\s+this\s+host\.$/i;
    var RE_CREDITS_TOGGLE = /^When toggled on,\s+(.+?)\s+will use your AI credits to fulfill model requests once you're out of model quota\./i;
    var RE_TAG_DEFAULT = /^(Minimal|Low|Medium|High|Extra High|Very High|XHigh|Extra|Max)\s*\(Default\)$/i;
    var RE_KNOWN_MODEL = /^(Gemini Helium|Gemini 4 Helium|Gemini 4 Hydrogen|Gemini 3\.8 Flash|Gemini 4 Carbon|Gemini 4 Argon|Gemini 4 Neon|Claude Sonnet 4\.6|Claude Opus 4\.6|GPT-OSS 120B)(?:\s*\((Thinking|Minimal|Low|Medium|High|Extra High|Very High|XHigh|Extra|Max)\))?$/i;
    var RE_GEMINI_MODEL = /^Gemini(?:\s+([0-9.]+))?\s+(Helium|Hydrogen|Carbon|Argon|Neon|Lithium|Nitrogen|Oxygen|Silicon|Flash|Pro|Ultra)(?:\s*\((Thinking|Minimal|Low|Medium|High|Extra High|Very High|XHigh|Extra|Max)\))?$/i;
    var RE_CLAUDE_MODEL = /^Claude\s+(Opus|Sonnet|Haiku)\s+([0-9.]+)(?:\s*\((Thinking|Minimal|Low|Medium|High|Extra High|Very High|XHigh|Extra|Max)\))?$/i;
    var RE_YES_AND_ALWAYS_CONV = /^Yes,\s*and always allow\s+'(.+?)'\s+in this conversation$/i;
    var RE_YES_AND_ALWAYS = /^Yes,\s*and always allow\s+'(.+?)'$/i;
    var RE_YES_ALLOW_CONV = /^Yes,\s*allow\s+'?(.+?)'?\s+in this conversation$/i;
    var RE_YES_ALWAYS = /^Yes,\s*always allow\s+(.+?)$/i;
    var RE_YES_RULE_CONV = /^Yes,\s*save rule for\s+'(.+?)'\s+in this conversation$/i;
    var RE_YES_RULE_GLOBAL = /^Yes,\s*save rule for\s+'(.+?)'\s+globally$/i;
    var RE_ALLOW_Q = /^Allow\s+(.+?)\?$/i;
    var RE_SAVE_RULE_Q = /^Save rule to always allow\s+(.+?)\?$/i;
    var RE_SEND_FEEDBACK_AS = /^Send feedback as\s+(.+)$/i;

    var DYNAMIC_L10N = {
        'ar': {
            seeAll: 'عرض الكل', showAll: 'إظهار الكل', showMore: 'إظهار المزيد', showSub: 'إظهار المرسَلة',
            convs: 'محادثات', pinned: 'مثبّتة', filesChanged: 'ملفات معدّلة', files: 'ملفات', changes: 'تغييرات',
            secAgo: 'ثانية مضت', minAgo: 'دقيقة مضت', hrAgo: 'ساعة مضت', dayAgo: 'يوم مضى', wkAgo: 'أسبوع مضى',
            left: 'متبقي', used: 'مستخدم', resetsIn: 'إعادة التعيين خلال ', expiresIn: 'ينتهي خلال ',
            aiCredits: 'رصيد الذكاء الاصطناعي المتاح: ', yourPlan: 'خطتك: ', hLimit: 'حد {n} ساعات',
            startPro: 'بدء اشتراك Pro المدفوع مقابل ',
            weeklyUsed: 'لقد استخدمت جزءاً من الحد الأسبوعي، وسيتم تحديثه بالكامل خلال ',
            fiveHUsed: 'لقد استخدمت جزءاً من حد 5 ساعات، وسيتم تحديثه بالكامل خلال ',
            chooseVoice: 'اختر صوت ', geminiLive: 'مدعوم بواسطة Gemini Live · ',
            defaultTag: 'افتراضي', sendFeedbackAs: 'إرسال الملاحظات باسم ',
            yesAlwaysConv: 'نعم، واسمح دائماً بـ «{x}» في هذه المحادثة',
            yesAlways: 'نعم، واسمح دائماً بـ «{x}»',
            yesAllowConv: 'نعم، اسمح بـ «{x}» في هذه المحادثة',
            yesAlwaysPlain: 'نعم، اسمح دائماً بـ {x}',
            yesRuleConv: 'نعم، احفظ القاعدة لـ «{x}» في هذه المحادثة',
            yesRuleGlobal: 'نعم، احفظ القاعدة لـ «{x}» عالمياً',
            allowQ: 'السماح بـ {x}؟', saveRuleQ: 'حفظ قاعدة للسماح دائماً بـ {x}؟',
            visitLegalPre: 'تفضل بزيارة ', visitLegalPost: ' لطلب تغييرات في المحتوى لأسباب قانونية.'
        },
        'he': {
            seeAll: 'הצג הכל', showAll: 'הצג הכל', showMore: 'הצג עוד', showSub: 'הצג שנשלחו',
            convs: 'שיחות', pinned: 'נעוצות', filesChanged: 'קבצים שונו', files: 'קבצים', changes: 'שינויים',
            secAgo: 'שניות', minAgo: 'דקות', hrAgo: 'שעות', dayAgo: 'ימים', wkAgo: 'שבועות',
            left: 'נותר', used: 'בשימוש', resetsIn: 'מתאפס בעוד ', expiresIn: 'פג תוקף בעוד ',
            aiCredits: 'קרדיטים זמינים ל-AI: ', yourPlan: 'התוכנית שלך: ', hLimit: 'מגבלת {n} שעות',
            startPro: 'התחל מנוי Pro בתשלום ב-',
            weeklyUsed: 'השתמשת בחלק מהמגבלה השבועית שלך, היא תתחדש במלואה בעוד ',
            fiveHUsed: 'השתמשת בחלק ממגבלת 5 השעות שלך, היא תתחדש במלואה בעוד ',
            chooseVoice: 'בחר את הקול של ', geminiLive: 'מופעל על ידי Gemini Live · ',
            defaultTag: 'ברירת מחדל', sendFeedbackAs: 'שלח משוב בתור ',
            yesAlwaysConv: 'כן, ואפשר תמיד את "{x}" בשיחה זו',
            yesAlways: 'כן, ואפשר תמיד את "{x}"',
            yesAllowConv: 'כן, אפשר את "{x}" בשיחה זו',
            yesAlwaysPlain: 'כן, אפשר תמיד {x}',
            yesRuleConv: 'כן, שמור כלל עבור "{x}" בשיחה זו',
            yesRuleGlobal: 'כן, שמור כלל עבור "{x}" באופן גלובלי',
            allowQ: 'לאפשר את {x}?', saveRuleQ: 'לשמור כלל שיאפשר תמיד את {x}?',
            visitLegalPre: 'בקר ב-', visitLegalPost: ' כדי לבקש שינויי תוכן מסיבות משפטיות.'
        },
        'ru': {
            seeAll: 'Показать все', showAll: 'Показать все', showMore: 'Показать ещё', showSub: 'Показать отправленные',
            convs: 'чатов', pinned: 'закреплено', filesChanged: 'файлов изменено', files: 'файлов', changes: 'изменений',
            secAgo: 'сек. назад', minAgo: 'мин. назад', hrAgo: 'ч. назад', dayAgo: 'дн. назад', wkAgo: 'нед. назад',
            left: 'осталось', used: 'использовано', resetsIn: 'Сброс через ', expiresIn: 'Истекает через ',
            aiCredits: 'Доступно кредитов ИИ: ', yourPlan: 'Ваш тариф: ', hLimit: 'Лимит {n} ч',
            startPro: 'Подключить платный Pro за ',
            weeklyUsed: 'Вы использовали часть недельного лимита; он полностью обновится через ',
            fiveHUsed: 'Вы использовали часть 5-часового лимита; он полностью обновится через ',
            chooseVoice: 'Выберите голос ', geminiLive: 'На базе Gemini Live · ',
            defaultTag: 'По умолчанию', sendFeedbackAs: 'Отправить отзыв как ',
            yesAlwaysConv: 'Да, и всегда разрешать «{x}» в этом чате',
            yesAlways: 'Да, и всегда разрешать «{x}»',
            yesAllowConv: 'Да, разрешить «{x}» в этом чате',
            yesAlwaysPlain: 'Да, всегда разрешать {x}',
            yesRuleConv: 'Да, сохранить правило для «{x}» в этом чате',
            yesRuleGlobal: 'Да, сохранить правило для «{x}» глобально',
            allowQ: 'Разрешить {x}?', saveRuleQ: 'Сохранить правило, чтобы всегда разрешать {x}?',
            visitLegalPre: 'Посетите ', visitLegalPost: ', чтобы запросить изменение контента по юридическим причинам.'
        },
        'zh-CN': {
            seeAll: '查看全部', showAll: '显示全部', showMore: '显示更多', showSub: '显示已提交',
            convs: '个对话', pinned: '已置顶', filesChanged: '个文件已更改', files: '个文件', changes: '处更改',
            secAgo: '秒前', minAgo: '分钟前', hrAgo: '小时前', dayAgo: '天前', wkAgo: '周前',
            left: '剩余', used: '已用', resetsIn: '重置倒计时 ', expiresIn: '过期倒计时 ',
            aiCredits: '可用 AI 额度：', yourPlan: '当前套餐：', hLimit: '{n}小时限额',
            startPro: '开通付费 Pro：',
            weeklyUsed: '您已使用部分每周限额，将在以下时间后完全刷新：',
            fiveHUsed: '您已使用部分 5 小时限额，将在以下时间后完全刷新：',
            chooseVoice: '选择语音：', geminiLive: '由 Gemini Live 提供支持 · ',
            defaultTag: '默认', sendFeedbackAs: '以此身份发送反馈：',
            yesAlwaysConv: '是，并在此对话中始终允许“{x}”',
            yesAlways: '是，并始终允许“{x}”',
            yesAllowConv: '是，在此对话中允许“{x}”',
            yesAlwaysPlain: '是，始终允许 {x}',
            yesRuleConv: '是，在此对话中为“{x}”保存规则',
            yesRuleGlobal: '是，全局保存“{x}”的规则',
            allowQ: '允许 {x}？', saveRuleQ: '保存规则以始终允许 {x}？',
            visitLegalPre: '访问', visitLegalPost: '以出于法律原因请求更改内容。'
        },
        'es': {
            seeAll: 'Ver todo', showAll: 'Mostrar todo', showMore: 'Mostrar más', showSub: 'Mostrar enviados',
            convs: 'conversaciones', pinned: 'fijadas', filesChanged: 'archivos modificados', files: 'archivos', changes: 'cambios',
            secAgo: 's atrás', minAgo: 'min atrás', hrAgo: 'h atrás', dayAgo: 'd atrás', wkAgo: 'sem atrás',
            left: 'restante', used: 'usado', resetsIn: 'Se restablece en ', expiresIn: 'Caduca en ',
            aiCredits: 'Créditos de IA disponibles: ', yourPlan: 'Tu plan: ', hLimit: 'Límite de {n} h',
            startPro: 'Iniciar Pro de pago por ',
            weeklyUsed: 'Has usado parte de tu límite semanal; se restablecerá por completo en ',
            fiveHUsed: 'Has usado parte de tu límite de 5 horas; se restablecerá por completo en ',
            chooseVoice: 'Elegir voz de ', geminiLive: 'Con tecnología de Gemini Live · ',
            defaultTag: 'Predeterminado', sendFeedbackAs: 'Enviar comentarios como ',
            yesAlwaysConv: 'Sí, y permitir siempre "{x}" en esta conversación',
            yesAlways: 'Sí, y permitir siempre "{x}"',
            yesAllowConv: 'Sí, permitir "{x}" en esta conversación',
            yesAlwaysPlain: 'Sí, permitir siempre {x}',
            yesRuleConv: 'Sí, guardar regla para "{x}" en esta conversación',
            yesRuleGlobal: 'Sí, guardar regla para "{x}" globalmente',
            allowQ: '¿Permitir {x}?', saveRuleQ: '¿Guardar regla para permitir siempre {x}?',
            visitLegalPre: 'Visita ', visitLegalPost: ' para solicitar cambios de contenido por motivos legales.'
        },
        'tr': {
            seeAll: 'Tümünü gör', showAll: 'Tümünü göster', showMore: 'Daha fazla göster', showSub: 'Gönderilenleri göster',
            convs: 'sohbet', pinned: 'sabitlendi', filesChanged: 'dosya değişti', files: 'dosya', changes: 'değişiklik',
            secAgo: 'sn önce', minAgo: 'dk önce', hrAgo: 'sa önce', dayAgo: 'gün önce', wkAgo: 'hf önce',
            left: 'kaldı', used: 'kullanıldı', resetsIn: 'Sıfırlanma: ', expiresIn: 'Süre sonu: ',
            aiCredits: 'Kullanılabilir yapay zeka kredisi: ', yourPlan: 'Planınız: ', hLimit: '{n} saatlik sınır',
            startPro: 'Ücretli Pro başlat: ',
            weeklyUsed: 'Haftalık sınırınızın bir kısmını kullandınız; tamamen yenilenme süresi: ',
            fiveHUsed: '5 saatlik sınırınızın bir kısmını kullandınız; tamamen yenilenme süresi: ',
            chooseVoice: 'Ses seçin: ', geminiLive: 'Gemini Live destekli · ',
            defaultTag: 'Varsayılan', sendFeedbackAs: 'Geri bildirimi şu hesapla gönder: ',
            yesAlwaysConv: 'Evet ve bu sohbette "{x}" için her zaman izin ver',
            yesAlways: 'Evet ve "{x}" için her zaman izin ver',
            yesAllowConv: 'Evet, bu sohbette "{x}" için izin ver',
            yesAlwaysPlain: 'Evet, {x} için her zaman izin ver',
            yesRuleConv: 'Evet, bu sohbette "{x}" için kural kaydet',
            yesRuleGlobal: 'Evet, "{x}" için genel kural kaydet',
            allowQ: '{x} izin verilsin mi?', saveRuleQ: '{x} için her zaman izin verecek kural kaydedilsin mi?',
            visitLegalPre: 'Yasal nedenlerle içerik değişikliği istemek için ', visitLegalPost: ' sayfasını ziyaret edin.'
        },
        'hi': {
            seeAll: 'सभी देखें', showAll: 'सभी दिखाएं', showMore: 'और दिखाएं', showSub: 'सबमिट किए गए दिखाएं',
            convs: 'चैट', pinned: 'पिन किए गए', filesChanged: 'फ़ाइलें बदलीं', files: 'फ़ाइलें', changes: 'बदलाव',
            secAgo: 'सेकंड पहले', minAgo: 'मिनट पहले', hrAgo: 'घंटे पहले', dayAgo: 'दिन पहले', wkAgo: 'सप्ताह पहले',
            left: 'शेष', used: 'उपयोग किया गया', resetsIn: 'रीसेट: ', expiresIn: 'समाप्ति: ',
            aiCredits: 'उपलब्ध AI क्रेडिट: ', yourPlan: 'आपका प्लान: ', hLimit: '{n} घंटे की सीमा',
            startPro: 'सशुल्क Pro शुरू करें: ',
            weeklyUsed: 'आपने अपनी साप्ताहिक सीमा का कुछ हिस्सा उपयोग किया है, यह पूरी तरह रीफ़्रेश होगा: ',
            fiveHUsed: 'आपने अपनी 5-घंटे की सीमा का कुछ हिस्सा उपयोग किया है, यह पूरी तरह रीफ़्रेश होगा: ',
            chooseVoice: 'आवाज़ चुनें: ', geminiLive: 'Gemini Live द्वारा संचालित · ',
            defaultTag: 'डिफ़ॉल्ट', sendFeedbackAs: 'इस रूप में फ़ीडबैक भेजें: ',
            yesAlwaysConv: 'हाँ, और इस चैट में "{x}" को हमेशा अनुमति दें',
            yesAlways: 'हाँ, और "{x}" को हमेशा अनुमति दें',
            yesAllowConv: 'हाँ, इस चैट में "{x}" को अनुमति दें',
            yesAlwaysPlain: 'हाँ, {x} को हमेशा अनुमति दें',
            yesRuleConv: 'हाँ, इस चैट में "{x}" के लिए नियम सहेजें',
            yesRuleGlobal: 'हाँ, "{x}" के लिए वैश्विक नियम सहेजें',
            allowQ: 'क्या {x} की अनुमति दें?', saveRuleQ: 'क्या {x} को हमेशा अनुमति देने का नियम सहेजें?',
            visitLegalPre: 'कानूनी कारणों से सामग्री में बदलाव के अनुरोध के लिए ', visitLegalPost: ' पर जाएं।'
        }
    };

    function lookupPersian(norm) {
        if (!norm) return null;
        var dict = st.faDict;
        if (dict && Object.prototype.hasOwnProperty.call(dict, norm)) {
            return dict[norm];
        }
        var lang = (window.__agyBidiCfg && window.__agyBidiCfg.targetLang) || 'fa';
        var m;
        if (lang !== 'fa') {
            var l10n = DYNAMIC_L10N[lang];
            if (!l10n) return null;
            if ((m = norm.match(RE_SEE_ALL))) return l10n.seeAll + ' (' + m[1] + ')';
            if ((m = norm.match(RE_SHOW_ALL))) return l10n.showAll + ' (' + m[1] + ')';
            if ((m = norm.match(RE_SHOW_MORE))) return l10n.showMore + ' (' + m[1] + ')';
            if ((m = norm.match(RE_SHOW_SUBMITTED))) return l10n.showSub + ' (' + m[1] + ')';
            if ((m = norm.match(RE_CONVERSATIONS))) return m[1] + ' ' + l10n.convs;
            if ((m = norm.match(RE_PINNED))) return m[1] + ' ' + l10n.pinned;
            if ((m = norm.match(RE_FILES_CHANGED))) return m[1] + ' ' + l10n.filesChanged;
            if ((m = norm.match(RE_FILES))) return m[1] + ' ' + l10n.files;
            if ((m = norm.match(RE_CHANGES))) return m[1] + ' ' + l10n.changes;
            if ((m = norm.match(RE_SEC_AGO))) return m[1] + ' ' + l10n.secAgo;
            if ((m = norm.match(RE_MIN_AGO))) return m[1] + ' ' + l10n.minAgo;
            if ((m = norm.match(RE_HR_AGO))) return m[1] + ' ' + l10n.hrAgo;
            if ((m = norm.match(RE_DAY_AGO))) return m[1] + ' ' + l10n.dayAgo;
            if ((m = norm.match(RE_WK_AGO))) return m[1] + ' ' + l10n.wkAgo;
            if ((m = norm.match(RE_AI_CREDITS))) return l10n.aiCredits + m[1];
            if ((m = norm.match(RE_YOUR_PLAN))) return l10n.yourPlan + m[1];
            if ((m = norm.match(RE_PCT_LEFT))) return m[1] + '% ' + l10n.left;
            if ((m = norm.match(RE_PCT_REM))) return m[1] + '% ' + l10n.left;
            if ((m = norm.match(RE_PCT_USED))) return m[1] + '% ' + l10n.used;
            if ((m = norm.match(RE_RESETS_IN))) return l10n.resetsIn + m[1];
            if ((m = norm.match(RE_REFRESHES_IN))) return l10n.resetsIn + m[1];
            if ((m = norm.match(RE_EXPIRES_IN))) return l10n.expiresIn + m[1];
            if ((m = norm.match(RE_H_LIMIT))) return l10n.hLimit.replace('{n}', m[1]);
            if ((m = norm.match(RE_START_PRO))) return l10n.startPro + m[1];
            if ((m = norm.match(RE_WEEKLY_USED))) return l10n.weeklyUsed + m[1];
            if ((m = norm.match(RE_5H_USED))) return l10n.fiveHUsed + m[1];
            if ((m = norm.match(RE_CHOOSE_VOICE))) return l10n.chooseVoice + m[1];
            if ((m = norm.match(RE_GEMINI_LIVE))) return l10n.geminiLive + m[1];
            if ((m = norm.match(RE_TAG_DEFAULT))) {
                var locTag = (dict && dict[m[1]]) || m[1];
                return locTag + ' (' + l10n.defaultTag + ')';
            }
            if ((m = norm.match(RE_SEND_FEEDBACK_AS))) return l10n.sendFeedbackAs + '\u2066' + m[1] + '\u2069';
            if ((m = norm.match(RE_YES_AND_ALWAYS_CONV))) return l10n.yesAlwaysConv.replace('{x}', m[1]);
            if ((m = norm.match(RE_YES_AND_ALWAYS))) return l10n.yesAlways.replace('{x}', m[1]);
            if ((m = norm.match(RE_YES_ALLOW_CONV))) return l10n.yesAllowConv.replace('{x}', m[1]);
            if ((m = norm.match(RE_YES_ALWAYS))) return l10n.yesAlwaysPlain.replace('{x}', m[1]);
            if ((m = norm.match(RE_YES_RULE_CONV))) return l10n.yesRuleConv.replace('{x}', m[1]);
            if ((m = norm.match(RE_YES_RULE_GLOBAL))) return l10n.yesRuleGlobal.replace('{x}', m[1]);
            if ((m = norm.match(RE_ALLOW_Q))) return l10n.allowQ.replace('{x}', m[1]);
            if ((m = norm.match(RE_SAVE_RULE_Q))) return l10n.saveRuleQ.replace('{x}', m[1]);
            return null;
        }
        if ((m = norm.match(RE_SEE_ALL))) {
            return 'مشاهده همه (' + m[1] + ')';
        }
        if ((m = norm.match(RE_SHOW_ALL))) {
            return 'نمایش همه (' + m[1] + ')';
        }
        if ((m = norm.match(RE_SHOW_MORE))) {
            return 'نمایش بیشتر (' + m[1] + ')';
        }
        if ((m = norm.match(RE_SHOW_SUBMITTED))) {
            return 'نمایش ارسال‌شده‌ها (' + m[1] + ')';
        }
        if ((m = norm.match(RE_SIDEBAR_ITEM))) {
            return 'انتخاب مورد ' + m[1] + ' نوار کناری';
        }
        if ((m = norm.match(RE_CONVERSATIONS))) {
            return m[1] + ' گفت‌وگو';
        }
        if ((m = norm.match(RE_PINNED))) {
            return m[1] + ' سنجاق‌شده';
        }
        if ((m = norm.match(RE_FILES_CHANGED))) {
            return '\u2066' + m[1] + '\u2069 فایل تغییر کرده';
        }
        if ((m = norm.match(RE_FILES))) {
            return m[1] + ' فایل';
        }
        if ((m = norm.match(RE_CHANGES))) {
            return m[1] + ' تغییر';
        }
        if ((m = norm.match(RE_SEC_AGO))) {
            return m[1] + ' ثانیه پیش';
        }
        if ((m = norm.match(RE_MIN_AGO))) {
            return m[1] + ' دقیقه پیش';
        }
        if ((m = norm.match(RE_HR_AGO))) {
            return m[1] + ' ساعت پیش';
        }
        if ((m = norm.match(RE_DAY_AGO))) {
            return m[1] + ' روز پیش';
        }
        if ((m = norm.match(RE_WK_AGO))) {
            return m[1] + ' هفته پیش';
        }
        if ((m = norm.match(RE_AI_CREDITS))) {
            return 'اعتبار هوش مصنوعی در دسترس: ' + m[1];
        }
        if ((m = norm.match(RE_YOUR_PLAN))) {
            return 'طرح شما: ' + m[1].replace(/\bTrial\b/gi, 'آزمایشی');
        }
        if ((m = norm.match(RE_PCT_LEFT))) {
            return '\u2066' + m[1] + '%\u2069 باقی‌مانده';
        }
        if ((m = norm.match(RE_PCT_REM))) {
            return '\u2066' + m[1] + '%\u2069 باقی‌مانده';
        }
        if ((m = norm.match(RE_PCT_USED))) {
            return '\u2066' + m[1] + '%\u2069 مصرف‌شده';
        }
        if ((m = norm.match(RE_RESETS_IN))) {
            return 'بازنشانی در ' + translateDurationFa(m[1]);
        }
        if ((m = norm.match(RE_REFRESHES_IN))) {
            return 'بازنشانی در ' + translateDurationFa(m[1]);
        }
        if ((m = norm.match(RE_EXPIRES_IN))) {
            return 'انقضا در ' + translateDurationFa(m[1]);
        }
        if ((m = norm.match(RE_H_LIMIT))) {
            return 'سقف ' + m[1] + ' ساعته';
        }
        if ((m = norm.match(RE_START_PRO))) {
            return 'شروع اشتراک پولی Pro برای ' + m[1];
        }
        if ((m = norm.match(RE_WEEKLY_USED))) {
            return 'بخشی از سهمیه هفتگی شما مصرف شده است و در ' + translateDurationFa(m[1]) + ' به‌طور کامل بازنشانی می‌شود.';
        }
        if ((m = norm.match(RE_5H_USED))) {
            return 'بخشی از سهمیه ۵ ساعته شما مصرف شده است و در ' + translateDurationFa(m[1]) + ' به‌طور کامل بازنشانی می‌شود.';
        }
        if ((m = norm.match(RE_CHOOSE_VOICE))) {
            return 'انتخاب صدای ' + m[1];
        }
        if ((m = norm.match(RE_GEMINI_LIVE))) {
            return 'با قدرت Gemini Live · ' + m[1];
        }
        if ((m = norm.match(RE_SANDBOX_NEEDS))) {
            var p1 = SANDBOX_PRESET_MAP[m[1].toLowerCase()] || m[1];
            if (m[2]) {
                var p2 = SANDBOX_PRESET_MAP[m[2].toLowerCase()] || m[2];
                return 'حالت‌های ' + p1 + ' و ' + p2 + ' نیازمند سندباکس ترمینال هستند که در این میزبان در دسترس نیست.';
            }
            return 'حالت ' + p1 + ' نیازمند سندباکس ترمینال است که در این میزبان در دسترس نیست.';
        }
        if ((m = norm.match(RE_CREDITS_TOGGLE))) {
            return 'در صورت فعال بودن، پس از پایان سهمیه مدل از اعتبار هوش مصنوعی برای پاسخگویی استفاده می‌شود. همیشه ابتدا سهمیه مدل مصرف می‌شود.';
        }
        if ((m = norm.match(RE_TAG_DEFAULT))) {
            var defTag = MODEL_TAG_MAP[m[1].toLowerCase()] || m[1];
            return defTag + ' (پیش‌فرض)';
        }
        if ((m = norm.match(RE_KNOWN_MODEL))) {
            var mName = MODEL_NAME_MAP[m[1].toLowerCase()] || m[1];
            if (m[2]) {
                var mTag = MODEL_TAG_MAP[m[2].toLowerCase()] || m[2];
                return mName + ' (' + mTag + ')';
            }
            return mName;
        }
        if ((m = norm.match(RE_GEMINI_MODEL))) {
            var gWord = GEMINI_WORD_MAP[m[2].toLowerCase()] || m[2];
            var gName = m[1] ? ('جمینای ' + m[1] + ' ' + gWord) : ('جمینای ' + gWord);
            if (m[3]) {
                var gTag = MODEL_TAG_MAP[m[3].toLowerCase()] || m[3];
                return gName + ' (' + gTag + ')';
            }
            return gName;
        }
        if ((m = norm.match(RE_CLAUDE_MODEL))) {
            var claudeFam = CLAUDE_FAM_MAP[m[1].toLowerCase()] || m[1];
            var claudeName = 'کلود ' + claudeFam + ' ' + m[2];
            if (m[3]) {
                var cTag = MODEL_TAG_MAP[m[3].toLowerCase()] || m[3];
                return claudeName + ' (' + cTag + ')';
            }
            return claudeName;
        }
        if ((m = norm.match(RE_YES_AND_ALWAYS_CONV))) {
            return 'بله، و در این گفت‌وگو همیشه به «' + m[1] + '» اجازه بده';
        }
        if ((m = norm.match(RE_YES_AND_ALWAYS))) {
            return 'بله، و همیشه به «' + m[1] + '» اجازه بده';
        }
        if ((m = norm.match(RE_YES_ALLOW_CONV))) {
            return 'بله، در این گفت‌وگو به «' + m[1] + '» اجازه بده';
        }
        if ((m = norm.match(RE_YES_ALWAYS))) {
            return 'بله، همیشه به «' + m[1] + '» اجازه بده';
        }
        if ((m = norm.match(RE_YES_RULE_CONV))) {
            return 'بله، ذخیره قانون برای «' + m[1] + '» در این گفت‌وگو';
        }
        if ((m = norm.match(RE_YES_RULE_GLOBAL))) {
            return 'بله، ذخیره قانون سراسری برای «' + m[1] + '»';
        }
        if ((m = norm.match(RE_ALLOW_Q))) {
            return 'اجازه به ' + m[1] + '؟';
        }
        if ((m = norm.match(RE_SAVE_RULE_Q))) {
            return 'ذخیره قانون برای اجازه همیشگی به ' + m[1] + '؟';
        }
        if ((m = norm.match(RE_SEND_FEEDBACK_AS))) {
            return 'ارسال بازخورد به‌عنوان \u2066' + m[1] + '\u2069';
        }
        return null;
    }

    function buildStyleCss(cfg) {
        if (!cfg.enableBidi && !cfg.enablePersianUi) return '';
        var css = [];
        css.push(
            '@font-face {' +
            ' font-family: "AgyVazirmatn";' +
            ' src: url(' + /*__VAZIRMATN_URL__*/"" + ') format("woff2 supports variations"), url(' + /*__VAZIRMATN_URL__*/"" + ') format("woff2");' +
            ' font-weight: 100 900;' +
            ' font-style: normal;' +
            ' font-display: block;' +
            ' unicode-range: U+0600-06FF, U+0750-077F, U+08A0-08FF, U+FB50-FDFF, U+FE70-FEFF;' +
            '}'
        );
        css.push(
            'body, .font-sans, p, li, h1, h2, h3, h4, h5, h6, blockquote, textarea, [contenteditable="true"] {' +
            ' font-family: "AgyVazirmatn", var(--font-sans, "Google Sans Flex", "Inter", system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif);' +
            '}'
        );
        if (cfg.enableBidi) {
            css.push(
                'p, li, h1, h2, h3, h4, h5, h6, blockquote, textarea, [contenteditable="true"], [data-agy-bidi="1"]:not(pre):not(code):not(kbd):not(samp) {' +
                ' unicode-bidi: plaintext;' +
                '}'
            );
            css.push(
                'pre, code, kbd, samp, .monaco-editor, .xterm, ' +
                '[class*="diff-"], [class*="-diff"], [class*="diffEditor"], [class*="DiffEditor"], [class*="bg-diffEditor"], ' +
                '[class*="terminal-"], [class*="-terminal"], .terminal, [data-testid*="terminal"]:not([data-testid*="shortcut"]):not([data-testid*="keybind"]):not([role="dialog"] [data-testid*="terminal"]), [data-testid*="diff"] {' +
                ' direction: ltr !important;' +
                ' text-align: left !important;' +
                ' unicode-bidi: isolate !important;' +
                '}'
            );
        }
        if (cfg.enableRtlUi) {
            css.push(
                '[data-agy-fa-rtl="1"] {' +
                ' direction: rtl;' +
                ' text-align: start;' +
                '}'
            );
            css.push(
                'kbd, [data-agy-kbd="1"], [class*="shortcut-badge"], [class*="keybind"], [class*="accelerator"] {' +
                ' direction: ltr !important;' +
                ' text-align: left !important;' +
                ' unicode-bidi: isolate !important;' +
                '}'
            );
        }
        return css.join('\n');
    }

    function syncStyle(cfg) {
        var existing = document.getElementById(STYLE_ID);
        var css = buildStyleCss(cfg);
        if (!css) {
            if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
            return;
        }
        if (!existing) {
            existing = document.createElement('style');
            existing.id = STYLE_ID;
            (document.head || document.documentElement).appendChild(existing);
        }
        if (existing.textContent !== css) {
            existing.textContent = css;
        }
    }

    function applyBidiEl(cfg, el) {
        if (!el || el.nodeType !== 1) return;
        if (el.getAttribute('data-agy-bidi') === '1' && el.getAttribute('dir') === 'auto') return;
        if (el.closest && el.closest(CODE_LOCK_SEL)) return;
        if (!st.origDir.has(el)) {
            st.origDir.set(el, el.hasAttribute('dir') ? el.getAttribute('dir') : null);
        }
        if (el.getAttribute('dir') !== 'auto') {
            el.setAttribute('dir', 'auto');
        }
        if (el.getAttribute('data-agy-bidi') !== '1') {
            el.setAttribute('data-agy-bidi', '1');
        }
    }

    function applyBidi(cfg, root) {
        if (!root || root.nodeType !== 1) return;
        if (cfg.enableBidi) {
            if (root.matches && root.matches(BIDI_TARGET_SEL)) {
                applyBidiEl(cfg, root);
            }
            var nodes = root.querySelectorAll ? root.querySelectorAll(BIDI_TARGET_SEL) : [];
            for (var i = 0; i < nodes.length; i++) {
                applyBidiEl(cfg, nodes[i]);
            }
        } else {
            var marked = root.querySelectorAll ? root.querySelectorAll('[data-agy-bidi="1"]') : [];
            for (var j = 0; j < marked.length; j++) {
                var m = marked[j];
                if (st.origDir.has(m)) {
                    var orig = st.origDir.get(m);
                    if (orig === null) m.removeAttribute('dir');
                    else m.setAttribute('dir', orig);
                    st.origDir.delete(m);
                } else if (m.getAttribute('dir') === 'auto') {
                    m.removeAttribute('dir');
                }
                m.removeAttribute('data-agy-bidi');
            }
        }
    }

    function isFastSkipProseNode(node) {
        if (!node) return true;
        var el = (node.nodeType === 3) ? node.parentElement : (node.nodeType === 1 ? node : null);
        if (!el || !el.closest) return false;
        if (el.closest(HARD_SKIP_SEL)) return true;
        if (el.closest(CHAT_PROSE_SEL)) {
            return !el.closest(CHROME_CONTAINER_SEL);
        }
        return false;
    }

    function isExcludedChrome(el) {
        if (!el || el.nodeType !== 1) return true;
        if (el.closest && el.closest(HARD_SKIP_SEL)) return true;
        if (el.closest && el.closest(CHAT_PROSE_SEL)) {
            return !(el.closest(CHROME_CONTAINER_SEL));
        }
        return false;
    }

    function markChromeDir(el, dirVal, markerAttr) {
        if (!el || el.nodeType !== 1) return;
        if (!st.origChromeDir.has(el)) {
            st.origChromeDir.set(el, el.hasAttribute('dir') ? el.getAttribute('dir') : null);
        }
        if (el.getAttribute('dir') !== dirVal) {
            el.setAttribute('dir', dirVal);
        }
        if (el.getAttribute(markerAttr) !== '1') {
            el.setAttribute(markerAttr, '1');
        }
    }

    function restoreChromeDirs(root) {
        if (!root || !root.querySelectorAll) return;
        var marked = root.querySelectorAll('[data-agy-fa-rtl="1"], [data-agy-kbd="1"]');
        for (var i = 0; i < marked.length; i++) {
            var el = marked[i];
            if (st.origChromeDir.has(el)) {
                var orig = st.origChromeDir.get(el);
                if (orig === null) el.removeAttribute('dir');
                else el.setAttribute('dir', orig);
                st.origChromeDir.delete(el);
            } else {
                el.removeAttribute('dir');
            }
            el.removeAttribute('data-agy-fa-rtl');
            el.removeAttribute('data-agy-kbd');
        }
    }

    function applyPanelRtl(root) {
        if (!root || root.nodeType !== 1) return;
        if (root.matches && root.matches(PANEL_RTL_SEL) && !(root.closest && root.closest(HARD_SKIP_SEL))) {
            markChromeDir(root, 'rtl', 'data-agy-fa-rtl');
        }
        var panels = root.querySelectorAll ? root.querySelectorAll(PANEL_RTL_SEL) : [];
        for (var i = 0; i < panels.length; i++) {
            var p = panels[i];
            if (p.closest && p.closest(HARD_SKIP_SEL)) continue;
            markChromeDir(p, 'rtl', 'data-agy-fa-rtl');
        }
    }

    function lockLtrValues(root) {
        if (!root || root.nodeType !== 1) return;
        var checkEl = function(el) {
            if (!el || el.nodeType !== 1 || el.getAttribute('data-agy-kbd') === '1') return;
            var tag = el.tagName;
            var childCount = el.childElementCount;
            if (childCount > 8) return;
            var rawTxt = el.textContent;
            if (!rawTxt || rawTxt.length > 48) return;
            if (isFastSkipProseNode(el)) return;
            if (tag === 'KBD' || (el.className && typeof el.className === 'string' && /shortcut|keybind|accelerator/i.test(el.className))) {
                if (childCount === 0 || tag === 'KBD') {
                    markChromeDir(el, 'ltr', 'data-agy-kbd');
                }
                return;
            }
            if (childCount === 0) {
                var t = rawTxt.trim();
                if (t && t.length <= 36 && LTR_VALUE_RE.test(t)) {
                    markChromeDir(el, 'ltr', 'data-agy-kbd');
                }
            } else {
                var kt = rawTxt.replace(/\s+/g, ' ').trim();
                if (kt && kt.length <= 36 && KBD_BADGE_RE.test(kt)) {
                    markChromeDir(el, 'ltr', 'data-agy-kbd');
                }
            }
        };
        checkEl(root);
        if (root.childElementCount === 0) return;
        var candidates = root.querySelectorAll ? root.querySelectorAll('kbd, [class*="shortcut"], [class*="keybind"], [class*="accelerator"], span, code') : [];
        for (var i = 0; i < candidates.length; i++) {
            checkEl(candidates[i]);
        }
    }

    function lookupInlineSplit(raw, parent, lang) {
        var full = (parent && parent.textContent) ? parent.textContent.replace(/\s+/g, ' ').trim() : '';
        var grandParent = parent && parent.parentElement;
        var grandFull = (grandParent && grandParent.textContent) ? grandParent.textContent.replace(/\s+/g, ' ').trim() : '';
        var scopeAll = (grandFull && grandFull.length <= 200) ? grandFull : full;
        if (/ask for content changes for legal reasons/i.test(scopeAll) || /Visit\s+Legal Help/i.test(scopeAll)) {
            if (/^\s*Visit\s*$/i.test(raw)) {
                if (lang === 'fa') return 'برای درخواست تغییر محتوا به دلایل حقوقی به ';
                var lPre = DYNAMIC_L10N[lang] && DYNAMIC_L10N[lang].visitLegalPre;
                if (lPre) return lPre;
            }
            if (/^\s*to ask for content changes for legal reasons\.?\s*$/i.test(raw)) {
                if (lang === 'fa') return ' مراجعه کنید.';
                var lPost = DYNAMIC_L10N[lang] && DYNAMIC_L10N[lang].visitLegalPost;
                if (lPost) return lPost;
            }
        }
        if (lang === 'fa') return lookupInlineSplitFa(raw, parent);
        var l10n = DYNAMIC_L10N[lang];
        if (!l10n) return null;
        if (/^Your plan:\s*$/i.test(raw)) return l10n.yourPlan;
        if (/^\s*left\s*$/i.test(raw) && /\d+(?:\.\d+)?%\s*left\b/i.test(scopeAll)) return ' ' + l10n.left;
        if (/^\s*%\s*left\s*$/i.test(raw) && /\d+(?:\.\d+)?\s*%\s*left\b/i.test(scopeAll)) return '% ' + l10n.left;
        if (/^Resets?\s+in\s*:?\s*$/i.test(raw)) return l10n.resetsIn;
        if (/^\s*files?\s+changed\s*$/i.test(raw) && /\d+\s+files?\s+changed\b/i.test(scopeAll)) return ' ' + l10n.filesChanged;
        return null;
    }

    function lookupInlineSplitFa(raw, parent) {
        var full = (parent && parent.textContent) ? parent.textContent.replace(/\s+/g, ' ').trim() : '';
        var grandParent = parent && parent.parentElement;
        var grandFull = (grandParent && grandParent.textContent) ? grandParent.textContent.replace(/\s+/g, ' ').trim() : '';
        var greatGrand = grandParent && grandParent.parentElement;
        var greatFull = (greatGrand && greatGrand.textContent) ? greatGrand.textContent.replace(/\s+/g, ' ').trim() : '';
        var scopeText = (grandFull && grandFull.length <= 140) ? grandFull : full;
        if (greatFull && greatFull.length <= 140 && /\d+(?:\.\d+)?%\s*left\b|^(?:Resets?|Refreshes?|بازنشانی)\s+(?:in|در)/i.test(greatFull)) {
            scopeText = greatFull;
        }
        if (raw === "Yes, and always allow '") {
            if (/'\s+in this conversation$/i.test(full)) {
                return 'بله، و در این گفت‌وگو همیشه به «';
            }
            return 'بله، و همیشه به «';
        }
        if (raw === "' in this conversation") {
            return '» اجازه بده';
        }
        if (raw === "'" && /^Yes,\s*(?:and\s+)?always allow\s+'/i.test(full)) {
            return '» اجازه بده';
        }
        if (raw === "Yes, save rule for '") {
            if (/'\s+in this conversation$/i.test(full)) {
                return 'بله، ذخیره قانون برای «';
            }
            return 'بله، ذخیره قانون سراسری برای «';
        }
        if (raw === "' globally" && /^Yes,\s*save rule for\s+'/i.test(full)) {
            return '»';
        }
        if (raw === "Yes, allow downloads from ") {
            return 'بله، اجازه دانلود از ';
        }
        if (raw === "Yes, always allow downloads from ") {
            return 'بله، اجازه همیشگی دانلود از ';
        }
        if (raw === "Yes, allow ") {
            return 'بله، اجازه به ';
        }
        if (raw === "Yes, always allow ") {
            return 'بله، اجازه همیشگی به ';
        }
        if (raw === " in this conversation" && /^Yes,/i.test(full)) {
            return ' در این گفت‌وگو';
        }
        if (/^Your plan:\s*$/i.test(raw)) {
            return 'طرح شما: ';
        }
        if (/^\s*left\s*$/i.test(raw) && /\d+(?:\.\d+)?%\s*left\b/i.test(scopeText)) {
            return ' باقی‌مانده';
        }
        if (/^\s*%\s*left\s*$/i.test(raw) && /\d+(?:\.\d+)?\s*%\s*left\b/i.test(scopeText)) {
            return '% باقی‌مانده';
        }
        if (/^Resets?\s+in\s*:?\s*$/i.test(raw)) {
            return 'بازنشانی در ';
        }
        if (/^\s*\d+\s*[dhms](?:\s+\d+\s*[dhms])*\s*$/i.test(raw) && /^(?:Resets?|Refreshes?|بازنشانی)\s+(?:in|در)/i.test(scopeText)) {
            return translateDurationFa(raw);
        }
        if (/^\s*left\s*$/i.test(full) && parent && parent.previousElementSibling && /\d+(?:\.\d+)?%/.test(parent.previousElementSibling.textContent || '')) {
            return ' باقی‌مانده';
        }
        if (/^\s*files?\s+changed\s*$/i.test(raw) && /\d+\s+files?\s+changed\b/i.test(scopeText)) {
            return ' فایل تغییر کرده';
        }
        return null;
    }

    function translateSingleTextNode(node, translate) {
        if (!node || node.nodeType !== 3) return;
        if (!translate) {
            var rawOff = node.nodeValue;
            if (!rawOff || ASCII_ONLY_RE.test(rawOff)) {
                if (!st.origText.has(node)) return;
            }
            var saved = st.origText.get(node);
            if (saved) {
                if (node.nodeValue === saved.translated) {
                    node.nodeValue = saved.orig;
                }
                st.origText.delete(node);
            }
            return;
        }
        var parent = node.parentElement;
        if (!parent) return;
        var tag = parent.tagName;
        if (tag === 'TEXTAREA' || tag === 'INPUT' || tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT' || isExcludedChrome(parent)) return;
        if (parent.closest && parent.closest('[contenteditable="true"]')) return;
        var raw = node.nodeValue;
        if (!raw) return;
        var curLang = (window.__agyBidiCfg && window.__agyBidiCfg.targetLang) || 'fa';
        var splitFa = lookupInlineSplit(raw, parent, curLang);
        if (splitFa) {
            st.hasTranslated = true;
            var sRec = st.origText.get(node);
            if (!sRec || raw !== sRec.translated) {
                st.origText.set(node, { orig: raw, translated: splitFa });
            }
            if (node.nodeValue !== splitFa) {
                node.nodeValue = splitFa;
            }
            if (window.__agyBidiCfg && window.__agyBidiCfg.enableRtlUi) {
                var sRtlHost = parent.closest('h1, h2, h3, h4, h5, h6, p, label, button, a, summary, [role="menuitem"], [role="option"], [role="tab"], [class*="settings-row"]') || parent;
                if (!sRtlHost.closest('[data-agy-kbd="1"]')) {
                    markChromeDir(sRtlHost, 'rtl', 'data-agy-fa-rtl');
                }
            }
            return;
        }
        var norm = raw.replace(/\s+/g, ' ').trim();
        if (!norm) return;
        if (LTR_VALUE_RE.test(norm)) {
            markChromeDir(parent, 'ltr', 'data-agy-kbd');
            return;
        }
        var fa = lookupPersian(norm);
        if (!fa) return;
        st.hasTranslated = true;
        var lead = raw.match(/^\s*/)[0];
        var trail = raw.match(/\s*$/)[0];
        var nextVal = lead + fa + trail;
        var rec = st.origText.get(node);
        if (!rec || raw !== rec.translated) {
            st.origText.set(node, { orig: raw, translated: nextVal });
        }
        if (node.nodeValue !== nextVal) {
            node.nodeValue = nextVal;
        }
        if (window.__agyBidiCfg && window.__agyBidiCfg.enableRtlUi) {
            var rtlHost = parent.closest('h1, h2, h3, h4, h5, h6, p, label, button, a, summary, [role="menuitem"], [role="option"], [role="tab"], [class*="settings-row"]') || parent;
            if (!rtlHost.closest('[data-agy-kbd="1"]')) {
                markChromeDir(rtlHost, 'rtl', 'data-agy-fa-rtl');
            }
        }
    }

    function translateTextNodes(root, translate) {
        if (!root) return;
        var walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
        var node;
        while ((node = walker.nextNode())) {
            translateSingleTextNode(node, translate);
        }
    }

    function translateElementAttributes(el, translate) {
        if (!el || el.nodeType !== 1) return;
        var attrs = ['placeholder', 'aria-label', 'title'];
        if (translate) {
            if (isExcludedChrome(el)) return;
            for (var a = 0; a < attrs.length; a++) {
                var attr = attrs[a];
                var val = el.getAttribute(attr);
                if (!val) continue;
                var norm = val.replace(/\s+/g, ' ').trim();
                var fa = lookupPersian(norm);
                if (!fa) continue;
                var map = st.origAttr.get(el) || {};
                var prev = map[attr];
                if (!prev || val !== prev.translated) {
                    map[attr] = { orig: val, translated: fa };
                    st.origAttr.set(el, map);
                }
                if (val !== fa) {
                    el.setAttribute(attr, fa);
                }
                if (window.__agyBidiCfg && window.__agyBidiCfg.enableRtlUi && attr === 'placeholder' && el.tagName !== 'TEXTAREA' && !(el.closest && el.closest('[contenteditable="true"]'))) {
                    markChromeDir(el, 'rtl', 'data-agy-fa-rtl');
                }
            }
        } else {
            var savedMap = st.origAttr.get(el);
            if (savedMap) {
                for (var k = 0; k < attrs.length; k++) {
                    var key = attrs[k];
                    if (savedMap[key] && el.getAttribute(key) === savedMap[key].translated) {
                        el.setAttribute(key, savedMap[key].orig);
                    }
                }
                st.origAttr.delete(el);
            }
        }
    }

    function translateAttributes(root, translate) {
        if (!root || !root.querySelectorAll) return;
        translateElementAttributes(root, translate);
        var els = root.querySelectorAll('[placeholder], [aria-label], [title]');
        for (var i = 0; i < els.length; i++) {
            translateElementAttributes(els[i], translate);
        }
    }

    function applyAll() {
        var cfg = window.__agyBidiCfg || { enableBidi: true, enablePersianUi: false };
        if (cfg.enablePersianUi && !st.faDict) {
            ensureFaDictLoaded();
        }
        if (st.applying) return;
        st.applying = true;
        try {
            syncStyle(cfg);
            if (document.body) {
                applyBidi(cfg, document.body);
                if (cfg.enablePersianUi) {
                    st.hasTranslated = true;
                    if (cfg.enableRtlUi) {
                        applyPanelRtl(document.body);
                    } else {
                        restoreChromeDirs(document.body);
                    }
                    translateTextNodes(document.body, true);
                    translateAttributes(document.body, true);
                    if (cfg.enableRtlUi) {
                        lockLtrValues(document.body);
                    }
                } else if (st.hasTranslated) {
                    translateTextNodes(document.body, false);
                    translateAttributes(document.body, false);
                    restoreChromeDirs(document.body);
                    st.hasTranslated = false;
                }
            }
        } catch (e) {} finally {
            if (st.observer && typeof st.observer.takeRecords === 'function') {
                try { st.observer.takeRecords(); } catch (e) {}
            }
            st.applying = false;
        }
    }

    function handleMutations(mutations) {
        if (st.applying) return;
        var cfg = window.__agyBidiCfg || { enableBidi: true, enablePersianUi: false };
        if (!cfg.enableBidi && !cfg.enablePersianUi) return;
        if (cfg.enablePersianUi && !st.faDict) {
            ensureFaDictLoaded();
        }
        st.applying = true;
        try {
            if (!document.getElementById(STYLE_ID)) {
                syncStyle(cfg);
            }
            var addedEls = new Set();
            var textNodes = cfg.enablePersianUi ? new Set() : null;
            var attrEls = cfg.enablePersianUi ? new Set() : null;

            for (var i = 0; i < mutations.length; i++) {
                var m = mutations[i];
                if (m.type === 'characterData') {
                    if (textNodes && m.target && !isFastSkipProseNode(m.target)) {
                        textNodes.add(m.target);
                    }
                } else if (m.type === 'attributes') {
                    if (attrEls && m.target && m.target.nodeType === 1 && !isFastSkipProseNode(m.target)) {
                        attrEls.add(m.target);
                    }
                } else if (m.type === 'childList' && m.addedNodes) {
                    for (var j = 0; j < m.addedNodes.length; j++) {
                        var node = m.addedNodes[j];
                        if (node.nodeType === 3) {
                            if (textNodes && !isFastSkipProseNode(node)) {
                                textNodes.add(node);
                            }
                        } else if (node.nodeType === 1) {
                            addedEls.add(node);
                        }
                    }
                }
            }

            if (textNodes) {
                textNodes.forEach(function(tn) {
                    if (tn.isConnected !== false) {
                        translateSingleTextNode(tn, true);
                    }
                });
            }
            if (attrEls) {
                attrEls.forEach(function(ae) {
                    if (ae.isConnected !== false) {
                        translateElementAttributes(ae, true);
                    }
                });
            }

            // Deduplicate added subtrees per batch (skip elements whose ancestor is also in this batch)
            var dedupedRoots = [];
            addedEls.forEach(function(el) {
                if (el.isConnected === false) return;
                var p = el.parentElement;
                while (p) {
                    if (addedEls.has(p)) return;
                    p = p.parentElement;
                }
                dedupedRoots.push(el);
            });

            for (var k = 0; k < dedupedRoots.length; k++) {
                var rootNode = dedupedRoots[k];
                if (isFastSkipProseNode(rootNode)) {
                    if (cfg.enableBidi) {
                        applyBidi(cfg, rootNode);
                    }
                } else {
                    if (cfg.enableBidi) {
                        applyBidi(cfg, rootNode);
                    }
                    if (cfg.enablePersianUi) {
                        if (cfg.enableRtlUi) applyPanelRtl(rootNode);
                        translateTextNodes(rootNode, true);
                        translateAttributes(rootNode, true);
                        if (cfg.enableRtlUi) lockLtrValues(rootNode);
                    }
                }
            }
        } catch (e) {} finally {
            if (st.observer && typeof st.observer.takeRecords === 'function') {
                try { st.observer.takeRecords(); } catch (e) {}
            }
            st.applying = false;
        }
    }

    var pendingMutations = [];
    var flushTimer = 0;
    function flushPendingMutations() {
        flushTimer = 0;
        if (!pendingMutations.length) return;
        var batch = pendingMutations;
        pendingMutations = [];
        handleMutations(batch);
    }
    function queueMutations(mutations) {
        if (!mutations || !mutations.length) return;
        var cfg = window.__agyBidiCfg || { enableBidi: false, enablePersianUi: false };
        if (!cfg.enableBidi && !cfg.enablePersianUi) return;

        var syncChromeMutations = [];
        for (var i = 0; i < mutations.length; i++) {
            var m = mutations[i];
            if (m.type === 'childList' && m.addedNodes && m.addedNodes.length > 0) {
                var isChromeInsert = false;
                var hasNonAscii = false;
                for (var j = 0; j < m.addedNodes.length; j++) {
                    var n = m.addedNodes[j];
                    if (n.nodeType === 1) {
                        if (!isFastSkipProseNode(n)) {
                            isChromeInsert = true;
                            break;
                        }
                        hasNonAscii = true;
                    } else if (n.nodeType === 3 && n.nodeValue && !ASCII_ONLY_RE.test(n.nodeValue)) {
                        hasNonAscii = true;
                    }
                }
                if (isChromeInsert) {
                    // Translate newly mounted UI chrome & submenus synchronously in this
                    // MutationObserver microtask before Chromium paints frame 1 (zero pop-in).
                    syncChromeMutations.push(m);
                    continue;
                }
                if (!cfg.enablePersianUi && !hasNonAscii) continue;
            } else if (!cfg.enablePersianUi) {
                continue;
            }
            pendingMutations.push(m);
        }

        if (syncChromeMutations.length > 0) {
            handleMutations(syncChromeMutations);
        }

        if (!pendingMutations.length || flushTimer) return;
        // Throttle streaming prose / text updates (~110ms) to keep AI streaming CPU low
        flushTimer = setTimeout(function() {
            flushTimer = 0;
            if (!document.hidden && typeof window.requestAnimationFrame === 'function') {
                window.requestAnimationFrame(flushPendingMutations);
            } else {
                flushPendingMutations();
            }
        }, 110);
    }

    function ensureObserver() {
        if (st.observerInstalled) return;
        var observeRoot = document.documentElement || document.body;
        if (!observeRoot) return;
        st.observerInstalled = true;
        st.observer = new MutationObserver(queueMutations);
        st.observer.observe(observeRoot, {
            childList: true,
            subtree: true,
            characterData: true,
            attributes: true,
            attributeFilter: ['placeholder', 'aria-label', 'title']
        });
    }

    if ((enableBidi || enablePersianUi) && document.fonts && typeof document.fonts.load === 'function') {
        try { document.fonts.load('400 14px "AgyVazirmatn"').catch(function(){}); } catch (e) {}
    }
    window.__agyBidiRefresh = function() {
        applyAll();
        ensureObserver();
    };
    window.__agyApplyBidiConfig = function(nextBidi, nextPersianUi, nextRtlUi, nextLang, nextDictUrl) {
        var cfg = window.__agyBidiCfg || (window.__agyBidiCfg = { enableBidi: false, enablePersianUi: false, enableRtlUi: false, targetLang: 'en' });
        var resolvedLang = nextLang || (nextPersianUi ? 'fa' : 'en');
        var resolvedRtl = (typeof nextRtlUi === 'boolean') ? nextRtlUi : (resolvedLang === 'fa' || resolvedLang === 'ar' || resolvedLang === 'he');
        var langChanged = (cfg.targetLang !== resolvedLang) || (cfg.enablePersianUi !== !!nextPersianUi) || (cfg.enableRtlUi !== resolvedRtl);
        var changed = langChanged || (cfg.enableBidi !== !!nextBidi);
        if (typeof nextDictUrl === 'string') {
            st.dictUrl = nextDictUrl;
        }
        if (langChanged && st.hasTranslated && document.body) {
            // Restore original English strings before applying a different target language
            st.applying = true;
            try {
                translateTextNodes(document.body, false);
                translateAttributes(document.body, false);
                restoreChromeDirs(document.body);
                st.hasTranslated = false;
            } catch (e) {} finally {
                st.applying = false;
            }
        }
        cfg.enableBidi = !!nextBidi;
        cfg.enablePersianUi = !!nextPersianUi;
        cfg.enableRtlUi = resolvedRtl;
        cfg.targetLang = resolvedLang;
        if (changed) {
            applyAll();
        }
        ensureObserver();
    };
    window.__agyBidiInstalled = true;
    applyAll();
    ensureObserver();
})();
