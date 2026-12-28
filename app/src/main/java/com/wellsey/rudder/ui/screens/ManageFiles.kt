package com.wellsey.rudder.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import com.wellsey.rudder.ui.components.SectionHeader
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import com.wellsey.rudder.ui.components.pressLong
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.RemoteFile
import com.wellsey.rudder.data.Ssh
import com.wellsey.rudder.data.shq
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.util.Fmt
import java.time.Instant

private val textExt = setOf(
    "yml", "yaml", "txt", "cfg", "conf", "ini", "json", "xml", "env", "sh", "md", "log", "toml", "properties", "plg", "py", "js", "css", "html", "php", "csv", "service", "go", "list",
)

/** Whether a file is worth opening in the text editor. */
private fun looksText(f: RemoteFile): Boolean {
    val ext = f.name.substringAfterLast('.', "").lowercase()
    return ext in textExt || f.name.startsWith(".") || f.name == "go" || f.name == "name" || f.name == "description" || (!f.name.contains('.') && f.size < 64_000)
}

private val places = listOf(
    "Shares" to "/mnt/user",
    "Appdata" to "/mnt/user/appdata",
    "Disks" to "/mnt",
    "Flash" to "/boot",
    "Config" to "/boot/config",
    "Compose" to com.wellsey.rudder.data.Compose.ROOT,
    "Logs" to "/var/log",
)

/** Browse the server's files over SFTP: open, edit, upload, download, rename, move and delete. */
@Composable
fun ManageFiles(st: ManageState) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var files by remember { mutableStateOf<List<RemoteFile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var showHidden by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Pair<String, (String) -> Unit>?>(null) } // title, then what to do with the name
    var nameText by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf<RemoteFile?>(null) }
    val path = st.filesPath
    var selected by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(path) { selected = emptySet() }
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    fun load() {
        error = null
        st.run("Loading…") {
            files = try { Ssh.list(path) } catch (e: Throwable) { error = Http.friendly(e); emptyList() }
        }
    }
    LaunchedEffect(path, st.reload, st.sshVersion) { files = null; load() }

    fun displayName(uri: Uri): String = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "upload"

    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        st.run("Uploading ${uris.size} file${if (uris.size == 1) "" else "s"}…") {
            uris.forEach { u ->
                val name = displayName(u)
                ctx.contentResolver.openInputStream(u)?.let { Ssh.upload(it, path.trimEnd('/') + "/" + name) }
            }
            Buzz.ok(); st.toast("Uploaded to $path"); load()
        }
    }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val f = saving ?: return@rememberLauncherForActivityResult
        saving = null
        if (uri == null) return@rememberLauncherForActivityResult
        st.run("Downloading ${f.name}…") {
            ctx.contentResolver.openOutputStream(uri)?.let { Ssh.download(f.path, it) }
            Buzz.ok(); st.toast("Saved ${f.name} to your phone")
        }
    }

    fun ask(title: String, start: String, then: (String) -> Unit) { nameText = start; naming = title to then }

    /** Opens the folder picker to move or copy [items] somewhere else. */
    fun pickDestination(items: List<RemoteFile>, copy: Boolean) {
        val ui: @Composable () -> Unit = {
            FolderPicker(st, items, copy, start = path, onClose = { st.overlay = null }) { dest ->
                st.overlay = null
                selected = emptySet()
                st.filesPath = dest
                st.reload++
            }
        }
        st.overlay = ui
    }

    fun open(f: RemoteFile) {
        if (f.dir) { st.filesPath = f.path; return }
        if (!looksText(f)) { saving = f; download.launch(f.name); return }
        st.run("Opening ${f.name}…") {
            val text = Ssh.readText(f.path)
            val yaml = f.name.endsWith(".yml") || f.name.endsWith(".yaml")
            st.editing = EditTarget(
                f.name, f.path, text, yaml,
                warning = if (f.path.startsWith("/boot/config")) "This is Unraid's own config on the flash drive. Keep a copy before changing it." else null,
                onSave = { Ssh.writeText(f.path, it) },
            )
        }
    }

    val visible = files.orEmpty().filter { showHidden || !it.name.startsWith(".") }
    val chosen = visible.filter { it.path in selected }
    val home = path == "/mnt/user" && selected.isEmpty()
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree == null) return@rememberLauncherForActivityResult
        val todo = chosen.filter { !it.dir }
        st.run("Downloading ${todo.size} file${if (todo.size == 1) "" else "s"}…") {
            val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
            todo.forEach { f ->
                val doc = android.provider.DocumentsContract.createDocument(ctx.contentResolver, parent, "application/octet-stream", f.name) ?: return@forEach
                ctx.contentResolver.openOutputStream(doc)?.let { Ssh.download(f.path, it) }
            }
            Buzz.ok(); selected = emptySet()
            st.toast("Saved ${todo.size} file${if (todo.size == 1) "" else "s"} to your phone" + if (chosen.any { it.dir }) " (folders skipped)" else "")
        }
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = if (selected.isNotEmpty()) 110.dp else 48.dp)) {
        item {
            if (selected.isNotEmpty()) Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Clear selection", tint = Palette.Text) }
                Column(Modifier.weight(1f)) {
                    Text("${selected.size} selected", color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(path.removePrefix("/mnt/user/").replace("/", " › "), color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = { selected = if (selected.size == visible.size) emptySet() else visible.map { it.path }.toSet() }) {
                    Text(if (selected.size == visible.size) "None" else "All", color = Palette.Accent, fontSize = 14.sp)
                }
            } else if (!home) {
                // Where we are: back to the shares, then each folder, tappable.
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Accent.copy(alpha = 0.16f)).press { st.filesPath = "/mnt/user" }.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Storage, null, tint = Palette.Accent, modifier = Modifier.size(16.dp))
                        Text(" Shares", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    val parts = (if (path.startsWith("/mnt/user/")) path.removePrefix("/mnt/user/") else path.trimStart('/')).split('/').filter { it.isNotEmpty() }
                    val base = if (path.startsWith("/mnt/user/")) "/mnt/user" else ""
                    parts.forEachIndexed { i, p ->
                        val to = base + "/" + parts.take(i + 1).joinToString("/")
                        Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint, modifier = Modifier.size(18.dp))
                        Text(p, color = if (i == parts.lastIndex) Palette.Text else Palette.Dim, fontSize = 14.sp, fontWeight = if (i == parts.lastIndex) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.press { st.filesPath = to }.padding(4.dp))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionChip(Icons.Rounded.ArrowUpward, "Up") { st.filesPath = path.substringBeforeLast('/').ifBlank { "/" } }
                    ActionChip(Icons.Rounded.Upload, "Upload") { upload.launch(arrayOf("*/*")) }
                    ActionChip(Icons.Rounded.CreateNewFolder, "New folder") { ask("New folder", "") { n -> st.run("Making $n…") { Ssh.mkdirs(path.trimEnd('/') + "/" + n); load() } } }
                    ActionChip(Icons.Rounded.NoteAdd, "New file") {
                        ask("New file", "") { n ->
                            val p = path.trimEnd('/') + "/" + n
                            st.run("Making $n…") {
                                Ssh.writeText(p, "")
                                load()
                                st.editing = EditTarget(n, p, "", n.endsWith(".yml") || n.endsWith(".yaml"), onSave = { Ssh.writeText(p, it) })
                            }
                        }
                    }
                    ActionChip(Icons.Rounded.CheckCircle, "Select") { visible.firstOrNull()?.let { selected = setOf(it.path) } }
                    ActionChip(Icons.Rounded.Refresh, "Refresh") { load() }
                    ActionChip(if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, if (showHidden) "Hide hidden" else "Show hidden") { showHidden = !showHidden }
                }
            }
            if (home) SharesHome(st, files.orEmpty())
            error?.let { Hint(it) }
            if (!home && files?.isEmpty() == true && error == null) Hint("This folder is empty.")
        }
        val list = if (home) emptyList() else visible
        items(list, key = { it.path }) { f -> FileRow(
            f,
            selecting = selected.isNotEmpty(),
            isSelected = f.path in selected,
            onSelect = { selected = if (f.path in selected) selected - f.path else selected + f.path },
            onOpen = { open(f) }, onAction = { a ->
            when (a) {
                "Open" -> open(f)
                "Download" -> { saving = f; download.launch(f.name) }
                "Rename" -> ask("Rename", f.name) { n -> st.run("Renaming…") { Ssh.rename(f.path, f.path.substringBeforeLast('/') + "/" + n); load() } }
                "Move to…" -> pickDestination(listOf(f), copy = false)
                "Copy to…" -> pickDestination(listOf(f), copy = true)
                "Select" -> selected = selected + f.path
                "Copy path" -> { clip.setText(AnnotatedString(f.path)); st.toast("Copied ${f.path}") }
                "Size" -> st.run("Measuring…") { val r = Ssh.exec("du -sh " + com.wellsey.rudder.data.shq(f.path)); st.output = f.name to r.text }
                "Delete" -> st.ask(
                    "Delete ${f.name}?",
                    if (f.dir) "This deletes the folder and everything in it from the server. It can't be undone." else "This deletes the file from the server. It can't be undone."
                ) { st.run("Deleting…") { Ssh.delete(f.path); Buzz.ok(); load() } }
            }
        }) }
    }
    if (selected.isNotEmpty()) Row(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 12.dp).fillMaxWidth()
            .glass(RoundedCornerShape(22.dp)).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        DockButton(Icons.Rounded.DriveFileMove, "Move", Palette.Text) { pickDestination(chosen, copy = false) }
        DockButton(Icons.Rounded.ContentCopy, "Copy", Palette.Text) { pickDestination(chosen, copy = true) }
        DockButton(Icons.Rounded.Download, "Download", Palette.Text) {
            if (chosen.none { !it.dir }) st.toast("Only files can be downloaded, not folders") else many.launch(null)
        }
        DockButton(Icons.Rounded.Delete, "Delete", Palette.Red) {
            st.ask("Delete ${chosen.size} item${if (chosen.size == 1) "" else "s"}?", "These are deleted from the server, folders with everything in them. It can't be undone.") {
                st.run("Deleting…") { chosen.forEach { Ssh.delete(it.path) }; Buzz.ok(); selected = emptySet(); load() }
            }
        }
    }
    }

    naming?.let { (title, then) ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(title) },
            text = { OutlinedTextField(nameText, { nameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = nameText.isNotBlank() && (title.startsWith("Move") || !nameText.contains('/')), onClick = { naming = null; then(nameText.trim()) }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun FileRow(f: RemoteFile, selecting: Boolean, isSelected: Boolean, onSelect: () -> Unit, onOpen: () -> Unit, onAction: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(bottom = 6.dp).fillMaxWidth().then(if (isSelected) Modifier.glass(RoundedCornerShape(16.dp), fill = Palette.Accent.copy(alpha = 0.22f)) else Modifier.glass(RoundedCornerShape(16.dp)))
            .pressLong(onLongClick = onSelect, onClick = { if (selecting) onSelect() else onOpen() }).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) Icon(
            if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (isSelected) "Selected" else "Not selected",
            tint = if (isSelected) Palette.Accent else Palette.Faint, modifier = Modifier.size(22.dp)
        )
        else Icon(if (f.dir) Icons.Rounded.Folder else fileIcon(f.name), null, tint = if (f.dir) Palette.Accent else Palette.Dim, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(f.name + if (f.link) " ↪" else "", color = Palette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (f.dir) null else Fmt.bytes(f.size), if (f.modified > 0) Fmt.ago(Instant.ofEpochMilli(f.modified)) else null).joinToString(" · ").ifBlank { if (f.dir) "Folder" else "" },
                color = Palette.Faint, fontSize = 11.sp, maxLines = 1
            )
        }
        if (selecting) Box(Modifier.size(48.dp)) else Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Palette.Dim) }
            DropdownMenu(menu, { menu = false }) {
                listOfNotNull(
                    "Open", "Select", if (f.dir) null else "Download", "Rename", "Move to…", "Copy to…", "Copy path", if (f.dir) "Size" else null, "Delete",
                ).forEach { a ->
                    DropdownMenuItem(text = { Text(a, color = if (a == "Delete") Palette.Red else Palette.Text) }, onClick = { menu = false; onAction(a) })
                }
            }
        }
    }
}

/**
 * Pick where to move or copy [items]: browse folders (files are hidden), make a new folder if needed,
 * then "Move here". Names that already exist there ask whether to replace or skip them.
 */
@Composable
private fun FolderPicker(st: ManageState, items: List<RemoteFile>, copy: Boolean, start: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var at by remember { mutableStateOf(start) }
    var folders by remember { mutableStateOf<List<RemoteFile>?>(null) }
    var names by remember { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var clash by remember { mutableStateOf<List<String>?>(null) }
    var newFolder by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    androidx.activity.compose.BackHandler { if (at != "/" && at != start) at = at.substringBeforeLast('/').ifBlank { "/" } else onClose() }
    LaunchedEffect(at, reloadKey) {
        folders = null; error = null
        try {
            val all = Ssh.list(at)
            names = all.map { it.name }.toSet()
            folders = all.filter { it.dir }
        } catch (e: Throwable) { error = Http.friendly(e); folders = emptyList() }
    }
    val from = items.firstOrNull()?.path?.substringBeforeLast('/')?.ifBlank { "/" } ?: ""
    val movingDirs = items.filter { it.dir }.map { it.path }
    // Can't put a folder inside itself, and moving to where it already is does nothing.
    val bad = movingDirs.any { at == it || at.startsWith("$it/") }
    val same = !copy && at == from
    val what = if (items.size == 1) "\"${items[0].name}\"" else "${items.size} items"

    fun go(mode: String) {
        val srcs = items.joinToString(" ") { shq(it.path) }
        val flag = if (mode == "skip") "-n" else "-f"
        val cmd = if (copy) "cp -a $flag -- $srcs ${shq(at)}/" else "mv $flag -- $srcs ${shq(at)}/"
        val dest = at
        st.run(if (copy) "Copying $what…" else "Moving $what…") {
            val r = Ssh.exec("$cmd 2>&1", timeoutMs = 4 * 3600_000L)
            if (!r.ok) { Buzz.error(); st.output = (if (copy) "Copy" else "Move") + " didn't finish" to r.text; return@run }
            Buzz.ok()
            st.toast((if (copy) "Copied " else "Moved ") + what + " to " + dest)
            onDone(dest)
        }
    }

    GlassBackground(Modifier.blockTouches()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cancel", tint = Palette.Text) }
                Column(Modifier.weight(1f)) {
                    Text((if (copy) "Copy " else "Move ") + what, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Pick a folder", color = Palette.Dim, fontSize = 12.sp)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                places.forEach { (label, p) -> Pill(label, at == p) { at = p } }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { at = at.substringBeforeLast('/').ifBlank { "/" } }, enabled = at != "/") { Icon(Icons.Rounded.ArrowUpward, "Up a folder", tint = Palette.Text) }
                val parts = at.trim('/').split('/').filter { it.isNotEmpty() }
                Text("/", color = Palette.Accent, fontSize = 14.sp, modifier = Modifier.press { at = "/" }.padding(4.dp))
                parts.forEachIndexed { i, p ->
                    val to = "/" + parts.take(i + 1).joinToString("/")
                    Text(p, color = if (i == parts.lastIndex) Palette.Text else Palette.Accent, fontSize = 14.sp, fontWeight = if (i == parts.lastIndex) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.press { at = to }.padding(4.dp))
                    if (i < parts.lastIndex) Text("/", color = Palette.Faint, fontSize = 14.sp)
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp)) {
                item {
                    Row(
                        Modifier.padding(bottom = 6.dp).fillMaxWidth().glass(RoundedCornerShape(16.dp)).press { newFolder = "" }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
                        Text("  New folder here", color = Palette.Accent, fontSize = 14.sp)
                    }
                    error?.let { Hint(it) }
                    if (folders?.isEmpty() == true && error == null) Text("No folders in here.", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
                }
                items(folders.orEmpty().filter { !it.name.startsWith(".") }, key = { it.path }) { f ->
                    val moving = f.path in movingDirs
                    Row(
                        Modifier.padding(bottom = 6.dp).fillMaxWidth().glass(RoundedCornerShape(16.dp)).press(enabled = !moving) { at = f.path }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Folder, null, tint = if (moving) Palette.Faint else Palette.Accent, modifier = Modifier.size(22.dp))
                        Text(
                            "  " + f.name + if (moving) "  (moving this)" else "", color = if (moving) Palette.Faint else Palette.Text,
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            val reason = when {
                bad -> "A folder can't go inside itself."
                same -> "They're already here. Pick another folder."
                else -> null
            }
            reason?.let { Text(it, color = Palette.Amber, fontSize = 12.sp, modifier = Modifier.padding(bottom = 4.dp)) }
            Text(
                (if (copy) "Copy here" else "Move here") + " · " + (at.substringAfterLast('/').ifBlank { "/" }),
                color = if (reason == null) Palette.OnAccent else Palette.Faint, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 12.dp).fillMaxWidth()
                    .glass(RoundedCornerShape(16.dp), fill = if (reason == null) Palette.Accent else Palette.Wash)
                    .press(enabled = reason == null && folders != null && st.busy == null) {
                        val clashes = items.map { it.name }.filter { it in names }
                        if (clashes.isEmpty()) go("replace") else clash = clashes
                    }.padding(16.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    clash?.let { c ->
        AlertDialog(
            onDismissRequest = { clash = null },
            title = { Text(if (c.size == 1) "\"${c[0]}\" is already there" else "${c.size} names are already there") },
            text = { Text((if (c.size > 1) c.take(6).joinToString(", ") + (if (c.size > 6) "…" else "") + "\n\n" else "") + "Replace what's there, or skip those and " + (if (copy) "copy" else "move") + " the rest?", color = Palette.Dim) },
            confirmButton = { TextButton(onClick = { clash = null; go("replace") }) { Text("Replace", color = Palette.Red) } },
            dismissButton = {
                Row {
                    TextButton(onClick = { clash = null }) { Text("Cancel") }
                    TextButton(onClick = { clash = null; go("skip") }) { Text("Skip") }
                }
            }
        )
    }
    newFolder?.let { n ->
        AlertDialog(
            onDismissRequest = { newFolder = null },
            title = { Text("New folder") },
            text = { OutlinedTextField(n, { newFolder = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = n.isNotBlank() && !n.contains('/'), onClick = {
                    val p = at.trimEnd('/') + "/" + n.trim()
                    newFolder = null
                    st.run("Making ${n.trim()}…") { Ssh.mkdirs(p); at = p; reloadKey++ }
                }) { Text("Make it") }
            },
            dismissButton = { TextButton(onClick = { newFolder = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ActionChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.glass(RoundedCornerShape(12.dp)).press(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Palette.Text, modifier = Modifier.size(16.dp))
        Text(" $label", color = Palette.Text, fontSize = 12.sp)
    }
}

@Composable
private fun DockButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, colour: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(14.dp)).press(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = colour, modifier = Modifier.size(24.dp))
        Text(label, color = colour, fontSize = 11.sp)
    }
}

/** A file's icon from its name. */
private fun fileIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector = when (name.substringAfterLast('.', "").lowercase()) {
    "jpg", "jpeg", "png", "gif", "webp", "heic", "bmp" -> Icons.Rounded.Image
    "mkv", "mp4", "avi", "mov", "m4v", "ts", "webm" -> Icons.Rounded.Movie
    "mp3", "flac", "m4a", "wav", "ogg", "opus" -> Icons.Rounded.MusicNote
    "zip", "gz", "tar", "7z", "rar", "tgz" -> Icons.Rounded.Inventory2
    "yml", "yaml", "json", "xml", "cfg", "conf", "ini", "env", "toml" -> Icons.Rounded.Settings
    "sh", "py", "js", "php" -> Icons.Rounded.Code
    else -> Icons.Rounded.Description
}

/** An icon and colour for a share, guessed from its name. */
private fun shareLook(name: String): Pair<androidx.compose.ui.graphics.vector.ImageVector, androidx.compose.ui.graphics.Color> {
    val n = name.lowercase()
    return when {
        "appdata" in n -> Icons.Rounded.Apps to androidx.compose.ui.graphics.Color(0xFFFF3EA5)
        "backup" in n -> Icons.Rounded.History to androidx.compose.ui.graphics.Color(0xFF8E73FF)
        listOf("media", "movie", "film", "tv", "show", "video").any { it in n } -> Icons.Rounded.Movie to androidx.compose.ui.graphics.Color(0xFFF5C451)
        listOf("photo", "immich", "picture", "camera").any { it in n } -> Icons.Rounded.Photo to androidx.compose.ui.graphics.Color(0xFFFF8A4C)
        listOf("emul", "game", "rom").any { it in n } -> Icons.Rounded.SportsEsports to androidx.compose.ui.graphics.Color(0xFF3BB273)
        listOf("cloud", "nextcloud", "sync").any { it in n } -> Icons.Rounded.Cloud to androidx.compose.ui.graphics.Color(0xFF35C5F4)
        listOf("music", "audio", "podcast").any { it in n } -> Icons.Rounded.MusicNote to androidx.compose.ui.graphics.Color(0xFFE8508F)
        listOf("download", "torrent").any { it in n } -> Icons.Rounded.Download to androidx.compose.ui.graphics.Color(0xFF35C5F4)
        listOf("iso", "domains", "vm").any { it in n } -> Icons.Rounded.Computer to androidx.compose.ui.graphics.Color(0xFF8E73FF)
        listOf("book", "doc", "paper").any { it in n } -> Icons.Rounded.MenuBook to androidx.compose.ui.graphics.Color(0xFFF5C451)
        "system" in n -> Icons.Rounded.Settings to androidx.compose.ui.graphics.Color(0xFF9AA3B5)
        else -> Icons.Rounded.Folder to androidx.compose.ui.graphics.Color(0xFF35C5F4)
    }
}

private val also = listOf(
    Triple("Appdata", "/mnt/user/appdata", Icons.Rounded.Apps),
    Triple("Disks", "/mnt", Icons.Rounded.Storage),
    Triple("Flash", "/boot", Icons.Rounded.SdCard),
    Triple("Config", "/boot/config", Icons.Rounded.Settings),
    Triple("Stacks", com.wellsey.rudder.data.Compose.ROOT, Icons.Rounded.Layers),
    Triple("Logs", "/var/log", Icons.Rounded.Article),
)

/** The top of Files: a search box for the whole server, your shares as tiles, then other places. */
@Composable
private fun SharesHome(st: ManageState, folders: List<RemoteFile>) {
    var info by remember { mutableStateOf<Map<String, ShareInfo>>(emptyMap()) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Pair<Boolean, String>>?>(null) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        unraidClient()?.let { u -> runCatching { info = loadShares(u).associateBy { it.name } } }
    }
    fun search() {
        val q = query.trim()
        if (q.length < 2) return
        searching = true; results = null
        st.run("Searching for \"$q\"…") {
            try {
                val pat = "*" + q.replace("*", "") + "*"
                val r = Ssh.exec("timeout 50 find /mnt/user -maxdepth 8 -iname ${shq(pat)} -printf '%y\\t%p\\n' 2>/dev/null | head -150", timeoutMs = 70_000)
                results = r.out.lines().filter { it.contains('\t') }.map { (it.substringBefore('\t') == "d") to it.substringAfter('\t') }
            } finally { searching = false }
        }
    }
    Column {
        Row(
            Modifier.padding(top = 2.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color(0x33000000)).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = Palette.Faint, modifier = Modifier.size(18.dp))
            androidx.compose.foundation.text.BasicTextField(
                query, { query = it; if (it.isBlank()) results = null }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = Palette.Text, fontSize = 14.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Palette.Accent),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { search() }),
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 13.dp),
                decorationBox = { inner -> if (query.isEmpty()) Text("Search the server…", color = Palette.Faint, fontSize = 14.sp); inner() }
            )
            if (query.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = Palette.Dim, modifier = Modifier.size(20.dp).clip(RoundedCornerShape(10.dp)).press { query = ""; results = null })
        }
        val rs = results
        if (rs != null) {
            SectionHeader(if (rs.isEmpty()) "Nothing found" else "Found ${rs.size}${if (rs.size >= 150) "+" else ""}")
            rs.forEach { (dir, p) ->
                Row(
                    Modifier.padding(bottom = 6.dp).fillMaxWidth().glass(RoundedCornerShape(14.dp)).press { st.filesPath = if (dir) p else p.substringBeforeLast('/') }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (dir) Icons.Rounded.Folder else fileIcon(p), null, tint = if (dir) Palette.Accent else Palette.Dim, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(p.substringAfterLast('/'), color = Palette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(p.removePrefix("/mnt/user/").substringBeforeLast('/', "").replace("/", " › ").ifBlank { "Shares" }, color = Palette.Faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else if (!searching) {
        SectionHeader("Your shares")
        folders.filter { it.dir && !it.name.startsWith(".") }.chunked(2).forEach { pair ->
            Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { f ->
                    val (icon, colour) = shareLook(f.name)
                    val i = info[f.name]
                    val total = i?.let { it.usedKb + it.freeKb } ?: 0
                    Column(Modifier.weight(1f).glass(RoundedCornerShape(18.dp)).press { st.filesPath = f.path }.padding(12.dp)) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(colour.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                            Icon(icon, null, tint = colour, modifier = Modifier.size(20.dp))
                        }
                        Text(f.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        Text(
                            i?.takeIf { it.usedKb > 0 }?.let { Fmt.bytes(it.usedKb * 1024) } ?: (if (f.modified > 0) Fmt.ago(Instant.ofEpochMilli(f.modified)).toString() else ""),
                            color = Palette.Dim, fontSize = 11.sp, maxLines = 1
                        )
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(androidx.compose.ui.graphics.Color(0x22FFFFFF))) {
                            if (total > 0) Box(Modifier.fillMaxWidth((i!!.usedKb.toFloat() / total).coerceIn(0.02f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(colour))
                        }
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        SectionHeader("Also")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            also.forEach { (label, p, icon) -> ActionChip(icon, label) { st.filesPath = p } }
        }
        Text("Tip: press and hold a file or folder to select several, then move, copy or delete them together.", color = Palette.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
