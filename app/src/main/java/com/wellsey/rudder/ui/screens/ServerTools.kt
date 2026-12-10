package com.wellsey.rudder.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.AlertDialog
import com.wellsey.rudder.ui.components.Checkbox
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SearchField
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.components.rememberPref
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.wellsey.rudder.data.KumaClient
import com.wellsey.rudder.data.PContainer
import com.wellsey.rudder.data.PortainerClient
import com.wellsey.rudder.data.TautulliClient
import com.wellsey.rudder.data.TdarrClient

// ---------- Tautulli ----------

@Composable
fun TautulliView(s: ServiceConfig, header: @Composable () -> Unit) {
    var days by rememberPref("tautulli.days", "30")
    val d = rememberLoad(s.id to days, everyMs = 15_000) { TautulliClient(s).stats(days.toIntOrNull() ?: 30) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            header()
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("7" to "7 days", "30" to "30 days", "90" to "90 days", "365" to "Year")) { (k, l) -> Pill(l, days == k) { days = k } }
            }
            d.error?.let { Hint(it, Modifier.padding(top = 10.dp)) }
            if (d.data == null && d.error == null) Hint("Loading…", Modifier.padding(top = 10.dp))
        }
        val t = d.data ?: return@LazyColumn
        item { SectionHeader(if (t.playing.isEmpty()) "Watching now" else "Watching now · ${t.playing.size}") }
        if (t.playing.isEmpty()) item { Text("Nobody's watching right now.", color = Palette.Dim, fontSize = 14.sp) }
        items(t.playing) { PlayingCard(it) }
        t.tops.forEach { (title, rows) ->
            item {
                SectionHeader(title)
                RowList(rows.mapIndexed { i, (n, v) -> Triple("${i + 1}. $n", "", v) })
            }
        }
        if (t.history.isNotEmpty()) item {
            SectionHeader("Recently watched")
            RowList(t.history.map { h -> Triple(h.title, listOf(h.user, h.device).filter { it.isNotBlank() }.joinToString(" · "), listOf(Fmt.ago(h.when_), if (h.minutes > 0) "${h.minutes} min" else "").filter { it.isNotBlank() }.joinToString(" · ")) })
        }
    }
}

// ---------- Tdarr ----------

@Composable
fun TdarrView(s: ServiceConfig, header: @Composable () -> Unit) {
    val d = rememberLoad(s.id, everyMs = 5_000) { TdarrClient(s).stats() }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            header()
            d.error?.let { Hint(it) }
            if (d.data == null && d.error == null) Hint("Loading…")
        }
        val t = d.data ?: return@LazyColumn
        item {
            Tiles("Files" to "${t.files}", "Converted" to "${t.transcodes}", "Space saved" to "%.1f GB".format(t.savedGb))
            Spacer(Modifier.height(10.dp))
            Tiles("Waiting" to "${t.queued}", "Done" to "${t.done}", "Failed" to "${t.failed}")
            if (t.healthFailed > 0 || t.healthQueued > 0) {
                Spacer(Modifier.height(10.dp))
                Tiles("Health checks" to "${t.healthChecks}", "To check" to "${t.healthQueued}", "Unhealthy" to "${t.healthFailed}")
            }
            SectionHeader(if (t.workers.isEmpty()) "Working on" else "Working on · ${t.workers.size}")
            if (t.workers.isEmpty()) Text("No workers busy right now${if (t.nodes > 0) " (${t.nodes} ${if (t.nodes == 1) "node" else "nodes"} online)" else ""}.", color = Palette.Dim, fontSize = 14.sp)
        }
        items(t.workers) { w ->
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass().padding(14.dp)) {
                Text(w.file, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Progress(w.percent / 100f, Modifier.padding(top = 8.dp))
                Text(listOf("${w.percent.toInt()}%", w.type, w.node, w.eta.ifBlank { "" }.let { if (it.isNotBlank()) "ETA $it" else "" }).filter { it.isNotBlank() }.joinToString(" · "),
                    color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

// ---------- Uptime Kuma ----------

@Composable
fun KumaView(s: ServiceConfig, header: @Composable () -> Unit) {
    val d = rememberLoad(s.id, everyMs = 30_000) { KumaClient(s).monitors() }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            header()
            d.error?.let { Hint(it) }
            if (d.data == null && d.error == null) Hint("Loading…")
        }
        val list = d.data ?: return@LazyColumn
        item {
            val down = list.count { it.status == 0 }
            Tiles("Up" to "${list.count { it.status == 1 }}", "Down" to "$down", "Other" to "${list.count { it.status != 0 && it.status != 1 }}")
            SectionHeader("Monitors")
        }
        items(list) { m ->
            val colour = when (m.status) { 1 -> Palette.Green; 0 -> Palette.Red; else -> Palette.Amber }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(colour))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(m.name, color = Palette.Text, fontWeight = FontWeight.SemiBold)
                    Text(listOfNotNull(m.label, m.type.ifBlank { null }, m.certDays?.takeIf { it in 0..30 }?.let { "certificate ends in $it days" }).joinToString(" · "),
                        color = if (m.status == 0) Palette.Red else Palette.Dim, fontSize = 12.sp)
                }
                m.responseMs?.let { Text("$it ms", color = Palette.Faint, fontSize = 12.sp) }
            }
        }
    }
}

// ---------- Portainer ----------

@Composable
fun PortainerView(vm: RudderViewModel, s: ServiceConfig, header: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val d = rememberLoad(s.id to tick, everyMs = 15_000) { PortainerClient(s).containers() }
    var stopping by remember { mutableStateOf<Pair<PContainer, String>?>(null) }
    var query by remember { mutableStateOf("") }
    fun act(c: PContainer, action: String) {
        vm.viewModelScopeLaunch(ctx, "${action.replaceFirstChar { it.uppercase() }}ed ${c.name}".replace("Stoped", "Stopped")) {
            PortainerClient(s).act(c, action)
            tick++
        }
    }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)) {
        item {
            header()
            d.error?.let { Hint(it + if (it.contains("ertificate")) ". Use Portainer's http address (port 9000) instead of https." else "") }
            if (d.data == null && d.error == null) Hint("Loading…")
            d.data?.let { l ->
                Tiles("Running" to "${l.count { it.running }}", "Stopped" to "${l.count { !it.running }}", "Total" to "${l.size}")
                Spacer(Modifier.height(10.dp))
                SearchField(query, { query = it }, "Search containers")
                Spacer(Modifier.height(10.dp))
            }
        }
        val list = d.data.orEmpty().filter { query.isBlank() || it.name.contains(query, true) || it.image.contains(query, true) }
        val multi = d.data.orEmpty().map { it.endpoint }.distinct().size > 1
        items(list, key = { it.endpointId.toString() + it.id }) { c ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (c.running) Palette.Green else Palette.Faint))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(c.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(c.status, c.endpoint.takeIf { multi }).joinToString(" · "), color = Palette.Dim, fontSize = 12.sp, maxLines = 1)
                    Text(c.image, color = Palette.Faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (c.running) {
                    IconButton(onClick = { com.wellsey.rudder.ui.components.Undo.later("Restarting ${c.name}", emptySet()) { act(c, "restart"); null } }) { Icon(Icons.Rounded.RestartAlt, "Restart", tint = Palette.Dim) }
                    IconButton(onClick = { com.wellsey.rudder.ui.components.Undo.later("Stopping ${c.name}", emptySet()) { act(c, "stop"); null } }) { Icon(Icons.Rounded.Stop, "Stop", tint = Palette.Dim) }
                } else IconButton(onClick = { act(c, "start") }) { Icon(Icons.Rounded.PlayArrow, "Start", tint = Palette.Accent) }
            }
        }
    }
    stopping?.let { (c, action) ->
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text("${action.replaceFirstChar { it.uppercase() }} ${c.name}?") },
            confirmButton = { TextButton(onClick = { stopping = null; act(c, action) }) { Text(action.replaceFirstChar { it.uppercase() }, color = if (action == "stop") Palette.Red else Palette.Accent) } },
            dismissButton = { TextButton(onClick = { stopping = null }) { Text("Cancel") } }
        )
    }
}
