package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.gestures.awaitFirstDown

import androidx.compose.foundation.gestures.awaitEachGesture

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.layout.onSizeChanged

import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.DriveFileMove
import com.wellsey.rudder.ui.components.rememberEnumPref
import com.wellsey.rudder.ui.components.rememberPref
import com.wellsey.rudder.ui.components.confirmBuzz
import com.wellsey.rudder.ui.components.Undo
import com.wellsey.rudder.data.QbitClient
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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

/** Sonarr & Radarr's queue, your torrent apps and your Usenet apps, side by side. */
@Composable
fun DownloadsScreen(vm: RudderViewModel) {
    val services by vm.services.collectAsState()
    val hasArr = vm.servicesFor(com.wellsey.rudder.data.Kind.TV).isNotEmpty() || vm.servicesFor(com.wellsey.rudder.data.Kind.MOVIE).isNotEmpty() || vm.lidarr().isNotEmpty()
    val torrentApps = services.filter { it.type.isTorrent }
    val usenetApps = services.filter { it.type.isUsenet }
    val views = buildList {
        if (hasArr) add("queue" to listOfNotNull("Sonarr".takeIf { vm.servicesFor(com.wellsey.rudder.data.Kind.TV).isNotEmpty() }, "Radarr".takeIf { vm.servicesFor(com.wellsey.rudder.data.Kind.MOVIE).isNotEmpty() }, "Lidarr".takeIf { vm.lidarr().isNotEmpty() }).let { if (it.size == 3) "Queue" else it.joinToString(" & ") })
        if (torrentApps.isNotEmpty()) add("torrents" to (torrentApps.map { it.type.label }.distinct().singleOrNull() ?: "Torrents"))
        if (usenetApps.isNotEmpty()) add("usenet" to (usenetApps.map { it.type.label }.distinct().singleOrNull() ?: "Usenet"))
    }.ifEmpty { listOf("queue" to "Sonarr & Radarr") }
    var saved by rememberPref("downloads.view", views.first().first)
    val view = views.firstOrNull { it.first == saved }?.first ?: views.first().first
    val pick by DownloadsPick.view.collectAsState()
    androidx.compose.runtime.LaunchedEffect(pick) {
        pick?.let { p -> if (views.any { it.first == p }) saved = p }
        DownloadsPick.view.value = null
    }
    val header: @Composable () -> Unit = {
        ScreenTitle("Downloads")
        if (views.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                items(views) { (k, label) -> Pill(label, view == k) { saved = k } }
            }
        }
    }
    when (view) {
        "torrents" -> TorrentsList(vm, header)
        "usenet" -> UsenetList(vm, header)
        else -> QueueScreen(vm, header)
    }
}

private enum class TFilter(val label: String) { All("All"), Downloading("Downloading"), Seeding("Seeding"), Paused("Paused"), Done("Completed") }

private val Torrent.key get() = serviceId + ":" + hash

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TorrentsList(vm: RudderViewModel, header: @Composable () -> Unit) {
    var filesOf by remember { mutableStateOf<com.wellsey.rudder.data.Torrent?>(null) }
    var menuFor by remember { mutableStateOf<com.wellsey.rudder.data.Torrent?>(null) }
    var moving by remember { mutableStateOf<List<com.wellsey.rudder.data.Torrent>?>(null) }
    val ctx = LocalContext.current
    val view = LocalView.current
    val all by vm.torrents.collectAsState()
    val hidden by Undo.hidden.collectAsState()
    val torrents = remember(all, hidden) { all.filter { it.key !in hidden } }
    val transfer by vm.transfer.collectAsState()
    var filter by rememberEnumPref("downloads.filter", TFilter.All)
    var deleting by remember { mutableStateOf<List<Torrent>>(emptyList()) }
    var deleteFiles by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    fun toast(err: String?, ok: String) = Toast.makeText(ctx, err ?: ok, Toast.LENGTH_SHORT).show()

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshTorrents()
            delay(3000)
        }
    }
    // Drop selections that have gone away.
    LaunchedEffect(torrents) { selected = selected.filter { k -> torrents.any { it.key == k } }.toSet() }

    val shown = remember(torrents, filter) {
        when (filter) {
            TFilter.All -> torrents
            TFilter.Downloading -> torrents.filter { it.group in setOf("Downloading", "Stalled", "Queued", "Checking") && it.progress < 1f }
            TFilter.Seeding -> torrents.filter { it.group == "Seeding" }
            TFilter.Paused -> torrents.filter { it.group == "Paused" }
            TFilter.Done -> torrents.filter { it.progress >= 1f }
        }
    }
    val finished = torrents.filter { it.progress >= 1f }
    val selecting = selected.isNotEmpty()

    /** Runs [block] once per qBittorrent with that server's hashes. */
    fun each(list: List<Torrent>, ok: String, block: suspend (com.wellsey.rudder.data.TorrentClient, List<String>) -> Unit) {
        list.groupBy { it.serviceId }.forEach { (sid, ts) -> vm.torrentAct(sid, { err -> toast(err, ok) }) { block(it, ts.map { t -> t.hash }) } }
    }

    fun removeLater(list: List<Torrent>, files: Boolean) {
        if (list.isEmpty()) return
        view.confirmBuzz()
        val what = if (list.size == 1) "Removed ${list[0].name.take(40)}" else "Removed ${list.size} torrents"
        Undo.later(what + if (files) " and their files" else "", list.map { it.key }.toSet(), done = { err -> if (err != null) toast(err, "") }) {
            var err: String? = null
            list.groupBy { it.serviceId }.forEach { (sid, ts) ->
                val cfg = com.wellsey.rudder.data.ServiceStore.get(sid) ?: return@forEach
                try {
                    com.wellsey.rudder.data.TorrentClient.of(cfg)?.deleteMany(ts.map { it.hash }, files)
                } catch (e: Exception) {
                    err = com.wellsey.rudder.data.Http.friendly(e)
                }
            }
            vm.reloadTorrents()
            err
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
                        val s = vm.torrentApps().firstOrNull { it.type != com.wellsey.rudder.data.ServiceType.DELUGE } ?: return@IconButton
                        vm.torrentAct(s.id, { err -> toast(err, if (t.altSpeed) "Full speed" else "Slow mode on") }) { it.toggleAltSpeed() }
                    }) {
                        Icon(Icons.Rounded.Speed, "Toggle slow mode", tint = if (t.altSpeed) Palette.Amber else Palette.Dim)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (selecting) {
                // Acting on a selection
                Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().glass(fill = Palette.Accent.copy(alpha = 0.12f)).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${selected.size} selected", color = Palette.Text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            if (selected.size == shown.size) "None" else "All", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            modifier = Modifier.press { selected = if (selected.size == shown.size) emptySet() else shown.map { it.key }.toSet() }.padding(8.dp)
                        )
                        Text("Cancel", color = Palette.Dim, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.press { selected = emptySet() }.padding(8.dp))
                    }
                    val chosen = torrents.filter { it.key in selected }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Pause", false) { each(chosen, "Paused") { c, h -> c.pauseMany(h) }; selected = emptySet() }
                        Pill("Resume", false) { each(chosen, "Resumed") { c, h -> c.resumeMany(h) }; selected = emptySet() }
                        Pill("Move…", false) { moving = chosen; selected = emptySet() }
                        Pill("Remove", false) { deleteFiles = false; deleting = chosen }
                    }
                }
            } else {
                LazyRow(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(TFilter.entries) { f -> Pill(f.label, filter == f) { filter = f } }
                }
                if (torrents.isNotEmpty()) {
                    LazyRow(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { SmallAction(Icons.Rounded.Pause, "Pause all") { each(torrents, "Paused everything") { c, _ -> c.pauseMany(listOf("all")) } } }
                        item { SmallAction(Icons.Rounded.PlayArrow, "Resume all") { each(torrents, "Resumed everything") { c, _ -> c.resumeMany(listOf("all")) } } }
                        if (finished.isNotEmpty()) item {
                            SmallAction(Icons.Rounded.DoneAll, "Clear finished (${finished.size})") { deleteFiles = false; deleting = finished }
                        }
                    }
                    Text("Long-press to select several. Swipe right to pause or resume, left to remove.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
            if (shown.isEmpty()) MascotEmpty(com.wellsey.rudder.data.ServiceType.QBITTORRENT, "All quiet", "Nothing in this list right now.")
        }
        items(shown, key = { it.key }) { t ->
            val on = t.key in selected
            Swipeable(
                onRight = { vm.torrentAct(t.serviceId, { err -> toast(err, if (t.paused) "Resumed" else "Paused") }) { if (t.paused) it.resume(t.hash) else it.pause(t.hash) } },
                onLeft = { removeLater(listOf(t), false) },
                rightIcon = if (t.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                enabled = !selecting,
                modifier = Modifier.padding(bottom = 10.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .glass(fill = if (on) Palette.Accent.copy(alpha = 0.18f) else com.wellsey.rudder.ui.theme.LocalRudder.current.card)
                        .combinedClickable(
                            onClick = { if (selecting) selected = if (on) selected - t.key else selected + t.key else filesOf = t },
                            onLongClick = {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                // A finished torrent offers a small menu (move its files, see them, or select);
                                // anything else just starts selecting, as before.
                                if (!selecting && t.progress >= 1f) menuFor = t else selected = if (on) selected - t.key else selected + t.key
                            },
                        )
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        if (selecting) Checkbox(checked = on, onCheckedChange = { selected = if (on) selected - t.key else selected + t.key }, modifier = Modifier.size(36.dp))
                        Column(Modifier.weight(1f).padding(top = 4.dp)) {
                            Text(t.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(t.group, t.category.ifBlank { null }, Fmt.bytes(t.size)).joinToString(" · "),
                                color = if (t.group == "Error") Palette.Red else Palette.Dim, fontSize = 12.sp
                            )
                        }
                        if (!selecting) {
                            IconButton(onClick = {
                                vm.torrentAct(t.serviceId, { err -> toast(err, if (t.paused) "Resumed" else "Paused") }) {
                                    if (t.paused) it.resume(t.hash) else it.pause(t.hash)
                                }
                            }) {
                                Icon(if (t.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (t.paused) "Resume" else "Pause", tint = Palette.Text)
                            }
                            IconButton(onClick = { deleteFiles = false; deleting = listOf(t) }) { Icon(Icons.Rounded.Delete, "Delete", tint = Palette.Faint) }
                        }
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
    }

    filesOf?.let { t -> TorrentFilesSheet(vm, t) { filesOf = null } }
    moving?.let { list -> MoveTorrentSheet(vm, list, { err -> toast(err, "Moving the files") }) { moving = null } }
    menuFor?.let { t ->
        AlertDialog(
            onDismissRequest = { menuFor = null },
            title = { Text(t.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp) },
            text = {
                Column {
                    listOf(
                        Triple(Icons.Rounded.DriveFileMove, "Move files…", { moving = listOf(t) }),
                        Triple(Icons.Rounded.FolderOpen, "Show files", { filesOf = t }),
                        Triple(Icons.Rounded.CheckCircle, "Select", { selected = selected + t.key }),
                    ).forEach { (icon, label, go) ->
                        Row(
                            Modifier.fillMaxWidth().press { menuFor = null; go() }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, tint = Palette.Accent)
                            Text(label, color = Palette.Text, fontSize = 15.sp, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { menuFor = null }) { Text("Cancel") } }
        )
    }

    if (deleting.isNotEmpty()) {
        val list = deleting
        AlertDialog(
            onDismissRequest = { deleting = emptyList() },
            title = { Text(if (list.size == 1) "Remove this torrent?" else "Remove ${list.size} torrents?") },
            text = {
                Column {
                    if (list.size == 1) Text(list[0].name, color = Palette.Dim, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    else Text("${Fmt.bytes(list.sumOf { it.size })} in total. You'll have a few seconds to undo.", color = Palette.Dim, fontSize = 14.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.press { deleteFiles = !deleteFiles }) {
                        Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                        Text("Also delete the downloaded files")
                    }
                    if (!deleteFiles) Text("Files stay on your server; Sonarr and Radarr keep their copies either way.", color = Palette.Faint, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = emptyList()
                    selected = emptySet()
                    removeLater(list, deleteFiles)
                }) { Text("Remove", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { deleting = emptyList() }) { Text("Cancel") } }
        )
    }
}

@Composable
internal fun SmallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.press(onClick = onClick).glass(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Palette.Text, modifier = Modifier.size(18.dp))
        Text(label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
    }
}

/** A card you can swipe: right for [onRight] (it springs back), left for [onLeft] (usually remove, with Undo). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun Swipeable(
    onRight: (() -> Unit)?,
    onLeft: () -> Unit,
    rightIcon: androidx.compose.ui.graphics.vector.ImageVector,
    leftIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Delete,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Only a long, deliberate drag acts, and only when you let go. A quick flick while scrolling springs back, however fast it is.
    val holder = remember { arrayOfNulls<androidx.compose.material3.SwipeToDismissBoxState>(1) }
    var width by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { false }, positionalThreshold = { it * FAR })
    holder[0] = state
    val latestRight = androidx.compose.runtime.rememberUpdatedState(onRight)
    val latestLeft = androidx.compose.runtime.rememberUpdatedState(onLeft)
    val past = width > 0f && kotlin.math.abs(runCatching { state.requireOffset() }.getOrDefault(0f)) >= width * FAR
    // A tick as the swipe passes the point where letting go will act.
    LaunchedEffect(past) { if (past) com.wellsey.rudder.ui.components.Buzz.tick() }
    SwipeToDismissBox(
        state,
        modifier = modifier.onSizeChanged { width = it.width.toFloat() }.pointerInput(Unit) {
            // Watch for the finger lifting (without taking the touch): that's when a long enough drag counts.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial) } while (e.changes.any { it.pressed })
                val at = runCatching { holder[0]!!.requireOffset() }.getOrDefault(0f)
                if (width > 0f && kotlin.math.abs(at) >= width * FAR) {
                    if (at > 0) latestRight.value?.invoke() else latestLeft.value()
                }
            }
        },
        enableDismissFromStartToEnd = enabled && onRight != null,
        enableDismissFromEndToStart = enabled,
        backgroundContent = {
            val dir = state.dismissDirection
            val right = dir == SwipeToDismissBoxValue.StartToEnd
            if (dir != SwipeToDismissBoxValue.Settled) Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))
                    .background(if (right) Palette.Accent.copy(alpha = if (past) 0.6f else 0.25f) else Palette.Red.copy(alpha = if (past) 0.7f else 0.3f))
                    .padding(horizontal = 24.dp),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!right) Text(if (past) "Let go" else "Keep going", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(end = 10.dp))
                    Icon(if (right) rightIcon else leftIcon, null, tint = Color.White)
                    if (right) Text(if (past) "Let go" else "Keep going", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    ) { content() }
}

/** How far across a card you have to drag before letting go acts: most of the way. */
private const val FAR = 0.7f

@Suppress("unused")
private val keep = Modifier.size(1.dp).width(1.dp)


/**
 * The files inside one torrent (the episodes of a season pack, say), grouped by folder.
 * Untick a file or a whole folder to skip it; nothing is asked when a torrent is added.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TorrentFilesSheet(vm: RudderViewModel, t: com.wellsey.rudder.data.Torrent, onClose: () -> Unit) {
    val s = remember(t.serviceId) { com.wellsey.rudder.data.ServiceStore.get(t.serviceId) }
    val client = remember(s) { s?.let { com.wellsey.rudder.data.TorrentClient.of(it) } }
    var files by remember { mutableStateOf<List<com.wellsey.rudder.data.TFile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(t.hash, reload) {
        if (client == null) { error = "This torrent app isn't set up any more"; return@LaunchedEffect }
        runCatching { client.files(t.hash) }
            .onSuccess { files = it.sortedBy { f -> f.path.lowercase() }; error = null }
            .onFailure { error = com.wellsey.rudder.data.Http.friendly(it) }
    }
    fun change(indexes: List<Int>, wanted: Boolean) {
        val c = client ?: return
        val before = files
        // Show the change straight away; put it back if the app says no.
        files = files?.map { if (it.index in indexes) it.copy(wanted = wanted) else it }
        busy = true
        scope.launch {
            runCatching { c.setWanted(t.hash, indexes, wanted) }
                .onSuccess { com.wellsey.rudder.ui.components.Buzz.toggle(wanted) }
                .onFailure { e ->
                    files = before
                    com.wellsey.rudder.ui.components.Buzz.error()
                    android.widget.Toast.makeText(ctx, com.wellsey.rudder.data.Http.friendly(e), android.widget.Toast.LENGTH_LONG).show()
                }
            busy = false
            vm.reloadTorrents()
        }
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose, containerColor = Palette.Bg, sheetState = com.wellsey.rudder.ui.components.rememberSteadySheetState()) {
        val list = files
        // Folders under the torrent's own top folder, so a season pack groups neatly.
        val root = list?.map { it.path.substringBefore('/', "") }?.distinct()?.singleOrNull()?.takeIf { r -> r.isNotBlank() && list.all { it.path.contains('/') } }
        fun folderOf(f: com.wellsey.rudder.data.TFile): String {
            val p = if (root != null) f.path.removePrefix("$root/") else f.path
            return p.substringBeforeLast('/', "")
        }
        val groups = list?.groupBy(::folderOf)?.toSortedMap(compareBy { it.lowercase() })
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Text(t.name, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val wanted = list?.filter { it.wanted }
                Text(
                    when {
                        list == null && error == null -> "Fetching the files…"
                        list == null -> ""
                        else -> "${wanted!!.size} of ${list.size} files · ${Fmt.bytes(wanted.sumOf { it.size })} of ${Fmt.bytes(list.sumOf { it.size })} to download"
                    },
                    color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp)
                )
                Text("Untick anything you don't want. Skipped files aren't downloaded.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                error?.let {
                    Text(it, color = Palette.Amber, fontSize = 13.sp)
                    TextButton(onClick = { error = null; reload++ }) { Text("Try again") }
                }
                if (list != null && list.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    SmallAction(Icons.Rounded.PlayArrow, "Get all") { change(list.filter { !it.wanted }.map { it.index }, true) }
                    SmallAction(Icons.Rounded.Pause, "Skip all") { change(list.filter { it.wanted }.map { it.index }, false) }
                }
            }
            groups?.forEach { (folder, inFolder) ->
                if (groups.size > 1 || folder.isNotBlank()) item(key = "dir:$folder") {
                    val all = inFolder.all { it.wanted }
                    val none = inFolder.none { it.wanted }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp).press { change(inFolder.map { it.index }, !all) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.TriStateCheckbox(
                            state = when { all -> androidx.compose.ui.state.ToggleableState.On; none -> androidx.compose.ui.state.ToggleableState.Off; else -> androidx.compose.ui.state.ToggleableState.Indeterminate },
                            onClick = { change(inFolder.map { it.index }, !all) },
                            enabled = !busy
                        )
                        Column(Modifier.weight(1f)) {
                            Text(folder.ifBlank { "Top folder" }, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${inFolder.size} files · ${Fmt.bytes(inFolder.sumOf { it.size })}", color = Palette.Faint, fontSize = 12.sp)
                        }
                    }
                }
                items(inFolder, key = { "f:${it.index}" }) { f ->
                    Row(
                        Modifier.fillMaxWidth().padding(start = if (groups.size > 1 || folder.isNotBlank()) 20.dp else 0.dp).press { change(listOf(f.index), !f.wanted) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = f.wanted, onCheckedChange = { change(listOf(f.index), it) }, enabled = !busy)
                        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                            Text(f.name, color = if (f.wanted) Palette.Text else Palette.Faint, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(Fmt.bytes(f.size), if (f.progress >= 1f) "done" else if (!f.wanted) "skipped" else "${(f.progress * 100).toInt()}%").joinToString(" · "),
                                color = Palette.Faint, fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
