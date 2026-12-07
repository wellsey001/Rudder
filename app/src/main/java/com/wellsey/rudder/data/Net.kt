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
    fun request(
        method: String,
        url: String,
        apiKey: String,
        body: String? = null,
        timeoutMs: Int = 12_000,
    ): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("Accept", "application/json")
            if (apiKey.isNotBlank()) c.setRequestProperty("X-Api-Key", apiKey)
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val reason = when (code) {
                    401, 403 -> "The API key was refused"
                    404 -> "Not found. Is this the right address and service?"
                    else -> "The server replied $code"
                }
                throw HttpError(code, reason)
            }
            return text
        } finally {
            c.disconnect()
        }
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

    fun works(base: String, s: ServiceConfig, timeoutMs: Int = 6000): Boolean = try {
        Http.request("GET", base + s.type.pingPath, s.apiKey, timeoutMs = timeoutMs)
        true
    } catch (e: Exception) {
        false
    }
}
