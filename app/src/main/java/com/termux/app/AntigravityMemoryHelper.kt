package com.termux.app

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context

/**
 * Memory and trim-level helpers for WebView lifecycle management.
 * Caches total-RAM classification once per process to avoid repeated IPC calls.
 */
object AntigravityMemoryHelper {
    const val LOW_RAM_THRESHOLD_BYTES: Long = 3L * 1024L * 1024L * 1024L

    @Volatile
    private var cachedLowRam: Boolean? = null

    fun isLowRamDevice(context: Context): Boolean {
        cachedLowRam?.let { return it }
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isAndroidLowRam = am?.isLowRamDevice == true
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val result = isLowRamDevice(isAndroidLowRam, memInfo.totalMem)
        cachedLowRam = result
        return result
    }

    internal fun isLowRamDevice(isAndroidLowRam: Boolean, totalMemBytes: Long): Boolean {
        return isAndroidLowRam || totalMemBytes in 1L..LOW_RAM_THRESHOLD_BYTES
    }

    fun shouldFreeWebViewMemory(level: Int): Boolean {
        return level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
    }

    /**
     * Note: TRIM_MEMORY_UI_HIDDEN (20) is numerically higher than TRIM_MEMORY_RUNNING_CRITICAL (15).
     * Clearing cache on UI_HIDDEN would evict Hub assets on every app switch, so we only clear
     * cache under genuine critical running pressure or moderate/complete background pressure.
     */
    fun shouldClearWebViewCache(level: Int): Boolean {
        return level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE
    }
}
