package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Compose
import com.wellsey.rudder.data.ContainerUpdate
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.PluginUpdate
import com.wellsey.rudder.data.ServerUpdates
import com.wellsey.rudder.data.Stack
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press

/** One job in the update queue: what it's for, and how to run it. */
private class Job(val key: String, val label: String, val run: suspend () -> com.wellsey.rudder.data.ExecResult)

/** When the last full check finished, kept on the phone. */
private object LastCheck {
    fun get(ctx: android.content.Context) = ctx.getSharedPreferences("server_updates", 0).getLong("checked", 0L)
    fun set(ctx: android.content.Context) = ctx.getSharedPreferences("server_updates", 0).edit().putLong("checked", System.currentTimeMillis()).apply()
}

/** Docker containers and plugins with newer versions, and buttons to update them. */
@Composable
fun ManageUpdates(st: ManageState) {
    val ctx = LocalContext.current
    var containers by remember { mutableStateOf<List<ContainerUpdate>?>(null) }
    var plugins by remember { mutableStateOf<List<PluginUpdate>?>(null) }
    var os by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showCurrent by remember { mutableStateOf(false) }
    var checked by remember { mutableStateOf(LastCheck.get(ctx)) }
    var states by remember { mutableStateOf<Map<String, RowState>>(emptyMap()) }
    val queue = remember { mutableListOf<Job>() }
    var working by remember { mutableStateOf(false) }

    suspend fun reload() {
        try {
            containers = ServerUpdates.containers()
            plugins = ServerUpdates.plugins()
            if (os.isBlank()) os = ServerUpdates.os()
            error = null
            ManageStats.updates = containers.orEmpty().count { it.hasUpdate && (it.template || it.stack != null) } + plugins.orEmpty().count { it.hasUpdate }
            ManageStats.save(ctx)
        } catch (e: Throwable) { error = Http.friendly(e) }
    }
    fun check() = st.run("Checking for updates… (this can take a minute)") {
        val c = ServerUpdates.checkContainers()
        val p = ServerUpdates.checkPlugins()
        LastCheck.set(ctx); checked = LastCheck.get(ctx)
        reload()
        val n = containers.orEmpty().count { it.hasUpdate } + plugins.orEmpty().count { it.hasUpdate }
        if (!c.ok && containers.orEmpty().none { it.status != "unknown" }) st.output = "Container check" to c.text
        else if (!p.ok) st.output = "Plugin check" to p.text
        Buzz.ok()
        st.toast(if (n == 0) "Everything's up to date" else "$n update${if (n == 1) "" else "s"} available")
    }
    LaunchedEffect(st.reload, st.sshVersion) {
        st.run("Loading…") { reload() }
        // Check on opening if it's been a while.
        if (System.currentTimeMillis() - checked > 6 * 3600_000L) check()
    }

    fun runQueue(jobs: List<Job>) {
        val fresh = jobs.filter { states[it.key] !is RowState.Queued && states[it.key] !is RowState.Running }
        if (fresh.isEmpty()) return
        states = states + fresh.associate { it.key to RowState.Queued }
        queue.addAll(fresh)
        if (working) return
        working = true
        st.scope.launch {
            var done = 0; var failed = 0
            while (queue.isNotEmpty()) {
                val job = queue.removeAt(0)
                val left = queue.size
                st.busy = "Updating ${job.label}" + if (left > 0) " · $left more to go" else "…"
                states = states + (job.key to RowState.Running)
                val r = try { job.run() } catch (e: Throwable) { com.wellsey.rudder.data.ExecResult(1, "", Http.friendly(e)) }
                // "Not reinstalling same version" means it's already current: that's fine.
                val ok = r.ok || r.text.contains("same version", true)
                states = states + (job.key to if (ok) RowState.Done(r.text) else RowState.Failed(r.text))
                if (ok) done++ else failed++
            }
            working = false
            st.busy = null
            if (failed == 0) Buzz.ok() else Buzz.error()
            st.toast(if (failed == 0) "Updated $done" else "$done updated, $failed failed. Tap the ✕ to see why.")
            runCatching { reload() }
        }
    }
    fun updateContainer(c: ContainerUpdate) = runQueue(listOf(
        c.stack.let { stack -> if (stack != null) Job("c" + c.name, c.name) { Compose.update(Stack(stack, stack, "", true, "")) } else null }
            ?: Job("c" + c.name, c.name) { ServerUpdates.updateContainers(listOf(c.name)) {} }
    ))
    fun updatePlugins(list: List<PluginUpdate>) = runQueue(list.map { p -> Job("p" + p.file, p.name) { ServerUpdates.updatePlugin(p) } })

    val all = containers.orEmpty()
    val due = all.filter { it.hasUpdate || states.containsKey("c" + it.name) }
    val rest = all.filter { it !in due }
    val dueTemplates = due.filter { (it.template || it.stack != null) && it.hasUpdate && states["c" + it.name] == null }
    val pluginsDue = plugins.orEmpty().filter { it.hasUpdate || states.containsKey("p" + it.file) }
    val pluginsToDo = pluginsDue.filter { it.hasUpdate && states["p" + it.file] == null }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            containers == null -> "Looking…"
                            due.isEmpty() && pluginsDue.isEmpty() -> "Everything's up to date"
                            else -> listOfNotNull(
                                if (due.isNotEmpty()) "${due.size} container${if (due.size == 1) "" else "s"}" else null,
                                if (pluginsDue.isNotEmpty()) "${pluginsDue.size} plugin${if (pluginsDue.size == 1) "" else "s"}" else null,
                            ).joinToString(" and ") + " to update"
                        },
                        color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp
                    )
                    Text(
                        (if (checked > 0) "Checked ${com.wellsey.rudder.util.Fmt.ago(java.time.Instant.ofEpochMilli(checked))}" else "Not checked yet") +
                            if (os.isNotBlank()) " · Unraid $os" else "",
                        color = Palette.Dim, fontSize = 12.sp
                    )
                }
                Text(
                    "Check now", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.glass(fill = Palette.Accent).press(enabled = st.busy == null) { check() }.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            error?.let { Hint(it) }
        }

        // ---- Containers
        item {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Containers", Modifier.weight(1f))
                if (dueTemplates.size > 1) TextButton(onClick = {
                    st.ask("Update ${dueTemplates.size} containers?", "One at a time, each is pulled, recreated with the same settings and started again if it was running. Each stops for a moment while it's swapped over.") {
                        dueTemplates.forEach { updateContainer(it) }
                    }
                }) { Text("Update all", color = Palette.Accent, fontSize = 13.sp) }
            }
            if (containers != null && due.isEmpty()) Text("No container updates.", color = Palette.Dim, fontSize = 13.sp)
        }
        items(due, key = { "c" + it.name }) { c ->
            ContainerRow(c, states["c" + c.name], onShow = { t -> st.output = c.name to t }) { updateContainer(c) }
        }
        if (rest.isNotEmpty()) item {
            TextButton(onClick = { showCurrent = !showCurrent }) {
                Text(
                    (if (showCurrent) "Hide" else "Show") + " ${rest.size} other${if (rest.size == 1) "" else "s"}" +
                        rest.count { it.status == "unknown" }.let { if (it > 0) " ($it not checked)" else "" },
                    color = Palette.Dim, fontSize = 13.sp
                )
            }
        }
        if (showCurrent) items(rest, key = { "r" + it.name }) { c -> ContainerRow(c, null, {}, null) }

        // ---- Plugins
        item {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Plugins", Modifier.weight(1f))
                if (pluginsToDo.size > 1) TextButton(onClick = { updatePlugins(pluginsToDo) }) { Text("Update all", color = Palette.Accent, fontSize = 13.sp) }
            }
            if (plugins != null && pluginsDue.isEmpty()) Text(
                if (checked > 0) "No plugin updates." else "Tap Check now to look for plugin updates.",
                color = Palette.Dim, fontSize = 13.sp
            )
        }
        items(pluginsDue, key = { "p" + it.file }) { p ->
            Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().glass().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (states["p" + p.file] is RowState.Done) "Now ${p.latest.ifBlank { p.installed }}" else "${p.installed.ifBlank { "?" }} → ${p.latest}",
                        color = Palette.Accent, fontSize = 12.sp
                    )
                }
                UpdateEnd(states["p" + p.file], onShow = { t -> st.output = p.name to t }) { updatePlugins(listOf(p)) }
            }
        }
        item {
            Text(
                "Unraid OS updates aren't covered here: use Tools > Update OS in Unraid's web UI.",
                color = Palette.Faint, fontSize = 11.sp, modifier = Modifier.padding(top = 14.dp)
            )
        }
    }
}

/** Where one row is in the update queue. */
sealed interface RowState {
    data object Queued : RowState
    data object Running : RowState
    data class Done(val output: String) : RowState
    data class Failed(val output: String) : RowState
}

/** The end of a row: Update, then waiting, a spinner while it updates, a tick when done, or a cross (tap for why). */
@Composable
private fun UpdateEnd(state: RowState?, onShow: (String) -> Unit, label: String = "Update", onUpdate: () -> Unit) {
    Box(Modifier.padding(end = 12.dp).heightIn(min = 40.dp), contentAlignment = Alignment.CenterEnd) {
        when (state) {
            null -> TextButton(onClick = onUpdate) { Text(label, color = Palette.Accent) }
            RowState.Queued -> Text("Waiting", color = Palette.Faint, fontSize = 13.sp)
            RowState.Running -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = Palette.Accent)
            is RowState.Done -> Icon(
                Icons.Rounded.CheckCircle, "Updated", tint = Palette.Green,
                modifier = Modifier.size(26.dp).clip(CircleShape).press { onShow(state.output) }
            )
            is RowState.Failed -> Row(Modifier.clip(CircleShape).press { onShow(state.output) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Error, "Failed", tint = Palette.Red, modifier = Modifier.size(24.dp))
                Text(" Retry", color = Palette.Red, fontSize = 13.sp, modifier = Modifier.press(onClick = onUpdate))
            }
        }
    }
}

@Composable
private fun ContainerRow(c: ContainerUpdate, state: RowState?, onShow: (String) -> Unit, onUpdate: (() -> Unit)?) {
    Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().glass().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(when (c.status) { "update" -> Palette.Accent; "current" -> Palette.Green; else -> Palette.Faint }))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(c.name, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    c.image,
                    c.stack?.let { "stack: $it" },
                    if (!c.running) "stopped" else null,
                    when {
                        state is RowState.Done -> "updated"
                        c.status == "update" -> "update available"
                        c.status == "current" -> "up to date"
                        else -> "not checked"
                    },
                ).joinToString(" · "),
                color = Palette.Dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (onUpdate != null && c.stack == null && !c.template)
                Text("Not made from an Unraid template, so update it wherever you set it up.", color = Palette.Faint, fontSize = 11.sp)
        }
        if (onUpdate != null && (c.stack != null || c.template || state != null)) UpdateEnd(state, onShow, if (c.stack != null) "Update stack" else "Update", onUpdate)
    }
}
