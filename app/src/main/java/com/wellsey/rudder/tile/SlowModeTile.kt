package com.wellsey.rudder.tile

import android.service.quicksettings.Tile
import com.wellsey.rudder.R
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.TorrentClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Turn every torrent app's slow (alternative) speed on or off. Active = slow mode on. */
class SlowModeTile : com.wellsey.rudder.tiles.RudderTile() {
    override suspend fun refresh() {
        val torrents = ServiceStore.services.value.mapNotNull { TorrentClient.of(it) }
        if (torrents.isEmpty()) return unavailable("Slow mode", "No torrent app")
        val slow = withContext(Dispatchers.IO) { torrents.any { c -> runCatching { c.transfer().altSpeed }.getOrDefault(false) } }
        show(slow, "Slow mode", if (slow) "On" else "Off", R.drawable.ic_tile_slow)
    }

    override fun onClick() {
        super.onClick()
        val wantSlow = qsTile?.state != Tile.STATE_ACTIVE
        show(wantSlow, "Slow mode", "…", R.drawable.ic_tile_slow)
        scope.launch {
            val torrents = ServiceStore.services.value.mapNotNull { TorrentClient.of(it) }
            withContext(Dispatchers.IO) {
                torrents.forEach { c -> runCatching { if (c.transfer().altSpeed != wantSlow) c.toggleAltSpeed() } }
            }
            refresh()
        }
    }
}
