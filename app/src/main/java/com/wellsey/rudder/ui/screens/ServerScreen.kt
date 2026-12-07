package com.wellsey.rudder.ui.screens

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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

/** Unraid (array, disks, Docker) and Jellystat (who's watching, top content). */
@Composable
fun ServerScreen(vm: RudderViewModel) {
    val services by vm.services.collectAsState()
    val hasUnraid = services.any { it.type == ServiceType.UNRAID }
    val hasJelly = services.any { it.type == ServiceType.JELLYSTAT }
    var showJelly by rememberSaveable { mutableStateOf(!hasUnraid && hasJelly) }
    val unraid by vm.unraid.collectAsState()
    val unraidError by vm.unraidError.collectAsState()
    val jelly by vm.jelly.collectAsState()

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

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            ScreenTitle("Server")
            if (hasUnraid && hasJelly) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                    Pill("Unraid", !showJelly) { showJelly = false }
                    Pill("Jellystat", showJelly) { showJelly = true }
                }
            }
            if (!hasUnraid && !hasJelly) MascotEmpty(com.wellsey.rudder.data.ServiceType.UNRAID, "No server yet", "Add Unraid or Jellystat in Settings to see your server and who's watching.")
        }
        if (showJelly && hasJelly) jellyItems(jelly)
        else if (hasUnraid) unraidItems(vm, unraid, unraidError)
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
                label, color = colour, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(colour.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp)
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
                    else Text(c.name.take(1).uppercase(), color = Palette.Dim, fontWeight = FontWeight.Bold)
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
                    onCheckedChange = { on -> if (on) act(c, true) else stopping = c },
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

private fun LazyListScope.jellyItems(j: JellyStats?) {
    if (j == null) {
        item { Hint("Loading Jellystat…") }
        return
    }
    item { SectionHeader(if (j.watching.isEmpty()) "Now watching" else "Now watching · ${j.watching.size}") }
    if (j.watching.isEmpty()) item { Text("Nobody's watching right now.", color = Palette.Dim, fontSize = 14.sp) }
    items(j.watching) { WatchingCard(it) }

    if (j.topFilms.isNotEmpty()) {
        item { SectionHeader("Top films · last 30 days") }
        item { TopRow(j.topFilms) }
    }
    if (j.topShows.isNotEmpty()) {
        item { SectionHeader("Top shows · last 30 days") }
        item { TopRow(j.topShows) }
    }
    if (j.topUsers.isNotEmpty()) {
        item { SectionHeader("Most active · last 30 days") }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
                j.topUsers.forEachIndexed { i, u ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", color = Palette.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Text(u.name, color = Palette.Text, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("${u.plays} plays", color = Palette.Dim, fontSize = 13.sp)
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
                        listOfNotNull(p.user, Fmt.ago(p.when_).ifBlank { null }, "${p.minutes} min".takeIf { p.minutes > 0 }).joinToString(" · "),
                        color = Palette.Faint, fontSize = 12.sp, maxLines = 1
                    )
                }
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
