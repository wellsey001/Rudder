package com.wellsey.rudder.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wellsey.rudder.data.QbitClient
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** A quick settings tile that turns qBittorrent's slow mode (alternative speed limits) on and off. */
class SlowModeTile : TileService() {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun qbit() = ServiceStore.services.value.firstOrNull { it.type == ServiceType.QBITTORRENT }

    override fun onStartListening() {
        super.onStartListening()
        ServiceStore.init(applicationContext)
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val s = qbit() ?: return show(Tile.STATE_UNAVAILABLE, "Add qBittorrent")
        show(qsTile?.state ?: Tile.STATE_INACTIVE, "Switching…")
        scope.launch {
            val ok = runCatching { QbitClient(s).toggleAltSpeed() }.isSuccess
            if (ok) refresh() else show(Tile.STATE_UNAVAILABLE, "Can't reach it")
        }
    }

    private fun refresh() {
        val s = qbit() ?: return show(Tile.STATE_UNAVAILABLE, "Add qBittorrent")
        scope.launch {
            val t = runCatching { QbitClient(s).transfer() }.getOrNull()
            when {
                t == null -> show(Tile.STATE_UNAVAILABLE, "Can't reach it")
                t.altSpeed -> show(Tile.STATE_ACTIVE, "On")
                else -> show(Tile.STATE_INACTIVE, "Off")
            }
        }
    }

    private fun show(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = "Slow mode"
        tile.subtitle = subtitle
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        super.onDestroy()
    }
}
