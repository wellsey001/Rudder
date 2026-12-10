package com.wellsey.rudder.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FileDownloadOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.JellyfinClient
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.QuickAction
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

private fun toastOf(ctx: Context, t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

/** Opens a show or film's page in Jellyfin (or Emby), in the browser or their app. */
fun playInMediaServer(ctx: Context, m: Media) {
    val server = ServiceStore.services.value.firstOrNull { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY } ?: return
    MainScope().launch {
        val raw = m.raw
        val ids = mapOf("Tvdb" to raw.optString("tvdbId"), "Tmdb" to raw.optString("tmdbId"), "Imdb" to raw.optString("imdbId"))
        val link = try {
            JellyfinClient(server).linkFor(m.title, m.year, m.kind == Kind.MOVIE, ids)
        } catch (e: Exception) {
            toastOf(ctx, Http.friendly(e)); return@launch
        }
        if (link == null) toastOf(ctx, "${server.type.label} doesn't have this yet. It may need a library scan.")
        else runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { toastOf(ctx, "No app to open the link") }
    }
}

/** Long-press on a show or film poster. */
fun mediaQuickActions(vm: RudderViewModel, nav: Nav, ctx: Context, m: Media): List<QuickAction> {
    val hasPlayer = ServiceStore.services.value.any { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY }
    return listOfNotNull(
        QuickAction("Open", Icons.Rounded.OpenInNew) { nav.open(Route.Detail(m.key)) },
        QuickAction(if (m.kind == Kind.TV) "Search for missing episodes" else "Search for it now", Icons.Rounded.Search) {
            vm.act(m.serviceId, { err -> toastOf(ctx, err ?: "Searching for ${m.title}") }, refresh = false) { it.search(m) }
        },
        QuickAction(if (m.monitored) "Stop auto-downloading" else "Auto-download new ${if (m.kind == Kind.TV) "episodes" else "releases"}", if (m.monitored) Icons.Rounded.FileDownloadOff else Icons.Rounded.DownloadDone) {
            vm.act(m.serviceId, { err -> toastOf(ctx, err ?: if (m.monitored) "Won't download ${m.title} any more" else "Will download ${m.title}") }) { it.setMonitored(m, !m.monitored) }
        },
        if (hasPlayer && m.have > 0) QuickAction("Play", Icons.Rounded.PlayCircle) { playInMediaServer(ctx, m) } else null,
    )
}

/** Long-press on a Sonarr/Radarr/Lidarr download in the queue. */
fun queueQuickActions(nav: Nav?, q: com.wellsey.rudder.data.QueueItem, remove: (Boolean) -> Unit): List<QuickAction> = listOfNotNull(
    if (nav != null && q.kind != Kind.MUSIC && q.mediaId > 0) QuickAction("Open ${if (q.kind == Kind.TV) "the show" else "the film"}", Icons.Rounded.OpenInNew) { nav.open(Route.Detail("${q.serviceId}:${q.mediaId}")) } else null,
    QuickAction("Skip this release and find another", Icons.Rounded.Block) { remove(true) },
    QuickAction("Remove from the queue", Icons.Rounded.Delete, danger = true) { remove(false) },
)

/** Long-press on a request. */
fun requestQuickActions(r: com.wellsey.rudder.data.SeerrRequest, decide: (Boolean) -> Unit, open: (() -> Unit)?): List<QuickAction> = listOfNotNull(
    if (r.pending) QuickAction("Approve", Icons.Rounded.CheckCircle) { decide(true) } else null,
    if (r.pending) QuickAction("Decline", Icons.Rounded.Close, danger = true) { decide(false) } else null,
    open?.let { QuickAction("Open", Icons.Rounded.OpenInNew, run = it) },
)

@Suppress("unused")
private val keepDownloadIcon = Icons.Rounded.Download
