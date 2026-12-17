package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Reach
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.ServiceBadge
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import java.time.Instant

/** How one thing is doing, in a few words, and whether it needs a look. */
private data class Line(val text: String, val level: Level)
private enum class Level { Good, Warn, Bad, Unknown }

/** Live one-liners for services and pages, shared by the services menu and More. */
@Composable
private fun rememberLines(vm: RudderViewModel): Lines {
    val library by vm.library.collectAsState()
    val requests by vm.requests.collectAsState()
    val transfer by vm.transfer.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val queue by vm.queue.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val indexers by vm.indexers.collectAsState()
    val jelly by vm.jelly.collectAsState()
    val jellyfin by vm.jellyfin.collectAsState()
    val status by vm.status.collectAsState()
    val routes by Reach.routes.collectAsState()
    return Lines(
        shows = library.count { it.kind == Kind.TV },
        films = library.count { it.kind == Kind.MOVIE },
        missingEps = library.filter { it.kind == Kind.TV && it.monitored }.sumOf { it.missing },
        missingFilms = library.count { it.kind == Kind.MOVIE && it.monitored && !it.complete },
        pending = requests.count { it.pending },
        downloading = queue.size + torrents.count { it.group == "Downloading" && queue.none { q -> q.title == it.name } },
        speed = transfer?.dlSpeed,
        thisWeek = calendar.count { it.date.isAfter(Instant.now()) && it.date.isBefore(Instant.now().plusSeconds(7 * 86_400)) },
        failing = indexers?.count { it.enabled && it.failing },
        watching = jellyfin?.sessions?.count { it.playing != null } ?: jelly?.watching?.size,
        status = status.mapValues { (id, st) -> st.online to (routes[id]?.home == false) },
        errors = status.mapValues { it.value.error },
    )
}

private class Lines(
    val shows: Int, val films: Int, val missingEps: Int, val missingFilms: Int, val pending: Int,
    val downloading: Int, val speed: Long?, val thisWeek: Int, val failing: Int?, val watching: Int?,
    /** Online, and whether it's using the away address. */
    val status: Map<String, Pair<Boolean, Boolean>>,
    val errors: Map<String, String?>,
) {
    fun service(s: ServiceConfig): Line {
        val st = status[s.id] ?: return Line("Checking…", Level.Unknown)
        if (!st.first) return Line(errors[s.id] ?: "Can't reach it", Level.Bad)
        val away = if (st.second) " · Away" else ""
        return when (s.type) {
            ServiceType.SONARR -> Line("$shows shows" + if (missingEps > 0) " · $missingEps episodes missing" else " · all caught up", Level.Good)
            ServiceType.RADARR -> Line("$films films" + if (missingFilms > 0) " · $missingFilms missing" else " · all caught up", Level.Good)
            ServiceType.SEERR -> if (pending > 0) Line("$pending ${if (pending == 1) "request" else "requests"} waiting", Level.Warn) else Line("No requests waiting$away", Level.Good)
            ServiceType.QBITTORRENT -> Line(downloads(), Level.Good)
            ServiceType.PROWLARR -> when {
                failing == null -> Line("Indexer health and search$away", Level.Good)
                failing > 0 -> Line("$failing ${if (failing == 1) "indexer has" else "indexers have"} a problem", Level.Warn)
                else -> Line("All indexers working$away", Level.Good)
            }
            ServiceType.JELLYFIN, ServiceType.JELLYSTAT -> Line(watchingLine() + away, Level.Good)
            ServiceType.UNRAID -> Line("Disks, containers and array$away", Level.Good)
            ServiceType.TRANSMISSION, ServiceType.DELUGE -> Line(downloads(), Level.Good)
            ServiceType.SABNZBD, ServiceType.NZBGET -> Line("Usenet downloads$away", Level.Good)
            ServiceType.LIDARR -> Line("Artists and albums$away", Level.Good)
            ServiceType.BAZARR -> Line("Missing subtitles$away", Level.Good)
            ServiceType.JACKETT, ServiceType.NZBHYDRA -> Line("Search your indexers$away", Level.Good)
            ServiceType.PLEX, ServiceType.EMBY -> Line("Watching now, new and continue$away", Level.Good)
            ServiceType.TAUTULLI -> Line("Plex watch stats$away", Level.Good)
            ServiceType.TDARR -> Line("Conversion queue$away", Level.Good)
            ServiceType.UPTIME_KUMA -> Line("Uptime of everything$away", Level.Good)
            ServiceType.PORTAINER -> Line("Containers$away", Level.Good)
            ServiceType.AUDIOBOOKSHELF -> Line("Audiobooks and listening$away", Level.Good)
        }
    }

    fun downloads() = if (downloading == 0) (com.wellsey.rudder.ui.theme.Say.nothingDownloading() ?: "Nothing downloading") else "$downloading downloading" + (speed?.let { " · ${Fmt.speed(it)}" } ?: "")
    fun watchingLine() = when (watching) {
        null -> "Who's watching"
        0 -> "Nobody watching right now"
        else -> "$watching watching now"
    }

    fun tab(t: Tab): Line = when (t) {
        Tab.Downloads -> Line(downloads(), Level.Good)
        Tab.Calendar -> Line(if (thisWeek > 0) "$thisWeek coming up this week" else "Nothing this week", Level.Good)
        Tab.Discover -> Line("Find something new to request", Level.Good)
        Tab.Watch -> Line(watchingLine() + " · TV remote", Level.Good)
        Tab.Indexers -> if ((failing ?: 0) > 0) Line("$failing ${if (failing == 1) "indexer has" else "indexers have"} a problem", Level.Warn) else Line("Indexer health and search", Level.Good)
        Tab.Server, Tab.ServerHub -> Line("Your server, stats and monitoring", Level.Good)
        Tab.Shows -> Line("$shows shows", Level.Good)
        Tab.Films -> Line("$films films", Level.Good)
        Tab.Requests -> Line(if (pending > 0) "$pending waiting" else "All sorted", if (pending > 0) Level.Warn else Level.Good)
        Tab.Music -> Line("Artists, albums and what's missing", Level.Good)
        Tab.Subtitles -> Line("Missing subtitles and recent finds", Level.Good)
        Tab.Books -> Line("Audiobooks and listening", Level.Good)
        Tab.Home, Tab.More -> Line("", Level.Good)
    }
}

@Composable
private fun Level.colour(): Color = when (this) {
    Level.Good -> Palette.Green
    Level.Warn -> Palette.Amber
    Level.Bad -> Palette.Red
    Level.Unknown -> Palette.Faint
}

/** Which part of the Server tab to show when it's opened from a service: the service's type name. */
object ServerPick {
    val view = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/** Which app the Watch and Indexers tabs show when opened from a service. */
object WatchPick {
    val view = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

object IndexerPick {
    val view = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/** Which part of Downloads to show when opened from somewhere: "queue", "torrents" or "usenet". */
object DownloadsPick {
    val view = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
}

/** Which half of Requests to show when opened from somewhere (true = Discover). */
object RequestsPick {
    val discover = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)
}

/** Where tapping a service in the menu takes you (and, for the Server tab, which half). */
internal fun destination(t: ServiceType): Tab {
    if (tabFor(t) == Tab.Server) ServerPick.view.value = t.name
    if (tabFor(t) == Tab.Watch) WatchPick.view.value = t.name
    if (tabFor(t) == Tab.Indexers) IndexerPick.view.value = t.name
    if (t.isTorrent) DownloadsPick.view.value = "torrents"
    if (t.isUsenet) DownloadsPick.view.value = "usenet"
    if (t == ServiceType.SEERR) RequestsPick.discover.value = false
    return tabFor(t)
}

private fun tabFor(t: ServiceType): Tab = when (t) {
    ServiceType.SONARR -> Tab.Shows
    ServiceType.RADARR -> Tab.Films
    ServiceType.SEERR -> Tab.Requests
    ServiceType.QBITTORRENT -> Tab.Downloads
    ServiceType.PROWLARR -> Tab.Indexers
    ServiceType.JELLYFIN -> Tab.Watch
    ServiceType.JELLYSTAT, ServiceType.UNRAID, ServiceType.TAUTULLI, ServiceType.TDARR, ServiceType.UPTIME_KUMA, ServiceType.PORTAINER -> Tab.Server
    ServiceType.TRANSMISSION, ServiceType.DELUGE, ServiceType.SABNZBD, ServiceType.NZBGET -> Tab.Downloads
    ServiceType.LIDARR -> Tab.Music
    ServiceType.BAZARR -> Tab.Subtitles
    ServiceType.AUDIOBOOKSHELF -> Tab.Books
    ServiceType.JACKETT, ServiceType.NZBHYDRA -> Tab.Indexers
    ServiceType.PLEX, ServiceType.EMBY -> Tab.Watch
}

/** The menu that slides in from the left: every service, and where it lives in Rudder. */
@Composable
fun ServicesDrawer(vm: RudderViewModel, wave: Int, onPick: (Tab) -> Unit, onOpen: (Route) -> Unit, onClose: () -> Unit) {
    val services by vm.services.collectAsState()
    val lines = rememberLines(vm)
    val healthy = services.count { lines.service(it).level == Level.Good }
    ModalDrawerSheet(
        modifier = Modifier.width(318.dp).fillMaxHeight(),
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        drawerContainerColor = Palette.Bg,
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your services", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close menu", tint = Palette.Dim) }
            }
            Text(
                if (services.isEmpty()) "Nothing connected yet" else "${services.size} connected · $healthy running smoothly",
                color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp)
            )
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(services, key = { _, s -> s.id }) { i, s ->
                    val line = lines.service(s)
                    MenuRow(s.type, s.name, line.text, line.level, wave, 120L + i * 90L) {
                        onPick(destination(s.type))
                    }
                }
            }
            HorizontalDivider(color = Palette.Wash.copy(alpha = 0.10f))
            Row(
                Modifier.press { onOpen(Route.EditService(null)) }.fillMaxWidth().clip(RoundedCornerShape(14.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = Palette.Accent)
                Spacer(Modifier.width(12.dp))
                Text("Add a service", color = Palette.Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Row(
                Modifier.press { onOpen(Route.Settings) }.fillMaxWidth().clip(RoundedCornerShape(14.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Settings, null, tint = Palette.Dim)
                Spacer(Modifier.width(12.dp))
                Text("Settings", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun MenuRow(type: ServiceType, title: String, subtitle: String, level: Level, wave: Int, delayMs: Long, onClick: () -> Unit) {
    Row(
        Modifier.press(onClick = onClick).fillMaxWidth().clip(RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Mascot(type, 46.dp, wave, delayMs, idle = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                subtitle, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = when (level) {
                    Level.Warn -> Palette.Amber
                    Level.Bad -> Palette.Red
                    else -> Palette.Dim
                }
            )
        }
        Box(Modifier.size(9.dp).clip(CircleShape).background(level.colour()))
    }
}

/** Everything that isn't in the tab bar. */
@Composable
fun MoreScreen(vm: RudderViewModel, nav: Nav) {
    val services by vm.services.collectAsState()
    val bar by TabPrefs.bar.collectAsState()
    val lines = rememberLines(vm)
    val pages = Tab.entries.filter { t ->
        t != Tab.Home && t != Tab.More && t !in bar && (t.needs.isEmpty() || services.any { it.type in t.needs })
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item { Text("More", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)) }
        item {
            Column(Modifier.fillMaxWidth().glass()) {
                pages.forEach { t ->
                    val line = lines.tab(t)
                    MoreRow(t.icon, t.label, line.text, line.level) { nav.tab(t) }
                    HorizontalDivider(color = Palette.Wash.copy(alpha = 0.08f))
                }
                MoreRow(Icons.Rounded.Settings, "Settings", "Services, notifications, look, lock and backup", Level.Good) { nav.open(Route.Settings) }
            }
        }
    }
}

@Composable
private fun MoreRow(icon: ImageVector, title: String, subtitle: String, level: Level, onClick: () -> Unit) {
    Row(Modifier.press(onClick = onClick).fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(subtitle, color = if (level == Level.Warn) Palette.Amber else Palette.Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint)
    }
}
