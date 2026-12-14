package com.wellsey.rudder.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

// ---------------- Lidarr ----------------

data class Artist(
    val serviceId: String, val id: Int, val name: String, val overview: String, val image: String?,
    val monitored: Boolean, val albums: Int, val tracks: Int, val haveTracks: Int, val size: Long, val genres: String, val status: String,
) {
    val key get() = "$serviceId:$id"
    val complete get() = tracks > 0 && haveTracks >= tracks
}

data class Album(
    val id: Int, val artistId: Int, val artist: String, val title: String, val type: String, val released: Instant?,
    val monitored: Boolean, val tracks: Int, val haveTracks: Int, val image: String?,
) {
    val complete get() = tracks > 0 && haveTracks >= tracks
}

class LidarrClient(s: ServiceConfig) : BaseClient(s) {
    private fun img(o: JSONObject, type: String): String? {
        val list = o.optJSONArray("images").objs()
        val hit = list.firstOrNull { it.s("coverType") == type } ?: list.firstOrNull()
        return hit?.s("remoteUrl")?.ifBlank { null } ?: hit?.s("url")?.ifBlank { null }
    }

    suspend fun artists(): List<Artist> = JSONArray(get("/api/v1/artist")).objs().map { o ->
        val st = o.optJSONObject("statistics") ?: JSONObject()
        Artist(
            s.id, o.optInt("id"), o.s("artistName"), o.s("overview"), img(o, "poster"), o.optBoolean("monitored"),
            st.optInt("albumCount"), st.optInt("trackCount"), st.optInt("trackFileCount"), st.optLong("sizeOnDisk"),
            o.optJSONArray("genres")?.let { g -> (0 until g.length()).joinToString(", ") { g.optString(it) } }.orEmpty(), o.s("status"),
        )
    }.sortedBy { it.name.lowercase().removePrefix("the ") }

    private fun album(o: JSONObject): Album {
        val st = o.optJSONObject("statistics") ?: JSONObject()
        return Album(
            o.optInt("id"), o.optInt("artistId"), o.optJSONObject("artist")?.s("artistName").orEmpty(), o.s("title"), o.s("albumType"),
            ArrClient.parseInstant(o.s("releaseDate")), o.optBoolean("monitored"), st.optInt("trackCount"), st.optInt("trackFileCount"), img(o, "cover"),
        )
    }

    suspend fun albums(artistId: Int): List<Album> =
        JSONArray(get("/api/v1/album?artistId=$artistId")).objs().map { album(it) }.sortedByDescending { it.released }

    suspend fun missing(): List<Album> =
        JSONObject(get("/api/v1/wanted/missing?page=1&pageSize=50&sortKey=releaseDate&sortDirection=descending&includeArtist=true")).optJSONArray("records").objs().map { album(it) }

    suspend fun searchAlbums(ids: List<Int>) {
        call("POST", "/api/v1/command", JSONObject().put("name", "AlbumSearch").put("albumIds", JSONArray(ids)).toString())
    }

    suspend fun searchArtist(id: Int) {
        call("POST", "/api/v1/command", JSONObject().put("name", "ArtistSearch").put("artistId", id).toString())
    }

    suspend fun setAlbumMonitored(ids: List<Int>, on: Boolean) {
        call("PUT", "/api/v1/album/monitor", JSONObject().put("albumIds", JSONArray(ids)).put("monitored", on).toString())
    }

    suspend fun setArtistMonitored(id: Int, on: Boolean) {
        val o = JSONObject(get("/api/v1/artist/$id")).put("monitored", on)
        call("PUT", "/api/v1/artist/$id", o.toString())
    }

    /** Artists from MusicBrainz, to add. */
    suspend fun lookup(term: String): List<JSONObject> = JSONArray(get("/api/v1/artist/lookup?term=${enc(term)}")).objs()

    fun lookupImage(o: JSONObject): String? = img(o, "poster")

    suspend fun add(found: JSONObject) {
        val quality = JSONArray(get("/api/v1/qualityprofile")).objs().firstOrNull()?.optInt("id") ?: throw HttpError(400, "Lidarr has no quality profile")
        val meta = JSONArray(get("/api/v1/metadataprofile")).objs().firstOrNull()?.optInt("id") ?: throw HttpError(400, "Lidarr has no metadata profile")
        val root = JSONArray(get("/api/v1/rootfolder")).objs().firstOrNull()?.s("path") ?: throw HttpError(400, "Lidarr has no root folder")
        val body = JSONObject(found.toString())
            .put("qualityProfileId", quality).put("metadataProfileId", meta).put("rootFolderPath", root).put("monitored", true)
            .put("addOptions", JSONObject().put("monitor", "all").put("searchForMissingAlbums", true))
        call("POST", "/api/v1/artist", body.toString())
    }

    suspend fun queue(): List<QueueLine> =
        JSONObject(get("/api/v1/queue?page=1&pageSize=50&includeArtist=true&includeAlbum=true")).optJSONArray("records").objs().map { o ->
            val size = o.optDouble("size").toLong()
            val left = o.optDouble("sizeleft").toLong()
            QueueLine(
                o.optJSONObject("artist")?.s("artistName").orEmpty(), o.optJSONObject("album")?.s("title") ?: o.s("title"),
                if (size > 0) (size - left).toFloat() / size else 0f, o.s("status"), o.s("timeleft"),
            )
        }
}

data class QueueLine(val title: String, val detail: String, val progress: Float, val status: String, val timeLeft: String)

// ---------------- Bazarr ----------------

data class SubMissing(val title: String, val detail: String, val languages: String, val seriesId: Int?, val movieId: Int?)
data class SubDone(val title: String, val detail: String, val language: String, val provider: String, val action: String, val at: String)
data class SubSummary(val episodes: Int, val movies: Int, val providers: Int, val missingEps: List<SubMissing>, val missingMovies: List<SubMissing>, val history: List<SubDone>)

class BazarrClient(s: ServiceConfig) : BaseClient(s) {
    private fun langs(o: JSONObject) = o.optJSONArray("missing_subtitles").objs().joinToString(", ") { l ->
        l.s("name") + if (l.optBoolean("hi")) " (HI)" else if (l.optBoolean("forced")) " (forced)" else ""
    }

    suspend fun summary(): SubSummary {
        val badges = runCatching { JSONObject(get("/api/badges")) }.getOrDefault(JSONObject())
        val eps = runCatching { JSONObject(get("/api/episodes/wanted?start=0&length=50")).optJSONArray("data").objs() }.getOrDefault(emptyList()).map { o ->
            SubMissing(o.s("seriesTitle"), listOf(o.s("episode_number"), o.s("episodeTitle")).filter { it.isNotBlank() }.joinToString(" · "), langs(o), o.optInt("sonarrSeriesId"), null)
        }
        val movies = runCatching { JSONObject(get("/api/movies/wanted?start=0&length=50")).optJSONArray("data").objs() }.getOrDefault(emptyList()).map { o ->
            SubMissing(o.s("title"), "", langs(o), null, o.optInt("radarrId"))
        }
        val hist = (runCatching { JSONObject(get("/api/episodes/history?start=0&length=15")).optJSONArray("data").objs() }.getOrDefault(emptyList()).map { o ->
            SubDone(o.s("seriesTitle"), listOf(o.s("episode_number"), o.s("episodeTitle")).filter { it.isNotBlank() }.joinToString(" · "), o.optJSONObject("language")?.s("name").orEmpty(), o.s("provider"), o.s("description"), o.s("timestamp"))
        } + runCatching { JSONObject(get("/api/movies/history?start=0&length=15")).optJSONArray("data").objs() }.getOrDefault(emptyList()).map { o ->
            SubDone(o.s("title"), "", o.optJSONObject("language")?.s("name").orEmpty(), o.s("provider"), o.s("description"), o.s("timestamp"))
        })
        return SubSummary(badges.optInt("episodes"), badges.optInt("movies"), badges.optInt("providers"), eps, movies, hist)
    }

    suspend fun searchSeries(id: Int) {
        call("PATCH", "/api/series?seriesid=$id&action=search-missing")
    }

    suspend fun searchMovie(id: Int) {
        call("PATCH", "/api/movies?radarrid=$id&action=search-missing")
    }

    /** Runs Bazarr's "search for all missing subtitles" jobs. */
    suspend fun searchAll() {
        runCatching { call("POST", "/api/system/tasks?taskid=wanted_search_missing_subtitles_series") }
        call("POST", "/api/system/tasks?taskid=wanted_search_missing_subtitles_movies")
    }
}

// ---------------- Audiobookshelf ----------------

data class AbsLibrary(val id: String, val name: String, val type: String, val items: Int, val authors: Int, val hours: Double, val size: Long)
data class AbsItem(val id: String, val title: String, val author: String, val progress: Float, val cover: String)
data class AbsSession(val title: String, val author: String, val minutes: Long, val at: Long)
data class AbsSummary(val libraries: List<AbsLibrary>, val inProgress: List<AbsItem>, val totalHours: Double, val todayMinutes: Long, val recent: List<AbsSession>, val week: List<Pair<String, Long>>)

class AbsClient(s: ServiceConfig) : BaseClient(s) {
    suspend fun summary(): AbsSummary {
        val b = base()
        val libs = JSONObject(get("/api/libraries")).optJSONArray("libraries").objs().map { l ->
            val st = runCatching { JSONObject(get("/api/libraries/${l.s("id")}/stats")) }.getOrDefault(JSONObject())
            AbsLibrary(l.s("id"), l.s("name"), l.s("mediaType"), st.optInt("totalItems"), st.optInt("totalAuthors"), st.optDouble("totalDuration") / 3600, st.optLong("totalSize"))
        }
        val me = runCatching { JSONObject(get("/api/me")) }.getOrDefault(JSONObject())
        val progress = me.optJSONArray("mediaProgress").objs().associate { it.s("libraryItemId") to it.optDouble("progress").toFloat() }
        val inProgress = runCatching { JSONObject(get("/api/me/items-in-progress")).optJSONArray("libraryItems").objs() }.getOrDefault(emptyList()).map { o ->
            val meta = o.optJSONObject("media")?.optJSONObject("metadata") ?: JSONObject()
            val id = o.s("id")
            AbsItem(id, meta.s("title"), meta.s("authorName"), progress[id] ?: 0f, "$b/api/items/$id/cover?token=${enc(s.apiKey)}")
        }
        val stats = runCatching { JSONObject(get("/api/me/listening-stats")) }.getOrDefault(JSONObject())
        val days = stats.optJSONObject("days")
        val week = (6 downTo 0).map { back ->
            val d = java.time.LocalDate.now().minusDays(back.toLong())
            d.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() } to ((days?.optDouble(d.toString()) ?: 0.0) / 60).toLong()
        }
        val recent = stats.optJSONArray("recentSessions").objs().take(10).map { o ->
            AbsSession(o.s("displayTitle"), o.s("displayAuthor"), (o.optDouble("timeListening") / 60).toLong(), o.optLong("updatedAt"))
        }
        return AbsSummary(libs, inProgress, stats.optDouble("totalTime") / 3600, (stats.optDouble("today") / 60).toLong(), recent, week)
    }

    suspend fun scan(libraryId: String) {
        call("POST", "/api/libraries/$libraryId/scan")
    }
}

// ---------------- Jackett and NZBHydra2 ----------------

data class FoundRelease(
    val title: String, val indexer: String, val size: Long, val seeders: Int?, val peers: Int?, val ageHours: Double,
    val link: String, val torrent: Boolean, val category: String,
)

class JackettClient(s: ServiceConfig) : BaseClient(s) {
    suspend fun search(q: String): List<FoundRelease> =
        JSONObject(call("GET", "/api/v2.0/indexers/all/results?Query=${enc(q)}", timeoutMs = 120_000)).optJSONArray("Results").objs().map { o ->
            val pub = ArrClient.parseInstant(o.s("PublishDate"))
            FoundRelease(
                o.s("Title"), o.s("Tracker"), o.optLong("Size"), o.optInt("Seeders"), o.optInt("Peers"),
                pub?.let { (Instant.now().epochSecond - it.epochSecond) / 3600.0 } ?: 0.0,
                o.s("MagnetUri").ifBlank { o.s("Link") }, true, o.s("CategoryDesc"),
            )
        }
}

class HydraClient(s: ServiceConfig) : BaseClient(s) {
    suspend fun search(q: String): List<FoundRelease> {
        val o = JSONObject(call("GET", "/api?t=search&o=json&q=${enc(q)}", timeoutMs = 120_000))
        val ch = o.optJSONObject("channel") ?: o
        val items = ch.optJSONArray("item") ?: ch.optJSONObject("item")?.let { JSONArray().put(it) } ?: JSONArray()
        return items.objs().map { it ->
            fun attr(name: String): String = (it.optJSONArray("attr") ?: it.optJSONArray("newznab:attr")).objs()
                .map { a -> a.optJSONObject("@attributes") ?: a }.firstOrNull { a -> a.s("name") == name }?.s("value").orEmpty()
            val enclosure = it.optJSONObject("enclosure")?.let { e -> e.optJSONObject("@attributes") ?: e }
            val pub = runCatching { java.time.ZonedDateTime.parse(it.s("pubDate"), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()
            val link = enclosure?.s("url")?.ifBlank { null } ?: it.s("link")
            FoundRelease(
                it.s("title"), attr("hydraIndexerName").ifBlank { attr("indexer") }, attr("size").toLongOrNull() ?: enclosure?.optLong("length") ?: 0,
                attr("seeders").toIntOrNull(), attr("peers").toIntOrNull(), pub?.let { p -> (Instant.now().epochSecond - p.epochSecond) / 3600.0 } ?: 0.0,
                link, link.startsWith("magnet:") || attr("downloadType") == "torrent", attr("category"),
            )
        }
    }
}

// ---------------- Plex and Tautulli ----------------

data class PlexPlaying(val user: String, val title: String, val detail: String, val player: String, val image: String?, val progress: Float, val paused: Boolean, val transcoding: Boolean)
data class PlexItem(val title: String, val detail: String, val image: String?)
data class PlexSection(val key: String, val title: String, val type: String, val count: Int)
data class PlexOverview(val playing: List<PlexPlaying>, val onDeck: List<PlexItem>, val recent: List<PlexItem>, val sections: List<PlexSection>)

class PlexClient(s: ServiceConfig) : BaseClient(s) {
    private fun meta(t: String) = JSONObject(t).optJSONObject("MediaContainer") ?: JSONObject()

    private fun img(b: String, path: String?) = path?.takeIf { it.isNotBlank() }?.let { "$b$it?X-Plex-Token=${enc(s.apiKey)}" }

    private fun label(o: JSONObject): Pair<String, String> = when (o.s("type")) {
        "episode" -> o.s("grandparentTitle") to "S%02dE%02d · %s".format(o.optInt("parentIndex"), o.optInt("index"), o.s("title"))
        "season" -> o.s("parentTitle") to o.s("title")
        "track" -> o.s("grandparentTitle") to o.s("title")
        else -> o.s("title") to (o.optInt("year").takeIf { it > 0 }?.toString() ?: o.s("type").replaceFirstChar { it.uppercase() })
    }

    suspend fun overview(): PlexOverview {
        val b = base()
        val playing = runCatching { meta(get("/status/sessions")).optJSONArray("Metadata").objs() }.getOrDefault(emptyList()).map { o ->
            val (t, d) = label(o)
            val dur = o.optLong("duration")
            PlexPlaying(
                o.optJSONObject("User")?.s("title").orEmpty().ifBlank { "Someone" }, t, d,
                o.optJSONObject("Player")?.let { p -> listOf(p.s("product"), p.s("title")).filter { it.isNotBlank() }.joinToString(" · ") }.orEmpty(),
                img(b, o.s("grandparentThumb").ifBlank { o.s("thumb") }), if (dur > 0) o.optLong("viewOffset").toFloat() / dur else 0f,
                o.optJSONObject("Player")?.s("state") == "paused", o.has("TranscodeSession"),
            )
        }
        suspend fun items(path: String) = runCatching { meta(get(path)).optJSONArray("Metadata").objs() }.getOrDefault(emptyList()).map { o ->
            val (t, d) = label(o)
            PlexItem(t, d, img(b, o.s("grandparentThumb").ifBlank { o.s("parentThumb").ifBlank { o.s("thumb") } }))
        }
        val sections = runCatching { meta(get("/library/sections")).optJSONArray("Directory").objs() }.getOrDefault(emptyList()).map { d ->
            val count = runCatching { meta(get("/library/sections/${d.s("key")}/all?X-Plex-Container-Start=0&X-Plex-Container-Size=0")).optInt("totalSize") }.getOrDefault(0)
            PlexSection(d.s("key"), d.s("title"), d.s("type"), count)
        }
        return PlexOverview(playing, items("/library/onDeck?X-Plex-Container-Start=0&X-Plex-Container-Size=15"), items("/library/recentlyAdded?X-Plex-Container-Start=0&X-Plex-Container-Size=20"), sections)
    }

    /** Watched films and fully watched shows, keyed like [JellyfinClient.watched]. */
    suspend fun watched(): Map<String, java.time.Instant?> = activity().first

    /** What's been fully watched (and when), and everything anyone has at least started. */
    suspend fun activity(): Pair<Map<String, java.time.Instant?>, Set<String>> {
        val out = HashMap<String, java.time.Instant?>()
        val started = HashSet<String>()
        val dirs = meta(get("/library/sections")).optJSONArray("Directory").objs().filter { it.s("type") == "movie" || it.s("type") == "show" }
        for (d in dirs) {
            val items = meta(get("/library/sections/${d.s("key")}/all?includeGuids=1")).optJSONArray("Metadata").objs()
            for (o in items) {
                val seen = if (d.s("type") == "movie") o.optInt("viewCount") > 0
                else o.optInt("leafCount") > 0 && o.optInt("viewedLeafCount") >= o.optInt("leafCount")
                val begun = seen || o.optLong("viewOffset") > 0 || o.optInt("viewedLeafCount") > 0 || o.optLong("lastViewedAt") > 0
                if (!begun) continue
                val last = o.optLong("lastViewedAt").takeIf { it > 0 }?.let { java.time.Instant.ofEpochSecond(it) }
                val keys = buildList {
                    o.optJSONArray("Guid").objs().forEach { g ->
                        val id = g.s("id")
                        when {
                            id.startsWith("tmdb://") -> add("tmdb:${id.removePrefix("tmdb://")}")
                            id.startsWith("tvdb://") -> add("tvdb:${id.removePrefix("tvdb://")}")
                        }
                    }
                    add("title:${o.s("title").lowercase()}|${o.optInt("year")}")
                }
                started += keys
                if (seen) keys.forEach { out[it] = last }
            }
        }
        return out to started
    }

    suspend fun scan(sections: List<PlexSection>) {
        sections.forEach { get("/library/sections/${it.key}/refresh") }
    }
}

data class TautulliStats(val playing: List<PlexPlaying>, val tops: List<Pair<String, List<Pair<String, String>>>>, val history: List<Played>)

class TautulliClient(s: ServiceConfig) : BaseClient(s) {
    private suspend fun cmd(c: String): Any? = JSONObject(get("/api/v2?cmd=$c")).optJSONObject("response")?.opt("data")

    suspend fun stats(days: Int): TautulliStats {
        val b = base()
        fun img(thumb: String) = thumb.takeIf { it.isNotBlank() }?.let { s.withKey("$b/api/v2?cmd=pms_image_proxy&img=${enc(it)}&width=300") }
        val act = runCatching { (cmd("get_activity") as? JSONObject)?.optJSONArray("sessions").objs() }.getOrDefault(emptyList()).map { o ->
            val ep = o.s("media_type") == "episode"
            PlexPlaying(
                o.s("friendly_name"), if (ep) o.s("grandparent_title") else o.s("title"),
                if (ep) "S%02dE%02d · %s".format(o.optInt("parent_media_index"), o.optInt("media_index"), o.s("title")) else o.s("year"),
                listOf(o.s("platform"), o.s("player")).filter { it.isNotBlank() }.joinToString(" · "),
                img(o.s("grandparent_thumb").ifBlank { o.s("thumb") }), (o.s("progress_percent").toFloatOrNull() ?: 0f) / 100f,
                o.s("state") == "paused", o.s("transcode_decision") == "transcode",
            )
        }
        val names = mapOf("top_movies" to "Top films", "top_tv" to "Top shows", "top_music" to "Top music", "top_users" to "Most active", "top_platforms" to "Devices", "top_libraries" to "Libraries")
        val tops = runCatching { (cmd("get_home_stats&time_range=$days&stats_count=5") as? JSONArray).objs() }.getOrDefault(emptyList()).mapNotNull { st ->
            val label = names[st.s("stat_id")] ?: return@mapNotNull null
            label to st.optJSONArray("rows").objs().map { r ->
                (r.s("title").ifBlank { r.s("friendly_name").ifBlank { r.s("platform").ifBlank { r.s("section_name") } } }) to "${r.optInt("total_plays")} plays"
            }
        }.filter { it.second.isNotEmpty() }
        val hist = runCatching { (cmd("get_history&length=20") as? JSONObject)?.optJSONArray("data").objs() }.getOrDefault(emptyList()).map { o ->
            Played(o.s("friendly_name"), o.s("full_title"), "", o.optLong("date").takeIf { it > 0 }?.let { Instant.ofEpochSecond(it) }, o.optLong("duration") / 60, o.s("player"), null)
        }
        return TautulliStats(act, tops, hist)
    }
}

// ---------------- Tdarr ----------------

data class TdarrWorker(val node: String, val file: String, val percent: Float, val eta: String, val type: String)
data class TdarrStats(
    val files: Int, val transcodes: Int, val healthChecks: Int, val savedGb: Double,
    val queued: Int, val done: Int, val failed: Int, val healthQueued: Int, val healthFailed: Int,
    val nodes: Int, val workers: List<TdarrWorker>,
)

class TdarrClient(s: ServiceConfig) : BaseClient(s) {
    suspend fun stats(): TdarrStats {
        val body = JSONObject().put("data", JSONObject().put("collection", "StatisticsJSONDB").put("mode", "getById").put("docID", "statistics")).toString()
        val st = runCatching { JSONObject(call("POST", "/api/v2/cruddb", body)) }.getOrDefault(JSONObject())
        val nodes = runCatching { JSONObject(get("/api/v2/get-nodes")) }.getOrDefault(JSONObject())
        val workers = nodes.keys().asSequence().flatMap { id ->
            val n = nodes.optJSONObject(id) ?: return@flatMap emptySequence()
            val ws = n.optJSONObject("workers") ?: return@flatMap emptySequence()
            ws.keys().asSequence().mapNotNull { k ->
                val w = ws.optJSONObject(k) ?: return@mapNotNull null
                TdarrWorker(n.s("nodeName").ifBlank { id }, w.s("file").substringAfterLast('/'), w.optDouble("percentage").toFloat(), w.s("ETA"), w.s("workerType"))
            }
        }.toList()
        return TdarrStats(
            st.optInt("totalFileCount"), st.optInt("totalTranscodeCount"), st.optInt("totalHealthCheckCount"), st.optDouble("sizeDiff"),
            st.optInt("table1Count"), st.optInt("table2Count"), st.optInt("table3Count"), st.optInt("table4Count"), st.optInt("table6Count"),
            nodes.length(), workers,
        )
    }
}

// ---------------- Uptime Kuma ----------------

data class Monitor(val name: String, val type: String, val status: Int, val responseMs: Int?, val certDays: Int?) {
    val label get() = when (status) { 1 -> "Up"; 0 -> "Down"; 2 -> "Pending"; 3 -> "Maintenance"; else -> "Unknown" }
}

class KumaClient(s: ServiceConfig) : BaseClient(s) {
    private val line = Regex("""^(\w+)\{(.*)\}\s+([-\d.eE+]+)$""")
    private val label = Regex("""(\w+)="((?:[^"\\]|\\.)*)"""")

    suspend fun monitors(): List<Monitor> {
        data class M(var type: String = "", var status: Int = -1, var ms: Int? = null, var cert: Int? = null)
        val map = LinkedHashMap<String, M>()
        get("/metrics").lineSequence().forEach { l ->
            val m = line.find(l.trim()) ?: return@forEach
            val (metric, labels, value) = m.destructured
            val ls = label.findAll(labels).associate { it.groupValues[1] to it.groupValues[2] }
            val name = ls["monitor_name"] ?: return@forEach
            val e = map.getOrPut(name) { M() }
            e.type = ls["monitor_type"] ?: e.type
            val v = value.toDoubleOrNull() ?: return@forEach
            when (metric) {
                "monitor_status" -> e.status = v.toInt()
                "monitor_response_time" -> e.ms = v.toInt().takeIf { it >= 0 }
                "monitor_cert_days_remaining" -> e.cert = v.toInt()
            }
        }
        return map.map { (n, m) -> Monitor(n, m.type, m.status, m.ms, m.cert) }.sortedWith(compareBy({ it.status == 1 }, { it.name.lowercase() }))
    }
}

// ---------------- Portainer ----------------

data class PContainer(val endpointId: Int, val endpoint: String, val id: String, val name: String, val image: String, val state: String, val status: String) {
    val running get() = state == "running"
}

class PortainerClient(s: ServiceConfig) : BaseClient(s) {
    suspend fun containers(): List<PContainer> = JSONArray(get("/api/endpoints")).objs().flatMap { ep ->
        val id = ep.optInt("Id")
        runCatching { JSONArray(get("/api/endpoints/$id/docker/containers/json?all=1")).objs() }.getOrDefault(emptyList()).map { c ->
            PContainer(id, ep.s("Name"), c.s("Id"), c.optJSONArray("Names")?.optString(0).orEmpty().removePrefix("/"), c.s("Image"), c.s("State"), c.s("Status"))
        }
    }.sortedWith(compareBy({ !it.running }, { it.name.lowercase() }))

    suspend fun act(c: PContainer, action: String) {
        call("POST", "/api/endpoints/${c.endpointId}/docker/containers/${c.id}/$action", timeoutMs = 60_000)
    }
}
