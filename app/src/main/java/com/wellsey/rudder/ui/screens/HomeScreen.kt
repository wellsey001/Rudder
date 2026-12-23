package com.wellsey.rudder.ui.screens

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

                if (pending.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.press { nav.tab(destination(ServiceType.SEERR)) }.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                .background(Palette.Accent.copy(alpha = 0.14f)).border(1.dp, Palette.Accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Palette.Accent))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                com.wellsey.rudder.ui.theme.Say.requests(pending.size) ?: "${pending.size} ${if (pending.size == 1) "request" else "requests"} waiting for you",
                                color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f)
                            )
                            Text("Review", color = Palette.Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }

                val stuck = queue.count { it.stuck }
                if (stuck > 0) {
                    item {
                        Row(
                            Modifier.press { DownloadsPick.view.value = "queue"; nav.tab(Tab.Downloads) }.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Mascot(ServiceType.SONARR, 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                com.wellsey.rudder.ui.theme.Say.stuck(stuck) ?: "$stuck ${if (stuck == 1) "download needs" else "downloads need"} a hand",
                                color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f)
                            )
                            Text("Fix", color = Palette.Amber, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }

                update?.let { u ->
                    item {
                        Row(
                            Modifier.press { nav.open(Route.Settings) }.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 13.dp)
                        ) {
                            Text("Rudder ${u.version} is ready to install", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                            Text("Update", color = Palette.Accent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }

                if (watching.isNotEmpty()) {
                    item {
                        Row(
                            Modifier.press { nav.tab(destination(if (services.any { it.type == ServiceType.JELLYFIN }) ServiceType.JELLYFIN else ServiceType.JELLYSTAT)) }.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(14.dp))
                                
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Poster(watching.first().image, Modifier.width(34.dp).height(50.dp), corner = 7.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${watching.size} watching now", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                                Text(
                                    watching.take(2).joinToString(" · ") { "${it.user}: ${it.title}" },
                                    color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Your services", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("Edit", color = Palette.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.press { editCards = true })
                    }
                }
                item { HomeServiceCards(vm, nav, editCards) { editCards = false } }

                item { Heading("Downloading now") { DownloadsPick.view.value = if (downloading.isEmpty() && torrents.any { it.group == "Downloading" }) "torrents" else "queue"; nav.tab(Tab.Downloads) } }
                if (downloading.isEmpty()) {
                    item {
                        val t = transfer
                        val active = torrents.count { it.group == "Downloading" }
                        Text(
                            if (t != null && active > 0) "Nothing from Sonarr or Radarr. qBittorrent has $active going at ${Fmt.speed(t.dlSpeed)}."
                            else com.wellsey.rudder.ui.theme.Say.nothingDownloading() ?: "Nothing downloading right now.",
                            color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }
                } else {
                    item {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(downloading, key = { "q" + it.serviceId + it.id }) { q ->
                                val m = library.firstOrNull { it.serviceId == q.serviceId && it.id == q.mediaId }
                                Column(Modifier.press { if (m != null) nav.open(Route.Detail(m.key)) else { DownloadsPick.view.value = "queue"; nav.tab(Tab.Downloads) } }.width(112.dp)) {
                                    Box(Modifier.fillMaxWidth().height(164.dp)) {
                                        Poster(m?.poster, Modifier.fillMaxSize())
                                        if (m?.poster == null) {
                                            Text(
                                                q.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 16.sp,
                                                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                                            )
                                        }
                                        if (q.problem != null) {
                                            Text(
                                                "Problem", color = Color.White, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(11.sp),
                                                modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(50)).background(Palette.Red).padding(horizontal = 7.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Progress(q.progress, Modifier.padding(top = 6.dp))
                                    val what = when (q.kind) { Kind.TV -> q.detail.substringBefore(" · "); Kind.MUSIC -> q.detail; Kind.MOVIE -> "Film" }
                                    Text(
                                        "$what · ${Fmt.timeLeft(q.timeLeft).ifBlank { "${(q.progress * 100).toInt()}%" }}",
                                        color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (hasTv && hasFilms) {
                    item {
                            Row(Modifier.padding(start = 20.dp, top = 22.dp).glass(RoundedCornerShape(14.dp)).padding(4.dp)) {
                                HomeFilter.entries.forEach { f ->
                                    val on = filter == f
                                    Text(
                                        f.label, color = if (on) Palette.OnAccent else Palette.Dim, fontSize = 13.sp,
                                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier.press { filter = f }.clip(RoundedCornerShape(10.dp)).background(if (on) Palette.Accent else Color.Transparent)
                                            .padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }
                    }
                }
                item { Heading("This week") { nav.tab(Tab.Calendar) } }
                if (week.isEmpty()) {
                    item { Text("Nothing coming out in the next seven days.", color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp)) }
                }
                items(week, key = { "c" + it.serviceId + it.mediaId + it.detail + it.date }) { c ->
                    val d = Fmt.localDate(c.date)
                    val banner = c.banner
                    // With a backdrop picture, the row sits on it like a banner; text stays on a dark fade.
                    val open = { if (c.kind == Kind.MUSIC) nav.tab(Tab.Music) else nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) }
                    // The banner card lines up with the page's 20dp edges, and the press squish is centred on the card itself.
                    androidx.compose.foundation.layout.Box(
                        if (banner != null) Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp)).press { open() }
                        else Modifier.press { open() }.fillMaxWidth()
                    ) {
                    if (banner != null) {
                        // Backdrops are wide pictures; the middle band is where the people and the action usually are.
                        coil.compose.AsyncImage(
                            banner, null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            alignment = androidx.compose.ui.Alignment.Center
                        )
                        androidx.compose.foundation.layout.Box(
                            Modifier.matchParentSize().background(
                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                    0f to Color(0xE60E111A), 0.5f to Color(0x990E111A), 1f to Color(0x1A0E111A)
                                )
                            )
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().then(if (banner != null) Modifier.height(88.dp) else Modifier)
                            .padding(horizontal = if (banner != null) 12.dp else 20.dp, vertical = if (banner != null) 0.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            Modifier.width(48.dp).height(56.dp).then(
                                if (banner != null) Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.13f)) else Modifier.glass(RoundedCornerShape(12.dp))
                            ),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                        ) {
                            Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK).uppercase(), color = if (banner != null) Color(0xFFC9D2E3) else Palette.Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text("${d.dayOfMonth}", color = if (banner != null) Color.White else Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Poster(c.poster, Modifier.width(38.dp).height(56.dp), corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, color = if (banner != null) Color.White else Palette.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                when (c.kind) { Kind.TV -> "${c.detail.substringBefore(" · ")} · ${Fmt.time(c.date)}"; Kind.MUSIC -> "Album · ${c.detail}"; Kind.MOVIE -> "Film · ${c.detail}" },
                                color = if (banner != null) Color(0xFFD3DAE6) else Palette.Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (c.hasFile) {
                            Text(
                                "Got it", color = Palette.Green, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Green.copy(alpha = 0.15f)).padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                    }
                }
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
