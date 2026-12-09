package com.termux.app

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.termux.R
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE

/**
 * Android Quick Settings tile to inspect or toggle the background Antigravity Hub service.
 */
class AntigravityTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val isActive = AntigravityBackgroundController.isRunning() || AntigravityEngine.isHubListeningCached()
        if (isActive) {
            runCatching {
                val stopIntent = Intent(this, TermuxService::class.java).apply {
                    action = TERMUX_SERVICE.ACTION_STOP_SERVICE
                }
                startService(stopIntent)
            }
            qsTile?.let { tile ->
                tile.state = Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(R.string.agy_qs_tile_stopped)
                }
                tile.updateTile()
            }
        } else {
            launchMainActivity()
        }
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val active = AntigravityBackgroundController.isRunning() || AntigravityEngine.isHubListeningCached()
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                if (active) R.string.agy_qs_tile_online else R.string.agy_qs_tile_stopped
            )
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchMainActivity() {
        val intent = Intent(this, AntigravityMainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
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
