package com.wellsey.rudder.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/**
 * A private log of requests that went wrong, so a problem with one service can be reported in
 * one tap. Keys, tokens and passwords are never written: addresses have them blanked out.
 */
object Problems {
    data class Entry(val at: Long, val service: String, val what: String, val detail: String)

    private const val MAX = 200
    private var file: File? = null
    private val entries = ArrayDeque<Entry>()

    fun init(ctx: Context) {
        file = File(ctx.filesDir, "problems.json")
        runCatching {
            val a = JSONArray(file!!.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                entries.addLast(Entry(o.optLong("at"), o.optString("s"), o.optString("w"), o.optString("d")))
            }
        }
    }

    private val secret = Regex("""(?i)((?:api_?key|apikey|token|x-plex-token|password|pass|key)=)[^&#\s]+""")

    /** An address with any key or token in it blanked out, and only the server's name kept. */
    fun clean(url: String): String = secret.replace(url, "$1•••")

    private fun serviceFor(url: String): String {
        val services = ServiceStore.services.value
        val hit = services.firstOrNull { s ->
            listOf(s.localUrl, s.remoteUrl).any { u -> u.isNotBlank() && url.startsWith(u.trimEnd('/')) }
        }
        return hit?.let { "${it.name} (${it.type.label})" } ?: "Unknown"
    }

    @Synchronized
    fun record(url: String, method: String, detail: String) {
        val path = runCatching { java.net.URI(url).let { u -> (u.rawPath ?: "") + (u.rawQuery?.let { "?$it" } ?: "") } }.getOrDefault(url)
        add(Entry(System.currentTimeMillis(), serviceFor(url), "$method ${clean(path)}", detail.take(300)))
    }

    @Synchronized
    fun recordAction(service: String, detail: String) = add(Entry(System.currentTimeMillis(), service, "Action", detail.take(300)))

    private fun add(e: Entry) {
        // The same failure over and over only needs saying once a minute.
        val last = entries.lastOrNull()
        if (last != null && last.service == e.service && last.what == e.what && last.detail == e.detail && e.at - last.at < 60_000) return
        entries.addLast(e)
        while (entries.size > MAX) entries.removeFirst()
        save()
    }

    private fun save() {
        val a = JSONArray()
        entries.forEach { a.put(JSONObject().put("at", it.at).put("s", it.service).put("w", it.what).put("d", it.detail)) }
        runCatching { file?.writeText(a.toString()) }
    }

    @Synchronized
    fun all(): List<Entry> = entries.toList().asReversed()

    @Synchronized
    fun clear() {
        entries.clear()
        save()
    }

    /** A plain-text report to paste into a chat: the app version, your services (no keys) and recent problems. */
    fun report(version: String): String = buildString {
        appendLine("Rudder $version problem report")
        appendLine("Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        appendLine()
        appendLine("Services:")
        ServiceStore.services.value.forEach { s ->
            appendLine("- ${s.name}: ${s.type.label}, home ${if (s.localUrl.isNotBlank()) "set" else "not set"}, away ${if (s.remoteUrl.isNotBlank()) "set" else "not set"}, key ${if (s.apiKey.isNotBlank()) "set" else "not set"}")
        }
        appendLine()
        val list = all()
        appendLine(if (list.isEmpty()) "No problems recorded." else "Recent problems (newest first):")
        list.take(80).forEach { e ->
            appendLine("${Instant.ofEpochMilli(e.at)} · ${e.service} · ${e.what} · ${e.detail}")
        }
    }
}
