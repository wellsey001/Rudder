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
import com.wellsey.rudder.data.QbitClient
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import java.time.Instant

/**
 * "Ready to watch" when Sonarr or Radarr imports something, and (optionally) when a
 * qBittorrent download finishes. Runs with the background check about every 15 minutes.
 */
object DownloadAlerts {
    const val CHANNEL = "downloads"
    private var prefs: SharedPreferences? = null
    private fun prefs(ctx: Context) = prefs ?: ctx.getSharedPreferences("download_alerts", Context.MODE_PRIVATE).also { prefs = it }

    fun readyEnabled(ctx: Context) = prefs(ctx).getBoolean("ready", true)
    fun setReady(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("ready", on).apply()
    fun torrentEnabled(ctx: Context) = prefs(ctx).getBoolean("torrent", false)
    fun setTorrent(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("torrent", on).apply()

    fun createChannel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Ready to watch", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a new episode or film is downloaded and ready"
            }
        )
    }

    suspend fun check(ctx: Context) {
        val p = prefs(ctx)
        val now = Instant.now()
        if (readyEnabled(ctx)) {
            val since = p.getLong("since", 0)
            if (since > 0) {
                val items = ServiceStore.services.value.filter { it.type.isArr }.flatMap { s ->
                    runCatching { ArrClient(s).importedItems(Instant.ofEpochMilli(since)).map { Triple(it.first, it.second, s.type) } }.getOrDefault(emptyList())
                }
                // All from one show or film: the notification opens it.
                val keys = items.map { it.second }.distinct()
                val tab = if (items.isNotEmpty() && items.all { it.third == ServiceType.RADARR }) "Films" else "Shows"
                post(ctx, "Ready to watch", items.map { it.first }, "ready", keys.singleOrNull(), tab)
            }
            p.edit().putLong("since", now.toEpochMilli()).apply()
        }
        if (torrentEnabled(ctx)) {
            val active = p.getStringSet("active", emptySet())!!
            val all = ServiceStore.services.value.filter { it.type.isTorrent }.flatMap { s ->
                runCatching { com.wellsey.rudder.data.TorrentClient.of(s)!!.torrents() }.getOrDefault(emptyList())
            }
            if (all.isNotEmpty()) {
                val finished = all.filter { it.progress >= 1f && it.hash in active }.map { it.name }
                post(ctx, "Download finished", finished, "torrent")
                p.edit().putStringSet("active", all.filter { it.progress < 1f }.map { it.hash }.toSet()).apply()
            }
        }
    }

    private fun post(ctx: Context, heading: String, titles: List<String>, group: String, item: String? = null, tab: String = if (group == "ready") "Shows" else "Downloads") {
        if (titles.isEmpty()) return
        Inbox.add(
            ctx, if (group == "ready") ServiceType.SONARR else ServiceType.QBITTORRENT,
            if (titles.size == 1) heading else "$heading: ${titles.size} new", titles.take(6).joinToString(", ") + if (titles.size > 6) " and ${titles.size - 6} more" else "",
            tab, item,
        )
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, (group + (item ?: "")).hashCode(),
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab).apply { item?.let { putExtra(MainActivity.EXTRA_ITEM, it) } }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rudder)
            .setColor(0xFFFF8A4C.toInt())
            // Telly brings news of things ready to watch; Nimbus of finished torrents.
            .setLargeIcon(MascotIcon.bitmap(ctx, if (group == "ready") ServiceType.SONARR else ServiceType.QBITTORRENT))
            .setAutoCancel(true)
            .setContentIntent(open)
        if (titles.size == 1) {
            com.wellsey.rudder.ui.theme.Looks.init(ctx); 
            b.setContentTitle(com.wellsey.rudder.ui.theme.Say.ready(titles[0]) ?: heading).setContentText(titles[0])
        } else {
            val style = NotificationCompat.InboxStyle()
            titles.take(6).forEach { style.addLine(it) }
            if (titles.size > 6) style.setSummaryText("and ${titles.size - 6} more")
            b.setContentTitle("$heading: ${titles.size} new").setContentText(titles.take(3).joinToString(", ")).setStyle(style)
        }
        try {
            NotificationManagerCompat.from(ctx).notify((group + System.currentTimeMillis()).hashCode(), b.build())
        } catch (_: SecurityException) {
        }
    }
}
