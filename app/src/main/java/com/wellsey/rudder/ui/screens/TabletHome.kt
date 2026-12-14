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
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How a mascot looks right now, from its service's state. */
private enum class Mood { Ok, Busy, Ask, Alarm, Sleep }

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
    val fullscreen by TabletPrefs.fullscreen.collectAsState()
    val attn = attention(vm, nav, shown)
    androidx.compose.runtime.CompositionLocalProvider(LocalTabletScale provides if (fullscreen) 1.12f else 1f) {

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
            GlanceStrip(vm)
            if (!editing) AttentionBar(attn)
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
                            ServiceTile(vm, nav, p.s, p.size, editing, shown, attn)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            NowAndNext(vm, nav)
            Spacer(Modifier.height(if (fullscreen) 24.dp else 90.dp))
        }
    }
    }
}

private fun greeting(): String = when (java.time.LocalTime.now().hour) {
    in 5..11 -> "Morning"
    in 12..17 -> "Afternoon"
    else -> "Tonight"
}

/** Text a little bigger in full screen, so it reads from across the room. */
val LocalTabletScale = androidx.compose.runtime.compositionLocalOf { 1f }

@Composable
private fun tsp(v: Int) = (v * LocalTabletScale.current).sp

/** What needs you, worked out from what Rudder already knows. Ask = waiting on you, Alarm = something's wrong, News = just happened. */
private enum class Level { Ask, Alarm, News }

private data class Attn(val s: ServiceConfig, val level: Level, val text: String, val action: String, val go: () -> Unit)

/** Who started watching recently (Jellyfin), remembered for a few minutes so it stands out. */
private object JustStarted {
    val firstSeen = HashMap<String, Long>()
}

@Composable
private fun attention(vm: RudderViewModel, nav: Nav, shown: List<ServiceConfig>): List<Attn> {
    val status by vm.status.collectAsState()
    val requests by vm.requests.collectAsState()
    val indexers by vm.indexers.collectAsState()
    val unraid by vm.unraid.collectAsState()
    val queue by vm.queue.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val out = mutableListOf<Attn>()
    shown.forEach { s ->
        val go = { nav.tab(destination(s.type)) }
        if (status[s.id]?.online == false) {
            out += Attn(s, Level.Alarm, "${s.name} isn't answering. ${status[s.id]?.error ?: ""}".trim(), "Open", go)
            return@forEach
        }
        when (s.type) {
            ServiceType.SEERR -> {
                val waiting = requests.filter { it.serviceId == s.id && it.pending }
                if (waiting.isNotEmpty()) out += Attn(
                    s, Level.Ask,
                    "${waiting.size} ${if (waiting.size == 1) "request is" else "requests are"} waiting for you to approve: " +
                        waiting.take(3).joinToString(", ") { "${it.title} (${it.requestedBy})" } + if (waiting.size > 3) "…" else "",
                    "Review", go
                )
            }
            ServiceType.PROWLARR -> indexers?.filter { it.troubled }?.takeIf { it.isNotEmpty() }?.let { bad ->
                out += Attn(s, Level.Alarm, "${bad.joinToString { it.name }} ${if (bad.size == 1) "is" else "are"} failing searches", "Check", go)
            }
            ServiceType.UNRAID -> unraid?.let { u ->
                val sick = u.disks.filter { !it.healthy || it.errors > 0 }
                if (!u.started) out += Attn(s, Level.Alarm, "The array is stopped", "Open", go)
                if (sick.isNotEmpty()) out += Attn(s, Level.Alarm, "${sick.joinToString { it.name }} ${if (sick.size == 1) "needs" else "need"} a look", "Open", go)
                val hot = u.disks.mapNotNull { d -> d.temp?.takeIf { it >= 50 }?.let { d.name to it } }
                if (hot.isNotEmpty()) out += Attn(s, Level.Alarm, "Running hot: " + hot.joinToString { "${it.first} ${it.second}°C" }, "Open", go)
            }
            ServiceType.SONARR, ServiceType.RADARR -> {
                val stuck = queue.filter { it.serviceId == s.id && it.problem != null }
                if (stuck.isNotEmpty()) out += Attn(
                    s, Level.Ask,
                    "${stuck.size} ${if (stuck.size == 1) "download needs" else "downloads need"} a hand: ${stuck.first().title}" + if (stuck.size > 1) " and more" else "",
                    "Fix", { nav.tab(Tab.Downloads) }
                )
            }
            ServiceType.JELLYFIN -> {
                val now = System.currentTimeMillis()
                jellyfin?.sessions?.filter { it.playing != null }?.forEach { j ->
                    val key = "${j.user}:${j.playing!!.id}"
                    val first = JustStarted.firstSeen.getOrPut(key) { now }
                    if (now - first < 3 * 60_000) out += Attn(
                        s, Level.News,
                        "${j.user} started watching ${j.playing.series?.let { "$it · ${j.playing.name}" } ?: j.playing.name} on ${j.device}",
                        "See", go
                    )
                }
            }
            else -> {}
        }
    }
    return out.sortedBy { it.level.ordinal }
}

@Composable
private fun levelColour(l: Level) = when (l) { Level.Ask -> Palette.Amber; Level.Alarm -> Palette.Red; Level.News -> Palette.Green }

/** The "needs you" strip at the top of the dashboard: one clear line per thing, with a button. */
@Composable
private fun AttentionBar(items: List<Attn>) {
    if (items.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.take(4).forEach { a ->
            val c = levelColour(a.level)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.copy(alpha = 0.14f))
                    .border(BorderStroke(1.dp, c.copy(alpha = 0.5f)), RoundedCornerShape(16.dp))
                    .press { a.go() }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Mascot(a.s.type, 40.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(
                        when (a.level) { Level.Ask -> "Waiting for you"; Level.Alarm -> "Needs a look"; Level.News -> "Just now" } + " · ${a.s.name}",
                        color = c, fontSize = tsp(12), fontWeight = FontWeight.Bold
                    )
                    Text(a.text, color = Palette.Text, fontSize = tsp(16), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    a.action, color = Color(0xFF14110A), fontWeight = FontWeight.Bold, fontSize = tsp(14),
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c).padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
        if (items.size > 4) Text("and ${items.size - 4} more", color = Palette.Dim, fontSize = tsp(13))
    }
}

/** One line of live totals across everything, for a glance from the sofa. */
@Composable
private fun GlanceStrip(vm: RudderViewModel) {
    val transfer by vm.transfer.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val unraid by vm.unraid.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val down = (transfer?.dlSpeed ?: 0L) + torrents.filter { it.serviceId != torrents.firstOrNull()?.serviceId }.sumOf { it.dlSpeed } + usenet.sumOf { it.speed }
    val active = torrents.count { it.group == "Downloading" } + usenet.sumOf { it.queue.size }
    val watching = jellyfin?.sessions?.count { it.playing != null } ?: 0
    val next = calendar.firstOrNull { it.date.isAfter(Instant.now()) && !it.hasFile }
    val bits = buildList {
        add("↓ ${Fmt.speed(down)}")
        add("$active downloading")
        add("$watching watching")
        unraid?.let { u -> if (u.capTotalKb > 0) add("${Fmt.bytes((u.capTotalKb - u.capUsedKb) * 1024)} free") }
        next?.let { add("Next: ${it.title} ${Fmt.day(Fmt.localDate(it.date))} ${Fmt.time(it.date)}") }
    }
    Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        bits.forEach { b ->
            Text(b, color = Palette.Text, fontSize = tsp(14), fontWeight = FontWeight.SemiBold, maxLines = 1,
                modifier = Modifier.glass(RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

@Composable
private fun ServiceTile(vm: RudderViewModel, nav: Nav, s: ServiceConfig, size: TileSize, editing: Boolean, shown: List<ServiceConfig>, attn: List<Attn>) {
    val card = cardFor(vm, s)
    val torrents by vm.torrents.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val summaries by vm.summaries.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val rev by TabletPrefs.rev.collectAsState()
    val secs = remember(s.id, rev) { TabletPrefs.refresh(s) }
    var tick by remember { mutableIntStateOf(0) }

    // This tile's own timer, only while Rudder is on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(s.id, secs) {
        if (secs <= 0) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(secs * 1000L)
                runCatching { vm.refreshService(s) }
                tick++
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
    val mine = attn.filter { it.s.id == s.id }
    val top = mine.firstOrNull()
    val mood = when {
        card.bad -> Mood.Sleep
        top?.level == Level.Alarm || (card.warn && s.type != ServiceType.SEERR && top == null) -> Mood.Alarm
        top?.level == Level.Ask -> Mood.Ask
        busy -> Mood.Busy
        else -> Mood.Ok
    }

    // A little party when something finishes: downloads stop, or a new episode or film lands.
    var party by remember { mutableIntStateOf(0) }
    var lastMood by remember { mutableStateOf(mood) }
    val gotIt = calendar.count { it.serviceId == s.id && it.hasFile }
    var lastGot by remember { mutableIntStateOf(-1) }
    LaunchedEffect(mood, gotIt) {
        if (lastMood == Mood.Busy && mood == Mood.Ok) party++
        if (lastGot >= 0 && gotIt > lastGot) party++
        lastMood = mood
        lastGot = gotIt
    }

    val big = size != TileSize.Small
    val edge = when (mood) { Mood.Alarm -> Palette.Red; Mood.Ask -> Palette.Amber; else -> null }
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))
            .then(if (edge != null) Modifier.border(BorderStroke(2.dp, edge), RoundedCornerShape(22.dp)) else Modifier)
            .press(enabled = !editing) { nav.tab(destination(s.type)) }
            .glass(RoundedCornerShape(22.dp))
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp).graphicsLayer { alpha = if (mood == Mood.Sleep) 0.62f else 1f }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MoodMascot(s.type, mood, if (big) 64.dp else 76.dp, s.id.hashCode(), party)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, color = Palette.Text, fontWeight = FontWeight.ExtraBold, fontSize = tsp(18), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Box(Modifier.padding(start = 8.dp).size(9.dp).clip(CircleShape).background(moodColour(mood)))
                    }
                    Text("${mascotName(s.type)} · ${moodText(mood)}", color = if (mood == Mood.Ask) Palette.Amber else Palette.Faint, fontSize = tsp(12))
                    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                        Text(card.big, color = Palette.Text, fontWeight = FontWeight.ExtraBold, fontSize = tsp(22), maxLines = 1)
                        if (card.label.isNotBlank()) Text(" ${card.label}", color = Palette.Dim, fontSize = tsp(13), modifier = Modifier.padding(bottom = 3.dp))
                    }
                    if (top == null) Text(card.line, color = if (card.warn || card.bad) Palette.Amber else Palette.Dim, fontSize = tsp(13), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            // The thing that needs you, spelled out on the tile itself.
            if (top != null && !editing) Text(
                top.text, color = levelColour(top.level), fontSize = tsp(14), fontWeight = FontWeight.SemiBold,
                maxLines = if (big) 3 else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(levelColour(top.level).copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp)
            )
            if (big && !editing) {
                Spacer(Modifier.height(10.dp))
                TileBody(vm, nav, s, size, tick)
            }
        }
        if (editing) TileEditor(s, size, Modifier.align(Alignment.BottomCenter), shown)
    }
}

@Composable
private fun moodColour(m: Mood) = when (m) { Mood.Ok -> Palette.Green; Mood.Busy -> Palette.Accent; Mood.Ask -> Palette.Amber; Mood.Alarm -> Palette.Red; Mood.Sleep -> Palette.Faint }
private fun moodText(m: Mood) = when (m) { Mood.Ok -> "all good"; Mood.Busy -> "working"; Mood.Ask -> "waiting for you"; Mood.Alarm -> "needs a look"; Mood.Sleep -> "not answering" }

/** Little things a happy mascot gets up to now and then, so the dashboard feels alive. */
private enum class Fidget { Hop, Wiggle, Spin, Peek, Wave, Look, Stretch }

/**
 * The mascot acting out its mood: idle fidgets when all's well (hops, wiggles, a spin, a peek, a stretch),
 * bobbing while working, bouncing for your attention, shaking when something's wrong, breathing slowly
 * and dozing when unreachable, and a jump with confetti when something finishes. Tap it to say hello.
 */
@Composable
private fun MoodMascot(t: ServiceType, mood: Mood, size: Dp, seed: Int, party: Int) {
    val tx = remember { androidx.compose.animation.core.Animatable(0f) }
    val ty = remember { androidx.compose.animation.core.Animatable(0f) }
    val rot = remember { androidx.compose.animation.core.Animatable(0f) }
    val rotY = remember { androidx.compose.animation.core.Animatable(0f) }
    val sx = remember { androidx.compose.animation.core.Animatable(1f) }
    val sy = remember { androidx.compose.animation.core.Animatable(1f) }
    val confetti = remember { androidx.compose.animation.core.Animatable(0f) }
    var wave by remember { mutableIntStateOf(0) }
    var hello by remember { mutableIntStateOf(0) }
    val rnd = remember(seed) { kotlin.random.Random(seed) }
    val anim = rememberInfiniteTransition(label = "mood")
    val loop by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "loop")

    suspend fun hop(height: Float = 16f) {
        // Squash, stretch up, land, wobble back.
        kotlinx.coroutines.coroutineScope {
            launch { sx.animateTo(1.12f, tween(110)); sx.animateTo(0.92f, tween(160)); sx.animateTo(1.06f, tween(120)); sx.animateTo(1f, tween(160)) }
            launch { sy.animateTo(0.86f, tween(110)); sy.animateTo(1.1f, tween(160)); sy.animateTo(0.92f, tween(120)); sy.animateTo(1f, tween(160)) }
            launch { delay(90); ty.animateTo(-height, tween(220)); ty.animateTo(0f, tween(200)) }
        }
    }
    suspend fun wiggle() { repeat(3) { rot.animateTo(9f, tween(90)); rot.animateTo(-9f, tween(90)) }; rot.animateTo(0f, tween(90)) }
    suspend fun spin() { rotY.animateTo(360f, tween(700)); rotY.snapTo(0f) }
    suspend fun peek() { kotlinx.coroutines.coroutineScope { launch { sy.animateTo(0.7f, tween(220)) }; launch { ty.animateTo(10f, tween(220)) } }; delay(500)
        kotlinx.coroutines.coroutineScope { launch { sy.animateTo(1.12f, tween(160)); sy.animateTo(1f, tween(140)) }; launch { ty.animateTo(-6f, tween(160)); ty.animateTo(0f, tween(140)) } } }
    suspend fun look() { tx.animateTo(-5f, tween(300)); delay(400); tx.animateTo(5f, tween(500)); delay(400); tx.animateTo(0f, tween(300)) }
    suspend fun stretch() { kotlinx.coroutines.coroutineScope { launch { sy.animateTo(1.14f, tween(500)) }; launch { sx.animateTo(0.92f, tween(500)) } }; delay(350)
        kotlinx.coroutines.coroutineScope { launch { sy.animateTo(1f, tween(300)) }; launch { sx.animateTo(1f, tween(300)) } } }

    // Mood behaviour.
    LaunchedEffect(mood) {
        tx.snapTo(0f); ty.snapTo(0f); rot.snapTo(0f); sx.snapTo(1f); sy.snapTo(1f)
        when (mood) {
            Mood.Ok -> {
                delay(1500L + rnd.nextLong(8000))
                while (true) {
                    when (Fidget.entries[rnd.nextInt(Fidget.entries.size)]) {
                        Fidget.Hop -> hop()
                        Fidget.Wiggle -> wiggle()
                        Fidget.Spin -> spin()
                        Fidget.Peek -> peek()
                        Fidget.Wave -> wave++
                        Fidget.Look -> look()
                        Fidget.Stretch -> stretch()
                    }
                    delay(9000L + rnd.nextLong(14000))
                }
            }
            Mood.Ask -> while (true) { hop(10f); delay(250); hop(10f); wave++; delay(4500) }
            Mood.Alarm -> while (true) {
                repeat(4) { tx.animateTo(4f, tween(50)); tx.animateTo(-4f, tween(50)) }
                tx.animateTo(0f, tween(50))
                wave++
                delay(4000)
            }
            Mood.Busy, Mood.Sleep -> {}
        }
    }
    // Something finished: a big jump, a spin and confetti.
    LaunchedEffect(party) {
        if (party == 0) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch { confetti.snapTo(0f); confetti.animateTo(1f, tween(1400, easing = LinearEasing)); confetti.snapTo(0f) }
            launch { hop(26f); spin(); wave++ }
        }
    }
    // Tapped: a giggle and a wave.
    LaunchedEffect(hello) {
        if (hello == 0) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope { launch { hop(12f) }; launch { wiggle() } }
        wave++
    }

    val colours = listOf(Palette.Accent, Palette.Green, Palette.Amber, Color(0xFF7FB2FF), Color(0xFFFF8FB1))
    Box(Modifier.size(size).press { hello++ }) {
        Box(Modifier.graphicsLayer {
            val d = density
            translationX = tx.value * d
            translationY = ty.value * d + when (mood) { Mood.Busy -> -kotlin.math.sin(loop * 6.2832f * 2) * 5f * d; else -> 0f }
            rotationZ = rot.value + if (mood == Mood.Busy) kotlin.math.sin(loop * 6.2832f) * 3f else 0f
            rotationY = rotY.value
            val breathe = if (mood == Mood.Sleep) 1f + kotlin.math.sin(loop * 6.2832f) * 0.03f else 1f
            scaleX = sx.value * breathe
            scaleY = sy.value * breathe
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.9f)
        }) { Mascot(t, size, wave = wave) }
        if (confetti.value > 0f) androidx.compose.foundation.Canvas(Modifier.size(size)) {
            val p = confetti.value
            val r = kotlin.random.Random(party * 31 + seed)
            repeat(16) { i ->
                val a = r.nextFloat() * 6.2832f
                val v = this.size.width * (0.45f + r.nextFloat() * 0.5f)
                val x = center.x + kotlin.math.cos(a) * v * p
                val y = center.y + kotlin.math.sin(a) * v * p - this.size.height * 0.3f * p + this.size.height * 0.9f * p * p
                drawCircle(colours[i % colours.size].copy(alpha = 1f - p), radius = 3.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, y))
            }
        }
        if (mood == Mood.Alarm || mood == Mood.Ask) Box(
            Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(if (mood == Mood.Alarm) Palette.Red else Palette.Amber), contentAlignment = Alignment.Center
        ) { Text(if (mood == Mood.Alarm) "!" else "?", color = Color(0xFF2A0A0A), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp) }
        if (mood == Mood.Sleep) Text(
            "z", color = Palette.Dim, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.TopEnd).graphicsLayer {
                alpha = kotlin.math.sin(loop * 3.1416f)
                translationX = loop * 8f * density
                translationY = -loop * 12f * density
            }
        )
    }
}


/** What a wide, tall or large tile shows under its header. */
@Composable
private fun TileBody(vm: RudderViewModel, nav: Nav, s: ServiceConfig, size: TileSize, tick: Int) {
    val calendar by vm.calendar.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val transfer by vm.transfer.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val requests by vm.requests.collectAsState()
    val room = if (size.rows >= 2) 5 else 1 // rough count of list lines that fit
    when (s.type) {
        ServiceType.UNRAID -> UnraidBody(vm, size)
        ServiceType.PROWLARR -> {
            val list by vm.indexers.collectAsState()
            val all = list.orEmpty().filter { it.enabled }
            if (all.isEmpty()) Text("No indexers yet.", color = Palette.Faint, fontSize = tsp(13))
            all.take(if (size.rows >= 2) 7 else 2).forEach { ix ->
                val c = if (ix.failing) Palette.Red else if (ix.troubled) Palette.Amber else Palette.Green
                Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                    Text(ix.name, color = Palette.Text, fontSize = tsp(13), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    Text(if (ix.failing) "paused" else ix.failRate?.let { "$it% fail" } ?: "ok", color = Palette.Dim, fontSize = tsp(12))
                }
            }
        }
        ServiceType.UPTIME_KUMA -> {
            val mons by androidx.compose.runtime.produceState<List<com.wellsey.rudder.data.Monitor>?>(null, tick) {
                value = runCatching { com.wellsey.rudder.data.KumaClient(s).monitors() }.getOrNull()
            }
            val list = mons.orEmpty().sortedBy { if (it.status == 1) 1 else 0 }
            if (mons == null) Text("Checking…", color = Palette.Faint, fontSize = tsp(13))
            list.take(if (size.rows >= 2) 8 else 3).forEach { m ->
                Row(Modifier.padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(when (m.status) { 1 -> Palette.Green; 0 -> Palette.Red; else -> Palette.Amber }))
                    Text(m.name, color = Palette.Text, fontSize = tsp(13), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    Text(m.responseMs?.let { "$it ms" } ?: m.label, color = Palette.Dim, fontSize = tsp(12))
                }
            }
        }
        ServiceType.PLEX, ServiceType.TAUTULLI -> {
            val playing by androidx.compose.runtime.produceState<List<com.wellsey.rudder.data.PlexPlaying>?>(null, tick) {
                value = runCatching {
                    if (s.type == ServiceType.PLEX) com.wellsey.rudder.data.PlexClient(s).overview().playing
                    else com.wellsey.rudder.data.TautulliClient(s).stats(7).playing
                }.getOrNull()
            }
            val list = playing.orEmpty()
            if (playing != null && list.isEmpty()) Text("Nobody's watching right now.", color = Palette.Faint, fontSize = tsp(13))
            list.take(if (size.rows >= 2) 4 else 2).forEach { p -> ProgressLine("${p.user} · ${p.title}", p.progress, if (p.paused) "Paused" else p.player, Palette.Green) }
        }
        ServiceType.JELLYSTAT -> {
            val j by vm.jelly.collectAsState()
            val w = j?.watching.orEmpty()
            w.take(2).forEach { p -> ProgressLine("${p.user} · ${p.title}", p.progress, if (p.paused) "Paused" else p.device, Palette.Green) }
            val tops = j?.topShows.orEmpty().take(if (size.rows >= 2) 5 else if (w.isEmpty()) 2 else 0)
            if (tops.isNotEmpty()) Text("Most watched shows", color = Palette.Dim, fontSize = tsp(12), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            tops.forEach { t -> Text("${t.name} · ${t.plays} plays", color = Palette.Text, fontSize = tsp(13), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp)) }
        }
        ServiceType.SONARR, ServiceType.RADARR, ServiceType.LIDARR -> {
            val soon = calendar.filter { it.serviceId == s.id && it.date.isAfter(Instant.now().minus(Duration.ofHours(12))) }
            val n = if (size.cols >= 2) (if (size.rows >= 2) 6 else 3) else room
            if (soon.isEmpty()) Text("Nothing coming up this week.", color = Palette.Faint, fontSize = tsp(13))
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
            if (mine.isEmpty()) Text("Nothing downloading.", color = Palette.Faint, fontSize = tsp(13))
            mine.take(if (size.rows >= 2) 6 else 2).forEach { t -> ProgressLine(t.name, t.progress, Fmt.speed(t.dlSpeed)) }
            if (s.type == ServiceType.QBITTORRENT) transfer?.let { tr ->
                Text("Down ${Fmt.speed(tr.dlSpeed)} · Up ${Fmt.speed(tr.upSpeed)}", color = Palette.Dim, fontSize = tsp(12), modifier = Modifier.padding(top = 4.dp))
            }
        }
        ServiceType.SABNZBD, ServiceType.NZBGET -> {
            val q = usenet.firstOrNull { it.serviceId == s.id }?.queue.orEmpty()
            if (q.isEmpty()) Text("Nothing in the queue.", color = Palette.Faint, fontSize = tsp(13))
            q.take(if (size.rows >= 2) 6 else 2).forEach { u -> ProgressLine(u.name, u.progress, Fmt.bytes(u.left) + " left") }
        }
        ServiceType.JELLYFIN -> {
            val playing = jellyfin?.sessions?.filter { it.playing != null }.orEmpty()
            if (playing.isEmpty()) Text("Nobody's watching right now.", color = Palette.Faint, fontSize = tsp(13))
            playing.take(if (size.rows >= 2) 4 else 2).forEach { j ->
                val p = j.playing!!
                ProgressLine("${j.user} · ${p.series ?: p.name}", if (j.runtime > 0) (j.position.toFloat() / j.runtime).coerceIn(0f, 1f) else 0f, if (j.paused) "Paused" else j.device, Palette.Green)
            }
        }
        ServiceType.SEERR -> {
            val waiting = requests.filter { it.serviceId == s.id && it.pending }
            if (waiting.isEmpty()) Text("No requests waiting.", color = Palette.Faint, fontSize = tsp(13))
            waiting.take(if (size.rows >= 2) 6 else 2).forEach { r ->
                Text("${r.title} · from ${r.requestedBy}", color = Palette.Text, fontSize = tsp(13), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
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
            Text(c.title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = tsp(13), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (c.kind == Kind.TV) c.detail.substringBefore(" · ") + " · " else "") + Fmt.day(Fmt.localDate(c.date)),
                color = Palette.Dim, fontSize = tsp(12), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (c.hasFile) Text("Got it", color = Palette.Green, fontSize = tsp(11), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ProgressLine(name: String, progress: Float, right: String, colour: Color = Palette.Accent) {
    Column(Modifier.fillMaxWidth().padding(bottom = 9.dp)) {
        Row {
            Text(name, color = Palette.Text, fontSize = tsp(13), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(right, color = Palette.Dim, fontSize = tsp(12), maxLines = 1, modifier = Modifier.padding(start = 8.dp))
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

/** Unraid at a glance: array, CPU, memory and uptime; parity; containers; and each disk's heat and fill. */
@Composable
private fun UnraidBody(vm: RudderViewModel, size: TileSize) {
    val u by vm.unraid.collectAsState()
    val o = u ?: run { Text("Loading…", color = Palette.Faint, fontSize = tsp(13)); return }
    val arrayPct = if (o.capTotalKb > 0) o.capUsedKb.toFloat() / o.capTotalKb else 0f
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Gauge("Array", arrayPct, "${Fmt.bytes((o.capTotalKb - o.capUsedKb) * 1024)} free", Modifier.weight(1f))
        o.cpuPercent?.let { Gauge("CPU", it / 100f, "${it.toInt()}%", Modifier.weight(1f)) }
        o.memPercent?.let { m -> Gauge("Memory", m / 100f, o.memUsed?.let { used -> o.memTotal?.let { "${Fmt.bytes(used)} of ${Fmt.bytes(it)}" } } ?: "${m.toInt()}%", Modifier.weight(1f)) }
        if (size.cols >= 2) Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Palette.Wash.copy(alpha = 0.06f)).padding(10.dp)) {
            Text("Up for", color = Palette.Dim, fontSize = tsp(12))
            Text(o.bootedAt?.let { upFor(it) } ?: "—", color = Palette.Text, fontSize = tsp(16), fontWeight = FontWeight.Bold, maxLines = 1)
            Text(if (o.started) "Array started" else "Array stopped", color = if (o.started) Palette.Green else Palette.Red, fontSize = tsp(12))
        }
    }
    val running = o.containers.count { it.running }
    val updates = o.containers.count { it.updateAvailable }
    val stoppedAuto = o.containers.filter { it.autoStart && !it.running }
    Text(
        "$running of ${o.containers.size} containers running" + (if (updates > 0) " · $updates updates ready" else "") +
            (o.parity?.let { p -> if (p.running) " · parity check ${p.progress}%" else if (p.errors > 0) " · parity found ${p.errors} errors" else "" } ?: ""),
        color = Palette.Dim, fontSize = tsp(13), maxLines = 2, modifier = Modifier.padding(top = 8.dp)
    )
    if (stoppedAuto.isNotEmpty()) Text("Stopped: ${stoppedAuto.joinToString { it.name }}", color = Palette.Amber, fontSize = tsp(13), maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (size.rows >= 2) {
        Spacer(Modifier.height(8.dp))
        val disks = o.disks.sortedWith(compareBy({ it.kind != "PARITY" }, { it.name }))
        val perRow = if (size.cols >= 2) 2 else 1
        disks.take(if (size.cols >= 2) 10 else 5).chunked(perRow).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                row.forEach { d ->
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(d.name, color = if (d.healthy && d.errors == 0L) Palette.Text else Palette.Red, fontSize = tsp(13), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                            Text(
                                listOfNotNull(
                                    d.temp?.let { "$it°C" } ?: if (d.spinning == false) "asleep" else null,
                                    d.errors.takeIf { it > 0 }?.let { "$it errors" },
                                ).joinToString(" · "),
                                color = when { (d.temp ?: 0) >= 50 || d.errors > 0 -> Palette.Red; (d.temp ?: 0) >= 45 -> Palette.Amber; else -> Palette.Dim }, fontSize = tsp(12)
                            )
                        }
                        if (d.kind != "PARITY" && d.sizeKb > 0) Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Wash.copy(alpha = 0.12f))) {
                            Box(Modifier.fillMaxWidth(d.usage.coerceIn(0f, 1f)).height(5.dp).background(if (d.usage > 0.9f) Palette.Amber else Palette.Accent))
                        }
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun upFor(since: Instant): String {
    val d = Duration.between(since, Instant.now())
    return when {
        d.toDays() >= 1 -> "${d.toDays()}d ${d.toHours() % 24}h"
        d.toHours() >= 1 -> "${d.toHours()}h ${d.toMinutes() % 60}m"
        else -> "${d.toMinutes()}m"
    }
}

@Composable
private fun Gauge(label: String, value: Float, sub: String, modifier: Modifier) {
    val c = when { value >= 0.9f -> Palette.Red; value >= 0.75f -> Palette.Amber; else -> Palette.Accent }
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Wash.copy(alpha = 0.06f)).padding(10.dp)) {
        Text(label, color = Palette.Dim, fontSize = tsp(12))
        Text("${(value * 100).toInt()}%", color = Palette.Text, fontSize = tsp(18), fontWeight = FontWeight.ExtraBold)
        Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Wash.copy(alpha = 0.12f))) {
            Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(5.dp).background(c))
        }
        Text(sub, color = Palette.Faint, fontSize = tsp(11), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
