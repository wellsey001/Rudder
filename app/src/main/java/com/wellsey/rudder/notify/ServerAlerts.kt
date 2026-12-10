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
    fun watchingEnabled(ctx: Context) = prefs(ctx).getBoolean("watching", false)
    fun setWatching(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("watching", on).apply()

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
            // Uptime Kuma: anything that's gone down.
            services.filter { it.type == ServiceType.UPTIME_KUMA }.forEach { s ->
                val down = runCatching { com.wellsey.rudder.data.KumaClient(s).monitors() }.getOrDefault(emptyList()).filter { it.status == 0 }
                down.forEach { now += "kuma:${s.id}:${it.name}" }
                val fresh = down.filter { "kuma:${s.id}:${it.name}" !in before }
                if (fresh.isNotEmpty()) post(
                    ctx, ServiceType.UPTIME_KUMA, if (fresh.size == 1) "${fresh[0].name} is down" else "${fresh.size} things are down",
                    fresh.map { "${it.name} isn't answering" }, "Server", "kuma:${s.id}"
                )
            }
        }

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
            services.filter { it.type == ServiceType.JELLYFIN }.forEach { s ->
                val playing = runCatching { JellyfinClient(s).sessions() }.getOrDefault(emptyList()).filter { it.playing != null }
                val keys = playing.map { "watch:${s.id}:${it.id}:${it.playing!!.id}" }
                now += keys
                val fresh = playing.filterIndexed { i, _ -> keys[i] !in before }
                fresh.forEach { w ->
                    val item = w.playing!!
                    post(ctx, ServiceType.JELLYFIN, "${w.user} is watching ${item.series ?: item.name}", listOf(listOfNotNull(if (item.series != null) item.label else null, "on ${w.device}").joinToString(" · ")), "Watch", "watch:${s.id}:${w.id}")
                }
            }
        }
        p.edit().putStringSet("told", now).apply()
    }

    private fun post(ctx: Context, type: ServiceType, title: String, lines: List<String>, tab: String, tag: String) {
        Inbox.add(ctx, type, title, lines.take(6).joinToString("\n"), tab)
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
