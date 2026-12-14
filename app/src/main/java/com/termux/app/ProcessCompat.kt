package com.termux.app

import android.os.Build

/** Android 7 supports destroy(), but has neither isAlive nor destroyForcibly. */
internal fun Process.stopIfRunning() {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (isAlive) destroyForcibly()
        } else {
            // destroy() is a no-op for processes that have already exited.
            destroy()
        }
    }
}
