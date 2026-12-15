package com.termux.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Capped exponential backoff state machine (1s -> 2s -> 4s -> 8s) for connection recovery.
 */
class ReconnectBackoff(
    private val delaysMs: LongArray = DEFAULT_DELAYS_MS
) {
    companion object {
        val DEFAULT_DELAYS_MS = longArrayOf(1_000L, 2_000L, 4_000L, 8_000L)
    }

    private var index = 0

    @Synchronized
    fun nextDelayMs(): Long {
        if (delaysMs.isEmpty()) return 1_000L
        val d = delaysMs[index.coerceAtMost(delaysMs.lastIndex)]
        if (index < delaysMs.lastIndex) {
            index++
        }
        return d
    }

    @Synchronized
    fun peekAttempt(): Int = index

    @Synchronized
    fun reset() {
        index = 0
    }
}

enum class NetworkTransport {
    NONE,
    WIFI,
    CELLULAR,
    OTHER
}

/**
 * Monitors default network availability and Wi-Fi <-> Mobile Data transitions via
 * ConnectivityManager.NetworkCallback (API 24+) and schedules capped exponential backoff
 * reconnect callbacks.
 */
class AntigravityNetworkMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val onNetworkLost: () -> Unit,
    private val onReconnectAttempt: suspend (reason: String) -> Boolean
) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val backoff = ReconnectBackoff()

    @Volatile
    private var registered = false
    @Volatile
    private var activeNetworkHandle: Long? = null
    @Volatile
    private var activeTransport: NetworkTransport = NetworkTransport.NONE
    private var retryJob: Job? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handleNetworkUpdate(network, connectivityManager?.getNetworkCapabilities(network))
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            handleNetworkUpdate(network, networkCapabilities)
        }

        override fun onLost(network: Network) {
            val lostHandle = networkHandleOf(network)
            if (activeNetworkHandle == lostHandle) {
                activeNetworkHandle = null
                activeTransport = NetworkTransport.NONE
                retryJob?.cancel()
                onNetworkLost()
            }
        }
    }

    fun start() {
        val cm = connectivityManager ?: return
        if (registered) return
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        activeNetworkHandle = cm.activeNetwork?.let { networkHandleOf(it) }
        activeTransport = classifyTransport(caps)
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            registered = true
        }
    }

    fun stop() {
        retryJob?.cancel()
        retryJob = null
        val cm = connectivityManager ?: return
        if (!registered) return
        runCatching {
            cm.unregisterNetworkCallback(callback)
        }
        registered = false
    }

    fun triggerManualRetry() {
        backoff.reset()
        scheduleReconnect("manual", immediate = true)
    }

    fun notifyConnected() {
        backoff.reset()
        retryJob?.cancel()
        retryJob = null
    }

    private fun handleNetworkUpdate(network: Network, caps: NetworkCapabilities?) {
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        if (!hasInternet) return
        val newHandle = networkHandleOf(network)
        val newTransport = classifyTransport(caps)
        val prevHandle = activeNetworkHandle
        val prevTransport = activeTransport
        activeNetworkHandle = newHandle
        activeTransport = newTransport

        val transitioned = prevTransport == NetworkTransport.NONE ||
            (prevHandle != null && prevHandle != newHandle) ||
            (prevTransport != newTransport && newTransport != NetworkTransport.NONE)
        if (transitioned) {
            backoff.reset()
            val reason = if (prevTransport == NetworkTransport.NONE) "online" else "handoff"
            scheduleReconnect(reason, immediate = false)
        }
    }

    private fun scheduleReconnect(reason: String, immediate: Boolean) {
        retryJob?.cancel()
        retryJob = scope.launch {
            var first = immediate
            for (attempt in 0 until 6) {
                val waitMs = if (first) {
                    first = false
                    0L
                } else {
                    backoff.nextDelayMs()
                }
                if (waitMs > 0L) delay(waitMs)
                val ok = runCatching { onReconnectAttempt(reason) }.getOrDefault(false)
                if (ok) {
                    backoff.reset()
                    return@launch
                }
            }
        }
    }

    companion object {
        internal fun classifyTransport(caps: NetworkCapabilities?): NetworkTransport {
            if (caps == null) return NetworkTransport.NONE
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.CELLULAR
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkTransport.OTHER
                else -> NetworkTransport.OTHER
            }
        }

        private fun networkHandleOf(network: Network): Long = network.networkHandle
    }
}
