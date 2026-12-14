package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant

data class Indexer(
    val id: Int,
    val name: String,
    val enabled: Boolean,
    val protocol: String,
    val priority: Int,
    /** Prowlarr has paused it after failures, until this time. */
    val disabledTill: Instant?,
    val raw: JSONObject,
    /** When it last failed, if Prowlarr remembers. */
    val lastFailure: Instant? = null,
    /** Searches and grabs so far, and how many of each failed. */
    val queries: Int = 0,
    val failedQueries: Int = 0,
    val grabs: Int = 0,
    val failedGrabs: Int = 0,
) {
    val failing: Boolean get() = disabledTill?.isAfter(Instant.now()) == true
    /** Share of searches that failed (0–100), or null if it hasn't been used. */
    val failRate: Int? get() = if (queries >= 5) (failedQueries * 100 / queries) else null
    /** Worth a look: paused, or failing a lot of its searches or grabs. */
    val troubled: Boolean get() = enabled && (failing || (failRate ?: 0) >= 25 || (grabs >= 3 && failedGrabs * 100 / grabs >= 25))
}

data class Health(val type: String, val message: String) {
    val error: Boolean get() = type.equals("error", true)
}

data class IndexerTest(val id: Int, val ok: Boolean, val problem: String?)

/** Talks to Prowlarr (API v1). */
class ProwlarrClient(private val s: ServiceConfig) {
    private suspend fun call(method: String, path: String, body: String? = null, timeoutMs: Int = 12_000): String {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            try {
                Http.request(method, base + path, s.apiKey, body, timeoutMs)
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id)
                throw e
            }
        }
    }

    suspend fun version(): String = JSONObject(call("GET", "/api/v1/system/status")).optString("version")

    /** Indexers by how long they take to answer, slowest first: (name, average seconds). */
    suspend fun slowest(): List<Pair<String, Double>> {
        val o = JSONObject(call("GET", "/api/v1/indexerstats"))
        val a = o.optJSONArray("indexers") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { it.optString("indexerName") to it.optDouble("averageResponseTime") / 1000.0 }
            .filter { it.second > 0 }.sortedByDescending { it.second }
    }

    suspend fun indexers(): List<Indexer> = coroutineScope {
        val status = async {
            runCatching {
                val a = JSONArray(call("GET", "/api/v1/indexerstatus"))
                (0 until a.length()).map { a.getJSONObject(it) }.associate {
                    it.optInt("indexerId") to (ArrClient.parseInstant(it.optString("disabledTill")) to ArrClient.parseInstant(it.optString("mostRecentFailure")))
                }
            }.getOrDefault(emptyMap())
        }
        val stats = async {
            runCatching {
                val a = JSONObject(call("GET", "/api/v1/indexerstats")).optJSONArray("indexers") ?: JSONArray()
                (0 until a.length()).map { a.getJSONObject(it) }.associateBy { it.optInt("indexerId") }
            }.getOrDefault(emptyMap())
        }
        val a = JSONArray(call("GET", "/api/v1/indexer"))
        val st = status.await()
        val sx = stats.await()
        (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val id = o.optInt("id")
            val x = sx[id]
            Indexer(
                id, o.optString("name"), o.optBoolean("enable"), o.optString("protocol"), o.optInt("priority"), st[id]?.first, o,
                lastFailure = st[id]?.second,
                queries = x?.optInt("numberOfQueries") ?: 0, failedQueries = x?.optInt("numberOfFailedQueries") ?: 0,
                grabs = x?.optInt("numberOfGrabs") ?: 0, failedGrabs = x?.optInt("numberOfFailedGrabs") ?: 0,
            )
        }.sortedWith(compareByDescending<Indexer> { it.troubled }.thenBy { it.name.lowercase() })
    }

    suspend fun health(): List<Health> {
        val a = JSONArray(call("GET", "/api/v1/health"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Health(it.optString("type"), it.optString("message")) }
    }

    suspend fun setEnabled(ix: Indexer, on: Boolean) {
        call("PUT", "/api/v1/indexer/${ix.id}", JSONObject(ix.raw.toString()).put("enable", on).toString())
    }

    /** Tests one indexer: null if it passed, otherwise what's wrong. */
    suspend fun testOne(ix: Indexer): String? {
        val base = Reach.base(s)
        val r = withContext(Dispatchers.IO) { Http.call("POST", "$base/api/v1/indexer/test", s.authHeaders(), ix.raw.toString(), timeoutMs = 60_000) }
        if (r.code in 200..299) return null
        if (r.code == 401 || r.code == 403) throw HttpError(r.code, "The API key was refused")
        val a = runCatching { JSONArray(r.text) }.getOrNull()
        return a?.optJSONObject(0)?.optString("errorMessage")?.takeIf { it.isNotBlank() } ?: "Prowlarr replied ${r.code}"
    }

    /** Tests every indexer. Prowlarr answers 400 when any fail, with the details in the body. */
    suspend fun testAll(): List<IndexerTest> {
        val base = Reach.base(s)
        val r = withContext(Dispatchers.IO) { Http.call("POST", "$base/api/v1/indexer/testall", s.authHeaders(), "", timeoutMs = 120_000) }
        if (r.code == 401 || r.code == 403) throw HttpError(r.code, "The API key was refused")
        val a = runCatching { JSONArray(r.text) }.getOrNull() ?: throw HttpError(r.code, "Prowlarr replied ${r.code}")
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val fails = o.optJSONArray("validationFailures")
            IndexerTest(o.optInt("id"), o.optBoolean("isValid"), fails?.optJSONObject(0)?.optString("errorMessage"))
        }
    }

    /** Searches all enabled indexers (or just [indexerIds]). */
    suspend fun search(query: String, indexerIds: List<Int> = emptyList()): List<Release> {
        val q = URLEncoder.encode(query, "UTF-8")
        val ids = indexerIds.joinToString("") { "&indexerIds=$it" }
        val a = JSONArray(call("GET", "/api/v1/search?query=$q&type=search&limit=100&offset=0$ids", timeoutMs = 120_000))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Release(
                guid = o.optString("guid"),
                indexerId = o.optInt("indexerId"),
                title = o.optString("title"),
                indexer = o.optString("indexer"),
                size = o.optLong("size"),
                seeders = if (o.has("seeders") && !o.isNull("seeders")) o.optInt("seeders") else null,
                leechers = if (o.has("leechers") && !o.isNull("leechers")) o.optInt("leechers") else null,
                quality = o.optJSONArray("categories")?.optJSONObject(0)?.optString("name").orEmpty(),
                ageHours = o.optDouble("ageHours", o.optDouble("age", 0.0) * 24),
                protocol = o.optString("protocol"),
                raw = o.toString(),
            )
        }
    }

    /** Sends a release to Prowlarr's download client. */
    suspend fun grab(r: Release) {
        val body = r.raw ?: JSONObject().put("guid", r.guid).put("indexerId", r.indexerId).toString()
        call("POST", "/api/v1/search", body, timeoutMs = 60_000)
    }
}
