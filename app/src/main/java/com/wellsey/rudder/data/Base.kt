package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Shared plumbing for the simpler services: picks home/away, adds the key, friendly errors. */
abstract class BaseClient(protected val s: ServiceConfig) {
    protected suspend fun base(): String = Reach.base(s)

    protected suspend fun call(
        method: String, path: String, body: String? = null, timeoutMs: Int = 15_000,
        extra: Map<String, String> = emptyMap(),
    ): String {
        val b = base()
        return withContext(Dispatchers.IO) {
            try {
                Http.send(method, s.withKey(b + path), s.authHeaders() + extra, body, timeoutMs)
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id)
                throw e
            }
        }
    }

    protected suspend fun get(path: String, timeoutMs: Int = 15_000) = call("GET", path, timeoutMs = timeoutMs)

    suspend fun ping() {
        get(s.type.pingPath)
    }
}

internal fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun JSONObject.s(key: String): String = optString(key).takeIf { it != "null" }.orEmpty()

internal fun enc(v: String): String = java.net.URLEncoder.encode(v, "UTF-8")

// ---------------- Transmission ----------------

class TransmissionClient(s: ServiceConfig) : BaseClient(s), TorrentClient {
    companion object {
        private val sessions = java.util.concurrent.ConcurrentHashMap<String, String>()
    }

    private suspend fun rpc(method: String, args: JSONObject = JSONObject()): JSONObject {
        val b = base()
        val body = JSONObject().put("method", method).put("arguments", args).toString()
        return withContext(Dispatchers.IO) {
            fun go(): Http.Resp {
                val h = s.authHeaders().toMutableMap()
                sessions[s.id]?.let { h["X-Transmission-Session-Id"] = it }
                return Http.call("POST", b + "/transmission/rpc", h, body, timeoutMs = 15_000)
            }
            var r = go()
            if (r.code == 409) {
                r.headers["x-transmission-session-id"]?.firstOrNull()?.let { sessions[s.id] = it }
                r = go()
            }
            if (r.code == 401) throw HttpError(401, "Transmission refused the username or password")
            if (r.code !in 200..299) throw HttpError(r.code, "Transmission replied ${r.code}")
            val o = JSONObject(r.text)
            if (o.optString("result") != "success") throw HttpError(500, o.optString("result"))
            o.optJSONObject("arguments") ?: JSONObject()
        }
    }

    private fun ids(hashes: List<String>, args: JSONObject = JSONObject()): JSONObject =
        if (hashes == listOf("all")) args else args.put("ids", JSONArray(hashes))

    override suspend fun torrents(): List<Torrent> {
        val fields = JSONArray(listOf("hashString", "name", "status", "percentDone", "rateDownload", "rateUpload", "totalSize", "eta", "uploadRatio", "labels", "addedDate", "peersSendingToUs", "peersGettingFromUs", "error", "downloadDir"))
        return rpc("torrent-get", JSONObject().put("fields", fields)).optJSONArray("torrents").objs().map { o ->
            val done = o.optDouble("percentDone") >= 1.0
            val state = when {
                o.optInt("error") != 0 -> "error"
                else -> when (o.optInt("status")) {
                    0 -> if (done) "stoppedUP" else "stoppedDL"
                    1, 2 -> "checkingDL"
                    3 -> "queuedDL"
                    4 -> if (o.optLong("rateDownload") == 0L && o.optInt("peersSendingToUs") == 0) "stalledDL" else "downloading"
                    5 -> "queuedUP"
                    else -> "uploading"
                }
            }
            Torrent(
                s.id, o.s("hashString"), o.s("name"), state, o.optDouble("percentDone").toFloat(),
                o.optLong("rateDownload"), o.optLong("rateUpload"), o.optLong("totalSize"), o.optLong("eta").coerceAtLeast(0),
                o.optDouble("uploadRatio").coerceAtLeast(0.0), o.optJSONArray("labels")?.optString(0).orEmpty(),
                o.optLong("addedDate"), o.optInt("peersSendingToUs"), o.optInt("peersGettingFromUs"), o.s("downloadDir"),
            )
        }
    }

    override suspend fun transfer(): Transfer {
        val st = rpc("session-stats")
        val alt = runCatching { rpc("session-get", JSONObject().put("fields", JSONArray(listOf("alt-speed-enabled")))).optBoolean("alt-speed-enabled") }.getOrDefault(false)
        return Transfer(st.optLong("downloadSpeed"), st.optLong("uploadSpeed"), alt)
    }

    override suspend fun pauseMany(hashes: List<String>) {
        rpc("torrent-stop", ids(hashes))
    }

    override suspend fun resumeMany(hashes: List<String>) {
        rpc("torrent-start", ids(hashes))
    }

    override suspend fun deleteMany(hashes: List<String>, deleteFiles: Boolean) {
        if (hashes.isEmpty()) return
        rpc("torrent-remove", ids(hashes, JSONObject().put("delete-local-data", deleteFiles)))
    }

    override suspend fun addUrls(urls: String) {
        urls.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { rpc("torrent-add", JSONObject().put("filename", it)) }
    }

    override suspend fun move(hash: String, path: String) {
        rpc("torrent-set-location", JSONObject().put("ids", JSONArray().put(hash)).put("location", path).put("move", true))
    }

    override suspend fun files(hash: String): List<TFile> {
        val t = rpc("torrent-get", JSONObject().put("ids", JSONArray().put(hash)).put("fields", JSONArray(listOf("files", "fileStats"))))
            .optJSONArray("torrents")?.optJSONObject(0) ?: return emptyList()
        val files = t.optJSONArray("files").objs()
        val stats = t.optJSONArray("fileStats").objs()
        return files.mapIndexed { i, f ->
            val len = f.optLong("length")
            TFile(i, f.s("name"), len, if (len > 0) f.optLong("bytesCompleted").toFloat() / len else 0f, stats.getOrNull(i)?.optBoolean("wanted", true) ?: true)
        }
    }

    override suspend fun setWanted(hash: String, indexes: List<Int>, wanted: Boolean) {
        if (indexes.isEmpty()) return
        rpc("torrent-set", JSONObject().put("ids", JSONArray().put(hash)).put(if (wanted) "files-wanted" else "files-unwanted", JSONArray(indexes)))
    }

    override suspend fun toggleAltSpeed() {
        val on = rpc("session-get", JSONObject().put("fields", JSONArray(listOf("alt-speed-enabled")))).optBoolean("alt-speed-enabled")
        rpc("session-set", JSONObject().put("alt-speed-enabled", !on))
    }
}

// ---------------- Deluge ----------------

class DelugeClient(s: ServiceConfig) : BaseClient(s), TorrentClient {
    companion object {
        private val cookies = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val counter = java.util.concurrent.atomic.AtomicInteger(1)

        /** Logs in to Deluge's Web UI and makes sure it's connected to its daemon. Returns the session cookie. */
        fun login(base: String, s: ServiceConfig, timeoutMs: Int = 12_000): String {
            val body = JSONObject().put("method", "auth.login").put("params", JSONArray(listOf(s.password))).put("id", counter.getAndIncrement()).toString()
            val r = Http.call("POST", "$base/json", emptyMap(), body, timeoutMs = timeoutMs)
            if (r.code !in 200..299) throw HttpError(r.code, "Deluge replied ${r.code}")
            if (!JSONObject(r.text).optBoolean("result")) throw HttpError(401, "Deluge refused the password")
            val cookie = r.headers["set-cookie"]?.firstOrNull()?.substringBefore(";") ?: throw HttpError(401, "Deluge didn't start a session")
            cookies[s.id] = cookie
            // The Web UI may need telling which daemon to use.
            fun rpc(m: String, p: JSONArray): JSONObject {
                val b = JSONObject().put("method", m).put("params", p).put("id", counter.getAndIncrement()).toString()
                return JSONObject(Http.call("POST", "$base/json", mapOf("Cookie" to cookie), b, timeoutMs = timeoutMs).text)
            }
            if (!rpc("web.connected", JSONArray()).optBoolean("result")) {
                val host = rpc("web.get_hosts", JSONArray()).optJSONArray("result")?.optJSONArray(0)?.optString(0)
                if (host != null) rpc("web.connect", JSONArray(listOf(host)))
            }
            return cookie
        }
    }

    private suspend fun rpc(method: String, vararg params: Any?): Any? {
        val b = base()
        return withContext(Dispatchers.IO) {
            fun go(cookie: String): JSONObject {
                val body = JSONObject().put("method", method).put("params", JSONArray(params.toList())).put("id", counter.getAndIncrement()).toString()
                val r = Http.call("POST", "$b/json", mapOf("Cookie" to cookie), body, timeoutMs = 15_000)
                if (r.code !in 200..299) throw HttpError(r.code, "Deluge replied ${r.code}")
                return JSONObject(r.text)
            }
            var o = go(cookies[s.id] ?: login(b, s))
            if (o.optJSONObject("error")?.optInt("code") == 1) o = go(login(b, s)) // not logged in
            o.optJSONObject("error")?.let { throw HttpError(500, it.optString("message", "Deluge error")) }
            o.opt("result")
        }
    }

    private var lastIds: List<String> = emptyList()

    override suspend fun move(hash: String, path: String) {
        rpc("core.move_storage", JSONArray(listOf(hash)), path)
    }

    override suspend fun files(hash: String): List<TFile> {
        val o = rpc("core.get_torrent_status", hash, JSONArray(listOf("files", "file_priorities", "file_progress"))) as? JSONObject ?: return emptyList()
        val pr = o.optJSONArray("file_priorities")
        val prog = o.optJSONArray("file_progress")
        return o.optJSONArray("files").objs().map { f ->
            val i = f.optInt("index")
            TFile(i, f.s("path"), f.optLong("size"), prog?.optDouble(i)?.toFloat() ?: 0f, (pr?.optInt(i, 1) ?: 1) != 0)
        }
    }

    override suspend fun setWanted(hash: String, indexes: List<Int>, wanted: Boolean) {
        if (indexes.isEmpty()) return
        val o = rpc("core.get_torrent_status", hash, JSONArray(listOf("file_priorities"))) as? JSONObject ?: return
        val pr = o.optJSONArray("file_priorities") ?: return
        val now = (0 until pr.length()).map { pr.optInt(it, 1) }.toMutableList()
        indexes.forEach { if (it in now.indices) now[it] = if (wanted) 4 else 0 }
        rpc("core.set_torrent_options", JSONArray(listOf(hash)), JSONObject().put("file_priorities", JSONArray(now)))
    }

    override suspend fun torrents(): List<Torrent> {
        val fields = JSONArray(listOf("name", "state", "progress", "download_payload_rate", "upload_payload_rate", "total_wanted", "eta", "ratio", "label", "time_added", "num_seeds", "num_peers", "save_path"))
        val res = rpc("web.update_ui", fields, JSONObject()) as? JSONObject ?: return emptyList()
        val t = res.optJSONObject("torrents") ?: return emptyList()
        val list = t.keys().asSequence().map { id ->
            val o = t.getJSONObject(id)
            val p = (o.optDouble("progress") / 100.0).toFloat()
            val state = when (o.s("state")) {
                "Downloading" -> if (o.optLong("download_payload_rate") == 0L) "stalledDL" else "downloading"
                "Seeding" -> "uploading"
                "Paused" -> if (p >= 1f) "stoppedUP" else "stoppedDL"
                "Checking", "Moving", "Allocating" -> "checkingDL"
                "Queued" -> if (p >= 1f) "queuedUP" else "queuedDL"
                "Error" -> "error"
                else -> o.s("state").lowercase()
            }
            Torrent(
                s.id, id, o.s("name"), state, p, o.optLong("download_payload_rate"), o.optLong("upload_payload_rate"),
                o.optLong("total_wanted"), o.optLong("eta").coerceAtLeast(0), o.optDouble("ratio").coerceAtLeast(0.0),
                o.s("label"), o.optLong("time_added"), o.optInt("num_seeds"), o.optInt("num_peers"), o.s("save_path"),
            )
        }.sortedByDescending { it.addedOn }.toList()
        lastIds = list.map { it.hash }
        return list
    }

    override suspend fun transfer(): Transfer {
        val res = rpc("web.update_ui", JSONArray(listOf("name")), JSONObject()) as? JSONObject
        val st = res?.optJSONObject("stats")
        return Transfer(st?.optLong("download_rate") ?: 0, st?.optLong("upload_rate") ?: 0, false)
    }

    private suspend fun resolve(hashes: List<String>): List<String> =
        if (hashes == listOf("all")) (lastIds.ifEmpty { torrents().map { it.hash } }) else hashes

    override suspend fun pauseMany(hashes: List<String>) {
        val ids = resolve(hashes)
        runCatching { rpc("core.pause_torrents", JSONArray(ids)) }.getOrElse { ids.forEach { rpc("core.pause_torrent", JSONArray(listOf(it))) } }
    }

    override suspend fun resumeMany(hashes: List<String>) {
        val ids = resolve(hashes)
        runCatching { rpc("core.resume_torrents", JSONArray(ids)) }.getOrElse { ids.forEach { rpc("core.resume_torrent", JSONArray(listOf(it))) } }
    }

    override suspend fun deleteMany(hashes: List<String>, deleteFiles: Boolean) {
        val ids = resolve(hashes)
        if (ids.isEmpty()) return
        runCatching { rpc("core.remove_torrents", JSONArray(ids), deleteFiles) }.getOrElse { ids.forEach { rpc("core.remove_torrent", it, deleteFiles) } }
    }

    override suspend fun addUrls(urls: String) {
        urls.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { u ->
            if (u.startsWith("magnet:")) rpc("core.add_torrent_magnet", u, JSONObject()) else rpc("core.add_torrent_url", u, JSONObject())
        }
    }
}

// ---------------- Usenet ----------------

data class UsenetItem(
    val serviceId: String, val id: String, val name: String, val status: String,
    val size: Long, val left: Long, val etaSec: Long, val category: String,
) {
    val progress: Float get() = if (size > 0) ((size - left).toFloat() / size).coerceIn(0f, 1f) else 0f
    val paused: Boolean get() = status.contains("pause", true)
}

data class UsenetDone(val name: String, val ok: Boolean, val size: Long, val at: Long, val message: String, val category: String)

data class UsenetState(
    val serviceId: String, val speed: Long, val paused: Boolean, val limit: String,
    val queue: List<UsenetItem>, val history: List<UsenetDone>,
)

/** SABnzbd or NZBGet. */
interface UsenetClient {
    suspend fun state(): UsenetState
    suspend fun pauseAll()
    suspend fun resumeAll()
    suspend fun pause(id: String)
    suspend fun resume(id: String)
    suspend fun delete(ids: List<String>, files: Boolean)
    suspend fun clearHistory()
    /** Speed limit choices, first is "No limit". */
    val limits: List<String>
    suspend fun setLimit(index: Int)
    suspend fun addUrl(url: String)

    companion object {
        fun of(s: ServiceConfig): UsenetClient? = when (s.type) {
            ServiceType.SABNZBD -> SabClient(s)
            ServiceType.NZBGET -> NzbgetClient(s)
            else -> null
        }
    }
}

class SabClient(s: ServiceConfig) : BaseClient(s), UsenetClient {
    private suspend fun api(q: String): JSONObject = JSONObject(get("/api?output=json&$q"))

    override suspend fun state(): UsenetState {
        val q = api("mode=queue&limit=100").optJSONObject("queue") ?: JSONObject()
        val items = q.optJSONArray("slots").objs().map { o ->
            val mb = o.optString("mb").toDoubleOrNull() ?: 0.0
            val left = o.optString("mbleft").toDoubleOrNull() ?: 0.0
            UsenetItem(s.id, o.s("nzo_id"), o.s("filename"), o.s("status"), (mb * 1048576).toLong(), (left * 1048576).toLong(), hms(o.s("timeleft")), o.s("cat").takeIf { it != "*" }.orEmpty())
        }
        val h = runCatching { api("mode=history&limit=25").optJSONObject("history")?.optJSONArray("slots").objs() }.getOrDefault(emptyList()).map { o ->
            UsenetDone(o.s("name"), o.s("status") == "Completed", o.optLong("bytes"), o.optLong("completed"), o.s("fail_message"), o.s("category"))
        }
        val kb = q.optString("kbpersec").toDoubleOrNull() ?: 0.0
        val lim = q.optString("speedlimit").toIntOrNull() ?: 100
        return UsenetState(s.id, (kb * 1024).toLong(), q.optBoolean("paused"), if (lim in 1..99) "$lim%" else "", items, h)
    }

    private fun hms(t: String): Long {
        val p = t.split(":").mapNotNull { it.toLongOrNull() }
        return p.fold(0L) { acc, v -> acc * 60 + v }
    }

    override suspend fun pauseAll() { api("mode=pause") }
    override suspend fun resumeAll() { api("mode=resume") }
    override suspend fun pause(id: String) { api("mode=queue&name=pause&value=${enc(id)}") }
    override suspend fun resume(id: String) { api("mode=queue&name=resume&value=${enc(id)}") }
    override suspend fun delete(ids: List<String>, files: Boolean) {
        api("mode=queue&name=delete&value=${enc(ids.joinToString(","))}&del_files=${if (files) 1 else 0}")
    }
    override suspend fun clearHistory() { api("mode=history&name=delete&value=all") }
    override val limits = listOf("No limit", "75%", "50%", "25%")
    override suspend fun setLimit(index: Int) {
        val v = listOf(100, 75, 50, 25)[index]
        api("mode=config&name=speedlimit&value=$v")
    }
    override suspend fun addUrl(url: String) { api("mode=addurl&name=${enc(url)}") }
}

class NzbgetClient(s: ServiceConfig) : BaseClient(s), UsenetClient {
    private suspend fun rpc(method: String, vararg params: Any?): Any? {
        val body = JSONObject().put("method", method).put("params", JSONArray(params.toList())).put("id", 1).toString()
        val o = JSONObject(call("POST", "/jsonrpc", body))
        o.optJSONObject("error")?.let { throw HttpError(500, it.optString("message", "NZBGet error")) }
        return o.opt("result")
    }

    override suspend fun state(): UsenetState {
        val st = rpc("status") as? JSONObject ?: JSONObject()
        val rate = st.optLong("DownloadRate")
        val groups = (rpc("listgroups", 0) as? JSONArray).objs().map { o ->
            val size = o.optLong("FileSizeMB") * 1048576
            val left = o.optLong("RemainingSizeMB") * 1048576
            UsenetItem(s.id, o.optInt("NZBID").toString(), o.s("NZBName"), o.s("Status").lowercase().replaceFirstChar { it.uppercase() }, size, left, if (rate > 0) left / rate else 0, o.s("Category"))
        }
        val hist = runCatching { (rpc("history", false) as? JSONArray).objs() }.getOrDefault(emptyList()).take(25).map { o ->
            val status = o.s("Status")
            UsenetDone(o.s("Name"), status.startsWith("SUCCESS"), o.optLong("FileSizeMB") * 1048576, o.optLong("HistoryTime"), if (status.startsWith("SUCCESS")) "" else status, o.s("Category"))
        }
        val limit = st.optLong("DownloadLimit")
        return UsenetState(s.id, rate, st.optBoolean("DownloadPaused"), if (limit > 0) "${limit / 1048576} MB/s" else "", groups, hist)
    }

    override suspend fun pauseAll() { rpc("pausedownload") }
    override suspend fun resumeAll() { rpc("resumedownload") }
    override suspend fun pause(id: String) { rpc("editqueue", "GroupPause", "", JSONArray(listOf(id.toInt()))) }
    override suspend fun resume(id: String) { rpc("editqueue", "GroupResume", "", JSONArray(listOf(id.toInt()))) }
    override suspend fun delete(ids: List<String>, files: Boolean) {
        rpc("editqueue", if (files) "GroupFinalDelete" else "GroupDelete", "", JSONArray(ids.mapNotNull { it.toIntOrNull() }))
    }
    override suspend fun clearHistory() {
        val ids = (rpc("history", false) as? JSONArray).objs().map { it.optInt("NZBID") }
        if (ids.isNotEmpty()) rpc("editqueue", "HistoryDelete", "", JSONArray(ids))
    }
    override val limits = listOf("No limit", "50 MB/s", "20 MB/s", "5 MB/s")
    override suspend fun setLimit(index: Int) {
        rpc("rate", listOf(0, 50 * 1024, 20 * 1024, 5 * 1024)[index])
    }
    override suspend fun addUrl(url: String) {
        rpc("append", "", url, "", 0, false, false, "", 0, "SCORE", JSONArray())
    }
}
