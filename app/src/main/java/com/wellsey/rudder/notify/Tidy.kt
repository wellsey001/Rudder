package com.wellsey.rudder.notify

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.wellsey.rudder.MainActivity
import com.wellsey.rudder.R
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.JellyfinClient
import com.wellsey.rudder.data.PlexClient
import com.wellsey.rudder.data.SeerrClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.wellsey.rudder.util.Fmt
import org.json.JSONObject
import java.time.Duration
import java.time.Instant

/**
 * Optional tidy-up rules: films and shows (by default only ones requested through Seerr) are deleted a
 * set number of days after they were watched all the way through, by the person who asked for them
 * if Rudder can tell. You're warned first with a Keep button; favourites and kept items are never touched,
 * and the request can be cleared in Seerr so it can be asked for again.
 */
object Tidy {
    private const val DAY = 24 * 60 * 60 * 1000L
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("tidy", Context.MODE_PRIVATE)

    /** Whether any tidy-up rule is on. */
    fun enabled(ctx: Context) = afterWatching(ctx) || unwatched(ctx)
    /** Rule 1: delete a while after it's been watched. */
    fun afterWatching(ctx: Context) = prefs(ctx).getBoolean("on", false)
    fun setEnabled(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("on", on).putLong("last", 0).apply()
    /** Rule 2: delete Seerr requests nobody has started watching after a while. */
    fun unwatched(ctx: Context) = prefs(ctx).getBoolean("unwatched", false)
    fun setUnwatched(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("unwatched", on).putLong("last", 0).apply()
    fun unwatchedDays(ctx: Context) = prefs(ctx).getInt("unwatchedDays", 90)
    fun setUnwatchedDays(ctx: Context, d: Int) = prefs(ctx).edit().putInt("unwatchedDays", d).putLong("last", 0).apply()
    fun days(ctx: Context) = prefs(ctx).getInt("days", 30)
    fun setDays(ctx: Context, d: Int) = prefs(ctx).edit().putInt("days", d).putLong("last", 0).apply()
    fun shows(ctx: Context) = prefs(ctx).getBoolean("shows", true)
    fun setShows(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("shows", on).putLong("last", 0).apply()
    fun films(ctx: Context) = prefs(ctx).getBoolean("films", true)
    fun setFilms(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("films", on).putLong("last", 0).apply()
    /** Only things asked for through Seerr (true), or everything in Sonarr/Radarr. */
    fun seerrOnly(ctx: Context) = prefs(ctx).getBoolean("seerrOnly", true)
    fun setSeerrOnly(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("seerrOnly", on).putLong("last", 0).apply()
    /** Wait until the person who asked for it has watched it, not just anyone. */
    fun requester(ctx: Context) = prefs(ctx).getBoolean("requester", true)
    fun setRequester(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("requester", on).putLong("last", 0).apply()
    /** Never delete anything someone has favourited. */
    fun favourites(ctx: Context) = prefs(ctx).getBoolean("favourites", true)
    fun setFavourites(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("favourites", on).putLong("last", 0).apply()
    /** Also clear it in Seerr, so it can be requested again later. */
    fun clearSeerr(ctx: Context) = prefs(ctx).getBoolean("clearSeerr", true)
    fun setClearSeerr(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("clearSeerr", on).apply()
    /** How many days' warning before deleting. */
    fun warnDays(ctx: Context) = prefs(ctx).getInt("warn", 1)
    fun setWarnDays(ctx: Context, d: Int) = prefs(ctx).edit().putInt("warn", d).apply()

    fun kept(ctx: Context): Set<String> = prefs(ctx).getStringSet("kept", emptySet())!!
    fun isKept(ctx: Context, key: String) = key in kept(ctx)
    fun setKept(ctx: Context, key: String, keep: Boolean) {
        val now = kept(ctx).toMutableSet()
        if (keep) now += key else now -= key
        val pending = pending(ctx).apply { if (keep) remove(key) }
        prefs(ctx).edit().putStringSet("kept", now).putString("pending", JSONObject(pending as Map<*, *>).toString()).apply()
        if (keep) NotificationManagerCompat.from(ctx).cancel(("tidy:$key").hashCode())
    }

    /** Items warned about: key → when they'll be deleted. */
    private fun pending(ctx: Context): MutableMap<String, Long> {
        val o = runCatching { JSONObject(prefs(ctx).getString("pending", "{}")!!) }.getOrDefault(JSONObject())
        return o.keys().asSequence().associateWith { o.optLong(it) }.toMutableMap()
    }

    /** When [key] is due to be tidied away, if it's been warned about. */
    fun dueAt(ctx: Context, key: String): Long? = pending(ctx)[key]

    /** Something the rules would delete, and why. */
    data class Candidate(
        val media: Media,
        /** When it was last watched (null for the unwatched rule). */
        val lastWatched: Instant?,
        /** Why it's going, in a few words. */
        val reason: String,
        val requesters: Set<String>,
        val seerr: Pair<String, Int>?,
        val dueAt: Long?,
        val since: Instant,
    )

    /** What the rules would tidy away right now (used by the background check and the preview). */
    suspend fun candidates(ctx: Context): List<Candidate> = coroutineScope {
        val services = ServiceStore.services.value
        val servers = services.filter { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY || it.type == ServiceType.PLEX }
        val people = servers.filter { it.type != ServiceType.PLEX }
            .map { s -> async { runCatching { JellyfinClient(s).everyone() }.getOrDefault(emptyList()) } }
        val plex = servers.filter { it.type == ServiceType.PLEX }.map { s -> async { runCatching { PlexClient(s).activity() }.getOrDefault(emptyMap<String, Instant?>() to emptySet()) } }
        val seerrs = services.filter { it.type == ServiceType.SEERR }
            .map { s -> async { s.id to runCatching { SeerrClient(s).asked() }.getOrDefault(emptyList()) } }
        val arrs = services.filter { (films(ctx) && it.type == ServiceType.RADARR) || (shows(ctx) && it.type == ServiceType.SONARR) }
            .map { s -> async { runCatching { ArrClient(s).library() }.getOrDefault(emptyList()) } }

        val users = people.awaitAll().flatten()
        val anyone = HashMap<String, Instant?>()
        fun merge(m: Map<String, Instant?>) = m.forEach { (k, v) -> val c = anyone[k]; anyone[k] = if (c == null || (v != null && v.isAfter(c))) v else c }
        users.forEach { merge(it.watched) }
        val plexDone = plex.awaitAll()
        plexDone.forEach { merge(it.first) }
        val anyoneStarted = users.flatMap { it.started }.toSet() + plexDone.flatMap { it.second } + anyone.keys
        val favs = if (favourites(ctx)) users.flatMap { it.favourites }.toSet() else emptySet()
        val asked = seerrs.awaitAll()
        val library = arrs.awaitAll().flatten()

        val cutoff = Instant.now().minus(Duration.ofDays(days(ctx).toLong()))
        val unwatchedCutoff = Instant.now().minus(Duration.ofDays(unwatchedDays(ctx).toLong()))
        val kept = kept(ctx)
        val pending = pending(ctx)
        library.mapNotNull { m ->
            if (!m.inLibrary || m.sizeOnDisk <= 0 || m.key in kept) return@mapNotNull null
            val tmdb = m.raw.optInt("tmdbId")
            val tvdb = m.raw.optInt("tvdbId")
            val keys = buildList {
                if (tmdb > 0) add("tmdb:$tmdb")
                if (tvdb > 0) add("tvdb:$tvdb")
                add("title:${m.title.lowercase()}|${m.year}")
            }
            if (keys.any { it in favs }) return@mapNotNull null
            // Which Seerr request (if any) this came from.
            val tv = m.kind == Kind.TV
            val req = asked.firstNotNullOfOrNull { (sid, list) ->
                list.firstOrNull { a -> a.tv == tv && ((a.tmdbId > 0 && a.tmdbId == tmdb) || (tv && a.tvdbId > 0 && a.tvdbId == tvdb)) }?.let { sid to it }
            }
            val names = req?.second?.requesters.orEmpty()
            // If the person who asked is on Jellyfin/Emby, it's their viewing that counts.
            val theirs = if (requester(ctx) && names.isNotEmpty()) users.filter { it.name.lowercase() in names } else emptyList()
            val seerrRef = req?.let { it.first to it.second.mediaId }

            // Rule 1: watched all the way through, a while ago.
            if (afterWatching(ctx) && (!seerrOnly(ctx) || req != null)) {
                val last: Instant? = if (theirs.isNotEmpty()) {
                    theirs.mapNotNull { u -> keys.firstOrNull { it in u.watched }?.let { u.watched[it] ?: Instant.EPOCH } }.maxOrNull()
                } else keys.firstOrNull { it in anyone }?.let { anyone[it] ?: Instant.EPOCH }
                if (last != null && last != Instant.EPOCH && last.isBefore(cutoff)) {
                    return@mapNotNull Candidate(m, last, "watched over ${days(ctx)} days ago", names, seerrRef, pending[m.key], last)
                }
            }

            // Rule 2: asked for through Seerr, but nobody (or not the person who asked) has started it.
            if (unwatched(ctx) && req != null) {
                val arrived = m.raw.optJSONObject("movieFile")?.optString("dateAdded")?.let { ArrClient.parseInstant(it) }
                    ?: ArrClient.parseInstant(m.added) ?: return@mapNotNull null
                val begun = if (theirs.isNotEmpty()) theirs.any { u -> keys.any { it in u.started || it in u.watched } } else keys.any { it in anyoneStarted }
                if (!begun && arrived.isBefore(unwatchedCutoff)) {
                    return@mapNotNull Candidate(m, null, "not watched in ${unwatchedDays(ctx)} days", names, seerrRef, pending[m.key], arrived)
                }
            }
            null
        }.sortedBy { it.since }
    }

    suspend fun check(ctx: Context) {
        val p = prefs(ctx)
        if (!enabled(ctx)) {
            if (p.getString("pending", "{}") != "{}") p.edit().putString("pending", "{}").apply()
            return
        }
        // Every few hours is plenty.
        if (System.currentTimeMillis() - p.getLong("last", 0) < 3 * 60 * 60 * 1000L) return
        val due = candidates(ctx).associateBy { it.media.key }

        val pending = pending(ctx)
        val now = System.currentTimeMillis()
        pending.keys.retainAll(due.keys) // watched again, kept, favourited or already gone
        val deleted = mutableListOf<Media>()
        for ((key, c) in due) {
            val m = c.media
            val at = pending[key]
            when {
                at == null -> {
                    pending[key] = now + warnDays(ctx) * DAY
                    warn(ctx, m, c.reason)
                }
                now >= at -> {
                    val s = ServiceStore.get(m.serviceId) ?: continue
                    if (runCatching { ArrClient(s).delete(m, deleteFiles = true) }.isSuccess) {
                        deleted += m
                        pending.remove(key)
                        NotificationManagerCompat.from(ctx).cancel(("tidy:$key").hashCode())
                        // Let it be asked for again in Seerr.
                        if (clearSeerr(ctx)) c.seerr?.let { (sid, mediaId) ->
                            ServiceStore.get(sid)?.let { runCatching { SeerrClient(it).clearMedia(mediaId) } }
                        }
                    }
                }
            }
        }
        p.edit().putString("pending", JSONObject(pending as Map<*, *>).toString()).putLong("last", now).apply()
        if (deleted.isNotEmpty()) ServerAlerts.postSummary(
            ctx, "Tidied up ${Fmt.bytes(deleted.sumOf { it.sizeOnDisk })}",
            deleted.take(6).map { "Deleted ${it.title}${if (it.year > 0) " (${it.year})" else ""}" }
        )
    }

    private fun warn(ctx: Context, m: Media, reason: String) {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val tag = "tidy:${m.key}"
        val keep = PendingIntent.getBroadcast(
            ctx, tag.hashCode(), Intent(ctx, TidyKeepReceiver::class.java).putExtra("key", m.key).putExtra("title", m.title),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            ctx, tag.hashCode() + 1,
            Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, "Library").putExtra(MainActivity.EXTRA_ITEM, m.key)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val type = if (m.kind == Kind.TV) ServiceType.SONARR else ServiceType.RADARR
        val n = NotificationCompat.Builder(ctx, ServerAlerts.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rudder)
            .setColor(type.colour.toInt())
            .setLargeIcon(MascotIcon.bitmap(ctx, type))
            .setContentTitle(if (warnDays(ctx) == 1) "Deleting ${m.title} tomorrow" else "Deleting ${m.title} in ${warnDays(ctx)} days")
            .setContentText("${reason.replaceFirstChar { it.uppercase() }} · frees ${Fmt.bytes(m.sizeOnDisk)}. Tap Keep to hang on to it.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${reason.replaceFirstChar { it.uppercase() }} · frees ${Fmt.bytes(m.sizeOnDisk)}. Tap Keep to hang on to it."))
            .addAction(0, "Keep", keep)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(tag.hashCode(), n)
        } catch (_: SecurityException) {
        }
    }
}

/** The Keep button on a tidy-up warning. */
class TidyKeepReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra("key") ?: return
        Tidy.setKept(context.applicationContext, key, true)
        Toast.makeText(context, "Keeping ${intent.getStringExtra("title") ?: "it"}", Toast.LENGTH_SHORT).show()
    }
}
