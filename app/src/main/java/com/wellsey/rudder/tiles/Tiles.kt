package com.wellsey.rudder.tiles

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.wellsey.rudder.R
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.TorrentClient
import com.wellsey.rudder.data.UsenetClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared bits for Rudder's Quick Settings tiles. */
abstract class RudderTile : TileService() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onStartListening() {
        super.onStartListening()
        ServiceStore.init(applicationContext)
        scope.launch { refresh() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    fun show(active: Boolean, label: String, sub: String?, icon: Int) {
        val t = qsTile ?: return
        t.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = label
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = sub
        t.icon = Icon.createWithResource(this, icon)
        t.updateTile()
    }

    fun unavailable(label: String, why: String) {
        val t = qsTile ?: return
        t.state = Tile.STATE_UNAVAILABLE
        t.label = label
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = why
        t.updateTile()
    }

    fun toast(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()

    abstract suspend fun refresh()
}

/** Pause or resume every download: all torrent apps, plus SABnzbd/NZBGet. Active = downloading. */
class DownloadsTile : RudderTile() {
    private suspend fun clients() = ServiceStore.services.value.let { s ->
        s.mapNotNull { TorrentClient.of(it) } to s.mapNotNull { UsenetClient.of(it) }
    }

    override suspend fun refresh() {
        val (torrents, usenet) = clients()
        if (torrents.isEmpty() && usenet.isEmpty()) return unavailable("Downloads", "No download apps")
        val running = withContext(Dispatchers.IO) {
            torrents.any { c -> runCatching { c.torrents().any { !it.paused && it.progress < 1f } }.getOrDefault(false) } ||
                usenet.any { c -> runCatching { !c.state().paused }.getOrDefault(false) }
        }
        show(running, "Downloads", if (running) "Running" else "Paused", R.drawable.ic_tile_downloads)
    }

    override fun onClick() {
        super.onClick()
        val pausing = qsTile?.state == Tile.STATE_ACTIVE
        show(!pausing, "Downloads", if (pausing) "Pausing…" else "Resuming…", R.drawable.ic_tile_downloads)
        scope.launch {
            val (torrents, usenet) = clients()
            val ok = withContext(Dispatchers.IO) {
                (torrents.map { c -> runCatching { if (pausing) c.pauseMany(listOf("all")) else c.resumeMany(listOf("all")) }.isSuccess } +
                    usenet.map { c -> runCatching { if (pausing) c.pauseAll() else c.resumeAll() }.isSuccess }).all { it }
            }
            if (!ok) toast("Couldn't reach every download app")
            refresh()
        }
    }
}

