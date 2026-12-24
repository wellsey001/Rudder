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
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
        }
        val list = files.orEmpty().filter { showHidden || !it.name.startsWith(".") }
        items(list, key = { it.path }) { f -> FileRow(f, onOpen = { open(f) }, onAction = { a ->
            when (a) {
                "Open" -> open(f)
                "Download" -> { saving = f; download.launch(f.name) }
                "Rename" -> ask("Rename", f.name) { n -> st.run("Renaming…") { Ssh.rename(f.path, f.path.substringBeforeLast('/') + "/" + n); load() } }
                "Move" -> ask("Move to (full path)", f.path) { to -> st.run("Moving…") { Ssh.rename(f.path, to); load() } }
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
private fun FileRow(f: RemoteFile, onOpen: () -> Unit, onAction: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(bottom = 6.dp).fillMaxWidth().glass(RoundedCornerShape(16.dp)).press(onClick = onOpen).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (f.dir) Icons.Rounded.Folder else Icons.Rounded.Description, null, tint = if (f.dir) Palette.Accent else Palette.Dim, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(f.name + if (f.link) " ↪" else "", color = Palette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(if (f.dir) null else Fmt.bytes(f.size), if (f.modified > 0) Fmt.ago(Instant.ofEpochMilli(f.modified)) else null, f.perms).joinToString(" · "),
                color = Palette.Faint, fontSize = 11.sp, maxLines = 1
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Palette.Dim) }
            DropdownMenu(menu, { menu = false }) {
                listOfNotNull(
                    "Open", if (f.dir) null else "Download", "Rename", "Move", "Copy path", if (f.dir) "Size" else null, "Delete",
                ).forEach { a ->
                    DropdownMenuItem(text = { Text(a, color = if (a == "Delete") Palette.Red else Palette.Text) }, onClick = { menu = false; onAction(a) })
                }
            }
        }
    }
}
