package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Episode
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt

/** Every episode in one season, with monitoring, searching and file controls. */
@Composable
fun SeasonScreen(vm: RudderViewModel, key: String, season: Int, nav: Nav) {
    val ctx = LocalContext.current
    val library by vm.library.collectAsState()
    val show = library.firstOrNull { it.key == key }
    val serviceId = key.substringBeforeLast(":")
    val seriesId = key.substringAfterLast(":").toIntOrNull() ?: 0
    var episodes by remember { mutableStateOf<List<Episode>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf<Episode?>(null) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

    LaunchedEffect(key, season, reload) {
        val c = vm.client(serviceId) ?: return@LaunchedEffect
        try {
            episodes = c.episodes(seriesId).filter { it.season == season }.sortedByDescending { it.number }
            error = null
        } catch (e: Exception) {
            error = Http.friendly(e)
        }
    }

    val seasonInfo = show?.seasons?.firstOrNull { it.number == season }
    val seasonName = if (season == 0) "Specials" else "Season $season"

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)
        ) {
            item {
                IconButton(onClick = nav.back) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                ScreenTitle(seasonName, show?.title)
                val eps = episodes
                if (eps != null && eps.isNotEmpty()) {
                    val have = eps.count { it.hasFile }
                    Text("$have of ${eps.size} episodes · ${Fmt.bytes(eps.sumOf { it.size })}", color = Palette.Dim, fontSize = 13.sp)
                    Progress(have.toFloat() / eps.size, Modifier.padding(top = 8.dp), if (have == eps.size) Palette.Green else Palette.Accent)
                }
                Row(Modifier.padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val on = seasonInfo?.monitored == true
                    Pill(if (on) "Auto-download on" else "Auto-download off", on) {
                        vm.act(serviceId, { err -> if (err != null) toast(err) else reload++ }) { it.setSeasonMonitored(seriesId, season, !on) }
                    }
                    Pill("Search season", false) {
                        vm.act(serviceId, { err -> toast(err ?: "Searching for $seasonName") }, refresh = false) { it.searchSeason(seriesId, season) }
                    }
                    Pill("Choose release", false) {
                        nav.open(Route.Releases(serviceId, "seriesId=$seriesId&seasonNumber=$season", show?.title ?: "Releases", "$seasonName · season packs"))
                    }
                }
                error?.let { Hint(it, Modifier.padding(top = 8.dp)) }
                if (episodes == null && error == null) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Palette.Accent)
                    }
                }
            }
            items(episodes.orEmpty(), key = { it.id }) { ep ->
                EpisodeRow(
                    ep,
                    onMonitor = {
                        vm.act(serviceId, { err ->
                            if (err != null) toast(err)
                            else episodes = episodes?.map { if (it.id == ep.id) it.copy(monitored = !ep.monitored) else it }
                        }, refresh = false) { it.setEpisodesMonitored(listOf(ep.id), !ep.monitored) }
                    },
                    onSearch = {
                        vm.act(serviceId, { err -> toast(err ?: "Searching for episode ${ep.number}") }, refresh = false) { it.searchEpisodes(listOf(ep.id)) }
                    },
                    onChoose = {
                        nav.open(Route.Releases(serviceId, "episodeId=${ep.id}", show?.title ?: "Releases", "S%02dE%02d · %s".format(ep.season, ep.number, ep.title)))
                    },
                    onDelete = { confirmDelete = ep },
                    loadFile = {
                        com.wellsey.rudder.data.ServiceStore.get(serviceId)?.let { com.wellsey.rudder.data.ArrClient(it).episodeFile(ep.fileId) }
                    },
                )
            }
        }
    }

    confirmDelete?.let { ep ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(com.wellsey.rudder.ui.theme.Say.delete() ?: "Delete this file?") },
            text = { Text("Episode ${ep.number}, ${ep.title}. ${ep.quality} · ${Fmt.bytes(ep.size)}. Sonarr will download it again if auto-download is on for this episode.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    vm.act(serviceId, { err -> if (err != null) toast(err) else { toast("Deleted"); reload++ } }) { it.deleteEpisodeFile(ep.fileId) }
                }) { Text("Delete", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EpisodeRow(
    ep: Episode, onMonitor: () -> Unit, onSearch: () -> Unit, onChoose: () -> Unit, onDelete: () -> Unit,
    loadFile: suspend () -> org.json.JSONObject?,
) {
    var menu by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    Column(Modifier.press { open = !open }.fillMaxWidth().padding(bottom = 8.dp).glass().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(
                    when {
                        ep.hasFile -> Palette.Green.copy(alpha = 0.18f)
                        ep.monitored && ep.aired -> Palette.Red.copy(alpha = 0.16f)
                        else -> Palette.Wash.copy(alpha = 0.08f)
                    }
                ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${ep.number}", fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(14.sp),
                    color = when {
                        ep.hasFile -> Palette.Green
                        ep.monitored && ep.aired -> Palette.Red
                        else -> Palette.Dim
                    }
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ep.title.ifBlank { "Episode ${ep.number}" }, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val status = when {
                    ep.hasFile -> listOf(ep.quality, Fmt.bytes(ep.size)).filter { it.isNotBlank() }.joinToString(" · ")
                    !ep.aired -> ep.airDate?.let { "Airs ${Fmt.day(Fmt.localDate(it))} · ${Fmt.time(it)}" } ?: "Not aired yet"
                    ep.monitored -> "Missing"
                    else -> "Missing · won't auto-download"
                }
                Text(
                    status, fontSize = 12.sp, maxLines = 1,
                    color = if (!ep.hasFile && ep.aired && ep.monitored) Palette.Red else Palette.Dim
                )
            }
            IconButton(onClick = onMonitor) {
                Icon(
                    if (ep.monitored) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    if (ep.monitored) "Stop auto-downloading" else "Auto-download this",
                    tint = if (ep.monitored) Palette.Accent else Palette.Faint
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Palette.Dim) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Search automatically") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, onClick = { menu = false; onSearch() })
                    DropdownMenuItem(text = { Text("Choose a release") }, leadingIcon = { Icon(Icons.Rounded.ManageSearch, null) }, onClick = { menu = false; onChoose() })
                    if (ep.hasFile && ep.fileId > 0) {
                        DropdownMenuItem(text = { Text("Delete file") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
        }
        if (open) {
            val aired = ep.airDate?.let { "Aired ${Fmt.day(Fmt.localDate(it))}" }
            Text(
                listOfNotNull(aired, ep.overview.ifBlank { null }).joinToString("\n"),
                color = Palette.Dim, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp, end = 10.dp)
            )
            // The file itself: format, audio, subtitles and the rest, fetched when you open the episode
            if (ep.hasFile && ep.fileId > 0) {
                val rows by androidx.compose.runtime.produceState<List<com.wellsey.rudder.data.FileDetails.Row>?>(null, ep.fileId) {
                    value = runCatching { com.wellsey.rudder.data.FileDetails.rows(loadFile()) }.getOrDefault(emptyList())
                }
                Text("FILE", color = Palette.Faint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                when {
                    rows == null -> Text("Getting the file details…", color = Palette.Faint, fontSize = 13.sp)
                    rows!!.isEmpty() -> Text("Couldn't get the file details", color = Palette.Faint, fontSize = 13.sp)
                    else -> com.wellsey.rudder.ui.components.FileDetailsList(rows!!, Modifier.padding(end = 10.dp))
                }
            }
        }
    }
}
