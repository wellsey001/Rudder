package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

data class JItem(
    val id: String,
    val name: String,
    /** The show, for episodes. */
    val series: String?,
    val type: String,
    val year: Int,
    val image: String?,
    val label: String,
    /** 0–1 for things you've started. */
    val progress: Float?,
)

data class JSession(
    val id: String,
    val user: String,
    val device: String,
    val client: String,
    val playing: JItem?,
    val paused: Boolean,
    val position: Long,
    val runtime: Long,
    val remote: Boolean,
)

data class JOverview(
    val user: String,
    val films: Int,
    val shows: Int,
    val episodes: Int,
    val resume: List<JItem>,
    val latest: List<JItem>,
    val sessions: List<JSession>,
)

/** Talks to Jellyfin with an API key (Dashboard → API Keys). */
class JellyfinClient(private val s: ServiceConfig) {
    companion object {
        private val users = ConcurrentHashMap<String, Pair<String, String>>()
        const val TICKS_PER_SECOND = 10_000_000L
    }

    private suspend fun call(method: String, path: String, body: String? = null): String {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            try {
                Http.send(method, base + path, s.authHeaders(), body)
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id)
                throw e
            }
        }
    }

    /** Newer Jellyfin moved some routes; try the new one, then the old. */
    private suspend fun getEither(new: String, old: String): String = try {
        call("GET", new)
    } catch (e: HttpError) {
        if (e.code == 404) call("GET", old) else throw e
    }

    suspend fun version(): String = JSONObject(call("GET", "/System/Info")).optString("Version")

    /**
     * Finds a show or film in Jellyfin (by TVDB/TMDB/IMDb id, else title and year) and returns
     * the web link to its page, or null if Jellyfin doesn't have it.
     */
    suspend fun linkFor(title: String, year: Int, movie: Boolean, providerIds: Map<String, String>): String? {
        val (uid, _) = user()
        val term = java.net.URLEncoder.encode(title, "UTF-8")
        val a = JSONObject(call("GET", "/Users/$uid/Items?searchTerm=$term&IncludeItemTypes=${if (movie) "Movie" else "Series"}&Recursive=true&Fields=ProviderIds,ProductionYear&Limit=25"))
            .optJSONArray("Items") ?: return null
        val items = (0 until a.length()).map { a.getJSONObject(it) }
        val wanted = providerIds.filterValues { it.isNotBlank() && it != "0" }
        val hit = items.firstOrNull { o ->
            val ids = o.optJSONObject("ProviderIds") ?: return@firstOrNull false
            wanted.any { (k, v) -> ids.keys().asSequence().any { it.equals(k, true) && ids.optString(it) == v } }
        } ?: items.firstOrNull { it.optString("Name").equals(title, true) && (year == 0 || it.optInt("ProductionYear") == year) }
            ?: items.firstOrNull { year > 0 && it.optInt("ProductionYear") == year }
            ?: return null
        val server = runCatching { JSONObject(call("GET", "/System/Info")).optString("Id") }.getOrDefault("")
        val base = Reach.base(s)
        return "$base/web/#/details?id=${hit.optString("Id")}" + if (server.isNotBlank()) "&serverId=$server" else ""
    }

    /** One person on this server: what they've fully watched (and when) and what they've favourited. */
    data class UserWatch(val name: String, val watched: Map<String, Instant?>, val favourites: Set<String>, val started: Set<String> = emptySet())

    private fun keysOf(o: JSONObject): List<String> = buildList {
        val ids = o.optJSONObject("ProviderIds")
        ids?.optString("Tmdb")?.takeIf { it.isNotBlank() }?.let { add("tmdb:$it") }
        ids?.optString("Tvdb")?.takeIf { it.isNotBlank() }?.let { add("tvdb:$it") }
        add("title:${o.optString("Name").lowercase()}|${o.optInt("ProductionYear")}")
    }

    private suspend fun itemsFor(uid: String, filter: String): List<JSONObject> {
        val a = JSONObject(call("GET", "/Users/$uid/Items?$filter&Recursive=true&IncludeItemTypes=Movie,Series&Fields=ProviderIds,ProductionYear,RecursiveItemCount&EnableImages=false"))
            .optJSONArray("Items") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    /** Everyone on the server, with what they've watched and favourited. */
    suspend fun everyone(): List<UserWatch> = coroutineScope {
        val users = JSONArray(call("GET", "/Users"))
        (0 until users.length()).map { users.getJSONObject(it) }.map { u ->
            async {
                val uid = u.optString("Id")
                val watched = HashMap<String, Instant?>()
                val started = HashSet<String>()
                // Everything once: fully played counts as watched; any play at all counts as started.
                itemsFor(uid, "").forEach { o ->
                    val ud = o.optJSONObject("UserData")
                    val last = ud?.optString("LastPlayedDate")?.takeIf { it.isNotBlank() && it != "null" }
                        ?.let { runCatching { Instant.parse(it.replace(Regex("(\\.\\d{3})\\d+"), "$1")) }.getOrNull() }
                    val played = ud?.optBoolean("Played") == true
                    val begun = played || last != null || (ud?.optLong("PlaybackPositionTicks") ?: 0) > 0 || (ud?.optDouble("PlayedPercentage", 0.0) ?: 0.0) > 0 ||
                        (ud != null && ud.has("UnplayedItemCount") && o.optInt("RecursiveItemCount") > 0 && ud.optInt("UnplayedItemCount") < o.optInt("RecursiveItemCount"))
                    keysOf(o).forEach { k ->
                        if (played) watched[k] = last
                        if (begun) started += k
                    }
                }
                val favs = runCatching { itemsFor(uid, "IsFavorite=true") }.getOrDefault(emptyList()).flatMap(::keysOf).toSet()
                UserWatch(u.optString("Name"), watched, favs, started)
            }
        }.awaitAll()
    }

    /**
     * Films and whole shows anyone has watched, keyed by "tmdb:123" / "tvdb:456" / "title:name|year",
     * with when they were last played (null if the server doesn't say).
     */
    suspend fun watched(): Map<String, Instant?> {
        val out = HashMap<String, Instant?>()
        everyone().forEach { u -> u.watched.forEach { (k, v) -> val c = out[k]; out[k] = if (c == null || (v != null && v.isAfter(c))) v else c } }
        return out
    }

    /** The user whose "continue watching" to show: the one named in Settings, or the first admin. */
    private suspend fun user(): Pair<String, String> {
        users[s.id + ":" + s.username]?.let { return it }
        val a = JSONArray(call("GET", "/Users"))
        val list = (0 until a.length()).map { a.getJSONObject(it) }
        val pick = list.firstOrNull { s.username.isNotBlank() && it.optString("Name").equals(s.username.trim(), true) }
            ?: list.firstOrNull { it.optJSONObject("Policy")?.optBoolean("IsAdministrator") == true }
            ?: list.firstOrNull()
            ?: throw HttpError(404, "Jellyfin has no users")
        val u = pick.optString("Id") to pick.optString("Name")
        users[s.id + ":" + s.username] = u
        return u
    }

    suspend fun overview(): JOverview = coroutineScope {
        val (uid, uname) = user()
        val counts = async { runCatching { JSONObject(call("GET", "/Items/Counts")) }.getOrNull() }
        val resume = async {
            runCatching {
                val o = JSONObject(getEither("/UserItems/Resume?userId=$uid&limit=16&mediaTypes=Video", "/Users/$uid/Items/Resume?limit=16&mediaTypes=Video"))
                items(o.optJSONArray("Items"))
            }.getOrDefault(emptyList())
        }
        val latest = async {
            runCatching {
                items(JSONArray(getEither("/Items/Latest?userId=$uid&limit=20", "/Users/$uid/Items/Latest?limit=20")))
            }.getOrDefault(emptyList())
        }
        val sessions = async { runCatching { sessions() }.getOrDefault(emptyList()) }
        val c = counts.await()
        JOverview(
            uname, c?.optInt("MovieCount") ?: 0, c?.optInt("SeriesCount") ?: 0, c?.optInt("EpisodeCount") ?: 0,
            resume.await(), latest.await(), sessions.await()
        )
    }

    /** Films, shows and episodes in the library. */
    suspend fun counts(): Triple<Int, Int, Int> {
        val c = JSONObject(call("GET", "/Items/Counts"))
        return Triple(c.optInt("MovieCount"), c.optInt("SeriesCount"), c.optInt("EpisodeCount"))
    }

    suspend fun sessions(): List<JSession> {
        val a = JSONArray(call("GET", "/Sessions?activeWithinSeconds=960"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val now = o.optJSONObject("NowPlayingItem")?.let { item(it) }
            val ps = o.optJSONObject("PlayState")
            JSession(
                o.optString("Id"), o.optString("UserName").ifBlank { "Someone" }, o.optString("DeviceName"), o.optString("Client"),
                now, ps?.optBoolean("IsPaused") == true, ps?.optLong("PositionTicks") ?: 0L,
                o.optJSONObject("NowPlayingItem")?.optLong("RunTimeTicks") ?: 0L,
                o.optBoolean("SupportsRemoteControl"),
            )
        }
            // Rudder's own connection, and the server's, aren't useful to show.
            .filter { it.client != "Rudder" && (it.playing != null || it.remote) }
            .sortedByDescending { it.playing != null }
    }

    /** PlayPause, Stop, NextTrack or PreviousTrack. */
    suspend fun command(sessionId: String, cmd: String) {
        call("POST", "/Sessions/$sessionId/Playing/$cmd")
    }

    suspend fun seek(sessionId: String, ticks: Long) {
        call("POST", "/Sessions/$sessionId/Playing/Seek?seekPositionTicks=${ticks.coerceAtLeast(0)}")
    }

    /** Starts [itemId] on a device. */
    suspend fun play(sessionId: String, itemId: String) {
        call("POST", "/Sessions/$sessionId/Playing?playCommand=PlayNow&itemIds=$itemId")
    }

    suspend fun message(sessionId: String, text: String) {
        call("POST", "/Sessions/$sessionId/Message", JSONObject().put("Header", "Rudder").put("Text", text).put("TimeoutMs", 8000).toString())
    }

    suspend fun scanLibraries() {
        call("POST", "/Library/Refresh")
    }

    private fun items(a: JSONArray?): List<JItem> = if (a == null) emptyList() else (0 until a.length()).map { item(a.getJSONObject(it)) }

    private fun item(o: JSONObject): JItem {
        val type = o.optString("Type")
        val series = o.optString("SeriesName").ifBlank { null }
        val base = Reach.routes.value[s.id]?.base ?: ServiceConfig.cleanUrl(s.localUrl.ifBlank { s.remoteUrl })
        // Episodes look better with the show's poster.
        val imgId = if (type == "Episode" && o.optString("SeriesId").isNotBlank() && o.has("SeriesPrimaryImageTag")) o.optString("SeriesId") else o.optString("Id")
        val label = when (type) {
            "Episode" -> "S%02dE%02d · %s".format(o.optInt("ParentIndexNumber"), o.optInt("IndexNumber"), o.optString("Name"))
            "Series" -> o.optInt("ChildCount").takeIf { it > 0 }?.let { "$it new" } ?: "Series"
            else -> o.optInt("ProductionYear").takeIf { it > 0 }?.toString() ?: type
        }
        val pct = o.optJSONObject("UserData")?.optDouble("PlayedPercentage", Double.NaN)?.takeIf { !it.isNaN() }
        return JItem(
            o.optString("Id"), o.optString("Name"), series, type, o.optInt("ProductionYear"),
            if (base.isBlank()) null else "$base/Items/$imgId/Images/Primary?fillHeight=360&quality=85",
            label, pct?.let { (it / 100).toFloat() }
        )
    }
}
