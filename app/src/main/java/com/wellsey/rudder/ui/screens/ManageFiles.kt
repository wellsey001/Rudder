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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                places.forEach { (label, p) -> Pill(label, path == p) { st.filesPath = p } }
            }
            // Where we are, each part tappable.
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                val parts = path.trim('/').split('/').filter { it.isNotEmpty() }
                Text("/", color = Palette.Accent, fontSize = 14.sp, modifier = Modifier.press { st.filesPath = "/" }.padding(4.dp))
                parts.forEachIndexed { i, p ->
                    val to = "/" + parts.take(i + 1).joinToString("/")
                    Text(p, color = if (i == parts.lastIndex) Palette.Text else Palette.Accent, fontSize = 14.sp, fontWeight = if (i == parts.lastIndex) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.press { st.filesPath = to }.padding(4.dp))
                    if (i < parts.lastIndex) Text("/", color = Palette.Faint, fontSize = 14.sp)
                }
            }
            val visible = files.orEmpty().filter { showHidden || !it.name.startsWith(".") }
            if (selected.isNotEmpty()) Row(
                Modifier.padding(vertical = 4.dp).fillMaxWidth().glass(RoundedCornerShape(16.dp)).padding(start = 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val chosen = visible.filter { it.path in selected }
                IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Clear selection", tint = Palette.Text) }
                Text("${selected.size} selected", color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = { selected = if (selected.size == visible.size) emptySet() else visible.map { it.path }.toSet() }) {
                    Text(if (selected.size == visible.size) "None" else "All", color = Palette.Dim, fontSize = 13.sp)
                }
                IconButton(onClick = { pickDestination(chosen, copy = false) }) { Icon(Icons.Rounded.DriveFileMove, "Move", tint = Palette.Accent) }
                IconButton(onClick = { pickDestination(chosen, copy = true) }) { Icon(Icons.Rounded.ContentCopy, "Copy", tint = Palette.Text) }
                IconButton(onClick = {
                    st.ask("Delete ${chosen.size} item${if (chosen.size == 1) "" else "s"}?", "These are deleted from the server, folders with everything in them. It can't be undone.") {
                        st.run("Deleting…") { chosen.forEach { Ssh.delete(it.path) }; Buzz.ok(); selected = emptySet(); load() }
                    }
                }) { Icon(Icons.Rounded.Delete, "Delete", tint = Palette.Red) }
            } else Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { st.filesPath = path.substringBeforeLast('/').ifBlank { "/" } }, enabled = path != "/") { Icon(Icons.Rounded.ArrowUpward, "Up a folder", tint = Palette.Text) }
                IconButton(onClick = { load() }) { Icon(Icons.Rounded.Refresh, "Refresh", tint = Palette.Text) }
                IconButton(onClick = { upload.launch(arrayOf("*/*")) }) { Icon(Icons.Rounded.Upload, "Upload", tint = Palette.Accent) }
                IconButton(onClick = { ask("New folder", "") { n -> st.run("Making $n…") { Ssh.mkdirs(path.trimEnd('/') + "/" + n); load() } } }) {
                    Icon(Icons.Rounded.CreateNewFolder, "New folder", tint = Palette.Text)
                }
                IconButton(onClick = {
                    ask("New file", "") { n ->
                        val p = path.trimEnd('/') + "/" + n
                        st.run("Making $n…") {
                            Ssh.writeText(p, "")
                            load()
                            st.editing = EditTarget(n, p, "", n.endsWith(".yml") || n.endsWith(".yaml"), onSave = { Ssh.writeText(p, it) })
                        }
                    }
                }) { Icon(Icons.Rounded.NoteAdd, "New file", tint = Palette.Text) }
                Box(Modifier.weight(1f))
                Pill(if (showHidden) "Hidden shown" else "Hidden", showHidden) { showHidden = !showHidden }
            }
            error?.let { Hint(it) }
            if (files?.isEmpty() == true && error == null) Hint("This folder is empty.")
            if (selected.isEmpty() && files.orEmpty().size > 1) Text("Tip: press and hold to select several, then move, copy or delete them together.", color = Palette.Faint, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
        val list = files.orEmpty().filter { showHidden || !it.name.startsWith(".") }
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
        else Icon(if (f.dir) Icons.Rounded.Folder else Icons.Rounded.Description, null, tint = if (f.dir) Palette.Accent else Palette.Dim, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(f.name + if (f.link) " ↪" else "", color = Palette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (f.dir) null else Fmt.bytes(f.size), if (f.modified > 0) Fmt.ago(Instant.ofEpochMilli(f.modified)) else null, f.perms).joinToString(" · "),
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
