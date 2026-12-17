package com.wellsey.rudder.ui.screens

import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.DriveFileMove
import com.wellsey.rudder.ui.components.pressLong
import androidx.compose.material.icons.rounded.Block
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.QueueItem
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun QueueScreen(vm: RudderViewModel, header: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val allQueue by vm.queue.collectAsState()
    val hidden by com.wellsey.rudder.ui.components.Undo.hidden.collectAsState()
    val queue = remember(allQueue, hidden) { allQueue.filter { "q:" + it.serviceId + it.id !in hidden } }
    val view = androidx.compose.ui.platform.LocalView.current
    var fixAll by remember { mutableStateOf(false) }
    var quickQ by remember { mutableStateOf<QueueItem?>(null) }
    val nav = LocalNav.current

    /** Removes items after a few seconds (Undo in between). With [block], they're blocklisted so Sonarr/Radarr search again. */
    fun removeLater(items: List<QueueItem>, block: Boolean) {
        if (items.isEmpty()) return
        with(com.wellsey.rudder.ui.components.Undo) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
            val msg = (if (items.size == 1) items[0].title.take(40) else "${items.size} downloads") +
                if (block) " blocked · searching for another" else " removed"
            later(msg, items.map { "q:" + it.serviceId + it.id }.toSet(), done = { err -> if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show() }) {
                var err: String? = null
                items.forEach { q ->
                    try {
                        vm.client(q.serviceId)?.removeFromQueue(q.id, block)
                    } catch (e: Exception) {
                        err = com.wellsey.rudder.data.Http.friendly(e)
                    }
                }
                vm.refreshQueue()
                err
            }
        }
    }
    var removing by remember { mutableStateOf<QueueItem?>(null) }
    var blocklist by remember { mutableStateOf(true) }
    var fixing by remember { mutableStateOf<QueueItem?>(null) }

    // Keep the progress live while this screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshQueue()
            delay(5000)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            header()
            val stuck = queue.filter { it.stuck || it.problem != null }
            if (stuck.size > 1) {
                Row(Modifier.padding(bottom = 10.dp)) {
                    SmallAction(Icons.Rounded.Warning, "Fix ${stuck.size} stuck: skip them and find others") { fixAll = true }
                }
            }
            if (queue.isNotEmpty()) Text("Swipe left to remove, right to skip that release and find another.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
            Row(Modifier.padding(bottom = 12.dp)) {
                SmallAction(Icons.Rounded.HealthAndSafety, "Check my import setup") { nav?.open(Route.ImportCheck) }
            }
            if (queue.isEmpty()) MascotEmpty(com.wellsey.rudder.data.ServiceType.QBITTORRENT, com.wellsey.rudder.ui.theme.Say.nothingDownloading() ?: "Nothing downloading", "When Sonarr, Radarr or Lidarr start downloading something, you'll see its progress here.")
        }
        items(queue, key = { it.serviceId + it.id }) { q ->
            Swipeable(
                onRight = { removeLater(listOf(q), true) },
                onLeft = { removeLater(listOf(q), false) },
                rightIcon = Icons.Rounded.Block,
                modifier = Modifier.padding(bottom = 10.dp),
            ) {
            Column(Modifier.fillMaxWidth().pressLong(onLongClick = { quickQ = q }) {}.glass().padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(q.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(q.detail, color = Palette.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { removing = q }) { Icon(Icons.Rounded.Close, "Remove", tint = Palette.Faint) }
                }
                Column(Modifier.padding(end = 10.dp)) {
                    Spacer(Modifier.height(4.dp))
                    Progress(q.progress, colour = if (q.problem != null) Palette.Amber else Palette.Accent)
                    Row(Modifier.padding(top = 6.dp)) {
                        Text(
                            "${(q.progress * 100).toInt()}% · ${Fmt.bytes(q.size - q.sizeLeft)} of ${Fmt.bytes(q.size)}",
                            color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f)
                        )
                        Text(Fmt.timeLeft(q.timeLeft).ifBlank { q.status.replaceFirstChar { it.uppercase() } }, color = Palette.Faint, fontSize = 12.sp)
                    }
                    if (q.client.isNotBlank()) Text("via ${q.client}", color = Palette.Faint, fontSize = 12.sp)
                    // What's wrong, in plain words, with the fixes that suit it.
                    val appName = when (q.kind) { com.wellsey.rudder.data.Kind.TV -> "Sonarr"; com.wellsey.rudder.data.Kind.MUSIC -> "Lidarr"; com.wellsey.rudder.data.Kind.MOVIE -> "Radarr" }
                    com.wellsey.rudder.data.ImportDoctor.diagnose(q, appName)?.let { d ->
                        Column(
                            Modifier.padding(top = 10.dp).fillMaxWidth().glass(fill = (if (q.importing) Palette.Accent else Palette.Amber).copy(alpha = 0.10f)).padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (q.importing) Icons.Rounded.DriveFileMove else Icons.Rounded.Warning, null, tint = if (q.importing) Palette.Accent else Palette.Amber, modifier = Modifier.size(18.dp))
                                Text(d.headline, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp))
                            }
                            Text(d.why, color = Palette.Dim, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                            if (q.messages.isNotEmpty() && !q.importing) Text(
                                "$appName says: " + q.messages.take(2).joinToString(" · "), color = Palette.Faint, fontSize = 12.sp, maxLines = 3,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                            )
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                d.fixes.forEachIndexed { i, f ->
                                    com.wellsey.rudder.ui.components.Pill(f.label, i == 0) {
                                        when (f) {
                                            com.wellsey.rudder.data.ImportFix.Retry -> vm.act(q.serviceId, { err -> Toast.makeText(ctx, err ?: "$appName is having another go", Toast.LENGTH_SHORT).show() }, refresh = false) {
                                                it.retryImport(q)
                                                kotlinx.coroutines.delay(4000)
                                                vm.refreshQueue()
                                            }
                                            com.wellsey.rudder.data.ImportFix.Manual -> fixing = q
                                            com.wellsey.rudder.data.ImportFix.Skip -> removeLater(listOf(q), true)
                                            com.wellsey.rudder.data.ImportFix.Remove -> removing = q
                                            com.wellsey.rudder.data.ImportFix.Setup -> nav?.open(Route.ImportCheck)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    quickQ?.let { q ->
        com.wellsey.rudder.ui.components.QuickActions(q.title, q.detail, queueQuickActions(nav, q) { block -> removeLater(listOf(q), block) }) { quickQ = null }
    }

    if (fixAll) {
        val stuck = queue.filter { it.stuck || it.problem != null }
        AlertDialog(
            onDismissRequest = { fixAll = false },
            title = { Text("Fix ${stuck.size} stuck downloads?") },
            text = { Text("Each one is removed and marked to skip, so Sonarr, Radarr and Lidarr look for a different copy. You'll have a few seconds to undo.", color = Palette.Dim, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { fixAll = false; removeLater(stuck, true) }) { Text("Fix them") } },
            dismissButton = { TextButton(onClick = { fixAll = false }) { Text("Cancel") } }
        )
    }

    fixing?.let { q -> FixImportDialog(vm, q) { fixing = null } }

    removing?.let { q ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove from the queue?") },
            text = {
                Column {
                    Text(q.detail, color = Palette.Dim, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = blocklist, onCheckedChange = { blocklist = it })
                        Text("Skip this release so it isn't downloaded again")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    vm.act(q.serviceId, { err ->
                        Toast.makeText(ctx, err ?: "Removed", Toast.LENGTH_SHORT).show()
                        vm.refreshQueue()
                    }, refresh = false) { it.removeFromQueue(q.id, blocklist) }
                }) { Text("Remove", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}


/** Shows what Sonarr or Radarr found in a stuck download, and imports the files it recognises. */
@Composable
private fun FixImportDialog(vm: RudderViewModel, q: QueueItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var files by remember { mutableStateOf<List<com.wellsey.rudder.data.ImportFile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(q.downloadId) {
        try {
            files = vm.client(q.serviceId)?.importCandidates(q.downloadId) ?: emptyList()
        } catch (e: Exception) {
            error = com.wellsey.rudder.data.Http.friendly(e)
        }
    }
    val app = when (q.kind) { com.wellsey.rudder.data.Kind.TV -> "Sonarr"; com.wellsey.rudder.data.Kind.MUSIC -> "Lidarr"; com.wellsey.rudder.data.Kind.MOVIE -> "Radarr" }
    val matched = files.orEmpty().filter { it.matched }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Fix ${q.title}") },
        text = {
            Column {
                when {
                    error != null -> Text(error!!, color = Palette.Red)
                    files == null -> Text("Asking $app what it found…", color = Palette.Dim)
                    files!!.isEmpty() -> Text("$app couldn't find any video files in this download. It may still be unpacking, or it might be a bad release. Removing it and skipping this release lets $app look for another.", color = Palette.Dim, fontSize = 14.sp)
                    else -> {
                        Text(
                            if (matched.isNotEmpty()) "$app recognised ${matched.size} of ${files!!.size} files. Import moves them into your library."
                            else "$app couldn't tell which ${if (q.kind == com.wellsey.rudder.data.Kind.TV) "episodes" else if (q.kind == com.wellsey.rudder.data.Kind.MUSIC) "tracks" else "film"} these are. Match them in $app under Activity → Queue → Manual Import.",
                            color = Palette.Dim, fontSize = 14.sp
                        )
                        files!!.take(8).forEach { f ->
                            Column(Modifier.padding(top = 10.dp)) {
                                Text(f.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (f.matched) listOfNotNull(f.mediaTitle, f.episodes.ifBlank { null }).joinToString(" · ") else "Not matched",
                                    fontSize = 12.sp, color = if (f.matched) Palette.Green else Palette.Amber
                                )
                                f.rejections.firstOrNull()?.let { Text(it, fontSize = 12.sp, color = Palette.Amber, maxLines = 2) }
                            }
                        }
                        if (files!!.size > 8) Text("and ${files!!.size - 8} more", fontSize = 12.sp, color = Palette.Dim, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        },
        confirmButton = {
            if (matched.isNotEmpty()) TextButton(enabled = !busy, onClick = {
                busy = true
                vm.act(q.serviceId, { err ->
                    busy = false
                    Toast.makeText(ctx, err ?: "Importing ${matched.size} ${if (matched.size == 1) "file" else "files"}", Toast.LENGTH_SHORT).show()
                    if (err == null) {
                        onClose()
                        vm.refreshQueue()
                    }
                }, refresh = false) { it.manualImport(matched) }
            }) { Text(if (busy) "Importing…" else "Import ${matched.size}") }
        },
        dismissButton = {
            Row {
                val nav = LocalNav.current
                if (q.kind != com.wellsey.rudder.data.Kind.MUSIC && !files.isNullOrEmpty() && nav != null) TextButton(onClick = {
                    onClose()
                    nav.open(Route.ManualImport(q.serviceId, q.downloadId, q.title))
                }) { Text("Match by hand") }
                TextButton(onClick = onClose) { Text("Close") }
            }
        }
    )
}
