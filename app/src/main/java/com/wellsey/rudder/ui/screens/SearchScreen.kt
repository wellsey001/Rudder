package com.wellsey.rudder.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.ProwlarrClient
import com.wellsey.rudder.data.Release
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.SeerrMedia
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.HighSeasLoading
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.SearchField
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One search box for your library, Seerr and your indexers. */
@Composable
fun SearchScreen(vm: RudderViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val library by vm.library.collectAsState()
    val artists by vm.artists.collectAsState()
    val requests by vm.requests.collectAsState()
    val queue by vm.queue.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val services by vm.services.collectAsState()
    val seerr = services.firstOrNull { it.type == ServiceType.SEERR }
    val prowlarr = services.firstOrNull { it.type == ServiceType.PROWLARR }
    var query by rememberSaveable { mutableStateOf("") }
    var seerrHits by remember { mutableStateOf<List<SeerrMedia>?>(null) }
    var releases by remember { mutableStateOf<List<Release>?>(null) }
    var releasesFor by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var releaseError by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Release?>(null) }
    var grabbed by remember { mutableStateOf(setOf<String>()) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    LaunchedEffect(query) {
        seerrHits = null
        if (query.isBlank() || seerr == null) return@LaunchedEffect
        delay(400) // wait until you stop typing
        seerrHits = runCatching { SeerrClient(seerr).search(query) }.getOrDefault(emptyList())
    }

    val q = query.trim()
    val inLibrary = remember(library, q) {
        if (q.length < 2) emptyList() else library.filter { it.title.contains(q, ignoreCase = true) }.sortedBy { com.wellsey.rudder.data.ArrClient.sortTitle(it.title) }.take(20)
    }

    val artistHits = remember(artists, q) { if (q.length < 2) emptyList() else artists.filter { it.name.contains(q, true) }.take(10) }
    val requestHits = remember(requests, q) { if (q.length < 2) emptyList() else requests.filter { it.title.contains(q, true) || it.requestedBy.contains(q, true) }.take(10) }
    // Anything downloading whose name matches: Sonarr/Radarr/Lidarr's queue and every download app.
    val downloadHits = remember(queue, torrents, usenet, q) {
        if (q.length < 2) emptyList() else (
            queue.filter { it.title.contains(q, true) || it.detail.contains(q, true) }.map { Triple(it.title, it.detail, "${(it.progress * 100).toInt()}%") } +
                torrents.filter { it.name.contains(q, true) }.map { Triple(it.name, it.group, "${(it.progress * 100).toInt()}%") } +
                usenet.flatMap { u -> u.queue }.filter { it.name.contains(q, true) }.map { Triple(it.name, it.status, "${(it.progress * 100).toInt()}%") }
            ).take(10)
    }

    fun searchIndexers() {
        val p = prowlarr ?: return
        focus.clearFocus()
        searching = true
        releaseError = null
        releasesFor = q
        scope.launch {
            try {
                releases = ProwlarrClient(p).search(q)
            } catch (e: Exception) {
                releaseError = Http.friendly(e)
            }
            searching = false
        }
    }

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = nav.back) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                    SearchField(query, { query = it }, "Search everything", Modifier.weight(1f).focusRequester(focusRequester))
                }
                if (q.isEmpty()) {
                    MascotEmpty(null, "What are we looking for?", "Search your shows, films and music, your requests and downloads, find something new to request, or ask your indexers.")
                }
            }
            if (q.isEmpty()) return@LazyColumn

            if (inLibrary.isNotEmpty()) {
                item { SectionHeader("In your library") }
                items(inLibrary, key = { "l" + it.key }) { m ->
                    Row(
                        Modifier.press { nav.open(Route.Detail(m.key)) }.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Poster(m.poster, Modifier.width(40.dp).height(60.dp), corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(if (m.kind == Kind.TV) "Show" else "Film", m.year.takeIf { it > 0 }?.toString(), when {
                                    m.complete -> "All there"
                                    m.kind == Kind.TV && m.missing > 0 -> "${m.missing} missing"
                                    else -> "Missing"
                                }).joinToString(" · "),
                                color = Palette.Dim, fontSize = 13.sp
                            )
                        }
                    }
                }
            } else if (q.length >= 2 && library.isNotEmpty()) {
                item { SectionHeader("In your library") }
                item { Text("Nothing called \"$q\" yet.", color = Palette.Dim, fontSize = 14.sp) }
            }

            if (artistHits.isNotEmpty()) {
                item { SectionHeader("Music") }
                items(artistHits, key = { "a" + it.key }) { a ->
                    Row(Modifier.press { nav.back(); nav.tab(Tab.Music) }.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(a.image, Modifier.width(48.dp).height(48.dp), corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Artist · ${a.albums} albums · ${a.haveTracks} of ${a.tracks} tracks", color = Palette.Dim, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (requestHits.isNotEmpty()) {
                item { SectionHeader("Requests") }
                items(requestHits, key = { "q" + it.key }) { r ->
                    Row(Modifier.press { nav.back(); nav.tab(Tab.Requests) }.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(r.poster, Modifier.width(40.dp).height(60.dp), corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Asked for by ${r.requestedBy} · ${if (r.pending) "waiting for you" else if (r.status == 2) "approved" else "declined"}", color = Palette.Dim, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (downloadHits.isNotEmpty()) {
                item { SectionHeader("Downloading") }
                items(downloadHits.size) { i ->
                    val (t, d, p) = downloadHits[i]
                    Row(Modifier.press { nav.back(); nav.tab(Tab.Downloads) }.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (d.isNotBlank()) Text(d, color = Palette.Dim, fontSize = 13.sp, maxLines = 1)
                        }
                        Text(p, color = Palette.Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }

            if (seerr != null) {
                item { SectionHeader("Request with Seerr") }
                item {
                    val hits = seerrHits
                    when {
                        hits == null -> Text("Looking…", color = Palette.Dim, fontSize = 14.sp)
                        hits.isEmpty() -> Text(com.wellsey.rudder.ui.theme.Say.noResults() ?: "Nothing found.", color = Palette.Dim, fontSize = 14.sp)
                        else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(hits, key = { "s" + it.key }) { m ->
                                Column(Modifier.press { nav.open(Route.SeerrItem(seerr.id, m)) }.width(104.dp)) {
                                    Poster(m.poster, Modifier.width(104.dp).height(156.dp))
                                    Text(m.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                    Text(m.statusLabel ?: listOfNotNull(m.year.ifBlank { null }, if (m.tv) "TV" else "Film").joinToString(" · "), color = Palette.Dim, fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (prowlarr != null) {
                item { SectionHeader("Your indexers") }
                if (releases == null || releasesFor != q) {
                    item {
                        Row(
                            Modifier.press { searchIndexers() }.fillMaxWidth().glass().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.TravelExplore, null, tint = Palette.Accent)
                            Spacer(Modifier.width(12.dp))
                            Text("Search every indexer for \"$q\"", color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        }
                        if (searching) HighSeasLoading()
                        releaseError?.let { Hint(it, Modifier.padding(top = 10.dp)) }
                    }
                } else {
                    val list = releases.orEmpty().sortedByDescending { it.seeders ?: -1 }
                    item { Text("${list.size} results, most seeders first", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp)) }
                    items(list, key = { "r" + it.guid + it.indexerId }) { rel -> ReleaseRow(rel, rel.guid in grabbed) { confirm = rel } }
                }
            }
        }
    }

    confirm?.let { rel ->
        GrabDialog(rel, onDismiss = { confirm = null }) {
            confirm = null
            vm.prowlarrAct({ err ->
                if (err == null) grabbed = grabbed + rel.guid
                Toast.makeText(ctx, err ?: "Sent to your download client", Toast.LENGTH_SHORT).show()
            }, refresh = false) { it.grab(rel) }
        }
    }
}
