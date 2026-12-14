package com.wellsey.rudder.notify

import android.content.Context
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Reach
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.TorrentClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * An optional evening round-up: what's ready to watch today, requests waiting, what's still
 * downloading and whether every service is up. Off until you turn it on; sent once a day.
 */
object DailySummary {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("daily_summary", Context.MODE_PRIVATE)

    fun enabled(ctx: Context) = prefs(ctx).getBoolean("on", false)
    fun hour(ctx: Context) = prefs(ctx).getInt("hour", 19)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("on", on).apply()
    fun setHour(ctx: Context, h: Int) = prefs(ctx).edit().putInt("hour", h.coerceIn(0, 23)).putString("sent", "").apply()

    /** Called by the regular background check; sends once the chosen hour has passed. */
    suspend fun maybeSend(ctx: Context) {
        if (!enabled(ctx)) return
        val today = LocalDate.now().toString()
        if (prefs(ctx).getString("sent", "") == today) return
        if (LocalTime.now().hour < hour(ctx)) return
        send(ctx)
        prefs(ctx).edit().putString("sent", today).apply()
    }

    /** Builds and posts the summary now (also used by "Send one now"). */
    suspend fun send(ctx: Context) {
        val lines = build()
        ServerAlerts.postSummary(ctx, "Today on your server", lines)
    }

    suspend fun build(): List<String> = coroutineScope {
        val services = ServiceStore.services.value
        val since = Instant.now().truncatedTo(ChronoUnit.DAYS)
        val ready = services.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR }
            .map { s -> async { runCatching { ArrClient(s).imported(since) }.getOrDefault(emptyList()) } }
        val requests = services.filter { it.type == ServiceType.SEERR }
            .map { s -> async { runCatching { SeerrClient(s).requests("pending", 50).size }.getOrDefault(0) } }
        val torrents = services.filter { it.type.isTorrent }
            .map { s -> async { runCatching { TorrentClient.of(s)!!.torrents() }.getOrDefault(emptyList()) } }
        val up = services.map { s -> async { s.name to runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Reach.works(Reach.base(s), s) } }.getOrDefault(false) } }

        val got = ready.awaitAll().flatten().distinct()
        val waiting = requests.awaitAll().sum()
        val tl = torrents.awaitAll().flatten()
        val downloading = tl.count { it.progress < 1f }
        val down = up.awaitAll().filter { !it.second }.map { it.first }

        buildList {
            add(
                when (got.size) {
                    0 -> "Nothing new to watch today"
                    1 -> "Ready to watch: ${got[0]}"
                    else -> "${got.size} new to watch: ${got.take(3).joinToString(", ")}${if (got.size > 3) "…" else ""}"
                }
            )
            if (waiting > 0) add("$waiting request${if (waiting == 1) "" else "s"} waiting for you")
            if (downloading > 0) add("$downloading still downloading")
            add(if (down.isEmpty()) "All ${services.size} services are up" else "Not answering: ${down.joinToString(", ")}")
        }
    }
}
