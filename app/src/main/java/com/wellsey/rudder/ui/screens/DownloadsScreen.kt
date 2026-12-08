package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Torrent
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay

/** Sonarr & Radarr's queue, and qBittorrent's torrents, side by side. */
@Composable
fun DownloadsScreen(vm: RudderViewModel) {
    val hasArr = vm.servicesFor(com.wellsey.rudder.data.Kind.TV).isNotEmpty() || vm.servicesFor(com.wellsey.rudder.data.Kind.MOVIE).isNotEmpty()
    val hasQbit = vm.qbit().isNotEmpty()
    var showTorrents by rememberSaveable { mutableStateOf(!hasArr && hasQbit) }
    val pick by DownloadsPick.torrents.collectAsState()
    androidx.compose.runtime.LaunchedEffect(pick) {
        pick?.let { showTorrents = (it && hasQbit) || !hasArr }
        DownloadsPick.torrents.value = null
    }
    val header: @Composable () -> Unit = {
        ScreenTitle("Downloads")
        if (hasArr && hasQbit) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                Pill("Sonarr & Radarr", !showTorrents) { showTorrents = false }
                Pill("qBittorrent", showTorrents) { showTorrents = true }
            }
        }
    }
    if (showTorrents && hasQbit) TorrentsList(vm, header) else QueueScreen(vm, header)
}

private enum class TFilter(val label: String) { All("All"), Downloading("Downloading"), Seeding("Seeding"), Paused("Paused"), Done("Completed") }

@Composable
private fun TorrentsList(vm: RudderViewModel, header: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val torrents by vm.torrents.collectAsState()
    val transfer by vm.transfer.collectAsState()
    var filter by rememberSaveable { mutableStateOf(TFilter.All) }
    var deleting by remember { mutableStateOf<Torrent?>(null) }
    var deleteFiles by remember { mutableStateOf(false) }
    fun toast(err: String?, ok: String) = Toast.makeText(ctx, err ?: ok, Toast.LENGTH_SHORT).show()

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshTorrents()
            delay(3000)
        }
    }

    val shown = remember(torrents, filter) {
        when (filter) {
            TFilter.All -> torrents
            TFilter.Downloading -> torrents.filter { it.group in setOf("Downloading", "Stalled", "Queued", "Checking") && it.progress < 1f }
            TFilter.Seeding -> torrents.filter { it.group == "Seeding" }
            TFilter.Paused -> torrents.filter { it.group == "Paused" }
            TFilter.Done -> torrents.filter { it.progress >= 1f }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            header()
            transfer?.let { t ->
                Row(Modifier.fillMaxWidth().glass().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("↓ ${Fmt.speed(t.dlSpeed)}   ↑ ${Fmt.speed(t.upSpeed)}", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(if (t.altSpeed) "Slow mode is on" else "Full speed", color = Palette.Dim, fontSize = 13.sp)
                    }
                    IconButton(onClick = {
                        val s = vm.qbit().firstOrNull() ?: return@IconButton
                        vm.qbitAct(s.id, { err -> toast(err, if (t.altSpeed) "Full speed" else "Slow mode on") }) { it.toggleAltSpeed() }
                    }) {
                        Icon(Icons.Rounded.Speed, "Toggle slow mode", tint = if (t.altSpeed) Palette.Amber else Palette.Dim)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TFilter.entries.take(4).forEach { f -> Pill(f.label, filter == f) { filter = f } }
            }
            if (shown.isEmpty()) MascotEmpty(com.wellsey.rudder.data.ServiceType.QBITTORRENT, "All quiet", "Nothing in this list right now.")
        }
        items(shown, key = { it.serviceId + it.hash }) { t ->
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).glass().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 4.dp)) {
                        Text(t.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(t.group, t.category.ifBlank { null }, Fmt.bytes(t.size)).joinToString(" · "),
                            color = if (t.group == "Error") Palette.Red else Palette.Dim, fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = {
                        vm.qbitAct(t.serviceId, { err -> toast(err, if (t.paused) "Resumed" else "Paused") }) {
                            if (t.paused) it.resume(t.hash) else it.pause(t.hash)
                        }
                    }) {
                        Icon(if (t.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (t.paused) "Resume" else "Pause", tint = Palette.Text)
                    }
                    IconButton(onClick = { deleting = t }) { Icon(Icons.Rounded.Delete, "Delete", tint = Palette.Faint) }
                }
                Column(Modifier.padding(end = 10.dp)) {
                    Progress(t.progress, Modifier.padding(top = 6.dp), if (t.progress >= 1f) Palette.Green else Palette.Accent)
                    Row(Modifier.padding(top = 6.dp)) {
                        Text("${(t.progress * 100).toInt()}%", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        val speeds = buildList {
                            if (t.dlSpeed > 0) add("↓ ${Fmt.speed(t.dlSpeed)}")
                            if (t.upSpeed > 0) add("↑ ${Fmt.speed(t.upSpeed)}")
                            if (t.progress < 1f && t.dlSpeed > 0) add(Fmt.eta(t.eta))
                            if (t.progress >= 1f) add("ratio %.2f".format(t.ratio))
                        }
                        Text(speeds.joinToString("  "), color = Palette.Faint, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this torrent?") },
            text = {
                Column {
                    Text(t.name, color = Palette.Dim, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.press { deleteFiles = !deleteFiles }) {
                        Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                        Text("Also delete the downloaded files")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    vm.qbitAct(t.serviceId, { err -> toast(err, "Deleted") }) { it.delete(t.hash, deleteFiles) }
                }) { Text("Delete", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Suppress("unused")
private val keep = Modifier.size(1.dp).width(1.dp)
