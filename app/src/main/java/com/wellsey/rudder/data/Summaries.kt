package com.wellsey.rudder.data

import org.json.JSONArray
import org.json.JSONObject

/** The headline for a service's Home card: a big number, what it counts, and a line underneath. */
data class Summary(val big: String, val label: String, val line: String, val warn: Boolean = false)

/** Live numbers for the services whose pages load their own data. */
object Summaries {
    val types = setOf(
        ServiceType.BAZARR, ServiceType.JACKETT, ServiceType.NZBHYDRA, ServiceType.PLEX, ServiceType.EMBY, ServiceType.TAUTULLI,
        ServiceType.TDARR, ServiceType.UPTIME_KUMA, ServiceType.PORTAINER, ServiceType.AUDIOBOOKSHELF,
    )

    private class Raw(s: ServiceConfig) : BaseClient(s) {
        suspend fun text(path: String) = get(path)
    }

    private fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

    suspend fun of(s: ServiceConfig): Summary? = when (s.type) {
        ServiceType.BAZARR -> {
            val b = JSONObject(Raw(s).text("/api/badges"))
            val eps = b.optInt("episodes")
            val films = b.optInt("movies")
            val providers = b.optInt("providers")
            Summary(
                "${eps + films}", "missing",
                if (providers > 0) "${plural(providers, "provider")} not working" else if (eps + films == 0) "Every subtitle's in" else "${plural(eps, "episode")} · ${plural(films, "film")}",
                warn = providers > 0,
            )
        }
        ServiceType.JACKETT -> {
            // The indexer list needs Jackett's admin login, so fall back to "ready" when it's locked.
            val n = runCatching { JSONArray(Raw(s).text("/api/v2.0/indexers?configured=true")).length() }.getOrNull()
            if (n != null) Summary("$n", "indexers", "Ready to search") else Summary("✓", "", "Ready to search")
        }
        ServiceType.NZBHYDRA -> {
            val n = runCatching {
                val o = JSONObject(Raw(s).text("/api/stats/indexers"))
                o.optJSONArray("indexerApiAccessStats")?.length()
            }.getOrNull()
            if (n != null && n > 0) Summary("$n", "indexers", "Ready to search") else Summary("✓", "", "Ready to search")
        }
        ServiceType.PLEX -> {
            val o = PlexClient(s).overview()
            val films = o.sections.filter { it.type == "movie" }.sumOf { it.count }
            val shows = o.sections.filter { it.type == "show" }.sumOf { it.count }
            Summary("${o.playing.size}", "watching", listOfNotNull(plural(films, "film").takeIf { films > 0 }, plural(shows, "show").takeIf { shows > 0 }).joinToString(" · ").ifBlank { "${o.sections.size} libraries" })
        }
        ServiceType.EMBY -> {
            val c = JellyfinClient(s)
            val playing = runCatching { c.sessions().count { it.playing != null } }.getOrDefault(0)
            val (films, shows, _) = c.counts()
            Summary("$playing", "watching", "${plural(films, "film")} · ${plural(shows, "show")}")
        }
        ServiceType.TAUTULLI -> {
            val d = JSONObject(Raw(s).text("/api/v2?cmd=get_activity")).optJSONObject("response")?.optJSONObject("data") ?: JSONObject()
            val streams = d.optInt("stream_count")
            val trans = d.optInt("stream_count_transcode")
            Summary("$streams", if (streams == 1) "stream" else "streams", if (streams == 0) "Nobody's watching" else if (trans > 0) "$trans transcoding" else "All direct play")
        }
        ServiceType.TDARR -> {
            val t = TdarrClient(s).stats()
            Summary(
                "${t.queued}", "to convert",
                listOfNotNull("%.0f GB saved".format(t.savedGb), "${t.workers.size} working".takeIf { t.workers.isNotEmpty() }, "${t.failed} failed".takeIf { t.failed > 0 }).joinToString(" · "),
                warn = t.failed > 0,
            )
        }
        ServiceType.UPTIME_KUMA -> {
            val m = KumaClient(s).monitors()
            val down = m.filter { it.status == 0 }
            Summary(
                "${m.count { it.status == 1 }}/${m.size}", "up",
                when {
                    down.isEmpty() -> "Everything's up"
                    down.size == 1 -> "${down[0].name} is down"
                    else -> "${down.size} down: ${down.take(3).joinToString(", ") { it.name }}"
                },
                warn = down.isNotEmpty(),
            )
        }
        ServiceType.PORTAINER -> {
            val c = PortainerClient(s).containers()
            val stopped = c.count { !it.running }
            Summary("${c.count { it.running }}", "running", if (stopped == 0) "All ${c.size} containers up" else "$stopped stopped")
        }
        ServiceType.AUDIOBOOKSHELF -> {
            val a = AbsClient(s).summary()
            Summary("${a.inProgress.size}", "in progress", if (a.todayMinutes > 0) "${a.todayMinutes} min listened today" else "${a.libraries.sumOf { it.items }} items in your libraries")
        }
        else -> null
    }
}
