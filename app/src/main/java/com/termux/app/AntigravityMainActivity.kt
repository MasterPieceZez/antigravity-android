package com.termux.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.IBinder
import android.os.Message
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.HttpAuthHandler
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.util.component1
import androidx.core.util.component2
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import org.json.JSONObject
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.termux.BuildConfig
import com.termux.R
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE
import com.termux.view.TerminalView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

class AntigravityMainActivity : AppCompatActivity(), ServiceConnection {

    companion object {
        private const val LOG_TAG = "AntigravityMain"
        private const val PREFS_NAME = "antigravity_prefs"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_CPU_WAKELOCK = "cpu_wakelock"
        private const val KEY_SETUP_DISMISSED = "setup_dismissed"
        private const val KEY_USE_FLOATING_PILL = "use_floating_pill"
        private const val KEY_WEBVIEW_TEXT_ZOOM = "webview_text_zoom"
        private const val KEY_PULL_TO_REFRESH = "pull_to_refresh_enabled"
        const val ACTION_SHORTCUT_TERMINAL = "com.agy.os.ACTION_SHORTCUT_TERMINAL"
        const val ACTION_SHORTCUT_REMOTE_HUB = "com.agy.os.ACTION_SHORTCUT_REMOTE_HUB"
        const val ACTION_SHORTCUT_CONTROLS = "com.agy.os.ACTION_SHORTCUT_CONTROLS"
        const val ACTION_SHORTCUT_RESTART_HUB = "com.agy.os.ACTION_SHORTCUT_RESTART_HUB"
        const val ACTION_SHORTCUT_TOGGLE_PROXY = "com.agy.os.ACTION_SHORTCUT_TOGGLE_PROXY"
        private const val STATE_TERMINAL_VISIBLE = "state_terminal_visible"
        private const val MAX_LOCAL_DOWNLOAD_BYTES = 250L * 1024L * 1024L
        private const val MAX_PASTED_IMAGE_BYTES = 15L * 1024L * 1024L
        private const val LAUNCH_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
        private const val INSTALL_STALL_WARN_MS = 25_000L
        private val IMAGE_EXTENSIONS = setOf(".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".heic", ".heif")
    }


    private lateinit var rootView: View
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var webView: WebView
    private var defaultWebViewUserAgent: String? = null
    private val sessionApprovedSslKeys = HashSet<String>()
    private var lastMainFrameHttpError = 0
    private lateinit var reconnectBanner: View
    private lateinit var txtReconnectBanner: TextView
    private lateinit var terminalContainer: View
    private lateinit var terminalView: TerminalView
    private lateinit var termExtraKeysRow: LinearLayout
    private lateinit var splashContainer: View
    private var splashController: SplashWebViewController? = null
    private lateinit var splashStatus: TextView
    private lateinit var splashActions: View
    private lateinit var lockOverlay: FrameLayout
    private lateinit var lockController: AntigravityLockController
    private lateinit var btnSplashRetry: View
    private lateinit var btnSplashTerminal: View
    private lateinit var btnSplashLogs: View
    private lateinit var setupContainer: View
    private lateinit var onboardingContainer: View
    private lateinit var floatingPill: LinearLayout
    private lateinit var pillControlsBtn: ImageButton
    private lateinit var pillCollapseBtn: TextView

    private lateinit var btnGrantStorage: TextView
    private lateinit var btnGrantBattery: TextView
    private lateinit var txtDetectedBackup: TextView
    private lateinit var btnOnboardingAutoInstall: TextView
    private lateinit var btnOnboardingImport: TextView
    private lateinit var btnOnboardingCancelInstall: TextView
    private lateinit var onboardingProgressBar: ProgressBar
    private lateinit var txtOnboardingProgress: TextView

    private val hubViewModel: AntigravityHubViewModel by viewModels()
    private var termuxService: TermuxService? = null
    private var isServiceBound = false
    private var pendingTerminalRestore = false
    private val accountManager by lazy { AntigravityAccountManager(cipher = AntigravityAccountManager.createDefaultCipher(applicationContext)) }
    @Volatile
    private var isHubRestartInFlight = false
    private var lastRegionPromptAt = 0L
    private var isRegionDialogShowing = false
    private val serviceStoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            Logger.logDebug(LOG_TAG, "Received service stop broadcast, finishing activity")
            finishAffinity()
        }
    }
    private val hubUrlUpdatedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val newUrl = intent?.getStringExtra("hub_url") ?: return
            if (AntigravityFileHelper.isTrustedHubUri(newUrl) && !isFinishing && !isDestroyed) {
                hubViewModel.setCurrentHubUrl(newUrl)
                if (webView.visibility == View.VISIBLE) {
                    webView.loadUrl(newUrl)
                }
            }
        }
    }
    private var installJob: Job? = null
    private var installStallJob: Job? = null
    private var backupBannerJob: Job? = null
    private var restorePickerJob: Job? = null
    @Volatile
    private var lastInstallProgressAt = 0L
    @Volatile
    private var installCancelledByUser = false
    private var lastBackPressedMs = 0L
    private lateinit var pillController: FloatingPillController
    private lateinit var terminalController: EmbeddedTerminalController
    private lateinit var controlSheetController: ControlCenterSheetController
    private lateinit var remoteHubController: RemoteHubController
    private var pendingShortcutAction: String? = null
    private var isActivityForeground = true
    private var isHeaderControlsMounted = false
    private var hasCheckedLaunchUpdates = false
    @Volatile
    private var currentTrustedHubUrl: String? = null
    @Volatile
    private var lastLoadedAccountEmail: String? = null
    private var lastPausedAtMs: Long = 0L

    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var fileUploadCallback: ValueCallback<Array<Uri>>? = null
    private var pendingRestoreSheetProgress: ProgressBar? = null
    private var pendingRestoreSheetStatus: TextView? = null
    private var pendingRestoreDialog: BottomSheetDialog? = null
    private var pendingSaveBackupMode: BackupMode? = null
    private var pendingSaveBackupProgress: ProgressBar? = null
    private var pendingSaveBackupStatus: TextView? = null
    private var lastDocStartBidiKey: String? = null
    private var persianBidiScriptHandler: ScriptHandler? = null
    private var networkMonitor: AntigravityNetworkMonitor? = null

    private val singlePhotoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val callback = fileUploadCallback
        fileUploadCallback = null
        callback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
    }

    private val multiPhotoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        val callback = fileUploadCallback
        fileUploadCallback = null
        callback?.onReceiveValue(if (uris.isNullOrEmpty()) null else uris.toTypedArray())
    }

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = fileUploadCallback
        fileUploadCallback = null
        if (callback == null) return@registerForActivityResult
        if (result.resultCode != RESULT_OK || result.data == null) {
            callback.onReceiveValue(null)
            return@registerForActivityResult
        }
        val data = result.data!!
        val uris = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { uris.add(it) }
            }
        } else {
            data.data?.let { uris.add(it) }
        }
        callback.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    private val backupFilePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val progress = pendingRestoreSheetProgress ?: onboardingProgressBar
        val status = pendingRestoreSheetStatus ?: txtOnboardingProgress
        val sheet = pendingRestoreDialog
        pendingRestoreSheetProgress = null
        pendingRestoreSheetStatus = null
        pendingRestoreDialog = null
        if (uri != null) confirmRestore { restoreFromContentUri(uri, progress, status, sheet) }
    }

    private val saveBackupAsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zstd")
    ) { uri ->
        val mode = pendingSaveBackupMode
        val progress = pendingSaveBackupProgress
        val status = pendingSaveBackupStatus
        pendingSaveBackupMode = null
        pendingSaveBackupProgress = null
        pendingSaveBackupStatus = null
        if (uri != null && mode != null && progress != null && status != null) {
            runSaveBackupAsToUri(uri, mode, progress, status)
        }
    }

    private val webMicPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val req = pendingWebPermissionRequest
        AntigravityProxyManager.setFailoverListener(null)
        pendingWebPermissionRequest = null
        if (req != null) {
            if (granted) {
                runCatching { req.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) }
            } else {
                runCatching { req.deny() }
                Toast.makeText(this, getString(R.string.agy_toast_mic_denied), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private var pendingProxyQrCallback: ((String) -> Unit)? = null
    private var pendingProxyCoreImportCallback: ((Result<String>) -> Unit)? = null

    private val qrScannerLauncher = registerForActivityResult(ScanContract()) { result ->
        val contents = result?.contents
        val proxyCb = pendingProxyQrCallback
        pendingProxyQrCallback = null
        if (!contents.isNullOrBlank()) {
            if (proxyCb != null) {
                proxyCb(contents)
            } else if (::remoteHubController.isInitialized) {
                remoteHubController.onQrScanned(contents)
            }
        }
    }

    private val proxyCorePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cb = pendingProxyCoreImportCallback
        pendingProxyCoreImportCallback = null
        if (uri != null && cb != null) {
            lifecycleScope.launch {
                val res = AntigravityProxyManager.importCoreFromUri(this@AntigravityMainActivity, uri)
                if (!isFinishing && !isDestroyed) {
                    cb(res)
                }
            }
        }
    }

    private var pendingUpdateApkFile: File? = null

    private val installPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val apk = pendingUpdateApkFile
        if (apk != null && apk.isFile &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls())
        ) {
            pendingUpdateApkFile = null
            runCatching { startActivity(InAppUpdater.buildInstallIntent(this, apk)) }
                .onFailure {
                    Toast.makeText(
                        this,
                        getString(R.string.agy_toast_unable_launch_installer, it.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AntigravityLocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AntigravityLocaleHelper.applySavedLocale(this)
        super.onCreate(savedInstanceState)
        AntigravityEngine.initPaths(this)
        BugReportManager.installCrashHandler(applicationContext)
        AntigravityEngine.syncCustomHubOrigin(this)
        AntigravityProxyManager.setFailoverListener { switched ->
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(
                        this,
                        getString(R.string.agy_proxy_toast_failover, switched.name),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            AntigravityJsBridge.warmup(applicationContext)
            InAppUpdater.cleanupCachedUpdates(this@AntigravityMainActivity)
        }
        BackupRestoreEngine.recoverInterruptedRestoreIfNeeded(File(AntigravityEngine.FILES_DIR))
        window.decorView.setBackgroundColor(Color.parseColor("#0B0D10"))
        setContentView(R.layout.activity_antigravity_main)

        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        hubViewModel.setSetupDismissed(prefs.getBoolean(KEY_SETUP_DISMISSED, false))
        pendingTerminalRestore = savedInstanceState?.getBoolean(STATE_TERMINAL_VISIBLE, false) == true
        applyKeepScreenOn(prefs.getBoolean(KEY_KEEP_SCREEN_ON, false))
        applyRecentsPrivacy(AntigravityLockStore.isRecentsPrivacyEnabled(this))

        AntigravityNotifier.isActivityForeground = true
        AntigravityNotifier.createChannel(this)
        requestNotificationPermissionIfNeeded()

        bindViews()
        setupControllers()
        setupWebView()
        setupButtons()
        if (hubViewModel.currentState.bootstrapComplete) {
            restoreUiFromViewModelState()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBackNavigation()
            }
        })
        handleIncomingShareIntent(intent)
        val initialAction = intent?.action
        if (initialAction in setOf(
                ACTION_SHORTCUT_TERMINAL,
                ACTION_SHORTCUT_REMOTE_HUB,
                ACTION_SHORTCUT_CONTROLS,
                ACTION_SHORTCUT_RESTART_HUB
            )
        ) {
            pendingShortcutAction = initialAction
        }

        val serviceIntent = Intent(this, TermuxService::class.java)
        runCatching { ContextCompat.startForegroundService(this, serviceIntent) }
        bindService(serviceIntent, this, Context.BIND_AUTO_CREATE)

        if (prefs.getBoolean(KEY_CPU_WAKELOCK, false)) {
            applyCpuWakeLock(true)
        }

        val serviceStopFilter = IntentFilter("com.agy.os.ACTION_SERVICE_STOPPED")
        val hubUpdateFilter = IntentFilter("com.agy.os.ACTION_HUB_URL_UPDATED")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(serviceStoppedReceiver, serviceStopFilter, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(hubUrlUpdatedReceiver, hubUpdateFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(serviceStoppedReceiver, serviceStopFilter)
            registerReceiver(hubUrlUpdatedReceiver, hubUpdateFilter)
        }
    }

    private fun maybeCheckLaunchUpdatesAfterReady() {
        if (hasCheckedLaunchUpdates) return
        if (!hubViewModel.currentState.bootstrapComplete || (!AntigravityEngine.isAgyInstalled() && !AntigravityEngine.isCustomHubMode(this))) return
        if (setupContainer.visibility == View.VISIBLE || onboardingContainer.visibility == View.VISIBLE) return
        hasCheckedLaunchUpdates = true
        if (BackupRestoreEngine.isAutoBackupBeforeReinstallEnabled(this)) {
            val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            val nowMs = System.currentTimeMillis()
            val lastBackupMs = BackupRestoreEngine.getLastBackupTimestampMs(this)
            val lastPromptMs = prefs.getLong("last_backup_reminder_ms", 0L)
            if (BackupRestoreEngine.isBackupReminderDue(nowMs, lastBackupMs, lastPromptMs)) {
                prefs.edit().putLong("last_backup_reminder_ms", nowMs).apply()
                Toast.makeText(this, getString(R.string.agy_toast_backup_reminder), Toast.LENGTH_LONG).show()
            }
        }
        checkForUpdatesAndAnnouncementsOnLaunch()
        if (!BugReportManager.maybeShowPendingCrashPrompt(this)) {
            BugReportManager.maybeShowOneTimePrompt(this)
        }
    }

    private fun checkForUpdatesAndAnnouncementsOnLaunch() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val currentVer = BuildConfig.VERSION_NAME
        val currentTag = "v$currentVer"
        val usePersian = AntigravityLocaleHelper.resolveEffectiveLanguage(this) == AntigravityLocaleHelper.LOCALE_FA

        lifecycleScope.launch {
            val now = System.currentTimeMillis()
            // 1. Public announcement check (throttled to 6 hours with ETag caching)
            val lastAnnCheck = prefs.getLong("last_announcement_check_ms", 0L)
            if (now - lastAnnCheck >= LAUNCH_CHECK_INTERVAL_MS) {
                val annRes = AntigravityEngine.checkPublicAnnouncement(this@AntigravityMainActivity)
                prefs.edit().putLong("last_announcement_check_ms", System.currentTimeMillis()).apply()
                val ann = annRes.getOrNull()
                if (ann != null && AntigravityEngine.isAnnouncementApplicable(ann, currentVer)) {
                    val dismissedAnnId = prefs.getString("dismissed_announcement_id", null)
                    if (ann.urgent || dismissedAnnId != ann.id) {
                        if (!isFinishing && !isDestroyed) {
                            val title = (if (usePersian && ann.titleFa.isNotBlank()) ann.titleFa else ann.title)
                                .ifBlank { getString(R.string.agy_dialog_announcement_title) }
                            val body = if (usePersian && ann.messageFa.isNotBlank()) ann.messageFa else ann.message
                            val builder = AntigravityDialogHelper.builder(this@AntigravityMainActivity)
                                .setTitle(title)
                                .setMessage(body)
                                .setNegativeButton(R.string.agy_btn_dismiss) { _, _ ->
                                    prefs.edit().putString("dismissed_announcement_id", ann.id).apply()
                                }
                            if (ann.url.isNotBlank()) {
                                builder.setPositiveButton(R.string.agy_btn_open_link) { _, _ ->
                                    prefs.edit().putString("dismissed_announcement_id", ann.id).apply()
                                    runCatching {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ann.url)))
                                    }
                                }
                            }
                            AntigravityDialogHelper.showThemed(builder, this@AntigravityMainActivity)
                            return@launch
                        }
                    }
                }
            }

            // 2. Automatic GitHub Releases update / hotfix check (throttled to 6 hours with ETag caching)
            val lastUpdateCheck = prefs.getLong("last_update_check_ms", 0L)
            if (System.currentTimeMillis() - lastUpdateCheck < LAUNCH_CHECK_INTERVAL_MS) return@launch

            val relRes = AntigravityEngine.checkLatestRelease(this@AntigravityMainActivity)
            prefs.edit().putLong("last_update_check_ms", System.currentTimeMillis()).apply()
            val info = relRes.getOrNull() ?: return@launch
            if (info.tagName.isBlank() || !AntigravityEngine.isNewerVersion(info.tagName, currentTag)) return@launch

            val isHotfix = info.releaseName.contains("hotfix", ignoreCase = true) ||
                info.releaseBody.contains("[HOTFIX]", ignoreCase = true) ||
                info.releaseBody.contains("hotfix", ignoreCase = true)
            val dismissedTag = prefs.getString("dismissed_update_tag", null)
            if (!isHotfix && dismissedTag == info.tagName) return@launch
            if (isFinishing || isDestroyed) return@launch

            AntigravityDialogHelper.showReleaseUpdateDialog(
                context = this@AntigravityMainActivity,
                info = info,
                isHotfix = isHotfix,
                currentTag = currentTag,
                onDownload = {
                    if (info.downloadApkUrl != null) {
                        startInAppUpdateFlow(info)
                    } else {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))) }
                    }
                },
                onLater = {
                    if (!isHotfix) {
                        prefs.edit().putString("dismissed_update_tag", info.tagName).apply()
                    }
                }
            )
        }
    }


    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
        dispatchShortcutAction(intent.action)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val type = intent.type ?: "*/*"

        val uris = mutableListOf<Uri>()
        if (action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            val list = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            if (list != null) uris.addAll(list)
        } else {
            @Suppress("DEPRECATION")
            val singleUri = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (singleUri != null) uris.add(singleUri)
        }

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        if (uris.isEmpty()) {
            if (type.startsWith("text/") || !sharedText.isNullOrEmpty()) {
                if (!sharedText.isNullOrEmpty()) {
                    val proxyInputs = AntigravityProxyManager.extractShareableProxyInputs(sharedText)
                    if (proxyInputs.isNotEmpty()) {
                        lifecycleScope.launch {
                            val res = withContext(Dispatchers.IO) {
                                AntigravityProxyManager.addProfilesFromBulkText(this@AntigravityMainActivity, sharedText)
                            }
                            if (res.isSuccess) {
                                val bulk = res.getOrThrow()
                                val msg = when {
                                    bulk.addedCount == 1 && bulk.skippedInfoCount == 0 && bulk.firstAdded != null ->
                                        getString(R.string.agy_proxy_toast_added, bulk.firstAdded.name)
                                    bulk.skippedInfoCount > 0 ->
                                        getString(R.string.agy_proxy_toast_bulk_added_info, bulk.addedCount, bulk.skippedInfoCount)
                                    else ->
                                        getString(R.string.agy_proxy_toast_bulk_added, bulk.addedCount)
                                }
                                Toast.makeText(this@AntigravityMainActivity, msg, Toast.LENGTH_LONG).show()
                                return@launch
                            }
                            copyToClipboard("Antigravity Share", sharedText)
                            Toast.makeText(this@AntigravityMainActivity, getString(R.string.agy_toast_shared_text_copied), Toast.LENGTH_LONG).show()
                        }
                        return
                    }
                    // Direct Share-to-Chat Composer action picker
                    if (webView.visibility == View.VISIBLE) {
                        val actions = arrayOf(
                            getString(R.string.agy_share_action_insert_chat),
                            getString(R.string.agy_share_action_copy),
                            getString(R.string.agy_share_action_save_inbox)
                        )
                        AntigravityDialogHelper.showChoiceDialog(
                            context = this,
                            title = getString(R.string.agy_share_dialog_title),
                            items = actions
                        ) { which ->
                            when (which) {
                                0 -> insertTextIntoChatComposer(sharedText)
                                1 -> {
                                    copyToClipboard("Antigravity Share", sharedText)
                                    Toast.makeText(this, getString(R.string.agy_toast_shared_text_copied), Toast.LENGTH_SHORT).show()
                                }
                                2 -> {
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        val dir = AntigravityFileHelper.getShareInboxDir()
                                        val f = AntigravityFileHelper.uniqueFile(dir, "shared_${System.currentTimeMillis()}.txt")
                                        runCatching { f.writeText(sharedText, Charsets.UTF_8) }
                                        withContext(Dispatchers.Main) {
                                            if (!isFinishing && !isDestroyed) {
                                                copyToClipboard("Antigravity File", f.absolutePath)
                                                Toast.makeText(
                                                    this@AntigravityMainActivity,
                                                    getString(R.string.agy_toast_shared_one_saved, f.absolutePath),
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        copyToClipboard("Antigravity Share", sharedText)
                        Toast.makeText(this, getString(R.string.agy_toast_shared_text_copied), Toast.LENGTH_LONG).show()
                    }
                }
            }
            return
        }

        lifecycleScope.launch {
            val savedPaths = withContext(Dispatchers.IO) {
                uris.mapNotNull { AntigravityFileHelper.saveSharedUriToInbox(this@AntigravityMainActivity, it) }
            }
            if (savedPaths.isNotEmpty()) {
                val joined = savedPaths.joinToString("\n")
                copyToClipboard("Antigravity File", joined)
                if (webView.visibility == View.VISIBLE && savedPaths.size == 1) {
                    val savedFile = File(savedPaths.first())
                    val ext = ".${savedFile.extension.lowercase(Locale.US)}"
                    if (ext in IMAGE_EXTENSIONS && savedFile.length() <= MAX_PASTED_IMAGE_BYTES) {
                        val b64 = withContext(Dispatchers.IO) {
                            runCatching { Base64.encodeToString(savedFile.readBytes(), Base64.NO_WRAP) }.getOrNull()
                        }
                        if (!b64.isNullOrEmpty()) {
                            val mime = AntigravityFileHelper.inferMimeType(savedFile.name) ?: "image/png"
                            webView.evaluateJavascript(
                                AntigravityJsBridge.buildPasteImageJs(savedFile.name, mime, b64),
                                null
                            )
                            Toast.makeText(this@AntigravityMainActivity, getString(R.string.agy_share_toast_inserted), Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                    }
                }
                val msg = if (savedPaths.size == 1) {
                    getString(R.string.agy_toast_shared_one_saved, savedPaths.first())
                } else {
                    getString(R.string.agy_toast_shared_multi_saved, savedPaths.size)
                }
                Toast.makeText(this@AntigravityMainActivity, msg, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this@AntigravityMainActivity, getString(R.string.agy_toast_shared_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun insertTextIntoChatComposer(text: String) {
        if (text.isBlank()) return
        if (::terminalController.isInitialized && terminalController.isVisible()) {
            hideTerminalView()
        }
        if (webView.visibility == View.VISIBLE) {
            webView.evaluateJavascript(AntigravityJsBridge.buildInsertTextToComposerJs(text)) { res ->
                if (res == "true") {
                    Toast.makeText(this, getString(R.string.agy_share_toast_inserted), Toast.LENGTH_SHORT).show()
                } else {
                    copyToClipboard("Antigravity Share", text)
                    Toast.makeText(this, getString(R.string.agy_toast_shared_text_copied), Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            copyToClipboard("Antigravity Share", text)
            Toast.makeText(this, getString(R.string.agy_toast_shared_text_copied), Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun applyRecentsPrivacy(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun applyCpuWakeLock(enabled: Boolean) {
        val action = if (enabled) TERMUX_SERVICE.ACTION_WAKE_LOCK else TERMUX_SERVICE.ACTION_WAKE_UNLOCK
        val intent = Intent(this, TermuxService::class.java).setAction(action)
        runCatching { ContextCompat.startForegroundService(this, intent) }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun showAgentDoneNotification(title: String, body: String, force: Boolean = false) {
        AntigravityNotifier.showAgentDoneNotification(this, title, body, force)
    }

    private fun isFloatingPillModeEnabled(): Boolean =
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getBoolean(KEY_USE_FLOATING_PILL, false)

    private fun injectAgentNotificationBridge() {
        val pillFlagJs = "window.__agyUseFloatingPill = ${isFloatingPillModeEnabled()};\n"
        webView.evaluateJavascript(pillFlagJs + AntigravityJsBridge.AGENT_BRIDGE_JS, null)
    }

    private fun registerDocumentStartPersianBidiScript(force: Boolean = false): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        val allowedOrigins = AntigravityEngine.getAllowedHubOrigins(this)
        val enableBidi = AntigravityJsBridge.isBidiRtlEnabled(this)
        val hubLang = AntigravityLocaleHelper.resolveEffectiveLanguage(this)
        val fontKey = AntigravityFontManager.getConfigKey(this)
        val key = "$enableBidi:$hubLang:$fontKey:${allowedOrigins.sorted().joinToString(",")}"
        if (!force && persianBidiScriptHandler != null && lastDocStartBidiKey == key) {
            return false
        }
        runCatching { persianBidiScriptHandler?.remove() }
        val script = BugReportManager.WEBVIEW_DIAG_JS + "\n" +
            AntigravityJsBridge.buildHubI18nJs(this, enableBidi, hubLang) + "\n" +
            AntigravityFontManager.buildWebViewFontJs(this)
        persianBidiScriptHandler = runCatching {
            WebViewCompat.addDocumentStartJavaScript(webView, script, allowedOrigins)
        }.getOrNull()
        lastDocStartBidiKey = if (persianBidiScriptHandler != null) key else null
        return true
    }

    private fun applyTypographyLive() {
        registerDocumentStartPersianBidiScript(force = true)
        if (::webView.isInitialized && webView.visibility == View.VISIBLE) {
            webView.evaluateJavascript(AntigravityFontManager.buildWebViewFontJs(this), null)
        }
        if (::terminalController.isInitialized) {
            terminalController.applyThemeAndFont()
        }
    }

    private fun injectPersianBidiBridge(targetUrl: String? = webView.url) {
        val docStartUpdated = registerDocumentStartPersianBidiScript()
        if (!AntigravityFileHelper.isTrustedHubUri(targetUrl)) return
        val docStartActive = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            persianBidiScriptHandler != null
        if (docStartActive && !docStartUpdated) {
            // Document-start already injected identical script + language dict + fonts; trigger fast refresh only.
            webView.evaluateJavascript("window.__agyBidiRefresh && window.__agyBidiRefresh();", null)
            webView.evaluateJavascript(AntigravityFontManager.buildWebViewFontJs(this), null)
            return
        }
        val enableBidi = AntigravityJsBridge.isBidiRtlEnabled(this)
        val hubLang = AntigravityLocaleHelper.resolveEffectiveLanguage(this)
        webView.evaluateJavascript(
            AntigravityJsBridge.buildHubI18nJs(this, enableBidi, hubLang) + "\n" +
                AntigravityFontManager.buildWebViewFontJs(this),
            null
        )
    }

    private fun syncWebViewRemoteControlSettings() {
        val isRemoteControl = AntigravityEngine.isRemoteControlMode(this)
        val isCustomHub = AntigravityEngine.isCustomHubMode(this)
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(webView, true)
        }
        runCatching {
            val settings = webView.settings
            if (defaultWebViewUserAgent == null) {
                defaultWebViewUserAgent = settings.userAgentString
            }
            val baseUa = defaultWebViewUserAgent ?: settings.userAgentString
            settings.userAgentString = AntigravityEngine.buildWebViewUserAgent(
                baseUa = baseUa,
                useBrowserUa = isRemoteControl || isCustomHub
            )
            settings.mixedContentMode = if (isCustomHub && !isRemoteControl) {
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            } else {
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }
        }
    }

    private fun rebindWebViewAllowedOrigins() {
        lastDocStartBidiKey = null
        syncWebViewRemoteControlSettings()
        registerDocumentStartPersianBidiScript()
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            runCatching { WebViewCompat.removeWebMessageListener(webView, "AntigravityBridge") }
            attachWebMessageListener()
        }
    }

    private fun attachWebMessageListener() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        val allowedOrigins = AntigravityEngine.getAllowedHubOrigins(this)
            WebViewCompat.addWebMessageListener(webView, "AntigravityBridge", allowedOrigins) { _, message, sourceOrigin, isMainFrame, _ ->
                if (!isMainFrame || !AntigravityFileHelper.isTrustedHubUri(sourceOrigin.toString())) return@addWebMessageListener
                val raw = message.data ?: return@addWebMessageListener
                lifecycleScope.launch(Dispatchers.Default) {
                    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@launch
                    when (json.optString("action")) {
                        "notify" -> withContext(Dispatchers.Main) {
                            showAgentDoneNotification(
                                title = json.optString("title", getString(R.string.antigravity_app_name))
                                    .ifBlank { getString(R.string.antigravity_app_name) },
                                body = json.optString("body", getString(R.string.agy_notif_default_body))
                                    .ifBlank { getString(R.string.agy_notif_default_body) },
                                force = false
                            )
                        }
                        "agent_done" -> withContext(Dispatchers.Main) {
                            AntigravityBackgroundController.setAgentBusy(false)
                            showAgentDoneNotification(
                                title = getString(R.string.antigravity_app_name),
                                body = json.optString("summary", getString(R.string.agy_notif_agent_finished_summary))
                                    .ifBlank { getString(R.string.agy_notif_agent_finished_summary) },
                                force = false
                            )
                        }
                        "agent_busy" -> {
                            AntigravityBackgroundController.setAgentBusy(json.optBoolean("busy", false))
                        }
                        "save_base64" -> {
                            val fname = json.optString("filename", "download")
                            val mime = json.optString("mimeType", "").ifBlank { null }
                            val b64 = json.optString("data", "")
                            if (b64.isNotBlank()) {
                                val res = withContext(Dispatchers.IO) {
                                    AntigravityFileHelper.saveBase64ToDownloads(
                                        this@AntigravityMainActivity,
                                        fname,
                                        b64,
                                        mime
                                    )
                                }
                                withContext(Dispatchers.Main) {
                                    res.onSuccess { displayPath ->
                                        Toast.makeText(
                                            this@AntigravityMainActivity,
                                            getString(R.string.agy_toast_saved_to, displayPath),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            this@AntigravityMainActivity,
                                            getString(R.string.agy_toast_download_failed, err.message ?: ""),
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        }
                        "download_error" -> {
                            val errMsg = json.optString("message", "")
                            withContext(Dispatchers.Main) {
                                Toast.makeText(
                                    this@AntigravityMainActivity,
                                    getString(R.string.agy_toast_download_failed, errMsg),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                        "download_too_large" -> withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@AntigravityMainActivity,
                                getString(R.string.agy_toast_blob_too_large),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        "quota_exhausted" -> {
                            val reason = json.optString("reason", "quota_exhausted")
                            withContext(Dispatchers.Main) { handleQuotaExhaustedSignal(reason) }
                        }
                        "region_blocked" -> {
                            val reason = json.optString("reason", "region_blocked")
                            val isIpBlock = json.optBoolean("isIpBlock", false)
                            withContext(Dispatchers.Main) { handleRegionBlockedSignal(reason, isIpBlock) }
                        }
                        "theme_snapshot" -> {
                            val snapshotJson = json.toString()
                            withContext(Dispatchers.Main) { handleThemeSnapshot(snapshotJson) }
                        }
                        "open_controls" -> withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed) showControlCenter()
                        }
                        "open_custom_api" -> withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed) openCustomApiDialog()
                        }
                        "header_controls_state" -> {
                            val mounted = json.optBoolean("mounted", false)
                            val targetXFrac = if (json.has("xFrac") && !json.isNull("xFrac")) {
                                json.optDouble("xFrac", Double.NaN).takeIf { !it.isNaN() }?.toFloat()?.coerceIn(0f, 1f)
                            } else null
                            val targetYFrac = if (json.has("yFrac") && !json.isNull("yFrac")) {
                                json.optDouble("yFrac", Double.NaN).takeIf { !it.isNaN() }?.toFloat()?.coerceIn(0f, 1f)
                            } else null
                            withContext(Dispatchers.Main) { updateHeaderControlsMounted(mounted, targetXFrac, targetYFrac) }
                        }
                    }
                }
            }
    }

    private fun restoreUiFromViewModelState() {
        val state = hubViewModel.currentState
        when (val phase = state.phase) {
            is HubPhase.SetupPermissions -> checkPermissionsOrProceed()
            is HubPhase.Onboarding -> showOnboardingScreen()
            is HubPhase.Running -> {
                setSplashVisible(false)
                splashActions.visibility = View.GONE
                webView.visibility = View.VISIBLE
                isHeaderControlsMounted = false
                if (!pendingTerminalRestore) {
                    pillController.setVisible(true)
                }
                webView.loadUrl(phase.hubUrl)
                maybeCheckLaunchUpdatesAfterReady()
                if (pendingTerminalRestore) {
                    pendingTerminalRestore = false
                    showTerminalView()
                }
            }
            is HubPhase.Error -> {
                isHeaderControlsMounted = false
                setSplashVisible(true)
                splashActions.visibility = View.VISIBLE
                splashStatus.visibility = View.VISIBLE
                splashStatus.text = getString(R.string.agy_splash_hub_timeout)
                pillController.setVisible(true)
            }
            is HubPhase.Booting -> {
                isHeaderControlsMounted = false
                setSplashVisible(true)
                splashActions.visibility = View.GONE
                splashStatus.visibility = View.GONE
                splashStatus.text = getString(R.string.agy_splash_starting_hub)
                pillController.setVisible(true)
            }
            is HubPhase.Initializing -> {
                val url = state.currentHubUrl
                if (url != null) {
                    isHeaderControlsMounted = false
                    setSplashVisible(false)
                    webView.visibility = View.VISIBLE
                    pillController.setVisible(true)
                    webView.loadUrl(url)
                }
            }
        }
    }

    private fun bindViews() {
        rootView = findViewById(R.id.agy_root)
        swipeRefreshLayout = findViewById(R.id.agy_swipe_refresh)
        webView = findViewById(R.id.agy_webview)
        reconnectBanner = findViewById(R.id.agy_reconnect_banner)
        txtReconnectBanner = findViewById(R.id.txt_reconnect_banner)
        terminalContainer = findViewById(R.id.agy_terminal_container)
        terminalView = findViewById(R.id.agy_terminal_view)
        termExtraKeysRow = findViewById(R.id.term_extra_keys_row)
        splashContainer = findViewById(R.id.agy_splash_container)
        splashController = SplashWebViewController(
            context = this,
            splashContainer = splashContainer,
            initialSplashWebView = findViewById(R.id.agy_splash_webview)
        )
        splashStatus = findViewById(R.id.agy_splash_status)
        splashActions = findViewById(R.id.agy_splash_actions)
        btnSplashRetry = findViewById(R.id.btn_splash_retry)
        btnSplashTerminal = findViewById(R.id.btn_splash_terminal)
        btnSplashLogs = findViewById(R.id.btn_splash_logs)
        setupContainer = findViewById(R.id.agy_setup_container)
        onboardingContainer = findViewById(R.id.agy_onboarding_container)
        floatingPill = findViewById(R.id.agy_floating_pill)
        pillControlsBtn = findViewById(R.id.pill_btn_controls)
        pillCollapseBtn = findViewById(R.id.pill_btn_collapse)
        lockOverlay = findViewById(R.id.agy_app_lock_overlay)

        btnGrantStorage = findViewById(R.id.btn_grant_storage)
        btnGrantBattery = findViewById(R.id.btn_grant_battery)
        txtDetectedBackup = findViewById(R.id.txt_detected_backup)
        btnOnboardingAutoInstall = findViewById(R.id.btn_onboarding_auto_install)
        btnOnboardingImport = findViewById(R.id.btn_onboarding_import)
        btnOnboardingCancelInstall = findViewById(R.id.btn_onboarding_cancel_install)
        onboardingProgressBar = findViewById(R.id.onboarding_progress_bar)
        txtOnboardingProgress = findViewById(R.id.txt_onboarding_progress)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.setBackgroundColor(Color.parseColor("#0B0D10"))
        webView.isVerticalScrollBarEnabled = false
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(
                WebView.RENDERER_PRIORITY_IMPORTANT,
                AntigravityMemoryHelper.isLowRamDevice(this)
            )
        }
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val settings = webView.settings
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            settings.offscreenPreRaster = !AntigravityMemoryHelper.isLowRamDevice(this)
        }
        settings.textZoom = prefs.getInt(KEY_WEBVIEW_TEXT_ZOOM, 100).coerceIn(75, 150)

        swipeRefreshLayout.isEnabled = prefs.getBoolean(KEY_PULL_TO_REFRESH, false)
        swipeRefreshLayout.setOnChildScrollUpCallback { _, _ ->
            webView.visibility != View.VISIBLE || webView.canScrollVertically(-1)
        }
        swipeRefreshLayout.setOnRefreshListener {
            val url = AntigravityEngine.getCustomHubUrl(this)
                ?: hubViewModel.currentState.currentHubUrl
                ?: AntigravityEngine.parseHubUrlFromLog()
            if (url != null) {
                webView.loadUrl(url)
                swipeRefreshLayout.postDelayed({ swipeRefreshLayout.isRefreshing = false }, 4000L)
            } else {
                swipeRefreshLayout.isRefreshing = false
                bootAntigravityHub()
            }
        }
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.mediaPlaybackRequiresUserGesture = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        lastDocStartBidiKey = null
        syncWebViewRemoteControlSettings()

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            attachWebMessageListener()
                } else {
            webView.addJavascriptInterface(LegacyAntigravityJsInterface(), "AntigravityAndroid")
        }
        registerDocumentStartPersianBidiScript()
        registerWebViewReceiveContentListener()

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            if (url.startsWith("blob:") || url.startsWith("data:")) {
                webView.evaluateJavascript(AntigravityJsBridge.buildBlobDownloadJs(url, guessedName), null)
            } else if (AntigravityFileHelper.isTrustedHubUri(url)) {
                val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                lifecycleScope.launch(Dispatchers.IO) {
                    var conn: java.net.HttpURLConnection? = null
                    val saveResult = runCatching {
                        conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                            connectTimeout = 5000
                            readTimeout = 15000
                            instanceFollowRedirects = false
                            setRequestProperty("User-Agent", userAgent)
                            if (!cookie.isNullOrBlank()) setRequestProperty("Cookie", cookie)
                        }
                        val status = conn!!.responseCode
                        if (status !in 200..299) {
                            throw IllegalStateException("HTTP $status")
                        }
                        val serverCd = conn!!.getHeaderField("Content-Disposition")?.ifBlank { null } ?: contentDisposition
                        val serverMime = conn!!.contentType?.substringBefore(';')?.trim()?.ifBlank { null } ?: mimeType
                        conn!!.inputStream.use { src ->
                            val firstChunk = ByteArray(4096)
                            val firstRead = src.read(firstChunk).coerceAtLeast(0)
                            val headerBytes = if (firstRead > 0) firstChunk.copyOf(firstRead) else null
                            val (resolvedName, resolvedMime) = AntigravityFileHelper.resolveDownloadFilenameAndMime(
                                rawName = guessedName,
                                contentDisposition = serverCd,
                                mimeType = serverMime,
                                headerBytes = headerBytes
                            )
                            AntigravityFileHelper.saveToDownloadsWithFallback(
                                this@AntigravityMainActivity,
                                resolvedName,
                                resolvedMime,
                                headerBytes
                            ) { dst ->
                                var total = 0L
                                if (firstRead > 0) {
                                    total += firstRead
                                    dst.write(firstChunk, 0, firstRead)
                                }
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = src.read(buf)
                                    if (n <= 0) break
                                    total += n
                                    if (total > MAX_LOCAL_DOWNLOAD_BYTES) {
                                        throw IllegalStateException("Download exceeds 250 MB safety limit")
                                    }
                                    dst.write(buf, 0, n)
                                }
                            }.getOrThrow()
                        }
                    }.also { conn?.disconnect() }
                    withContext(Dispatchers.Main) {
                        val toastMsg = saveResult.fold(
                            onSuccess = { loc -> getString(R.string.agy_toast_saved_to, loc) },
                            onFailure = { err -> getString(R.string.agy_toast_download_failed, err.message ?: "") }
                        )
                        Toast.makeText(this@AntigravityMainActivity, toastMsg, Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                runCatching {
                    val cookie = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                    val req = DownloadManager.Request(Uri.parse(url))
                        .setTitle(guessedName)
                        .setMimeType(mimeType)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, AntigravityFileHelper.sanitizeFileName(guessedName, "download"))
                    if (!cookie.isNullOrBlank()) req.addRequestHeader("Cookie", cookie)
                    if (!userAgent.isNullOrBlank()) req.addRequestHeader("User-Agent", userAgent)
                    val dm = getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                    dm?.enqueue(req)
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_downloading_file, guessedName),
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
            }
        }

        val assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url ?: return super.shouldInterceptRequest(view, request)
                if (url.scheme == "https" && url.host == "appassets.androidplatform.net") {
                    val res = assetLoader.shouldInterceptRequest(url)
                    if (res != null) {
                        val path = url.path
                        if (path?.endsWith(".woff2", ignoreCase = true) == true) {
                            res.mimeType = "font/woff2"
                        } else if (path?.endsWith(".json", ignoreCase = true) == true) {
                            res.mimeType = "application/json"
                        }
                        val origin = request.requestHeaders?.entries
                            ?.firstOrNull { it.key.equals("Origin", ignoreCase = true) }
                            ?.value
                        if (origin != null && AntigravityFileHelper.isTrustedHubUri(origin)) {
                            val headers = HashMap(res.responseHeaders ?: emptyMap())
                            headers["Access-Control-Allow-Origin"] = origin
                            headers["Vary"] = "Origin"
                            res.responseHeaders = headers
                        }
                        return res
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val url = uri.toString()
                if (AntigravityFileHelper.isTrustedHubUri(url) || AntigravityFileHelper.isLocalhostUri(url)) {
                    return false
                }
                if (AntigravityEngine.isRemoteControlMode(this@AntigravityMainActivity) &&
                    AntigravityEngine.isGoogleAuthWebViewUrl(url)
                ) {
                    return false
                }
                if (request != null && !request.isForMainFrame) {
                    return !WebViewPopupHelper.isAllowedHttpsSubframe(uri)
                }
                openExternalUri(uri)
                return true
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.errorCode ?: -1 else -1
                val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) error?.description?.toString().orEmpty() else ""
                val isMain = request?.isForMainFrame == true
                BugReportManager.recordWebViewEvent(
                    "NET_ERR",
                    "main=$isMain code=$code desc=$desc target=${BugReportManager.safeResourceTag(request?.url?.toString())}"
                )
                if (isMain && !hubViewModel.currentState.isSwitchingAccount) {
                    isHeaderControlsMounted = false
                    if (!terminalController.isVisible()) pillController.setVisible(true)
                    reconnectBanner.visibility = View.VISIBLE
                    txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_unavailable)
                    triggerHubReconnectIfNeeded()
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                val status = errorResponse?.statusCode ?: return
                val isMain = request?.isForMainFrame == true
                BugReportManager.recordWebViewEvent(
                    "HTTP_ERR",
                    "main=$isMain status=$status mime=${errorResponse.mimeType.orEmpty()} target=${BugReportManager.safeResourceTag(request?.url?.toString())}"
                )
                if (isMain && status >= 400 && !hubViewModel.currentState.isSwitchingAccount) {
                    Logger.logError(
                        LOG_TAG,
                        "WebView main-frame HTTP $status for ${AntigravityLogRedactor.redact(request.url?.toString().orEmpty())}"
                    )
                    isHeaderControlsMounted = false
                    if (!terminalController.isVisible()) pillController.setVisible(true)
                    lastMainFrameHttpError = status
                    reconnectBanner.visibility = View.VISIBLE
                    txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_http_error, status)
                }
            }

            override fun onReceivedHttpAuthRequest(
                view: WebView?,
                handler: HttpAuthHandler?,
                host: String?,
                realm: String?
            ) {
                WebViewPopupHelper.handleHttpAuthRequest(
                    activity = this@AntigravityMainActivity,
                    handler = handler,
                    host = host,
                    realm = realm
                )
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                BugReportManager.recordWebViewEvent(
                    "SSL_ERR",
                    "primary=${error?.primaryError ?: -1} target=${BugReportManager.safeResourceTag(error?.url)}"
                )
                val isCustomNonGoogle = AntigravityEngine.isCustomHubMode(this@AntigravityMainActivity) &&
                    !AntigravityEngine.isRemoteControlMode(this@AntigravityMainActivity)
                WebViewPopupHelper.handleCustomHubSslError(
                    activity = this@AntigravityMainActivity,
                    handler = handler,
                    error = error,
                    isCustomNonGoogleHub = isCustomNonGoogle,
                    sessionApprovedSslKeys = sessionApprovedSslKeys
                )
            }

            @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                val didCrash = detail?.didCrash() ?: false
                val prio = detail?.rendererPriorityAtExit() ?: -1
                BugReportManager.recordWebViewEvent("RENDER_GONE", "didCrash=$didCrash priorityAtExit=$prio")
                Logger.logError(LOG_TAG, "WebView render process gone. Crashed: $didCrash prio=$prio")
                isHeaderControlsMounted = false
                if (!terminalController.isVisible()) pillController.setVisible(true)
                val crashCount = hubViewModel.recordRenderCrash(System.currentTimeMillis())

                val parent = view?.parent as? ViewGroup
                val index = if (parent != null && view != null) parent.indexOfChild(view) else 0
                val lp = view?.layoutParams
                view?.let {
                    it.stopLoading()
                    it.webChromeClient = null
                    runCatching { persianBidiScriptHandler?.remove() }
                    persianBidiScriptHandler = null
                    lastDocStartBidiKey = null
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                        runCatching { WebViewCompat.removeWebMessageListener(it, "AntigravityBridge") }
                    } else {
                        runCatching { it.removeJavascriptInterface("AntigravityAndroid") }
                    }
                    parent?.removeView(it)
                    it.destroy()
                }
                if (parent != null) {
                    val fresh = AntigravityWebView(this@AntigravityMainActivity).apply {
                        id = R.id.agy_webview
                        if (lp != null) layoutParams = lp
                    }
                    parent.addView(fresh, index)
                    webView = fresh
                    setupWebView()
                }

                if (crashCount >= 3) {
                    reconnectBanner.visibility = View.GONE
                    webView.visibility = View.GONE
                    setSplashVisible(true)
                    splashActions.visibility = View.VISIBLE
                    splashStatus.visibility = View.VISIBLE
                    splashStatus.text = getString(R.string.agy_splash_render_crash)
                    return true
                }

                reconnectBanner.visibility = View.VISIBLE
                txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_render_restart)
                val targetUrl = hubViewModel.currentState.currentHubUrl ?: AntigravityEngine.parseHubUrlFromLog()
                if (targetUrl != null) {
                    webView.loadUrl(targetUrl)
                } else {
                    bootAntigravityHub()
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                lastMainFrameHttpError = 0
                currentTrustedHubUrl = if (AntigravityFileHelper.isTrustedHubUri(url)) url else null
                BugReportManager.recordWebViewEvent("PAGE_START", BugReportManager.safeResourceTag(url))
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefreshLayout.isRefreshing = false
                BugReportManager.recordWebViewEvent("PAGE_DONE", BugReportManager.safeResourceTag(url))
                if (AntigravityFileHelper.isTrustedHubUri(url)) {
                    currentTrustedHubUrl = url
                    injectAgentNotificationBridge()
                    injectPersianBidiBridge(url)
                    view?.evaluateJavascript(BugReportManager.WEBVIEW_DIAG_JS, null)
                    lifecycleScope.launch {
                        delay(2000L)
                        if (!isFinishing && !isDestroyed && AntigravityFileHelper.isTrustedHubUri(webView.url)) {
                            webView.evaluateJavascript(BugReportManager.DOM_PROBE_JS) { res ->
                                BugReportManager.recordDomProbe("t+2s", res)
                            }
                        }
                        delay(5000L)
                        if (!isFinishing && !isDestroyed && AntigravityFileHelper.isTrustedHubUri(webView.url)) {
                            webView.evaluateJavascript(BugReportManager.DOM_PROBE_JS) { res ->
                                BugReportManager.recordDomProbe("t+7s", res)
                            }
                        }
                    }
                    if (AntigravityEngine.isCustomHubMode(this@AntigravityMainActivity)) {
                        runCatching { CookieManager.getInstance().flush() }
                    }
                    if (hubViewModel.currentState.isSwitchingAccount) return
                    if (lastMainFrameHttpError == 0) {
                        reconnectBanner.visibility = View.GONE
                    }
                    networkMonitor?.notifyConnected()
                    lifecycleScope.launch(Dispatchers.IO) {
                        val captured = accountManager.captureActiveAccount()
                        val activeEmail = captured?.email ?: accountManager.getActiveEmail()
                        if (!activeEmail.isNullOrBlank()) {
                            lastLoadedAccountEmail = activeEmail
                        }
                    }
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean = WebViewPopupHelper.handleCreateWindow(
                activity = this@AntigravityMainActivity,
                mainWebView = webView,
                isDialog = isDialog,
                resultMsg = resultMsg,
                onOpenExternal = ::openExternalUri
            )

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean = WebViewPopupHelper.handleJsAlert(this@AntigravityMainActivity, message, result)

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean = WebViewPopupHelper.handleJsConfirm(this@AntigravityMainActivity, message, result)

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?
            ): Boolean = WebViewPopupHelper.handleJsPrompt(this@AntigravityMainActivity, message, defaultValue, result)

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                val level = consoleMessage?.messageLevel()
                if (level == ConsoleMessage.MessageLevel.ERROR || level == ConsoleMessage.MessageLevel.WARNING) {
                    val srcRaw = consoleMessage.sourceId().orEmpty()
                    val srcTag = BugReportManager.safeResourceTag(srcRaw)
                    val msg = AntigravityLogRedactor.redact(consoleMessage.message().orEmpty()).take(320)
                    val kind = if (level == ConsoleMessage.MessageLevel.ERROR) "JS_ERR" else "JS_WARN"
                    BugReportManager.recordWebViewEvent(kind, "[$srcTag:${consoleMessage.lineNumber()}] $msg")
                    if (level == ConsoleMessage.MessageLevel.ERROR) {
                        val src = AntigravityLogRedactor.redact(srcRaw)
                        Logger.logError(LOG_TAG, "WebView JS error [$src:${consoleMessage.lineNumber()}]: $msg")
                    }
                }
                return super.onConsoleMessage(consoleMessage)
            }
            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                runOnUiThread {
                    if (!AntigravityFileHelper.isTrustedHubUri(request.origin?.toString())) {
                        runCatching { request.deny() }
                        return@runOnUiThread
                    }
                    val resources = request.resources ?: emptyArray()
                    if (!resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                        runCatching { request.deny() }
                        return@runOnUiThread
                    }
                    val audioOnly = arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    if (ContextCompat.checkSelfPermission(
                            this@AntigravityMainActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        runCatching { request.grant(audioOnly) }
                    } else {
                        pendingWebPermissionRequest?.let { runCatching { it.deny() } }
                        pendingWebPermissionRequest = request
                        webMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (!AntigravityFileHelper.isTrustedHubUri(webView?.url)) {
                    filePathCallback?.onReceiveValue(null)
                    return false
                }
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = filePathCallback
                val isMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                val acceptTypes = fileChooserParams?.acceptTypes
                    ?.mapNotNull { it?.trim()?.lowercase(Locale.US)?.takeIf { s -> s.isNotEmpty() } }
                    ?: emptyList()
                val isImageOnly = acceptTypes.isNotEmpty() && acceptTypes.all {
                    it == "image/*" || it.startsWith("image/") || it in IMAGE_EXTENSIONS
                }

                if (isImageOnly) {
                    launchPhotoPicker(isMultiple)
                } else {
                    launchSystemFilePicker(fileChooserParams)
                }
                return true
            }
        }
    }

    private fun launchPhotoPicker(isMultiple: Boolean) {
        if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
        val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        runCatching {
            if (isMultiple) {
                multiPhotoPickerLauncher.launch(req)
            } else {
                singlePhotoPickerLauncher.launch(req)
            }
        }.onFailure {
            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = null
        }
    }

    private fun launchSystemFilePicker(fileChooserParams: WebChromeClient.FileChooserParams?) {
        val intent = try {
            (fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }).apply {
                if (fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
        } catch (_: Exception) {
            Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                if (fileChooserParams?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
            }
        }
        runCatching {
            if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
            fileChooserLauncher.launch(intent)
        }.onFailure {
            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = null
        }
    }

    private fun registerWebViewReceiveContentListener() {
        (webView as? AntigravityWebView)?.onImeImageCommitted = { uri, mimeType, releasePermission ->
            handlePastedImageUri(uri, mimeType, releasePermission)
        }
        ViewCompat.setOnReceiveContentListener(
            webView,
            arrayOf("image/*", "image/png", "image/jpeg", "image/webp", "image/gif")
        ) { _, payload ->
            val trustedUrl = currentTrustedHubUrl ?: if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                webView.url
            } else {
                null
            }
            if (!AntigravityFileHelper.isTrustedHubUri(trustedUrl)) {
                return@setOnReceiveContentListener payload
            }
            val (imageContent, remaining) = payload.partition { item ->
                val uri = item.uri ?: return@partition false
                val mime = runCatching { contentResolver.getType(uri) }.getOrNull()
                (mime != null && mime.startsWith("image/", ignoreCase = true)) ||
                    payload.clip.description.hasMimeType("image/*")
            }
            val clip = imageContent?.clip
            if (clip == null || clip.itemCount == 0) {
                return@setOnReceiveContentListener payload
            }
            val uris = ArrayList<Uri>(clip.itemCount)
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris.add(it) }
            }
            if (uris.isEmpty()) return@setOnReceiveContentListener payload

            for (uri in uris) {
                handlePastedImageUri(uri, null, null)
            }
            remaining
        }
    }

    private fun handlePastedImageUri(
        uri: Uri,
        hintMime: String?,
        releasePermission: (() -> Unit)?
    ) {
        val trustedSnapshot = currentTrustedHubUrl
        if (!AntigravityFileHelper.isTrustedHubUri(trustedSnapshot)) {
            releasePermission?.invoke()
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            var tooLarge = false
            var resolvedMime = hintMime?.takeIf { it.startsWith("image/", ignoreCase = true) }
            var safeName = "pasted_image.png"
            val bytes = try {
                if (resolvedMime == null) {
                    resolvedMime = runCatching { contentResolver.getType(uri) }.getOrNull()
                        ?.takeIf { it.startsWith("image/", ignoreCase = true) }
                }
                val finalMime = resolvedMime ?: "image/png"
                resolvedMime = finalMime
                var displayName: String? = null
                runCatching {
                    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) displayName = c.getString(0)
                    }
                }
                val fallbackExt = when (finalMime.lowercase(Locale.US)) {
                    "image/jpeg", "image/jpg" -> "jpg"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "png"
                }
                safeName = AntigravityFileHelper.sanitizeFileName(
                    displayName ?: "pasted_image_${System.currentTimeMillis()}.$fallbackExt",
                    "pasted_image"
                )
                runCatching {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_PASTED_IMAGE_BYTES) {
                                tooLarge = true
                                return@use null
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                }.getOrNull()
            } finally {
                releasePermission?.invoke()
            }
            val finalMimeBeforeScale = resolvedMime ?: "image/png"
            val (finalBytes, finalMime) = if (bytes != null && bytes.isNotEmpty()) {
                val lowRam = AntigravityMemoryHelper.isLowRamDevice(this@AntigravityMainActivity)
                AntigravityFileHelper.downscaleImageBytesIfNeeded(bytes, finalMimeBeforeScale, lowRam)
            } else {
                null to finalMimeBeforeScale
            }
            val pasteScript = if (finalBytes != null && finalBytes.isNotEmpty()) {
                val b64 = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
                AntigravityJsBridge.buildPasteImageJs(safeName, finalMime, b64)
            } else null
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                if (tooLarge) {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_pasted_image_too_large),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@withContext
                }
                if (pasteScript == null) {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_pasted_image_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@withContext
                }
                if (AntigravityFileHelper.isTrustedHubUri(webView.url)) {
                    webView.evaluateJavascript(pasteScript, null)
                }
            }
        }
    }

    private fun updateHeaderControlsMounted(
        mounted: Boolean,
        targetXFrac: Float? = null,
        targetYFrac: Float? = null
    ) {
        isHeaderControlsMounted = mounted
        val forcePill = isFloatingPillModeEnabled()
        if (mounted && !forcePill) {
            pillController.setVisible(false, targetXFrac, targetYFrac)
        } else if (!terminalController.isVisible() &&
            (webView.visibility == View.VISIBLE || splashContainer.visibility == View.VISIBLE)
        ) {
            pillController.setVisible(true)
        }
    }

    private fun setupControllers() {
        lockController = AntigravityLockController(
            activity = this,
            scope = lifecycleScope,
            lockOverlay = lockOverlay
        )
        lockController.lockIfNeededOnColdStart()

        terminalController = EmbeddedTerminalController(
            activity = this,
            prefsName = PREFS_NAME,
            terminalContainer = terminalContainer,
            terminalView = terminalView,
            termExtraKeysRow = termExtraKeysRow,
            serviceProvider = { termuxService },
            onCopyText = { label, text -> copyToClipboard(label, text) },
            onRequestClose = { hideTerminalView() }
        ).also { it.setup() }

        networkMonitor = AntigravityNetworkMonitor(
            context = this,
            scope = lifecycleScope,
            onNetworkLost = {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && webView.visibility == View.VISIBLE &&
                        AntigravityEngine.isCustomHubMode(this@AntigravityMainActivity)
                    ) {
                        txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_unavailable)
                        reconnectBanner.visibility = View.VISIBLE
                    }
                }
            },
            onReconnectAttempt = { reason ->
                if (!isActivityForeground || isFinishing || isDestroyed ||
                    !hubViewModel.currentState.bootstrapComplete || webView.visibility != View.VISIBLE
                ) {
                    return@AntigravityNetworkMonitor true
                }
                val customUrl = AntigravityEngine.getCustomHubUrl(this@AntigravityMainActivity)
                if (customUrl != null) {
                    val reachable = AntigravityEngine.probeHubUrl(customUrl)
                    if (reachable) {
                        withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed) {
                                reconnectBanner.visibility = View.GONE
                                if (webView.url.isNullOrBlank() || reason == "manual") {
                                    hardResetAndLoadHubUrl(customUrl, clearSession = false)
                                } else {
                                    webView.evaluateJavascript(
                                        "window.__agyNotifyHostResume && window.__agyNotifyHostResume(2500);",
                                        null
                                    )
                                }
                            }
                        }
                        true
                    } else {
                        withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed) {
                                txtReconnectBanner.text = getString(
                                    R.string.agy_splash_remote_unreachable,
                                    AntigravityEngine.extractOrigin(customUrl) ?: customUrl
                                )
                                reconnectBanner.visibility = View.VISIBLE
                            }
                        }
                        false
                    }
                } else {
                    if (AntigravityProxyManager.isEnabled(this@AntigravityMainActivity) &&
                    !AntigravityProxyManager.isRunning() &&
                    AntigravityProxyManager.isCoreInstalled() &&
                    AntigravityProxyManager.getActiveProfile(this@AntigravityMainActivity) != null
                ) {
                    AntigravityProxyManager.startWithFailover(this@AntigravityMainActivity)
                }
                val alive = withContext(Dispatchers.IO) { AntigravityEngine.isHubHttpReady() }
                    if (alive) {
                        withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed) {
                                val wasVisible = reconnectBanner.visibility == View.VISIBLE
                                reconnectBanner.visibility = View.GONE
                                if (wasVisible || reason == "manual") {
                                    val target = hubViewModel.currentState.currentHubUrl ?: AntigravityEngine.parseHubUrlFromLog()
                                    if ((webView.url.isNullOrBlank() || reason == "manual") && target != null) {
                                        hardResetAndLoadHubUrl(target, clearSession = false)
                                    }
                                }
                            }
                        }
                        true
                    } else {
                        withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed) {
                                triggerHubReconnectIfNeeded(reloadIfSameUrl = (reason == "manual"))
                            }
                        }
                        true
                    }
                }
            }
        )

        pillController = FloatingPillController(
            context = this,
            prefsName = PREFS_NAME,
            rootView = rootView,
            floatingPill = floatingPill,
            pillControlsBtn = pillControlsBtn,
            pillCollapseBtn = pillCollapseBtn,
            onOpenControls = { showControlCenter() },
            onLongPressControls = { showQuickActionsMenu() }
        ).also {
            it.setup()
            HubThemeSnapshot.load(this)?.let { snap -> it.applyTheme(snap) }
        }

        remoteHubController = RemoteHubController(
            activity = this,
            callbacks = object : RemoteHubController.Callbacks {
                override fun onLaunchQrScanner() {
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    val opts = ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(getString(R.string.agy_btn_scan_qr))
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    }
                    qrScannerLauncher.launch(opts)
                }

                override fun onConnectUrl(url: String, isRemoteControl: Boolean) {
                    AntigravityEngine.setCustomHubUrl(this@AntigravityMainActivity, url)
                    rebindWebViewAllowedOrigins()
                    hubViewModel.setCurrentHubUrl(url)
                    onboardingContainer.visibility = View.GONE
                    setupContainer.visibility = View.GONE
                    setSplashVisible(false)
                    reconnectBanner.visibility = View.GONE
                    webView.visibility = View.VISIBLE
                    if (!terminalController.isVisible()) pillController.setVisible(true)
                    lifecycleScope.launch {
                        hardResetAndLoadHubUrl(url, clearSession = false)
                    }
                }

                override fun onRestoreLocalHub() {
                    AntigravityEngine.setCustomHubUrl(this@AntigravityMainActivity, null)
                    rebindWebViewAllowedOrigins()
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_local_hub_restored),
                        Toast.LENGTH_SHORT
                    ).show()
                    if (AntigravityEngine.isAgyInstalled()) {
                        bootAntigravityHub()
                    } else {
                        showOnboardingScreen()
                    }
                }

                override fun onLanExposureToggled(enabled: Boolean) {
                    if (!AntigravityEngine.isCustomHubMode(this@AntigravityMainActivity) && AntigravityEngine.isAgyInstalled()) {
                        lifecycleScope.launch {
                            AntigravityEngine.startHubAndBridge(
                                this@AntigravityMainActivity,
                                forceRestart = true
                            )
                        }
                    }
                }
            }
        )

        controlSheetController = ControlCenterSheetController(
            activity = this,
            prefsName = PREFS_NAME,
            keyKeepScreenOn = KEY_KEEP_SCREEN_ON,
            keyCpuWakeLock = KEY_CPU_WAKELOCK,
            accountManager = accountManager,
            callbacks = object : ControlCenterSheetController.Callbacks {
                override fun onApplyKeepScreenOn(enabled: Boolean) = applyKeepScreenOn(enabled)
                override fun onApplyCpuWakeLock(enabled: Boolean) = applyCpuWakeLock(enabled)
                override fun onApplyBidiRtl(enabled: Boolean) {
                    injectPersianBidiBridge()
                }
                override fun onApplyFloatingPillMode(enabled: Boolean) {
                    if (AntigravityFileHelper.isTrustedHubUri(currentTrustedHubUrl ?: webView.url)) {
                        webView.evaluateJavascript(
                            "window.__agyUseFloatingPill = $enabled; if (window.__agyRunUiInjections) window.__agyRunUiInjections();",
                            null
                        )
                    }
                    updateHeaderControlsMounted(if (enabled) false else isHeaderControlsMounted)
                }
                override fun onApplyPullToRefresh(enabled: Boolean) {
                    swipeRefreshLayout.isEnabled = enabled
                    if (!enabled) swipeRefreshLayout.isRefreshing = false
                }
                override fun onApplyWebViewTextZoom(zoomPercent: Int) {
                    webView.settings.textZoom = zoomPercent.coerceIn(75, 150)
                }
                override fun onSendTestNotification() {
                    showAgentDoneNotification(
                        getString(R.string.antigravity_app_name),
                        getString(R.string.agy_notif_test_body),
                        force = true
                    )
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_test_notif_sent),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                override fun onAddAccount() {
                    if (AntigravityCustomApiStore.isEnabled(this@AntigravityMainActivity)) {
                        AntigravityCustomApiStore.setEnabled(this@AntigravityMainActivity, false)
                        AntigravityBackgroundController.syncCustomApiBridge(this@AntigravityMainActivity)
                    }
                    startAddAccountFlow()
                }
                override fun onSwitchAccount(account: AccountProfile) {
                    if (AntigravityCustomApiStore.isEnabled(this@AntigravityMainActivity)) {
                        AntigravityCustomApiStore.setEnabled(this@AntigravityMainActivity, false)
                        AntigravityBackgroundController.syncCustomApiBridge(this@AntigravityMainActivity)
                    }
                    switchAccountNow(account)
                }
                override fun onToggleRegionBypass(enabled: Boolean, onReverted: () -> Unit) {
                    if (enabled) {
                        showRegionBypassDisclaimerDialog(onCancel = onReverted)
                    } else {
                        toggleRegionBypassAndRestart(false)
                    }
                }
                override fun onStartInAppUpdate(info: UpdateReleaseInfo) = startInAppUpdateFlow(info)
                override fun onReloadWebView() {
                    val url = AntigravityEngine.getCustomHubUrl(this@AntigravityMainActivity)
                        ?: hubViewModel.currentState.currentHubUrl
                        ?: AntigravityEngine.parseHubUrlFromLog()
                    if (url != null) {
                        hubViewModel.setCurrentHubUrl(url)
                        lifecycleScope.launch {
                            hardResetAndLoadHubUrl(url, clearSession = false)
                        }
                    } else {
                        bootAntigravityHub()
                    }
                }
                override fun onRestartHub() {
                    val customUrl = AntigravityEngine.getCustomHubUrl(this@AntigravityMainActivity)
                    if (customUrl != null) {
                        lifecycleScope.launch {
                            hardResetAndLoadHubUrl(customUrl, clearSession = false)
                        }
                        return
                    }
                    if (AntigravityCustomApiStore.isActiveAndConfigured(this@AntigravityMainActivity)) {
                        applyCustomApiConfigAndRestartHub()
                        return
                    }
                    if (isHubRestartInFlight || hubViewModel.currentState.isSwitchingAccount) return
                    isHubRestartInFlight = true
                    txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_restarting)
                    reconnectBanner.visibility = View.VISIBLE
                    lifecycleScope.launch {
                        try {
                            val newUrl = AntigravityEngine.restartHub(this@AntigravityMainActivity) { oauthUrl ->
                                openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                            }
                            if (isFinishing || isDestroyed) return@launch
                            if (newUrl != null) {
                                hubViewModel.setCurrentHubUrl(newUrl)
                                isHeaderControlsMounted = false
                                setSplashVisible(false)
                                webView.visibility = View.VISIBLE
                                if (!terminalController.isVisible()) {
                                    pillController.setVisible(true)
                                }
                                hardResetAndLoadHubUrl(newUrl, clearSession = false)
                            } else {
                                reconnectBanner.visibility = View.GONE
                                Toast.makeText(
                                    this@AntigravityMainActivity,
                                    getString(R.string.agy_toast_hub_restart_failed),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } finally {
                            isHubRestartInFlight = false
                        }
                    }
                }
                override fun onToggleTerminal() {
                    if (terminalController.isVisible()) hideTerminalView() else showTerminalView()
                }
                override fun onShowLogs() = showHubLogsDialog(0)
                override fun onShowLogsTab(tabIndex: Int) = showHubLogsDialog(tabIndex)
                override fun onClearWebViewCache() {
                    webView.clearCache(true)
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_cache_cleared),
                        Toast.LENGTH_SHORT
                    ).show()
                    val url = hubViewModel.currentState.currentHubUrl ?: AntigravityEngine.parseHubUrlFromLog()
                    if (url != null) webView.loadUrl(url) else bootAntigravityHub()
                }
                override fun onConfigureRemoteHub() = showRemoteHubDialog()
                override fun onOpenEndpointSwitcher() {
                    if (::remoteHubController.isInitialized) remoteHubController.showQuickEndpointSwitcher()
                }
                override fun onOpenFontStudio() = openFontStudioDialog()
                override fun onOpenCustomApi() = openCustomApiDialog()
                override fun onBrowseFiles() = openWorkspaceFileBrowser()
                override fun isWakeLockHeld(): Boolean = termuxService?.isWakeLockHeld() == true
                override fun onAppLanguageChanged(localeTag: String) {
                    val effectiveLang = AntigravityLocaleHelper.resolveEffectiveLanguage(this@AntigravityMainActivity)
                    val isRtlLang = AntigravityLocaleHelper.isRtlLanguage(effectiveLang)
                    val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    if (isRtlLang && !prefs.getBoolean("bidi_rtl_user_override", false)) {
                        AntigravityJsBridge.setBidiRtlEnabled(this@AntigravityMainActivity, true)
                    }
                    if (webView.visibility == View.VISIBLE) {
                        injectPersianBidiBridge()
                    }
                    // Ensure all Android views/dialogs reload resources immediately even on ROMs
                    // where AppCompatDelegate.setApplicationLocales() does not auto-recreate.
                    window.decorView.post {
                        if (!isFinishing && !isDestroyed) {
                            recreate()
                        }
                    }
                }
                override fun onReinstallCliConfirmed() {
                    lifecycleScope.launch {
                        if (BackupRestoreEngine.isAutoBackupBeforeReinstallEnabled(this@AntigravityMainActivity)) {
                            Toast.makeText(
                                this@AntigravityMainActivity,
                                getString(R.string.agy_toast_auto_backup_running),
                                Toast.LENGTH_SHORT
                            ).show()
                            BackupRestoreEngine.createBackup(
                                this@AntigravityMainActivity,
                                BackupMode.CONFIG_PROJECTS
                            ) { _, _ -> }.onFailure { err ->
                                if (!isFinishing && !isDestroyed) {
                                    val errDlg = AntigravityDialogHelper.builder(this@AntigravityMainActivity)
                                        .setTitle(R.string.agy_reinstall_cancelled)
                                        .setMessage(getString(R.string.agy_toast_backup_failed, err.message.orEmpty()))
                                        .setPositiveButton(android.R.string.ok, null)
                                    AntigravityDialogHelper.showThemed(errDlg, this@AntigravityMainActivity)
                                }
                                return@launch
                            }
                        }
                        AntigravityResourceMonitor.invalidateCliVersionCache()
                        AntigravityEngine.stopBackgroundProcessesSuspend()
                        if (isFinishing || isDestroyed) return@launch
                        showOnboardingScreen()
                        btnOnboardingAutoInstall.performClick()
                    }
                }
                override fun onRunBackup(mode: BackupMode, progressBar: ProgressBar, statusText: TextView) {
                    runBackupFlow(mode, progressBar, statusText)
                }
                override fun onSaveBackupAs(mode: BackupMode, progressBar: ProgressBar, statusText: TextView) {
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    pendingSaveBackupMode = mode
                    pendingSaveBackupProgress = progressBar
                    pendingSaveBackupStatus = statusText
                    saveBackupAsLauncher.launch(BackupRestoreEngine.suggestedBackupFileName(mode))
                }
                override fun onCancelBackupRestore() {
                    BackupRestoreEngine.cancelActiveOperation()
                }
                override fun onPromptRestore(progressBar: ProgressBar, statusText: TextView, dialog: BottomSheetDialog) {
                    promptRestoreArchive(progressBar, statusText, dialog)
                }
                override fun onCopyText(label: String, text: String) = copyToClipboard(label, text)
                override fun onOpenDonateWallet(uri: Uri) {
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    val launched = runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, uri))
                    }.isSuccess
                    if (!launched) {
                        val isTonUri = uri.scheme.equals("ton", ignoreCase = true)
                        if (isTonUri) {
                            copyToClipboard("Gram (TON) Donation Wallet", AntigravityDialogHelper.DONATE_GRAM_TON_ADDRESS)
                            Toast.makeText(
                                this@AntigravityMainActivity,
                                getString(R.string.agy_donate_toast_no_wallet),
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            copyToClipboard("Donation Link", uri.toString())
                            Toast.makeText(
                                this@AntigravityMainActivity,
                                getString(R.string.agy_donate_toast_link_failed),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                override fun onVerifyCurrentLock(onVerified: () -> Unit) {
                    if (::lockController.isInitialized) lockController.verifyCurrentLock(onVerified) else onVerified()
                }
                override fun onSetupNumericPin(onConfigured: () -> Unit) {
                    if (::lockController.isInitialized) lockController.promptSetupNumericPin(onConfigured)
                }
                override fun onSetupPattern(onConfigured: () -> Unit) {
                    if (::lockController.isInitialized) lockController.promptSetupPattern(onConfigured)
                }
                override fun onTriggerBiometricVerify(
                    allowDeviceCredential: Boolean,
                    onError: (String) -> Unit,
                    onVerified: () -> Unit
                ) {
                    if (::lockController.isInitialized) {
                        lockController.launchBiometricAuth(allowDeviceCredential, onError, onVerified)
                    }
                }
                override fun onLockNow() {
                    if (::lockController.isInitialized) lockController.lockNow()
                }
                override fun onApplyRecentsPrivacy(enabled: Boolean) {
                    applyRecentsPrivacy(enabled)
                }
                override fun onExportDiagnostics() {
                    exportRedactedDiagnostics()
                }
                override fun onScanProxyQr(onScanned: (String) -> Unit) {
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    pendingProxyQrCallback = onScanned
                    val opts = ScanOptions().apply {
                        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        setPrompt(getString(R.string.agy_proxy_btn_scan_qr))
                        setBeepEnabled(false)
                        setOrientationLocked(false)
                    }
                    qrScannerLauncher.launch(opts)
                }
                override fun onImportProxyCoreFile(onImported: (Result<String>) -> Unit) {
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    pendingProxyCoreImportCallback = onImported
                    proxyCorePickerLauncher.launch(arrayOf("*/*"))
                }
                override fun onProxyHubRoutingChanged() {
                    val customUrl = AntigravityEngine.getCustomHubUrl(this@AntigravityMainActivity)
                    if (customUrl != null || isHubRestartInFlight || hubViewModel.currentState.isSwitchingAccount) return
                    isHubRestartInFlight = true
                    txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_restarting)
                    reconnectBanner.visibility = View.VISIBLE
                    lifecycleScope.launch {
                        try {
                            val newUrl = AntigravityEngine.restartHub(this@AntigravityMainActivity) { oauthUrl ->
                                openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                            }
                            if (isFinishing || isDestroyed) return@launch
                            if (newUrl != null) {
                                hubViewModel.setCurrentHubUrl(newUrl)
                                hardResetAndLoadHubUrl(newUrl, clearSession = false)
                            } else {
                                reconnectBanner.visibility = View.GONE
                            }
                        } finally {
                            isHubRestartInFlight = false
                        }
                    }
                }
                override fun onSheetDismissed(dialog: BottomSheetDialog) {
                    if (pendingRestoreDialog === dialog) {
                        pendingRestoreDialog = null
                        pendingRestoreSheetProgress = null
                        pendingRestoreSheetStatus = null
                    }
                }
            }
        )
    }

    private fun openOAuthUrlOnUi(
        oauthUrl: String,
        statusTarget: TextView? = null,
        allowWhenCustomApi: Boolean = false
    ) {
        if (!allowWhenCustomApi &&
            AntigravityCustomApiStore.isActiveAndConfigured(this) &&
            oauthUrl.contains("accounts.google.com", ignoreCase = true)
        ) {
            return
        }
        runOnUiThread {
            if (!isFinishing && !isDestroyed) {
                if (::splashContainer.isInitialized && splashContainer.visibility == View.VISIBLE && ::pillController.isInitialized) {
                    pillController.setVisible(true)
                }
                statusTarget?.visibility = View.VISIBLE
                statusTarget?.text = getString(R.string.agy_banner_oauth_browser)
                openExternalUri(Uri.parse(oauthUrl))
            }
        }
    }

    private fun openExternalUri(uri: Uri) {
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return
        if (scheme != "http" && scheme != "https" && scheme != "mailto") return
        if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
        if (scheme == "http" || scheme == "https") {
            val customTabs = runCatching {
                CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build()
            }.getOrNull()
            if (customTabs != null && runCatching { customTabs.launchUrl(this, uri) }.isSuccess) {
                return
            }
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }

    private fun setupButtons() {
        btnGrantStorage.setOnClickListener { requestAllFilesPermission() }
        btnGrantBattery.setOnClickListener { requestBatteryOptimizationExclusion() }
        findViewById<View>(R.id.btn_setup_skip).setOnClickListener {
            hubViewModel.setSetupDismissed(true)
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(KEY_SETUP_DISMISSED, true).apply()
            proceedAfterSetup()
        }
        findViewById<View>(R.id.btn_setup_continue).setOnClickListener {
            hubViewModel.setSetupDismissed(true)
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putBoolean(KEY_SETUP_DISMISSED, true).apply()
            proceedAfterSetup()
        }

        btnOnboardingCancelInstall.setOnClickListener {
            installCancelledByUser = true
            installStallJob?.cancel()
            AntigravityEngine.cancelInstall()
            installJob?.cancel()
            txtOnboardingProgress.text = getString(R.string.agy_install_cancelled)
            btnOnboardingCancelInstall.visibility = View.GONE
            btnOnboardingAutoInstall.isEnabled = true
            btnOnboardingAutoInstall.alpha = 1f
            Toast.makeText(
                this@AntigravityMainActivity,
                getString(R.string.agy_toast_install_cancelled),
                Toast.LENGTH_SHORT
            ).show()
        }

        btnOnboardingAutoInstall.setOnClickListener {
            if (AntigravityEngine.isInstallRunning()) {
                Toast.makeText(this@AntigravityMainActivity, getString(R.string.agy_toast_install_running), Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            installCancelledByUser = false
            lastInstallProgressAt = System.currentTimeMillis()
            btnOnboardingAutoInstall.isEnabled = false
            btnOnboardingAutoInstall.alpha = 0.6f
            onboardingProgressBar.visibility = View.VISIBLE
            txtOnboardingProgress.visibility = View.VISIBLE
            btnOnboardingCancelInstall.visibility = View.VISIBLE
            onboardingProgressBar.progress = 5
            txtOnboardingProgress.text = getString(R.string.agy_install_starting)

            installStallJob?.cancel()
            installStallJob = lifecycleScope.launch {
                // This job starts before the installer sets its running flag.
                while (isActive && !installCancelledByUser) {
                    delay(2000L)
                    if (isFinishing || isDestroyed || installCancelledByUser) break
                    if (AntigravityEngine.isInstallRunning() &&
                        System.currentTimeMillis() - lastInstallProgressAt >= INSTALL_STALL_WARN_MS
                    ) {
                        txtOnboardingProgress.text = getString(R.string.agy_install_stalled_warning)
                    }
                }
            }

            installJob = lifecycleScope.launch {
                try {
                    val res = AntigravityEngine.installAntigravityCli(this@AntigravityMainActivity) { pct, msg ->
                        lastInstallProgressAt = System.currentTimeMillis()
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed && !installCancelledByUser) {
                                onboardingProgressBar.progress = pct
                                txtOnboardingProgress.text = msg
                            }
                        }
                    }
                    if (isFinishing || isDestroyed || installCancelledByUser) return@launch
                    res.onSuccess {
                        Toast.makeText(
                            this@AntigravityMainActivity,
                            getString(R.string.agy_toast_installed_booting),
                            Toast.LENGTH_SHORT
                        ).show()
                        bootAntigravityHub()
                    }.onFailure { err ->
                        txtOnboardingProgress.text = getString(R.string.agy_install_failed_status, err.message ?: "")
                        Toast.makeText(
                            this@AntigravityMainActivity,
                            getString(R.string.agy_toast_auto_install_failed, err.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (ce: CancellationException) {
                    if (!installCancelledByUser) throw ce
                } finally {
                    installStallJob?.cancel()
                    installStallJob = null
                    installJob = null
                    if (!isFinishing && !isDestroyed) {
                        btnOnboardingCancelInstall.visibility = View.GONE
                        btnOnboardingAutoInstall.isEnabled = true
                        btnOnboardingAutoInstall.alpha = 1f
                    }
                }
            }
        }
        findViewById<View>(R.id.btn_copy_port_cmd).setOnClickListener {
            val cmd = "pkg install -y zstd tar && tar -cf - -C /data/data/com.termux/files --exclude='./usr/var/cache/*' --exclude='./usr/tmp/*' ./usr ./home | zstd -6 -T2 -o /sdcard/Download/termux-port.tar.zst && zstd -t /sdcard/Download/termux-port.tar.zst"
            copyToClipboard("Termux Port Command", cmd)
            Toast.makeText(this, getString(R.string.agy_toast_port_cmd_copied), Toast.LENGTH_LONG).show()
        }
        btnOnboardingImport.setOnClickListener {
            promptRestoreArchive(
                progressBar = onboardingProgressBar,
                statusView = txtOnboardingProgress,
                sheetToDismiss = null
            )
        }
        findViewById<View>(R.id.btn_onboarding_remote_hub)?.setOnClickListener {
            showRemoteHubDialog()
        }
        findViewById<View>(R.id.btn_onboarding_terminal).setOnClickListener {
            showTerminalView()
        }
        btnSplashRetry.setOnClickListener {
            bootAntigravityHub()
        }
        btnSplashTerminal.setOnClickListener {
            showTerminalView()
        }
        btnSplashLogs.setOnClickListener {
            showHubLogsDialog()
        }
        val retryReconnect = View.OnClickListener { triggerManualReconnect() }
        reconnectBanner.setOnClickListener(retryReconnect)
        findViewById<View>(R.id.btn_reconnect_retry)?.setOnClickListener(retryReconnect)
    }

    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        isServiceBound = true
        termuxService = (service as TermuxService.LocalBinder).service
        if (!hubViewModel.currentState.bootstrapComplete) {
            runBootstrapSequence()
        } else if (terminalController.isVisible()) {
            terminalController.ensureSession()
        }
    }

    override fun onServiceDisconnected(name: ComponentName?) {
        isServiceBound = false
        termuxService = null
    }

    private fun runBootstrapSequence() {
        if (BuildConfig.AGY_LITE_UPDATE && !AntigravityEngine.isBootstrapReady()) {
            findViewById<View>(R.id.agy_splash_progress).visibility = View.GONE
            splashStatus.visibility = View.VISIBLE
            splashStatus.text = getString(R.string.agy_splash_lite_error)
            return
        }
        splashStatus.visibility = View.GONE
        splashStatus.text = getString(R.string.agy_splash_preparing_engine)
        TermuxInstaller.setupBootstrapIfNeeded(this) {
            if (isFinishing || isDestroyed) return@setupBootstrapIfNeeded
            hubViewModel.markBootstrapComplete()
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    AntigravityEngine.provisionBridgeAssets(this@AntigravityMainActivity)
                }
                checkPermissionsOrProceed()
            }
        }
    }

    private fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun checkPermissionsOrProceed() {
        val storageOk = hasAllFilesAccess()
        val batteryOk = isIgnoringBatteryOptimizations()
        if ((!storageOk || !batteryOk) && !hubViewModel.currentState.setupDismissed) {
            hubViewModel.showSetup()
            setSplashVisible(false)
            onboardingContainer.visibility = View.GONE
            webView.visibility = View.GONE
            floatingPill.visibility = View.GONE
            setupContainer.visibility = View.VISIBLE
            updateSetupButtons()
        } else {
            proceedAfterSetup()
        }
    }

    private fun updateSetupButtons() {
        val storageOk = hasAllFilesAccess()
        val batteryOk = isIgnoringBatteryOptimizations()
        btnGrantStorage.text = getString(if (storageOk) R.string.agy_btn_grant_storage_ok else R.string.agy_btn_grant_storage)
        btnGrantStorage.alpha = if (storageOk) 0.65f else 1.0f
        btnGrantBattery.text = getString(if (batteryOk) R.string.agy_btn_grant_battery_ok else R.string.agy_btn_grant_battery)
        btnGrantBattery.alpha = if (batteryOk) 0.65f else 1.0f
    }

    override fun onStart() {
        super.onStart()
        if (::lockController.isInitialized) {
            lockController.onHostStart()
        }
        if (::webView.isInitialized) {
            runCatching { webView.resumeTimers() }
        }
        networkMonitor?.start()
        if (hubViewModel.currentState.bootstrapComplete) {
            val serviceIntent = Intent(this, TermuxService::class.java)
            runCatching { ContextCompat.startForegroundService(this, serviceIntent) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            runCatching { webView.onResume() }
        }
        splashController?.onHostResume()
        val backgroundMs = if (lastPausedAtMs > 0L) (System.currentTimeMillis() - lastPausedAtMs).coerceAtLeast(0L) else 0L
        lastPausedAtMs = 0L
        isActivityForeground = true
        AntigravityNotifier.isActivityForeground = true
        AntigravityBackgroundController.notifyActivityForeground(true)
        pendingShortcutAction?.let { action ->
            pendingShortcutAction = null
            dispatchShortcutAction(action)
        }
        val state = hubViewModel.currentState
        if (state.bootstrapComplete && setupContainer.visibility == View.VISIBLE) {
            updateSetupButtons()
            if (hasAllFilesAccess() && isIgnoringBatteryOptimizations()) {
                proceedAfterSetup()
            }
        } else if (state.bootstrapComplete && onboardingContainer.visibility == View.VISIBLE) {
            refreshDetectedBackupBanner()
            if ((AntigravityEngine.isCustomHubMode(this) || AntigravityEngine.isAgyInstalled()) &&
                !AntigravityEngine.isInstallRunning() && !BackupRestoreEngine.isBusy()
            ) {
                bootAntigravityHub()
            }
        } else if (state.bootstrapComplete && webView.visibility == View.VISIBLE) {
            triggerHubReconnectIfNeeded(reloadIfSameUrl = false, backgroundMs = backgroundMs)
        }
    }

    private fun triggerHubReconnectIfNeeded(reloadIfSameUrl: Boolean = true, backgroundMs: Long = 0L) {
        if (BackupRestoreEngine.isBusy() || isHubRestartInFlight || !hubViewModel.tryBeginReconnect()) return
        lifecycleScope.launch {
            var reconnectedUrl: String? = null
            try {
                val customHubUrl = AntigravityEngine.getCustomHubUrl(this@AntigravityMainActivity)
                if (customHubUrl != null) {
                    val reachable = AntigravityEngine.probeHubUrl(customHubUrl)
                    if (isFinishing || isDestroyed) return@launch
                    if (reachable) {
                        reconnectedUrl = customHubUrl
                        reconnectBanner.visibility = View.GONE
                        if (webView.url.isNullOrBlank() || reloadIfSameUrl) {
                            hardResetAndLoadHubUrl(customHubUrl, clearSession = false)
                        } else if (backgroundMs >= 1500L) {
                            webView.evaluateJavascript(
                                "window.__agyNotifyHostResume && window.__agyNotifyHostResume($backgroundMs);",
                                null
                            )
                        }
                    } else {
                        txtReconnectBanner.text = getString(
                            R.string.agy_splash_remote_unreachable,
                            AntigravityEngine.extractOrigin(customHubUrl) ?: customHubUrl
                        )
                        reconnectBanner.visibility = View.VISIBLE
                    }
                    return@launch
                }

                val alive = withContext(Dispatchers.IO) { AntigravityEngine.isHubHttpReady() }
                if (alive) {
                    val captured = withContext(Dispatchers.IO) {
                        runCatching { accountManager.reconcileAccountsAfterUpdateOrRestore() }
                        accountManager.captureActiveAccount()
                    }
                    val diskEmail = captured?.email ?: withContext(Dispatchers.IO) { accountManager.getActiveEmail() }
                    val accountChanged = !diskEmail.isNullOrBlank() && lastLoadedAccountEmail != null &&
                        !diskEmail.equals(lastLoadedAccountEmail, ignoreCase = true)
                    if (accountChanged) {
                        lastLoadedAccountEmail = diskEmail
                        val targetUrl = AntigravityEngine.parseHubUrlFromLog()
                            ?: hubViewModel.currentState.currentHubUrl
                            ?: "http://localhost:${AntigravityEngine.HUB_PORT}/"
                        reconnectedUrl = targetUrl
                        hardResetAndLoadHubUrl(targetUrl, clearSession = true)
                    } else if (reconnectBanner.visibility == View.VISIBLE) {
                        reconnectBanner.visibility = View.GONE
                        val targetUrl = hubViewModel.currentState.currentHubUrl ?: AntigravityEngine.parseHubUrlFromLog()
                        if ((webView.url.isNullOrBlank() || reloadIfSameUrl) && targetUrl != null) {
                            hardResetAndLoadHubUrl(targetUrl, clearSession = false)
                        }
                    } else if (backgroundMs >= 1500L && AntigravityFileHelper.isTrustedHubUri(webView.url)) {
                        webView.evaluateJavascript(
                            "window.__agyNotifyHostResume && window.__agyNotifyHostResume($backgroundMs);",
                            null
                        )
                    }
                } else if (AntigravityEngine.isAgyInstalled()) {
                    txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_default)
                    reconnectBanner.visibility = View.VISIBLE
                    AntigravityEngine.startHubAndBridge(this@AntigravityMainActivity)
                    val newUrl = AntigravityEngine.pollForHubUrl(12000L) { oauthUrl ->
                        openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                    }
                    if (isFinishing || isDestroyed) return@launch
                    if (newUrl != null) {
                        reconnectedUrl = newUrl
                        reconnectBanner.visibility = View.GONE
                        hardResetAndLoadHubUrl(newUrl, clearSession = false)
                    } else {
                        txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_offline)
                    }
                }
            } finally {
                hubViewModel.finishReconnect(reconnectedUrl)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (::webView.isInitialized) {
            runCatching { webView.onPause() }
        }
        splashController?.onHostPause()
        lastPausedAtMs = System.currentTimeMillis()
        isActivityForeground = false
        AntigravityNotifier.isActivityForeground = false
        AntigravityBackgroundController.notifyActivityForeground(false)
    }

    override fun onStop() {
        super.onStop()
        if (::lockController.isInitialized) {
            lockController.onHostStop(isChangingConfigurations)
        }
        if (::webView.isInitialized && !isChangingConfigurations && !AntigravityBackgroundController.isAgentBusy()) {
            runCatching { webView.pauseTimers() }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::webView.isInitialized) return
        if (AntigravityMemoryHelper.shouldFreeWebViewMemory(level)) {
            @Suppress("DEPRECATION")
            runCatching { webView.freeMemory() }
        }
        if (AntigravityMemoryHelper.shouldClearWebViewCache(level)) {
            runCatching { webView.clearCache(false) }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val action = AntigravityKeyboardHandler.resolveShortcut(
                keyCode = event.keyCode,
                isCtrlPressed = event.isCtrlPressed,
                isAltPressed = event.isAltPressed,
                isShiftPressed = event.isShiftPressed,
                terminalVisible = ::terminalController.isInitialized && terminalController.isVisible()
            )
            if (action != null) {
                when (action) {
                    AntigravityKeyboardHandler.ShortcutAction.OPEN_CONTROLS -> {
                        if (::controlSheetController.isInitialized) showControlCenter()
                    }
                    AntigravityKeyboardHandler.ShortcutAction.TOGGLE_TERMINAL -> {
                        if (::terminalController.isInitialized) {
                            if (terminalController.isVisible()) hideTerminalView() else showTerminalView()
                        }
                    }
                    AntigravityKeyboardHandler.ShortcutAction.RELOAD_UI -> {
                        val url = AntigravityEngine.getCustomHubUrl(this)
                            ?: hubViewModel.currentState.currentHubUrl
                            ?: AntigravityEngine.parseHubUrlFromLog()
                        if (url != null) webView.loadUrl(url) else bootAntigravityHub()
                    }
                    AntigravityKeyboardHandler.ShortcutAction.ZOOM_IN,
                    AntigravityKeyboardHandler.ShortcutAction.ZOOM_OUT,
                    AntigravityKeyboardHandler.ShortcutAction.ZOOM_RESET -> {
                        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        val cur = prefs.getInt(KEY_WEBVIEW_TEXT_ZOOM, 100)
                        val next = when (action) {
                            AntigravityKeyboardHandler.ShortcutAction.ZOOM_IN -> (cur + 10).coerceIn(75, 150)
                            AntigravityKeyboardHandler.ShortcutAction.ZOOM_OUT -> (cur - 10).coerceIn(75, 150)
                            else -> 100
                        }
                        prefs.edit().putInt(KEY_WEBVIEW_TEXT_ZOOM, next).apply()
                        webView.settings.textZoom = next
                    }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun dispatchShortcutAction(action: String?) {
        when (action) {
            ACTION_SHORTCUT_TERMINAL -> if (::terminalController.isInitialized) showTerminalView()
            ACTION_SHORTCUT_REMOTE_HUB -> if (::remoteHubController.isInitialized) remoteHubController.show()
            ACTION_SHORTCUT_CONTROLS -> if (::controlSheetController.isInitialized) showControlCenter()
            ACTION_SHORTCUT_RESTART_HUB -> {
                if (!isHubRestartInFlight && !hubViewModel.currentState.isSwitchingAccount) {
                    isHubRestartInFlight = true
                    lifecycleScope.launch {
                        try {
                            val newUrl = AntigravityEngine.restartHub(this@AntigravityMainActivity) { oauthUrl ->
                                openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                            }
                            if (newUrl != null && !isFinishing && !isDestroyed) {
                                hubViewModel.setCurrentHubUrl(newUrl)
                                hardResetAndLoadHubUrl(newUrl, clearSession = false)
                            }
                        } finally {
                            isHubRestartInFlight = false
                        }
                    }
                }
            }
            ACTION_SHORTCUT_TOGGLE_PROXY -> toggleProxyQuickAction()
        }
    }

    private fun toggleProxyQuickAction() {
        if (AntigravityProxyManager.isRunning()) {
            AntigravityProxyManager.setEnabled(this, false)
            AntigravityProxyManager.stop(this)
            Toast.makeText(this, getString(R.string.agy_proxy_toast_stopped), Toast.LENGTH_SHORT).show()
            if (AntigravityProxyManager.getRoutingScope(this).hubEnabled) {
                restartHubAfterProxyToggle()
            }
            return
        }
        if (!AntigravityProxyManager.isCoreInstalled() || AntigravityProxyManager.listProfiles(this).isEmpty()) {
            if (::controlSheetController.isInitialized) showControlCenter()
            return
        }
        AntigravityProxyManager.setEnabled(this, true)
        lifecycleScope.launch {
            val res = AntigravityProxyManager.startWithFailover(this@AntigravityMainActivity)
            if (res.isSuccess) {
                val p = AntigravityProxyManager.getActiveProfile(this@AntigravityMainActivity)
                Toast.makeText(
                    this@AntigravityMainActivity,
                    getString(R.string.agy_proxy_toast_started) + (p?.let { " (${it.name})" } ?: ""),
                    Toast.LENGTH_SHORT
                ).show()
                if (AntigravityProxyManager.getRoutingScope(this@AntigravityMainActivity).hubEnabled) {
                    restartHubAfterProxyToggle()
                }
            } else {
                AntigravityProxyManager.setEnabled(this@AntigravityMainActivity, false)
                Toast.makeText(
                    this@AntigravityMainActivity,
                    getString(R.string.agy_proxy_toast_failed, res.exceptionOrNull()?.message ?: "unknown"),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun restartHubAfterProxyToggle() {
        val customUrl = AntigravityEngine.getCustomHubUrl(this)
        if (customUrl != null || isHubRestartInFlight || hubViewModel.currentState.isSwitchingAccount) return
        isHubRestartInFlight = true
        txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_restarting)
        reconnectBanner.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val newUrl = AntigravityEngine.restartHub(this@AntigravityMainActivity) { oauthUrl ->
                    openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                }
                if (newUrl != null && !isFinishing && !isDestroyed) {
                    hubViewModel.setCurrentHubUrl(newUrl)
                    hardResetAndLoadHubUrl(newUrl, clearSession = false)
                }
            } finally {
                isHubRestartInFlight = false
                if (!isFinishing && !isDestroyed) reconnectBanner.visibility = View.GONE
            }
        }
    }

    private fun openFontStudioDialog() {
        if (isFinishing || isDestroyed) return
        FontStudioDialog.show(this) {
            applyTypographyLive()
        }
    }

    private fun openCustomApiDialog() {
        if (isFinishing || isDestroyed) return
        CustomApiDialog.show(this) {
            applyCustomApiConfigAndRestartHub()
        }
    }

    private fun applyCustomApiConfigAndRestartHub() {
        AntigravityCustomApiStore.syncAgySettingsFile(this)
        AntigravityBackgroundController.syncCustomApiBridge(this)
        val customUrl = AntigravityEngine.getCustomHubUrl(this)
        if (customUrl != null || isHubRestartInFlight || hubViewModel.currentState.isSwitchingAccount) return
        if (AntigravityCustomApiStore.isActiveAndConfigured(this)) {
            lifecycleScope.launch {
                val ready = withContext(Dispatchers.IO) {
                    var waited = 0L
                    while (waited < 1500L && !AntigravityEngine.isPortOpen(AntigravityCustomApiStore.BRIDGE_PORT, 80)) {
                        delay(50L)
                        waited += 50L
                    }
                    AntigravityEngine.isPortOpen(AntigravityCustomApiStore.BRIDGE_PORT, 150)
                }
                if (isFinishing || isDestroyed) return@launch
                if (ready) {
                    val uiUrl = AntigravityCustomApiStore.buildCustomApiUiUrl()
                    hubViewModel.setCurrentHubUrl(uiUrl)
                    onboardingContainer.visibility = View.GONE
                    setupContainer.visibility = View.GONE
                    setSplashVisible(false)
                    splashActions.visibility = View.GONE
                    webView.visibility = View.VISIBLE
                    if (!terminalController.isVisible()) pillController.setVisible(true)
                    hardResetAndLoadHubUrl(uiUrl, clearSession = false)
                }
            }
            return
        }
        if (!AntigravityEngine.isBootstrapReady() || !AntigravityEngine.isAgyInstalled()) return
        isHubRestartInFlight = true
        txtReconnectBanner.text = getString(R.string.agy_reconnect_banner_restarting)
        reconnectBanner.visibility = View.VISIBLE
        lifecycleScope.launch {
            try {
                val newUrl = AntigravityEngine.restartHub(this@AntigravityMainActivity) { oauthUrl ->
                    openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                }
                if (newUrl != null && !isFinishing && !isDestroyed) {
                    hubViewModel.setCurrentHubUrl(newUrl)
                    setSplashVisible(false)
                    webView.visibility = View.VISIBLE
                    if (!terminalController.isVisible()) pillController.setVisible(true)
                    hardResetAndLoadHubUrl(newUrl, clearSession = false)
                }
            } finally {
                isHubRestartInFlight = false
                if (!isFinishing && !isDestroyed) reconnectBanner.visibility = View.GONE
            }
        }
    }

    private fun openWorkspaceFileBrowser() {
        if (isFinishing || isDestroyed) return
        WorkspaceFileBrowserDialog.show(
            context = this,
            callbacks = object : WorkspaceFileBrowserDialog.Callbacks {
                override fun onOpenInTerminal(dir: File) {
                    if (::terminalController.isInitialized) {
                        terminalController.openDirectory(dir)
                    }
                }
                override fun onInsertToChat(text: String) = insertTextIntoChatComposer(text)
                override fun onCopyText(label: String, text: String) = copyToClipboard(label, text)
                override fun onOpenSystemFilesApp() = openSystemFilesApp()
            }
        )
    }

    private fun showQuickActionsMenu() {
        if (isFinishing || isDestroyed) return
        CommandPaletteDialog.show(
            context = this,
            callbacks = object : CommandPaletteDialog.Callbacks {
                override fun onOpenControlCenter() = showControlCenter()
                override fun onToggleTerminal() {
                    if (::terminalController.isInitialized) {
                        if (terminalController.isVisible()) hideTerminalView() else showTerminalView()
                    }
                }
                override fun onOpenFileBrowser() = openWorkspaceFileBrowser()
                override fun onOpenFontStudio() = openFontStudioDialog()
                override fun onOpenCustomApi() = openCustomApiDialog()
                override fun onOpenLiveLogs() = showHubLogsDialog(0)
                override fun onOpenEndpointSwitcher() {
                    if (::remoteHubController.isInitialized) remoteHubController.showQuickEndpointSwitcher()
                }
                override fun onToggleProxy() = toggleProxyQuickAction()
                override fun onSwitchProxyNode() {
                    val profiles = AntigravityProxyManager.listProfiles(this@AntigravityMainActivity)
                    if (profiles.isEmpty()) {
                        showControlCenter()
                        return
                    }
                    val activeId = AntigravityProxyManager.getActiveProfileId(this@AntigravityMainActivity)
                    val curIdx = profiles.indexOfFirst { it.id == activeId }.coerceAtLeast(-1)
                    val labels = profiles.map { p ->
                        val ms = if (p.lastLatencyMs > 0L) " · ${p.lastLatencyMs}ms" else ""
                        "${p.name} (${p.protocol.uppercase()}$ms)"
                    }.toTypedArray()
                    AntigravityDialogHelper.showChoiceDialog(
                        context = this@AntigravityMainActivity,
                        title = getString(R.string.agy_palette_switch_proxy),
                        items = labels,
                        selectedIndex = curIdx
                    ) { idx ->
                        val chosen = profiles[idx]
                        AntigravityProxyManager.setActiveProfileId(this@AntigravityMainActivity, chosen.id)
                        if (AntigravityProxyManager.isCoreInstalled()) {
                            AntigravityProxyManager.setEnabled(this@AntigravityMainActivity, true)
                            lifecycleScope.launch {
                                val res = AntigravityProxyManager.start(this@AntigravityMainActivity, chosen)
                                if (res.isSuccess) {
                                    Toast.makeText(
                                        this@AntigravityMainActivity,
                                        getString(R.string.agy_proxy_toast_failover, chosen.name),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                }
                override fun onSwitchAccount() {
                    val accounts = accountManager.listAccounts()
                    if (accounts.size >= 2) {
                        val activeId = accounts.firstOrNull { it.isActive }?.id
                        val activeIdx = accounts.indexOfFirst { it.id == activeId }.coerceAtLeast(-1)
                        val labels = accounts.map { it.displayTitle() }.toTypedArray()
                        AntigravityDialogHelper.showChoiceDialog(
                            context = this@AntigravityMainActivity,
                            title = getString(R.string.agy_quick_action_switch_account),
                            items = labels,
                            selectedIndex = activeIdx
                        ) { idx ->
                            val target = accounts[idx]
                            if (target.id != activeId) switchAccountNow(target)
                        }
                    } else {
                        startAddAccountFlow()
                    }
                }
                override fun onInsertPromptSnippet(promptText: String) = insertTextIntoChatComposer(promptText)
                override fun onReloadWebView() {
                    if (webView.visibility == View.VISIBLE) webView.reload()
                }
                override fun onRestartHub() {
                    bootAntigravityHub()
                }
                override fun onLockNow() {
                    if (::lockController.isInitialized) lockController.lockNow()
                }
            }
        )
    }

    private fun requestAllFilesPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }.onFailure {
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ),
                101
            )
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimizationExclusion() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    private fun proceedAfterSetup() {
        setupContainer.visibility = View.GONE
        if (AntigravityEngine.isCustomHubMode(this) ||
            AntigravityCustomApiStore.isActiveAndConfigured(this) ||
            AntigravityEngine.isAgyInstalled()
        ) {
            bootAntigravityHub()
        } else {
            showOnboardingScreen()
        }
    }

    private fun setSplashVisible(visible: Boolean) {
        if (::splashContainer.isInitialized) {
            splashContainer.visibility = if (visible) View.VISIBLE else View.GONE
        }
        splashController?.onVisibilityChanged(visible)
    }

    private fun showOnboardingScreen() {
        hubViewModel.showOnboarding()
        isHeaderControlsMounted = false
        setSplashVisible(false)
        setupContainer.visibility = View.GONE
        webView.visibility = View.GONE
        floatingPill.visibility = View.GONE
        btnOnboardingCancelInstall.visibility = View.GONE
        onboardingContainer.visibility = View.VISIBLE
        refreshDetectedBackupBanner()
    }

    private fun refreshDetectedBackupBanner() {
        backupBannerJob?.cancel()
        backupBannerJob = lifecycleScope.launch {
            val message = withContext(Dispatchers.IO) {
                val master = BackupRestoreEngine.getDefaultMasterBackupFile()
                val file = master.takeIf { it.isFile } ?: BackupRestoreEngine.findDownloadBackups().firstOrNull()
                    ?: return@withContext null
                val label = if (file == master) R.string.agy_detected_master_backup else R.string.agy_detected_backup
                getString(label, file.name, file.length() / (1024.0 * 1024.0))
            }
            txtDetectedBackup.visibility = if (message == null) View.GONE else View.VISIBLE
            txtDetectedBackup.text = message
        }
    }

    private fun bootAntigravityHub() {
        // A recreated Activity must wait for the old Activity to finish rollback.
        if (hubViewModel.currentState.isSwitchingAccount) {
            lifecycleScope.launch {
                hubViewModel.uiState.first { !it.isSwitchingAccount }
                if (!isFinishing && !isDestroyed) bootAntigravityHub()
            }
            return
        }
        if (!hubViewModel.tryBeginBoot()) return
        onboardingContainer.visibility = View.GONE
        setupContainer.visibility = View.GONE
        setSplashVisible(true)
        splashActions.visibility = View.GONE
        splashStatus.visibility = View.GONE
        splashStatus.text = getString(R.string.agy_splash_starting_hub)

        lifecycleScope.launch {
            AntigravityEngine.externalUrlHandlerActive = true
            var resolvedHubUrl: String? = null
            try {
                if (AntigravityProxyManager.isEnabled(this@AntigravityMainActivity) &&
                    !AntigravityProxyManager.isRunning() &&
                    AntigravityProxyManager.isCoreInstalled() &&
                    AntigravityProxyManager.getActiveProfile(this@AntigravityMainActivity) != null
                ) {
                    if (AntigravityProxyManager.getRoutingScope(this@AntigravityMainActivity).hubEnabled) {
                        AntigravityProxyManager.startWithFailover(this@AntigravityMainActivity)
                    } else {
                        launch { AntigravityProxyManager.startWithFailover(this@AntigravityMainActivity) }
                    }
                } else {
                    AntigravityProxyManager.applyWebViewProxy(this@AntigravityMainActivity)
                }
                val customHubUrl = AntigravityEngine.syncCustomHubOrigin(this@AntigravityMainActivity)
                val hubUrl = if (customHubUrl != null) {
                    val label = AntigravityEngine.extractOrigin(customHubUrl) ?: customHubUrl
                    splashStatus.text = getString(R.string.agy_splash_connecting_remote, label)
                    if (AntigravityEngine.probeHubUrl(customHubUrl, timeoutMs = 4000)) {
                        customHubUrl
                    } else {
                        null
                    }
                } else if (AntigravityCustomApiStore.isActiveAndConfigured(this@AntigravityMainActivity)) {
                    withContext(Dispatchers.IO) {
                        AntigravityCustomApiStore.syncAgySettingsFile(this@AntigravityMainActivity)
                        AntigravityBackgroundController.syncCustomApiBridge(this@AntigravityMainActivity)
                        var waited = 0L
                        while (waited < 1500L && !AntigravityEngine.isPortOpen(AntigravityCustomApiStore.BRIDGE_PORT, 80)) {
                            delay(50L)
                            waited += 50L
                        }
                        if (AntigravityEngine.isPortOpen(AntigravityCustomApiStore.BRIDGE_PORT, 150)) {
                            AntigravityCustomApiStore.buildCustomApiUiUrl()
                        } else {
                            null
                        }
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        runCatching { accountManager.reconcileAccountsAfterUpdateOrRestore() }
                    }
                    AntigravityEngine.startHubAndBridge(this@AntigravityMainActivity)
                    AntigravityEngine.pollForHubUrl(20000L) { oauthUrl ->
                        openOAuthUrlOnUi(oauthUrl, splashStatus)
                    }
                }
                if (isFinishing || isDestroyed) return@launch
                resolvedHubUrl = hubUrl
                if (hubUrl != null) {
                    isHeaderControlsMounted = false
                    setSplashVisible(false)
                    splashActions.visibility = View.GONE
                    webView.visibility = View.VISIBLE
                    if (!terminalController.isVisible()) {
                        pillController.setVisible(true)
                    }
                    webView.loadUrl(hubUrl)
                    maybeCheckLaunchUpdatesAfterReady()
                    if (pendingTerminalRestore) {
                        pendingTerminalRestore = false
                        showTerminalView()
                    }
                } else {
                    isHeaderControlsMounted = false
                    val customHubUrl = AntigravityEngine.getCustomHubUrl(this@AntigravityMainActivity)
                    splashStatus.text = if (customHubUrl != null) {
                        getString(R.string.agy_splash_remote_unreachable, AntigravityEngine.extractOrigin(customHubUrl) ?: customHubUrl)
                    } else {
                        getString(R.string.agy_splash_hub_timeout)
                    }
                    splashStatus.visibility = View.VISIBLE
                    splashActions.visibility = View.VISIBLE
                    pillController.setVisible(true)
                    maybeCheckLaunchUpdatesAfterReady()
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_hub_timeout),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                AntigravityEngine.externalUrlHandlerActive = false
                hubViewModel.finishBoot(resolvedHubUrl)
            }
        }
    }

    private fun showTerminalView() {
        terminalController.show()
        pillController.setVisible(false)
    }

    private fun hideTerminalView() {
        terminalController.hide()
        if (webView.visibility == View.VISIBLE) {
            pillController.setVisible(isFloatingPillModeEnabled() || !isHeaderControlsMounted)
        } else if (AntigravityEngine.isCustomHubMode(this) || AntigravityEngine.isAgyInstalled()) {
            bootAntigravityHub()
        } else {
            showOnboardingScreen()
        }
    }

    private fun showRemoteHubDialog() {
        remoteHubController.show()
    }

    private fun triggerManualReconnect() {
        Toast.makeText(this, getString(R.string.agy_reconnect_banner_default), Toast.LENGTH_SHORT).show()
        networkMonitor?.triggerManualRetry() ?: triggerHubReconnectIfNeeded(reloadIfSameUrl = true)
    }

    private fun restoreReconnectBannerClickListener() {
        reconnectBanner.setOnClickListener { triggerManualReconnect() }
    }

    private fun openSystemFilesApp() {
        val authority = "${BuildConfig.APPLICATION_ID}.documents"
        val rootUri = DocumentsContract.buildRootUri(authority, TermuxConstants.TERMUX_HOME_DIR_PATH)
        val rootMimeType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            DocumentsContract.Root.MIME_TYPE_ITEM
        } else {
            "vnd.android.document/root"
        }
        val intents = listOf(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(rootUri, rootMimeType)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Intent.ACTION_VIEW, DocumentsContract.buildRootsUri(authority)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        for (intent in intents) {
            if (runCatching { startActivity(intent) }.isSuccess) return
        }
        Toast.makeText(this, getString(R.string.agy_toast_no_file_manager), Toast.LENGTH_LONG).show()
    }

    private fun showHubLogsDialog(initialTab: Int = 0) {
        if (isFinishing || isDestroyed) return
        LiveLogsDialog.show(
            activity = this,
            initialTab = initialTab,
            onCopyText = { label, text -> copyToClipboard(label, text) }
        )
    }

    private fun exportRedactedDiagnostics() {
        lifecycleScope.launch {
            val fileResult = withContext(Dispatchers.IO) {
                runCatching {
                    val snapshot = runCatching {
                        AntigravityResourceMonitor.capture(
                            this@AntigravityMainActivity,
                            termuxService?.isWakeLockHeld() == true
                        )
                    }.getOrNull()
                    val report = AntigravityEngine.buildDiagnosticsReport(this@AntigravityMainActivity, snapshot)
                    val dir = File(cacheDir, "diagnostics")
                    if (!dir.exists()) dir.mkdirs()
                    dir.listFiles()?.forEach { old -> runCatching { old.delete() } }
                    val outFile = File(dir, "antigravity-diagnostics-${System.currentTimeMillis()}.txt")
                    outFile.writeText(report, Charsets.UTF_8)
                    outFile
                }
            }
            if (isFinishing || isDestroyed) return@launch
            fileResult.onSuccess { outFile ->
                if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                val uri = FileProvider.getUriForFile(
                    this@AntigravityMainActivity,
                    "${BuildConfig.APPLICATION_ID}.fileprovider",
                    outFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Antigravity Diagnostics (Redacted)")
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    startActivity(Intent.createChooser(shareIntent, getString(R.string.agy_btn_export_diagnostics)))
                }.onFailure {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_diagnostics_export_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }.onFailure {
                Toast.makeText(
                    this@AntigravityMainActivity,
                    getString(R.string.agy_toast_diagnostics_export_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private suspend fun clearWebViewSessionData() {
        withContext(Dispatchers.Main) {
            runCatching { WebStorage.getInstance().deleteAllData() }
        }
        suspendCancellableCoroutine<Unit> { cont ->
            runOnUiThread {
                runCatching {
                    val cm = CookieManager.getInstance()
                    cm.removeAllCookies {
                        runCatching { cm.flush() }
                        if (cont.isActive) cont.resume(Unit)
                    }
                }.onFailure {
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    /**
     * Forces a true full-document reload in Chromium WebView even when only the `#t=` hash
     * fragment changes on the same origin. Navigating through `about:blank` first unmounts
     * the previous React SPA so it cannot re-persist stale localStorage/cookies during switch.
     */
    private suspend fun hardResetAndLoadHubUrl(targetUrl: String, clearSession: Boolean = true) {
        withContext(Dispatchers.Main) {
            if (isFinishing || isDestroyed) return@withContext
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
            }
        }
        kotlinx.coroutines.delay(120L)
        if (clearSession) {
            clearWebViewSessionData()
        }
        withContext(Dispatchers.Main) {
            if (isFinishing || isDestroyed) return@withContext
            runCatching {
                webView.clearCache(true)
                webView.clearHistory()
            }
            currentTrustedHubUrl = null
            isHeaderControlsMounted = false
            webView.loadUrl(targetUrl)
        }
    }

    private suspend fun performAccountSwitch(
        target: AccountProfile,
        autoReason: String? = null,
        alreadySwitched: Boolean = false
    ): String? {
        val switched = if (alreadySwitched) {
            target
        } else {
            // Stop the Hub before swapping OAuth files so a shutting-down Hub cannot clobber them
            AntigravityEngine.stopBackgroundProcessesSuspend()
            withContext(Dispatchers.IO) {
                try {
                    accountManager.switchToAccount(target.id, clearCooldown = autoReason == null)
                } catch (_: java.io.IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            }
        }
        if (switched == null) {
            reconnectBanner.visibility = View.GONE
            Toast.makeText(
                this@AntigravityMainActivity,
                getString(R.string.agy_toast_cred_load_failed, target.email),
                Toast.LENGTH_LONG
            ).show()
            // A rejected switch still needs to bring the stopped Hub back online.
            val previousUrl = AntigravityEngine.restartHub(applicationContext, skipStop = true)
            if (previousUrl != null) hardResetAndLoadHubUrl(previousUrl, clearSession = false)
            return previousUrl
        }
        val newUrl = AntigravityEngine.restartHub(
            context = this@AntigravityMainActivity,
            skipStop = !alreadySwitched
        ) { oauthUrl ->
            openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
        }
        if (newUrl != null) {
            lastLoadedAccountEmail = switched.email
            isHeaderControlsMounted = false
            setSplashVisible(false)
            webView.visibility = View.VISIBLE
            if (!terminalController.isVisible()) pillController.setVisible(true)
            hardResetAndLoadHubUrl(newUrl, clearSession = true)
            val msg = if (autoReason != null) {
                getString(R.string.agy_toast_auto_switched, switched.email)
            } else {
                getString(R.string.agy_toast_switched_account, switched.email)
            }
            Toast.makeText(this@AntigravityMainActivity, msg, Toast.LENGTH_LONG).show()
            if (autoReason != null) {
                showAgentDoneNotification(getString(R.string.agy_notif_auto_switched_title), msg, force = true)
            }
        } else {
            reconnectBanner.visibility = View.GONE
            Toast.makeText(
                this@AntigravityMainActivity,
                getString(R.string.agy_toast_switched_hub_failed),
                Toast.LENGTH_LONG
            ).show()
        }
        return newUrl
    }

    private fun switchAccountNow(
        target: AccountProfile,
        autoReason: String? = null,
        alreadySwitched: Boolean = false
    ) {
        if (!beginLocalAccountChange()) return
        val bannerMsg = if (autoReason != null) {
            getString(R.string.agy_banner_switching_quota, target.email)
        } else {
            getString(R.string.agy_banner_switching_account, target.email)
        }
        txtReconnectBanner.text = bannerMsg
        reconnectBanner.visibility = View.VISIBLE

        lifecycleScope.launch {
            var newUrl: String? = null
            try {
                newUrl = performAccountSwitch(target, autoReason, alreadySwitched)
            } finally {
                reconnectBanner.visibility = View.GONE
                hubViewModel.finishAccountSwitch(newUrl)
            }
        }
    }

    private fun showControlCenter() {
        if (::lockController.isInitialized && lockController.isLocked()) return
        if (hubViewModel.currentState.isSwitchingAccount) {
            Toast.makeText(this, R.string.agy_account_busy, Toast.LENGTH_SHORT).show()
            return
        }
        controlSheetController.show()
    }

    private fun beginLocalAccountChange(): Boolean {
        val message = when {
            AntigravityEngine.isCustomHubMode(this) -> R.string.agy_account_local_only
            isHubRestartInFlight || BackupRestoreEngine.isBusy() || AntigravityEngine.isInstallRunning() ||
                !hubViewModel.tryBeginAccountSwitch() -> R.string.agy_account_busy
            else -> return true
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun startAddAccountFlow() {
        if (!beginLocalAccountChange()) return
        lifecycleScope.launch {
            var resolvedUrl: String? = null
            var recoveryFailed = false
            var openedBeforeSignIn = false
            var message = getString(R.string.agy_account_retry)
            txtReconnectBanner.setText(R.string.agy_account_waiting)
            reconnectBanner.visibility = View.VISIBLE
            val job = coroutineContext[Job]
            reconnectBanner.setOnClickListener { job?.cancel() }
            try {
                val added = AccountAddition(accountManager).run(
                    stopHub = { AntigravityEngine.stopBackgroundProcessesSuspend() },
                    openSignIn = {
                        val url = AntigravityEngine.restartHub(applicationContext, skipStop = true) {
                            openOAuthUrlOnUi(it, allowWhenCustomApi = true)
                        }
                        if (url != null && !isFinishing && !isDestroyed) {
                            openedBeforeSignIn = withContext(Dispatchers.IO) { accountManager.getActiveEmail() == null }
                            isHeaderControlsMounted = false
                            setSplashVisible(false)
                            webView.visibility = View.VISIBLE
                            if (!terminalController.isVisible()) pillController.setVisible(true)
                            hardResetAndLoadHubUrl(url, clearSession = true)
                        }
                        url
                    },
                    onSaving = {
                        reconnectBanner.setOnClickListener(null)
                        txtReconnectBanner.setText(R.string.agy_account_saving)
                    },
                    recover = { restored ->
                        reconnectBanner.setOnClickListener(null)
                        txtReconnectBanner.setText(R.string.agy_splash_starting_hub)
                        recoveryFailed = !restored
                        resolvedUrl = runCatching { AntigravityEngine.restartHub(applicationContext) }.getOrNull()
                        val url = resolvedUrl
                        if (url == null) recoveryFailed = true
                        else if (!isFinishing && !isDestroyed) hardResetAndLoadHubUrl(url, clearSession = true)
                    }
                )
                if (added != null) {
                    resolvedUrl = added.url
                    lastLoadedAccountEmail = added.profile.email
                    if (openedBeforeSignIn && !isFinishing && !isDestroyed) {
                        // Refresh the sign-in page once the browser has returned.
                        webView.reload()
                    }
                    message = getString(
                        if (added.alreadySaved) R.string.agy_account_existing else R.string.agy_account_added,
                        added.profile.email
                    )
                }
            } catch (cancelled: CancellationException) {
                message = getString(R.string.agy_toast_signin_cancelled)
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.w("AntigravityMain", "Add account failed", e)
                message = getString(R.string.agy_account_save_failed)
            } finally {
                hubViewModel.finishAccountSwitch(resolvedUrl)
                restoreReconnectBannerClickListener()
                reconnectBanner.visibility = View.GONE
                if (!isFinishing && !isDestroyed) {
                    if (recoveryFailed) message = getString(R.string.agy_account_recovery_failed)
                    Toast.makeText(this@AntigravityMainActivity, message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showRegionBypassDisclaimerDialog(onCancel: () -> Unit) {
        val b = AntigravityDialogHelper.builder(this)
            .setTitle(R.string.agy_dialog_region_bypass_title)
            .setMessage(R.string.agy_dialog_region_bypass_msg)
            .setPositiveButton(R.string.agy_dialog_region_bypass_btn) { _, _ ->
                toggleRegionBypassAndRestart(true)
            }
            .setNegativeButton(R.string.agy_btn_cancel) { _, _ ->
                onCancel()
            }
            .setOnCancelListener {
                onCancel()
            }
        AntigravityDialogHelper.showThemed(b, this)
    }

    private fun toggleRegionBypassAndRestart(enabled: Boolean) {
        if (isHubRestartInFlight || hubViewModel.currentState.isSwitchingAccount) return
        isHubRestartInFlight = true
        txtReconnectBanner.text = getString(
            if (enabled) R.string.agy_banner_region_applying else R.string.agy_banner_region_reverting
        )
        reconnectBanner.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                AntigravityEngine.stopBackgroundProcessesSuspend()
                val patched = AntigravityEngine.applyRegionEligibilityPatch(enabled)
                AntigravityEngine.setRegionBypassEnabled(this@AntigravityMainActivity, enabled)
                val newUrl = AntigravityEngine.restartHub(this@AntigravityMainActivity, skipStop = true) { oauthUrl ->
                    openOAuthUrlOnUi(oauthUrl, txtReconnectBanner)
                }
                if (isFinishing || isDestroyed) return@launch
                if (newUrl != null) {
                    hubViewModel.setCurrentHubUrl(newUrl)
                    reconnectBanner.visibility = View.GONE
                    webView.loadUrl(newUrl)
                    val msgRes = when {
                        enabled && patched -> R.string.agy_toast_region_enabled
                        enabled -> R.string.agy_toast_region_saved
                        else -> R.string.agy_toast_region_disabled
                    }
                    Toast.makeText(this@AntigravityMainActivity, getString(msgRes), Toast.LENGTH_LONG).show()
                } else {
                    reconnectBanner.visibility = View.GONE
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_hub_restart_logs),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                isHubRestartInFlight = false
            }
        }
    }

    private fun handleRegionBlockedSignal(reason: String?, isIpBlock: Boolean) {
        val now = System.currentTimeMillis()
        if (isFinishing || isDestroyed || isRegionDialogShowing || now - lastRegionPromptAt < 15_000L) return
        lastRegionPromptAt = now
        isRegionDialogShowing = true

        val alreadyEnabled = AntigravityEngine.isRegionBypassEnabled(this)
        val builder = AntigravityDialogHelper.builder(this)
            .setOnDismissListener { isRegionDialogShowing = false }

        if (!alreadyEnabled && !isIpBlock) {
            builder
                .setTitle(R.string.agy_dialog_region_unsupported_title)
                .setMessage(R.string.agy_dialog_region_unsupported_offer_msg)
                .setPositiveButton(R.string.agy_dialog_region_enable_restart_btn) { _, _ ->
                    showRegionBypassDisclaimerDialog(onCancel = {})
                }
                .setNegativeButton(R.string.agy_btn_dismiss, null)
        } else if (isIpBlock) {
            builder
                .setTitle(R.string.agy_dialog_region_ip_title)
                .setMessage(R.string.agy_dialog_region_ip_msg)
                .setPositiveButton(R.string.agy_btn_ok, null)
        } else {
            builder
                .setTitle(R.string.agy_dialog_region_unsupported_title)
                .setMessage(R.string.agy_dialog_region_unsupported_msg)
                .setPositiveButton(R.string.agy_btn_ok, null)
        }
        AntigravityDialogHelper.showThemed(builder, this)
    }

    private fun startInAppUpdateFlow(info: UpdateReleaseInfo) {
        val palette = AntigravityDialogHelper.resolvePalette(this)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 4)
        }
        val statusView = TextView(this).apply {
            text = getString(R.string.agy_updating_preparing)
            textSize = 13f
            setTextColor(palette.textSecondary)
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = false
            progressTintList = android.content.res.ColorStateList.valueOf(palette.accentColor)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (12 * resources.displayMetrics.density).toInt()
            }
            layoutParams = lp
        }
        container.addView(statusView)
        container.addView(progressBar)

        var downloadJob: kotlinx.coroutines.Job? = null
        val dlg = AntigravityDialogHelper.builder(this)
            .setTitle(getString(R.string.agy_dialog_updating_title, info.tagName))
            .setView(container)
            .setNegativeButton(R.string.agy_btn_cancel) { _, _ ->
                downloadJob?.cancel()
            }
            .create()
        dlg.setCanceledOnTouchOutside(false)
        dlg.setOnCancelListener {
            downloadJob?.cancel()
        }
        dlg.setOnShowListener { AntigravityDialogHelper.applyTheme(dlg, this) }
        dlg.show()

        downloadJob = lifecycleScope.launch {
            val result = InAppUpdater.downloadAndVerifyApk(this@AntigravityMainActivity, info) { pct, msg ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && dlg.isShowing) {
                        progressBar.isIndeterminate = (pct == 0 && msg.startsWith("Downloading") && !msg.contains("%"))
                        progressBar.progress = pct
                        statusView.text = msg
                    }
                }
            }
            if (isFinishing || isDestroyed) return@launch
            if (dlg.isShowing) dlg.dismiss()
            result.onSuccess { apkFile ->
                launchApkInstallerOrRequestPermission(apkFile)
            }.onFailure { err ->
                if (err !is kotlinx.coroutines.CancellationException) {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_update_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun launchApkInstallerOrRequestPermission(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ShizukuHelper.isRishAvailable(this)) {
            Toast.makeText(this, getString(R.string.agy_toast_shizuku_installing), Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                val res = ShizukuHelper.installApkSilently(this@AntigravityMainActivity, apkFile)
                if (isFinishing || isDestroyed) return@launch
                res.onSuccess {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_shizuku_install_ok),
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_shizuku_fallback),
                        Toast.LENGTH_SHORT
                    ).show()
                    launchStandardApkInstaller(apkFile)
                }
            }
            return
        }
        launchStandardApkInstaller(apkFile)
    }

    private fun launchStandardApkInstaller(apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            pendingUpdateApkFile = apkFile
            val permBuilder = AntigravityDialogHelper.builder(this)
                .setTitle(R.string.agy_dialog_install_perm_title)
                .setMessage(R.string.agy_dialog_install_perm_msg)
                .setPositiveButton(R.string.agy_dialog_install_perm_btn) { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    runCatching { installPermissionLauncher.launch(intent) }
                        .onFailure {
                            Toast.makeText(
                                this,
                                getString(R.string.agy_toast_unable_open_install_settings),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                }
                .setNegativeButton(R.string.agy_btn_cancel) { _, _ ->
                    pendingUpdateApkFile = null
                }
            AntigravityDialogHelper.showThemed(permBuilder, this)
            return
        }
        runCatching { startActivity(InAppUpdater.buildInstallIntent(this, apkFile)) }
            .onFailure { err ->
                Toast.makeText(
                    this,
                    getString(R.string.agy_toast_unable_launch_installer, err.message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun handleThemeSnapshot(rawJson: String) {
        val snap = runCatching {
            HubThemeSnapshot.saveAndParse(this, org.json.JSONObject(rawJson))
        }.getOrNull() ?: return
        pillController.applyTheme(snap)
    }

    private fun handleQuotaExhaustedSignal(reason: String?) {
        if (AntigravityEngine.isCustomHubMode(this) ||
            AntigravityCustomApiStore.isActiveAndConfigured(this) ||
            isHubRestartInFlight ||
            BackupRestoreEngine.isBusy() ||
            AntigravityEngine.isInstallRunning() ||
            !accountManager.isAutoSwitchEnabled(this)
        ) return
        if (!hubViewModel.tryBeginQuotaFailover(System.currentTimeMillis())) return

        lifecycleScope.launch {
            var newUrl: String? = null
            try {
                val next = withContext(Dispatchers.IO) {
                    accountManager.markCurrentQuotaExhaustedAndSelectNext()
                }
                if (isFinishing || isDestroyed) return@launch
                if (next != null) {
                    txtReconnectBanner.text = getString(R.string.agy_banner_switching_quota, next.email)
                    reconnectBanner.visibility = View.VISIBLE
                    newUrl = performAccountSwitch(
                        target = next,
                        autoReason = reason ?: "quota_exhausted",
                        alreadySwitched = false
                    )
                } else {
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_quota_no_other),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                reconnectBanner.visibility = View.GONE
                hubViewModel.finishAccountSwitch(newUrl)
            }
        }
    }

    private fun runBackupFlow(
        mode: BackupMode,
        progressBar: ProgressBar,
        statusText: TextView
    ) {
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 2
        statusText.text = getString(R.string.agy_backup_starting, mode.localizedLabel(this))

        lifecycleScope.launch {
            try {
                val result = BackupRestoreEngine.createBackup(
                    context = this@AntigravityMainActivity,
                    mode = mode
                ) { pct, msg ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            progressBar.progress = pct
                            statusText.text = msg
                        }
                    }
                }
                if (isFinishing || isDestroyed) return@launch
                result.onSuccess { res ->
                    val mb = res.sizeBytes / (1024.0 * 1024.0)
                    val todayLabel = getString(R.string.agy_last_backup_today)
                    statusText.rootView.findViewById<TextView>(R.id.txt_last_backup_info)?.text = todayLabel
                    statusText.rootView.findViewById<TextView>(R.id.summary_backup)?.text =
                        todayLabel.substringAfter(": ").ifBlank { todayLabel }
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_backup_saved, res.displayName, mb),
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    statusText.text = getString(R.string.agy_backup_error, err.message ?: "")
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_backup_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: CancellationException) {
                if (!isFinishing && !isDestroyed) {
                    statusText.text = getString(R.string.agy_backup_restore_cancelled)
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_backup_cancelled),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun runSaveBackupAsToUri(
        uri: Uri,
        mode: BackupMode,
        progressBar: ProgressBar,
        statusText: TextView
    ) {
        progressBar.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE
        progressBar.progress = 2
        statusText.text = getString(R.string.agy_backup_starting, mode.localizedLabel(this))

        lifecycleScope.launch {
            try {
                val displayName = withContext(Dispatchers.IO) {
                    runCatching {
                        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                            if (c.moveToFirst()) c.getString(0) else null
                        }
                    }.getOrNull()
                } ?: BackupRestoreEngine.suggestedBackupFileName(mode)
                val result = BackupRestoreEngine.createBackupToOutputStream(
                    context = this@AntigravityMainActivity,
                    mode = mode,
                    displayName = displayName,
                    outputStreamProvider = { contentResolver.openOutputStream(uri) }
                ) { pct, msg ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            progressBar.progress = pct
                            statusText.text = msg
                        }
                    }
                }
                if (isFinishing || isDestroyed) return@launch
                result.onSuccess { res ->
                    val mb = res.sizeBytes / (1024.0 * 1024.0)
                    val todayLabel = getString(R.string.agy_last_backup_today)
                    statusText.rootView.findViewById<TextView>(R.id.txt_last_backup_info)?.text = todayLabel
                    statusText.rootView.findViewById<TextView>(R.id.summary_backup)?.text =
                        todayLabel.substringAfter(": ").ifBlank { todayLabel }
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_backup_saved, res.displayName, mb),
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    statusText.text = getString(R.string.agy_backup_error, err.message ?: "")
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_backup_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: CancellationException) {
                if (!isFinishing && !isDestroyed) {
                    statusText.text = getString(R.string.agy_backup_restore_cancelled)
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_backup_cancelled),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun promptRestoreArchive(
        progressBar: ProgressBar,
        statusView: TextView,
        sheetToDismiss: BottomSheetDialog?
    ) {
        if (restorePickerJob?.isActive == true) return
        restorePickerJob = lifecycleScope.launch {
            val (found, labels) = withContext(Dispatchers.IO) {
                val files = BackupRestoreEngine.findDownloadBackups()
                files to files.map { f ->
                    val mb = f.length() / (1024.0 * 1024.0)
                    String.format(Locale.US, "%s (%.1f MB)", f.name, mb)
                }.toMutableList()
            }
            if (isFinishing || isDestroyed || sheetToDismiss?.isShowing == false) return@launch
            labels.add(getString(R.string.agy_restore_browse_picker))

            AntigravityDialogHelper.showChoiceDialog(
                context = this@AntigravityMainActivity,
                title = getString(R.string.agy_dialog_restore_title),
                items = labels.toTypedArray()
            ) { which ->
                if (which < found.size) {
                    confirmRestore {
                        executeRestoreFile(found[which], progressBar, statusView, sheetToDismiss)
                    }
                } else {
                    pendingRestoreSheetProgress = progressBar
                    pendingRestoreSheetStatus = statusView
                    pendingRestoreDialog = sheetToDismiss
                    if (::lockController.isInitialized) lockController.suppressAutoLockForExternalFlow()
                    backupFilePickerLauncher.launch(arrayOf("*/*"))
                }
            }
        }
    }

    private fun confirmRestore(onConfirm: () -> Unit) {
        if (isFinishing || isDestroyed) return
        val confirmBuilder = AntigravityDialogHelper.builder(this)
            .setTitle(R.string.agy_confirm_restore_title)
            .setMessage(R.string.agy_confirm_restore_body)
            .setPositiveButton(R.string.agy_confirm_restore_action) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.agy_btn_cancel, null)
        AntigravityDialogHelper.showThemed(confirmBuilder, this)
    }

    private fun executeRestoreFile(
        archiveFile: File,
        progressBar: ProgressBar,
        statusView: TextView,
        sheetToDismiss: BottomSheetDialog?
    ) {
        progressBar.visibility = View.VISIBLE
        statusView.visibility = View.VISIBLE
        progressBar.progress = 1
        statusView.text = getString(R.string.agy_restore_preparing)

        lifecycleScope.launch {
            try {
                val result = BackupRestoreEngine.restoreBackup(
                    context = this@AntigravityMainActivity,
                    archiveFile = archiveFile
                ) { pct, msg ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            progressBar.progress = pct
                            statusView.text = msg
                        }
                    }
                }
                result.onSuccess {
                    if (isFinishing || isDestroyed) return@onSuccess
                    if (sheetToDismiss?.isShowing == true) sheetToDismiss.dismiss()
                    pendingRestoreDialog = null
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_restore_complete),
                        Toast.LENGTH_SHORT
                    ).show()
                    clearWebViewSessionData()
                    bootAntigravityHub()
                }.onFailure { err ->
                    if (isFinishing || isDestroyed) return@onFailure
                    statusView.text = getString(R.string.agy_restore_failed, err.message ?: "")
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_restore_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: CancellationException) {
                if (!isFinishing && !isDestroyed) {
                    statusView.text = getString(R.string.agy_backup_restore_cancelled)
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_restore_cancelled),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun restoreFromContentUri(
        uri: Uri,
        progressBar: ProgressBar,
        statusView: TextView,
        sheet: BottomSheetDialog?
    ) {
        progressBar.visibility = View.VISIBLE
        statusView.visibility = View.VISIBLE
        progressBar.progress = 1
        statusView.text = getString(R.string.agy_restore_preparing)

        lifecycleScope.launch {
            try {
                val metadata = withContext(Dispatchers.IO) {
                    // Providers may offer the stream even when metadata is unavailable.
                    runCatching {
                        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                        contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                            if (!cursor.moveToFirst()) return@use null
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            val name = if (idx >= 0) cursor.getString(idx) else null
                            val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else -1L
                            name to size
                        }
                    }.getOrNull()
                }
                val displayName = metadata?.first ?: "backup.tar.zst"
                statusView.text = getString(R.string.agy_restore_reading, displayName)
                val result = BackupRestoreEngine.restoreFromInputStream(
                    context = this@AntigravityMainActivity,
                    inputStreamProvider = { contentResolver.openInputStream(uri) },
                    displayName = displayName,
                    expectedBytes = metadata?.second ?: -1L
                ) { pct, msg ->
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            progressBar.progress = pct
                            statusView.text = msg
                        }
                    }
                }
                if (isFinishing || isDestroyed) return@launch
                result.onSuccess {
                    if (sheet?.isShowing == true) sheet.dismiss()
                    pendingRestoreDialog = null
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_restore_complete),
                        Toast.LENGTH_SHORT
                    ).show()
                    clearWebViewSessionData()
                    bootAntigravityHub()
                }.onFailure { err ->
                    statusView.text = getString(R.string.agy_restore_failed, err.message ?: "")
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_restore_failed, err.message ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: CancellationException) {
                if (!isFinishing && !isDestroyed) {
                    statusView.text = getString(R.string.agy_backup_restore_cancelled)
                    Toast.makeText(
                        this@AntigravityMainActivity,
                        getString(R.string.agy_toast_restore_cancelled),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun handleBackNavigation() {
        if (::lockController.isInitialized && lockController.isLocked()) {
            moveTaskToBack(true)
            return
        }
        if (terminalContainer.visibility == View.VISIBLE) {
            hideTerminalView()
            return
        }
        if (webView.visibility == View.VISIBLE && webView.canGoBack()) {
            webView.goBack()
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastBackPressedMs < 2000L) {
            finish()
        } else {
            lastBackPressedMs = now
            Toast.makeText(this, getString(R.string.agy_toast_press_back_again), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_TERMINAL_VISIBLE, terminalContainer.visibility == View.VISIBLE)
    }

    override fun onDestroy() {
        super.onDestroy()
        splashController?.destroy()
        if (::lockController.isInitialized) lockController.destroy()
        networkMonitor?.stop()
        if (isFinishing) {
            AntigravityEngine.cancelInstall()
        }
        runCatching { unregisterReceiver(serviceStoppedReceiver) }
        runCatching { unregisterReceiver(hubUrlUpdatedReceiver) }
        fileUploadCallback?.onReceiveValue(null)
        fileUploadCallback = null
        pendingWebPermissionRequest?.let { runCatching { it.deny() } }
        AntigravityProxyManager.setFailoverListener(null)
        pendingWebPermissionRequest = null
        pendingRestoreDialog?.let { if (it.isShowing) runCatching { it.dismiss() } }
        pendingRestoreDialog = null
        splashController?.destroy()
        splashController = null
        runCatching {
            webView.stopLoading()
            webView.webChromeClient = null
            runCatching { persianBidiScriptHandler?.remove() }
            persianBidiScriptHandler = null
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
                runCatching { WebViewCompat.removeWebMessageListener(webView, "AntigravityBridge") }
            } else {
                runCatching { webView.removeJavascriptInterface("AntigravityAndroid") }
            }
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        if (isServiceBound) {
            runCatching { unbindService(this) }
            isServiceBound = false
        }
    }

    private inner class LegacyAntigravityJsInterface {
        private fun runIfTrustedHub(block: () -> Unit) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (!AntigravityFileHelper.isTrustedHubUri(webView.url)) return@runOnUiThread
                block()
            }
        }

        @JavascriptInterface
        fun notify(title: String?, body: String?) {
            runIfTrustedHub {
                showAgentDoneNotification(
                    title = title?.ifBlank { getString(R.string.antigravity_app_name) }
                        ?: getString(R.string.antigravity_app_name),
                    body = body?.ifBlank { getString(R.string.agy_notif_default_body) }
                        ?: getString(R.string.agy_notif_default_body),
                    force = false
                )
            }
        }

        @JavascriptInterface
        fun onAgentJobFinished(summary: String?) {
            runIfTrustedHub {
                AntigravityBackgroundController.setAgentBusy(false)
                showAgentDoneNotification(
                    title = getString(R.string.antigravity_app_name),
                    body = summary?.ifBlank { getString(R.string.agy_notif_agent_finished_summary) }
                        ?: getString(R.string.agy_notif_agent_finished_summary),
                    force = false
                )
            }
        }

        @JavascriptInterface
        fun onQuotaExhausted(reason: String?) {
            runIfTrustedHub {
                handleQuotaExhaustedSignal(reason?.ifBlank { "quota_exhausted" } ?: "quota_exhausted")
            }
        }

        @JavascriptInterface
        fun onRegionBlocked(reason: String?, isIpBlock: Boolean) {
            runIfTrustedHub {
                handleRegionBlockedSignal(reason?.ifBlank { "region_blocked" } ?: "region_blocked", isIpBlock)
            }
        }

        @JavascriptInterface
        fun onThemeSnapshot(snapshotJson: String?) {
            if (snapshotJson.isNullOrBlank()) return
            runIfTrustedHub {
                handleThemeSnapshot(snapshotJson)
            }
        }

        @JavascriptInterface
        fun openControls() {
            runIfTrustedHub {
                showControlCenter()
            }
        }

        @JavascriptInterface
        fun onHeaderControlsState(mounted: Boolean) {
            runIfTrustedHub {
                updateHeaderControlsMounted(mounted)
            }
        }

        @JavascriptInterface
        fun notifyDownloadTooLarge() {
            runIfTrustedHub {
                Toast.makeText(
                    this@AntigravityMainActivity,
                    getString(R.string.agy_toast_blob_too_large),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        @JavascriptInterface
        fun notifyDownloadError(message: String?) {
            runIfTrustedHub {
                Toast.makeText(
                    this@AntigravityMainActivity,
                    getString(R.string.agy_toast_download_failed, message ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        @JavascriptInterface
        @JvmOverloads
        fun saveDownloadedBase64(filename: String?, data: String?, mimeType: String? = null) {
            if (data.isNullOrBlank()) return
            runIfTrustedHub {
                val fname = filename?.ifBlank { "download" } ?: "download"
                val mime = mimeType?.ifBlank { null }
                lifecycleScope.launch(Dispatchers.Default) {
                    val res = withContext(Dispatchers.IO) {
                        AntigravityFileHelper.saveBase64ToDownloads(
                            this@AntigravityMainActivity,
                            fname,
                            data,
                            mime
                        )
                    }
                    withContext(Dispatchers.Main) {
                        if (isFinishing || isDestroyed) return@withContext
                        res.onSuccess { displayPath ->
                            Toast.makeText(
                                this@AntigravityMainActivity,
                                getString(R.string.agy_toast_saved_to, displayPath),
                                Toast.LENGTH_LONG
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                this@AntigravityMainActivity,
                                getString(R.string.agy_toast_download_failed, err.message ?: ""),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
    }
}
