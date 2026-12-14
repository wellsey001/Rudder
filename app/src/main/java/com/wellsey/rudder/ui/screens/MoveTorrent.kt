package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.Torrent
import com.wellsey.rudder.data.TorrentClient
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.components.glass

private fun parentOf(p: String): String = p.trimEnd('/').substringBeforeLast('/', "").ifBlank { "/" }
private fun join(a: String, b: String): String = a.trimEnd('/') + "/" + b.trim('/')

/**
 * Moves a finished torrent's files somewhere else on the server. You browse the server's folders
 * (as the torrent app sees them), can make a new folder, then "Move here". The torrent keeps
 * seeding from its new place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveTorrentSheet(vm: RudderViewModel, list: List<Torrent>, onDone: (String?) -> Unit, onClose: () -> Unit) {
    val t = list.first()
    val torrents = list
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var recent by remember { mutableStateOf(MoveSpots.recent(ctx)) }
    var starred by remember { mutableStateOf(MoveSpots.starred(ctx)) }
    val svc = remember(t.serviceId) { ServiceStore.get(t.serviceId) }
    val client = remember(svc) { svc?.let { TorrentClient.of(it) } }
    // If the torrent app can't list folders, borrow Sonarr's (or Radarr's) view of the server.
    val helper = remember { ServiceStore.services.value.firstOrNull { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR } }
    var path by remember { mutableStateOf(t.savePath.trimEnd('/').ifBlank { "/" }) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    var viaHelper by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var made by remember { mutableStateOf(setOf<String>()) } // new folders, made for real when you move
    var naming by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Shortcuts to the top level and your library folders, so other shares are a tap away.
    var top by remember { mutableStateOf<List<String>>(emptyList()) }
    var libraries by remember { mutableStateOf<List<Triple<String, String, Boolean>>>(emptyList()) } // path, app name, visible to the torrent app
    var showHelp by remember { mutableStateOf(false) }
    val nav = LocalNav.current
    LaunchedEffect(Unit) {
        val tops = runCatching { client?.folders("/") }.getOrNull()
        top = tops.orEmpty()
        val arrs = ServiceStore.services.value.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR }
        libraries = arrs.flatMap { s -> runCatching { ArrClient(s).rootFolders() }.getOrDefault(emptyList()).map { it.trimEnd('/') to s.name } }
            .distinctBy { it.first }
            .map { (p, app) ->
                // Can the torrent app see it? If it can list folders, ask; otherwise assume yes.
                val seen = if (tops == null) true else runCatching { client?.folders(p) != null }.getOrDefault(false)
                Triple(p, app, seen)
            }
    }

    LaunchedEffect(path) {
        folders = null
        error = null
        if (path in made) { folders = emptyList(); return@LaunchedEffect }
        try {
            val own = if (viaHelper) null else client?.folders(path)
            folders = own ?: run {
                viaHelper = true
                helper?.let { ArrClient(it).folders(if (path == "/") "/" else path) }
                    ?: throw IllegalStateException("Your torrent app can't list folders. Type the folder instead, or add Sonarr or Radarr so Rudder can browse.")
            }
        } catch (e: Exception) {
            folders = emptyList()
            error = if (e is IllegalStateException) e.message else Http.friendly(e)
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = state, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(if (list.size == 1) "Move files" else "Move ${list.size} torrents", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(if (list.size == 1) t.name else list.joinToString(", ") { it.name }, color = Palette.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (list.size == 1 && t.savePath.isNotBlank()) Text("Now in ${t.savePath}", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            // Places: the top level, your library folders, then starred and recent spots.
            androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { com.wellsey.rudder.ui.components.Pill("Top level", path == "/") { path = "/" } }
                items(top.filter { p -> libraries.none { it.first == p.trimEnd('/') } }) { p ->
                    com.wellsey.rudder.ui.components.Pill(p.trimEnd('/').substringAfterLast('/').ifBlank { p }, path == p.trimEnd('/')) { path = p.trimEnd('/') }
                }
                items(libraries) { (p, app, seen) ->
                    com.wellsey.rudder.ui.components.Pill("${p.substringAfterLast('/').ifBlank { p }} ($app)", path == p) {
                        if (seen) path = p else showHelp = true
                    }
                }
            }
            val hidden = libraries.filter { !it.third }
            if (hidden.isNotEmpty()) Column(Modifier.padding(top = 10.dp).fillMaxWidth().glass().padding(12.dp)) {
                Text(
                    "${svc?.name ?: "Your torrent app"} can't see ${hidden.joinToString { it.first }}",
                    color = Palette.Amber, fontWeight = FontWeight.SemiBold, fontSize = 13.sp
                )
                Text(
                    "Each Docker app only sees the shares mapped into it, so your media share is out of its reach. Either let Sonarr or Radarr move it into your library (they can see both shares), or give the torrent app access.",
                    color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                )
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (list.size == 1 && nav != null) {
                        val arrs = ServiceStore.services.value.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR }
                        val cat = t.category.lowercase()
                        val guess = arrs.firstOrNull { a -> (a.type == ServiceType.SONARR && ("tv" in cat || "sonarr" in cat || "show" in cat)) || (a.type == ServiceType.RADARR && ("movie" in cat || "radarr" in cat || "film" in cat)) }
                        val videoExt = Regex("""(?i)\.(mkv|mp4|avi|m4v|ts|mov|wmv)$""")
                        val folder = if (videoExt.containsMatchIn(t.name)) t.savePath else t.savePath.trimEnd('/') + "/" + t.name
                        (if (guess != null) listOf(guess) else arrs).forEach { a ->
                            com.wellsey.rudder.ui.components.Pill(if (guess != null) "Import with ${a.name}" else if (a.type == ServiceType.SONARR) "It's a show" else "It's a film", true) {
                                onClose()
                                nav.open(Route.ManualImport(a.id, t.hash, t.name, folder))
                            }
                        }
                    }
                    com.wellsey.rudder.ui.components.Pill(if (showHelp) "Hide how" else "How to give access", false) { showHelp = !showHelp }
                }
                if (showHelp) Text(
                    "In Unraid: Docker → click ${svc?.name ?: "your torrent app"} → Edit → \"Add another Path, Port, Variable…\" → Path. " +
                        "Set Container Path to ${hidden.first().first} and Host Path to that share (for example /mnt/user/${hidden.first().first.trim('/').substringBefore('/')}), Access Mode Read/Write, then Apply. " +
                        "Better still, map one parent share (like /data) holding both downloads and media into every app, so moves are instant.",
                    color = Palette.Faint, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp)
                )
            }
            // Starred and recent places, so the usual spots are one tap.
            val spots = (starred.sorted() + recent.filter { it !in starred }).take(10)
            if (spots.isNotEmpty()) androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(spots) { p ->
                    com.wellsey.rudder.ui.components.Pill((if (p in starred) "★ " else "") + p.trimEnd('/').substringAfterLast('/').ifBlank { p }, path == p) { path = p }
                }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                com.wellsey.rudder.ui.components.IconButton(onClick = { path = parentOf(path) }, enabled = path != "/") {
                    Icon(Icons.Rounded.ArrowUpward, "Up a folder", tint = if (path != "/") Palette.Text else Palette.Faint)
                }
                Text(
                    path, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).press { typing = true }
                )
                com.wellsey.rudder.ui.components.IconButton(onClick = {
                    MoveSpots.star(ctx, path, path !in starred)
                    starred = MoveSpots.starred(ctx)
                }, enabled = path != "/") {
                    Icon(if (path in starred) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (path in starred) "Unstar this folder" else "Star this folder", tint = if (path in starred) Palette.Amber else Palette.Faint)
                }
                com.wellsey.rudder.ui.components.IconButton(onClick = { naming = true }) {
                    Icon(Icons.Rounded.CreateNewFolder, "New folder", tint = Palette.Accent)
                }
            }
            if (viaHelper) Text(
                "Showing folders as ${helper?.name ?: "Sonarr"} sees them. They only match your torrent app if both use the same paths (like /data).",
                color = Palette.Amber, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)
            )
            error?.let { Text(it, color = Palette.Amber, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp)) }
        }
        val list = ((folders ?: emptyList()) + made.filter { parentOf(it) == path }).distinct().sortedBy { it.lowercase() }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 12.dp)) {
            if (folders == null) item { Text("Looking…", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
            else if (list.isEmpty() && error == null) item { Text("No folders in here.", color = Palette.Faint, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
            items(list, key = { it }) { f ->
                Row(
                    Modifier.fillMaxWidth().press { path = f }.padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Folder, null, tint = if (f in made) Palette.Accent else Palette.Dim, modifier = Modifier.size(22.dp))
                    Text(f.trimEnd('/').substringAfterLast('/'), color = Palette.Text, fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (f in made) Text("new", color = Palette.Accent, fontSize = 11.sp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Cancel") }
            Row(Modifier.weight(1f)) {}
            val same = torrents.all { path.trimEnd('/') == it.savePath.trimEnd('/') }
            Row(
                Modifier.press(enabled = !same && path != "/") { confirm = true }
                    .then(if (!same && path != "/") Modifier.glass(androidx.compose.foundation.shape.RoundedCornerShape(50), Palette.Accent.copy(alpha = 0.35f)) else Modifier.glass(androidx.compose.foundation.shape.RoundedCornerShape(50)))
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.DriveFileMove, null, tint = Palette.Text, modifier = Modifier.size(18.dp))
                Text("Move here", color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("New folder") },
            text = {
                Column {
                    Text("Inside $path", color = Palette.Dim, fontSize = 13.sp)
                    OutlinedTextField(name, { name = it.replace("/", "") }, singleLine = true, placeholder = { Text("Folder name") }, modifier = Modifier.padding(top = 8.dp))
                    Text("It's made on the server when you move the files.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val p = join(path, name.trim())
                    made = made + p
                    naming = false
                    path = p
                }, enabled = name.isNotBlank()) { Text("Make") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } }
        )
    }

    if (typing) {
        var typed by remember { mutableStateOf(path) }
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text("Go to folder") },
            text = { OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    val p = "/" + typed.trim().trim('/')
                    typing = false
                    path = p
                }) { Text("Go") }
            },
            dismissButton = { TextButton(onClick = { typing = false }) { Text("Cancel") } }
        )
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Move here?") },
            text = {
                Text(
                    "${if (list.size == 1) t.name else "${list.size} torrents"}\n\nto $path\n\n${if (list.map { it.serviceId }.distinct().size > 1) "They're in different torrent apps, so check this folder means the same place in each. " else ""}The torrent keeps seeding from the new place. Sonarr and Radarr won't track it if you move it out of their download folder.",
                    color = Palette.Dim, fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val dest = path
                    MoveSpots.used(ctx, dest)
                    list.groupBy { it.serviceId }.forEach { (sid, group) -> vm.torrentAct(sid, onDone) { c -> group.forEach { c.move(it.hash, dest) } } }
                    onClose()
                }) { Text("Move") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}


/** Places you move torrents to: the last few used, and any you've starred. */
object MoveSpots {
    private fun p(ctx: android.content.Context) = ctx.getSharedPreferences("move_spots", android.content.Context.MODE_PRIVATE)
    fun recent(ctx: android.content.Context): List<String> = p(ctx).getString("recent", "")!!.split('\n').filter { it.isNotBlank() }
    fun starred(ctx: android.content.Context): Set<String> = p(ctx).getStringSet("starred", emptySet())!!
    fun used(ctx: android.content.Context, path: String) {
        val list = (listOf(path) + recent(ctx).filter { it != path }).take(6)
        p(ctx).edit().putString("recent", list.joinToString("\n")).apply()
    }
    fun star(ctx: android.content.Context, path: String, on: Boolean) {
        val now = starred(ctx).toMutableSet().apply { if (on) add(path) else remove(path) }
        p(ctx).edit().putStringSet("starred", now).apply()
    }
}
