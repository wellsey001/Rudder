package com.wellsey.rudder.widget

import android.content.Context
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.CalItem
import com.wellsey.rudder.data.JellystatClient
import com.wellsey.rudder.data.QbitClient
import com.wellsey.rudder.data.QueueItem
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.Torrent
import com.wellsey.rudder.data.Transfer
import com.wellsey.rudder.data.UnraidClient
import com.wellsey.rudder.data.UnraidOverview
import com.wellsey.rudder.util.Fmt
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** A small saved snapshot the widgets draw from, so they never wait on the network. */
data class Snapshot(
    val updated: Long,
    val down: Long?,
    val up: Long?,
    val downloads: List<Triple<String, Float, String>>,
    val upcoming: List<Triple<String, String, String>>,
    val serverName: String?,
    val started: Boolean,
    val storage: Float?,
    val running: Int,
    val containers: Int,
    val watching: Int?,
    val cpu: Float?,
)

object WidgetData {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun load(ctx: Context): Snapshot? {
        val raw = prefs(ctx).getString("snapshot", null) ?: return null
        return try {
            val o = JSONObject(raw)
            fun triples(key: String) = o.optJSONArray(key)?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.map { Triple(it.optString("a"), it.optDouble("p", 0.0).toFloat(), it.optString("b")) }
            } ?: emptyList()
            Snapshot(
                updated = o.optLong("t"),
                down = if (o.has("down")) o.optLong("down") else null,
                up = if (o.has("up")) o.optLong("up") else null,
                downloads = triples("dl"),
                upcoming = o.optJSONArray("cal")?.let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.map { Triple(it.optString("t"), it.optString("d"), it.optString("w")) }
                } ?: emptyList(),
                serverName = o.optString("name").ifBlank { null },
                started = o.optBoolean("started"),
                storage = if (o.has("storage")) o.optDouble("storage").toFloat() else null,
                running = o.optInt("running"),
                containers = o.optInt("containers"),
                watching = if (o.has("watching")) o.optInt("watching") else null,
                cpu = if (o.has("cpu")) o.optDouble("cpu").toFloat() else null,
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Saves what the app already has loaded, then redraws the widgets. */
    suspend fun save(
        ctx: Context,
        torrents: List<Torrent>,
        transfer: Transfer?,
        queue: List<QueueItem>,
        calendar: List<CalItem>,
        unraid: UnraidOverview?,
        watching: Int?,
    ) {
        val o = JSONObject().put("t", System.currentTimeMillis())
        if (transfer != null) o.put("down", transfer.dlSpeed).put("up", transfer.upSpeed)
        val dl = JSONArray()
        val active = torrents.filter { it.progress < 1f && !it.paused }
        if (active.isNotEmpty()) {
            active.sortedByDescending { it.dlSpeed }.take(3).forEach {
                dl.put(JSONObject().put("a", it.name).put("p", it.progress.toDouble()).put("b", if (it.dlSpeed > 0) Fmt.eta(it.eta) else it.group))
            }
        } else {
            queue.take(3).forEach { dl.put(JSONObject().put("a", it.title).put("p", it.progress.toDouble()).put("b", Fmt.timeLeft(it.timeLeft))) }
        }
        o.put("dl", dl)
        val cal = JSONArray()
        calendar.filter { it.date.isAfter(Instant.now().minusSeconds(3 * 3600)) }.take(5).forEach { c ->
            cal.put(JSONObject().put("t", c.title).put("d", c.detail).put("w", Fmt.day(Fmt.localDate(c.date)) + if (c.kind.name == "TV") " " + Fmt.time(c.date) else ""))
        }
        o.put("cal", cal)
        if (unraid != null) {
            o.put("name", unraid.name).put("started", unraid.started)
                .put("running", unraid.containers.count { it.running }).put("containers", unraid.containers.size)
            if (unraid.capTotalKb > 0) o.put("storage", unraid.capUsedKb.toDouble() / unraid.capTotalKb)
            unraid.cpuPercent?.let { o.put("cpu", it.toDouble()) }
        }
        if (watching != null) o.put("watching", watching)
        prefs(ctx).edit().putString("snapshot", o.toString()).apply()
        Widgets.updateAll(ctx)
    }

    /** Fetches fresh data in the background (used by the 15-minute check). */
    suspend fun refresh(ctx: Context) {
        val all = ServiceStore.services.value
        if (all.isEmpty()) return
        val qbit = all.filter { it.type.isTorrent }
        val arr = all.filter { it.type.isArr }
        val torrents = qbit.flatMap { s -> runCatching { com.wellsey.rudder.data.TorrentClient.of(s)!!.torrents() }.getOrDefault(emptyList()) }
        val transfer = qbit.firstOrNull()?.let { runCatching { com.wellsey.rudder.data.TorrentClient.of(it)!!.transfer() }.getOrNull() }
        val queue = if (torrents.isEmpty()) arr.flatMap { s -> runCatching { ArrClient(s).queue() }.getOrDefault(emptyList()) } else emptyList()
        val calendar = arr.flatMap { s -> runCatching { ArrClient(s).calendar() }.getOrDefault(emptyList()) }.sortedBy { it.date }
        val unraid = all.firstOrNull { it.type == ServiceType.UNRAID }?.let { runCatching { UnraidClient(it).overview() }.getOrNull() }
        val watching = all.firstOrNull { it.type == ServiceType.JELLYSTAT }?.let { runCatching { JellystatClient(it).watching().size }.getOrNull() }
        save(ctx, torrents, transfer, queue, calendar, unraid, watching)
    }
}
