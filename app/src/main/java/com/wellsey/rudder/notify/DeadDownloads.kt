package com.wellsey.rudder.notify

import android.content.Context
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.TorrentClient
import org.json.JSONObject

/**
 * Optional clean-up of dead torrents: anything stuck with no seeds for a few days. If Sonarr, Radarr
 * or Lidarr asked for it, it's removed, blocklisted and they look for another copy. Torrents you added
 * yourself are never removed; you just get told about them once.
 */
object DeadDownloads {
    private const val DAY = 24 * 60 * 60 * 1000L
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("dead_downloads", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = prefs(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("on", on).apply()
    fun days(ctx: Context) = prefs(ctx).getInt("days", 3)
    fun setDays(ctx: Context, d: Int) = prefs(ctx).edit().putInt("days", d).apply()

    private fun isDead(state: String, seeds: Int) = seeds == 0 && (state == "stalledDL" || state == "metaDL" || state == "forcedMetaDL")

    suspend fun check(ctx: Context) {
        if (!enabled(ctx)) return
        val p = prefs(ctx)
        val since = runCatching { JSONObject(p.getString("since", "{}")!!) }.getOrDefault(JSONObject())
        val told = p.getStringSet("told", emptySet())!!.toMutableSet()
        val now = System.currentTimeMillis()
        val services = ServiceStore.services.value
        val stillDead = mutableSetOf<String>()
        val overdue = mutableListOf<com.wellsey.rudder.data.Torrent>()

        for (s in services) {
            val c = TorrentClient.of(s) ?: continue
            val list = runCatching { c.torrents() }.getOrNull() ?: continue
            for (t in list) {
                if (t.progress >= 1f || !isDead(t.state, t.seeds)) continue
                val key = "${s.id}:${t.hash}"
                stillDead += key
                val first = since.optLong(key, 0).takeIf { it > 0 } ?: now.also { since.put(key, it) }
                if (now - first >= days(ctx) * DAY) overdue += t
            }
        }
        // Forget anything that came back to life or has gone.
        since.keys().asSequence().toList().filter { it !in stillDead }.forEach { since.remove(it) }

        if (overdue.isNotEmpty()) {
            val queues = services.filter { it.type.isArr || it.type == com.wellsey.rudder.data.ServiceType.LIDARR }.associateWith { s -> runCatching { ArrClient(s).queue() }.getOrDefault(emptyList()) }
            val replaced = mutableListOf<String>()
            val manual = mutableListOf<String>()
            for (t in overdue) {
                val hit = queues.entries.firstNotNullOfOrNull { (s, q) -> q.firstOrNull { it.downloadId.equals(t.hash, true) }?.let { s to it } }
                if (hit != null) {
                    // Blocklist it and let Sonarr/Radarr/Lidarr look for another copy.
                    if (runCatching { ArrClient(hit.first).removeFromQueue(hit.second.id, blocklist = true) }.isSuccess) {
                        replaced += t.name
                        since.remove("${t.serviceId}:${t.hash}")
                    }
                } else if ("${t.serviceId}:${t.hash}" !in told) {
                    manual += t.name
                    told += "${t.serviceId}:${t.hash}"
                }
            }
            if (replaced.isNotEmpty()) ServerAlerts.postSummary(
                ctx, "Swapped ${replaced.size} dead download${if (replaced.size == 1) "" else "s"}",
                replaced.take(6).map { "$it: no seeds for ${days(ctx)}+ days, looking for another copy" }
            )
            if (manual.isNotEmpty()) ServerAlerts.postSummary(
                ctx, "${manual.size} download${if (manual.size == 1) " has" else "s have"} had no seeds for ${days(ctx)}+ days",
                manual.take(6).map { "$it (added by hand, so left alone)" }
            )
        }
        p.edit().putString("since", since.toString()).putStringSet("told", told.filter { it in stillDead }.toSet()).apply()
    }
}
