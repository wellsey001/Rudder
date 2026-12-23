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

data class SeerrRequest(
    val serviceId: String,
    val id: Int,
    /** 1 pending, 2 approved, 3 declined. */
    val status: Int,
    /** 5 available, 4 partly available, 3 processing. */
    val mediaStatus: Int,
    val tv: Boolean,
    val tmdbId: Int,
    val title: String,
    val year: String,
    val poster: String?,
    val overview: String,
    val requestedBy: String,
    val createdAt: Instant?,
    val seasons: List<Int>,
    val is4k: Boolean,
    val tvdbId: Int = 0,
) {
    val key: String get() = "$serviceId:$id"
    val pending: Boolean get() = status == 1
    val statusLabel: String
        get() = when {
            status == 1 -> "Waiting for approval"
            status == 3 -> "Declined"
            mediaStatus == 5 -> "Available"
            mediaStatus == 4 -> "Partly available"
            status == 2 -> "Approved · downloading"
            else -> "Requested"
        }
    val seasonsLabel: String
        get() = when {
            !tv || seasons.isEmpty() -> ""
            seasons.size == 1 -> "Season ${seasons[0]}"
            else -> "Seasons ${seasons.joinToString(", ")}"
        }
}

/** A film or show from Seerr's discover pages or search. */
data class SeerrMedia(
    val tmdbId: Int,
    val tv: Boolean,
    val title: String,
    val year: String,
    val poster: String?,
    val backdrop: String?,
    val overview: String,
    /** Seerr's media status: 0 not requested, 2 pending, 3 processing, 4 partly available, 5 available. */
    val status: Int,
    val rating: Double,
) {
    val key: String get() = (if (tv) "tv:" else "movie:") + tmdbId
    val statusLabel: String?
        get() = when (status) {
            5 -> "Available"
            4 -> "Partly available"
            3 -> "Requested"
            2 -> "Waiting for approval"
            else -> null
        }
    val requestable: Boolean get() = status < 2 || (tv && status == 4)
}

data class SeerrSeason(val number: Int, val episodes: Int, val name: String)

/** Talks to Seerr (Jellyseerr / Overseerr API v1). */
class SeerrClient(private val s: ServiceConfig) {
    private data class Details(val title: String, val year: String, val poster: String?, val overview: String)

    companion object {
        private val details = ConcurrentHashMap<String, Details>()
        fun tmdbPoster(path: String?): String? = path?.takeIf { it.isNotBlank() && it != "null" }?.let { "https://image.tmdb.org/t/p/w342$it" }
    }

    private suspend fun call(method: String, path: String, body: String? = null): String {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            try {
                Http.request(method, base + path, s.apiKey, body)
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id)
                throw e
            }
        }
    }

    suspend fun version(): String = JSONObject(call("GET", "/api/v1/status")).optString("version")

    /** [filter] is all, pending, approved, available, processing, unavailable or failed. */
    suspend fun requests(filter: String = "all", take: Int = 50): List<SeerrRequest> = coroutineScope {
        val o = JSONObject(call("GET", "/api/v1/request?take=$take&skip=0&sort=added&filter=$filter"))
        val arr = o.optJSONArray("results") ?: JSONArray()
        (0 until arr.length()).map { arr.getJSONObject(it) }.map { r -> async { parse(r) } }.awaitAll()
    }

    /** Something asked for through Seerr, light enough to fetch hundreds at once (no posters). */
    data class Asked(val tv: Boolean, val tmdbId: Int, val tvdbId: Int, val mediaId: Int, val requesters: Set<String>)

    /** Everything that's been requested, with every name the people who asked go by. */
    suspend fun asked(): List<Asked> {
        val o = JSONObject(call("GET", "/api/v1/request?take=1000&skip=0&sort=added&filter=all"))
        val arr = o.optJSONArray("results") ?: JSONArray()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.mapNotNull { r ->
            val media = r.optJSONObject("media") ?: return@mapNotNull null
            val by = r.optJSONObject("requestedBy")
            val names = listOf("displayName", "jellyfinUsername", "plexUsername", "username", "email")
                .mapNotNull { k -> by?.optString(k)?.takeIf { it.isNotBlank() && it != "null" }?.lowercase() }.toSet()
            val tv = (r.optString("type").ifBlank { media.optString("mediaType") }) == "tv"
            Asked(tv, media.optInt("tmdbId"), media.optInt("tvdbId"), media.optInt("id"), names)
        }.groupBy { "${it.tv}:${it.tmdbId}" }.map { (_, g) -> g.first().copy(requesters = g.flatMap { it.requesters }.toSet()) }
    }

    /** Forgets [mediaId] in Seerr, so it shows as not available and can be requested again. */
    suspend fun clearMedia(mediaId: Int) {
        call("DELETE", "/api/v1/media/$mediaId")
    }

    private suspend fun parse(r: JSONObject): SeerrRequest {
        val media = r.optJSONObject("media") ?: JSONObject()
        val tv = (r.optString("type").ifBlank { media.optString("mediaType") }) == "tv"
        val tmdbId = media.optInt("tmdbId")
        val d = details(tv, tmdbId)
        val by = r.optJSONObject("requestedBy")
        val who = by?.let {
            it.optString("displayName").ifBlank { null } ?: it.optString("jellyfinUsername").ifBlank { null }
                ?: it.optString("plexUsername").ifBlank { null } ?: it.optString("username").ifBlank { null }
                ?: it.optString("email")
        } ?: "Someone"
        val seasons = r.optJSONArray("seasons")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it).optInt("seasonNumber") }.sorted()
        } ?: emptyList()
        return SeerrRequest(
            s.id, r.optInt("id"), r.optInt("status"), media.optInt("status"), tv, tmdbId,
            d.title, d.year, d.poster, d.overview, who, ArrClient.parseInstant(r.optString("createdAt")),
            seasons, r.optBoolean("is4k"), media.optInt("tvdbId")
        )
    }

    private suspend fun details(tv: Boolean, tmdbId: Int): Details {
        val k = "${if (tv) "tv" else "movie"}:$tmdbId"
        details[k]?.let { return it }
        val d = try {
            val o = JSONObject(call("GET", "/api/v1/${if (tv) "tv" else "movie"}/$tmdbId"))
            Details(
                o.optString(if (tv) "name" else "title").ifBlank { "Unknown" },
                o.optString(if (tv) "firstAirDate" else "releaseDate").take(4),
                tmdbPoster(o.optString("posterPath")),
                o.optString("overview"),
            )
        } catch (e: Exception) {
            Details(if (tv) "A TV show" else "A film", "", null, "")
        }
        details[k] = d
        return d
    }

    /** [path] is trending, movies, tv or movies/upcoming. */
    suspend fun discover(path: String, page: Int = 1): List<SeerrMedia> =
        media(JSONObject(call("GET", "/api/v1/discover/$path?page=$page")).optJSONArray("results"))

    /** One film or show by its TMDB id, with whether it's been requested. */
    suspend fun byTmdb(tv: Boolean, tmdbId: Int): SeerrMedia? {
        val o = JSONObject(call("GET", "/api/v1/${if (tv) "tv" else "movie"}/$tmdbId")).put("mediaType", if (tv) "tv" else "movie")
        return media(JSONArray().put(o)).firstOrNull()
    }

    suspend fun search(query: String): List<SeerrMedia> {
        // Seerr wants %20 for spaces, not +.
        val q = java.net.URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        return media(JSONObject(call("GET", "/api/v1/search?query=$q&page=1")).optJSONArray("results"))
    }

    suspend fun seasons(tmdbId: Int): List<SeerrSeason> {
        val a = JSONObject(call("GET", "/api/v1/tv/$tmdbId")).optJSONArray("seasons") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { SeerrSeason(it.optInt("seasonNumber"), it.optInt("episodeCount"), it.optString("name")) }
            .filter { it.number > 0 }.sortedBy { it.number }
    }

    /** Requests a film, or [seasons] of a show. */
    suspend fun request(m: SeerrMedia, seasons: List<Int> = emptyList()) {
        val body = JSONObject().put("mediaType", if (m.tv) "tv" else "movie").put("mediaId", m.tmdbId)
        if (m.tv) body.put("seasons", JSONArray(seasons))
        call("POST", "/api/v1/request", body.toString())
    }

    private fun media(a: JSONArray?): List<SeerrMedia> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optString("mediaType") == "movie" || it.optString("mediaType") == "tv" }
            .map { o ->
                val tv = o.optString("mediaType") == "tv"
                SeerrMedia(
                    o.optInt("id"), tv,
                    o.optString(if (tv) "name" else "title"),
                    o.optString(if (tv) "firstAirDate" else "releaseDate").take(4),
                    tmdbPoster(o.optString("posterPath")),
                    o.optString("backdropPath").takeIf { it.isNotBlank() && it != "null" }?.let { "https://image.tmdb.org/t/p/w780$it" },
                    o.optString("overview"),
                    o.optJSONObject("mediaInfo")?.optInt("status") ?: 0,
                    o.optDouble("voteAverage", 0.0),
                )
            }
    }

    suspend fun approve(id: Int) {
        call("POST", "/api/v1/request/$id/approve")
    }

    suspend fun decline(id: Int) {
        call("POST", "/api/v1/request/$id/decline")
    }
}
