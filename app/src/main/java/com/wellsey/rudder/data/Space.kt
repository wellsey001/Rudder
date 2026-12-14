package com.wellsey.rudder.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Instant

/** A film or show that could go to make room, and why it's suggested. */
data class SpaceItem(val media: Media, val reason: String, val lastWatched: Instant? = null)

data class SpaceReport(
    val watched: List<SpaceItem>,
    val biggest: List<SpaceItem>,
    val duplicates: List<SpaceItem>,
    val lowQuality: List<SpaceItem>,
    /** Why watched lists might be empty (no Jellyfin, or it couldn't be reached). */
    val watchedNote: String?,
)

/** Finds things worth deleting: watched films and shows, the biggest items, copies kept twice, and poor-quality files. */
object Space {
    /** What's been watched on every media server you've added (Jellyfin, Emby, Plex), newest play wins. */
    suspend fun watchedEverywhere(): Pair<Map<String, Instant?>, String?> = coroutineScope {
        val servers = ServiceStore.services.value.filter { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY || it.type == ServiceType.PLEX }
        if (servers.isEmpty()) return@coroutineScope emptyMap<String, Instant?>() to "Add Jellyfin, Emby or Plex to see what's been watched."
        val failed = java.util.Collections.synchronizedList(mutableListOf<String>())
        val maps = servers.map { s ->
            async {
                runCatching { if (s.type == ServiceType.PLEX) PlexClient(s).watched() else JellyfinClient(s).watched() }
                    .onFailure { failed += s.name }.getOrDefault(emptyMap())
            }
        }.awaitAll()
        val all = HashMap<String, Instant?>()
        maps.forEach { m -> m.forEach { (k, v) -> val cur = all[k]; all[k] = if (cur == null || (v != null && v.isAfter(cur))) v else cur } }
        all to failed.takeIf { it.isNotEmpty() }?.let { "Couldn't ask ${it.joinToString()} what's been watched." }
    }

    /** Whether [m] has been watched, and when it was last played. */
    fun watchedInfo(m: Media, watched: Map<String, Instant?>): Pair<Boolean, Instant?> {
        val keys = buildList {
            m.raw.optInt("tmdbId").takeIf { it > 0 }?.let { add("tmdb:$it") }
            m.raw.optInt("tvdbId").takeIf { it > 0 }?.let { add("tvdb:$it") }
            add("title:${m.title.lowercase()}|${m.year}")
        }
        val hit = keys.firstOrNull { it in watched } ?: return false to null
        return true to watched[hit]
    }

    suspend fun scan(library: List<Media>): SpaceReport = coroutineScope {
        val onDisk = library.filter { it.inLibrary && it.sizeOnDisk > 0 && it.kind != Kind.MUSIC }
        val (watched, note) = watchedEverywhere()

        fun watchKey(m: Media) = watchedInfo(m, watched)

        val watchedItems = onDisk.mapNotNull { m ->
            val (seen, last) = watchKey(m)
            if (!seen) null else SpaceItem(m, if (m.kind == Kind.TV) "Every episode watched" else "Watched", last)
        }.sortedWith(compareBy<SpaceItem> { it.lastWatched ?: Instant.EPOCH }.thenByDescending { it.media.sizeOnDisk })

        val biggest = onDisk.sortedByDescending { it.sizeOnDisk }.take(30).map { SpaceItem(it, "Big") }

        // The same film or show in two Sonarr/Radarr apps (say a 1080p and a 4K copy).
        val dupes = onDisk.groupBy { m -> m.raw.optInt("tmdbId").takeIf { it > 0 }?.let { "tmdb$it" } ?: m.raw.optInt("tvdbId").takeIf { it > 0 }?.let { "tvdb$it" } ?: "${m.title}|${m.year}" }
            .values.filter { g -> g.map { it.serviceId }.distinct().size > 1 }
            .flatMap { g ->
                g.sortedBy { it.sizeOnDisk }.map { m ->
                    val app = ServiceStore.get(m.serviceId)?.name ?: "another app"
                    SpaceItem(m, "Also kept in ${g.filter { it !== m }.mapNotNull { ServiceStore.get(it.serviceId)?.name }.distinct().joinToString()} · this copy in $app")
                }
            }

        val low = onDisk.mapNotNull { m ->
            val f = m.raw.optJSONObject("movieFile") ?: return@mapNotNull null
            val q = f.optJSONObject("quality")?.optJSONObject("quality")
            val res = q?.optInt("resolution") ?: 0
            val name = q?.optString("name").orEmpty()
            when {
                res in 1..576 -> SpaceItem(m, "Low quality: $name")
                f.optBoolean("qualityCutoffNotMet") -> SpaceItem(m, "Below your quality target: $name")
                else -> null
            }
        }.sortedByDescending { it.media.sizeOnDisk }

        SpaceReport(watchedItems, biggest, dupes, low, note)
    }
}
