package com.wangzan101.mika.task

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.settings.MikaPause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Control Center / Quick Settings tile to toggle Pause Mika state cleanly without opening settings. */
class PauseMikaTileService : TileService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var busy = false

    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        if (busy) return
        busy = true
        serviceScope.launch {
            try {
                val app = applicationContext
                val pausedNow = MikaPause.get(app).paused()
                val control = MikaPauseControl.create(app)
                if (pausedNow) control.resume() else control.pause()
            } finally {
                busy = false
                syncTile()
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val paused = MikaPause.get(applicationContext).paused()
        tile.label = tr(R.string.qs_pause_mika_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_notification)
        tile.state = if (paused) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = tr(if (paused) R.string.qs_pause_mika_paused else R.string.qs_pause_mika_active)
        }
        tile.updateTile()
    }
}
