package com.wellsey.rudder.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Compose
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Ssh
import com.wellsey.rudder.data.SshConfig
import com.wellsey.rudder.data.SshStore
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.CodeEditor
import com.wellsey.rudder.ui.components.CodeKeys
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.OutputBox
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A text file open in the editor. [onSave] writes it back; null means read-only. */
class EditTarget(
    val title: String,
    val subtitle: String,
    val text: String,
    val yaml: Boolean,
    val warning: String? = null,
    val onSave: (suspend (String) -> Unit)?,
)

/** What the manager's pages share: where Files is, a busy line, the output popup and the editor. */
class ManageState(val scope: CoroutineScope, private val ctxToast: (String) -> Unit) {
    var tab by mutableStateOf("Files")
    var filesPath by mutableStateOf("/mnt/user")
    var busy by mutableStateOf<String?>(null)
    var output by mutableStateOf<Pair<String, String>?>(null)
    var editing by mutableStateOf<EditTarget?>(null)
    var confirm by mutableStateOf<Triple<String, String, () -> Unit>?>(null)
    /** A full page shown over the manager (the compose editor). */
    var overlay by mutableStateOf<(@Composable () -> Unit)?>(null)
    /** Bumped to make the current page reload. */
    var reload by mutableStateOf(0)
    var sshVersion by mutableStateOf(0)
    /** Shows the SSH login page. */
    var setup by mutableStateOf(false)

    fun toast(s: String) = ctxToast(s)

    fun openFolder(path: String) { filesPath = path; tab = "Files" }

    /** Runs [block] with a busy line; errors become a message. */
    fun run(label: String, block: suspend () -> Unit) {
        busy = label
        scope.launch {
            try { block() } catch (e: Throwable) { Buzz.error(); toast(Http.friendly(e)) } finally { if (busy == label) busy = null }
        }
    }

    fun ask(title: String, body: String, yes: () -> Unit) { confirm = Triple(title, body, yes) }
}

/** Files, compose stacks, shares and server tools for Unraid, over its API and SSH. */
@Composable
fun ManageScreen(vm: RudderViewModel, nav: Nav, start: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { ManageState(scope) { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }.also { it.tab = start } }
    val clip = LocalClipboardManager.current
    val ssh = remember(st.sshVersion) { SshStore.load(ctx) }

    BackHandler {
        when {
            st.editing != null -> st.editing = null
            st.setup -> st.setup = false
            st.tab == "Files" && st.filesPath.count { it == '/' } > 1 && st.filesPath != "/mnt/user" -> st.filesPath = st.filesPath.substringBeforeLast('/').ifBlank { "/" }
            else -> nav.back()
        }
    }

    GlassBackground(Modifier.blockTouches()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                    Text(
                        when (st.tab) { "Files" -> "Files"; "Compose" -> "Compose stacks"; "Updates" -> "Updates"; "Shares" -> "Shares"; else -> "Tools" },
                        color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold
                    )
                }
                // One slim tab bar.
                Row(
                    Modifier.padding(top = 6.dp, bottom = 10.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                        .background(androidx.compose.ui.graphics.Color(0x33000000)).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    listOf("Files", "Compose", "Updates", "Shares", "Tools").forEach { t ->
                        val on = st.tab == t
                        Text(
                            t, color = if (on) Palette.OnAccent else Palette.Dim, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
                            modifier = Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(11.dp))
                                .background(if (on) Palette.Accent else androidx.compose.ui.graphics.Color.Transparent)
                                .press { st.tab = t }.padding(vertical = 8.dp)
                        )
                    }
                }
                st.busy?.let { b ->
                    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Palette.Accent)
                        Text("  $b", color = Palette.Dim, fontSize = 13.sp)
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                val needsSsh = st.tab == "Files" || st.tab == "Compose" || st.tab == "Updates"
                if (needsSsh && ssh?.ready != true) {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Hint(
                            if (st.tab == "Files") "Files works over SSH. Set up the login once and you can browse, upload, download and edit anything on the server."
                            else if (st.tab == "Updates") "Checking for and installing container and plugin updates works over SSH, using Unraid's own updater. Set up the login first."
                            else "Compose stacks are saved by SSH into Compose Manager's folder, then started with docker compose. Set up the login first."
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Set up SSH", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.glass(fill = Palette.Accent).press { st.setup = true }.padding(horizontal = 18.dp, vertical = 12.dp)
                        )
                    }
                } else when (st.tab) {
                    "Files" -> ManageFiles(st)
                    "Compose" -> ManageCompose(st)
                    "Updates" -> ManageUpdates(st)
                    "Shares" -> ManageShares(vm, st)
                    else -> ManageTools(vm, st)
                }
            }
        }

        st.overlay?.invoke()
        st.editing?.let { e -> EditorPage(e, st) { st.editing = null } }
        if (st.setup) SshSetup(ssh, onDone = { st.setup = false; st.sshVersion++; st.reload++ })
    }

    st.output?.let { (title, text) ->
        AlertDialog(
            onDismissRequest = { st.output = null },
            title = { Text(title) },
            text = { OutputBox(text, Modifier.heightIn(max = 420.dp)) },
            confirmButton = { TextButton(onClick = { st.output = null }) { Text("Close") } },
            dismissButton = {
                TextButton(onClick = { clip.setText(AnnotatedString(text)); Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show() }) {
                    Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp)); Text(" Copy")
                }
            }
        )
    }
    st.confirm?.let { (title, body, yes) ->
        AlertDialog(
            onDismissRequest = { st.confirm = null },
            title = { Text(title) },
            text = { Text(body, color = Palette.Dim) },
            confirmButton = { TextButton(onClick = { st.confirm = null; yes() }) { Text("Yes", color = Palette.Red) } },
            dismissButton = { TextButton(onClick = { st.confirm = null }) { Text("Cancel") } }
        )
    }
}

/** A full-page text editor for any file on the server. */
@Composable
private fun EditorPage(e: EditTarget, st: ManageState, close: () -> Unit) {
    var value by remember(e) { mutableStateOf(TextFieldValue(e.text)) }
    val issues = remember(value.text, e.yaml) { if (e.yaml) Compose.check(value.text) else emptyList() }
    val changed = value.text != e.text
    GlassBackground(Modifier.blockTouches()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = close) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Column(Modifier.weight(1f)) {
                    Text(e.title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
                    Text(e.subtitle, color = Palette.Faint, fontSize = 12.sp, maxLines = 1)
                }
                if (e.onSave != null) TextButton(enabled = changed && st.busy == null, onClick = {
                    st.run("Saving…") { e.onSave?.invoke(value.text); Buzz.ok(); st.toast("Saved"); close() }
                }) { Icon(Icons.Rounded.Check, null, tint = if (changed) Palette.Accent else Palette.Faint); Text(" Save", color = if (changed) Palette.Accent else Palette.Faint) }
            }
            e.warning?.let { Text(it, color = Palette.Amber, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp)) }
            CodeEditor(value, { value = it }, Modifier.weight(1f), yaml = e.yaml, marks = issues.filter { it.line > 0 }.groupBy { it.line }.mapValues { (_, l) -> l.any { it.error } })
            if (e.yaml) YamlIssues(issues, Modifier.heightIn(max = 120.dp))
            if (e.onSave != null) CodeKeys(value, { value = it }, Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
fun YamlIssues(issues: List<com.wellsey.rudder.data.YamlIssue>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
        if (issues.isEmpty()) Text("✓ Looks good", color = Palette.Green, fontSize = 13.sp)
        issues.forEach { i ->
            Text(
                (if (i.error) "✕ " else "! ") + (if (i.line > 0) "Line ${i.line}: " else "") + i.message,
                color = if (i.error) Palette.Red else Palette.Amber, fontSize = 12.sp
            )
        }
    }
}

/** Where to log in over SSH: host, port, user, then a password or a private key. */
@Composable
private fun SshSetup(old: SshConfig?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var host by remember { mutableStateOf(old?.host ?: SshStore.guessHost()) }
    var port by remember { mutableStateOf((old?.port ?: 22).toString()) }
    var user by remember { mutableStateOf(old?.user ?: "root") }
    var password by remember { mutableStateOf(old?.password ?: "") }
    var key by remember { mutableStateOf(old?.key ?: "") }
    var passphrase by remember { mutableStateOf(old?.passphrase ?: "") }
    var useKey by remember { mutableStateOf(old?.key?.isNotBlank() == true) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val pickKey = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) key = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("")
    }
    fun cfg() = SshConfig(host.trim(), port.toIntOrNull() ?: 22, user.trim(), if (useKey) "" else password, if (useKey) key else "", if (useKey) passphrase else "")

    GlassBackground(Modifier.blockTouches()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            IconButton(onClick = onDone) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
            Text("SSH login", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                "Used for Files and Compose. Turn SSH on in Unraid under Settings > Management Access. The login is kept encrypted on this phone, and the server's fingerprint is remembered the first time, so a different machine can't pretend to be it.",
                color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)
            )
            OutlinedTextField(host, { host = it }, label = { Text("Server address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(user, { user = it }, label = { Text("User") }, singleLine = true, modifier = Modifier.weight(2f))
                OutlinedTextField(port, { port = it.filter(Char::isDigit) }, label = { Text("Port") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            }
            Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Password", !useKey) { useKey = false }
                Pill("Private key", useKey) { useKey = true }
            }
            if (!useKey) OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            else {
                OutlinedTextField(key, { key = it }, label = { Text("Private key (paste it, or pick the file)") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { pickKey.launch(arrayOf("*/*")) }) { Text("Pick key file", color = Palette.Accent) }
                OutlinedTextField(passphrase, { passphrase = it }, label = { Text("Key passphrase (if it has one)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (testing) "Connecting…" else "Test and save", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.glass(fill = Palette.Accent).press(enabled = !testing && cfg().ready) {
                        testing = true; result = null
                        val prev = SshStore.load(ctx)
                        SshStore.save(ctx, cfg())
                        scope.launch {
                            runCatching { Ssh.test() }
                                .onSuccess { (name, fp) -> Buzz.ok(); result = "Connected to $name.\nFingerprint: ${fp ?: "?"}"; testing = false }
                                .onFailure { e -> Buzz.error(); result = Http.friendly(e); SshStore.save(ctx, prev); testing = false }
                        }
                    }.padding(horizontal = 18.dp, vertical = 12.dp)
                )
                if (old != null) TextButton(onClick = { SshStore.save(ctx, null); onDone() }) { Text("Remove login", color = Palette.Red) }
            }
            if (old != null) TextButton(onClick = { SshStore.trust(ctx, null); result = "Fingerprint forgotten. The next connection will trust the server again." }) {
                Text("Forget the saved fingerprint", color = Palette.Dim, fontSize = 13.sp)
            }
            result?.let { Text(it, color = if (it.startsWith("Connected")) Palette.Green else Palette.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
            if (result?.startsWith("Connected") == true) TextButton(onClick = onDone) { Text("Done", color = Palette.Accent) }
        }
    }
}
