package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.components.pressLong
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SearchField

private enum class Sort(val label: String) { Az("A–Z"), Added("Recently added"), Year("Newest"), Missing("Most missing"), Size("Biggest") }
private enum class LFilter { All, Missing, Unmonitored, Airing, Complete }

private fun LFilter.label(kind: Kind) = when (this) {
    LFilter.All -> "All"
    LFilter.Missing -> "Missing"
    LFilter.Unmonitored -> "Auto-download off"
    LFilter.Airing -> if (kind == Kind.TV) "Still airing" else "Coming soon"
    LFilter.Complete -> if (kind == Kind.TV) "Complete" else "Downloaded"
}

@Composable
fun LibraryScreen(vm: RudderViewModel, nav: Nav, kind: Kind) {
    val library by vm.library.collectAsState()
    val services by vm.services.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by com.wellsey.rudder.ui.components.rememberEnumPref("library.sort.$kind", Sort.Az)
    var filter by com.wellsey.rudder.ui.components.rememberEnumPref("library.filter.$kind", LFilter.All)
    var quick by remember { mutableStateOf<Media?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val has = services.any { it.type == if (kind == Kind.TV) com.wellsey.rudder.data.ServiceType.SONARR else com.wellsey.rudder.data.ServiceType.RADARR }

    val shown = remember(library, kind, query, sort, filter) {
        val q = query.trim().lowercase()
        val list = library.filter { it.kind == kind && (q.isEmpty() || it.title.lowercase().contains(q)) }.filter { m ->
            when (filter) {
                LFilter.All -> true
                LFilter.Missing -> m.monitored && !m.complete
                LFilter.Unmonitored -> !m.monitored
                LFilter.Airing -> if (kind == Kind.TV) m.status.lowercase() in setOf("continuing", "upcoming") else m.status.lowercase() != "released"
                LFilter.Complete -> m.complete
            }
        }
        when (sort) {
            Sort.Az -> list.sortedBy { ArrClient.sortTitle(it.title) }
            Sort.Added -> list.sortedByDescending { it.added }
            Sort.Year -> list.sortedByDescending { it.year }
            Sort.Missing -> list.sortedByDescending { it.missing }
            Sort.Size -> list.sortedByDescending { it.sizeOnDisk }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = BottomBarSpace),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScreenTitle(if (kind == Kind.TV) "TV Shows" else "Films", "${shown.size} ${if (kind == Kind.TV) "shows" else "films"}", Modifier.weight(1f))
                    if (vm.servicesFor(kind).isNotEmpty()) {
                        IconButton(onClick = { nav.open(Route.Add(kind)) }) {
                            Icon(Icons.Rounded.Add, if (kind == Kind.TV) "Add a show" else "Add a film", tint = Palette.Accent)
                        }
                    }
                }
                SearchField(query, { query = it }, if (kind == Kind.TV) "Search your shows" else "Search your films")
                androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LFilter.entries.size) { i -> val f = LFilter.entries[i]; Pill(f.label(kind), filter == f) { filter = f } }
                }
                androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    item { Text("Sort", color = Palette.Faint, fontSize = 12.sp) }
                    items(Sort.entries.size) { i ->
                        val o = Sort.entries[i]
                        Text(
                            o.label, fontSize = 13.sp, fontWeight = if (sort == o) FontWeight.Bold else FontWeight.Normal,
                            color = if (sort == o) Palette.Accent else Palette.Dim,
                            modifier = Modifier.press { sort = o }.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                if (!has) MascotEmpty(if (kind == Kind.TV) com.wellsey.rudder.data.ServiceType.SONARR else com.wellsey.rudder.data.ServiceType.RADARR, if (kind == Kind.TV) "No Sonarr yet" else "No Radarr yet", if (kind == Kind.TV) "Add Sonarr in Settings to see your shows here." else "Add Radarr in Settings to see your films here.")
            }
        }
        items(shown, key = { it.key }) { m -> PosterTile(m, onLong = { quick = m }) { nav.open(Route.Detail(m.key)) } }
    }
    quick?.let { m ->
        com.wellsey.rudder.ui.components.QuickActions(m.title, if (m.year > 0) "${m.year}" else "", mediaQuickActions(vm, nav, ctx, m)) { quick = null }
    }
}

@Composable
private fun PosterTile(m: Media, onLong: () -> Unit, onClick: () -> Unit) {
    Column(Modifier.pressLong(onLongClick = onLong, onClick = onClick)) {
        Box {
            Poster(m.poster, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            val badge = when {
                !m.monitored -> "Auto-download off" to Color(0xCC444C5C)
                m.complete -> null
                m.kind == Kind.TV -> "${m.missing} missing" to Palette.Red.copy(alpha = 0.9f)
                else -> "Missing" to Palette.Red.copy(alpha = 0.9f)
            }
            if (badge != null) {
                Text(
                    badge.first, color = Color.White, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(11.sp),
                    modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(50)).background(badge.second).padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
        }
        if (m.kind == Kind.TV && m.total > 0) {
            Progress(m.have.toFloat() / m.total, Modifier.padding(top = 6.dp), if (m.complete) Palette.Green else Palette.Accent)
        }
        Text(m.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
        Text(if (m.year > 0) "${m.year}" else "", color = Palette.Dim, fontSize = 12.sp)
    }
}
