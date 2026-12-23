package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.Pill
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.ArrowUpward
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.PlayCircle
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import com.wellsey.rudder.ui.components.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.theme.LocalRudder
import com.wellsey.rudder.util.Fmt

@Composable
fun DetailScreen(vm: RudderViewModel, key: String, nav: Nav) {
    val ctx = LocalContext.current
    val library by vm.library.collectAsState()
    val m = library.firstOrNull { it.key == key }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteFiles by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var searchChoice by remember { mutableStateOf(false) }
    val services by vm.services.collectAsState()
    val jellyfin = services.firstOrNull { it.type == com.wellsey.rudder.data.ServiceType.JELLYFIN }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val bg = LocalRudder.current.bg
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    var changingFolder by remember { mutableStateOf(false) }

    GlassBackground(Modifier.blockTouches()) {
        if (m == null) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
                IconButton(onClick = nav.back) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Text("Loading…", color = Palette.Dim, modifier = Modifier.padding(top = 20.dp))
            }
            return@GlassBackground
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    AsyncImage(m.fanart ?: m.poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.35f to Color.Transparent, 1f to bg)
                        )
                    )
                    Row(Modifier.statusBarsPadding().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = nav.back) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Color.White) }
                        Spacer(Modifier.weight(1f))
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Color.White) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Remove from ${if (m.kind == Kind.TV) "Sonarr" else "Radarr"}") },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                    onClick = {
                                        menu = false
                                        confirmDelete = true
                                    }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 20.dp).offset(y = (-70).dp), verticalAlignment = Alignment.Bottom) {
                    Poster(m.poster, Modifier.width(110.dp).height(165.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp)
                        val bits = listOfNotNull(
                            m.year.takeIf { it > 0 }?.toString(),
                            m.subtitle.ifBlank { null },
                            m.certification.ifBlank { null },
                            m.runtime.takeIf { it > 0 }?.let { "$it min" },
                        )
                        Text(bits.joinToString(" · "), color = Palette.Dim, fontSize = 13.sp)
                        Text(m.status.replaceFirstChar { it.uppercase() }, color = Palette.Faint, fontSize = 12.sp)
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp).offset(y = (-54).dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionPill(
                            if (m.monitored) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            if (m.monitored) "Auto-download on" else "Auto-download off", m.monitored, Modifier.weight(1f)
                        ) {
                            if (!busy) {
                                busy = true
                                vm.act(m.serviceId, { err -> busy = false; if (err != null) toast(err) }) { it.setMonitored(m, !m.monitored) }
                            }
                        }
                        ActionPill(Icons.Rounded.Search, if (m.kind == Kind.TV) "Search missing" else "Search", false, Modifier.weight(1f)) {
                            if (m.kind == Kind.TV) searchChoice = true
                            else vm.act(m.serviceId, { err -> toast(err ?: "Search started") }, refresh = false) { it.search(m) }
                        }
                        if (m.kind == Kind.MOVIE) {
                            ActionPill(Icons.Rounded.ManageSearch, "Choose", false, Modifier.weight(1f)) {
                                nav.open(Route.Releases(m.serviceId, "movieId=${m.id}", m.title, "Pick a release"))
                            }
                        }
                    }

                    if (jellyfin != null && m.have > 0) {
                        Row(
                            Modifier.padding(top = 12.dp).fillMaxWidth().glass().press {
                                scope.launch {
                                    val raw = m.raw
                                    val ids = mapOf(
                                        "Tvdb" to raw.optString("tvdbId"), "Tmdb" to raw.optString("tmdbId"), "Imdb" to raw.optString("imdbId"),
                                    )
                                    val link = try {
                                        com.wellsey.rudder.data.JellyfinClient(jellyfin).linkFor(m.title, m.year, m.kind == Kind.MOVIE, ids)
                                    } catch (e: Exception) {
                                        toast(com.wellsey.rudder.data.Http.friendly(e)); return@launch
                                    }
                                    if (link == null) toast("Jellyfin doesn't have this yet. It may need a library scan.")
                                    else runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))) }
                                        .onFailure { toast("No app to open Jellyfin links") }
                                }
                            }.padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PlayCircle, null, tint = Palette.Accent)
                            Text("Play in Jellyfin", color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp).weight(1f))
                            Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint)
                        }
                    }

                    Row(Modifier.fillMaxWidth().padding(top = 16.dp).glass().padding(16.dp)) {
                        Fact(if (m.kind == Kind.TV) "Episodes" else "File", if (m.kind == Kind.TV) "${m.have} / ${m.total}" else if (m.complete) "Downloaded" else "Missing", Modifier.weight(1f))
                        Fact("On disk", Fmt.bytes(m.sizeOnDisk), Modifier.weight(1f))
                        if (m.kind == Kind.TV) Fact("Seasons", "${m.seasons.count { it.number > 0 }}", Modifier.weight(1f))
                    }
                    if (m.kind == Kind.TV && m.total > 0) {
                        Progress(m.have.toFloat() / m.total, Modifier.padding(top = 10.dp), if (m.complete) Palette.Green else Palette.Accent)
                    }

                    // A film's file: format, audio, subtitles and the rest
                    if (m.kind == Kind.MOVIE) {
                        val fileRows = remember(m.raw) { com.wellsey.rudder.data.FileDetails.rows(m.raw.optJSONObject("movieFile")) }
                        if (fileRows.isNotEmpty()) {
                            Column(Modifier.padding(top = 12.dp).fillMaxWidth().glass().padding(16.dp)) {
                                Text("The file", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 6.dp))
                                com.wellsey.rudder.ui.components.FileDetailsList(fileRows)
                            }
                        }
                    }

                    val folder = m.raw.optString("path")
                    if (folder.isNotBlank()) {
                        val file = m.raw.optJSONObject("movieFile")?.optString("relativePath").orEmpty()
                        Column(
                            Modifier.padding(top = 12.dp).fillMaxWidth().glass()
                                .press {
                                    ctx.getSystemService(android.content.ClipboardManager::class.java)
                                        .setPrimaryClip(android.content.ClipData.newPlainText("Folder", folder))
                                    toast("Folder copied")
                                }
                                .padding(16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Saved in", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                if (m.kind != Kind.MUSIC) Text(
                                    "Change", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.press { changingFolder = true }.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            Text(folder, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
                            if (file.isNotBlank()) Text(file, color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        if (changingFolder) ChangeFolderSheet(vm, m, { err -> toast(err ?: "Folder changed") }) { changingFolder = false }
                    }

                    if (m.overview.isNotBlank()) {
                        SectionHeader("Overview")
                        Text(m.overview, color = Palette.Dim, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                    if (m.kind == Kind.TV && m.seasons.isNotEmpty()) SectionHeader("Seasons")
                }
            }
            if (m.kind == Kind.TV) {
                items(m.seasons.sortedByDescending { it.number }, key = { "s" + it.number }) { s ->
                    Row(
                        // Offset first so the tap area moves with the card (it used to sit 54dp below it).
                        Modifier.offset(y = (-54).dp).padding(horizontal = 20.dp).fillMaxWidth().padding(bottom = 8.dp)
                            .press { nav.open(Route.Season(m.key, s.number)) }.glass()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(if (s.number == 0) "Specials" else "Season ${s.number}", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${s.have} of ${s.total} episodes" + if (!s.monitored) " · not monitored" else "",
                                color = Palette.Dim, fontSize = 13.sp
                            )
                        }
                        val done = s.total > 0 && s.have >= s.total
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(if (done) Palette.Green else if (s.monitored) Palette.Accent else Palette.Faint))
                        Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }

    if (searchChoice && m != null) {
        AlertDialog(
            onDismissRequest = { searchChoice = false },
            title = { Text("Search for ${m.title}") },
            text = {
                Column {
                    Text("Just the missing episodes set to auto-download, or every episode that's aired but isn't downloaded yet.", color = Palette.Dim, fontSize = 14.sp)
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        searchChoice = false
                        vm.act(m.serviceId, { err -> toast(err ?: "Searching for missing episodes") }, refresh = false) { it.search(m) }
                    }) { Text("Auto-download ones") }
                    TextButton(onClick = {
                        searchChoice = false
                        vm.act(m.serviceId, { err -> if (err != null) toast(err) }, refresh = false) { c ->
                            val ids = c.episodes(m.id).filter { !it.hasFile && it.aired && it.season > 0 }.map { it.id }
                            if (ids.isEmpty()) {
                                toast("Nothing's missing")
                            } else {
                                c.searchEpisodes(ids)
                                toast("Searching for ${ids.size} ${if (ids.size == 1) "episode" else "episodes"}")
                            }
                        }
                    }) { Text("Every missing episode") }
                }
            },
            dismissButton = { TextButton(onClick = { searchChoice = false }) { Text("Cancel") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove ${m?.title ?: ""}?") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.press { deleteFiles = !deleteFiles }) {
                    Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                    Text("Also delete the files from disk")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val target = m ?: return@TextButton
                    vm.act(target.serviceId, { err ->
                        if (err != null) toast(err) else {
                            toast("Removed")
                            nav.back()
                        }
                    }) { it.delete(target, deleteFiles) }
                }) { Text("Remove", color = Palette.Red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ActionPill(icon: ImageVector, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.press(onClick = onClick).clip(RoundedCornerShape(50))
            .background(if (on) Palette.Accent else Palette.Wash.copy(alpha = 0.08f))
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (on) Palette.OnAccent else Palette.Text
        Icon(icon, null, tint = c, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = c, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun Fact(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Palette.Faint, fontSize = 12.sp)
        Text(value, color = Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}


/**
 * Change where a show or film lives, like Sonarr/Radarr's Edit → Path. Browse the server's folders as Sonarr/Radarr
 * see them, jump to a library folder, or type a path; then either move the files there or just point at it.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChangeFolderSheet(vm: RudderViewModel, m: com.wellsey.rudder.data.Media, onDone: (String?) -> Unit, onClose: () -> Unit) {
    val current = m.raw.optString("path").trimEnd('/')
    val client = remember(m.serviceId) { vm.client(m.serviceId) }
    var path by remember { mutableStateOf(current) }
    var browse by remember { mutableStateOf(current.substringBeforeLast('/', "/").ifBlank { "/" }) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    var roots by remember { mutableStateOf<List<String>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    val name = current.substringAfterLast('/')
    LaunchedEffect(Unit) { roots = runCatching { client?.rootFolders().orEmpty().map { it.trimEnd('/') } }.getOrDefault(emptyList()) }
    LaunchedEffect(browse) {
        folders = null
        error = null
        try {
            folders = client?.folders(browse).orEmpty().sortedBy { it.lowercase() }
        } catch (e: Exception) {
            folders = emptyList()
            error = com.wellsey.rudder.data.Http.friendly(e)
        }
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose, containerColor = Palette.Bg, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("Change folder", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text("Now: $current", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            androidx.compose.material3.OutlinedTextField(
                path, { path = it }, singleLine = true, label = { Text("New folder") }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                supportingText = { Text("As ${vm.services.value.firstOrNull { it.id == m.serviceId }?.name ?: "Sonarr/Radarr"} sees it. Pick below or type it.") }
            )
            if (roots.isNotEmpty()) {
                Text("Library folders", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                androidx.compose.foundation.lazy.LazyRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(roots) { r -> Pill(r, path.startsWith("$r/")) { path = "$r/$name"; browse = r } }
                }
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { browse = browse.trimEnd('/').substringBeforeLast('/', "").ifBlank { "/" } }, enabled = browse != "/") {
                    Icon(Icons.Rounded.ArrowUpward, "Up a folder", tint = if (browse != "/") Palette.Text else Palette.Faint)
                }
                Text(browse, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    "Use this", color = Palette.Accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                    modifier = Modifier.press { path = browse }.padding(8.dp)
                )
            }
            error?.let { Text(it, color = Palette.Amber, fontSize = 12.sp) }
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(horizontal = 12.dp)) {
            val list = folders
            if (list == null) item { Text("Looking…", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
            else if (list.isEmpty() && error == null) item { Text("No folders in here.", color = Palette.Faint, fontSize = 13.sp, modifier = Modifier.padding(12.dp)) }
            else items(list, key = { it }) { f ->
                Row(
                    Modifier.fillMaxWidth().press { browse = f; path = f }.padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Folder, null, tint = if (f == path) Palette.Accent else Palette.Dim)
                    Text(f.substringAfterLast('/'), color = Palette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Cancel") }
            val changed = path.isNotBlank() && path.trimEnd('/') != current
            Text(
                "Save", color = if (changed) Palette.OnAccent else Palette.Faint, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 10.dp).press(enabled = changed) { asking = true }
                    .then(if (changed) Modifier.glass(RoundedCornerShape(50), Palette.Accent) else Modifier.glass(RoundedCornerShape(50)))
                    .padding(horizontal = 22.dp, vertical = 12.dp)
            )
        }
    }
    if (asking) {
        val dest = "/" + path.trim().trim('/')
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Move the files too?") },
            text = {
                Text(
                    "New folder: $dest\n\nMove files: Sonarr/Radarr moves everything from the old folder to the new one.\n\nThey're already there: just look in the new folder (for files you've moved yourself).",
                    color = Palette.Dim, fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    vm.act(m.serviceId, onDone) { it.setPath(m, dest, moveFiles = true) }
                    onClose()
                }) { Text("Move files") }
            },
            dismissButton = {
                TextButton(onClick = {
                    asking = false
                    vm.act(m.serviceId, onDone) { it.setPath(m, dest, moveFiles = false) }
                    onClose()
                }) { Text("They're already there") }
            }
        )
    }
}
