package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class Torrent(
    val serviceId: String,
    val hash: String,
    val name: String,
    val state: String,
    val progress: Float,
    val dlSpeed: Long,
    val upSpeed: Long,
    val size: Long,
    val eta: Long,
    val ratio: Double,
    val category: String,
    val addedOn: Long,
    val seeds: Int,
    val peers: Int,
    /** Where the torrent's files are, as the torrent app sees it. */
    val savePath: String = "",
) {
    /** Groups qBittorrent's many states into a few plain ones. */
    val group: String
        get() = when (state) {
            "downloading", "forcedDL", "metaDL", "forcedMetaDL", "allocating" -> "Downloading"
            "stalledDL" -> "Stalled"
            "queuedDL", "queuedUP" -> "Queued"
            "uploading", "stalledUP", "forcedUP" -> "Seeding"
            "pausedDL", "stoppedDL" -> "Paused"
            "pausedUP", "stoppedUP" -> "Completed"
            "checkingDL", "checkingUP", "checkingResumeData", "moving" -> "Checking"
            "error", "missingFiles" -> "Error"
            else -> state.replaceFirstChar { it.uppercase() }
        }
    val paused: Boolean get() = state.startsWith("paused") || state.startsWith("stopped")
}

data class Transfer(val dlSpeed: Long, val upSpeed: Long, val altSpeed: Boolean)

/** Talks to qBittorrent's Web UI API (v2), logging in with a session cookie. */
/** One file inside a torrent. [path] uses "/" between folders. */
data class TFile(val index: Int, val path: String, val size: Long, val progress: Float, val wanted: Boolean) {
    val name: String get() = path.substringAfterLast('/')
    val folder: String get() = path.substringBeforeLast('/', "")
}

/** What Rudder needs from any torrent app (qBittorrent, Transmission, Deluge). Hashes may be ["all"]. */
interface TorrentClient {
    suspend fun torrents(): List<Torrent>
    suspend fun transfer(): Transfer
    suspend fun pauseMany(hashes: List<String>)
    suspend fun resumeMany(hashes: List<String>)
    suspend fun deleteMany(hashes: List<String>, deleteFiles: Boolean)
    suspend fun addUrls(urls: String)
    suspend fun toggleAltSpeed() {}
    /** The files inside a torrent, with which are being downloaded. */
    suspend fun files(hash: String): List<TFile> = throw HttpError(501, "This app can't list a torrent's files yet")
    /** Moves the torrent's files to [path] on the server (the torrent app makes any new folders). */
    suspend fun move(hash: String, path: String): Unit = throw HttpError(501, "This app can't move files")
    /** The folders inside [path] as the torrent app sees them, or null if it can't list folders. */
    suspend fun folders(path: String): List<String>? = null
    /** Download ([wanted] = true) or skip the files at [indexes]. */
    suspend fun setWanted(hash: String, indexes: List<Int>, wanted: Boolean): Unit = throw HttpError(501, "This app can't skip files yet")
    suspend fun pause(hash: String) = pauseMany(listOf(hash))
    suspend fun resume(hash: String) = resumeMany(listOf(hash))
    suspend fun delete(hash: String, deleteFiles: Boolean) = deleteMany(listOf(hash), deleteFiles)

    companion object {
        fun of(s: ServiceConfig): TorrentClient? = when (s.type) {
            ServiceType.QBITTORRENT -> QbitClient(s)
            ServiceType.TRANSMISSION -> TransmissionClient(s)
            ServiceType.DELUGE -> DelugeClient(s)
            else -> null
        }
    }
}

class QbitClient(private val s: ServiceConfig) : TorrentClient {
    override suspend fun move(hash: String, path: String) {
        send("POST", "/api/v2/torrents/setLocation", "hashes=$hash&location=${enc(path)}")
    }

    override suspend fun folders(path: String): List<String>? = try {
        val a = JSONArray(send("GET", "/api/v2/app/getDirectoryContent?dirPath=${enc(path.ifBlank { "/" })}&mode=dirs"))
        (0 until a.length()).map { a.getString(it) }.map { p -> if (p.startsWith("/")) p else path.trimEnd('/') + "/" + p }.sortedBy { it.lowercase() }
    } catch (e: HttpError) {
        if (e.code == 404 || e.code == 405) null else throw e // older qBittorrent can't list folders
    }

    override suspend fun files(hash: String): List<TFile> {
        val a = org.json.JSONArray(send("GET", "/api/v2/torrents/files?hash=$hash"))
        return (0 until a.length()).map { a.getJSONObject(it) }.mapIndexed { i, o ->
            TFile(if (o.has("index")) o.optInt("index") else i, o.optString("name"), o.optLong("size"), o.optDouble("progress").toFloat(), o.optInt("priority", 1) != 0)
        }
    }

    override suspend fun setWanted(hash: String, indexes: List<Int>, wanted: Boolean) {
        if (indexes.isEmpty()) return
        send("POST", "/api/v2/torrents/filePrio", "hashes=$hash&id=${indexes.joinToString("|")}&priority=${if (wanted) 1 else 0}")
    }

    companion object {
        private val cookies = ConcurrentHashMap<String, String>()

        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

        fun forget(id: String) {
            cookies.remove(id)
        }

        /** qBittorrent 5.2 renamed its cookie from SID to QBT_SID_<port>, so accept either. */
        private val cookieRx = Regex("^\\s*((?:QBT_)?SID[^=]*)=([^;]+)")

        /** Logs in and remembers the session. Returns the cookie, or null if no login is set up. */
        fun login(base: String, s: ServiceConfig, timeoutMs: Int = 10_000): String? {
            if (s.apiKey.isNotBlank() || (s.username.isBlank() && s.password.isBlank())) return null
            val r = Http.call(
                "POST", "$base/api/v2/auth/login",
                mapOf("Referer" to base, "Origin" to base),
                "username=${enc(s.username)}&password=${enc(s.password)}",
                "application/x-www-form-urlencoded", timeoutMs
            )
            if (r.code == 403) throw HttpError(403, "qBittorrent has blocked this phone after too many failed logins. Try again later.")
            if (r.code !in 200..299 || r.text.trim() != "Ok.") throw HttpError(401, "qBittorrent refused the username or password")
            val cookie = r.headers["set-cookie"]?.firstNotNullOfOrNull { c ->
                cookieRx.find(c)?.let { "${it.groupValues[1]}=${it.groupValues[2]}" }
            } ?: return null
            cookies[s.id] = cookie
            return cookie
        }
    }

    private suspend fun send(method: String, path: String, form: String? = null): String =
        sendRaw(method, path, form?.toByteArray(), "application/x-www-form-urlencoded")

    private suspend fun sendRaw(method: String, path: String, body: ByteArray?, contentType: String): String {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            fun attempt(): Http.Resp {
                val h = mutableMapOf("Referer" to base, "Origin" to base)
                h.putAll(s.authHeaders())
                cookies[s.id]?.let { h["Cookie"] = it }
                return Http.callBytes(method, base + path, h, body, contentType, timeoutMs = 30_000)
            }
            var r = try {
                attempt()
            } catch (e: IOException) {
                Reach.forget(s.id)
                throw e
            }
            if (r.code == 403 && s.apiKey.isBlank()) {
                login(base, s)
                r = attempt()
            }
            if (r.code !in 200..299) {
                throw HttpError(r.code, if (r.code == 403) "qBittorrent refused the login" else "qBittorrent replied ${r.code}")
            }
            r.text
        }
    }

    suspend fun version(): String = send("GET", "/api/v2/app/version").trim()

    override suspend fun torrents(): List<Torrent> {
        val a = JSONArray(send("GET", "/api/v2/torrents/info?sort=added_on&reverse=true"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
            Torrent(
                s.id, o.optString("hash"), o.optString("name"), o.optString("state"),
                o.optDouble("progress", 0.0).toFloat(), o.optLong("dlspeed"), o.optLong("upspeed"),
                o.optLong("size"), o.optLong("eta"), o.optDouble("ratio", 0.0), o.optString("category"),
                o.optLong("added_on"), o.optInt("num_seeds"), o.optInt("num_leechs"), o.optString("save_path")
            )
        }
    }

    override suspend fun transfer(): Transfer {
        val o = JSONObject(send("GET", "/api/v2/transfer/info"))
        val alt = runCatching { send("GET", "/api/v2/transfer/speedLimitsMode").trim() == "1" }.getOrDefault(false)
        return Transfer(o.optLong("dl_info_speed"), o.optLong("up_info_speed"), alt)
    }

    // qBittorrent 5 renamed pause/resume to stop/start; try the new names first.
    override suspend fun pause(hash: String) = either("/api/v2/torrents/stop", "/api/v2/torrents/pause", "hashes=$hash")
    override suspend fun resume(hash: String) = either("/api/v2/torrents/start", "/api/v2/torrents/resume", "hashes=$hash")

    private suspend fun either(newPath: String, oldPath: String, form: String) {
        try {
            send("POST", newPath, form)
        } catch (e: HttpError) {
            if (e.code == 404) send("POST", oldPath, form) else throw e
        }
    }

    /** Several at once; pass ["all"] for every torrent. */
    override suspend fun pauseMany(hashes: List<String>) = either("/api/v2/torrents/stop", "/api/v2/torrents/pause", "hashes=" + hashes.joinToString("|"))
    override suspend fun resumeMany(hashes: List<String>) = either("/api/v2/torrents/start", "/api/v2/torrents/resume", "hashes=" + hashes.joinToString("|"))
    override suspend fun deleteMany(hashes: List<String>, deleteFiles: Boolean) {
        if (hashes.isEmpty()) return
        send("POST", "/api/v2/torrents/delete", "hashes=" + hashes.joinToString("|") + "&deleteFiles=$deleteFiles")
    }

    override suspend fun delete(hash: String, deleteFiles: Boolean) {
        send("POST", "/api/v2/torrents/delete", "hashes=$hash&deleteFiles=$deleteFiles")
    }

    /** Adds magnet links or torrent URLs, one per line. */
    override suspend fun addUrls(urls: String) = add(listOf("urls" to urls.toByteArray()), null)

    /** Adds a .torrent file. */
    suspend fun addFile(name: String, bytes: ByteArray) = add(emptyList(), name to bytes)

    private suspend fun add(fields: List<Pair<String, ByteArray>>, file: Pair<String, ByteArray>?) {
        val boundary = "----Rudder" + System.nanoTime()
        val out = java.io.ByteArrayOutputStream()
        fun w(t: String) = out.write(t.toByteArray())
        fields.forEach { (k, v) ->
            w("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n"); out.write(v); w("\r\n")
        }
        file?.let { (name, bytes) ->
            val safe = name.replace("\"", "")
            w("--$boundary\r\nContent-Disposition: form-data; name=\"torrents\"; filename=\"$safe\"\r\nContent-Type: application/x-bittorrent\r\n\r\n")
            out.write(bytes); w("\r\n")
        }
        w("--$boundary--\r\n")
        val r = sendRaw("POST", "/api/v2/torrents/add", out.toByteArray(), "multipart/form-data; boundary=$boundary")
        // qBittorrent answers "Fails." (200) when it couldn't read the torrent.
        if (r.trim().startsWith("Fail", ignoreCase = true)) throw HttpError(415, "qBittorrent couldn't add that torrent")
    }

    override suspend fun toggleAltSpeed() {
        send("POST", "/api/v2/transfer/toggleSpeedLimitsMode")
    }
}
