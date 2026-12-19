package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.text.style.TextAlign
import com.wellsey.rudder.ui.components.press
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wellsey.rudder.data.Container
import com.wellsey.rudder.data.JellyStats
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.TopItem
import com.wellsey.rudder.data.UDisk
import com.wellsey.rudder.data.UnraidOverview
import com.wellsey.rudder.data.Watching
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
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant

/** Your server and the tools that watch it: Unraid, Jellystat, Tautulli, Tdarr, Uptime Kuma and Portainer. */
@Composable
fun ServerScreen(vm: RudderViewModel) {
    val services by vm.services.collectAsState()
    val kinds = listOf(ServiceType.UNRAID, ServiceType.JELLYSTAT, ServiceType.TAUTULLI, ServiceType.TDARR, ServiceType.UPTIME_KUMA, ServiceType.PORTAINER)
        .filter { t -> services.any { it.type == t } }
    var saved by com.wellsey.rudder.ui.components.rememberPref("server.view2", kinds.firstOrNull()?.name ?: ServiceType.UNRAID.name)
    val view = kinds.firstOrNull { it.name == saved } ?: kinds.firstOrNull()
    val unraid by vm.unraid.collectAsState()
    val unraidError by vm.unraidError.collectAsState()
    val jelly by vm.jelly.collectAsState()
    val jellyDays by vm.jellyDays.collectAsState()
    // Opened from a particular service (home card or menu): show that one.
    val pick by ServerPick.view.collectAsState()
    LaunchedEffect(pick) {
        pick?.let { saved = it }
        ServerPick.view.value = null
    }

    // Full refresh on open, then keep live bits (who's watching, CPU) fresh.
    LaunchedEffect(Unit) {
        vm.refreshServer()
        var n = 0
        while (true) {
            delay(10_000)
            n++
            vm.refreshServer(watchingOnly = n % 3 != 0)
        }
    }

    val header: @Composable () -> Unit = {
        ScreenTitle("Server")
        ViewSwitch(kinds.map { it.name to it.label }, view?.name ?: "") { saved = it }
        if (kinds.isEmpty()) MascotEmpty(ServiceType.UNRAID, "No server yet", "Add Unraid, Jellystat, Tautulli, Tdarr, Uptime Kuma or Portainer in Settings.")
    }
    val svc = services.firstOrNull { it.type == view }
    when (view) {
        ServiceType.TAUTULLI -> TautulliView(svc!!, header)
        ServiceType.TDARR -> TdarrView(svc!!, header)
        ServiceType.UPTIME_KUMA -> KumaView(svc!!, header)
        ServiceType.PORTAINER -> PortainerView(vm, svc!!, header)
        else -> LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
        ) {
            item { header() }
            if (view == ServiceType.JELLYSTAT) jellyItems(jelly, jellyDays, vm::setJellyDays)
            else if (view == ServiceType.UNRAID) unraidItems(vm, unraid, unraidError)
        }
    }
}

// ---------- Unraid ----------

private enum class DockerFilter(val label: String) { All("All"), Running("Running"), Stopped("Stopped") }

private fun LazyListScope.unraidItems(vm: RudderViewModel, u: UnraidOverview?, error: String?) {
    if (u == null) {
        item { Hint(error ?: "Loading your server…") }
        return
    }
    item { UnraidHeader(u) }
    item { SectionHeader("Disks") }
    val groups = u.disks.groupBy { it.kind }
    listOf("Parity", "Data", "Cache").forEach { kind ->
        val list = groups[kind].orEmpty()
        if (list.isNotEmpty()) {
            item { Text(if (kind == "Data") "Array" else kind, color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) }
            items(list, key = { "d" + it.id }) { DiskRow(it) }
        }
    }
    item { DockerSection(vm, u.containers) }
}

@Composable
private fun UnraidHeader(u: UnraidOverview) {
    Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF15A2C).copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Dns, null, tint = Color(0xFFF15A2C))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(u.name, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                val up = u.bootedAt?.let { Duration.between(it, Instant.now()) }?.let { d ->
                    if (d.toDays() > 0) "up ${d.toDays()} days" else "up ${d.toHours()}h"
                }
                Text(listOfNotNull("Unraid ${u.version}".takeIf { u.version.isNotBlank() }, up).joinToString(" · "), color = Palette.Dim, fontSize = 13.sp)
            }
            val (label, colour) = if (u.started) "Array started" to Palette.Green else "Array stopped" to Palette.Red
            Text(
                label, color = colour, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(12.sp),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(colour.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        if (u.cpu.isNotBlank()) Text(u.cpu, color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))

        if (u.cpuPercent != null || u.memPercent != null) {
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                u.cpuPercent?.let { Meter("CPU", it / 100f, "${it.toInt()}%", Modifier.weight(1f)) }
                u.memPercent?.let {
                    val detail = if (u.memTotal != null && u.memUsed != null) "${Fmt.bytes(u.memUsed)} of ${Fmt.bytes(u.memTotal)}" else "${it.toInt()}%"
                    Meter("Memory", it / 100f, detail, Modifier.weight(1f))
                }
            }
        }
        if (u.capTotalKb > 0) {
            Meter(
                "Array storage", u.capUsedKb.toFloat() / u.capTotalKb,
                "${Fmt.bytes(u.capUsedKb * 1024)} used of ${Fmt.bytes(u.capTotalKb * 1024)}", Modifier.padding(top = 14.dp)
            )
        }
        u.parity?.takeIf { it.running }?.let { p ->
            Meter("Parity check", p.progress / 100f, "${p.progress}%" + if (p.errors > 0) " · ${p.errors} errors" else "", Modifier.padding(top = 14.dp), Palette.Amber)
        }
    }
}

@Composable
private fun Meter(label: String, value: Float, detail: String, modifier: Modifier = Modifier, colour: Color = Palette.Accent) {
    Column(modifier) {
        Row {
            Text(label, color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(detail, color = Palette.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        val c = when {
            value > 0.9f -> Palette.Red
            value > 0.75f && colour == Palette.Accent -> Palette.Amber
            else -> colour
        }
        Progress(value, Modifier.padding(top = 6.dp), c)
    }
}

@Composable
private fun DiskRow(d: UDisk) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(if (d.healthy) Palette.Green else Palette.Red))
            Spacer(Modifier.width(10.dp))
            Text(d.name.replaceFirstChar { it.uppercase() }, color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            when {
                d.spinning == false -> Text("Spun down", color = Palette.Faint, fontSize = 12.sp)
                d.temp != null -> Text(
                    "${d.temp}°C", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = when {
                        d.temp >= 55 -> Palette.Red
                        d.temp >= 45 -> Palette.Amber
                        else -> Palette.Dim
                    }
                )
            }
        }
        val status = buildList {
            if (!d.healthy) add(d.status.removePrefix("DISK_").lowercase().replaceFirstChar { it.uppercase() })
            if (d.errors > 0) add("${d.errors} errors")
        }
        if (status.isNotEmpty()) Text(status.joinToString(" · "), color = Palette.Red, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        if (d.kind != "Parity" && (d.usedKb > 0 || d.freeKb > 0)) {
            Progress(d.usage, Modifier.padding(top = 8.dp), if (d.usage > 0.9f) Palette.Red else Palette.Accent)
            Text("${Fmt.bytes(d.usedKb * 1024)} used of ${Fmt.bytes((d.usedKb + d.freeKb) * 1024)}", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        } else if (d.sizeKb > 0) {
            Text(Fmt.bytes(d.sizeKb * 1024), color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun DockerSection(vm: RudderViewModel, containers: List<Container>) {
    val ctx = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(DockerFilter.All) }
    var query by rememberSaveable { mutableStateOf("") }
    var stopping by remember { mutableStateOf<Container?>(null) }
    var busy by remember { mutableStateOf(setOf<String>()) }
    val running = containers.count { it.running }
    val shown = containers.filter {
        (filter == DockerFilter.All || (filter == DockerFilter.Running) == it.running) &&
            (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true))
    }
    fun act(c: Container, start: Boolean) {
        busy = busy + c.id
        vm.unraidAct({ err ->
            busy = busy - c.id
            Toast.makeText(ctx, err ?: if (start) "Started ${c.name}" else "Stopped ${c.name}", Toast.LENGTH_SHORT).show()
        }) { if (start) it.start(c.id) else it.stop(c.id) }
    }

    Column {
        SectionHeader("Docker · $running of ${containers.size} running")
        if (containers.size > 8) SearchField(query, { query = it }, "Search containers", Modifier.padding(bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            DockerFilter.entries.forEach { f -> Pill(f.label, filter == f) { filter = f } }
        }
        shown.forEach { c ->
            Row(
                Modifier.press(enabled = c.webUi != null && c.running) {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.webUi)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {
                        }
                    }.fillMaxWidth().padding(bottom = 8.dp).glass()
                    
                    .padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Wash.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                    if (c.icon != null) AsyncImage(c.icon, null, Modifier.size(30.dp), contentScale = ContentScale.Fit)
                    else Text(c.name.take(1).uppercase(), color = Palette.Dim, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(16.sp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(c.status.ifBlank { c.state.lowercase() }, "update ready".takeIf { c.updateAvailable }).joinToString(" · "),
                        color = if (c.updateAvailable) Palette.Accent else Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (c.state == "PAUSED") Icon(Icons.Rounded.Pause, "Paused", tint = Palette.Amber, modifier = Modifier.padding(end = 4.dp))
                Switch(
                    checked = c.running,
                    enabled = c.id !in busy,
                    onCheckedChange = { on -> if (on) act(c, true) else com.wellsey.rudder.ui.components.Undo.later("Stopping ${c.name}", emptySet()) { act(c, false); null } },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Green, checkedThumbColor = Color.White, checkedBorderColor = Color.Transparent)
                )
            }
        }
    }

    stopping?.let { c ->
        AlertDialog(
            onDismissRequest = { stopping = null },
            title = { Text("Stop ${c.name}?") },
            text = { Text("Anything using it will stop working until you start it again.") },
            confirmButton = {
                TextButton(onClick = {
                    stopping = null
                    act(c, false)
                }) { Text("Stop", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { stopping = null }) { Text("Cancel") } }
        )
    }
}

// ---------- Jellystat ----------

private fun LazyListScope.jellyItems(j: JellyStats?, days: Int, onDays: (Int) -> Unit) {
    item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
            items(listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 365 to "Year")) { (d, label) -> Pill(label, days == d) { onDays(d) } }
        }
    }
    if (j == null) {
        item { Hint("Loading Jellystat…") }
        return
    }
    val period = when (j.days) {
        7 -> "last 7 days"
        365 -> "last year"
        else -> "last ${j.days} days"
    }
    item { SectionHeader(if (j.watching.isEmpty()) "Now watching" else "Now watching · ${j.watching.size}") }
    if (j.watching.isEmpty()) item { Text("Nobody's watching right now.", color = Palette.Dim, fontSize = 14.sp) }
    items(j.watching) { WatchingCard(it) }

    // Headline numbers
    val plays = j.totalPlays
    val hours = j.libraries.sumOf { it.hours }.takeIf { it > 0 } ?: j.users.sumOf { it.hours }
    val direct = j.playMethods.filter { !it.first.contains("trans", true) }.sumOf { it.second }
    val methodTotal = j.playMethods.sumOf { it.second }
    item {
        SectionHeader("At a glance · $period")
        Row(Modifier.fillMaxWidth().glass().padding(16.dp)) {
            StatTile("Plays", if (plays > 0) "$plays" else "–", Modifier.weight(1f))
            StatTile("Hours", if (hours > 0) "%.0f".format(hours) else "–", Modifier.weight(1f))
            StatTile("Direct play", if (methodTotal > 0) "${direct * 100 / methodTotal}%" else "–", Modifier.weight(1f))
            StatTile("Viewers", "${j.topUsers.size.coerceAtLeast(j.users.count { it.plays > 0 }.coerceAtMost(99))}", Modifier.weight(1f))
        }
    }
    if (j.byType.isNotEmpty()) item {
        Column(Modifier.padding(top = 10.dp).fillMaxWidth().glass().padding(16.dp)) {
            Text("What got watched", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            SplitBar(j.byType)
        }
    }
    if (j.playMethods.isNotEmpty()) item {
        Column(Modifier.padding(top = 10.dp).fillMaxWidth().glass().padding(16.dp)) {
            Text("How it played", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            SplitBar(j.playMethods.map { (n, c) -> (if (n.contains("trans", true)) "Transcode" else if (n.contains("stream", true)) "Direct stream" else "Direct play") to c })
        }
    }
    if (j.overTime.count { it.second > 0 } > 1) item {
        SectionHeader("Plays per day")
        Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
            Bars(j.overTime.map { it.second }, Modifier.fillMaxWidth().height(90.dp))
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text(j.overTime.first().first, color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(j.overTime.last().first, color = Palette.Faint, fontSize = 12.sp)
            }
        }
    }
    if (j.byDay.any { it.second > 0 }) item {
        SectionHeader("Busiest days")
        Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
            Bars(j.byDay.map { it.second }, Modifier.fillMaxWidth().height(80.dp))
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                j.byDay.forEach { (d, _) -> Text(d.take(3), color = Palette.Faint, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            }
        }
    }
    if (j.byHour.any { it.second > 0 }) item {
        val counts = (0..23).map { h -> j.byHour.firstOrNull { it.first == h }?.second ?: 0 }
        val peak = counts.indices.maxByOrNull { counts[it] } ?: 0
        SectionHeader("Time of day")
        Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
            Bars(counts, Modifier.fillMaxWidth().height(70.dp))
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                listOf("12am", "6am", "12pm", "6pm").forEach { Text(it, color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f)) }
            }
            Text("Busiest around ${hourLabel(peak)}", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }

    if (j.topFilms.isNotEmpty()) {
        item { SectionHeader("Top films · $period") }
        item { TopRow(j.topFilms) }
    }
    if (j.topShows.isNotEmpty()) {
        item { SectionHeader("Top shows · $period") }
        item { TopRow(j.topShows) }
    }
    if (j.topMusic.isNotEmpty()) {
        item { SectionHeader("Top music · $period") }
        item { TopRow(j.topMusic) }
    }
    if (j.users.isNotEmpty() || j.topUsers.isNotEmpty()) {
        item { SectionHeader(if (j.users.isNotEmpty()) "People · all time" else "Most active · $period") }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
                if (j.users.isNotEmpty()) j.users.forEachIndexed { i, u ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = Palette.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.name, color = Palette.Text, fontWeight = FontWeight.Medium)
                            val last = listOfNotNull(
                                u.lastWatched.ifBlank { null },
                                Fmt.ago(u.lastSeen).ifBlank { null },
                                u.lastClient.ifBlank { null },
                            ).joinToString(" · ")
                            if (last.isNotBlank()) Text(last, color = Palette.Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${u.plays} plays", color = Palette.Dim, fontSize = 13.sp)
                            if (u.hours > 0) Text("%.0fh".format(u.hours), color = Palette.Faint, fontSize = 12.sp)
                        }
                    }
                } else j.topUsers.forEachIndexed { i, u ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = Palette.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Text(u.name, color = Palette.Text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${u.plays} plays", color = Palette.Dim, fontSize = 13.sp)
                    }
                }
            }
        }
    }
    if (j.clients.isNotEmpty()) {
        item { SectionHeader("Apps used · $period") }
        item { RankList(j.clients.map { it.first to "${it.second} plays" }) }
    }
    if (j.libraries.isNotEmpty()) {
        item { SectionHeader("Libraries") }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
                j.libraries.forEach { l ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.name, color = Palette.Text, fontWeight = FontWeight.Medium)
                            val size = when {
                                l.episodes > 0 -> "${l.items} shows · ${l.seasons} seasons · ${l.episodes} episodes"
                                l.items > 0 -> "${l.items} items"
                                else -> ""
                            }
                            if (size.isNotBlank()) Text(size, color = Palette.Faint, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${l.plays} plays", color = Palette.Dim, fontSize = 13.sp)
                            if (l.hours > 0) Text("%.0fh · $period".format(l.hours), color = Palette.Faint, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
    if (j.recent.isNotEmpty()) {
        item { SectionHeader("Recently watched") }
        items(j.recent) { p ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Poster(p.image, Modifier.width(40.dp).height(60.dp), corner = 8.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (p.detail.isNotBlank()) Text(p.detail, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(p.user, Fmt.ago(p.when_).ifBlank { null }, "${p.minutes} min".takeIf { p.minutes > 0 }, p.device.ifBlank { null }).joinToString(" · "),
                        color = Palette.Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun hourLabel(h: Int) = when {
    h == 0 -> "midnight"
    h == 12 -> "noon"
    h < 12 -> "${h}am"
    else -> "${h - 12}pm"
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = Palette.Dim, fontSize = 12.sp)
    }
}

private val SplitColours = listOf(Color(0xFF7C9CFF), Color(0xFF41D6A8), Color(0xFFFFB454), Color(0xFFFF7A90))

/** One bar split by share, with a legend underneath. */
@Composable
private fun SplitBar(parts: List<Pair<String, Int>>) {
    val merged = parts.groupBy { it.first }.map { (k, v) -> k to v.sumOf { it.second } }.filter { it.second > 0 }
    val total = merged.sumOf { it.second }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50))) {
        merged.forEachIndexed { i, (_, c) -> Box(Modifier.weight(c.toFloat()).fillMaxHeight().background(SplitColours[i % SplitColours.size])) }
    }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        merged.forEachIndexed { i, (n, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(SplitColours[i % SplitColours.size]))
                Text(" $n ${c * 100 / total}%", color = Palette.Dim, fontSize = 12.sp)
            }
        }
    }
}

/** Simple column chart; tallest bar fills the height. */
@Composable
private fun Bars(values: List<Int>, modifier: Modifier) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        values.forEach { v ->
            Box(
                Modifier.weight(1f).fillMaxHeight(((v.toFloat() / max).coerceAtLeast(0.03f)))
                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                    .background(if (v == max) Palette.Accent else Palette.Accent.copy(alpha = 0.45f))
            )
        }
    }
}

@Composable
private fun RankList(rows: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
        rows.forEachIndexed { i, (name, value) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = Palette.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                Text(name, color = Palette.Text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, color = Palette.Dim, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WatchingCard(w: Watching) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass().padding(12.dp)) {
        Poster(w.image, Modifier.width(60.dp).height(90.dp), corner = 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(w.user, color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(w.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (w.detail.isNotBlank()) Text(w.detail, color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(w.device, color = Palette.Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Progress(w.progress, Modifier.padding(top = 8.dp), if (w.paused) Palette.Faint else Palette.Accent)
            val tags = listOfNotNull("Paused".takeIf { w.paused }, if (w.transcoding) "Transcoding" else "Direct play")
            Text(tags.joinToString(" · "), color = if (w.transcoding) Palette.Amber else Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun TopRow(list: List<TopItem>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(list) { t ->
            Column(Modifier.width(104.dp)) {
                Poster(t.image, Modifier.width(104.dp).height(156.dp))
                Text(t.name, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text("${t.plays} plays · ${"%.1f".format(t.hours)}h", color = Palette.Dim, fontSize = 12.sp)
            }
        }
    }
}
