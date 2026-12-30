package com.termux.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.FileObserver
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Service-scoped background controller owned by TermuxService so the local HTTP bridge
 * (127.0.0.1:4401) and kernel inotify FileObserver stay active even when AntigravityMainActivity
 * is closed or destroyed.
 */
object AntigravityBackgroundController {
    const val PREFS_NAME = "antigravity_prefs"
    const val KEY_IDLE_SLEEP_ENABLED = "idle_sleep_enabled"
    const val KEY_IDLE_SLEEP_MINUTES = "idle_sleep_minutes"
    const val KEY_AUTO_WAKELOCK = "auto_cpu_wakelock"
    const val DEFAULT_IDLE_SLEEP_MINUTES = 15
    const val DEFAULT_AUTO_WAKELOCK = true
    const val IDLE_SLEEP_TIMEOUT_MS = 15L * 60L * 1000L
    val IDLE_SLEEP_OPTIONS_MINUTES = intArrayOf(0, 5, 15, 30, 60)

    fun interface AutoWakeLockHandler {
        fun onAutoWakeLockChanged(active: Boolean)
    }

    private val lock = Any()
    private var bridgeServer: LocalBridgeServer? = null
    private var customApiBridge: CustomApiBridgeServer? = null
    private var notifyFileObserver: FileObserver? = null
    private var hubMonitorScope: CoroutineScope? = null
    private var hubMonitorJob: Job? = null
    private val monitorWakeChannel = Channel<Unit>(Channel.CONFLATED)
    @Volatile
    private var appCtxRef: Context? = null
    @Volatile
    private var hubStateListener: Runnable? = null
    @Volatile
    private var autoWakeLockHandler: AutoWakeLockHandler? = null
    @Volatile
    private var lastForegroundAtMs: Long = System.currentTimeMillis()
    @Volatile
    private var agentBusy: Boolean = false

    @JvmStatic
    fun getIdleSleepMinutes(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_IDLE_SLEEP_MINUTES)) {
            val mins = prefs.getInt(KEY_IDLE_SLEEP_MINUTES, DEFAULT_IDLE_SLEEP_MINUTES)
            return if (mins in IDLE_SLEEP_OPTIONS_MINUTES) mins else DEFAULT_IDLE_SLEEP_MINUTES
        }
        if (prefs.contains(KEY_IDLE_SLEEP_ENABLED)) {
            return if (prefs.getBoolean(KEY_IDLE_SLEEP_ENABLED, true)) DEFAULT_IDLE_SLEEP_MINUTES else 0
        }
        return DEFAULT_IDLE_SLEEP_MINUTES
    }

    @JvmStatic
    fun setIdleSleepMinutes(context: Context, minutes: Int) {
        val normalized = if (minutes in IDLE_SLEEP_OPTIONS_MINUTES) minutes else DEFAULT_IDLE_SLEEP_MINUTES
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_IDLE_SLEEP_MINUTES, normalized)
            .putBoolean(KEY_IDLE_SLEEP_ENABLED, normalized > 0)
            .apply()
        wakeMonitor()
    }

    @JvmStatic
    fun getIdleSleepTimeoutMs(context: Context): Long =
        getIdleSleepMinutes(context).toLong() * 60_000L

    @JvmStatic
    fun isIdleSleepEnabled(context: Context): Boolean =
        getIdleSleepMinutes(context) > 0

    @JvmStatic
    fun setIdleSleepEnabled(context: Context, enabled: Boolean) {
        val current = getIdleSleepMinutes(context)
        val next = when {
            !enabled -> 0
            current > 0 -> current
            else -> DEFAULT_IDLE_SLEEP_MINUTES
        }
        setIdleSleepMinutes(context, next)
    }

    @JvmStatic
    fun isAutoWakeLockEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_WAKELOCK, DEFAULT_AUTO_WAKELOCK)

    @JvmStatic
    fun setAutoWakeLockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_WAKELOCK, enabled)
            .apply()
        syncAutoWakeLock(context)
    }

    @JvmStatic
    fun isAgentBusy(): Boolean = agentBusy

    @JvmStatic
    fun setAutoWakeLockHandler(handler: AutoWakeLockHandler?) {
        autoWakeLockHandler = handler
        val ctx = appCtxRef
        if (handler != null && ctx != null) {
            syncAutoWakeLock(ctx)
        }
    }

    private fun syncAutoWakeLock(context: Context?) {
        val handler = autoWakeLockHandler ?: return
        val enabled = context?.let { isAutoWakeLockEnabled(it) } ?: DEFAULT_AUTO_WAKELOCK
        handler.onAutoWakeLockChanged(enabled && agentBusy)
    }

    @JvmStatic
    fun wakeMonitor() {
        monitorWakeChannel.trySend(Unit)
    }

    @JvmStatic
    fun notifyActivityForeground(foreground: Boolean) {
        if (foreground) {
            lastForegroundAtMs = System.currentTimeMillis()
            wakeMonitor()
        }
    }

    @JvmStatic
    fun setAgentBusy(busy: Boolean) {
        val changed = agentBusy != busy
        agentBusy = busy
        if (busy) {
            lastForegroundAtMs = System.currentTimeMillis()
        }
        if (changed) {
            syncAutoWakeLock(appCtxRef)
            wakeMonitor()
        }
    }

    internal fun shouldTriggerIdleSleep(
        enabled: Boolean,
        isForeground: Boolean,
        isCustomHub: Boolean,
        isAgentBusy: Boolean,
        hubAlive: Boolean,
        nowMs: Long,
        lastForegroundMs: Long,
        timeoutMs: Long = IDLE_SLEEP_TIMEOUT_MS
    ): Boolean {
        if (!enabled || timeoutMs <= 0L || isForeground || isCustomHub || isAgentBusy || !hubAlive) return false
        return (nowMs - lastForegroundMs).coerceAtLeast(0L) >= timeoutMs
    }

    internal fun computeMonitorDelayMs(
        isForeground: Boolean,
        isScreenInteractive: Boolean,
        isCustomHub: Boolean,
        hubAlive: Boolean,
        idleSleepTimeoutMs: Long,
        elapsedSinceFgMs: Long,
        isAgentBusy: Boolean
    ): Long {
        if (isCustomHub) return 60_000L
        if (isForeground) return if (hubAlive && !isAgentBusy) 30_000L else 5_000L
        if (!hubAlive) return if (isScreenInteractive) 60_000L else 120_000L
        if (!isScreenInteractive && !isAgentBusy) {
            if (idleSleepTimeoutMs > 0L) {
                val remaining = (idleSleepTimeoutMs - elapsedSinceFgMs).coerceAtLeast(5_000L)
                return minOf(60_000L, remaining)
            }
            return 60_000L
        }
        return 15_000L
    }

    @JvmStatic
    fun setHubStateListener(listener: Runnable?) {
        hubStateListener = listener
    }

    @JvmStatic
    fun isRunning(): Boolean {
        synchronized(lock) {
            return bridgeServer?.isListening() == true
        }
    }

    @JvmStatic
    fun start(context: Context) {
        synchronized(lock) {
            val appCtx = context.applicationContext
            appCtxRef = appCtx
            AntigravityNotifier.createChannel(appCtx)

            if (bridgeServer == null) {
                bridgeServer = LocalBridgeServer(appCtx) { title, body ->
                    AntigravityNotifier.showAgentDoneNotification(appCtx, title, body, force = false)
                }.also { it.start() }
            }

            syncCustomApiBridgeLocked(appCtx)

            if (notifyFileObserver == null) {
                startFileObserverLocked(appCtx)
            }

            if (hubMonitorJob?.isActive != true) {
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                hubMonitorScope = scope
                hubMonitorJob = scope.launch {
                    var lastState: Boolean? = null
                    val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    while (isActive) {
                        val isFg = AntigravityNotifier.isActivityForeground
                        val nowMs = System.currentTimeMillis()
                        if (isFg) {
                            lastForegroundAtMs = nowMs
                        }
                        val isCustomHub = AntigravityEngine.isCustomHubMode(appCtx)
                        val isScreenInteractive = pm?.isInteractive ?: true
                        val idleTimeoutMs = getIdleSleepTimeoutMs(appCtx)

                        var alive = if (isCustomHub) {
                            false
                        } else {
                            AntigravityEngine.isPortOpen(AntigravityEngine.HUB_PORT, 250)
                        }

                        if (shouldTriggerIdleSleep(
                                enabled = idleTimeoutMs > 0L,
                                isForeground = isFg,
                                isCustomHub = isCustomHub,
                                isAgentBusy = agentBusy,
                                hubAlive = alive,
                                nowMs = nowMs,
                                lastForegroundMs = lastForegroundAtMs,
                                timeoutMs = idleTimeoutMs
                            )
                        ) {
                            AntigravityEngine.stopBackgroundProcessesSuspend()
                            if (AntigravityProxyManager.isRunning()) {
                                runCatching { AntigravityProxyManager.stop(appCtx) }
                            }
                            synchronized(lock) {
                                runCatching { customApiBridge?.stop() }
                                customApiBridge = null
                            }
                            alive = false
                        }
                        AntigravityEngine.setHubListeningCached(alive)
                        if (lastState != alive) {
                            lastState = alive
                            hubStateListener?.run()
                        }
                        val delayMs = computeMonitorDelayMs(
                            isForeground = isFg,
                            isScreenInteractive = isScreenInteractive,
                            isCustomHub = isCustomHub,
                            hubAlive = alive,
                            idleSleepTimeoutMs = idleTimeoutMs,
                            elapsedSinceFgMs = (nowMs - lastForegroundAtMs).coerceAtLeast(0L),
                            isAgentBusy = agentBusy
                        )
                        withTimeoutOrNull(delayMs) {
                            monitorWakeChannel.receive()
                        }
                    }
                }
            }
        }
    }

    @JvmStatic
    fun syncCustomApiBridge(context: Context) {
        synchronized(lock) {
            val appCtx = context.applicationContext
            appCtxRef = appCtx
            syncCustomApiBridgeLocked(appCtx)
        }
    }

    @JvmStatic
    fun isCustomApiBridgeListening(): Boolean {
        synchronized(lock) {
            return customApiBridge?.isListening() == true
        }
    }

    @JvmStatic
    fun getCustomApiBridgeDiagnostics(): String {
        synchronized(lock) {
            return customApiBridge?.getDiagnosticsSummary() ?: "stopped"
        }
    }

    private fun syncCustomApiBridgeLocked(appCtx: Context) {
        if (AntigravityCustomApiStore.isActiveAndConfigured(appCtx)) {
            if (customApiBridge?.isListening() != true) {
                runCatching { customApiBridge?.stop() }
                customApiBridge = CustomApiBridgeServer(appCtx).also { it.start() }
            }
        } else {
            runCatching { customApiBridge?.stop() }
            customApiBridge = null
        }
    }

    @JvmStatic
    fun restartFileObserver(context: Context) {
        synchronized(lock) {
            runCatching { notifyFileObserver?.stopWatching() }
            notifyFileObserver = null
            startFileObserverLocked(context.applicationContext)
        }
    }

    private fun startFileObserverLocked(appCtx: Context) {
        val bridgeDir = File(AntigravityEngine.BRIDGE_DIR).apply { if (!exists()) mkdirs() }
        val handleEvent: (String?) -> Unit = { path ->
            if (path == "pending_notify.json") {
                val pending = AntigravityEngine.consumePendingNotification()
                if (pending != null) {
                    AntigravityNotifier.showAgentDoneNotification(
                        appCtx,
                        pending.title,
                        pending.body,
                        force = false
                    )
                }
            } else if (path == "pending_open_url" && !AntigravityEngine.externalUrlHandlerActive) {
                val url = AntigravityEngine.consumePendingOpenUrl()
                if (url != null) {
                    val suppressOAuth = AntigravityCustomApiStore.isActiveAndConfigured(appCtx) &&
                        url.contains("accounts.google.com", ignoreCase = true)
                    if (!suppressOAuth) {
                        if (AntigravityNotifier.isActivityForeground || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                appCtx.startActivity(intent)
                            }
                        } else {
                            AntigravityNotifier.showOpenUrlNotification(appCtx, url)
                        }
                    }
                }
            }
        }
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO
        val observer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(bridgeDir, mask) {
                override fun onEvent(event: Int, path: String?) = handleEvent(path)
            }
        } else {
            @Suppress("DEPRECATION")
            object : FileObserver(bridgeDir.absolutePath, mask) {
                override fun onEvent(event: Int, path: String?) = handleEvent(path)
            }
        }
        runCatching { observer.startWatching() }
        notifyFileObserver = observer
    }

    @JvmStatic
    fun stop() {
        synchronized(lock) {
            hubMonitorJob?.cancel()
            hubMonitorJob = null
            hubMonitorScope?.cancel()
            hubMonitorScope = null
            runCatching { bridgeServer?.stop() }
            bridgeServer = null
            runCatching { customApiBridge?.stop() }
            customApiBridge = null
            runCatching { notifyFileObserver?.stopWatching() }
            notifyFileObserver = null
            AntigravityEngine.setHubListeningCached(false)
        }
    }
}
