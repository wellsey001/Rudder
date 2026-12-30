package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.time.temporal.ChronoUnit

enum class Kind { TV, MOVIE, MUSIC }

data class Season(val number: Int, val monitored: Boolean, val have: Int, val total: Int)

/** A show (Sonarr) or film (Radarr), in your library or from a search. */
data class Media(
    val serviceId: String,
    val kind: Kind,
    val id: Int,
    val title: String,
    val year: Int,
    val overview: String,
    val poster: String?,
    val fanart: String?,
    val monitored: Boolean,
    val status: String,
    /** Network for shows, studio for films. */
    val subtitle: String,
    val have: Int,
    val total: Int,
    val sizeOnDisk: Long,
    val added: String,
    val runtime: Int,
    val certification: String,
    val seasons: List<Season>,
    val raw: JSONObject,
) {
    val key: String get() = "$serviceId:$id"
    val inLibrary: Boolean get() = id > 0
    val complete: Boolean get() = total > 0 && have >= total
    val missing: Int get() = (total - have).coerceAtLeast(0)
}

data class CalItem(
    val serviceId: String,
    val kind: Kind,
    val mediaId: Int,
    val title: String,
    val detail: String,
    val date: Instant,
    val poster: String?,
    val hasFile: Boolean,
    /** A wide backdrop picture of the film or show, for banner rows. */
    val banner: String? = null,
)

data class QueueItem(
    val serviceId: String,
    val kind: Kind,
    val id: Int,
    val title: String,
    val detail: String,
    val progress: Float,
    val size: Long,
    val sizeLeft: Long,
    val timeLeft: String,
    val status: String,
    val problem: String?,
    val client: String,
    /** The show or film it belongs to, for its poster. */
    val mediaId: Int = 0,
    val downloadId: String = "",
    /** Where the finished download sits, as Sonarr/Radarr see it. */
    val outputPath: String = "",
    /** Every message Sonarr/Radarr attached to it. */
    val messages: List<String> = emptyList(),
) {
    /** Finished downloading and being moved into your library right now. */
    val importing: Boolean get() = status == "importing"

    /** Downloaded, but Sonarr or Radarr couldn't import it on its own. */
    val stuck: Boolean
        get() = status in setOf("importPending", "importBlocked", "importFailed", "failedPending") ||
            (problem != null && sizeLeft <= 0L && size > 0L)

    /**
     * Still downloading but something's wrong with the download itself (stalled, no seeds, fetching metadata).
     * That's for the download app to sort out, so importing doesn't come into it.
     */
    val downloadTrouble: Boolean get() = problem != null && !stuck && !importing && !queued

    /**
     * Waiting its turn: the download app has more on the go than it runs at once, or it's paused or delayed on purpose.
     * Nothing's wrong, so it isn't flagged.
     */
    val queued: Boolean
        get() = !stuck && !importing && (status.lowercase() in setOf("queued", "delay", "paused") ||
            messages.any { m -> listOf("queued", "in queue", "waiting in queue").any { m.contains(it, ignoreCase = true) } })

    /** What's wrong with the download, in a word or two: "Stalled", "Getting ready". */
    val troubleLabel: String
        get() {
            val all = (messages + listOfNotNull(problem)).joinToString(" ").lowercase()
            return when {
                "metadata" in all -> "Getting ready"
                "stalled" in all || "no connections" in all || "seed" in all || "peer" in all -> "Stalled"
                "paused" in all -> "Paused"
                else -> "Download problem"
            }
        }
}

data class ImportSetup(
    /** Null when the setting couldn't be read. */
    val hardlinks: Boolean?,
    val completedHandling: Boolean?,
    val roots: List<String>,
    /** Recent imports: (where the download was, where it went). */
    val recent: List<Pair<String, String>>,
) {
    /** True when downloads and the library look like different mounts, so every import is a full copy. */
    val separateMounts: Boolean
        get() = recent.any { (from, to) -> topFolder(from) != topFolder(to) }

    companion object {
        /** "/data/torrents/x" → "data"; "D:\\Downloads" → "d:". */
        fun topFolder(p: String): String = p.replace('\\', '/').trim('/').substringBefore('/').lowercase()
    }
}

/** A file Sonarr or Radarr found in a stuck download, and what it thinks it is. */
data class ImportFile(
    val path: String,
    val name: String,
    val mediaId: Int,
    val mediaTitle: String?,
    val episodeIds: List<Int>,
    val episodes: String,
    val quality: JSONObject?,
    val languages: JSONArray?,
    val releaseGroup: String,
    val rejections: List<String>,
    val downloadId: String,
    val tv: Boolean,
) {
    /** It knows which show/episodes or film this is, so it can be imported. */
    val matched: Boolean get() = mediaId > 0 && (!tv || episodeIds.isNotEmpty())
}

data class Episode(
    val id: Int,
    val season: Int,
    val number: Int,
    val title: String,
    val airDate: Instant?,
    val hasFile: Boolean,
    val monitored: Boolean,
    val overview: String,
    val fileId: Int,
    val quality: String,
    val size: Long,
) {
    val aired: Boolean get() = airDate?.isBefore(Instant.now()) == true
}

/** A release found by an interactive search (Sonarr, Radarr or Prowlarr). */
data class Release(
    val guid: String,
    val indexerId: Int,
    val title: String,
    val indexer: String,
    val size: Long,
    val seeders: Int?,
    val leechers: Int?,
    val quality: String,
    val ageHours: Double,
    val protocol: String,
    val rejected: Boolean = false,
    val rejections: List<String> = emptyList(),
    val score: Int = 0,
    val languages: String = "",
    /** Prowlarr wants the whole release back when grabbing. */
    val raw: String? = null,
    /** Sonarr: the release is a whole season (a season pack), not one episode. */
    val fullSeason: Boolean = false,
)

/** Talks to Sonarr or Radarr (both use the same v3 API style). */
class ArrClient(private val s: ServiceConfig) {
    private val tv = s.type == ServiceType.SONARR
    /** Lidarr speaks v1 of the same API. */
    private val api = if (s.type == ServiceType.LIDARR) "/api/v1" else "/api/v3"
    private val music = s.type == ServiceType.LIDARR
    private val kind = if (tv) Kind.TV else if (music) Kind.MUSIC else Kind.MOVIE
    private val items = if (tv) "series" else "movie"

    private suspend fun call(method: String, path: String, body: String? = null, timeoutMs: Int = 12_000): String {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            try {
                Http.request(method, base + path, s.apiKey, body, timeoutMs)
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id) // try the other address next time
                throw e
            }
        }
    }

    suspend fun version(): String = JSONObject(call("GET", "/api/v3/system/status")).optString("version")

    suspend fun library(): List<Media> = parseList(call("GET", "/api/v3/$items")).sortedBy { sortTitle(it.title) }

    suspend fun lookup(term: String): List<Media> =
        parseList(call("GET", "/api/v3/$items/lookup?term=" + URLEncoder.encode(term, "UTF-8")))

    /**
     * Radarr's own discovery lists: what's trending and popular right now, and films like ones you have.
     * Leaves out anything already in your library or on your exclusions list.
     */
    suspend fun discover(): Map<String, List<Media>> {
        val a = JSONArray(call("GET", "/api/v3/importlist/movie?includeRecommendations=true&includeTrending=true&includePopular=true", timeoutMs = 60_000))
        val raws = (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("isExisting") && !it.optBoolean("isExcluded") }
        fun pick(flag: String) = raws.filter { it.optBoolean(flag) }.map { parse(it) }.distinctBy { it.raw.optInt("tmdbId") }.take(30)
        return linkedMapOf(
            "Trending" to pick("isTrending"),
            "Popular" to pick("isPopular"),
            "Because you have these" to pick("isRecommendation"),
        ).filterValues { it.isNotEmpty() }
    }

    suspend fun qualityProfiles(): List<Pair<Int, String>> = JSONArray(call("GET", "/api/v3/qualityprofile")).let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map { it.optInt("id") to it.optString("name") }
    }

    suspend fun rootFolders(): List<String> = JSONArray(call("GET", "/api/v3/rootfolder")).let { a ->
        (0 until a.length()).map { a.getJSONObject(it).optString("path") }
    }

    /** [monitor] is Sonarr's choice: all, future, missing, firstSeason or none. */
    suspend fun add(m: Media, profileId: Int, rootFolder: String, monitor: String, searchNow: Boolean) {
        val o = JSONObject(m.raw.toString())
            .put("qualityProfileId", profileId)
            .put("rootFolderPath", rootFolder)
            .put("monitored", monitor != "none")
        if (tv) {
            o.put("seasonFolder", true)
            o.put("addOptions", JSONObject().put("monitor", monitor).put("searchForMissingEpisodes", searchNow))
            // Sonarr v3 also needs a language profile; v4 doesn't have them.
            runCatching {
                val langs = JSONArray(call("GET", "/api/v3/languageprofile"))
                if (langs.length() > 0) o.put("languageProfileId", langs.getJSONObject(0).optInt("id"))
            }
        } else {
            o.put("minimumAvailability", "released")
            o.put("addOptions", JSONObject().put("searchForMovie", searchNow).put("monitor", "movieOnly"))
        }
        call("POST", "/api/v3/$items", o.toString())
    }

    /**
     * Points a show or film at a different folder, like Sonarr/Radarr's Edit → Path. With [moveFiles] they move
     * what's already there; without, they just look in the new place (for files you've moved yourself).
     */
    suspend fun setPath(m: Media, path: String, moveFiles: Boolean) {
        val o = JSONObject(m.raw.toString()).put("path", path.trimEnd('/'))
        call("PUT", "/api/v3/$items/${m.id}?moveFiles=$moveFiles", o.toString())
        // Look at the new folder straight away, so files that are already there show up.
        runCatching {
            val cmd = if (tv) JSONObject().put("name", "RescanSeries").put("seriesId", m.id) else JSONObject().put("name", "RescanMovie").put("movieId", m.id)
            call("POST", "/api/v3/command", cmd.toString())
        }
    }

    suspend fun setMonitored(m: Media, on: Boolean) {
        call("PUT", "/api/v3/$items/${m.id}", JSONObject(m.raw.toString()).put("monitored", on).toString())
    }

    suspend fun search(m: Media) {
        val cmd = if (tv) JSONObject().put("name", "SeriesSearch").put("seriesId", m.id)
        else JSONObject().put("name", "MoviesSearch").put("movieIds", JSONArray().put(m.id))
        call("POST", "/api/v3/command", cmd.toString())
    }

    suspend fun delete(m: Media, deleteFiles: Boolean) {
        call("DELETE", "/api/v3/$items/${m.id}?deleteFiles=$deleteFiles")
    }

    suspend fun calendar(days: Long = 14): List<CalItem> {
        val start = Instant.now().truncatedTo(ChronoUnit.DAYS).minus(1, ChronoUnit.DAYS)
        return calendarBetween(start, start.plus(days + 1, ChronoUnit.DAYS))
    }

    suspend fun calendarBetween(start: Instant, end: Instant): List<CalItem> {
        val extra = if (tv) "&includeSeries=true" else if (music) "&includeArtist=true" else ""
        val a = JSONArray(call("GET", "$api/calendar?start=$start&end=$end$extra"))
        val out = ArrayList<CalItem>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (music) {
                // Lidarr's calendar is albums by release date.
                val date = parseInstant(o.optString("releaseDate")) ?: continue
                val artist = o.optJSONObject("artist")
                val have = (o.optJSONObject("statistics")?.optInt("trackFileCount") ?: 0) > 0
                out += CalItem(
                    s.id, kind, o.optInt("artistId"), artist?.optString("artistName") ?: "Album",
                    o.optString("title") + (o.optString("albumType").takeIf { it.isNotBlank() && it != "Album" }?.let { " ($it)" } ?: ""),
                    date, image(o, "cover") ?: artist?.let { image(it, "poster") }, have,
                    artist?.let { image(it, "fanart") ?: image(it, "banner") },
                )
            } else if (tv) {
                val series = o.optJSONObject("series")
                val date = parseInstant(o.optString("airDateUtc")) ?: continue
                out += CalItem(
                    s.id, kind, o.optInt("seriesId"),
                    series?.optString("title") ?: "Episode",
                    "S%02dE%02d · %s".format(o.optInt("seasonNumber"), o.optInt("episodeNumber"), o.optString("title")),
                    date, series?.let { image(it, "poster") }, o.optBoolean("hasFile"),
                    series?.let { image(it, "fanart") ?: image(it, "banner") },
                )
            } else {
                listOf("inCinemas" to "In cinemas", "digitalRelease" to "Digital release", "physicalRelease" to "Physical release").forEach { (field, label) ->
                    val d = parseInstant(o.optString(field)) ?: return@forEach
                    if (d.isBefore(start) || d.isAfter(end)) return@forEach
                    out += CalItem(s.id, kind, o.optInt("id"), o.optString("title"), label, d, image(o, "poster"), o.optBoolean("hasFile"), image(o, "fanart"))
                }
            }
        }
        return out
    }

    suspend fun queue(): List<QueueItem> {
        val extra = if (tv) "&includeSeries=true&includeEpisode=true" else if (music) "&includeArtist=true&includeAlbum=true" else "&includeMovie=true"
        val records = JSONObject(call("GET", "$api/queue?page=1&pageSize=100$extra")).optJSONArray("records") ?: return emptyList()
        return (0 until records.length()).map { records.getJSONObject(it) }.map { o ->
            val size = o.optDouble("size", 0.0).toLong()
            val left = o.optDouble("sizeleft", 0.0).toLong()
            val title: String
            val detail: String
            if (music) {
                title = o.optJSONObject("artist")?.optString("artistName") ?: o.optString("title")
                detail = o.optJSONObject("album")?.optString("title") ?: o.optString("title")
            } else if (tv) {
                title = o.optJSONObject("series")?.optString("title") ?: o.optString("title")
                val ep = o.optJSONObject("episode")
                detail = if (ep != null) "S%02dE%02d · %s".format(ep.optInt("seasonNumber"), ep.optInt("episodeNumber"), ep.optString("title")) else o.optString("title")
            } else {
                title = o.optJSONObject("movie")?.optString("title") ?: o.optString("title")
                detail = o.optString("title")
            }
            val messages = o.optJSONArray("statusMessages")
            val problem = o.optString("errorMessage").ifBlank { null }
                ?: messages?.optJSONObject(0)?.optJSONArray("messages")?.optString(0)?.ifBlank { null }
                    ?.takeIf { o.optString("trackedDownloadStatus") == "warning" || o.optString("trackedDownloadStatus") == "error" }
            QueueItem(
                s.id, kind, o.optInt("id"), title, detail,
                if (size > 0) (1f - left.toFloat() / size).coerceIn(0f, 1f) else 0f,
                size, left, o.optString("timeleft"),
                o.optString("trackedDownloadState").ifBlank { o.optString("status") },
                problem, o.optString("downloadClient"),
                if (tv) o.optInt("seriesId") else if (music) o.optInt("artistId") else o.optInt("movieId"),
                o.optString("downloadId"),
                o.optString("outputPath"),
                buildList {
                    o.optString("errorMessage").takeIf { it.isNotBlank() }?.let { add(it) }
                    if (messages != null) for (i in 0 until messages.length()) {
                        val m = messages.optJSONObject(i) ?: continue
                        val list = m.optJSONArray("messages") ?: continue
                        for (j in 0 until list.length()) list.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }.distinct(),
            )
        }
    }

    /** Folders inside [path] as Sonarr/Radarr see them ("" lists the top). */
    suspend fun folders(path: String): List<String> {
        val o = JSONObject(call("GET", "$api/filesystem?path=${java.net.URLEncoder.encode(path, "UTF-8")}&includeFiles=false&allowFoldersWithoutTrailingSlashes=true"))
        val d = o.optJSONArray("directories") ?: return emptyList()
        return (0 until d.length()).map { d.getJSONObject(it).optString("path").trimEnd('/') }.filter { it.isNotBlank() }
    }

    /** What's been imported (downloaded and ready to watch) since [since], as readable titles. */
    suspend fun imported(since: Instant): List<String> = importedItems(since).map { it.first }.distinct()

    /** What was imported since [since]: a line to show, and the show or film's key to open it. */
    suspend fun importedItems(since: Instant): List<Pair<String, String>> {
        val extra = if (tv) "&includeSeries=true&includeEpisode=true" else "&includeMovie=true"
        val a = JSONArray(call("GET", "/api/v3/history/since?date=$since&eventType=3$extra"))
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optString("eventType") == "downloadFolderImported" }
            .map { o ->
                val line = if (tv) {
                    val ep = o.optJSONObject("episode")
                    val show = o.optJSONObject("series")?.optString("title") ?: o.optString("sourceTitle")
                    if (ep != null) "%s S%02dE%02d · %s".format(show, ep.optInt("seasonNumber"), ep.optInt("episodeNumber"), ep.optString("title")) else show
                } else {
                    val m = o.optJSONObject("movie")
                    m?.let { "${it.optString("title")} (${it.optInt("year")})" } ?: o.optString("sourceTitle")
                }
                line to "${s.id}:${if (tv) o.optInt("seriesId") else o.optInt("movieId")}"
            }
            .distinctBy { it.first }
    }

    // ---- Fixing stuck downloads ----

    /** Asks Sonarr/Radarr/Lidarr to look at a finished download again and import it. */
    suspend fun retryImport(q: QueueItem) {
        val name = when { tv -> "DownloadedEpisodesScan"; music -> "DownloadedAlbumsScan"; else -> "DownloadedMoviesScan" }
        val cmd = JSONObject().put("name", name).put("importMode", "Auto")
        if (q.outputPath.isNotBlank()) cmd.put("path", q.outputPath)
        if (q.downloadId.isNotBlank()) cmd.put("downloadClientId", q.downloadId)
        call("POST", "$api/command", cmd.toString())
        runCatching { call("POST", "$api/command", JSONObject().put("name", "RefreshMonitoredDownloads").toString()) }
    }

    /** Sonarr/Radarr's own health warnings, as (warning or error, message). */
    suspend fun health(): List<Pair<String, String>> {
        val a = JSONArray(call("GET", "$api/health"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { it.optString("type") to it.optString("message") }
    }

    /** The parts of the setup that decide whether imports are instant moves or slow copies. */
    suspend fun importSetup(): ImportSetup {
        val mm = runCatching { JSONObject(call("GET", "$api/config/mediamanagement")) }.getOrNull()
        val dc = runCatching { JSONObject(call("GET", "$api/config/downloadclient")) }.getOrNull()
        val roots = runCatching { JSONArray(call("GET", "$api/rootfolder")) }.getOrNull()?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("path") } }.orEmpty()
        // A recent import shows where files came from and where they went.
        val recent = runCatching {
            val o = JSONObject(call("GET", "$api/history?page=1&pageSize=10&sortKey=date&sortDirection=descending&eventType=3"))
            val recs = o.optJSONArray("records") ?: JSONArray()
            (0 until recs.length()).map { recs.getJSONObject(it).optJSONObject("data") ?: JSONObject() }
                .map { it.optString("droppedPath") to it.optString("importedPath") }.filter { it.first.isNotBlank() && it.second.isNotBlank() }
        }.getOrDefault(emptyList())
        return ImportSetup(
            hardlinks = mm?.optBoolean("copyUsingHardlinks", true), completedHandling = dc?.optBoolean("enableCompletedDownloadHandling", true),
            roots = roots, recent = recent,
        )
    }

    suspend fun turnOnHardlinks() {
        val mm = JSONObject(call("GET", "$api/config/mediamanagement")).put("copyUsingHardlinks", true)
        call("PUT", "$api/config/mediamanagement", mm.toString())
    }

    suspend fun turnOnCompletedHandling() {
        val dc = JSONObject(call("GET", "$api/config/downloadclient")).put("enableCompletedDownloadHandling", true)
        call("PUT", "$api/config/downloadclient", dc.toString())
    }

    /** Files Sonarr/Radarr could import from a download (by its id) or from a folder on the server ([folder], as they see it). */
    suspend fun importCandidates(downloadId: String, folder: String = ""): List<ImportFile> {
        val by = if (folder.isNotBlank()) "folder=" + URLEncoder.encode(folder, "UTF-8") else "downloadId=$downloadId"
        val a = JSONArray(call("GET", "/api/v3/manualimport?$by&filterExistingFiles=false", timeoutMs = 60_000))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val eps = o.optJSONArray("episodes")
            val epList = if (eps == null) emptyList() else (0 until eps.length()).map { eps.getJSONObject(it) }
            val media = o.optJSONObject(if (tv) "series" else "movie")
            val rej = o.optJSONArray("rejections")
            ImportFile(
                path = o.optString("path"),
                name = o.optString("name").ifBlank { o.optString("relativePath") },
                mediaId = media?.optInt("id") ?: 0,
                mediaTitle = media?.optString("title"),
                episodeIds = epList.map { it.optInt("id") },
                episodes = epList.joinToString(", ") { "S%02dE%02d".format(it.optInt("seasonNumber"), it.optInt("episodeNumber")) },
                quality = o.optJSONObject("quality"),
                languages = o.optJSONArray("languages"),
                releaseGroup = o.optString("releaseGroup"),
                rejections = rej?.let { r -> (0 until r.length()).map { i -> r.optJSONObject(i)?.optString("reason") ?: r.optString(i) }.filter { it.isNotBlank() } } ?: emptyList(),
                downloadId = o.optString("downloadId").ifBlank { downloadId },
                tv = tv,
            )
        }
    }

    /** Every quality Sonarr/Radarr knows, as the objects a manual import expects. */
    suspend fun qualities(): List<Pair<String, JSONObject>> {
        val a = JSONArray(call("GET", "/api/v3/qualitydefinition"))
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { d ->
            val q = d.optJSONObject("quality") ?: return@mapNotNull null
            (d.optString("title").ifBlank { q.optString("name") }) to
                JSONObject().put("quality", q).put("revision", JSONObject().put("version", 1).put("real", 0).put("isRepack", false))
        }
    }

    /** Every audio language Sonarr/Radarr knows: (id, name). */
    suspend fun languages(): List<Pair<Int, String>> {
        val a = JSONArray(call("GET", "/api/v3/language"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { it.optInt("id") to it.optString("name") }
            .filter { it.first >= 0 }.sortedBy { if (it.second == "English") "" else it.second }
    }

    /** Imports the matched files (moving them, like Sonarr and Radarr normally do). */
    suspend fun manualImport(files: List<ImportFile>) {
        val list = JSONArray()
        files.filter { it.matched }.forEach { f ->
            val o = JSONObject().put("path", f.path).put("downloadId", f.downloadId).put("releaseGroup", f.releaseGroup)
            if (tv) o.put("seriesId", f.mediaId).put("episodeIds", JSONArray(f.episodeIds)) else o.put("movieId", f.mediaId)
            f.quality?.let { o.put("quality", it) }
            f.languages?.let { o.put("languages", it) }
            list.put(o)
        }
        if (list.length() == 0) throw HttpError(422, "Nothing in there is matched to a ${if (tv) "show" else "film"} yet")
        call("POST", "/api/v3/command", JSONObject().put("name", "ManualImport").put("importMode", "auto").put("files", list).toString())
    }

    // ---- Episodes (Sonarr) ----

    suspend fun episodes(seriesId: Int): List<Episode> {
        val files = runCatching {
            val a = JSONArray(call("GET", "/api/v3/episodefile?seriesId=$seriesId"))
            (0 until a.length()).map { a.getJSONObject(it) }.associate { f ->
                f.optInt("id") to (f.optJSONObject("quality")?.optJSONObject("quality")?.optString("name").orEmpty() to f.optLong("size"))
            }
        }.getOrDefault(emptyMap())
        val a = JSONArray(call("GET", "/api/v3/episode?seriesId=$seriesId"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val fileId = o.optInt("episodeFileId")
            val f = files[fileId]
            Episode(
                o.optInt("id"), o.optInt("seasonNumber"), o.optInt("episodeNumber"), o.optString("title"),
                parseInstant(o.optString("airDateUtc")), o.optBoolean("hasFile"), o.optBoolean("monitored"),
                o.optString("overview"), fileId, f?.first.orEmpty(), f?.second ?: 0L
            )
        }.sortedWith(compareBy({ it.season }, { it.number }))
    }

    suspend fun setEpisodesMonitored(ids: List<Int>, on: Boolean) {
        call("PUT", "/api/v3/episode/monitor", JSONObject().put("episodeIds", JSONArray(ids)).put("monitored", on).toString())
    }

    /** Lets Sonarr/Radarr/Lidarr pick and download the best release themselves, in the background. */
    suspend fun autoSearch(query: String) {
        val q = query.split('&').associate { it.substringBefore('=') to (it.substringAfter('=').toIntOrNull() ?: 0) }
        val cmd = when {
            q.containsKey("episodeId") -> JSONObject().put("name", "EpisodeSearch").put("episodeIds", JSONArray().put(q["episodeId"]))
            q.containsKey("seasonNumber") -> JSONObject().put("name", "SeasonSearch").put("seriesId", q["seriesId"]).put("seasonNumber", q["seasonNumber"])
            q.containsKey("seriesId") -> JSONObject().put("name", "SeriesSearch").put("seriesId", q["seriesId"])
            q.containsKey("movieId") -> JSONObject().put("name", "MoviesSearch").put("movieIds", JSONArray().put(q["movieId"]))
            q.containsKey("albumId") -> JSONObject().put("name", "AlbumSearch").put("albumIds", JSONArray().put(q["albumId"]))
            else -> throw HttpError(400, "Don't know what to search for")
        }
        call("POST", "$api/command", cmd.toString())
    }

    suspend fun searchEpisodes(ids: List<Int>) {
        call("POST", "/api/v3/command", JSONObject().put("name", "EpisodeSearch").put("episodeIds", JSONArray(ids)).toString())
    }

    suspend fun searchSeason(seriesId: Int, season: Int) {
        call("POST", "/api/v3/command", JSONObject().put("name", "SeasonSearch").put("seriesId", seriesId).put("seasonNumber", season).toString())
    }

    /** Turns monitoring on or off for a whole season (Sonarr updates its episodes to match). */
    suspend fun setSeasonMonitored(seriesId: Int, season: Int, on: Boolean) {
        val o = JSONObject(call("GET", "/api/v3/series/$seriesId"))
        val seasons = o.optJSONArray("seasons") ?: return
        for (i in 0 until seasons.length()) {
            val se = seasons.getJSONObject(i)
            if (se.optInt("seasonNumber") == season) se.put("monitored", on)
        }
        call("PUT", "/api/v3/series/$seriesId", o.toString())
    }

    /** One episode's file, with its mediaInfo (codecs, languages, subtitles). */
    suspend fun episodeFile(fileId: Int): JSONObject = JSONObject(call("GET", "/api/v3/episodefile/$fileId"))

    suspend fun deleteEpisodeFile(fileId: Int) {
        call("DELETE", "/api/v3/episodefile/$fileId")
    }

    // ---- Interactive search ----

    /** Asks every indexer for releases. [query] is e.g. "episodeId=5", "seriesId=1&seasonNumber=2" or "movieId=9". Can take a minute. */
    suspend fun releases(query: String): List<Release> {
        // Sonarr/Radarr ask every indexer and only answer when the slowest one has: allow 5 minutes.
        val a = JSONArray(call("GET", "$api/release?$query", timeoutMs = 300_000))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            val rej = o.optJSONArray("rejections")
            Release(
                guid = o.optString("guid"),
                indexerId = o.optInt("indexerId"),
                title = o.optString("title"),
                indexer = o.optString("indexer"),
                size = o.optLong("size"),
                seeders = if (o.has("seeders") && !o.isNull("seeders")) o.optInt("seeders") else null,
                leechers = if (o.has("leechers") && !o.isNull("leechers")) o.optInt("leechers") else null,
                quality = o.optJSONObject("quality")?.optJSONObject("quality")?.optString("name").orEmpty(),
                ageHours = o.optDouble("ageHours", o.optDouble("age", 0.0) * 24),
                protocol = o.optString("protocol"),
                rejected = o.optBoolean("rejected"),
                rejections = rej?.let { r ->
                    (0 until r.length()).map { i -> r.optJSONObject(i)?.optString("reason") ?: r.optString(i) }.filter { it.isNotBlank() }
                } ?: emptyList(),
                score = o.optInt("customFormatScore"),
                fullSeason = o.optBoolean("fullSeason"),
                languages = o.optJSONArray("languages")?.let { l -> (0 until l.length()).mapNotNull { l.optJSONObject(it)?.optString("name") } }
                    ?.filter { it.isNotBlank() }?.joinToString(", ").orEmpty(),
            )
        }
    }

    /** A file already on disk for what's being searched (so a new download can replace it). */
    data class ExistingFile(val id: Int, val name: String, val quality: String, val size: Long, val path: String = "")

    /** The files already downloaded for [query] (as used by [releases]): a film, an episode or a season. */
    suspend fun existingFiles(query: String): List<ExistingFile> {
        val q = query.split('&').associate { it.substringBefore('=') to (it.substringAfter('=').toIntOrNull() ?: -1) }
        fun file(f: JSONObject) = ExistingFile(
            f.optInt("id"), f.optString("relativePath").substringAfterLast('/').ifBlank { f.optString("path").substringAfterLast('/') },
            f.optJSONObject("quality")?.optJSONObject("quality")?.optString("name").orEmpty(), f.optLong("size"), f.optString("path"),
        )
        return when {
            q.containsKey("movieId") -> {
                val a = JSONArray(call("GET", "/api/v3/moviefile?movieId=${q["movieId"]}"))
                (0 until a.length()).map { file(a.getJSONObject(it)) }
            }
            q.containsKey("episodeId") -> {
                val ep = JSONObject(call("GET", "/api/v3/episode/${q["episodeId"]}"))
                val id = ep.optInt("episodeFileId")
                if (!ep.optBoolean("hasFile") || id <= 0) emptyList() else listOf(file(JSONObject(call("GET", "/api/v3/episodefile/$id"))))
            }
            q.containsKey("seriesId") && q.containsKey("seasonNumber") -> {
                val a = JSONArray(call("GET", "/api/v3/episodefile?seriesId=${q["seriesId"]}"))
                (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optInt("seasonNumber") == q["seasonNumber"] }.map { file(it) }
            }
            else -> emptyList()
        }
    }

    /** A file or folder seen through Sonarr/Radarr's own file browser. [fileId] is set when it's a file they track (so they can delete it). */
    data class FsEntry(val name: String, val path: String, val dir: Boolean, val size: Long, val fileId: Int?)

    /** Every file Sonarr (this show) or Radarr (the whole library) tracks, by path, so browsed files can be matched up. */
    suspend fun trackedFiles(query: String): Map<String, Int> {
        val q = query.split('&').associate { it.substringBefore('=') to (it.substringAfter('=').toIntOrNull() ?: -1) }
        val out = mutableMapOf<String, Int>()
        if (q.containsKey("movieId")) {
            val a = JSONArray(call("GET", "/api/v3/movie", timeoutMs = 60_000))
            for (i in 0 until a.length()) a.getJSONObject(i).optJSONObject("movieFile")?.let { f -> out[f.optString("path")] = f.optInt("id") }
        } else {
            val series = q["seriesId"]?.takeIf { it > 0 }
                ?: q["episodeId"]?.let { JSONObject(call("GET", "/api/v3/episode/$it")).optInt("seriesId") }
                ?: return out
            val a = JSONArray(call("GET", "/api/v3/episodefile?seriesId=$series"))
            for (i in 0 until a.length()) a.getJSONObject(i).let { f -> out[f.optString("path")] = f.optInt("id") }
        }
        return out
    }

    /** What's in a folder, as Sonarr/Radarr see it (their paths, which may differ from Unraid's). Returns the parent folder too. */
    suspend fun browse(path: String, tracked: Map<String, Int>): Pair<String?, List<FsEntry>> {
        val enc = java.net.URLEncoder.encode(path, "UTF-8")
        val o = JSONObject(call("GET", "$api/filesystem?path=$enc&includeFiles=true&allowFoldersWithoutTrailingSlashes=true", timeoutMs = 30_000))
        val list = mutableListOf<FsEntry>()
        o.optJSONArray("directories")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { d -> list += FsEntry(d.optString("name"), d.optString("path").trimEnd('/', '\\'), true, 0, null) } }
        o.optJSONArray("files")?.let { a ->
            for (i in 0 until a.length()) a.getJSONObject(i).let { f -> val p = f.optString("path"); list += FsEntry(f.optString("name"), p, false, f.optLong("size"), tracked[p]) }
        }
        val parent = o.optString("parent").takeIf { it.isNotBlank() && it != "null" }?.trimEnd('/', '\\')?.ifBlank { "/" }
        return parent to list.sortedWith(compareBy({ !it.dir }, { it.name.lowercase() }))
    }

    /** Deletes tracked files by id (episode files for Sonarr, film files for Radarr). */
    suspend fun deleteFileIds(query: String, ids: Collection<Int>) {
        val movie = query.contains("movieId=")
        ids.forEach { id -> call("DELETE", if (movie) "/api/v3/moviefile/$id" else "/api/v3/episodefile/$id") }
    }

    /** Deletes files found by [existingFiles] (Sonarr/Radarr's recycling bin keeps them, if you've set one up). */
    suspend fun deleteExisting(query: String, files: List<ExistingFile>) {
        val movie = query.contains("movieId=")
        files.forEach { f -> call("DELETE", if (movie) "/api/v3/moviefile/${f.id}" else "/api/v3/episodefile/${f.id}") }
    }

    /** Sends one release to the download client. */
    suspend fun grab(r: Release) {
        call("POST", "$api/release", JSONObject().put("guid", r.guid).put("indexerId", r.indexerId).toString(), timeoutMs = 60_000)
    }

    suspend fun removeFromQueue(id: Int, blocklist: Boolean) {
        call("DELETE", "$api/queue/$id?removeFromClient=true&blocklist=$blocklist")
    }

    private fun parseList(json: String): List<Media> {
        val a = JSONArray(json)
        return (0 until a.length()).map { parse(a.getJSONObject(it)) }
    }

    /** Rebuilds a Media from its saved raw JSON (for the start-up cache). */
    fun fromRaw(o: JSONObject): Media = parse(o)

    private fun parse(o: JSONObject): Media {
        val stats = o.optJSONObject("statistics")
        val seasons = o.optJSONArray("seasons")?.let { arr ->
            (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                val st = it.optJSONObject("statistics")
                Season(it.optInt("seasonNumber"), it.optBoolean("monitored"), st?.optInt("episodeFileCount") ?: 0, st?.optInt("episodeCount") ?: 0)
            }.sortedBy { it.number }
        } ?: emptyList()
        return Media(
            serviceId = s.id,
            kind = kind,
            id = o.optInt("id"),
            title = o.optString("title"),
            year = o.optInt("year"),
            overview = o.optString("overview"),
            poster = image(o, "poster"),
            fanart = image(o, "fanart"),
            monitored = o.optBoolean("monitored"),
            status = o.optString("status"),
            subtitle = if (tv) o.optString("network") else o.optString("studio"),
            have = if (tv) stats?.optInt("episodeFileCount") ?: 0 else if (o.optBoolean("hasFile")) 1 else 0,
            total = if (tv) stats?.optInt("episodeCount") ?: 0 else 1,
            sizeOnDisk = (stats?.optLong("sizeOnDisk") ?: 0L).takeIf { it > 0 } ?: o.optLong("sizeOnDisk"),
            added = o.optString("added"),
            runtime = o.optInt("runtime"),
            certification = o.optString("certification"),
            seasons = seasons,
            raw = o,
        )
    }

    /** Prefers the public image link; falls back to the server's own copy. */
    private fun image(o: JSONObject, type: String): String? {
        val imgs = o.optJSONArray("images") ?: return null
        for (i in 0 until imgs.length()) {
            val im = imgs.getJSONObject(i)
            if (im.optString("coverType") != type) continue
            im.optString("remoteUrl").takeIf { it.startsWith("http") }?.let { return it }
            val url = im.optString("url")
            if (url.startsWith("http")) return url
            val base = Reach.routes.value[s.id]?.base ?: ServiceConfig.cleanUrl(s.localUrl)
            if (url.isNotBlank()) return base + url + (if ('?' in url) "&" else "?") + "apikey=" + s.apiKey
        }
        return null
    }

    companion object {
        fun sortTitle(t: String) = t.lowercase().removePrefix("the ").removePrefix("a ")

        fun parseInstant(s: String?): Instant? =
            if (s.isNullOrBlank()) null else try {
                Instant.parse(s)
            } catch (e: Exception) {
                try {
                    java.time.LocalDate.parse(s.take(10)).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()
                } catch (e2: Exception) {
                    null
                }
            }
    }
}
