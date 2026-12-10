package com.wellsey.rudder.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.AlertDialog
import com.wellsey.rudder.ui.components.Checkbox
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SearchField
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.components.rememberPref
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.wellsey.rudder.data.AbsClient
import com.wellsey.rudder.data.BazarrClient
import com.wellsey.rudder.data.FoundRelease
import com.wellsey.rudder.data.HydraClient
import com.wellsey.rudder.data.JackettClient
import com.wellsey.rudder.data.PlexClient
import com.wellsey.rudder.data.PlexPlaying
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.TorrentClient
import com.wellsey.rudder.data.UsenetClient
import com.wellsey.rudder.ui.components.Buzz
import java.time.Instant

// ---------- Subtitles (Bazarr) ----------

@Composable
fun SubtitlesScreen(vm: RudderViewModel) {
    val ctx = LocalContext.current
    val services by vm.services.collectAsState()
    val svc = services.firstOrNull { it.type == ServiceType.BAZARR }
    val sum = rememberLoad(svc?.id) { svc?.let { BazarrClient(it).summary() } }
    var view by rememberPref("subs.view", "shows")

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            ScreenTitle("Subtitles")
            if (svc == null) {
                MascotEmpty(null, "No Bazarr yet", "Add Bazarr in Settings to see missing subtitles here.")
                return@item
            }
            sum.error?.let { Hint(it) }
            val d = sum.data
            if (d == null) {
                if (sum.error == null) Hint("Loading…")
                return@item
            }
            Tiles("Episodes missing" to "${d.episodes}", "Films missing" to "${d.movies}", "Providers down" to "${d.providers}")
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("Search for everything missing") {
                    vm.viewModelScopeLaunch(ctx, "Bazarr is searching for all missing subtitles") { BazarrClient(svc).searchAll() }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Shows · ${d.missingEps.size}", view == "shows") { view = "shows" }
                Pill("Films · ${d.missingMovies.size}", view == "films") { view = "films" }
                Pill("Recent", view == "recent") { view = "recent" }
            }
            Spacer(Modifier.height(12.dp))
            when (view) {
                "films" -> if (d.missingMovies.isEmpty()) Hint("No films are missing subtitles.") else RowList(d.missingMovies.map { Triple(it.title, it.languages, "Search") }) { i ->
                    val m = d.missingMovies[i]
                    m.movieId?.let { id -> vm.viewModelScopeLaunch(ctx, "Searching for ${m.title}") { BazarrClient(svc).searchMovie(id) } }
                }
                "recent" -> if (d.history.isEmpty()) Hint("Nothing downloaded recently.") else RowList(d.history.map {
                    Triple(it.title, listOf(it.detail, it.language, it.provider).filter { s -> s.isNotBlank() }.joinToString(" · "), it.at)
                })
                else -> if (d.missingEps.isEmpty()) Hint("No episodes are missing subtitles.") else RowList(d.missingEps.map { Triple(it.title, listOf(it.detail, it.languages).filter { s -> s.isNotBlank() }.joinToString(" · "), "Search") }) { i ->
                    val m = d.missingEps[i]
                    m.seriesId?.let { id -> vm.viewModelScopeLaunch(ctx, "Searching for ${m.title}") { BazarrClient(svc).searchSeries(id) } }
                }
            }
            if (view != "recent") Text("Tap one to search its missing subtitles.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

// ---------- Audiobooks (Audiobookshelf) ----------

@Composable
fun BooksScreen(vm: RudderViewModel) {
    val ctx = LocalContext.current
    val services by vm.services.collectAsState()
    val svc = services.firstOrNull { it.type == ServiceType.AUDIOBOOKSHELF }
    val sum = rememberLoad(svc?.id, everyMs = 60_000) { svc?.let { AbsClient(it).summary() } }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            ScreenTitle("Audiobooks")
            if (svc == null) {
                MascotEmpty(null, "No Audiobookshelf yet", "Add Audiobookshelf in Settings to see your books and listening here.")
                return@item
            }
            sum.error?.let { Hint(it) }
            val d = sum.data ?: run { if (sum.error == null) Hint("Loading…"); return@item }
            Tiles(
                "Books" to "${d.libraries.filter { it.type == "book" }.sumOf { it.items }}",
                "Hours listened" to "%.0f".format(d.totalHours),
                "Today" to "${d.todayMinutes} min",
            )
            if (d.week.any { it.second > 0 }) {
                SectionHeader("This week")
                Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                    val max = d.week.maxOf { it.second }.coerceAtLeast(1)
                    Row(Modifier.fillMaxWidth().height(70.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                        d.week.forEach { (_, m) ->
                            Box(Modifier.weight(1f).fillMaxHeight((m.toFloat() / max).coerceAtLeast(0.04f)).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(Palette.Accent.copy(alpha = if (m == max) 1f else 0.5f)))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { d.week.forEach { (day, _) -> Text(day, color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f)) } }
                }
            }
            if (d.inProgress.isNotEmpty()) {
                SectionHeader("Carry on listening")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(d.inProgress) { b ->
                        Column(Modifier.width(110.dp)) {
                            Poster(b.cover, Modifier.width(110.dp).height(110.dp))
                            Progress(b.progress, Modifier.padding(top = 6.dp))
                            Text(b.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            Text(b.author, color = Palette.Dim, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
            if (d.libraries.isNotEmpty()) {
                SectionHeader("Libraries")
                RowList(d.libraries.map { l ->
                    Triple(l.name, listOf("${l.items} items", if (l.authors > 0) "${l.authors} authors" else "", "%.0f hours".format(l.hours), Fmt.bytes(l.size)).filter { it.isNotBlank() }.joinToString(" · "), "Scan")
                }) { i -> vm.viewModelScopeLaunch(ctx, "Scanning ${d.libraries[i].name}") { AbsClient(svc).scan(d.libraries[i].id) } }
            }
            if (d.recent.isNotEmpty()) {
                SectionHeader("Recently listened")
                RowList(d.recent.map { r -> Triple(r.title, r.author, listOf("${r.minutes} min", Fmt.ago(Instant.ofEpochMilli(r.at))).filter { it.isNotBlank() }.joinToString(" · ")) })
            }
        }
    }
}

// ---------- Indexers tab: Prowlarr, Jackett, NZBHydra2 ----------

@Composable
fun IndexersTab(vm: RudderViewModel) {
    val services by vm.services.collectAsState()
    val kinds = listOf(ServiceType.PROWLARR, ServiceType.JACKETT, ServiceType.NZBHYDRA).filter { t -> services.any { it.type == t } }
    val views = kinds.map { it.name to it.label }
    var saved by rememberPref("indexers.view", kinds.firstOrNull()?.name ?: ServiceType.PROWLARR.name)
    val view = kinds.firstOrNull { it.name == saved } ?: kinds.firstOrNull() ?: ServiceType.PROWLARR
    val pick by IndexerPick.view.collectAsState()
    LaunchedEffect(pick) {
        pick?.let { saved = it }
        IndexerPick.view.value = null
    }
    val switch: @Composable () -> Unit = { ViewSwitch(views, view.name) { saved = it } }
    if (view == ServiceType.PROWLARR) IndexersScreen(vm, switch)
    else services.firstOrNull { it.type == view }?.let { FinderScreen(vm, it, switch) }
}

private enum class FSort(val label: String) { Seeders("Seeders"), Newest("Newest"), Size("Biggest") }

/** Search Jackett or NZBHydra2, then send a result to one of your download apps. */
@Composable
fun FinderScreen(vm: RudderViewModel, s: ServiceConfig, switch: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(FSort.Seeders) }
    var send by remember { mutableStateOf<FoundRelease?>(null) }
    val res = rememberLoad(s.id to term) {
        if (term.isBlank()) null else if (s.type == ServiceType.JACKETT) JackettClient(s).search(term) else HydraClient(s).search(term)
    }
    val list = remember(res.data, sort) {
        res.data.orEmpty().let { l ->
            when (sort) {
                FSort.Seeders -> l.sortedByDescending { it.seeders ?: -1 }
                FSort.Newest -> l.sortedBy { it.ageHours }
                FSort.Size -> l.sortedByDescending { it.size }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            ScreenTitle("Indexers", "Search with ${s.name}")
            switch()
            SearchField(q, { q = it }, "Search all your indexers", onSearch = { term = q.trim() })
            if (term.isNotBlank() && res.data == null && res.error == null) com.wellsey.rudder.ui.components.HighSeasLoading()
            res.error?.let { Hint(it, Modifier.padding(top = 10.dp)) }
            if (res.data != null) {
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${list.size} found", color = Palette.Dim, fontSize = 13.sp)
                    FSort.entries.forEach { f -> Pill(f.label, sort == f) { sort = f } }
                }
            }
        }
        items(list.take(150)) { r ->
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().press { send = r }.padding(12.dp)) {
                Text(r.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        r.indexer.ifBlank { null }, Fmt.bytes(r.size), r.seeders?.let { "$it seeders" },
                        if (r.ageHours < 48) "${r.ageHours.toInt()}h old" else "${(r.ageHours / 24).toInt()} days old",
                        if (r.torrent) "torrent" else "Usenet",
                    ).joinToString(" · "), color = Palette.Dim, fontSize = 12.sp
                )
            }
        }
    }
    send?.let { r ->
        val services by vm.services.collectAsState()
        val targets = services.filter { if (r.torrent) it.type.isTorrent else it.type.isUsenet }
        AlertDialog(
            onDismissRequest = { send = null },
            title = { Text("Download this?") },
            text = {
                Column {
                    Text(r.title, fontSize = 14.sp, color = Palette.Dim)
                    if (targets.isEmpty()) Text("Add a ${if (r.torrent) "torrent app (qBittorrent, Transmission or Deluge)" else "Usenet app (SABnzbd or NZBGet)"} in Settings to send this somewhere.", color = Palette.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    targets.forEach { t ->
                        Text("Send to ${t.name}", color = Palette.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().press {
                            send = null
                            vm.viewModelScopeLaunch(ctx, "Sent to ${t.name}") {
                                if (r.torrent) TorrentClient.of(t)!!.addUrls(r.link) else UsenetClient.of(t)!!.addUrl(r.link)
                            }
                        }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { send = null }) { Text("Cancel") } }
        )
    }
}

// ---------- Watch tab: Jellyfin, Emby, Plex ----------

@Composable
fun WatchTab(vm: RudderViewModel) {
    val services by vm.services.collectAsState()
    val kinds = listOf(ServiceType.JELLYFIN, ServiceType.EMBY, ServiceType.PLEX).filter { t -> services.any { it.type == t } }
    val views = kinds.map { it.name to it.label }
    var saved by rememberPref("watch.view", kinds.firstOrNull()?.name ?: ServiceType.JELLYFIN.name)
    val view = kinds.firstOrNull { it.name == saved } ?: kinds.firstOrNull() ?: ServiceType.JELLYFIN
    val pick by WatchPick.view.collectAsState()
    LaunchedEffect(pick) {
        pick?.let { saved = it }
        WatchPick.view.value = null
    }
    LaunchedEffect(view) { if (view != ServiceType.PLEX) vm.useMediaServer(view) }
    val switch: @Composable () -> Unit = { ViewSwitch(views, view.name) { saved = it } }
    if (view == ServiceType.PLEX) services.firstOrNull { it.type == ServiceType.PLEX }?.let { PlexScreen(vm, it, switch) }
    else WatchScreen(vm, switch)
}

@Composable
fun PlayingCard(w: PlexPlaying) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass().padding(12.dp)) {
        Poster(w.image, Modifier.width(60.dp).height(90.dp), corner = 10.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(w.user, color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(w.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (w.detail.isNotBlank()) Text(w.detail, color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(w.player, color = Palette.Faint, fontSize = 12.sp, maxLines = 1)
            Progress(w.progress, Modifier.padding(top = 8.dp), if (w.paused) Palette.Faint else Palette.Accent)
            Text(listOfNotNull("Paused".takeIf { w.paused }, if (w.transcoding) "Transcoding" else "Direct play").joinToString(" · "),
                color = if (w.transcoding) Palette.Amber else Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun PlexScreen(vm: RudderViewModel, s: ServiceConfig, switch: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val o = rememberLoad(s.id, everyMs = 10_000) { PlexClient(s).overview() }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                ScreenTitle("Plex", o.data?.sections?.joinToString(" · ") { "${it.count} ${it.title.lowercase()}" }, Modifier.weight(1f))
                IconButton(onClick = {
                    val secs = o.data?.sections.orEmpty()
                    vm.viewModelScopeLaunch(ctx, "Scanning your libraries") { PlexClient(s).scan(secs) }
                }, modifier = Modifier.padding(top = 10.dp)) { Icon(Icons.Rounded.Refresh, "Scan libraries", tint = Palette.Dim) }
            }
            switch()
            o.error?.let { Hint(it) }
            if (o.data == null && o.error == null) Hint("Loading…")
        }
        val d = o.data ?: return@LazyColumn
        item { SectionHeader(if (d.playing.isEmpty()) "Watching now" else "Watching now · ${d.playing.size}") }
        if (d.playing.isEmpty()) item { Text("Nobody's watching right now.", color = Palette.Dim, fontSize = 14.sp) }
        items(d.playing) { PlayingCard(it) }
        listOf("Continue watching" to d.onDeck, "Recently added" to d.recent).forEach { (title, list) ->
            if (list.isNotEmpty()) item {
                SectionHeader(title)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list) { it2 ->
                        Column(Modifier.width(104.dp)) {
                            Poster(it2.image, Modifier.width(104.dp).height(156.dp))
                            Text(it2.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(it2.detail, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (d.sections.isNotEmpty()) item {
            SectionHeader("Libraries")
            RowList(d.sections.map { Triple(it.title, it.type.replaceFirstChar { c -> c.uppercase() }, "${it.count}") })
        }
    }
}
