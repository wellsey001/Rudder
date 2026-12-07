package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Reach
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.ServiceBadge
import com.wellsey.rudder.ui.components.Wordmark
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import java.time.Instant

@Composable
fun HomeScreen(vm: RudderViewModel, nav: Nav) {
    val services by vm.services.collectAsState()
    val status by vm.status.collectAsState()
    val routes by Reach.routes.collectAsState()
    val library by vm.library.collectAsState()
    val calendar by vm.calendar.collectAsState()
    val queue by vm.queue.collectAsState()
    val loading by vm.loading.collectAsState()
    val requests by vm.requests.collectAsState()
    val transfer by vm.transfer.collectAsState()
    val torrents by vm.torrents.collectAsState()
    val pendingRequests = requests.filter { it.pending }
    val jelly by vm.jelly.collectAsState()
    val update by vm.update.collectAsState()
    val watching = jelly?.watching.orEmpty()
    val upcoming = remember(calendar) { calendar.filter { it.date.isAfter(Instant.now().minusSeconds(3 * 3600)) }.take(8) }
    val shows = library.count { it.kind == Kind.TV }
    val films = library.count { it.kind == Kind.MOVIE }
    val missingEps = library.filter { it.kind == Kind.TV && it.monitored }.sumOf { it.missing }
    val missingFilms = library.count { it.kind == Kind.MOVIE && it.monitored && !it.complete }
    val bar by TabPrefs.bar.collectAsState()
    // Tabs you've taken out of the bar are still a tap away here.
    val extraTabs = Tab.entries.filter { t -> t !in bar && (t.needs.isEmpty() || services.any { it.type in t.needs }) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                Wordmark(Fmt.greeting(), Modifier.weight(1f), spinning = loading)
                IconButton(onClick = { vm.refreshAll() }, modifier = Modifier.padding(top = 10.dp)) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = if (loading) Palette.Accent else Palette.Dim)
                }
                IconButton(onClick = { nav.open(Route.Settings) }, modifier = Modifier.padding(top = 10.dp)) {
                    Icon(Icons.Rounded.Settings, "Settings", tint = Palette.Dim)
                }
            }
        }

        if (services.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 24.dp).glass().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Let's get you set up", color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Add Sonarr, Radarr, Seerr, qBittorrent, Jellyfin or Prowlarr to see your library, requests, what's coming up and what's downloading. Already set up on another phone? Restore a backup in Settings.",
                        color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
                    )
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Palette.Accent)
                            .clickable { nav.open(Route.EditService(null)) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = Palette.OnAccent)
                        Spacer(Modifier.width(6.dp))
                        Text("Add a service", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            return@LazyColumn
        }

        item { SectionHeader("Services") }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(services, key = { it.id }) { s ->
                    val st = status[s.id]
                    val where = when {
                        !s.type.ready -> "Coming soon"
                        st == null -> "Checking…"
                        !st.online -> "Offline"
                        routes[s.id]?.home == false -> "Away"
                        else -> "Home"
                    }
                    Row(
                        Modifier.glass().clickable { nav.open(Route.EditService(s.id)) }.padding(start = 10.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ServiceBadge(s.type, 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(s.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(7.dp).clip(CircleShape).background(
                                        when (where) {
                                            "Home", "Away" -> Palette.Green
                                            "Offline" -> Palette.Red
                                            else -> Palette.Faint
                                        }
                                    )
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(where, color = Palette.Dim, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Shows", "$shows", if (missingEps > 0) "$missingEps episodes missing" else "All caught up", Modifier.weight(1f)) {
                    nav.tab(Tab.Library)
                }
                Stat("Films", "$films", if (missingFilms > 0) "$missingFilms missing" else "All caught up", Modifier.weight(1f)) {
                    nav.tab(Tab.Library)
                }
            }
        }

        if (extraTabs.isNotEmpty()) {
            item {
                LazyRow(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(extraTabs, key = { "t" + it.name }) { t ->
                        Row(
                            Modifier.glass(RoundedCornerShape(50)).clickable { nav.tab(t) }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(t.icon, null, tint = Palette.Accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(t.label, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }

        update?.let { u ->
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp).glass(fill = Palette.Accent.copy(alpha = 0.16f))
                        .clickable { nav.open(Route.Settings) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Rudder ${u.version} is available", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                        Text("Tap to update in Settings", color = Palette.Dim, fontSize = 13.sp)
                    }
                }
            }
        }

        if (watching.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp).glass().clickable { nav.tab(Tab.Server) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Poster(watching.first().image, Modifier.width(40.dp).height(60.dp), corner = 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${watching.size} watching now", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                        Text(
                            watching.take(2).joinToString(" · ") { "${it.user}: ${it.title}" },
                            color = Palette.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (pendingRequests.isNotEmpty()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp).glass(fill = Palette.Accent.copy(alpha = 0.16f))
                        .clickable { nav.tab(Tab.Requests) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Inbox, null, tint = Palette.Accent)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${pendingRequests.size} ${if (pendingRequests.size == 1) "request" else "requests"} waiting",
                            color = Palette.Text, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            pendingRequests.take(3).joinToString(", ") { it.title },
                            color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Downloading", Modifier.weight(1f))
                if (queue.isNotEmpty() || torrents.isNotEmpty()) {
                    Text("See all", color = Palette.Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp).clickable { nav.tab(Tab.Downloads) })
                }
            }
        }
        transfer?.let { t ->
            item {
                Text(
                    "qBittorrent  ↓ ${Fmt.speed(t.dlSpeed)}  ↑ ${Fmt.speed(t.upSpeed)}" +
                        " · ${torrents.count { it.group == "Downloading" }} downloading" + if (t.altSpeed) " · slow mode" else "",
                    color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp)
                )
            }
        }
        if (queue.isEmpty()) {
            item { Text("Nothing downloading right now.", color = Palette.Dim, fontSize = 14.sp) }
        } else {
            items(queue.take(3), key = { "q" + it.serviceId + it.id }) { q ->
                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(14.dp)) {
                    Text(q.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(q.detail, color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Progress(q.progress)
                    Text(
                        "${(q.progress * 100).toInt()}% · ${Fmt.timeLeft(q.timeLeft).ifBlank { q.status }}",
                        color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Coming up", Modifier.weight(1f))
                if (upcoming.isNotEmpty()) {
                    Text("Calendar", color = Palette.Accent, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp).clickable { nav.tab(Tab.Calendar) })
                }
            }
        }
        if (upcoming.isEmpty()) {
            item { Text("Nothing in the next two weeks.", color = Palette.Dim, fontSize = 14.sp) }
        } else {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(upcoming, key = { "c" + it.serviceId + it.mediaId + it.detail + it.date }) { c ->
                        Column(
                            Modifier.width(118.dp).clickable { nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) }
                        ) {
                            Box {
                                Poster(c.poster, Modifier.width(118.dp).height(176.dp))
                                if (c.hasFile) {
                                    Text(
                                        "Got it", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(50)).background(Palette.Green).padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Text(c.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                            Text(
                                "${Fmt.day(Fmt.localDate(c.date))}${if (c.kind == Kind.TV) " · " + Fmt.time(c.date) else ""}",
                                color = Palette.Dim, fontSize = 12.sp, maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, note: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.glass().clickable(onClick = onClick).padding(16.dp)) {
        Text(label, color = Palette.Dim, fontSize = 13.sp)
        Text(value, color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(note, color = Palette.Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
