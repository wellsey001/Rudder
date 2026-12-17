package com.wellsey.rudder.ui.screens

import androidx.compose.runtime.setValue
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.components.pressLong
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.R
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant

/** Each service's mascot. */
fun mascotRes(t: ServiceType): Int = when (t) {
    ServiceType.SONARR -> R.drawable.mascot_sonarr
    ServiceType.RADARR -> R.drawable.mascot_radarr
    ServiceType.SEERR -> R.drawable.mascot_seerr
    ServiceType.QBITTORRENT -> R.drawable.mascot_qbittorrent
    ServiceType.PROWLARR -> R.drawable.mascot_prowlarr
    ServiceType.JELLYFIN -> R.drawable.mascot_jellyfin
    ServiceType.JELLYSTAT -> R.drawable.mascot_jellystat
    ServiceType.UNRAID -> R.drawable.mascot_unraid
    ServiceType.LIDARR -> R.drawable.mascot_lidarr
    ServiceType.BAZARR -> R.drawable.mascot_bazarr
    ServiceType.SABNZBD -> R.drawable.mascot_sabnzbd
    ServiceType.NZBGET -> R.drawable.mascot_nzbget
    ServiceType.TRANSMISSION -> R.drawable.mascot_transmission
    ServiceType.DELUGE -> R.drawable.mascot_deluge
    ServiceType.JACKETT -> R.drawable.mascot_jackett
    ServiceType.NZBHYDRA -> R.drawable.mascot_nzbhydra
    ServiceType.PLEX -> R.drawable.mascot_plex
    ServiceType.EMBY -> R.drawable.mascot_emby
    ServiceType.TAUTULLI -> R.drawable.mascot_tautulli
    ServiceType.TDARR -> R.drawable.mascot_tdarr
    ServiceType.UPTIME_KUMA -> R.drawable.mascot_uptime_kuma
    ServiceType.PORTAINER -> R.drawable.mascot_portainer
    ServiceType.AUDIOBOOKSHELF -> R.drawable.mascot_audiobookshelf
    else -> R.drawable.mascot_rudder
}

fun mascotName(t: ServiceType): String = when (t) {
    ServiceType.SONARR -> "Telly"
    ServiceType.RADARR -> "Reelie"
    ServiceType.SEERR -> "Twinkle"
    ServiceType.QBITTORRENT -> "Nimbus"
    ServiceType.PROWLARR -> "Scout"
    ServiceType.JELLYFIN -> "Jelly"
    ServiceType.JELLYSTAT -> "Hoot"
    ServiceType.UNRAID -> "Rackley"
    ServiceType.LIDARR -> "Vinnie"
    ServiceType.BAZARR -> "Subby"
    ServiceType.SABNZBD -> "Crate"
    ServiceType.NZBGET -> "Hopper"
    ServiceType.TRANSMISSION -> "Sparky"
    ServiceType.DELUGE -> "Drip"
    ServiceType.JACKETT -> "Jack"
    ServiceType.NZBHYDRA -> "Hydie"
    ServiceType.PLEX -> "Chevvy"
    ServiceType.EMBY -> "Emmy"
    ServiceType.TAUTULLI -> "Tally"
    ServiceType.TDARR -> "Cog"
    ServiceType.UPTIME_KUMA -> "Kuma"
    ServiceType.PORTAINER -> "Dock"
    ServiceType.AUDIOBOOKSHELF -> "Paige"
    else -> t.label
}

/** A mascot on a soft circle of its service's colour. */
@Composable
fun Mascot(t: ServiceType, size: Dp = 44.dp, wave: Int = 0, delayMs: Long = 0, idle: Boolean = false) {
    // Each time [wave] goes up, the mascot does its double wave. With [idle], it also looks around,
    // winks and waves now and then by itself (the same moves as the dashboard).
    val progress = remember { androidx.compose.animation.core.Animatable(0f) }
    var move by remember { androidx.compose.runtime.mutableStateOf<com.wellsey.rudder.ui.components.Move?>(null) }
    suspend fun play(m0: com.wellsey.rudder.ui.components.Move) {
        val m = com.wellsey.rudder.ui.components.MovePicker.swap(m0)
        move = m
        progress.snapTo(0f)
        progress.animateTo(1f, androidx.compose.animation.core.tween(m.ms, easing = androidx.compose.animation.core.LinearEasing))
        move = null
        progress.snapTo(0f)
    }
    androidx.compose.runtime.LaunchedEffect(wave) {
        if (wave == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(delayMs)
        play(com.wellsey.rudder.ui.components.Move.DoubleWave)
    }
    if (idle) androidx.compose.runtime.LaunchedEffect(Unit) {
        val rnd = kotlin.random.Random(t.ordinal * 7 + 3)
        var last: com.wellsey.rudder.ui.components.Move? = null
        while (true) {
            kotlinx.coroutines.delay(6000L + rnd.nextLong(10000))
            if (move == null) {
                val next = com.wellsey.rudder.ui.components.MovePicker.idle(rnd, last)
                last = next
                play(next)
            }
        }
    }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).clip(CircleShape).background(Color(t.colour).copy(alpha = 0.16f)))
        val rig = rigOf(t)
        val m = move
        if (rig != null) {
            if (m != null) com.wellsey.rudder.ui.components.MovingMascot(rig, m, progress.value, size)
            else com.wellsey.rudder.ui.components.RigView(rig, size, 0f)
        } else androidx.compose.material3.Icon(
            com.wellsey.rudder.ui.components.serviceIcon(t), null, tint = Color(t.colour),
            modifier = Modifier.size(size * 0.52f).graphicsLayer { rotationZ = kotlin.math.sin(progress.value * 6.283f * 3) * 14f }
        )
    }
}

/** The animated character for [t], or null for services that don't have one yet (they get their icon). */
fun rigOf(t: ServiceType): com.wellsey.rudder.ui.components.Rig? = with(com.wellsey.rudder.ui.components.MascotRigs) {
    val MascotRigsMore = com.wellsey.rudder.ui.components.MascotRigsMore
    when (t) {
        ServiceType.SONARR -> sonarr
        ServiceType.RADARR -> radarr
        ServiceType.SEERR -> seerr
        ServiceType.QBITTORRENT -> qbittorrent
        ServiceType.PROWLARR -> prowlarr
        ServiceType.JELLYFIN -> jellyfin
        ServiceType.JELLYSTAT -> jellystat
        ServiceType.UNRAID -> unraid
        ServiceType.LIDARR -> MascotRigsMore.lidarr
        ServiceType.BAZARR -> MascotRigsMore.bazarr
        ServiceType.SABNZBD -> MascotRigsMore.sabnzbd
        ServiceType.NZBGET -> MascotRigsMore.nzbget
        ServiceType.TRANSMISSION -> MascotRigsMore.transmission
        ServiceType.DELUGE -> MascotRigsMore.deluge
        ServiceType.JACKETT -> MascotRigsMore.jackett
        ServiceType.NZBHYDRA -> MascotRigsMore.nzbhydra
        ServiceType.PLEX -> MascotRigsMore.plex
        ServiceType.EMBY -> MascotRigsMore.emby
        ServiceType.TAUTULLI -> MascotRigsMore.tautulli
        ServiceType.TDARR -> MascotRigsMore.tdarr
        ServiceType.UPTIME_KUMA -> MascotRigsMore.uptime_kuma
        ServiceType.PORTAINER -> MascotRigsMore.portainer
        ServiceType.AUDIOBOOKSHELF -> MascotRigsMore.audiobookshelf
        else -> null
    }
}

/** Which services get a card on Home, and in what order. */
object HomeCards {
    private var prefs: SharedPreferences? = null
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    val hidden: StateFlow<Set<String>> = _hidden
    private val _order = MutableStateFlow<List<String>>(emptyList())
    val order: StateFlow<List<String>> = _order

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("look", Context.MODE_PRIVATE)
        prefs = p
        _hidden.value = p.getStringSet("home_hidden", emptySet())!!.toSet()
        _order.value = p.getString("home_order", "")!!.split(",").filter { it.isNotBlank() }
    }

    fun reload(ctx: Context) {
        prefs = null
        init(ctx)
    }

    /** The services in your chosen order; new ones go at the end. */
    fun sorted(services: List<ServiceConfig>, order: List<String>): List<ServiceConfig> =
        services.sortedBy { s -> order.indexOf(s.id).let { if (it < 0) Int.MAX_VALUE else it } }

    fun setShown(id: String, on: Boolean) {
        _hidden.value = if (on) _hidden.value - id else _hidden.value + id
        prefs?.edit()?.putStringSet("home_hidden", _hidden.value)?.apply()
    }

    fun move(services: List<ServiceConfig>, id: String, by: Int) {
        val l = sorted(services, _order.value).map { it.id }.toMutableList()
        val i = l.indexOf(id)
        val j = i + by
        if (i < 0 || j < 0 || j >= l.size) return
        l.removeAt(i)
        l.add(j, id)
        _order.value = l
        prefs?.edit()?.putString("home_order", l.joinToString(","))?.apply()
    }
}

internal data class Card(val big: String, val label: String, val line: String, val bad: Boolean = false, val warn: Boolean = false)

/** The useful bit about each service, worked out from what Rudder already has. */
@Composable
internal fun cardFor(vm: RudderViewModel, s: ServiceConfig): Card {
    val status by vm.status.collectAsState()
    val library by vm.library.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val requests by vm.requests.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val transfer by vm.transfer.collectAsState()
    val indexers by vm.indexers.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val jelly by vm.jelly.collectAsState()
    val unraid by vm.unraid.collectAsState()
    val usenet by vm.usenet.collectAsState()
    val artists by vm.artists.collectAsState()
    val summaries by vm.summaries.collectAsState()

    val st = status[s.id] ?: return Card("…", "", "Checking…")
    if (!st.online) return Card("—", "", com.wellsey.rudder.ui.theme.Say.offline(s.name) ?: st.error ?: "Can't reach it", bad = true)
    fun next(kind: Kind): String? = calendar.firstOrNull { it.kind == kind && it.serviceId == s.id && it.date.isAfter(Instant.now()) }?.let {
        val d = Fmt.day(Fmt.localDate(it.date))
        if (kind == Kind.TV) "Next: ${it.title} · $d ${Fmt.time(it.date)}" else "Next: ${it.title} · $d"
    }
    return when (s.type) {
        ServiceType.SONARR -> {
            val shows = library.filter { it.serviceId == s.id }
            val missing = shows.filter { it.monitored }.sumOf { it.missing }
            Card("${shows.size}", "shows", next(Kind.TV) ?: if (missing > 0) "$missing episodes missing" else "All caught up", warn = missing > 0 && next(Kind.TV) == null)
        }
        ServiceType.RADARR -> {
            val films = library.filter { it.serviceId == s.id }
            val missing = films.count { it.monitored && !it.complete }
            Card("${films.size}", "films", next(Kind.MOVIE) ?: if (missing > 0) "$missing missing" else "All caught up", warn = missing > 0 && next(Kind.MOVIE) == null)
        }
        ServiceType.SEERR -> {
            val mine = requests.filter { it.serviceId == s.id }
            val pending = mine.count { it.pending }
            Card("$pending", "waiting", mine.firstOrNull()?.let { "Latest: ${it.title} from ${it.requestedBy}" } ?: "No requests yet", warn = pending > 0)
        }
        ServiceType.QBITTORRENT -> {
            val t = transfer
            val active = torrents.count { it.serviceId == s.id && it.group == "Downloading" }
            Card(t?.let { Fmt.speed(it.dlSpeed) } ?: "0 KB/s", "down", "$active downloading" + (t?.let { " · ↑ ${Fmt.speed(it.upSpeed)}" + if (it.altSpeed) " · slow mode" else "" } ?: ""))
        }
        ServiceType.PROWLARR -> {
            val list = indexers
            if (list == null) Card("✓", "", "Indexer health and search") else {
                val on = list.count { it.enabled }
                val failing = list.count { it.enabled && it.failing }
                Card("$on", "on", if (failing > 0) "$failing ${if (failing == 1) "has" else "have"} a problem" else "All working", warn = failing > 0)
            }
        }
        ServiceType.JELLYFIN -> {
            val o = jellyfin
            val playing = o?.sessions?.count { it.playing != null } ?: 0
            Card("$playing", "watching", o?.latest?.firstOrNull()?.let { "New: ${it.series ?: it.name}" } ?: "Nothing new yet")
        }
        ServiceType.JELLYSTAT -> {
            val j = jelly
            Card("${j?.watching?.size ?: 0}", "watching", j?.topShows?.firstOrNull()?.let { "Top show: ${it.name}" } ?: j?.topFilms?.firstOrNull()?.let { "Top film: ${it.name}" } ?: "Watch stats")
        }
        ServiceType.TRANSMISSION, ServiceType.DELUGE -> {
            val mine = torrents.filter { it.serviceId == s.id }
            val speed = mine.sumOf { it.dlSpeed }
            Card(Fmt.speed(speed), "down", "${mine.count { it.group == "Downloading" }} downloading · ${mine.size} in total")
        }
        ServiceType.SABNZBD, ServiceType.NZBGET -> {
            val u = usenet.firstOrNull { it.serviceId == s.id }
            if (u == null) Card("…", "", "Loading…")
            else Card(Fmt.speed(u.speed), "down", if (u.paused) "Paused · ${u.queue.size} waiting" else if (u.queue.isEmpty()) (com.wellsey.rudder.ui.theme.Say.nothingDownloading() ?: "Nothing in the queue") else "${u.queue.size} in the queue", warn = u.paused)
        }
        ServiceType.LIDARR -> {
            val mine = artists.filter { it.serviceId == s.id }
            val missing = mine.filter { it.monitored }.sumOf { (it.tracks - it.haveTracks).coerceAtLeast(0) }
            Card("${mine.size}", "artists", if (missing > 0) "$missing tracks missing" else "All caught up", warn = missing > 0)
        }
        ServiceType.BAZARR, ServiceType.JACKETT, ServiceType.NZBHYDRA, ServiceType.PLEX, ServiceType.EMBY, ServiceType.TAUTULLI,
        ServiceType.TDARR, ServiceType.UPTIME_KUMA, ServiceType.PORTAINER, ServiceType.AUDIOBOOKSHELF -> {
            val sum = summaries[s.id]
            if (sum == null) Card("…", "", "Loading…") else Card(sum.big, sum.label, sum.line, warn = sum.warn)
        }
        ServiceType.UNRAID -> {
            val u = unraid
            if (u == null) Card("…", "", "Loading…") else {
                val pct = if (u.capTotalKb > 0) (u.capUsedKb * 100 / u.capTotalKb).toInt() else 0
                val running = u.containers.count { it.running }
                val sick = u.disks.count { !it.healthy }
                Card(
                    "$pct%", "full",
                    if (sick > 0) "$sick ${if (sick == 1) "disk needs" else "disks need"} a look" else if (pct >= 85 && com.wellsey.rudder.ui.theme.Say.disk(pct) != null) com.wellsey.rudder.ui.theme.Say.disk(pct)!! else "$running of ${u.containers.size} containers running" + if (!u.started) " · array stopped" else "",
                    warn = sick > 0 || !u.started
                )
            }
        }
    }
}

/** "Your services" on Home: a card for each, with the one thing worth knowing. */
@Composable
fun HomeServiceCards(vm: RudderViewModel, nav: Nav, editing: Boolean, onDoneEditing: () -> Unit) {
    val services by vm.services.collectAsState()
    val hidden by HomeCards.hidden.collectAsState()
    val order by HomeCards.order.collectAsState()
    val shown = HomeCards.sorted(services, order).filter { it.id !in hidden }

    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (shown.isEmpty()) Text("All your service cards are hidden. Tap Edit to bring some back.", color = Palette.Dim, fontSize = 14.sp)
        ServiceCardsGrid(vm, nav, shown)
    }
    HomeCardsEditor(vm, editing, onDoneEditing)
}

/** Two-up cards with each service's mascot and live numbers; tapping one opens it. */
@Composable
fun ServiceCardsGrid(vm: RudderViewModel, nav: Nav, shown: List<ServiceConfig>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        shown.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { s ->
                    val c = cardFor(vm, s)
                    Column(Modifier.press { nav.tab(destination(s.type)) }.weight(1f).glass().padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LiveMascot(vm, nav, s, 40.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(s.name, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                            Text(c.big, color = if (c.bad) Palette.Red else Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            if (c.label.isNotBlank()) Text(" ${c.label}", color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 3.dp))
                        }
                        Text(
                            c.line, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = when {
                                c.bad -> Palette.Red
                                c.warn -> Palette.Amber
                                else -> Palette.Dim
                            }
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HomeCardsEditor(vm: RudderViewModel, editing: Boolean, onDoneEditing: () -> Unit) {
    val services by vm.services.collectAsState()
    val hidden by HomeCards.hidden.collectAsState()
    val order by HomeCards.order.collectAsState()
    if (editing) {
        val all = HomeCards.sorted(services, order)
        AlertDialog(
            onDismissRequest = onDoneEditing,
            title = { Text("Cards on Home") },
            text = {
                Column {
                    Text("Choose which services get a card, and their order.", fontSize = 14.sp, color = Palette.Dim, modifier = Modifier.padding(bottom = 8.dp))
                    all.forEachIndexed { i, s ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Mascot(s.type, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(s.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { HomeCards.move(services, s.id, -1) }, enabled = i > 0, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Move up", tint = if (i > 0) Palette.Dim else Palette.Faint.copy(alpha = 0.3f))
                            }
                            IconButton(onClick = { HomeCards.move(services, s.id, 1) }, enabled = i < all.size - 1, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Move down", tint = if (i < all.size - 1) Palette.Dim else Palette.Faint.copy(alpha = 0.3f))
                            }
                            Switch(
                                checked = s.id !in hidden, onCheckedChange = { HomeCards.setShown(s.id, it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, checkedBorderColor = Color.Transparent)
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDoneEditing) { Text("Done") } }
        )
    }
}


/** An empty page with a friendly mascot, who waves when the page appears. [t] null is Cap'n Rudd. */
@Composable
fun MascotEmpty(t: ServiceType?, title: String, text: String, modifier: Modifier = Modifier) {
    var taps by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var shows by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    Column(modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        com.wellsey.rudder.ui.components.ActingRig(
            t?.let { rigOf(it) } ?: com.wellsey.rudder.ui.components.MascotRigs.rudder, 120.dp,
            tap = taps, show = shows, seed = t?.ordinal ?: 99,
            modifier = Modifier.pressLong(onLongClick = { shows++ }, onClick = { taps++ })
        )
        Text(title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
        Text(
            text, color = Palette.Dim, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, start = 12.dp, end = 12.dp)
        )
    }
}
