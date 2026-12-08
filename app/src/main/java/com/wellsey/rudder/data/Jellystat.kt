package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant

data class Watching(
    val user: String,
    val title: String,
    val detail: String,
    val device: String,
    val image: String?,
    val progress: Float,
    val paused: Boolean,
    val transcoding: Boolean,
)

data class TopItem(val name: String, val plays: Int, val hours: Double, val image: String?)
data class TopUser(val name: String, val plays: Int)
data class Played(val user: String, val title: String, val detail: String, val when_: Instant?, val minutes: Long, val device: String, val image: String?)

data class LibStat(val name: String, val type: String, val items: Int, val seasons: Int, val episodes: Int, val plays: Int, val hours: Double)
data class UserStat(val name: String, val plays: Int, val hours: Double, val lastSeen: Instant?, val lastWatched: String, val lastClient: String)

data class JellyStats(
    val serviceId: String,
    val watching: List<Watching>,
    val topFilms: List<TopItem>,
    val topShows: List<TopItem>,
    val topUsers: List<TopUser>,
    val recent: List<Played>,
    val days: Int = 30,
    val topMusic: List<TopItem> = emptyList(),
    /** e.g. "DirectPlay" to 120, "Transcode" to 14. */
    val playMethods: List<Pair<String, Int>> = emptyList(),
    val clients: List<Pair<String, Int>> = emptyList(),
    val byDay: List<Pair<String, Int>> = emptyList(),
    val byHour: List<Pair<Int, Int>> = emptyList(),
    val overTime: List<Pair<String, Int>> = emptyList(),
    val byType: List<Pair<String, Int>> = emptyList(),
    val libraries: List<LibStat> = emptyList(),
    val users: List<UserStat> = emptyList(),
) {
    val totalPlays: Int get() = overTime.sumOf { it.second }.takeIf { it > 0 } ?: byType.sumOf { it.second }
}

/** First of [keys] present (any case), as a number. Jellystat's SQL views vary between versions. */
private fun JSONObject.num(vararg keys: String): Double {
    for (k in keys) {
        val real = keys().asSequence().firstOrNull { it.equals(k, true) } ?: continue
        val v = opt(real)
        when (v) {
            is Number -> return v.toDouble()
            is String -> v.toDoubleOrNull()?.let { return it }
        }
    }
    return 0.0
}

private fun JSONObject.str(vararg keys: String): String {
    for (k in keys) {
        val real = keys().asSequence().firstOrNull { it.equals(k, true) } ?: continue
        val v = optString(real)
        if (v.isNotBlank() && v != "null") return v
    }
    return ""
}

private fun JSONArray.objects() = (0 until length()).mapNotNull { optJSONObject(it) }

/** Talks to Jellystat's API (header x-api-token). Posters come through Jellystat's image proxy. */
class JellystatClient(private val s: ServiceConfig) {
    private suspend fun call(method: String, path: String, body: String? = null): Pair<String, String> {
        val base = Reach.base(s)
        val text = withContext(Dispatchers.IO) {
            try {
                Http.request(method, base + path, s.apiKey, body, keyHeader = "x-api-token")
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id)
                throw e
            }
        }
        return base to text
    }

    private fun image(base: String, id: String?): String? =
        id?.takeIf { it.isNotBlank() }?.let { "$base/proxy/Items/Images/Primary/?id=${URLEncoder.encode(it, "UTF-8")}&fillWidth=300&quality=80" }

    suspend fun ping() {
        call("GET", "/api/getconfig")
    }

    suspend fun watching(): List<Watching> {
        val (base, text) = call("GET", "/proxy/getSessions")
        val a = try {
            JSONArray(text)
        } catch (e: Exception) {
            return emptyList()
        }
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { o ->
            val item = o.optJSONObject("NowPlayingItem") ?: return@mapNotNull null
            val play = o.optJSONObject("PlayState")
            val episode = item.optString("Type") == "Episode"
            val runtime = item.optLong("RunTimeTicks")
            val pos = play?.optLong("PositionTicks") ?: 0
            Watching(
                user = o.optString("UserName").ifBlank { "Someone" },
                title = if (episode) item.optString("SeriesName") else item.optString("Name"),
                detail = if (episode) "S%02dE%02d · %s".format(item.optInt("ParentIndexNumber"), item.optInt("IndexNumber"), item.optString("Name"))
                else listOfNotNull(item.optInt("ProductionYear").takeIf { it > 0 }?.toString(), item.optString("Type").takeIf { it == "Audio" }).joinToString(" · "),
                device = listOf(o.optString("Client"), o.optString("DeviceName")).filter { it.isNotBlank() }.joinToString(" · "),
                image = image(base, if (episode) item.optString("SeriesId") else item.optString("Id")),
                progress = if (runtime > 0) (pos.toFloat() / runtime).coerceIn(0f, 1f) else 0f,
                paused = play?.optBoolean("IsPaused") == true,
                transcoding = play?.optString("PlayMethod") == "Transcode",
            )
        }
    }

    private suspend fun top(type: String, days: Int): List<TopItem> {
        val (base, text) = call("POST", "/stats/getMostViewedByType", JSONObject().put("days", days).put("type", type).toString())
        val a = JSONArray(text)
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            TopItem(it.optString("Name"), it.optInt("Plays"), it.optDouble("total_playback_duration", 0.0) / 3600.0, image(base, it.optString("Id")))
        }
    }

    private suspend fun topUsers(days: Int): List<TopUser> {
        val (_, text) = call("POST", "/stats/getMostActiveUsers", JSONObject().put("days", days).toString())
        val a = JSONArray(text)
        return (0 until a.length()).map { a.getJSONObject(it) }.map { TopUser(it.optString("Name"), it.optInt("Plays")) }
    }

    private suspend fun recent(): List<Played> {
        val (base, text) = call("GET", "/stats/getPlaybackActivity?size=20&page=1")
        val a = JSONObject(text).optJSONArray("results") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val series = o.optString("SeriesName").takeIf { it.isNotBlank() && it != "null" }
            Played(
                user = o.optString("UserName"),
                title = series ?: o.optString("NowPlayingItemName"),
                detail = if (series != null) o.optString("NowPlayingItemName") else "",
                when_ = ArrClient.parseInstant(o.optString("ActivityDateInserted")),
                minutes = o.optLong("PlaybackDuration") / 60,
                device = listOf(o.optString("Client"), o.optString("DeviceName")).filter { it.isNotBlank() && it != "null" }.joinToString(" · "),
                image = image(base, o.optString("NowPlayingItemId")),
            )
        }
    }

    private suspend fun postDays(path: String, days: Int): String = call("POST", path, JSONObject().put("days", days).toString()).second

    private suspend fun playMethods(days: Int) = JSONArray(postDays("/stats/getPlaybackMethodStats", days)).objects()
        .map { it.str("Name", "PlayMethod").ifBlank { "Other" } to it.num("Count", "Plays").toInt() }
        .sortedByDescending { it.second }

    private suspend fun clients(days: Int) = JSONArray(postDays("/stats/getMostUsedClient", days)).objects()
        .map { it.str("Client", "Name").ifBlank { "Unknown" } to it.num("Plays", "Count").toInt() }

    /** Views per day of week / hour / date: each row is { Key, <library>: {count, duration} }. */
    private suspend fun views(path: String, days: Int): List<Pair<String, Int>> {
        val o = JSONObject(call("GET", "$path?days=$days").second)
        return (o.optJSONArray("stats") ?: JSONArray()).objects().map { row ->
            var total = 0
            row.keys().forEach { k ->
                if (k != "Key") {
                    val v = row.opt(k)
                    total += when (v) {
                        is JSONObject -> v.num("count", "Count").toInt()
                        is Number -> v.toInt()
                        else -> 0
                    }
                }
            }
            row.optString("Key") to total
        }
    }

    private suspend fun byType(days: Int): List<Pair<String, Int>> {
        val o = JSONObject(call("GET", "/stats/getViewsByLibraryType?days=$days").second)
        return listOf("Movie" to "Films", "Series" to "Shows", "Audio" to "Music", "Other" to "Other")
            .map { (k, label) -> label to o.num(k).toInt() }.filter { it.second > 0 }
    }

    private suspend fun libraries(days: Int): List<LibStat> {
        val counts = runCatching { JSONArray(call("GET", "/stats/getLibraryOverview").second).objects() }.getOrDefault(emptyList())
        val viewed = runCatching { JSONArray(postDays("/stats/getMostViewedLibraries", days)).objects() }.getOrDefault(emptyList())
            .associateBy { it.str("Name") }
        val names = (counts.map { it.str("Name") } + viewed.keys).filter { it.isNotBlank() }.distinct()
        return names.map { n ->
            val c = counts.firstOrNull { it.str("Name") == n }
            val v = viewed[n]
            LibStat(
                n, (c ?: v)?.str("CollectionType").orEmpty(),
                c?.num("Library_Count", "LibraryCount", "Count")?.toInt() ?: 0,
                c?.num("Season_Count", "SeasonCount")?.toInt() ?: 0,
                c?.num("Episode_Count", "EpisodeCount")?.toInt() ?: 0,
                v?.num("Plays")?.toInt() ?: 0,
                (v?.num("total_playback_duration", "TotalPlaybackDuration") ?: 0.0) / 3600.0,
            )
        }.sortedByDescending { it.plays }
    }

    private suspend fun users(): List<UserStat> = JSONArray(call("GET", "/stats/getAllUserActivity").second).objects().map {
        UserStat(
            it.str("UserName", "Name"), it.num("TotalPlays", "Plays").toInt(),
            it.num("TotalWatchTime", "total_playback_duration") / 3600.0,
            ArrClient.parseInstant(it.str("LastSeen", "LastActivityDate")),
            it.str("LastWatched"), it.str("LastClient"),
        )
    }.sortedByDescending { it.plays }

    /** Everything for the Jellystat page; parts that fail (e.g. on older Jellystat) are just left empty. */
    suspend fun stats(days: Int = 30): JellyStats = JellyStats(
        s.id,
        runCatching { watching() }.getOrDefault(emptyList()),
        runCatching { top("Movie", days) }.getOrDefault(emptyList()),
        runCatching { top("Series", days) }.getOrDefault(emptyList()),
        runCatching { topUsers(days) }.getOrDefault(emptyList()),
        runCatching { recent() }.getOrDefault(emptyList()),
        days = days,
        topMusic = runCatching { top("Audio", days) }.getOrDefault(emptyList()),
        playMethods = runCatching { playMethods(days) }.getOrDefault(emptyList()),
        clients = runCatching { clients(days) }.getOrDefault(emptyList()),
        byDay = runCatching { views("/stats/getViewsByDays", days) }.getOrDefault(emptyList()),
        byHour = runCatching { views("/stats/getViewsByHour", days).mapNotNull { (k, v) -> k.trim().toIntOrNull()?.let { it to v } }.sortedBy { it.first } }.getOrDefault(emptyList()),
        overTime = runCatching { views("/stats/getViewsOverTime", days) }.getOrDefault(emptyList()),
        byType = runCatching { byType(days) }.getOrDefault(emptyList()),
        libraries = runCatching { libraries(days) }.getOrDefault(emptyList()),
        users = runCatching { users() }.getOrDefault(emptyList()),
    )
}
