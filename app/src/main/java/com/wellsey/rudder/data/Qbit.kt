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
class QbitClient(private val s: ServiceConfig) {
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

    private suspend fun send(method: String, path: String, form: String? = null): String {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            fun attempt(): Http.Resp {
                val h = mutableMapOf("Referer" to base, "Origin" to base)
                h.putAll(s.authHeaders())
                cookies[s.id]?.let { h["Cookie"] = it }
                return Http.call(method, base + path, h, form, "application/x-www-form-urlencoded")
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

    suspend fun torrents(): List<Torrent> {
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

    suspend fun transfer(): Transfer {
        val o = JSONObject(send("GET", "/api/v2/transfer/info"))
        val alt = runCatching { send("GET", "/api/v2/transfer/speedLimitsMode").trim() == "1" }.getOrDefault(false)
        return Transfer(o.optLong("dl_info_speed"), o.optLong("up_info_speed"), alt)
    }

    // qBittorrent 5 renamed pause/resume to stop/start; try the new names first.
    suspend fun pause(hash: String) = either("/api/v2/torrents/stop", "/api/v2/torrents/pause", "hashes=$hash")
    suspend fun resume(hash: String) = either("/api/v2/torrents/start", "/api/v2/torrents/resume", "hashes=$hash")

    private suspend fun either(newPath: String, oldPath: String, form: String) {
        try {
            send("POST", newPath, form)
        } catch (e: HttpError) {
            if (e.code == 404) send("POST", oldPath, form) else throw e
        }
    }

    suspend fun delete(hash: String, deleteFiles: Boolean) {
        send("POST", "/api/v2/torrents/delete", "hashes=$hash&deleteFiles=$deleteFiles")
    }

    suspend fun toggleAltSpeed() {
        send("POST", "/api/v2/transfer/toggleSpeedLimitsMode")
    }
}
