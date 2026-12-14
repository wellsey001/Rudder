package com.wellsey.rudder.ui.components

import android.content.Context
import android.content.SharedPreferences
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How big a tile is on the tablet Home grid, in grid cells (columns × rows). */
enum class TileSize(val label: String, val cols: Int, val rows: Int) {
    Small("Small", 1, 1), Wide("Wide", 2, 1), Tall("Tall", 1, 2), Large("Large", 2, 2)
}

/** Tablet layout choices, screen-on and night dimming. All saved on the device. */
object TabletPrefs {
    private var prefs: SharedPreferences? = null

    /** "auto" (wide screens only), "on" or "off". */
    val mode = MutableStateFlow("auto")
    /** "never", "charging" or "always". */
    val keepOn = MutableStateFlow("never")
    val dim = MutableStateFlow(false)
    /** Tablet Home filling the whole screen: no tab bar, no system bars. */
    val fullscreen = MutableStateFlow(false)
    val dimFrom = MutableStateFlow(23)
    val dimTo = MutableStateFlow(7)
    /** Bumped whenever a tile's size or timer changes, so the grid redraws. */
    private val _rev = MutableStateFlow(0)
    val rev: StateFlow<Int> = _rev

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("tablet", Context.MODE_PRIVATE)
        prefs = p
        mode.value = p.getString("mode", "auto")!!
        keepOn.value = p.getString("keepOn", "never")!!
        dim.value = p.getBoolean("dim", false)
        fullscreen.value = p.getBoolean("fullscreen", false)
        dimFrom.value = p.getInt("dimFrom", 23)
        dimTo.value = p.getInt("dimTo", 7)
    }

    fun reload(ctx: Context) {
        prefs = null
        init(ctx)
        _rev.value++
    }

    fun setMode(v: String) { mode.value = v; prefs?.edit()?.putString("mode", v)?.apply() }
    fun setKeepOn(v: String) { keepOn.value = v; prefs?.edit()?.putString("keepOn", v)?.apply() }
    fun setFullscreen(v: Boolean) { fullscreen.value = v; prefs?.edit()?.putBoolean("fullscreen", v)?.apply() }
    fun setDim(v: Boolean) { dim.value = v; prefs?.edit()?.putBoolean("dim", v)?.apply() }
    fun setDimFrom(h: Int) { dimFrom.value = h; prefs?.edit()?.putInt("dimFrom", h)?.apply() }
    fun setDimTo(h: Int) { dimTo.value = h; prefs?.edit()?.putInt("dimTo", h)?.apply() }

    /** Whether the night dim applies at [hour] (0–23); the window can run past midnight. */
    fun inDimWindow(hour: Int): Boolean {
        val a = dimFrom.value
        val b = dimTo.value
        return if (a == b) false else if (a < b) hour in a until b else hour >= a || hour < b
    }

    private fun defaultSize(s: ServiceConfig, firstTorrent: Boolean): TileSize = when {
        s.type == ServiceType.SONARR || s.type == ServiceType.RADARR -> TileSize.Wide
        s.type == ServiceType.UNRAID -> TileSize.Large
        s.type.isTorrent && firstTorrent -> TileSize.Tall
        else -> TileSize.Small
    }

    fun size(s: ServiceConfig, firstTorrent: Boolean): TileSize =
        prefs?.getString("size:${s.id}", null)?.let { runCatching { TileSize.valueOf(it) }.getOrNull() } ?: defaultSize(s, firstTorrent)

    fun setSize(id: String, v: TileSize) {
        prefs?.edit()?.putString("size:$id", v.name)?.apply()
        _rev.value++
    }

    /** Sensible starting timers: live things every few seconds, libraries every quarter of an hour. */
    fun defaultRefresh(t: ServiceType): Int = when (t) {
        ServiceType.QBITTORRENT, ServiceType.TRANSMISSION, ServiceType.DELUGE, ServiceType.SABNZBD, ServiceType.NZBGET,
        ServiceType.JELLYFIN, ServiceType.PLEX, ServiceType.EMBY, ServiceType.TAUTULLI, ServiceType.JELLYSTAT -> 5
        ServiceType.SONARR, ServiceType.RADARR, ServiceType.LIDARR -> 900
        else -> 30
    }

    /** Seconds between refreshes for a tile; 0 means only when you pull down or reopen the app. */
    fun refresh(s: ServiceConfig): Int = prefs?.getInt("refresh:${s.id}", -1)?.takeIf { it >= 0 } ?: defaultRefresh(s.type)

    fun setRefresh(id: String, secs: Int) {
        prefs?.edit()?.putInt("refresh:$id", secs)?.apply()
        _rev.value++
    }

    val refreshChoices = listOf(5 to "5 sec", 10 to "10 sec", 30 to "30 sec", 60 to "1 min", 300 to "5 min", 900 to "15 min", 3600 to "1 hour", 0 to "Off")
    fun refreshLabel(secs: Int) = refreshChoices.firstOrNull { it.first == secs }?.second ?: "${secs}s"
}
