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

/** Talks to Seerr (Jellyseerr / Overseerr API v1). */
class SeerrClient(private val s: ServiceConfig) {
    private data class Details(val title: String, val year: String, val poster: String?, val overview: String)

    companion object {
        private val details = ConcurrentHashMap<String, Details>()
        fun tmdbPoster(path: String?): String? = path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w342$it" }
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
            seasons, r.optBoolean("is4k")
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

    /** Where Seerr's webhook currently points, or null if it's off. */
    suspend fun webhookUrl(): String? {
        val o = JSONObject(call("GET", "/api/v1/settings/notifications/webhook"))
        if (!o.optBoolean("enabled")) return null
        return o.optJSONObject("options")?.optString("webhookUrl")?.ifBlank { null }
    }

    /**
     * Points Seerr's webhook at Rudder's push address, for new and auto-approved requests
     * (plus Seerr's test button). The payload carries what Rudder needs for its notification.
     */
    suspend fun connectWebhook(pushUrl: String, test: Boolean = false) {
        val payload = JSONObject()
            .put("app", "rudder")
            .put("service", s.id)
            .put("type", "{{notification_type}}")
            .put("subject", "{{subject}}")
            .put("message", "{{message}}")
            .put("image", "{{image}}")
            .put("requestId", "{{request_id}}")
            .put("by", "{{requestedBy_username}}")
            .put("mediaType", "{{media_type}}")
            .put("tmdbId", "{{media_tmdbid}}")
        val body = JSONObject()
            .put("enabled", true)
            // 2 = pending approval, 32 = test, 128 = auto-approved
            .put("types", 2 + 32 + 128)
            .put(
                "options", JSONObject()
                    .put("webhookUrl", pushUrl)
                    .put("authHeader", "")
                    .put("jsonPayload", android.util.Base64.encodeToString(payload.toString().toByteArray(), android.util.Base64.NO_WRAP))
            )
        call("POST", "/api/v1/settings/notifications/webhook" + if (test) "/test" else "", body.toString())
    }

    suspend fun approve(id: Int) {
        call("POST", "/api/v1/request/$id/approve")
    }

    suspend fun decline(id: Int) {
        call("POST", "/api/v1/request/$id/decline")
    }
}
