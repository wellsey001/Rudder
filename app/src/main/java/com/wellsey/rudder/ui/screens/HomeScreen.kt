package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.Banner
import com.wellsey.rudder.ui.components.Gap
import com.wellsey.rudder.ui.components.ListRow
import com.wellsey.rudder.ui.components.SectionTitle
import com.wellsey.rudder.ui.components.Shelf
import com.wellsey.rudder.ui.components.ShelfItem
import com.wellsey.rudder.ui.components.StatTile
import com.wellsey.rudder.ui.components.TileRow
import com.wellsey.rudder.ui.components.Pill
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.CalendarMonth

import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.components.pressLong
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import java.time.Instant
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private enum class HomeFilter(val label: String) { All("All"), Shows("Shows"), Films("Films") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: RudderViewModel, nav: Nav) {
    val services by vm.services.collectAsState()
    val library by vm.library.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val queue by vm.queue.collectAsState()
    val loading by vm.loading.collectAsState()
    val requests by vm.requests.collectAsState()
    val transfer by vm.transfer.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val jelly by vm.jelly.collectAsState()
    val update by vm.update.collectAsState()
    var filter by rememberSaveable { mutableStateOf(HomeFilter.All) }
    var addMenu by remember { mutableStateOf(false) }
    var editCards by remember { mutableStateOf(false) }

    val hasTv = services.any { it.type == ServiceType.SONARR }
    val hasFilms = services.any { it.type == ServiceType.RADARR }
    val hasSeerr = services.any { it.type == ServiceType.SEERR }
    fun wanted(k: Kind) = filter == HomeFilter.All || (filter == HomeFilter.Shows) == (k == Kind.TV)
    val pending = requests.filter { it.pending }
    val watching = jelly?.watching.orEmpty()
    val downloading = queue
    val week = remember(calendar, filter) {
        val from = Instant.now().minusSeconds(3 * 3600)
        val to = Instant.now().plusSeconds(7 * 86_400)
        calendar.filter { it.date.isAfter(from) && it.date.isBefore(to) && wanted(it.kind) }.take(10)
    }
    val evening = LocalTime.now().hour >= 17

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = loading, onRefresh = { com.wellsey.rudder.ui.components.Buzz.ok(); vm.refreshAll() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(top = 8.dp, bottom = BottomBarSpace + 70.dp)
            ) {
                item {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.press { nav.menu() }.size(44.dp).glass(RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) { Icon(Icons.Rounded.Menu, "Your services", tint = Palette.Text) }
                        Spacer(Modifier.width(10.dp))
                        Text(if (evening) "Tonight" else "Today", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        NotificationBell(nav)
                        IconButton(onClick = { nav.open(Route.Search) }) { Icon(Icons.Rounded.Search, "Search everything", tint = Palette.Text) }
                        IconButton(onClick = { nav.open(Route.Settings) }) { Icon(Icons.Rounded.Settings, "Settings", tint = Palette.Dim) }
                    }
                }

                (com.wellsey.rudder.ui.theme.Say.greeting() ?: if (com.wellsey.rudder.Seasonal.christmas) com.wellsey.rudder.util.Fmt.xmasGreeting() else null)?.let { g ->
                    item { Text(g, color = Palette.Dim, fontSize = 15.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 4.dp)) }
                }
                if (services.isEmpty()) {
                    item { Welcome(nav) }
                    return@LazyColumn
                }

                // Anything that needs you, at the top, all in the same style
                val stuck = queue.count { it.stuck }
                if (pending.isNotEmpty() || stuck > 0 || update != null) item {
                    Column(Modifier.padding(horizontal = Gap.page).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (pending.isNotEmpty()) Banner(
                            com.wellsey.rudder.ui.theme.Say.requests(pending.size) ?: "${pending.size} ${if (pending.size == 1) "request" else "requests"} waiting for you",
                            "Review", Palette.Accent
                        ) { nav.tab(destination(ServiceType.SEERR)) }
                        if (stuck > 0) Banner(
                            com.wellsey.rudder.ui.theme.Say.stuck(stuck) ?: "$stuck ${if (stuck == 1) "download needs" else "downloads need"} a hand",
                            "Fix", Palette.Amber, leading = { Mascot(ServiceType.SONARR, 28.dp) }
                        ) { DownloadsPick.view.value = "queue"; nav.tab(Tab.Downloads) }
                        update?.let { u -> Banner("Rudder ${u.version} is ready to install", "Update", Palette.Accent) { nav.open(Route.Settings) } }
                    }
                }

                // The dashboard: four numbers that say how things are
                item {
                    val status by vm.status.collectAsState()
                    val checked = services.filter { it.type.ready }
                    val up = checked.count { status[it.id]?.online == true }
                    val down = checked.count { status[it.id]?.online == false }
                    val active = torrents.count { it.group == "Downloading" }
                    val nextUp = week.firstOrNull { it.date.isAfter(Instant.now()) }
                    Column(Modifier.padding(horizontal = Gap.page).padding(top = 14.dp)) {
                        TileRow {
                            StatTile(
                                "Services", if (status.isEmpty()) "Checking" else "$up of ${checked.size}", Modifier.weight(1f),
                                sub = when { status.isEmpty() -> null; down == 0 -> "All online"; down == 1 -> "1 can't be reached"; else -> "$down can't be reached" },
                                icon = Icons.Rounded.Dns, tint = if (down == 0) Palette.Green else Palette.Amber
                            ) { nav.menu() }
                            StatTile(
                                "Downloading", "${downloading.size.coerceAtLeast(active)}", Modifier.weight(1f),
                                sub = transfer?.takeIf { it.dlSpeed > 0 }?.let { Fmt.speed(it.dlSpeed) } ?: if (downloading.isEmpty() && active == 0) "Nothing right now" else "In the queue",
                                icon = Icons.Rounded.Download
                            ) { DownloadsPick.view.value = if (downloading.isEmpty() && active > 0) "torrents" else "queue"; nav.tab(Tab.Downloads) }
                        }
                        TileRow {
                            if (hasSeerr) StatTile(
                                "Requests", "${pending.size}", Modifier.weight(1f), sub = if (pending.isEmpty()) "None waiting" else "Waiting for you",
                                icon = Icons.Rounded.Inbox, tint = if (pending.isEmpty()) Palette.Accent else Palette.Amber
                            ) { nav.tab(destination(ServiceType.SEERR)) }
                            else StatTile(
                                "Library", "${library.size}", Modifier.weight(1f),
                                sub = listOfNotNull(
                                    library.count { it.kind == Kind.TV }.takeIf { hasTv }?.let { "$it shows" },
                                    library.count { it.kind == Kind.MOVIE }.takeIf { hasFilms }?.let { "$it films" }
                                ).joinToString(" · "),
                                icon = Icons.Rounded.VideoLibrary
                            ) { nav.tab(if (hasTv) Tab.Shows else Tab.Films) }
                            StatTile(
                                "Coming up", if (week.isEmpty()) "None" else "${week.size}", Modifier.weight(1f),
                                sub = nextUp?.let { "${Fmt.localDate(it.date).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK)} · ${it.title}" } ?: "This week",
                                icon = Icons.Rounded.CalendarMonth
                            ) { nav.tab(Tab.Calendar) }
                        }
                    }
                }

                if (watching.isNotEmpty()) {
                    item {
                        Box(Modifier.padding(horizontal = Gap.page).padding(top = 2.dp)) {
                            ListRow(
                                "${watching.size} watching now",
                                watching.take(2).joinToString(" · ") { "${it.user}: ${it.title}" },
                                leading = { Poster(watching.first().image, Modifier.width(34.dp).height(50.dp), corner = 7.dp) },
                            ) { nav.tab(destination(if (services.any { it.type == ServiceType.JELLYFIN }) ServiceType.JELLYFIN else ServiceType.JELLYSTAT)) }
                        }
                    }
                }

                // Downloading now, as posters with their progress
                if (downloading.isNotEmpty()) {
                    item {
                        SectionTitle("Downloading now", Modifier.padding(horizontal = Gap.page), "See all") { DownloadsPick.view.value = "queue"; nav.tab(Tab.Downloads) }
                        Shelf(downloading.map { q ->
                            val m = library.firstOrNull { it.serviceId == q.serviceId && it.id == q.mediaId }
                            val what = when (q.kind) { Kind.TV -> q.detail.substringBefore(" · "); Kind.MUSIC -> q.detail; Kind.MOVIE -> "Film" }
                            ShelfItem(
                                "q" + q.serviceId + q.id, m?.poster, q.title,
                                "$what · ${Fmt.timeLeft(q.timeLeft).ifBlank { "${(q.progress * 100).toInt()}%" }}",
                                badge = if (q.problem != null) "Problem" else null, badgeTint = Palette.Red, progress = q.progress,
                            ) { if (m != null) nav.open(Route.Detail(m.key)) else { DownloadsPick.view.value = "queue"; nav.tab(Tab.Downloads) } }
                        })
                    }
                }

                if (hasTv && hasFilms) {
                    item {
                        Row(Modifier.padding(start = Gap.page, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HomeFilter.entries.forEach { f -> Pill(f.label, filter == f) { filter = f } }
                        }
                    }
                }

                // Recently added to the library
                val recent = library.filter { wanted(it.kind) && it.have > 0 && it.added.isNotBlank() }.sortedByDescending { it.added }.take(15)
                if (recent.isNotEmpty()) item {
                    SectionTitle("Recently added", Modifier.padding(horizontal = Gap.page), "See all") { nav.tab(if (filter == HomeFilter.Films || !hasTv) Tab.Films else Tab.Shows) }
                    Shelf(recent.map { m ->
                        ShelfItem("r" + m.key, m.poster, m.title, listOfNotNull(m.year.takeIf { it > 0 }?.toString(), if (m.kind == Kind.TV) "Show" else "Film").joinToString(" · ")) {
                            nav.open(Route.Detail(m.key))
                        }
                    })
                }

                // This week
                item {
                    SectionTitle("This week", Modifier.padding(horizontal = Gap.page), "Calendar") { nav.tab(Tab.Calendar) }
                    if (week.isEmpty()) Text("Nothing coming out in the next seven days.", color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = Gap.page))
                    else Shelf(week.map { c ->
                        val d = Fmt.localDate(c.date)
                        val day = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK) + " " + d.dayOfMonth
                        val what = when (c.kind) { Kind.TV -> c.detail.substringBefore(" · "); Kind.MUSIC -> "Album"; Kind.MOVIE -> "Film" }
                        ShelfItem(
                            "c" + c.serviceId + c.mediaId + c.detail + c.date, c.poster, c.title,
                            "$day · $what" + if (c.kind == Kind.TV) " · ${Fmt.time(c.date)}" else "",
                            badge = if (c.hasFile) "Got it" else null, badgeTint = Palette.Green,
                        ) { if (c.kind == Kind.MUSIC) nav.tab(Tab.Music) else nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) }
                    })
                }

                item {
                    SectionTitle("Your services", Modifier.padding(horizontal = Gap.page), "Edit") { editCards = true }
                }
                item { HomeServiceCards(vm, nav, editCards) { editCards = false } }
            }
        }

        // The Add button floats above the tab bar.
        if (services.isNotEmpty() && (hasTv || hasFilms || hasSeerr)) {
            Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 20.dp, bottom = 86.dp)) {
                Row(
                    Modifier.press { addMenu = true }.height(56.dp).clip(RoundedCornerShape(28.dp)).background(Palette.Accent)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = Palette.OnAccent)
                    Spacer(Modifier.width(8.dp))
                    Text("Add", color = Palette.OnAccent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                    if (hasTv) DropdownMenuItem(text = { Text("Add a show") }, leadingIcon = { Icon(Icons.Rounded.Tv, null) }, onClick = { addMenu = false; nav.open(Route.Add(Kind.TV)) })
                    if (hasFilms) DropdownMenuItem(text = { Text("Add a film") }, leadingIcon = { Icon(Icons.Rounded.Movie, null) }, onClick = { addMenu = false; nav.open(Route.Add(Kind.MOVIE)) })
                    if (hasSeerr) DropdownMenuItem(text = { Text("Discover and request") }, leadingIcon = { Icon(Icons.Rounded.Explore, null) }, onClick = { addMenu = false; nav.tab(Tab.Discover) })
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, onSeeAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("See all", color = Palette.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.press(onClick = onSeeAll))
    }
}

@Composable
private fun Welcome(nav: Nav) {
    Column(
        Modifier.padding(20.dp).fillMaxWidth().glass().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Cap'n Rudd tips his hat when you arrive, and again whenever you tap him.
        var hello by remember { mutableStateOf(0) }
        var shows by remember { mutableStateOf(0) }
        com.wellsey.rudder.ui.components.ActingRig(
            com.wellsey.rudder.ui.components.MascotRigs.rudder, 160.dp, tap = hello, show = shows, seed = 5,
            modifier = Modifier.pressLong(onLongClick = { shows++ }, onClick = { hello++ }).semantics { contentDescription = "Cap'n Rudd, the Rudder otter" }
        )
        Text("Ahoy! I'm Cap'n Rudd.", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp))
        Text("Let's get your crew aboard.", color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
        Text(
            "Add Sonarr, Radarr, Seerr, qBittorrent, Jellyfin or Prowlarr to see your shows, films, requests and downloads. Already set up on another phone? Restore a backup in Settings.",
            color = Palette.Dim, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
        )
        Row(
            Modifier.press { nav.open(Route.EditService(null)) }.clip(RoundedCornerShape(50)).background(Palette.Accent)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Add, null, tint = Palette.OnAccent)
            Spacer(Modifier.width(6.dp))
            Text("Add a service", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold)
        }
    }
}
