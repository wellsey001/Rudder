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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.JItem
import com.wellsey.rudder.data.JSession
import com.wellsey.rudder.data.JellyfinClient
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import kotlinx.coroutines.delay

@Composable
fun WatchScreen(vm: RudderViewModel, switch: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    val data by vm.jellyfin.collectAsState()
    val error by vm.jellyfinError.collectAsState()
    val services by vm.services.collectAsState()
    val mediaType by vm.mediaServerType.collectAsState()
    val has = services.any { it.type == com.wellsey.rudder.data.ServiceType.JELLYFIN || it.type == com.wellsey.rudder.data.ServiceType.EMBY }
    val serverName = vm.jellyfinService()?.type?.label ?: "Jellyfin"
    var playItem by remember { mutableStateOf<JItem?>(null) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

    // Load everything once, then keep "playing now" fresh while you're looking.
    LaunchedEffect(has, mediaType) {
        if (!has) return@LaunchedEffect
        vm.refreshJellyfin()
        while (true) {
            delay(5000)
            vm.refreshJellyfin(sessionsOnly = true)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                ScreenTitle(serverName, data?.let { "${it.films} films · ${it.shows} shows · ${it.episodes} episodes" }, Modifier.weight(1f))
                if (has) {
                    IconButton(onClick = {
                        vm.jellyfinAct({ err -> toast(err ?: "Scanning your libraries") }) { it.scanLibraries() }
                    }, modifier = Modifier.padding(top = 10.dp)) { Icon(Icons.Rounded.Refresh, "Scan libraries", tint = Palette.Dim) }
                }
            }
            switch()
            if (!has) {
                MascotEmpty(com.wellsey.rudder.data.ServiceType.JELLYFIN, "No Jellyfin yet", "Add Jellyfin in Settings to see what's playing, carry on watching and control your TV from here.")
                return@item
            }
            error?.let { Hint(it) }
        }
        val d = data ?: return@LazyColumn

        item { SectionHeader("Playing now") }
        val playing = d.sessions.filter { it.playing != null }
        if (playing.isEmpty()) item { Text("Nobody's watching right now.", color = Palette.Dim, fontSize = 14.sp) }
        items(playing, key = { "s" + it.id }) { s ->
            SessionCard(s) { cmd ->
                vm.jellyfinAct({ err -> if (err != null) toast(err) }) { c ->
                    when (cmd) {
                        "Back" -> c.seek(s.id, s.position - 10 * JellyfinClient.TICKS_PER_SECOND)
                        "Forward" -> c.seek(s.id, s.position + 30 * JellyfinClient.TICKS_PER_SECOND)
                        else -> c.command(s.id, cmd)
                    }
                }
            }
        }

        if (d.resume.isNotEmpty()) {
            item { SectionHeader("Continue watching · ${d.user}") }
            item { ItemRow(d.resume) { playItem = it } }
        }
        if (d.latest.isNotEmpty()) {
            item { SectionHeader("Recently added") }
            item { ItemRow(d.latest) { playItem = it } }
        }
        val idle = d.sessions.filter { it.playing == null && it.remote }
        if (idle.isNotEmpty()) {
            item { SectionHeader("Devices you can control") }
            items(idle, key = { "d" + it.id }) { s ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tv, null, tint = Palette.Accent)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(s.device, color = Palette.Text, fontWeight = FontWeight.SemiBold)
                        Text("${s.client} · ${s.user}", color = Palette.Dim, fontSize = 13.sp)
                    }
                }
            }
        }
    }

    playItem?.let { item ->
        val devices = data?.sessions?.filter { it.remote }.orEmpty()
        AlertDialog(
            onDismissRequest = { playItem = null },
            title = { Text("Play ${item.series ?: item.name}") },
            text = {
                Column {
                    if (devices.isEmpty()) Text("Open Jellyfin on your TV or another device first, then it'll show up here.")
                    devices.forEach { s ->
                        Row(
                            Modifier.press {
                                playItem = null
                                vm.jellyfinAct({ err -> toast(err ?: "Playing on ${s.device}") }) { it.play(s.id, item.id) }
                            }.fillMaxWidth().padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Tv, null, tint = Palette.Accent)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(s.device, fontWeight = FontWeight.SemiBold)
                                Text("${s.client} · ${s.user}", fontSize = 13.sp, color = Palette.Dim)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { playItem = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun SessionCard(s: JSession, onCommand: (String) -> Unit) {
    val item = s.playing ?: return
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass().padding(14.dp)) {
        Row {
            Poster(item.image, Modifier.width(56.dp).height(84.dp), corner = 10.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.series ?: item.name, color = Palette.Text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.series != null) Text(item.label, color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${s.user} · ${s.device}", color = Palette.Faint, fontSize = 12.sp, maxLines = 1)
                if (s.runtime > 0) {
                    Progress(s.position.toFloat() / s.runtime, Modifier.padding(top = 8.dp))
                    Text(
                        "${clock(s.position)} / ${clock(s.runtime)}" + if (s.paused) " · paused" else "",
                        color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
        if (s.remote) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Remote(Icons.Rounded.SkipPrevious, "Previous") { onCommand("PreviousTrack") }
                Remote(Icons.Rounded.Replay10, "Back 10 seconds") { onCommand("Back") }
                Remote(if (s.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, "Play or pause", big = true) { onCommand("PlayPause") }
                Remote(Icons.Rounded.Forward30, "Forward 30 seconds") { onCommand("Forward") }
                Remote(Icons.Rounded.SkipNext, "Next") { onCommand("NextTrack") }
                Remote(Icons.Rounded.Stop, "Stop") { onCommand("Stop") }
            }
        }
    }
}

@Composable
private fun Remote(icon: ImageVector, label: String, big: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.press(onClick = onClick).size(if (big) 48.dp else 40.dp).clip(CircleShape)
            .background(if (big) Palette.Accent else Palette.Wash.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, label, tint = if (big) Palette.OnAccent else Palette.Text, modifier = Modifier.size(if (big) 26.dp else 22.dp))
    }
}

@Composable
private fun ItemRow(items: List<JItem>, onClick: (JItem) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items, key = { it.id }) { i ->
            Column(Modifier.press { onClick(i) }.width(112.dp)) {
                Poster(i.image, Modifier.width(112.dp).height(168.dp))
                i.progress?.let { Progress(it, Modifier.padding(top = 6.dp)) }
                Text(i.series ?: i.name, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(i.label, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun clock(ticks: Long): String {
    val sec = ticks / JellyfinClient.TICKS_PER_SECOND
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
