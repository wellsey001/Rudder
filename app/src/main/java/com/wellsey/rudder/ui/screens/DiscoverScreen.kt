package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.SeerrMedia
import com.wellsey.rudder.data.SeerrSeason
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SearchField
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.theme.LocalRudder
import kotlinx.coroutines.delay

private val ROWS = listOf("trending" to "Trending", "movies" to "Popular films", "tv" to "Popular shows", "movies/upcoming" to "Coming soon")

/** Browse and request through Seerr, the way your users do. */
@Composable
fun DiscoverPage(vm: RudderViewModel, nav: Nav, toRequests: () -> Unit) {
    val rows by vm.discover.collectAsState()
    val seerr = vm.seerr().firstOrNull()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SeerrMedia>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.loadDiscover() }
    LaunchedEffect(query) {
        if (query.isBlank() || seerr == null) {
            results = null
            return@LaunchedEffect
        }
        delay(450) // wait until you stop typing
        try {
            results = SeerrClient(seerr).search(query)
            error = null
        } catch (e: Exception) {
            error = Http.friendly(e)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            ScreenTitle("Discover", "Find something and request it")
            RequestsSwitch(true) { if (!it) toRequests() }
            if (seerr == null) {
                if (vm.services.value.none { it.type == com.wellsey.rudder.data.ServiceType.RADARR })
                    MascotEmpty(com.wellsey.rudder.data.ServiceType.SEERR, "No Seerr yet", "Add Seerr in Settings to browse and request from here, or Radarr to see what's trending.")
                return@item
            }
            SearchField(query, { query = it }, "Search films and shows")
            error?.let { Hint(it, Modifier.padding(top = 10.dp)) }
        }
        if (seerr == null) {
            radarrDiscover(vm, nav, all = true)
            return@LazyColumn
        }
        val found = results
        if (found != null) {
            item { SectionHeader("${found.size} results") }
            items(found.chunked(3), key = { row -> row.joinToString { it.key } }) { row ->
                Row(Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { m -> MediaTile(m, Modifier.weight(1f)) { nav.open(Route.SeerrItem(seerr.id, m)) } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            return@LazyColumn
        }
        if (rows.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Palette.Accent) } }
        }
        ROWS.forEach { (k, label) ->
            val list = rows[k].orEmpty()
            if (list.isEmpty()) return@forEach
            item(key = "h$k") { SectionHeader(label) }
            item(key = "r$k") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.key }) { m -> MediaTile(m, Modifier.width(112.dp)) { nav.open(Route.SeerrItem(seerr.id, m)) } }
                }
            }
        }
        // Radarr's "films like ones you have", which Seerr doesn't offer.
        radarrDiscover(vm, nav, all = false)
    }
}

/** Radarr's discovery lists, cached while the app's open. */
object RadarrDiscover {
    var rows: Map<String, List<com.wellsey.rudder.data.Media>>? = null
    var at = 0L
}

/** Trending, popular and recommended films straight from Radarr (no Seerr needed). Tapping one opens Add with it filled in. */
private fun androidx.compose.foundation.lazy.LazyListScope.radarrDiscover(vm: RudderViewModel, nav: Nav, all: Boolean) {
    item(key = "radarr-discover") {
        val radarr = vm.services.value.firstOrNull { it.type == com.wellsey.rudder.data.ServiceType.RADARR } ?: return@item
        var rows by remember { mutableStateOf(RadarrDiscover.rows) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(radarr.id) {
            if (rows == null || System.currentTimeMillis() - RadarrDiscover.at > 30 * 60_000) {
                runCatching { com.wellsey.rudder.data.ArrClient(radarr).discover() }
                    .onSuccess { RadarrDiscover.rows = it; RadarrDiscover.at = System.currentTimeMillis(); rows = it }
                    .onFailure { failed = true }
            }
        }
        val shown = rows?.filterKeys { all || it == "Because you have these" }
        if (shown == null && all && !failed) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Palette.Accent) }
        if (failed && all) Hint("Radarr couldn't fetch its discovery lists. They need Radarr 5 or newer.", Modifier.padding(top = 10.dp))
        shown?.forEach { (label, list) ->
            SectionHeader(if (all) label else "Films like ones you have")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(list, key = { it.raw.optInt("tmdbId") }) { m ->
                    Column(Modifier.width(112.dp).press { nav.open(Route.Add(com.wellsey.rudder.data.Kind.MOVIE, m.title)) }) {
                        Poster(m.poster, Modifier.fillMaxWidth().height(168.dp))
                        Text(m.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        if (m.year > 0) Text("${m.year}", color = Palette.Dim, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaTile(m: SeerrMedia, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.press(onClick = onClick)) {
        Box {
            Poster(m.poster, Modifier.fillMaxWidth().height(168.dp))
            m.statusLabel?.let { StatusChip(m, Modifier.padding(6.dp)) }
        }
        Text(m.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(listOfNotNull(m.year.ifBlank { null }, if (m.tv) "TV" else "Film").joinToString(" · "), color = Palette.Dim, fontSize = 12.sp)
    }
}

@Composable
private fun StatusChip(m: SeerrMedia, modifier: Modifier = Modifier) {
    val label = m.statusLabel ?: return
    val bg = when (m.status) {
        5 -> Palette.Green
        4 -> Palette.Green.copy(alpha = 0.8f)
        else -> Palette.Accent
    }
    Text(
        if (label == "Waiting for approval") "Pending" else label, color = Color.White, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(11.sp),
        modifier = modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 7.dp, vertical = 5.dp)
    )
}

/** One film or show from Discover, with a Request button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeerrItemScreen(vm: RudderViewModel, serviceId: String, media: SeerrMedia, nav: Nav) {
    val ctx = LocalContext.current
    val bg = LocalRudder.current.bg
    var m by remember { mutableStateOf(media) }
    var seasons by remember { mutableStateOf<List<SeerrSeason>?>(null) }
    var picked by remember { mutableStateOf(setOf<Int>()) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(media.key) {
        if (!media.tv) return@LaunchedEffect
        val s = com.wellsey.rudder.data.ServiceStore.get(serviceId) ?: return@LaunchedEffect
        runCatching { SeerrClient(s).seasons(media.tmdbId) }.getOrNull()?.let {
            seasons = it
            picked = it.map { s -> s.number }.toSet()
        }
    }

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(260.dp)) {
                    AsyncImage(m.backdrop ?: m.poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.35f to Color.Transparent, 1f to bg)))
                    IconButton(onClick = nav.back, modifier = Modifier.statusBarsPadding().padding(8.dp)) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 20.dp).offset(y = (-60).dp), verticalAlignment = Alignment.Bottom) {
                    Poster(m.poster, Modifier.width(104.dp).height(156.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
                        Text(
                            listOfNotNull(m.year.ifBlank { null }, if (m.tv) "TV show" else "Film", m.rating.takeIf { it > 0 }?.let { "★ %.1f".format(it) }).joinToString(" · "),
                            color = Palette.Dim, fontSize = 13.sp
                        )
                        StatusChip(m, Modifier.padding(top = 6.dp))
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp).offset(y = (-44).dp)) {
                    if (m.overview.isNotBlank()) Text(m.overview, color = Palette.Dim, fontSize = 15.sp, lineHeight = 22.sp)
                    val list = seasons
                    if (m.tv && m.requestable) {
                        SectionHeader("Seasons to request")
                        if (list == null) {
                            CircularProgressIndicator(color = Palette.Accent, modifier = Modifier.padding(8.dp))
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill("All", picked.size == list.size) { picked = if (picked.size == list.size) emptySet() else list.map { it.number }.toSet() }
                                list.forEach { s ->
                                    Pill("Season ${s.number}", s.number in picked) { picked = if (s.number in picked) picked - s.number else picked + s.number }
                                }
                            }
                        }
                    }
                    if (m.requestable) {
                        val ready = !busy && (!m.tv || picked.isNotEmpty())
                        Text(
                            if (busy) "Requesting…" else "Request",
                            color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.press(enabled = ready) {
                                    busy = true
                                    vm.seerrAct(serviceId, { err ->
                                        busy = false
                                        if (err == null) m = m.copy(status = 3)
                                        Toast.makeText(ctx, err ?: "Requested ${m.title}", Toast.LENGTH_SHORT).show()
                                    }) { it.request(m, picked.sorted()) }
                                }.padding(top = 22.dp).fillMaxWidth().clip(RoundedCornerShape(50))
                                .background(if (ready) Palette.Accent else Palette.Accent.copy(alpha = 0.4f))
                                .padding(vertical = 14.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    } else {
                        Text(
                            when (m.status) {
                                5 -> "Already in your library."
                                2 -> "Someone's already asked for this; it's waiting for approval."
                                else -> "Already requested and on its way."
                            },
                            color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 22.dp)
                        )
                    }
                }
            }
        }
    }
}
