package com.wellsey.rudder.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FileOpen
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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Compose
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Stack
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.CodeEditor
import com.wellsey.rudder.ui.components.CodeKeys
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press

/** A stack being written: new (folder null) or an existing one. */
private class Draft(val stack: Stack?, val name: String, val yaml: String, val env: String)

/** Compose Manager's stacks: write or paste a compose file, check it, save it and start it. */
@Composable
fun ManageCompose(st: ManageState) {
    var stacks by remember { mutableStateOf<List<Stack>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var plugin by remember { mutableStateOf<Boolean?>(null) }
    var draft by remember { mutableStateOf<Draft?>(null) }
    val ctx = LocalContext.current

    fun load() {
        st.run("Loading stacks…") {
            try {
                if (plugin == null) plugin = Compose.installed()
                stacks = Compose.stacks(); error = null
                ManageStats.stacks = stacks.orEmpty().size; ManageStats.stacksUp = stacks.orEmpty().count { it.running }; ManageStats.save(ctx)
            } catch (e: Throwable) { error = Http.friendly(e); stacks = emptyList() }
        }
    }
    LaunchedEffect(st.reload, st.sshVersion) { load() }

    val importYml = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        if (text == null) { st.toast("Couldn't read that file"); return@rememberLauncherForActivityResult }
        val name = (uri.lastPathSegment ?: "stack").substringAfterLast('/').substringBeforeLast('.').let { if (it.startsWith("docker-compose") || it == "compose") "" else it }
        draft = Draft(null, name, text, "")
    }

    fun act(s: Stack, label: String, block: suspend () -> com.wellsey.rudder.data.ExecResult) = st.run("$label ${s.name}…") {
        val r = block()
        if (r.ok) Buzz.ok() else Buzz.error()
        st.output = "${s.name}: $label" to r.text
        stacks = Compose.stacks()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
        item {
            Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.glass(fill = Palette.Accent).press { draft = Draft(null, "", Compose.templates.first().second, "") }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, null, tint = Palette.OnAccent, modifier = Modifier.size(18.dp))
                    Text(" New stack", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    Modifier.glass().press { importYml.launch(arrayOf("*/*")) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.FileOpen, null, tint = Palette.Text, modifier = Modifier.size(18.dp))
                    Text(" Upload .yml", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                }
            }
            if (plugin == false) Hint("Compose Manager doesn't seem to be installed. Install it from Apps in Unraid so your stacks show on the Docker page. Rudder can still save and start stacks without it.")
            error?.let { Hint(it) }
            if (stacks?.isEmpty() == true && error == null) Hint("No stacks yet. Make one with New stack, or upload a docker-compose .yml from your phone.")
        }
        items(stacks.orEmpty(), key = { it.folder }) { s ->
            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (s.running) Palette.Green else if (s.status.isNotBlank()) Palette.Amber else Palette.Faint))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(s.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(s.status.ifBlank { "not running" }, s.folder).joinToString(" · ") + if (s.description.isNotBlank()) "\n" + s.description else "",
                            color = Palette.Dim, fontSize = 12.sp, maxLines = 3
                        )
                    }
                }
                Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s.hasFile) Pill("Edit", false) {
                        st.run("Opening ${s.name}…") { draft = Draft(s, s.name, Compose.read(s), Compose.readEnv(s)) }
                    }
                    if (s.running) {
                        Pill("Restart", false) { act(s, "Restart") { Compose.restart(s) } }
                        Pill("Stop", false) { act(s, "Stop") { Compose.down(s) } }
                    } else if (s.hasFile) Pill("Start", false) { act(s, "Start") { Compose.up(s) } }
                    if (s.hasFile) Pill("Update", false) { act(s, "Update") { Compose.update(s) } }
                    Pill("Logs", false) { act(s, "Logs") { Compose.logs(s) } }
                    Pill("Files", false) { st.openFolder(s.dir) }
                    Pill("Delete", false) {
                        st.ask("Delete ${s.name}?", "Stops the stack and removes its folder (compose file and .env) from Compose Manager. Data in its volumes stays.") {
                            act(s, "Delete") { Compose.remove(s) }
                        }
                    }
                }
            }
        }
    }

    val existing = stacks.orEmpty().map { it.folder }.toSet()
    LaunchedEffect(draft) {
        val d = draft
        if (d == null) st.overlay = null
        else {
            val ui: @Composable () -> Unit = { StackEditor(st, d, existing, onClose = { draft = null }, onSaved = { draft = null; load() }) }
            st.overlay = ui
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { st.overlay = null } }
}

/** The compose editor: name, templates, the file with live checks, an optional .env, then check, save or save and start. */
@Composable
private fun StackEditor(st: ManageState, d: Draft, existing: Set<String>, onClose: () -> Unit, onSaved: () -> Unit) {
    var name by remember { mutableStateOf(d.name) }
    var value by remember { mutableStateOf(TextFieldValue(d.yaml)) }
    var env by remember { mutableStateOf(TextFieldValue(d.env)) }
    var page by remember { mutableStateOf("compose") }
    val issues = remember(value.text) { Compose.check(value.text) }
    val errors = issues.count { it.error }
    val folder = d.stack?.folder ?: Compose.folderFor(name)
    val taken = d.stack == null && folder in existing
    BackHandler { onClose() }

    fun save(start: Boolean) = st.run(if (start) "Saving and starting…" else "Saving…") {
        val s = Compose.save(folder, name.ifBlank { folder }, value.text, env.text)
        if (start) {
            val r = Compose.up(s)
            st.output = "${s.name}: Start" to r.text
            if (r.ok) Buzz.ok() else Buzz.error()
        } else { Buzz.ok(); st.toast("Saved ${s.name}") }
        onSaved()
    }

    GlassBackground(Modifier.blockTouches()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Text(if (d.stack == null) "New stack" else d.stack.name, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.weight(1f), maxLines = 1)
            }
            if (d.stack == null) {
                OutlinedTextField(name, { name = it }, label = { Text("Stack name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    if (taken) "A stack called \"$folder\" already exists. Pick another name, or edit that one." else "Saved as ${Compose.ROOT.substringAfterLast("plugins/")}/$folder",
                    color = if (taken) Palette.Red else Palette.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp)
                )
                Row(Modifier.padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Start from:", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically))
                    Compose.templates.forEach { (label, text) -> Pill(label, value.text == text) { value = TextFieldValue(text) } }
                }
            }
            Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("docker-compose.yml", page == "compose") { page = "compose" }
                Pill(".env" + if (env.text.isNotBlank()) " · ${env.text.lines().count { it.contains('=') }}" else "", page == "env") { page = "env" }
            }
            if (page == "compose") {
                CodeEditor(value, { value = it }, Modifier.weight(1f), yaml = true, marks = issues.filter { it.line > 0 }.groupBy { it.line }.mapValues { (_, l) -> l.any { it.error } })
                YamlIssues(issues, Modifier.heightIn(max = 110.dp))
                CodeKeys(value, { value = it }, Modifier.padding(vertical = 6.dp))
            } else {
                Text("Values here fill in \${NAME} in the compose file, so passwords can stay out of it.", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                CodeEditor(env, { env = it }, Modifier.weight(1f), yaml = false)
                Spacer(Modifier.height(6.dp))
            }
            Row(Modifier.padding(bottom = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Check on server", color = Palette.Text, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp)).press(enabled = st.busy == null) {
                        st.run("Asking docker compose…") {
                            val r = Compose.checkOnServer(value.text, env.text)
                            if (r.ok) Buzz.ok() else Buzz.error()
                            st.output = "Check" to if (r.ok) "docker compose says the file is valid." else r.text
                        }
                    }.padding(horizontal = 14.dp, vertical = 10.dp)
                )
                Text(
                    "Save", color = Palette.Text, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp)).press(enabled = st.busy == null && errors == 0 && !taken) { save(false) }.padding(horizontal = 14.dp, vertical = 10.dp)
                )
                Text(
                    if (errors > 0) "Fix $errors problem${if (errors == 1) "" else "s"} first" else "Save and start", color = if (errors > 0) Palette.Faint else Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), fill = if (errors > 0) Palette.Wash else Palette.Accent).press(enabled = st.busy == null && errors == 0 && !taken) { save(true) }.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}
