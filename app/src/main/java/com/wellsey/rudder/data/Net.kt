package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

class HttpError(val code: Int, message: String) : IOException(message)

/** Plain HTTP calls with no extra libraries. Always call from a background thread. */
object Http {
    class Resp(val code: Int, val text: String, val headers: Map<String, List<String>>)

    /** Any request; doesn't throw for error status codes. */
    fun call(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String = "application/json",
        timeoutMs: Int = 12_000,
    ): Resp = callBytes(method, url, headers, body?.toByteArray(), contentType, timeoutMs)

    /** Like [call], with a raw body (e.g. a file upload). */
    fun callBytes(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String = "application/json",
        timeoutMs: Int = 12_000,
    ): Resp {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            return callInner(c, method, url, headers, body, contentType, timeoutMs).also { r ->
                // Anything that went wrong goes in the private problem log (keys blanked out).
                if (r.code >= 400 && r.code != 409) Problems.record(url, method, "HTTP ${r.code}: ${r.text.replace(Regex("\\s+"), " ").take(200)}")
            }
        } catch (e: IOException) {
            Problems.record(url, method, "${e.javaClass.simpleName}: ${e.message}")
            throw e
        } finally {
            c.disconnect()
        }
    }

    private fun callInner(
        c: HttpURLConnection, method: String, url: String, headers: Map<String, String>, body: ByteArray?, contentType: String, timeoutMs: Int,
    ): Resp {
        run {
            c.requestMethod = method
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("Accept", "application/json")
            // Extra headers set on the service (Cloudflare Access, Authelia…), whoever's calling.
            ServiceStore.headersFor(url).forEach { (k, v) -> if (k !in headers) c.setRequestProperty(k, v) }
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val h = c.headerFields.entries.filter { it.key != null }.associate { it.key.lowercase() to it.value }
            return Resp(code, text, h)
        }
    }

    /** A request with an API key; throws a friendly [HttpError] for error status codes. */
    fun request(
        method: String,
        url: String,
        apiKey: String,
        body: String? = null,
        timeoutMs: Int = 12_000,
        keyHeader: String = "X-Api-Key",
    ): String = send(method, url, if (apiKey.isNotBlank()) mapOf(keyHeader to apiKey) else emptyMap(), body, timeoutMs)

    /** Like [request], with whatever headers the service needs. */
    fun send(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String? = null,
        timeoutMs: Int = 12_000,
    ): String {
        val r = call(method, url, headers, body, timeoutMs = timeoutMs)
        if (r.code !in 200..299) {
            val reason = when (r.code) {
                401, 403 -> "The API key was refused"
                404 -> "Not found. Is this the right address and service?"
                else -> "The server replied ${r.code}"
            }
            throw HttpError(r.code, reason)
        }
        return r.text
    }

    fun friendly(e: Throwable): String = when (e) {
        is HttpError -> e.message ?: "The server replied with an error"
        is java.net.UnknownHostException -> "Couldn't find that address"
        is java.net.SocketTimeoutException -> "Timed out. Is the server on, and can this phone reach it?"
        is java.net.ConnectException -> "Couldn't connect. Check the address and port."
        is javax.net.ssl.SSLException -> "Secure connection failed (certificate problem)"
        else -> e.message ?: "Something went wrong"
    }
}

/**
 * Picks the home or away address for each service: the home address if it answers quickly,
 * otherwise the away address. The choice is remembered until you change network.
 */
object Reach {
    data class Route(val base: String, val home: Boolean, val at: Long)

    private val cache = ConcurrentHashMap<String, Route>()
    private val _routes = MutableStateFlow<Map<String, Route>>(emptyMap())
    /** Which address each service is using right now, for showing Home / Away. */
    val routes: StateFlow<Map<String, Route>> = _routes

    fun forget(id: String) {
        cache.remove(id)
        _routes.value = HashMap(cache)
    }

    fun forgetAll() {
        cache.clear()
        _routes.value = emptyMap()
    }

    suspend fun base(s: ServiceConfig): String {
        cache[s.id]?.let { if (System.currentTimeMillis() - it.at < 10 * 60_000) return it.base }
        val r = withContext(Dispatchers.IO) { pick(s) }
        cache[s.id] = r
        _routes.value = HashMap(cache)
        return r.base
    }

    private fun pick(s: ServiceConfig): Route {
        val home = ServiceConfig.cleanUrl(s.localUrl)
        val away = ServiceConfig.cleanUrl(s.remoteUrl)
        val now = System.currentTimeMillis()
        if (home.isNotEmpty() && works(home, s, 1800)) return Route(home, true, now)
        if (away.isNotEmpty()) return Route(away, false, now)
        return Route(home, true, now)
    }

    fun works(base: String, s: ServiceConfig, timeoutMs: Int = 6000): Boolean = check(base, s, timeoutMs) == null

    /** Tries one address. Returns null if it works, or a friendly reason if not. */
    fun check(base: String, s: ServiceConfig, timeoutMs: Int = 6000): String? = try {
        if (s.type == ServiceType.QBITTORRENT) {
            val cookie = if (s.apiKey.isNotBlank()) null else QbitClient.login(base, s, timeoutMs)
            val h = mutableMapOf("Referer" to base)
            h.putAll(s.authHeaders())
            if (cookie != null) h["Cookie"] = cookie
            val r = Http.call("GET", base + s.type.pingPath, h, timeoutMs = timeoutMs)
            if (r.code !in 200..299) throw HttpError(r.code, if (r.code == 403) "qBittorrent needs a username and password" else "qBittorrent replied ${r.code}")
        } else if (s.type == ServiceType.UNRAID) {
            UnraidClient.query(base, s, "query { online }", timeoutMs = timeoutMs)
        } else if (s.type == ServiceType.TRANSMISSION) {
            // Transmission answers 409 with a session id when the login is right.
            val r = Http.call("GET", base + s.type.pingPath, s.authHeaders(), timeoutMs = timeoutMs)
            if (r.code != 409 && r.code !in 200..299) throw HttpError(r.code, if (r.code == 401) "Transmission refused the username or password" else "Transmission replied ${r.code}")
        } else if (s.type == ServiceType.DELUGE) {
            DelugeClient.login(base, s, timeoutMs)
        } else {
            Http.send("GET", s.withKey(base + s.type.pingPath), s.authHeaders(), timeoutMs = timeoutMs)
        }
        null
    } catch (e: Exception) {
        Http.friendly(e)
    }
}
