package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.Ssh
import com.wellsey.rudder.data.UnraidClient
import com.wellsey.rudder.data.shq
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Progress
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.util.Fmt
import org.json.JSONObject

internal fun unraidClient(): UnraidClient? = ServiceStore.services.value.firstOrNull { it.type == ServiceType.UNRAID }?.let { UnraidClient(it) }

data class ShareInfo(val name: String, val comment: String, val freeKb: Long, val usedKb: Long, val cache: String, val include: String)

internal suspend fun loadShares(u: UnraidClient): List<ShareInfo> {
    val d = runCatching { u.gql("query { shares { name comment free used cache include } }") }
        .getOrElse { u.gql("query { shares { name free used } }") }
    val a = d.optJSONArray("shares") ?: return emptyList()
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        ShareInfo(
            o.optString("name"), o.optString("comment").takeIf { it != "null" }.orEmpty(), o.optLong("free"), o.optLong("used"),
            o.opt("cache")?.toString()?.takeIf { it != "null" }.orEmpty(), o.opt("include")?.toString()?.takeIf { it != "null" && it != "[]" }.orEmpty(),
        )
    }.sortedBy { it.name.lowercase() }
}

/** The user shares: space used and free, where they live, and their settings file. */
@Composable
fun ManageShares(vm: RudderViewModel, st: ManageState) {
    val ctx = LocalContext.current
    var shares by remember { mutableStateOf<List<ShareInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    val u = remember { unraidClient() }
    val sshOk = remember(st.sshVersion) { Ssh.configured(ctx) }
    LaunchedEffect(st.reload) {
        if (u == null) return@LaunchedEffect
        st.run("Loading shares…") {
            try { shares = loadShares(u); error = null } catch (e: Throwable) { error = com.wellsey.rudder.data.Http.friendly(e); shares = emptyList() }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
        item {
            if (u == null) Hint("Add Unraid in Settings (with an API key) to see your shares.")
            error?.let { Hint(it) }
            if (sshOk) Text(
                "+ New share", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 10.dp).glass(fill = Palette.Accent).press { newName = ""; naming = true }.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        items(shares.orEmpty(), key = { it.name }) { s ->
            val total = s.freeKb + s.usedKb
            Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                s.comment.ifBlank { null },
                                if (s.usedKb > 0) "${Fmt.bytes(s.usedKb * 1024)} used" else null,
                                if (s.freeKb > 0) "${Fmt.bytes(s.freeKb * 1024)} free" else null,
                                s.cache.ifBlank { null }?.let { "cache: $it" },
                                s.include.ifBlank { null }?.let { "disks: ${it.trim('[', ']').replace("\"", "")}" },
                            ).joinToString(" · "),
                            color = Palette.Dim, fontSize = 12.sp, maxLines = 3
                        )
                    }
                }
                if (total > 0 && s.usedKb > 0) Progress(s.usedKb.toFloat() / total, Modifier.padding(top = 8.dp))
                if (sshOk) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Browse", false) { st.openFolder("/mnt/user/${s.name}") }
                    Pill("Settings file", false) {
                        val p = "/boot/config/shares/${s.name}.cfg"
                        st.run("Opening…") {
                            st.editing = EditTarget(
                                "${s.name} settings", p, Ssh.readText(p), false,
                                warning = "Unraid reads this when the array starts. Changing it here is for experts; the Shares page in Unraid's web UI is safer.",
                                onSave = { Ssh.writeText(p, it) },
                            )
                        }
                    }
                    Pill("Size on disks", false) {
                        st.run("Measuring ${s.name}…") { st.output = s.name to Ssh.exec("du -sh /mnt/*/${shq(s.name)} 2>/dev/null | grep -v '^0'", timeoutMs = 300_000).text }
                    }
                }
            }
        }
        if (!sshOk) item { Hint("Set up SSH (Tools > SSH login) to browse shares, make new ones and open their settings.") }
    }
    if (naming) AlertDialog(
        onDismissRequest = { naming = false },
        title = { Text("New share") },
        text = {
            Column {
                OutlinedTextField(newName, { newName = it.filter { c -> c.isLetterOrDigit() || c in "-_ ." } }, singleLine = true, label = { Text("Name") })
                Text("Makes /mnt/user/$newName. Unraid gives it default settings, which you can change in its web UI.", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = newName.isNotBlank(), onClick = {
                naming = false
                st.run("Making ${newName}…") { Ssh.mkdirs("/mnt/user/${newName.trim()}"); Buzz.ok(); st.reload++ }
            }) { Text("Make it") }
        },
        dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } }
    )
}

private data class Note(val id: String, val title: String, val subject: String, val body: String, val importance: String, val time: String)
private data class Vm(val id: String, val name: String, val state: String)

/** Array, parity, VMs, notifications, plugins, logs, commands, config files and power. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageTools(vm: RudderViewModel, st: ManageState) {
    val ctx = LocalContext.current
    val u = remember { unraidClient() }
    val overview by vm.unraid.collectAsState()
    val sshOk = remember(st.sshVersion) { Ssh.configured(ctx) }
    var notes by remember { mutableStateOf<List<Note>?>(null) }
    var vms by remember { mutableStateOf<List<Vm>?>(null) }
    var plugins by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var command by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(listOf<String>()) }

    fun gql(label: String, q: String, vars: JSONObject? = null, after: suspend () -> Unit = {}) = st.run(label) {
        val c = u ?: error("Add Unraid in Settings first")
        c.gql(q, vars); Buzz.ok(); after(); vm.refreshServer()
    }
    suspend fun loadNotes() {
        val c = u ?: return
        val a = c.gql("query { notifications { list(filter: { type: UNREAD, offset: 0, limit: 50 }) { id title subject description importance timestamp } } }")
            .optJSONObject("notifications")?.optJSONArray("list")
        notes = (0 until (a?.length() ?: 0)).map { i ->
            val o = a!!.getJSONObject(i)
            Note(o.optString("id"), o.optString("title"), o.optString("subject"), o.optString("description"), o.optString("importance"), o.optString("timestamp"))
        }
        ManageStats.notes = notes.orEmpty().size; ManageStats.save(ctx)
    }
    suspend fun loadVms() {
        val c = u ?: return
        val a = runCatching { c.gql("query { vms { domains { id name state } } }").optJSONObject("vms")?.optJSONArray("domains") }.getOrNull()
        vms = (0 until (a?.length() ?: 0)).map { i -> a!!.getJSONObject(i).let { Vm(it.optString("id"), it.optString("name"), it.optString("state")) } }
    }
    suspend fun loadPlugins() {
        val r = Ssh.exec("for f in /boot/config/plugins/*.plg; do n=\$(basename \"\$f\" .plg); v=\$(grep -o 'version=\"[^\"]*\"' \"\$f\" | head -1 | cut -d'\"' -f2); echo \"\$n|\$v\"; done")
        plugins = r.out.lines().filter { it.contains('|') }.map { it.substringBefore('|') to it.substringAfter('|') }
    }
    LaunchedEffect(st.reload, st.sshVersion) {
        st.run("Loading…") {
            runCatching { vm.refreshServer() }
            runCatching { loadNotes() }
            runCatching { loadVms() }
            if (Ssh.configured(ctx)) runCatching { loadPlugins() }
        }
    }
    fun sh(label: String, cmd: String, timeout: Long = 120_000) = st.run("$label…") {
        val r = Ssh.exec(cmd, timeoutMs = timeout)
        st.output = label to r.text
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
        if (u == null) item { Hint("Add Unraid in Settings (with an API key) for the array, parity, VMs and notifications.") }
        // ---- Array and parity
        if (u != null) item {
            SectionHeader("Array")
            val o = overview
            val p = o?.parity
            Column(Modifier.fillMaxWidth().glass().padding(14.dp)) {
                Text(
                    when {
                        o == null -> "Checking…"
                        o.started -> "Started"
                        else -> o.arrayState.lowercase().replaceFirstChar { it.uppercase() }
                    } + (p?.let { if (it.running) " · parity check ${it.progress}%" else "" } ?: ""),
                    color = Palette.Text, fontWeight = FontWeight.SemiBold
                )
                p?.takeIf { !it.running && it.status.isNotBlank() }?.let { Text("Last check: ${it.status.lowercase()}, ${it.errors} error${if (it.errors == 1) "" else "s"}", color = Palette.Dim, fontSize = 12.sp) }
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (o?.started == true) Pill("Stop array", false) {
                        st.ask("Stop the array?", "Every Docker container and VM stops, and shares go offline until you start it again.") {
                            gql("Stopping the array…", "mutation { array { setState(input: { desiredState: STOP }) { state } } }")
                        }
                    } else Pill("Start array", false) { gql("Starting the array…", "mutation { array { setState(input: { desiredState: START }) { state } } }") }
                    if (p?.running == true) {
                        Pill("Pause check", false) { gql("Pausing…", "mutation { parityCheck { pause } }") }
                        Pill("Resume", false) { gql("Resuming…", "mutation { parityCheck { resume } }") }
                        Pill("Cancel check", false) { st.ask("Cancel the parity check?", "You can start a new one any time.") { gql("Cancelling…", "mutation { parityCheck { cancel } }") } }
                    } else if (o?.started == true) {
                        Pill("Parity check", false) {
                            st.ask("Start a parity check?", "Reads every disk, so it takes hours and slows the server. This one only reports errors; it doesn't fix them.") {
                                gql("Starting a parity check…", "mutation { parityCheck { start(correct: false) } }")
                            }
                        }
                        Pill("Check and correct", false) {
                            st.ask("Check and correct parity?", "Like a parity check, but it rewrites parity where it doesn't match. Only do this if you know parity is wrong, not a data disk.") {
                                gql("Starting a correcting check…", "mutation { parityCheck { start(correct: true) } }")
                            }
                        }
                    }
                }
            }
        }
        // ---- Notifications
        if (u != null) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Notifications" + (notes?.let { " · ${it.size}" } ?: ""), Modifier.weight(1f))
                if (!notes.isNullOrEmpty()) TextButton(onClick = {
                    gql("Clearing…", "mutation { archiveAll { unread { total } } }") { loadNotes() }
                }) { Text("Archive all", color = Palette.Accent, fontSize = 13.sp) }
            }
            if (notes?.isEmpty() == true) Text("Nothing unread.", color = Palette.Dim, fontSize = 13.sp)
        }
        items(notes.orEmpty(), key = { "n" + it.id }) { n ->
            Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().glass().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        n.subject.ifBlank { n.title }, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        color = when (n.importance) { "ALERT" -> Palette.Red; "WARNING" -> Palette.Amber; else -> Palette.Text }
                    )
                    if (n.body.isNotBlank()) Text(n.body, color = Palette.Dim, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(listOf(n.title, n.time.take(16).replace('T', ' ')).filter { it.isNotBlank() }.joinToString(" · "), color = Palette.Faint, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    gql("Archiving…", "mutation(\$id: PrefixedID!) { archiveNotification(id: \$id) { id } }", JSONObject().put("id", n.id)) { notes = notes?.filter { it.id != n.id } }
                }) { Text("Archive", color = Palette.Accent, fontSize = 13.sp) }
            }
        }
        // ---- VMs
        if (!vms.isNullOrEmpty()) item { SectionHeader("Virtual machines") }
        items(vms.orEmpty(), key = { "v" + it.id }) { v ->
            Column(Modifier.padding(bottom = 6.dp).fillMaxWidth().glass().padding(14.dp)) {
                Text(v.name, color = Palette.Text, fontWeight = FontWeight.SemiBold)
                Text(v.state.lowercase().replaceFirstChar { it.uppercase() }, color = if (v.state == "RUNNING") Palette.Green else Palette.Dim, fontSize = 12.sp)
                fun vmAct(label: String, m: String) = gql("$label ${v.name}…", "mutation(\$id: PrefixedID!) { vm { $m(id: \$id) } }", JSONObject().put("id", v.id)) { loadVms() }
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (v.state) {
                        "RUNNING" -> {
                            Pill("Shut down", false) { vmAct("Shutting down", "stop") }
                            Pill("Pause", false) { vmAct("Pausing", "pause") }
                            Pill("Reboot", false) { vmAct("Rebooting", "reboot") }
                            Pill("Force stop", false) { st.ask("Force stop ${v.name}?", "Like pulling the plug. Unsaved work in the VM is lost.") { vmAct("Force stopping", "forceStop") } }
                        }
                        "PAUSED", "PMSUSPENDED" -> Pill("Resume", false) { vmAct("Resuming", "resume") }
                        else -> Pill("Start", false) { vmAct("Starting", "start") }
                    }
                }
            }
        }
        // ---- SSH login
        item {
            SectionHeader("SSH login")
            val c = remember(st.sshVersion) { com.wellsey.rudder.data.SshStore.load(ctx) }
            Row(Modifier.fillMaxWidth().glass().press { st.setup = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (c?.ready == true) "${c.user}@${c.host}" else "Not set up", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                    Text("Used for files, compose, updates and these tools", color = Palette.Dim, fontSize = 12.sp)
                }
                Text(if (c?.ready == true) "Change" else "Set up", color = Palette.Accent, fontSize = 13.sp)
            }
        }
        // ---- SSH tools
        item {
            SectionHeader("Tools")
            if (!sshOk) Hint("Set up SSH (Tools > SSH login) for logs, plugins, commands and config files.")
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("System log", false) { sh("System log", "tail -n 300 /var/log/syslog") }
                Pill("Disk space", false) { sh("Disk space", "df -h /boot /mnt/user /mnt/cache 2>/dev/null; echo; df -h | grep -E '/mnt/(disk|cache|pool)' ") }
                Pill("Memory", false) { sh("Memory", "free -h") }
                Pill("Uptime", false) { sh("Uptime", "uptime") }
                Pill("Busiest processes", false) { sh("Busiest processes", "top -bn1 | head -25") }
                Pill("Docker disk use", false) { sh("Docker disk use", "docker system df") }
                Pill("Docker stats", false) { sh("Docker stats", "docker stats --no-stream --format 'table {{.Name}}\\t{{.CPUPerc}}\\t{{.MemUsage}}'") }
                Pill("Clean unused images", false) {
                    st.ask("Remove unused images?", "Deletes Docker images no container is using. They'll download again if a container needs them.") {
                        sh("Clean unused images", "docker image prune -af", 600_000)
                    }
                }
                Pill("Temperatures", false) { sh("Temperatures", "sensors 2>/dev/null || echo 'No sensors found. Install the Dynamix System Temperature plugin.'") }
            }
        }
        // ---- Run a command
        if (sshOk) item {
            SectionHeader("Run a command")
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    command, { command = it }, singleLine = true, placeholder = { Text("e.g. docker ps") },
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Palette.Text),
                    modifier = Modifier.weight(1f)
                )
                TextButton(enabled = command.isNotBlank(), onClick = {
                    val c = command.trim()
                    history = (listOf(c) + history.filter { it != c }).take(8)
                    sh(c, c, 600_000)
                }) { Text("Run", color = Palette.Accent) }
            }
            Text("Runs as ${com.wellsey.rudder.data.SshStore.load(ctx)?.user ?: "root"} on the server. Be careful: there's no undo.", color = Palette.Faint, fontSize = 11.sp)
            if (history.isNotEmpty()) Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                history.forEach { h -> Pill(h, false) { command = h } }
            }
        }
        // ---- Plugins
        if (sshOk && !plugins.isNullOrEmpty()) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Plugins · ${plugins!!.size}", Modifier.weight(1f))
                TextButton(onClick = { sh("Checking for plugin updates", "plugin checkall 2>&1 | tail -n 60", 300_000) }) { Text("Check updates", color = Palette.Accent, fontSize = 13.sp) }
            }
        }
        if (sshOk) items(plugins.orEmpty(), key = { "p" + it.first }) { (name, version) ->
            Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().glass().padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, color = Palette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (version.isNotBlank()) Text(version, color = Palette.Faint, fontSize = 11.sp)
                }
                TextButton(onClick = {
                    st.run("Updating $name…") {
                        val r = Ssh.exec("plugin update ${shq("$name.plg")} 2>&1 | tail -n 40", timeoutMs = 600_000)
                        st.output = name to r.text
                        loadPlugins()
                    }
                }) { Text("Update", color = Palette.Accent, fontSize = 13.sp) }
            }
        }
        // ---- Config files
        if (sshOk) item {
            SectionHeader("Settings files")
            Text("Unraid's own config on the flash drive. Most changes need a reboot or an array restart.", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Server name & time" to "/boot/config/ident.cfg",
                    "Network" to "/boot/config/network.cfg",
                    "Docker" to "/boot/config/docker.cfg",
                    "Shares (global)" to "/boot/config/share.cfg",
                    "SMB extras" to "/boot/config/smb-extra.conf",
                    "Startup script (go)" to "/boot/config/go",
                    "Disks" to "/boot/config/disk.cfg",
                ).forEach { (label, path) ->
                    Pill(label, false) {
                        st.run("Opening…") {
                            val exists = Ssh.stat(path) != null
                            val text = if (exists) Ssh.readText(path) else ""
                            st.editing = EditTarget(
                                label, path, text, false,
                                warning = "Keep a copy before changing this: a mistake here can stop the server booting properly." + if (!exists) " (The file doesn't exist yet; saving makes it.)" else "",
                                onSave = { Ssh.exec("cp ${shq(path)} ${shq("$path.bak")} 2>/dev/null"); Ssh.writeText(path, it) },
                            )
                        }
                    }
                }
                Pill("All of /boot/config", false) { st.openFolder("/boot/config") }
            }
            Text("Saving makes a .bak copy of the old file first.", color = Palette.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
        // ---- Power
        if (sshOk) item {
            SectionHeader("Power")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Reboot", false) {
                    st.ask("Reboot the server?", "Everything stops: containers, VMs, shares and any downloads. It's back in a few minutes.") {
                        st.run("Rebooting…") { runCatching { Ssh.exec("/usr/local/sbin/powerdown -r || reboot", timeoutMs = 15_000) }; Ssh.drop(); st.toast("Rebooting. Give it a few minutes.") }
                    }
                }
                Pill("Shut down", false) {
                    st.ask("Shut the server down?", "You'll need to switch it back on by hand (or with wake-on-LAN).") {
                        st.run("Shutting down…") { runCatching { Ssh.exec("/usr/local/sbin/powerdown || poweroff", timeoutMs = 15_000) }; Ssh.drop(); st.toast("Shutting down.") }
                    }
                }
            }
        }
    }
}
