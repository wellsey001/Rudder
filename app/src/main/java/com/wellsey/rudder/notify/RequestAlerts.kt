package com.wellsey.rudder.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wellsey.rudder.MainActivity
import com.wellsey.rudder.R
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.SeerrRequest
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Notifications for new Seerr requests. A background job checks Seerr about every 15 minutes
 * (Android's shortest interval) and posts each new request with Approve / Decline buttons.
 */
object RequestAlerts {
    const val CHANNEL = "seerr_requests"
    private const val WORK = "seerr-requests"
    private var prefs: SharedPreferences? = null

    private fun prefs(ctx: Context): SharedPreferences =
        prefs ?: ctx.getSharedPreferences("request_alerts", Context.MODE_PRIVATE).also { prefs = it }

    fun enabled(ctx: Context) = prefs(ctx).getBoolean("enabled", true)

    fun setEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("enabled", on).apply()
        schedule(ctx)
    }

    fun createChannel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Seerr requests", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When someone requests a film or TV show"
            }
        )
    }

    /** Starts or stops the background check, depending on whether there's a Seerr service and alerts are on. */
    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        // One background check runs for everything: requests, "ready to watch" and widgets.
        if (ServiceStore.services.value.isEmpty()) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val req = PeriodicWorkRequestBuilder<RequestWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Requests you've seen in the app don't need a notification. */
    fun markSeen(ctx: Context, requests: List<SeerrRequest>) {
        if (requests.isEmpty()) return
        val p = prefs(ctx)
        val seen = p.getStringSet("seen", emptySet())!!.toMutableSet()
        if (seen.addAll(requests.map { it.key })) p.edit().putStringSet("seen", seen.toList().takeLast(500).toSet()).apply()
        requests.forEach { cancel(ctx, it) }
    }

    fun cancel(ctx: Context, r: SeerrRequest) = cancel(ctx, r.key)
    fun cancel(ctx: Context, key: String) = NotificationManagerCompat.from(ctx).cancel(key.hashCode())

    /** Posts any pending requests not seen before. The very first check only remembers what's there. */
    suspend fun check(ctx: Context) {
        val p = prefs(ctx)
        for (s in ServiceStore.services.value.filter { it.type == ServiceType.SEERR }) {
            val pending = try {
                SeerrClient(s).requests("pending", 20)
            } catch (e: Exception) {
                continue
            }
            val seen = p.getStringSet("seen", emptySet())!!.toMutableSet()
            val firstRun = !p.getBoolean("ready:${s.id}", false)
            val fresh = pending.filter { it.key !in seen }
            if (!firstRun) fresh.take(5).forEach { postRequest(ctx, it, withActions = true) }
            seen.addAll(pending.map { it.key })
            p.edit().putStringSet("seen", seen.toList().takeLast(500).toSet()).putBoolean("ready:${s.id}", true).apply()
        }
    }

    private fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openIntent(ctx: Context, code: Int) = PendingIntent.getActivity(
        ctx, code,
        Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "Requests")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** A plain notification, e.g. for Seerr's test button. */
    fun postSimple(ctx: Context, title: String, text: String) {
        Inbox.add(ctx, com.wellsey.rudder.data.ServiceType.SEERR, title, text, "Requests")
        if (!canNotify(ctx)) return
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rudder)
            .setLargeIcon(MascotIcon.bitmap(ctx, com.wellsey.rudder.data.ServiceType.SEERR))
            .setColor(0xFFFF8A4C.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, 1))
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(title.hashCode(), n)
        } catch (_: SecurityException) {
        }
    }

    /** Posts a request notification. Each request only ever notifies once. */
    suspend fun postRequest(ctx: Context, r: SeerrRequest, withActions: Boolean) {
        if (!canNotify(ctx)) return
        val p = prefs(ctx)
        val notified = p.getStringSet("notified", emptySet())!!.toMutableSet()
        if (!notified.add(r.key)) return
        val seen = p.getStringSet("seen", emptySet())!!.toMutableSet().apply { add(r.key) }
        p.edit()
            .putStringSet("notified", notified.toList().takeLast(500).toSet())
            .putStringSet("seen", seen.toList().takeLast(500).toSet())
            .apply()
        val id = r.key.hashCode()
        Inbox.add(
            ctx, com.wellsey.rudder.data.ServiceType.SEERR,
            "${r.requestedBy} requested ${if (r.tv) "a show" else "a film"}" + if (withActions) "" else " (auto-approved)",
            r.title + (if (r.year.isNotBlank()) " (${r.year})" else "") + (if (r.seasonsLabel.isNotBlank()) " · ${r.seasonsLabel}" else ""),
            "Requests",
        )
        val open = openIntent(ctx, id)
        fun action(act: String, code: Int) = PendingIntent.getBroadcast(
            ctx, id + code,
            Intent(ctx, RequestActionReceiver::class.java).setAction(act)
                .putExtra("service", r.serviceId).putExtra("id", r.id).putExtra("key", r.key).putExtra("title", r.title),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val what = buildString {
            append(r.title)
            if (r.year.isNotBlank()) append(" (${r.year})")
            if (r.seasonsLabel.isNotBlank()) append(" · ${r.seasonsLabel}")
            if (r.is4k) append(" · 4K")
        }
        val poster = r.poster?.let { url ->
            withContext(Dispatchers.IO) {
                try {
                    URL(url).openStream().use { BitmapFactory.decodeStream(it) }
                } catch (e: Exception) {
                    null
                }
            }
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rudder)
            .setColor(0xFFFF8A4C.toInt())
            .setContentTitle("${r.requestedBy} requested ${if (r.tv) "a show" else "a film"}" + if (withActions) "" else " (auto-approved)")
            .setContentText(what)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(what, r.overview.take(200)).filter { it.isNotBlank() }.joinToString("\n")))
            .setLargeIcon((poster as Bitmap?) ?: MascotIcon.bitmap(ctx, com.wellsey.rudder.data.ServiceType.SEERR))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .apply {
                if (withActions && r.id > 0) {
                    addAction(0, "Approve", action(RequestActionReceiver.APPROVE, 1))
                    addAction(0, "Decline", action(RequestActionReceiver.DECLINE, 2))
                }
            }
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}

class RequestWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        ServiceStore.init(applicationContext)
        val ctx = applicationContext
        if (RequestAlerts.enabled(ctx)) runCatching { RequestAlerts.check(ctx) }
        runCatching { DownloadAlerts.check(ctx) }
        runCatching { ServerAlerts.check(ctx) }
        runCatching { DailySummary.maybeSend(ctx) }
        runCatching { Tidy.check(ctx) }
        runCatching { DeadDownloads.check(ctx) }
        runCatching { com.wellsey.rudder.widget.WidgetData.refresh(ctx) }
        return Result.success()
    }
}

/** Approve / Decline straight from the notification. */
class RequestActionReceiver : BroadcastReceiver() {
    companion object {
        const val APPROVE = "com.wellsey.rudder.APPROVE"
        const val DECLINE = "com.wellsey.rudder.DECLINE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        ServiceStore.init(app)
        val s = ServiceStore.get(intent.getStringExtra("service") ?: return) ?: return
        val id = intent.getIntExtra("id", 0)
        val key = intent.getStringExtra("key") ?: ""
        val title = intent.getStringExtra("title") ?: "Request"
        val approve = intent.action == APPROVE
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            val ok = try {
                if (approve) SeerrClient(s).approve(id) else SeerrClient(s).decline(id)
                true
            } catch (e: Exception) {
                false
            }
            RequestAlerts.cancel(app, key)
            Toast.makeText(
                app,
                if (!ok) "Couldn't reach Seerr. Try again in Rudder." else if (approve) "Approved $title" else "Declined $title",
                Toast.LENGTH_SHORT
            ).show()
            pending.finish()
        }
    }
}
