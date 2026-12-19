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
import com.wellsey.rudder.ui.components.pressLong
import com.wellsey.rudder.ui.components.rememberPref
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import com.wellsey.rudder.data.Album
import com.wellsey.rudder.data.Artist
import com.wellsey.rudder.data.LidarrClient
import com.wellsey.rudder.data.QueueLine
import com.wellsey.rudder.data.UsenetClient
import com.wellsey.rudder.data.UsenetItem
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.Undo
import com.wellsey.rudder.ui.components.rememberEnumPref
import org.json.JSONObject
import java.time.Instant

// ---------- Shared bits for the newer services ----------

/** Pills to switch between the apps a tab can show. */
@Composable
fun ViewSwitch(views: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
    if (views.size < 2) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        items(views) { (k, label) -> Pill(label, current == k) { onPick(k) } }
    }
}

class Loaded<T>(val data: T?, val error: String?, val reload: () -> Unit)

/** Loads [load] when shown (and every [everyMs] if set), keeping the last good result. */
@Composable
fun <T> rememberLoad(key: Any?, everyMs: Long = 0, load: suspend () -> T): Loaded<T> {
    var data by remember(key) { mutableStateOf<T?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var tick by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, tick) {
        while (true) {
            try {
                data = load()
                error = null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Http.friendly(e)
            }
            if (everyMs <= 0) break
            delay(everyMs)
        }
    }
    return Loaded(data, error) { tick++ }
}

@Composable
fun Tile(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(label, color = Palette.Dim, fontSize = 12.sp)
    }
}

@Composable
fun Tiles(vararg tiles: Pair<String, String>) {
    Row(Modifier.fillMaxWidth().glass().padding(16.dp)) { tiles.forEach { (l, v) -> Tile(l, v, Modifier.weight(1f)) } }
}

@Composable
fun SmallButton(label: String, onClick: () -> Unit) {
    Text(
        label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.press(onClick = onClick).glass(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 9.dp)
    )
}

@Composable
fun RowList(rows: List<Triple<String, String, String>>, onClick: ((Int) -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
        rows.forEachIndexed { i, (a, b, c) ->
            Row(
                Modifier.fillMaxWidth().let { m -> if (onClick != null) m.press { onClick(i) } else m }.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(a, color = Palette.Text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (b.isNotBlank()) Text(b, color = Palette.Faint, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (c.isNotBlank()) Text(c, color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

fun toast(ctx: android.content.Context, t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

// ---------- Usenet (SABnzbd, NZBGet) ----------

@Composable
fun UsenetList(vm: RudderViewModel, header: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val states by vm.usenet.collectAsState()
    val services by vm.services.collectAsState()
    val hidden by Undo.hidden.collectAsState()
    var limitFor by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<UsenetItem?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshUsenet()
            delay(3000)
        }
    }
    fun done(ok: String): (String?) -> Unit = { err -> toast(ctx, err ?: ok) }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item { header() }
        if (states.isEmpty()) item { Hint("Loading…") }
        states.forEach { st ->
            val svc = services.firstOrNull { it.id == st.serviceId }
            val queue = st.queue.filter { "u:${st.serviceId}:${it.id}" !in hidden }
            item(key = "head" + st.serviceId) {
                if (states.size > 1) SectionHeader(svc?.name ?: "Usenet")
                Row(Modifier.fillMaxWidth().glass().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("↓ ${Fmt.speed(st.speed)}", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(
                            listOfNotNull(if (st.paused) "Paused" else "Running", st.limit.ifBlank { null }?.let { "limit $it" }, "${queue.size} waiting").joinToString(" · "),
                            color = if (st.paused) Palette.Amber else Palette.Dim, fontSize = 13.sp
                        )
                    }
                    IconButton(onClick = { limitFor = st.serviceId }) { Icon(Icons.Rounded.Speed, "Speed limit", tint = if (st.limit.isNotBlank()) Palette.Amber else Palette.Dim) }
                    IconButton(onClick = {
                        vm.usenetAct(st.serviceId, done(if (st.paused) "Resumed" else "Paused")) { if (st.paused) it.resumeAll() else it.pauseAll() }
                    }) { Icon(if (st.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (st.paused) "Resume all" else "Pause all", tint = Palette.Text) }
                }
                Spacer(Modifier.height(10.dp))
                if (queue.isEmpty()) Text("Nothing in the queue.", color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            items(queue, key = { "u" + st.serviceId + it.id }) { q ->
                Swipeable(
                    onRight = { vm.usenetAct(q.serviceId, done(if (q.paused) "Resumed" else "Paused")) { if (q.paused) it.resume(q.id) else it.pause(q.id) } },
                    onLeft = { removing = q },
                    rightIcon = if (q.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    Column(Modifier.fillMaxWidth().glass().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 12.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).padding(top = 4.dp)) {
                                Text(q.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(q.status, q.category.ifBlank { null }, Fmt.bytes(q.size)).joinToString(" · "), color = Palette.Dim, fontSize = 12.sp)
                            }
                            IconButton(onClick = {
                                vm.usenetAct(q.serviceId, done(if (q.paused) "Resumed" else "Paused")) { if (q.paused) it.resume(q.id) else it.pause(q.id) }
                            }) { Icon(if (q.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, tint = Palette.Text) }
                            IconButton(onClick = { removing = q }) { Icon(Icons.Rounded.Delete, "Remove", tint = Palette.Faint) }
                        }
                        Column(Modifier.padding(end = 10.dp)) {
                            Progress(q.progress, Modifier.padding(top = 6.dp))
                            Row(Modifier.padding(top = 6.dp)) {
                                Text("${(q.progress * 100).toInt()}% · ${Fmt.bytes(q.size - q.left)} of ${Fmt.bytes(q.size)}", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                if (q.etaSec > 0) Text(Fmt.eta(q.etaSec), color = Palette.Faint, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            if (st.history.isNotEmpty()) item(key = "hist" + st.serviceId) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("Finished", Modifier.weight(1f))
                    Text("Clear", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.press {
                        vm.usenetAct(st.serviceId, done("History cleared")) { it.clearHistory() }
                    }.padding(8.dp))
                }
                RowList(st.history.take(15).map { h ->
                    Triple(h.name, listOfNotNull(if (h.ok) "Done" else "Failed", h.message.ifBlank { null }, h.category.ifBlank { null }).joinToString(" · "),
                        listOfNotNull(Fmt.bytes(h.size), h.at.takeIf { it > 0 }?.let { Fmt.ago(Instant.ofEpochSecond(it)) }).joinToString(" · "))
                })
            }
        }
    }

    limitFor?.let { id ->
        val svc = services.firstOrNull { it.id == id }
        val c = svc?.let { UsenetClient.of(it) }
        if (c != null) AlertDialog(
            onDismissRequest = { limitFor = null },
            title = { Text("Speed limit") },
            text = {
                Column {
                    c.limits.forEachIndexed { i, l ->
                        Text(l, color = Palette.Text, fontSize = 16.sp, modifier = Modifier.fillMaxWidth().press {
                            limitFor = null
                            vm.usenetAct(id, done(if (i == 0) "No limit" else "Limited to $l")) { it.setLimit(i) }
                        }.padding(vertical = 12.dp))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { limitFor = null }) { Text("Cancel") } }
        )
    }

    removing?.let { q ->
        var files by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove this download?") },
            text = {
                Column {
                    Text(q.name, color = Palette.Dim, fontSize = 14.sp, maxLines = 3)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.press { files = !files }) {
                        Checkbox(files, { files = it })
                        Text("Also delete what's downloaded so far")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    val del = files
                    Undo.later("Removed ${q.name.take(40)}", setOf("u:${q.serviceId}:${q.id}"), done = { err -> if (err != null) toast(ctx, err) }) {
                        val svc = com.wellsey.rudder.data.ServiceStore.get(q.serviceId) ?: return@later null
                        runCatching { UsenetClient.of(svc)?.delete(listOf(q.id), del) }.exceptionOrNull()?.let { Http.friendly(it) }
                    }
                }) { Text("Remove", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}

// ---------- Music (Lidarr) ----------

private enum class MFilter(val label: String) { All("All"), Missing("Missing"), Unmonitored("Auto-download off") }

@Composable
fun MusicScreen(vm: RudderViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val artists by vm.artists.collectAsState()
    val services by vm.services.collectAsState()
    val lid = services.filter { it.type == ServiceType.LIDARR }
    var query by remember { mutableStateOf("") }
    var filter by rememberEnumPref("music.filter", MFilter.All)
    var open by remember { mutableStateOf<Artist?>(null) }
    var adding by remember { mutableStateOf(false) }
    var quickA by remember { mutableStateOf<Artist?>(null) }
    LaunchedEffect(Unit) { vm.refreshMusic() }
    val missing = rememberLoad(lid.map { it.id }) { lid.flatMap { s -> runCatching { LidarrClient(s).missing().map { s to it } }.getOrDefault(emptyList()) } }
    val queue = rememberLoad(lid.map { it.id }, everyMs = 10_000) { lid.flatMap { s -> runCatching { LidarrClient(s).queue() }.getOrDefault(emptyList()) } }

    val shown = remember(artists, query, filter) {
        artists.filter { query.isBlank() || it.name.contains(query, true) }.filter {
            when (filter) {
                MFilter.All -> true
                MFilter.Missing -> it.monitored && !it.complete
                MFilter.Unmonitored -> !it.monitored
            }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp), modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = BottomBarSpace),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScreenTitle("Music", "${artists.size} artists · ${artists.sumOf { it.haveTracks }} tracks", Modifier.weight(1f))
                    if (lid.isNotEmpty()) IconButton(onClick = { adding = true }) { Icon(Icons.Rounded.Add, "Add an artist", tint = Palette.Accent) }
                }
                if (lid.isEmpty()) {
                    MascotEmpty(ServiceType.LIDARR, "No Lidarr yet", "Add Lidarr in Settings to see your music here.")
                    return@Column
                }
                val q = queue.data.orEmpty()
                if (q.isNotEmpty()) {
                    SectionHeader("Downloading")
                    Column(Modifier.fillMaxWidth().glass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        q.take(5).forEach { d ->
                            Column {
                                Text("${d.title} · ${d.detail}", color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Progress(d.progress, Modifier.padding(top = 4.dp))
                                Text(listOf(d.status, Fmt.timeLeft(d.timeLeft)).filter { it.isNotBlank() }.joinToString(" · "), color = Palette.Faint, fontSize = 12.sp)
                            }
                        }
                    }
                }
                val m = missing.data.orEmpty()
                if (m.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader("Missing albums · ${m.size}", Modifier.weight(1f))
                        Text("Search all", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.press {
                            m.groupBy { it.first.id }.forEach { (_, list) ->
                                vm.viewModelScopeLaunch(ctx, "Searching for ${list.size} albums") { LidarrClient(list.first().first).searchAlbums(list.map { it.second.id }) }
                            }
                        }.padding(8.dp))
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(m.take(20)) { (s, a) ->
                            Column(Modifier.width(104.dp).press {
                                vm.viewModelScopeLaunch(ctx, "Searching for ${a.title}") { LidarrClient(s).searchAlbums(listOf(a.id)) }
                            }) {
                                Poster(a.image, Modifier.width(104.dp).height(104.dp))
                                Text(a.title, color = Palette.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                                Text(a.artist, color = Palette.Dim, fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }
                    Text("Tap an album to search for it.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
                SectionHeader("Artists")
                SearchField(query, { query = it }, "Search your artists")
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MFilter.entries.forEach { f -> Pill(f.label, filter == f) { filter = f } }
                }
            }
        }
        items(shown.size, key = { shown[it].key }) { i ->
            val a = shown[i]
            Column(Modifier.pressLong(onLongClick = { quickA = a }) { open = a }) {
                Box {
                    Poster(a.image, Modifier.fillMaxWidth().aspectRatio(1f))
                    if (!a.monitored || (a.monitored && !a.complete && a.tracks > 0)) Text(
                        if (!a.monitored) "Auto-download off" else "${a.tracks - a.haveTracks} missing", color = Color.White, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(11.sp),
                        modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(50)).background(if (!a.monitored) Color(0xCC444C5C) else Palette.Red.copy(alpha = 0.9f)).padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                }
                if (a.tracks > 0) Progress(a.haveTracks.toFloat() / a.tracks, Modifier.padding(top = 6.dp), if (a.complete) Palette.Green else Palette.Accent)
                Text(a.name, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                Text("${a.albums} albums", color = Palette.Dim, fontSize = 12.sp)
            }
        }
    }

    open?.let { a ->
        ArtistPage(vm, a, nav) { open = null }
    }
    if (adding) AddArtistDialog(vm, lid.first()) { adding = false }
    quickA?.let { a ->
        val svc = com.wellsey.rudder.data.ServiceStore.get(a.serviceId)
        if (svc != null) com.wellsey.rudder.ui.components.QuickActions(a.name, "${a.haveTracks} of ${a.tracks} tracks", listOf(
            com.wellsey.rudder.ui.components.QuickAction("Open") { open = a },
            com.wellsey.rudder.ui.components.QuickAction("Search for missing albums") { vm.viewModelScopeLaunch(ctx, "Searching for ${a.name}") { LidarrClient(svc).searchArtist(a.id) } },
            com.wellsey.rudder.ui.components.QuickAction(if (a.monitored) "Stop auto-downloading" else "Auto-download new albums") {
                vm.viewModelScopeLaunch(ctx, if (a.monitored) "Won't download ${a.name} any more" else "Will download ${a.name}") { LidarrClient(svc).setArtistMonitored(a.id, !a.monitored); vm.refreshMusic() }
            },
        )) { quickA = null }
    }
}

/** Runs [block] in the background and toasts [ok] or the error. */
fun RudderViewModel.viewModelScopeLaunch(ctx: android.content.Context, ok: String, block: suspend () -> Unit) {
    kotlinx.coroutines.MainScope().launch {
        val err = try {
            block()
            null
        } catch (e: Exception) {
            Http.friendly(e)
        }
        if (err == null) Buzz.ok() else Buzz.error()
        toast(ctx, err ?: ok)
    }
}

@Composable
private fun ArtistPage(vm: RudderViewModel, a: Artist, nav: Nav, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val svc = com.wellsey.rudder.data.ServiceStore.get(a.serviceId) ?: return
    val c = remember(a.key) { LidarrClient(svc) }
    var tick by remember { mutableIntStateOf(0) }
    val albums = rememberLoad(a.key to tick) { c.albums(a.id) }
    BackHandler(onBack = onBack)
    com.wellsey.rudder.ui.components.GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Row {
                    Poster(a.image, Modifier.width(110.dp).height(110.dp))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(a.name, color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(listOf(a.genres, a.status.replaceFirstChar { it.uppercase() }).filter { it.isNotBlank() }.joinToString(" · "), color = Palette.Dim, fontSize = 13.sp, maxLines = 2)
                        Text("${a.haveTracks} of ${a.tracks} tracks · ${Fmt.bytes(a.size)}", color = Palette.Faint, fontSize = 12.sp)
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (a.monitored) "Auto-download on" else "Auto-download off", a.monitored) {
                        vm.viewModelScopeLaunch(ctx, if (a.monitored) "Auto-download off" else "Auto-download on") { c.setArtistMonitored(a.id, !a.monitored); vm.refreshMusic() }
                    }
                    Pill("Search missing", false) { vm.viewModelScopeLaunch(ctx, "Searching for ${a.name}") { c.searchArtist(a.id) } }
                }
                if (a.overview.isNotBlank()) Text(a.overview, color = Palette.Dim, fontSize = 14.sp, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 12.dp))
                SectionHeader("Albums")
                albums.error?.let { Hint(it) }
                if (albums.data == null && albums.error == null) Hint("Loading…")
            }
            items(albums.data.orEmpty(), key = { it.id }) { al ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Poster(al.image, Modifier.width(56.dp).height(56.dp), corner = 8.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(al.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(al.type.ifBlank { null }, al.released?.let { Fmt.localDate(it).year.toString() }, "${al.haveTracks}/${al.tracks} tracks").joinToString(" · "),
                            color = if (al.monitored && !al.complete && al.tracks > 0) Palette.Amber else Palette.Dim, fontSize = 12.sp
                        )
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(if (al.monitored) "Auto-download on" else "Auto-download off", color = if (al.monitored) Palette.Accent else Palette.Faint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.press { vm.viewModelScopeLaunch(ctx, if (al.monitored) "Auto-download off" else "Auto-download on") { c.setAlbumMonitored(listOf(al.id), !al.monitored); tick++ } })
                            Text("Search", color = Palette.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.press { vm.viewModelScopeLaunch(ctx, "Searching for ${al.title}") { c.searchAlbums(listOf(al.id)) } })
                            Text("Choose release", color = Palette.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.press { nav.open(Route.Releases(a.serviceId, "albumId=${al.id}", a.name, al.title)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddArtistDialog(vm: RudderViewModel, s: ServiceConfig, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val c = remember { LidarrClient(s) }
    var q by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    val found = rememberLoad(term) { if (term.isBlank()) emptyList() else c.lookup(term) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add an artist") },
        text = {
            Column {
                SearchField(q, { q = it }, "Artist name", onSearch = { term = q.trim() })
                if (term.isNotBlank() && found.data == null && found.error == null) Text("Searching…", color = Palette.Dim, modifier = Modifier.padding(top = 10.dp))
                found.error?.let { Text(it, color = Palette.Red, modifier = Modifier.padding(top = 10.dp)) }
                LazyColumn(Modifier.height(320.dp).padding(top = 8.dp)) {
                    items(found.data.orEmpty()) { o ->
                        val inLib = o.optInt("id") > 0
                        Row(Modifier.fillMaxWidth().press(enabled = !inLib) {
                            onClose()
                            vm.viewModelScopeLaunch(ctx, "Added ${o.optString("artistName")} and searching") { c.add(o); vm.refreshMusic() }
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Poster(c.lookupImage(o), Modifier.size(44.dp), corner = 8.dp)
                            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(o.optString("artistName"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(if (inLib) "Already in your library" else o.optString("disambiguation").ifBlank { o.optString("artistType") }, fontSize = 12.sp, color = Palette.Dim, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { term = q.trim() }) { Text("Search") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
