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
/** What Rudder needs from any torrent app (qBittorrent, Transmission, Deluge). Hashes may be ["all"]. */
interface TorrentClient {
    suspend fun torrents(): List<Torrent>
    suspend fun transfer(): Transfer
    suspend fun pauseMany(hashes: List<String>)
    suspend fun resumeMany(hashes: List<String>)
    suspend fun deleteMany(hashes: List<String>, deleteFiles: Boolean)
    suspend fun addUrls(urls: String)
    suspend fun toggleAltSpeed() {}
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
                o.optLong("added_on"), o.optInt("num_seeds"), o.optInt("num_leechs")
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
