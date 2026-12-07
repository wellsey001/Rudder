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

data class JellyStats(
    val serviceId: String,
    val watching: List<Watching>,
    val topFilms: List<TopItem>,
    val topShows: List<TopItem>,
    val topUsers: List<TopUser>,
    val recent: List<Played>,
)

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

    /** Everything for the Jellystat page; parts that fail (e.g. on older Jellystat) are just left empty. */
    suspend fun stats(days: Int = 30): JellyStats = JellyStats(
        s.id,
        runCatching { watching() }.getOrDefault(emptyList()),
        runCatching { top("Movie", days) }.getOrDefault(emptyList()),
        runCatching { top("Series", days) }.getOrDefault(emptyList()),
        runCatching { topUsers(days) }.getOrDefault(emptyList()),
        runCatching { recent() }.getOrDefault(emptyList()),
    )
}
