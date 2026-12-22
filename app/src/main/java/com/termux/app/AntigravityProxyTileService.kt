package com.termux.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.termux.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android Quick Settings tile to inspect or toggle the built-in Xray-core proxy.
 */
class AntigravityProxyTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var toggleJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (toggleJob?.isActive == true) return
        if (AntigravityProxyManager.isRunning()) {
            AntigravityProxyManager.setEnabled(this, false)
            qsTile?.let { tile ->
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.agy_proxy_summary_off)
                }
                tile.updateTile()
            }
            toggleJob = tileScope.launch {
                AntigravityProxyManager.stop(applicationContext)
                withContext(Dispatchers.Main) { updateTileState() }
            }
            return
        }

        if (!AntigravityProxyManager.isCoreInstalled() || AntigravityProxyManager.listProfiles(this).isEmpty()) {
            launchControlCenter()
            return
        }

        AntigravityProxyManager.setEnabled(this, true)
        qsTile?.let { tile ->
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = AntigravityProxyManager.getActiveProfile(this)?.name
                    ?: getString(R.string.agy_proxy_summary_on)
            }
            tile.updateTile()
        }

        toggleJob = tileScope.launch {
            val res = AntigravityProxyManager.startWithFailover(applicationContext)
            if (res.isFailure) {
                AntigravityProxyManager.setEnabled(applicationContext, false)
            }
            withContext(Dispatchers.Main) { updateTileState() }
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val running = AntigravityProxyManager.isRunning()
        val coreInstalled = AntigravityProxyManager.isCoreInstalled()
        val active = AntigravityProxyManager.getActiveProfile(this)
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                running && active != null -> active.name
                running -> getString(R.string.agy_proxy_summary_on)
                !coreInstalled -> getString(R.string.agy_proxy_summary_no_core)
                else -> getString(R.string.agy_proxy_summary_off)
            }
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchControlCenter() {
        val intent = Intent(this, AntigravityMainActivity::class.java).apply {
            action = AntigravityMainActivity.ACTION_SHORTCUT_CONTROLS
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
