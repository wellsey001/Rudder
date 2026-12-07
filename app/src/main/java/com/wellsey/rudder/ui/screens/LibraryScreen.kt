package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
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
import androidx.compose.material3.IconButton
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

private enum class Sort(val label: String) { Az("A–Z"), Added("Recently added"), Missing("Missing") }

@Composable
fun LibraryScreen(vm: RudderViewModel, nav: Nav, kind: Kind) {
    val library by vm.library.collectAsState()
    val services by vm.services.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Sort.Az) }
    val has = services.any { it.type == if (kind == Kind.TV) com.wellsey.rudder.data.ServiceType.SONARR else com.wellsey.rudder.data.ServiceType.RADARR }

    val shown = remember(library, kind, query, sort) {
        val q = query.trim().lowercase()
        val list = library.filter { it.kind == kind && (q.isEmpty() || it.title.lowercase().contains(q)) }
        when (sort) {
            Sort.Az -> list.sortedBy { ArrClient.sortTitle(it.title) }
            Sort.Added -> list.sortedByDescending { it.added }
            Sort.Missing -> list.filter { it.monitored && !it.complete }.sortedByDescending { it.missing }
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
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sort.entries.forEach { s -> Pill(s.label, sort == s) { sort = s } }
                }
                if (!has) MascotEmpty(if (kind == Kind.TV) com.wellsey.rudder.data.ServiceType.SONARR else com.wellsey.rudder.data.ServiceType.RADARR, if (kind == Kind.TV) "No Sonarr yet" else "No Radarr yet", if (kind == Kind.TV) "Add Sonarr in Settings to see your shows here." else "Add Radarr in Settings to see your films here.")
            }
        }
        items(shown, key = { it.key }) { m -> PosterTile(m) { nav.open(Route.Detail(m.key)) } }
    }
}

@Composable
private fun PosterTile(m: Media, onClick: () -> Unit) {
    Column(Modifier.press(onClick = onClick)) {
        Box {
            Poster(m.poster, Modifier.fillMaxWidth().aspectRatio(2f / 3f))
            val badge = when {
                !m.monitored -> "Unmonitored" to Color(0xCC444C5C)
                m.complete -> null
                m.kind == Kind.TV -> "${m.missing} missing" to Palette.Red.copy(alpha = 0.9f)
                else -> "Missing" to Palette.Red.copy(alpha = 0.9f)
            }
            if (badge != null) {
                Text(
                    badge.first, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(6.dp).clip(RoundedCornerShape(50)).background(badge.second).padding(horizontal = 7.dp, vertical = 2.dp)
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
