package com.wellsey.rudder.data

import android.content.Context
import com.wellsey.rudder.ui.ServiceStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/**
 * The last data Rudder loaded, saved to the phone so the app opens showing it straight away
 * and then updates in the background.
 */
object DiskCache {
    private var dir: File? = null

    fun init(ctx: Context) {
        dir = File(ctx.cacheDir, "last").apply { mkdirs() }
    }

    private fun file(name: String) = dir?.let { File(it, "$name.json") }

    private fun write(name: String, text: String) {
        runCatching {
            val f = file(name) ?: return
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(text)
            tmp.renameTo(f)
        }
    }

    private fun read(name: String): String? = runCatching { file(name)?.takeIf { it.exists() }?.readText() }.getOrNull()

    // ---- library ----
    fun saveLibrary(list: List<Media>) = write("library", JSONArray().apply { list.forEach { m -> put(JSONObject().put("s", m.serviceId).put("raw", m.raw)) } }.toString())

    fun loadLibrary(): List<Media> {
        val a = JSONArray(read("library") ?: return emptyList())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val s = ServiceStore.get(o.optString("s")) ?: return@mapNotNull null
            runCatching { ArrClient(s).fromRaw(o.getJSONObject("raw")) }.getOrNull()
        }
    }

    // ---- calendar ----
    fun saveCalendar(list: List<CalItem>) = write("calendar", JSONArray().apply {
        list.forEach { c ->
            put(JSONObject().put("s", c.serviceId).put("k", c.kind.name).put("m", c.mediaId).put("t", c.title).put("d", c.detail)
                .put("at", c.date.toEpochMilli()).put("p", c.poster ?: "").put("f", c.hasFile).put("b", c.banner ?: ""))
        }
    }.toString())

    fun loadCalendar(): List<CalItem> {
        val a = JSONArray(read("calendar") ?: return emptyList())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            if (ServiceStore.get(o.optString("s")) == null) return@mapNotNull null
            CalItem(o.optString("s"), Kind.valueOf(o.optString("k")), o.optInt("m"), o.optString("t"), o.optString("d"),
                Instant.ofEpochMilli(o.optLong("at")), o.optString("p").ifBlank { null }, o.optBoolean("f"), o.optString("b").ifBlank { null })
        }
    }

    // ---- queue ----
    fun saveQueue(list: List<QueueItem>) = write("queue", JSONArray().apply {
        list.forEach { q ->
            put(JSONObject().put("s", q.serviceId).put("k", q.kind.name).put("i", q.id).put("t", q.title).put("d", q.detail)
                .put("pr", q.progress.toDouble()).put("sz", q.size).put("sl", q.sizeLeft).put("tl", q.timeLeft).put("st", q.status)
                .put("pb", q.problem ?: "").put("c", q.client).put("m", q.mediaId).put("dl", q.downloadId)
                .put("op", q.outputPath).put("ms", JSONArray(q.messages)))
        }
    }.toString())

    fun loadQueue(): List<QueueItem> {
        val a = JSONArray(read("queue") ?: return emptyList())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            if (ServiceStore.get(o.optString("s")) == null) return@mapNotNull null
            QueueItem(o.optString("s"), Kind.valueOf(o.optString("k")), o.optInt("i"), o.optString("t"), o.optString("d"),
                o.optDouble("pr").toFloat(), o.optLong("sz"), o.optLong("sl"), o.optString("tl"), o.optString("st"),
                o.optString("pb").ifBlank { null }, o.optString("c"), o.optInt("m"), o.optString("dl"),
                o.optString("op"), o.optJSONArray("ms")?.let { m -> (0 until m.length()).map { m.optString(it) } }.orEmpty())
        }
    }

    // ---- status and Home card numbers ----
    fun saveStatus(map: Map<String, ServiceStatus>) = write("status", JSONObject().apply {
        map.forEach { (id, st) -> put(id, JSONObject().put("on", st.online).put("v", st.version).put("e", st.error ?: "")) }
    }.toString())

    fun loadStatus(): Map<String, ServiceStatus> {
        val o = JSONObject(read("status") ?: return emptyMap())
        return o.keys().asSequence().filter { ServiceStore.get(it) != null }.associateWith { id ->
            val st = o.getJSONObject(id)
            ServiceStatus(st.optBoolean("on"), st.optString("v"), st.optString("e").ifBlank { null })
        }
    }

    fun saveSummaries(map: Map<String, Summary>) = write("summaries", JSONObject().apply {
        map.forEach { (id, s) -> put(id, JSONObject().put("b", s.big).put("l", s.label).put("t", s.line).put("w", s.warn)) }
    }.toString())

    fun loadSummaries(): Map<String, Summary> {
        val o = JSONObject(read("summaries") ?: return emptyMap())
        return o.keys().asSequence().filter { ServiceStore.get(it) != null }.associateWith { id ->
            val s = o.getJSONObject(id)
            Summary(s.optString("b"), s.optString("l"), s.optString("t"), s.optBoolean("w"))
        }
    }

    // ---- music ----
    fun saveArtists(list: List<Artist>) = write("artists", JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().put("s", a.serviceId).put("i", a.id).put("n", a.name).put("o", a.overview).put("img", a.image ?: "").put("m", a.monitored)
                .put("al", a.albums).put("tr", a.tracks).put("h", a.haveTracks).put("sz", a.size).put("g", a.genres).put("st", a.status))
        }
    }.toString())

    fun loadArtists(): List<Artist> {
        val a = JSONArray(read("artists") ?: return emptyList())
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            if (ServiceStore.get(o.optString("s")) == null) return@mapNotNull null
            Artist(o.optString("s"), o.optInt("i"), o.optString("n"), o.optString("o"), o.optString("img").ifBlank { null }, o.optBoolean("m"),
                o.optInt("al"), o.optInt("tr"), o.optInt("h"), o.optLong("sz"), o.optString("g"), o.optString("st"))
        }
    }

    fun clear() {
        dir?.listFiles()?.forEach { it.delete() }
    }
}
