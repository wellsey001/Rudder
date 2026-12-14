package com.wellsey.rudder.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.wellsey.rudder.R
import com.wellsey.rudder.data.CalItem
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.LocalOpenSearch
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.TabletPrefs
import com.wellsey.rudder.ui.components.TileSize
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How a mascot looks right now, from its service's state. */
private enum class Mood { Ok, Busy, Alarm, Sleep }

private data class Placed(val s: ServiceConfig, val size: TileSize, val col: Int, val row: Int)

/** First-fit packing of tiles into a grid [cols] wide, in your chosen order. */
private fun pack(tiles: List<Pair<ServiceConfig, TileSize>>, cols: Int): Pair<List<Placed>, Int> {
    val grid = mutableListOf<BooleanArray>()
    fun free(r: Int, c: Int, w: Int, h: Int): Boolean {
        if (c + w > cols) return false
        for (y in r until r + h) {
            while (grid.size <= y) grid += BooleanArray(cols)
            for (x in c until c + w) if (grid[y][x]) return false
        }
        return true
    }
    val out = mutableListOf<Placed>()
    tiles.forEach { (s, size) ->
        val w = size.cols.coerceAtMost(cols)
        val h = size.rows
        var r = 0
        while (true) {
            val c = (0..cols - w).firstOrNull { free(r, it, w, h) }
            if (c != null) {
                for (y in r until r + h) for (x in c until c + w) grid[y][x] = true
                out += Placed(s, size, c, r)
                break
            }
            r++
        }
    }
    return out to grid.size
}

/**
 * The tablet Home: every service as a tile with its mascot and live numbers, packed into a grid that fills
 * the screen. Each tile refreshes on its own timer while the screen's on. A ribbon underneath shows who's
 * watching and what's coming this week.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabletHome(vm: RudderViewModel, nav: Nav) {
    val services by vm.services.collectAsState()
    val hidden by HomeCards.hidden.collectAsState()
    val order by HomeCards.order.collectAsState()
    val loading by vm.loading.collectAsState()
    val status by vm.status.collectAsState()
    val rev by TabletPrefs.rev.collectAsState()
    var editing by remember { mutableStateOf(false) }
    val shown = HomeCards.sorted(services, order).filter { it.id !in hidden }
    val firstTorrent = shown.firstOrNull { it.type.isTorrent }?.id
    val openSearch = LocalOpenSearch.current

    PullToRefreshBox(isRefreshing = loading, onRefresh = { vm.refreshAll() }, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 28.dp, vertical = 18.dp)) {
            // Top bar
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.mascot_rudder), "Cap'n Rudd", Modifier.size(52.dp))
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(greeting(), color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    val down = shown.count { status[it.id]?.online == false }
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)) + " · " +
                            if (down == 0) "everything's running" else "$down ${if (down == 1) "service isn't" else "services aren't"} answering",
                        color = if (down == 0) Palette.Dim else Palette.Amber, fontSize = 14.sp
                    )
                }
                Row(
                    Modifier.padding(end = 10.dp).height(48.dp).press { editing = !editing }
                        .then(if (editing) Modifier.glass(RoundedCornerShape(14.dp), Palette.Accent) else Modifier.glass(RoundedCornerShape(14.dp)))
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Dashboard, null, tint = if (editing) Palette.OnAccent else Palette.Text, modifier = Modifier.size(20.dp))
                    Text(if (editing) "Done" else "Edit layout", color = if (editing) Palette.OnAccent else Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                }
                // Full screen: hides the tab bar and Android's own bars; tap again (or Back) to leave.
                val full by TabletPrefs.fullscreen.collectAsState()
                Box(Modifier.padding(end = 10.dp).size(48.dp).press { TabletPrefs.setFullscreen(!full) }.glass(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (full) "Leave full screen" else "Full screen", tint = Palette.Text)
                }
                Box(Modifier.size(48.dp).press { openSearch?.invoke() }.glass(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Search, "Search everything", tint = Palette.Text)
                }
                Spacer(Modifier.width(10.dp))
                NotificationBell(nav)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(48.dp).press { nav.open(Route.Settings) }.glass(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Settings, "Settings", tint = Palette.Text)
                }
            }
            if (editing) {
                Text(
                    "Choose each tile's size and how often it refreshes. The arrows move a tile; the eye hides it.",
                    color = Palette.Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)
                )
                val gone = services.filter { it.id in hidden }
                if (gone.isNotEmpty()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Hidden:", color = Palette.Dim, fontSize = 13.sp)
                    gone.forEach { g -> com.wellsey.rudder.ui.components.Pill("+ ${g.name}", false) { HomeCards.setShown(g.id, true) } }
                }
            }
            Spacer(Modifier.height(16.dp))

            // The grid
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val cols = if (maxWidth >= 1100.dp) 4 else if (maxWidth >= 700.dp) 3 else 2
                val gap = 14.dp
                val rowH = 176.dp
                val colW = (maxWidth - gap * (cols - 1)) / cols
                val (placed, rows) = remember(shown, cols, rev, firstTorrent) {
                    pack(shown.map { it to TabletPrefs.size(it, it.id == firstTorrent) }, cols)
                }
                Box(Modifier.fillMaxWidth().height(rowH * rows + gap * (rows - 1).coerceAtLeast(0))) {
                    placed.forEach { p ->
                        val w = p.size.cols.coerceAtMost(cols)
                        Box(
                            Modifier.offset(x = (colW + gap) * p.col, y = (rowH + gap) * p.row)
                                .size(colW * w + gap * (w - 1), rowH * p.size.rows + gap * (p.size.rows - 1))
                        ) {
                            ServiceTile(vm, nav, p.s, p.size, editing, shown)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            NowAndNext(vm, nav)
            val fullNow by TabletPrefs.fullscreen.collectAsState()
            Spacer(Modifier.height(if (fullNow) 24.dp else 90.dp))
        }
    }
}

private fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Morning"
    in 12..17 -> "Afternoon"
    else -> "Tonight"
}

@Composable
private fun ServiceTile(vm: RudderViewModel, nav: Nav, s: ServiceConfig, size: TileSize, editing: Boolean, shown: List<ServiceConfig>) {
    val card = cardFor(vm, s)
    val torrents by vm.torrents.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val summaries by vm.summaries.collectAsState()
    val rev by TabletPrefs.rev.collectAsState()
    val secs = remember(s.id, rev) { TabletPrefs.refresh(s) }

    // This tile's own timer, only while Rudder is on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(s.id, secs) {
        if (secs <= 0) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(secs * 1000L)
                runCatching { vm.refreshService(s) }
            }
        }
    }

    val busy = when (s.type) {
        ServiceType.QBITTORRENT, ServiceType.TRANSMISSION, ServiceType.DELUGE -> torrents.any { it.serviceId == s.id && it.group == "Downloading" && it.dlSpeed > 0 }
        ServiceType.SABNZBD, ServiceType.NZBGET -> usenet.firstOrNull { it.serviceId == s.id }?.let { it.speed > 0 } == true
        ServiceType.JELLYFIN -> jellyfin?.sessions?.any { it.playing != null && !it.paused } == true
        ServiceType.PLEX, ServiceType.EMBY, ServiceType.TAUTULLI -> (summaries[s.id]?.big?.toIntOrNull() ?: 0) > 0
        else -> false
    }
    val mood = when { card.bad -> Mood.Sleep; card.warn -> Mood.Alarm; busy -> Mood.Busy; else -> Mood.Ok }
    val big = size != TileSize.Small

    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))
            .then(if (mood == Mood.Alarm) Modifier.border(BorderStroke(2.dp, Palette.Red), RoundedCornerShape(22.dp)) else Modifier)
            .press(enabled = !editing) { nav.tab(destination(s.type)) }
            .glass(RoundedCornerShape(22.dp))
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp).graphicsLayer { alpha = if (mood == Mood.Sleep) 0.62f else 1f }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoodMascot(s.type, mood, if (big) 64.dp else 76.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, color = Palette.Text, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Box(Modifier.padding(start = 8.dp).size(9.dp).clip(CircleShape).background(moodColour(mood)))
                    }
                    Text("${mascotName(s.type)} · ${moodText(mood)}", color = Palette.Faint, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                        Text(card.big, color = Palette.Text, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, maxLines = 1)
                        if (card.label.isNotBlank()) Text(" ${card.label}", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 3.dp))
                    }
                    Text(card.line, color = if (card.warn || card.bad) Palette.Amber else Palette.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (big && !editing) {
                Spacer(Modifier.height(10.dp))
                TileBody(vm, nav, s, size)
            }
        }
        if (editing) TileEditor(s, size, Modifier.align(Alignment.BottomCenter), shown)
    }
}

@Composable
private fun moodColour(m: Mood) = when (m) { Mood.Ok -> Palette.Green; Mood.Busy -> Palette.Accent; Mood.Alarm -> Palette.Red; Mood.Sleep -> Palette.Faint }
private fun moodText(m: Mood) = when (m) { Mood.Ok -> "all good"; Mood.Busy -> "working"; Mood.Alarm -> "needs a look"; Mood.Sleep -> "not answering" }

/** The mascot, acting out the mood: bobbing while working, waving for attention, dozing when unreachable. */
@Composable
private fun MoodMascot(t: ServiceType, mood: Mood, size: Dp) {
    val anim = rememberInfiniteTransition(label = "mood")
    val bob by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart), label = "bob")
    var wave by remember { mutableIntStateOf(0) }
    LaunchedEffect(mood) {
        if (mood != Mood.Alarm) return@LaunchedEffect
        while (true) {
            wave++
            delay(5000)
        }
    }
    Box(Modifier.size(size)) {
        Box(Modifier.graphicsLayer {
            if (mood == Mood.Busy) translationY = -kotlin.math.sin(bob * 6.2832f) * 5f * density
        }) { Mascot(t, size, wave = wave) }
        if (mood == Mood.Alarm) Box(
            Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Palette.Red), contentAlignment = Alignment.Center
        ) { Text("!", color = Color(0xFF2A0A0A), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp) }
        if (mood == Mood.Sleep) Text(
            "z", color = Palette.Dim, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.TopEnd).graphicsLayer {
                alpha = kotlin.math.sin(bob * 3.1416f)
                translationX = bob * 8f * density
                translationY = -bob * 12f * density
            }
        )
    }
}

/** What a wide, tall or large tile shows under its header. */
@Composable
private fun TileBody(vm: RudderViewModel, nav: Nav, s: ServiceConfig, size: TileSize) {
    val calendar by vm.calendar.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val transfer by vm.transfer.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val requests by vm.requests.collectAsState()
    val room = if (size.rows >= 2) 5 else 1 // rough count of list lines that fit
    when (s.type) {
        ServiceType.SONARR, ServiceType.RADARR -> {
            val soon = calendar.filter { it.serviceId == s.id && it.date.isAfter(Instant.now().minus(Duration.ofHours(12))) }
            val n = if (size.cols >= 2) (if (size.rows >= 2) 6 else 3) else room
            if (soon.isEmpty()) Text("Nothing coming up this week.", color = Palette.Faint, fontSize = 13.sp)
            else if (size.cols >= 2) {
                soon.take(n).chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        rowItems.forEach { c -> UpNext(c, nav, Modifier.weight(1f)) }
                        repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            } else soon.take(n).forEach { c -> UpNext(c, nav, Modifier.fillMaxWidth().padding(bottom = 8.dp)) }
        }
        ServiceType.QBITTORRENT, ServiceType.TRANSMISSION, ServiceType.DELUGE -> {
            val mine = torrents.filter { it.serviceId == s.id && it.progress < 1f }.sortedByDescending { it.dlSpeed }
            if (mine.isEmpty()) Text("Nothing downloading.", color = Palette.Faint, fontSize = 13.sp)
            mine.take(if (size.rows >= 2) 6 else 2).forEach { t -> ProgressLine(t.name, t.progress, Fmt.speed(t.dlSpeed)) }
            if (s.type == ServiceType.QBITTORRENT) transfer?.let { tr ->
                Text("Down ${Fmt.speed(tr.dlSpeed)} · Up ${Fmt.speed(tr.upSpeed)}", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        ServiceType.SABNZBD, ServiceType.NZBGET -> {
            val q = usenet.firstOrNull { it.serviceId == s.id }?.queue.orEmpty()
            if (q.isEmpty()) Text("Nothing in the queue.", color = Palette.Faint, fontSize = 13.sp)
            q.take(if (size.rows >= 2) 6 else 2).forEach { u -> ProgressLine(u.name, u.progress, Fmt.bytes(u.left) + " left") }
        }
        ServiceType.JELLYFIN -> {
            val playing = jellyfin?.sessions?.filter { it.playing != null }.orEmpty()
            if (playing.isEmpty()) Text("Nobody's watching right now.", color = Palette.Faint, fontSize = 13.sp)
            playing.take(if (size.rows >= 2) 4 else 2).forEach { j ->
                val p = j.playing!!
                ProgressLine("${j.user} · ${p.series ?: p.name}", if (j.runtime > 0) (j.position.toFloat() / j.runtime).coerceIn(0f, 1f) else 0f, if (j.paused) "Paused" else j.device, Palette.Green)
            }
        }
        ServiceType.SEERR -> {
            val waiting = requests.filter { it.serviceId == s.id && it.pending }
            if (waiting.isEmpty()) Text("No requests waiting.", color = Palette.Faint, fontSize = 13.sp)
            waiting.take(if (size.rows >= 2) 6 else 2).forEach { r ->
                Text("${r.title} · from ${r.requestedBy}", color = Palette.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        else -> {}
    }
}

@Composable
private fun UpNext(c: CalItem, nav: Nav, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Wash.copy(alpha = 0.06f))
            .press { nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Poster(c.poster, Modifier.width(30.dp).height(44.dp), corner = 6.dp)
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(c.title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (c.kind == Kind.TV) c.detail.substringBefore(" · ") + " · " else "") + Fmt.day(Fmt.localDate(c.date)),
                color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (c.hasFile) Text("Got it", color = Palette.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ProgressLine(name: String, progress: Float, right: String, colour: Color = Palette.Accent) {
    Column(Modifier.fillMaxWidth().padding(bottom = 9.dp)) {
        Row {
            Text(name, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(right, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
        }
        Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Wash.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(colour))
        }
    }
}

/** The controls a tile shows in Edit layout: size, timer, move and hide. */
@Composable
private fun TileEditor(s: ServiceConfig, size: TileSize, modifier: Modifier, shown: List<ServiceConfig>) {
    val rev by TabletPrefs.rev.collectAsState()
    val secs = remember(s.id, rev) { TabletPrefs.refresh(s) }
    var timerMenu by remember { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().background(Color(0xE60E1A2B)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TileSize.entries.forEach { z ->
                com.wellsey.rudder.ui.components.Pill(z.label, z == size) { TabletPrefs.setSize(s.id, z) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                com.wellsey.rudder.ui.components.Pill("Refresh: ${TabletPrefs.refreshLabel(secs)}", false) { timerMenu = true }
                DropdownMenu(expanded = timerMenu, onDismissRequest = { timerMenu = false }) {
                    TabletPrefs.refreshChoices.forEach { (v, label) ->
                        DropdownMenuItem(
                            text = { Text(if (v == TabletPrefs.defaultRefresh(s.type)) "$label (usual)" else label) },
                            onClick = { TabletPrefs.setRefresh(s.id, v); timerMenu = false }
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            com.wellsey.rudder.ui.components.IconButton(onClick = { HomeCards.move(shown, s.id, -1); TabletPrefs.setSize(s.id, size) }) {
                Icon(Icons.Rounded.ChevronLeft, "Move earlier", tint = Palette.Text)
            }
            com.wellsey.rudder.ui.components.IconButton(onClick = { HomeCards.move(shown, s.id, 1); TabletPrefs.setSize(s.id, size) }) {
                Icon(Icons.Rounded.ChevronRight, "Move later", tint = Palette.Text)
            }
            com.wellsey.rudder.ui.components.IconButton(onClick = { HomeCards.setShown(s.id, false) }) {
                Icon(Icons.Rounded.VisibilityOff, "Hide ${s.name}", tint = Palette.Dim)
            }
        }
    }
}

/** Under the grid: who's watching right now, and this week's releases as banners. */
@Composable
private fun NowAndNext(vm: RudderViewModel, nav: Nav) {
    val jellyfin by vm.jellyfin.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val playing = jellyfin?.sessions?.filter { it.playing != null }.orEmpty()
    val now = Instant.now()
    val week = calendar.filter { it.date.isAfter(now.minus(Duration.ofHours(12))) && it.date.isBefore(now.plus(Duration.ofDays(7))) }
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        if (playing.isNotEmpty()) Column(Modifier.width(420.dp)) {
            Text("Watching now", color = Palette.Dim, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                playing.take(2).forEach { j ->
                    val p = j.playing!!
                    Row(Modifier.weight(1f).glass(RoundedCornerShape(16.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Poster(p.image, Modifier.width(40.dp).height(56.dp), corner = 7.dp)
                        Column(Modifier.padding(start = 10.dp).weight(1f)) {
                            Text("${j.user} · ${j.device}", color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(p.series ?: p.name, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Palette.Wash.copy(alpha = 0.12f))) {
                                Box(Modifier.fillMaxWidth(if (j.runtime > 0) (j.position.toFloat() / j.runtime).coerceIn(0f, 1f) else 0f).height(4.dp).background(Palette.Green))
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text("This week", color = Palette.Dim, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
            if (week.isEmpty()) Text("Nothing coming out in the next seven days.", color = Palette.Faint, fontSize = 13.sp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(week, key = { "t" + it.serviceId + it.mediaId + it.detail + it.date }) { c -> WeekBanner(c, nav) }
            }
        }
    }
}

@Composable
private fun WeekBanner(c: CalItem, nav: Nav) {
    Box(
        Modifier.width(300.dp).height(96.dp).clip(RoundedCornerShape(18.dp))
            .press { if (c.kind == Kind.MUSIC) nav.tab(Tab.Music) else nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) }
            .background(Palette.Wash.copy(alpha = 0.08f))
    ) {
        if (c.banner != null) coil.compose.AsyncImage(c.banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color(0xE60E111A), 0.55f to Color(0x990E111A), 1f to Color(0x1A0E111A))))
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
            Text(c.title, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (c.kind) { Kind.TV -> "${c.detail.substringBefore(" · ")} · ${Fmt.day(Fmt.localDate(c.date))} ${Fmt.time(c.date)}"; Kind.MUSIC -> "Album · ${c.detail}"; Kind.MOVIE -> "Film · ${Fmt.day(Fmt.localDate(c.date))}" },
                color = Color(0xFFD3DAE6), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (c.hasFile) Text("Got it", color = Palette.Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}
