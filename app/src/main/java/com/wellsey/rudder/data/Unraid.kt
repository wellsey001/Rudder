package com.wellsey.rudder.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class UDisk(
    val id: String,
    val name: String,
    /** Parity, Data or Cache. */
    val kind: String,
    val sizeKb: Long,
    val usedKb: Long,
    val freeKb: Long,
    val temp: Int?,
    val status: String,
    val spinning: Boolean?,
    val errors: Long,
) {
    val healthy: Boolean get() = status == "DISK_OK" || status.isBlank()
    val usage: Float get() = if (sizeKb > 0 && usedKb > 0) (usedKb.toFloat() / (usedKb + freeKb).coerceAtLeast(1)) else 0f
}

data class Container(
    val id: String,
    val name: String,
    val image: String,
    val state: String,
    val status: String,
    val autoStart: Boolean,
    val icon: String? = null,
    val webUi: String? = null,
    val updateAvailable: Boolean = false,
) {
    val running: Boolean get() = state == "RUNNING"
}

data class Parity(val running: Boolean, val progress: Int, val status: String, val errors: Int)

data class UnraidOverview(
    val serviceId: String,
    val name: String,
    val version: String,
    val bootedAt: Instant?,
    val cpu: String,
    val arrayState: String,
    val capTotalKb: Long,
    val capUsedKb: Long,
    val disks: List<UDisk>,
    val containers: List<Container>,
    val cpuPercent: Float? = null,
    val memPercent: Float? = null,
    val memTotal: Long? = null,
    val memUsed: Long? = null,
    val parity: Parity? = null,
) {
    val started: Boolean get() = arrayState == "STARTED"
}

/** Talks to Unraid's official GraphQL API (Unraid 7 and later, or the Unraid Connect plugin). */
class UnraidClient(private val s: ServiceConfig) {
    companion object {
        /** Runs a GraphQL query and returns its "data". Throws with Unraid's message if it fails. */
        fun query(base: String, s: ServiceConfig, q: String, vars: JSONObject? = null, timeoutMs: Int = 15_000): JSONObject {
            val body = JSONObject().put("query", q).apply { if (vars != null) put("variables", vars) }
            val text = Http.request("POST", "$base/graphql", s.apiKey, body.toString(), timeoutMs, keyHeader = "x-api-key")
            val o = JSONObject(text)
            val errs = o.optJSONArray("errors")
            val data = o.optJSONObject("data")
            if (data == null) {
                val msg = errs?.optJSONObject(0)?.optString("message") ?: "Unraid sent an empty reply"
                throw HttpError(500, if (msg.contains("permission", true) || msg.contains("forbidden", true)) "This API key can't see that. Give it more access in Unraid." else msg)
            }
            return data
        }

        private const val CORE = """query {
  vars { name version }
  info { os { uptime } cpu { brand cores threads } }
  array {
    state
    capacity { kilobytes { free used total } }
    parities { id name size status temp isSpinning numErrors }
    disks { id name size fsSize fsUsed fsFree status temp isSpinning numErrors }
    caches { id name size fsSize fsUsed fsFree status temp isSpinning numErrors }
  }
}"""
        private const val DOCKER = "query { docker { containers { id names image state status autoStart } } }"
        private const val DOCKER_EXTRA = "query { docker { containers { id iconUrl webUiUrl isUpdateAvailable } } }"
        private const val METRICS = "query { metrics { cpu { percentTotal } memory { total used percentTotal } } }"
        private const val PARITY = "query { array { parityCheckStatus { running progress status errors } } }"
    }

    /** Any GraphQL query or mutation, for the server manager. */
    suspend fun gql(query: String, vars: JSONObject? = null): JSONObject = q(query, vars)

    private suspend fun q(query: String, vars: JSONObject? = null): JSONObject {
        val base = Reach.base(s)
        return withContext(Dispatchers.IO) {
            try {
                query(base, s, query, vars)
            } catch (e: java.io.IOException) {
                if (e !is HttpError) Reach.forget(s.id)
                throw e
            }
        }
    }

    /**
     * Your Docker containers that look like services Rudder knows (by image name), with the
     * address to reach each: its WebUI link if Unraid has one, else the server plus the mapped port.
     */
    suspend fun discover(): List<FoundService> {
        val host = java.net.URI(Reach.base(s)).host ?: return emptyList()
        val withPorts = runCatching { q("query { docker { containers { names image webUiUrl ports { privatePort publicPort } } } }") }.getOrNull()
        val o = withPorts ?: q("query { docker { containers { names image webUiUrl } } }")
        val list = o.optJSONObject("docker")?.optJSONArray("containers") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val c = list.getJSONObject(i)
            val image = c.optString("image").lowercase()
            val name = c.optJSONArray("names")?.optString(0)?.trimStart('/') ?: image
            val type = ImageMatch.typeFor(image, name.lowercase()) ?: return@mapNotNull null
            val web = c.optString("webUiUrl").takeIf { it.startsWith("http") && !it.contains("[IP]") && !it.contains("[PORT") }
            val ports = c.optJSONArray("ports")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
            val public = ports.firstOrNull { it.optInt("privatePort") == type.defaultPort }?.optInt("publicPort")?.takeIf { it > 0 }
                ?: ports.firstOrNull { it.optInt("publicPort") > 0 }?.optInt("publicPort")
            val url = web?.let { w -> java.net.URI(w).let { u -> "${u.scheme}://${u.host}${if (u.port > 0) ":${u.port}" else ""}" } }
                ?: "http://$host:${public ?: type.defaultPort}"
            FoundService(type, name.replaceFirstChar { it.uppercase() }, url)
        }.distinctBy { it.type to it.url }
    }

    suspend fun version(): String = q("query { vars { version } }").optJSONObject("vars")?.optString("version") ?: ""

    suspend fun overview(): UnraidOverview {
        val core = q(CORE)
        val vars = core.optJSONObject("vars")
        val os = core.optJSONObject("info")?.optJSONObject("os")
        val cpu = core.optJSONObject("info")?.optJSONObject("cpu")
        val array = core.optJSONObject("array") ?: JSONObject()
        val cap = array.optJSONObject("capacity")?.optJSONObject("kilobytes")
        fun disks(key: String, kind: String): List<UDisk> = array.optJSONArray(key)?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map { d ->
                val size = d.optLong("fsSize").takeIf { it > 0 } ?: d.optLong("size")
                UDisk(
                    d.optString("id"), d.optString("name").ifBlank { kind }, kind, size,
                    d.optLong("fsUsed"), d.optLong("fsFree"),
                    if (d.isNull("temp")) null else d.optInt("temp"),
                    d.optString("status"), if (d.isNull("isSpinning")) null else d.optBoolean("isSpinning"),
                    d.optLong("numErrors")
                )
            }
        } ?: emptyList()

        val containers = runCatching { parseContainers(q(DOCKER)) }.getOrDefault(emptyList())
        // Extras that older Unraid versions don't have: ask separately so one missing field doesn't break everything.
        val extras = runCatching {
            val a = q(DOCKER_EXTRA).optJSONObject("docker")?.optJSONArray("containers") ?: JSONArray()
            (0 until a.length()).map { a.getJSONObject(it) }.associateBy { it.optString("id") }
        }.getOrDefault(emptyMap())
        val metrics = runCatching { q(METRICS).optJSONObject("metrics") }.getOrNull()
        val parity = runCatching {
            q(PARITY).optJSONObject("array")?.optJSONObject("parityCheckStatus")?.let {
                Parity(it.optBoolean("running"), it.optInt("progress"), it.optString("status"), it.optInt("errors"))
            }
        }.getOrNull()

        return UnraidOverview(
            serviceId = s.id,
            name = vars?.optString("name")?.ifBlank { null } ?: "Unraid",
            version = vars?.optString("version") ?: "",
            bootedAt = ArrClient.parseInstant(os?.optString("uptime")),
            cpu = listOfNotNull(cpu?.optString("brand")?.ifBlank { null }, cpu?.optInt("cores")?.takeIf { it > 0 }?.let { "$it cores" }).joinToString(" · "),
            arrayState = array.optString("state"),
            capTotalKb = cap?.optString("total")?.toLongOrNull() ?: 0,
            capUsedKb = cap?.optString("used")?.toLongOrNull() ?: 0,
            disks = disks("parities", "Parity") + disks("disks", "Data") + disks("caches", "Cache"),
            containers = containers.map { c ->
                val x = extras[c.id]
                if (x == null) c else c.copy(
                    icon = x.optString("iconUrl").takeIf { it.startsWith("http") },
                    webUi = x.optString("webUiUrl").takeIf { it.startsWith("http") && '[' !in it },
                    updateAvailable = x.optBoolean("isUpdateAvailable"),
                )
            }.sortedWith(compareByDescending<Container> { it.running }.thenBy { it.name.lowercase() }),
            cpuPercent = metrics?.optJSONObject("cpu")?.optDouble("percentTotal")?.toFloat()?.takeIf { !it.isNaN() },
            memPercent = metrics?.optJSONObject("memory")?.optDouble("percentTotal")?.toFloat()?.takeIf { !it.isNaN() },
            memTotal = metrics?.optJSONObject("memory")?.optLong("total"),
            memUsed = metrics?.optJSONObject("memory")?.optLong("used"),
            parity = parity,
        )
    }

    private fun parseContainers(data: JSONObject): List<Container> {
        val a = data.optJSONObject("docker")?.optJSONArray("containers") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { c ->
            Container(
                c.optString("id"),
                c.optJSONArray("names")?.optString(0)?.trimStart('/') ?: c.optString("image"),
                c.optString("image"), c.optString("state"), c.optString("status"), c.optBoolean("autoStart")
            )
        }
    }

    suspend fun start(id: String) {
        q("mutation(\$id: PrefixedID!) { docker { start(id: \$id) { id state } } }", JSONObject().put("id", id))
    }

    suspend fun stop(id: String) {
        q("mutation(\$id: PrefixedID!) { docker { stop(id: \$id) { id state } } }", JSONObject().put("id", id))
    }
}


data class FoundService(val type: ServiceType, val name: String, val url: String)

/** Recognises a service from its Docker image (linuxserver, hotio, official images...). */
object ImageMatch {
    private val rules = listOf(
        "jellyseerr" to ServiceType.SEERR, "overseerr" to ServiceType.SEERR, "seerr" to ServiceType.SEERR,
        "sonarr" to ServiceType.SONARR, "radarr" to ServiceType.RADARR, "lidarr" to ServiceType.LIDARR, "prowlarr" to ServiceType.PROWLARR,
        "bazarr" to ServiceType.BAZARR, "qbittorrent" to ServiceType.QBITTORRENT, "transmission" to ServiceType.TRANSMISSION,
        "deluge" to ServiceType.DELUGE, "sabnzbd" to ServiceType.SABNZBD, "nzbget" to ServiceType.NZBGET, "jackett" to ServiceType.JACKETT,
        "nzbhydra" to ServiceType.NZBHYDRA, "jellystat" to ServiceType.JELLYSTAT, "jellyfin" to ServiceType.JELLYFIN, "emby" to ServiceType.EMBY,
        "plex" to ServiceType.PLEX, "tautulli" to ServiceType.TAUTULLI, "tdarr" to ServiceType.TDARR, "uptime-kuma" to ServiceType.UPTIME_KUMA,
        "uptimekuma" to ServiceType.UPTIME_KUMA, "portainer" to ServiceType.PORTAINER, "audiobookshelf" to ServiceType.AUDIOBOOKSHELF,
    )

    fun typeFor(image: String, name: String): ServiceType? {
        val repo = image.substringAfterLast('/').substringBefore(':')
        return rules.firstOrNull { (k, _) -> repo.contains(k) }?.second ?: rules.firstOrNull { (k, _) -> name.contains(k) }?.second
    }
}
