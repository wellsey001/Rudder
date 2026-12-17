package com.wellsey.rudder.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.wellsey.rudder.MainActivity
import com.wellsey.rudder.R
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.JellyfinClient
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.UnraidClient

/**
 * Checked every 15 minutes with the other alerts:
 * - server problems: hot or failing disks, a stopped array, parity errors
 * - downloads stuck waiting for a manual import
 * - someone starting to watch on Jellyfin (off by default)
 * Each problem is told once, and again only if it clears and comes back.
 */
object ServerAlerts {
    const val CHANNEL = "server"
    const val HOT_DISK = 50

    private var prefs: SharedPreferences? = null
    private fun prefs(ctx: Context) = prefs ?: ctx.getSharedPreferences("server_alerts", Context.MODE_PRIVATE).also { prefs = it }

    fun problemsEnabled(ctx: Context) = prefs(ctx).getBoolean("problems", true)
    fun setProblems(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("problems", on).apply()
    fun stuckEnabled(ctx: Context) = prefs(ctx).getBoolean("stuck", true)
    fun setStuck(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("stuck", on).apply()
    fun autoFixEnabled(ctx: Context) = prefs(ctx).getBoolean("autofix", true)
    fun setAutoFix(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("autofix", on).apply()
    fun watchingEnabled(ctx: Context) = prefs(ctx).getBoolean("watching", false)
    fun setWatching(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("watching", on).apply()

    /**
     * Looks after stuck imports on its own:
     * - a download waiting to import gets one retry
     * - if that didn't help and it has no usable file (or failed), it's skipped so a new copy is found
     * - anything moving into the library for over 45 minutes gets a heads-up
     * Each step is done once per download and told as a notification.
     */
    private suspend fun autoFix(ctx: Context, services: List<com.wellsey.rudder.data.ServiceConfig>) {
        val p = prefs(ctx)
        val notes = p.getStringSet("fixnotes", emptySet())!!.toMutableSet()
        val seen = HashSet<String>()
        val nowMs = System.currentTimeMillis()
        services.filter { it.type.isArr || it.type == ServiceType.LIDARR }.forEach { s ->
            val c = ArrClient(s)
            val app = s.type.label
            val queue = runCatching { c.queue() }.getOrNull() ?: return@forEach
            queue.forEach { q ->
                val id = "${s.id}:${q.downloadId.ifBlank { q.id.toString() }}"
                seen += id
                fun note(step: String) = notes.firstOrNull { it.startsWith("$step|$id|") }
                fun mark(step: String) = notes.add("$step|$id|$nowMs")
                fun at(step: String) = note(step)?.substringAfterLast('|')?.toLongOrNull()
                val d = com.wellsey.rudder.data.ImportDoctor.diagnose(q, app) ?: return@forEach
                val tab = if (s.type == ServiceType.LIDARR) "Music" else "Downloads"
                when {
                    q.importing -> {
                        if (note("importing") == null) mark("importing")
                        val since = at("importing") ?: nowMs
                        if (nowMs - since > 45 * 60_000 && note("slow") == null) {
                            mark("slow")
                            post(ctx, s.type, "${q.title} is taking a long time to import", listOf(
                                "$app has been moving it into your library for 45 minutes. Downloads > Check my import setup shows why."
                            ), tab, "slow:$id")
                        }
                    }
                    q.stuck && com.wellsey.rudder.data.ImportFix.Retry in d.fixes && note("retry") == null -> {
                        if (runCatching { c.retryImport(q) }.isSuccess) {
                            mark("retry")
                            post(ctx, s.type, "Retried importing ${q.title}", listOf("${d.headline}. $app is having another go."), tab, "retry:$id")
                        }
                    }
                    q.stuck && (d.headline.startsWith("No usable") || d.headline.startsWith("The download failed")) &&
                        (at("retry") ?: 0L).let { it == 0L || nowMs - it > 30 * 60_000 } && note("skip") == null -> {
                        if (runCatching { c.removeFromQueue(q.id, blocklist = true) }.isSuccess) {
                            mark("skip")
                            post(ctx, s.type, "Looking for another copy of ${q.title}", listOf("${d.headline}, so $app skipped that release and is searching again."), tab, "skip:$id")
                        }
                    }
                }
            }
        }
        // Forget downloads that have gone, keep the rest.
        p.edit().putStringSet("fixnotes", notes.filter { it.split('|').getOrNull(1) in seen }.toSet()).apply()
    }

    fun createChannel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Server and downloads", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Disk and array problems, stuck downloads and who's watching"
            }
        )
    }

    suspend fun check(ctx: Context) {
        val services = ServiceStore.services.value
        val p = prefs(ctx)
        val before = p.getStringSet("told", emptySet())!!
        val now = HashSet<String>()

        if (problemsEnabled(ctx)) {
            services.filter { it.type == ServiceType.UNRAID }.forEach { s ->
                val o = runCatching { UnraidClient(s).overview() }.getOrNull() ?: return@forEach
                val issues = mutableListOf<Pair<String, String>>()
                if (!o.started) issues += "array:${s.id}" to "The array isn't started (${o.arrayState.lowercase().replace('_', ' ')})"
                o.disks.forEach { d ->
                    if (!d.healthy) issues += "disk:${s.id}:${d.id}" to "${d.name} needs a look (${d.status.removePrefix("DISK_").lowercase().replace('_', ' ')})"
                    val t = d.temp
                    if (t != null && t >= HOT_DISK) issues += "hot:${s.id}:${d.id}" to "${d.name} is running hot at $t°C"
                    if (d.errors > 0) issues += "err:${s.id}:${d.id}:${d.errors}" to "${d.name} has ${d.errors} errors"
                }
                o.parity?.takeIf { it.errors > 0 && !it.running }?.let { issues += "parity:${s.id}:${it.errors}" to "Parity check found ${it.errors} errors" }
                issues.forEach { now += it.first }
                val fresh = issues.filter { it.first !in before }
                if (fresh.isNotEmpty()) post(ctx, ServiceType.UNRAID, "${s.name}: ${if (fresh.size == 1) "something needs a look" else "${fresh.size} things need a look"}", fresh.map { it.second }, "Server", "unraid:${s.id}")
            }
        }

        if (problemsEnabled(ctx)) {
            // Prowlarr: indexers that have started failing.
            services.filter { it.type == ServiceType.PROWLARR }.forEach { s ->
                val bad = runCatching { com.wellsey.rudder.data.ProwlarrClient(s).indexers() }.getOrDefault(emptyList()).filter { it.troubled }
                bad.forEach { now += "ix:${s.id}:${it.id}" }
                val fresh = bad.filter { "ix:${s.id}:${it.id}" !in before }
                if (fresh.isNotEmpty()) post(
                    ctx, ServiceType.PROWLARR, if (fresh.size == 1) "${fresh[0].name} is failing" else "${fresh.size} indexers are failing",
                    fresh.map { ix -> if (ix.failing) "${ix.name}: paused by Prowlarr after errors" else "${ix.name}: ${ix.failRate ?: 0}% of searches failing" },
                    "Indexers", "ix:${s.id}"
                )
            }
            // Uptime Kuma: anything that's gone down.
            services.filter { it.type == ServiceType.UPTIME_KUMA }.forEach { s ->
                val down = runCatching { com.wellsey.rudder.data.KumaClient(s).monitors() }.getOrDefault(emptyList()).filter { it.status == 0 }
                down.forEach { now += "kuma:${s.id}:${it.name}" }
                val fresh = down.filter { "kuma:${s.id}:${it.name}" !in before }
                if (fresh.isNotEmpty()) post(
                    ctx, ServiceType.UPTIME_KUMA, if (fresh.size == 1) run { com.wellsey.rudder.ui.theme.Looks.init(ctx); com.wellsey.rudder.ui.theme.Say.offline(fresh[0].name) ?: "${fresh[0].name} is down" } else "${fresh.size} things are down",
                    fresh.map { "${it.name} isn't answering" }, "Server", "kuma:${s.id}"
                )
            }
        }

        if (autoFixEnabled(ctx)) autoFix(ctx, services)

        if (stuckEnabled(ctx)) {
            services.filter { it.type.isArr || it.type == ServiceType.LIDARR }.forEach { s ->
                val stuck = runCatching { ArrClient(s).queue() }.getOrDefault(emptyList()).filter { it.stuck }
                stuck.forEach { now += "stuck:${s.id}:${it.downloadId}" }
                val fresh = stuck.filter { "stuck:${s.id}:${it.downloadId}" !in before }
                if (fresh.isNotEmpty()) {
                    post(
                        ctx, s.type, "${fresh.size} ${if (fresh.size == 1) "download needs" else "downloads need"} a hand",
                        fresh.map { "${it.title}: ${it.problem ?: "waiting to be imported"}" }, if (s.type == ServiceType.LIDARR) "Music" else "Downloads", "stuck:${s.id}"
                    )
                }
            }
        }

        if (watchingEnabled(ctx)) {
            services.filter { it.type == ServiceType.PLEX }.forEach { s ->
                val playing = runCatching { com.wellsey.rudder.data.PlexClient(s).overview().playing }.getOrDefault(emptyList())
                val keys = playing.map { "watch:${s.id}:${it.user}:${it.title}:${it.detail}" }
                now += keys
                playing.filterIndexed { i, _ -> keys[i] !in before }.forEach { w ->
                    post(ctx, ServiceType.PLEX, run { com.wellsey.rudder.ui.theme.Looks.init(ctx); com.wellsey.rudder.ui.theme.Say.watching(w.user, w.title) ?: "${w.user} is watching ${w.title}" }, listOf(listOf(w.detail, "on ${w.player}").filter { it.isNotBlank() && it != "on " }.joinToString(" · ")), "Watch", "watch:${s.id}:${w.user}")
                }
            }
            services.filter { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY }.forEach { s ->
                val playing = runCatching { JellyfinClient(s).sessions() }.getOrDefault(emptyList()).filter { it.playing != null }
                val keys = playing.map { "watch:${s.id}:${it.id}:${it.playing!!.id}" }
                now += keys
                val fresh = playing.filterIndexed { i, _ -> keys[i] !in before }
                fresh.forEach { w ->
                    val item = w.playing!!
                    post(ctx, s.type, run { com.wellsey.rudder.ui.theme.Looks.init(ctx); com.wellsey.rudder.ui.theme.Say.watching(w.user, item.series ?: item.name) ?: "${w.user} is watching ${item.series ?: item.name}" }, listOf(listOfNotNull(if (item.series != null) item.label else null, "on ${w.device}").joinToString(" · ")), "Watch", "watch:${s.id}:${w.id}")
                }
            }
        }
        p.edit().putStringSet("told", now).apply()
    }

    /** The evening round-up (no Inbox entry, it's just a summary). */
    fun postSummary(ctx: Context, title: String, lines: List<String>) = post(ctx, ServiceType.SONARR, title, lines, "Home", "daily-summary", inbox = false)

    private fun post(ctx: Context, type: ServiceType, title: String, lines: List<String>, tab: String, tag: String, inbox: Boolean = true) {
        if (inbox) Inbox.add(ctx, type, title, lines.take(6).joinToString("\n"), tab)
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            ctx, tag.hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rudder)
            .setColor(type.colour.toInt())
            .setLargeIcon(MascotIcon.bitmap(ctx, type))
            .setContentTitle(title)
            .setContentText(lines.first())
            .setAutoCancel(true)
            .setContentIntent(open)
        if (lines.size > 1) b.setStyle(NotificationCompat.InboxStyle().also { st -> lines.take(6).forEach { st.addLine(it) } })
        else b.setStyle(NotificationCompat.BigTextStyle().bigText(lines.first()))
        try {
            NotificationManagerCompat.from(ctx).notify(tag.hashCode(), b.build())
        } catch (_: SecurityException) {
        }
    }
}
