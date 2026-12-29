package com.wellsey.rudder.ui.screens

import androidx.compose.ui.layout.layoutId

import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Dns
import com.wellsey.rudder.ui.components.SearchField

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Search
import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.OutlinedTextField
import com.wellsey.rudder.ui.components.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Reach
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.notify.DownloadAlerts
import com.wellsey.rudder.notify.RequestAlerts
import com.wellsey.rudder.data.Updates
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.ServiceBadge
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.theme.Accent
import com.wellsey.rudder.ui.theme.Looks
import com.wellsey.rudder.ui.theme.Mode
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.fragment.app.FragmentActivity
import com.wellsey.rudder.data.Backup
import com.wellsey.rudder.ui.lock.AppLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: RudderViewModel, nav: Nav) {
    var finding by remember { mutableStateOf(false) }
    if (finding) FindOnUnraidDialog(vm, nav) { finding = false }
    val ctx = LocalContext.current
    val services by vm.services.collectAsState()
    val status by vm.status.collectAsState()
    val routes by Reach.routes.collectAsState()
    val mode by Looks.mode.collectAsState()
    val accent by Looks.accent.collectAsState()

    var alerts by remember { mutableStateOf(RequestAlerts.enabled(ctx)) }
    // No group chosen: the landing page with search and the list of groups
    var stab by remember { mutableStateOf<STab?>(null) }
    var find by remember { mutableStateOf("") }
    androidx.activity.compose.BackHandler(enabled = stab != null) { stab = null }
    val hasSeerr = services.any { it.type == ServiceType.SEERR }

    GlassBackground(Modifier.blockTouches()) {
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)
    ) {
        item {
            IconButton(onClick = { if (stab != null) stab = null else nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
            val open = stab
            if (open == null) {
                ScreenTitle("Settings")
                SearchField(find, { find = it }, "Search settings")
            } else {
                ScreenTitle(open.label)
                Text(open.blurb, color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        if (stab == null) item {
            val q = find.trim().lowercase()
            val shown = if (q.isEmpty()) STab.entries.map { it to null }
                else STab.entries.mapNotNull { t -> t.finds.firstOrNull { it.lowercase().contains(q) }?.let { t to it } ?: if (t.label.lowercase().contains(q)) t to null else null }
            val online = services.count { status[it.id]?.online == true }
            if (shown.isEmpty()) Text("Nothing matches \"$find\".", color = Palette.Dim, modifier = Modifier.padding(top = 16.dp))
            else com.wellsey.rudder.ui.components.Group(Modifier.padding(top = 16.dp)) {
                shown.forEach { (t, hit) ->
                    com.wellsey.rudder.ui.components.ListRow(
                        t.label,
                        hit?.let { "Has: $it" } ?: if (t == STab.Services && services.isNotEmpty()) "${services.size} services · $online online" else t.blurb,
                        icon = t.icon, tint = t.tint,
                    ) { stab = t; SettingsTab.last = t; find = "" }
                }
            }
        }
        if (stab == STab.Services) item { SectionHeader("Services") }
        if (stab == STab.Services) items(services, key = { it.id }) { s ->
            val st = status[s.id]
            val line = when {
                !s.type.ready -> "Saved · support coming in a later update"
                st == null -> "Checking…"
                st.online -> "${s.type.label} ${st.version} · ${if (routes[s.id]?.home == false) "using away address" else "using home address"}"
                else -> st.error ?: "Offline"
            }
            Row(
                Modifier.press { nav.open(Route.EditService(s.id)) }.fillMaxWidth().padding(bottom = 8.dp).glass().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ServiceBadge(s.type)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = Palette.Text, fontWeight = FontWeight.SemiBold)
                    Text(line, color = if (st?.online == false) Palette.Red else Palette.Dim, fontSize = 13.sp, maxLines = 2)
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint)
            }
        }
        if (stab == STab.Services) item {
            Row(
                Modifier.press { nav.open(Route.EditService(null)) }.fillMaxWidth().glass().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = Palette.Accent)
                Spacer(Modifier.width(10.dp))
                Text("Add a service", color = Palette.Accent, fontWeight = FontWeight.SemiBold)
            }
            if (services.any { it.type == ServiceType.UNRAID }) {
                Row(
                    Modifier.padding(top = 8.dp).press { finding = true }.fillMaxWidth().glass().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Search, null, tint = Palette.Accent)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Find services on Unraid", color = Palette.Accent, fontWeight = FontWeight.SemiBold)
                        Text("Fills in names and addresses from your containers", color = Palette.Dim, fontSize = 13.sp)
                    }
                }
            }
        }

        if (stab == STab.Alerts || stab == STab.Automation) item { SectionHeader(if (stab == STab.Alerts) "Notifications" else "Automation") }
        if (stab == STab.Alerts) item {
            Row(
                Modifier.press(enabled = hasSeerr) {
                    alerts = !alerts
                    RequestAlerts.setEnabled(ctx, alerts)
                }.fillMaxWidth().glass().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("New Seerr requests", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (hasSeerr) "Checks about every 15 minutes, with Approve and Decline on the notification"
                        else "Add Seerr to get a notification when someone requests something",
                        color = Palette.Dim, fontSize = 13.sp
                    )
                }
                Switch(
                    checked = alerts && hasSeerr, enabled = hasSeerr,
                    onCheckedChange = {
                        alerts = it
                        RequestAlerts.setEnabled(ctx, it)
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, checkedBorderColor = Color.Transparent)
                )
            }
        }

        if (stab == STab.Alerts || stab == STab.Automation) item {
            val hasArr = services.any { it.type.isArr }
            val hasQbit = services.any { it.type == ServiceType.QBITTORRENT }
            var ready by remember { mutableStateOf(DownloadAlerts.readyEnabled(ctx)) }
            var torrent by remember { mutableStateOf(DownloadAlerts.torrentEnabled(ctx)) }
            // All of a page's switches in one card, split by lines
            com.wellsey.rudder.ui.components.Group(Modifier.padding(top = 10.dp)) {
                if (stab == STab.Alerts) {
                ToggleRow(
                    "Ready to watch",
                    if (hasArr) "When Sonarr or Radarr finishes importing a new episode or film" else "Add Sonarr or Radarr to use this",
                    ready && hasArr, hasArr
                ) {
                    ready = it
                    DownloadAlerts.setReady(ctx, it)
                }
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    "qBittorrent download finished",
                    if (hasQbit) "Every finished torrent, including ones not from Sonarr or Radarr" else "Add qBittorrent to use this",
                    torrent && hasQbit, hasQbit
                ) {
                    torrent = it
                    DownloadAlerts.setTorrent(ctx, it)
                }
                }
                val hasUnraid = services.any { it.type == ServiceType.UNRAID }
                val hasJellyfin = services.any { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY || it.type == ServiceType.PLEX }
                var problems by remember { mutableStateOf(com.wellsey.rudder.notify.ServerAlerts.problemsEnabled(ctx)) }
                var stuck by remember { mutableStateOf(com.wellsey.rudder.notify.ServerAlerts.stuckEnabled(ctx)) }
                var watching by remember { mutableStateOf(com.wellsey.rudder.notify.ServerAlerts.watchingEnabled(ctx)) }
                var autoFix by remember { mutableStateOf(com.wellsey.rudder.notify.ServerAlerts.autoFixEnabled(ctx)) }
                if (stab == STab.Alerts) {
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    "Downloads that need a hand",
                    if (hasArr) "When something has downloaded but Sonarr or Radarr can't import it" else "Add Sonarr or Radarr to use this",
                    stuck && hasArr, hasArr
                ) {
                    stuck = it
                    com.wellsey.rudder.notify.ServerAlerts.setStuck(ctx, it)
                }
                }
                if (stab == STab.Automation) {
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    "Fix stuck imports for me",
                    if (hasArr) "Retries a stuck import once, finds another copy if there's no usable file, and tells you about imports that take too long" else "Add Sonarr or Radarr to use this",
                    autoFix && hasArr, hasArr
                ) {
                    autoFix = it
                    com.wellsey.rudder.notify.ServerAlerts.setAutoFix(ctx, it)
                }
                Spacer(Modifier.height(10.dp))
                val hasTorrent = services.any { it.type.isTorrent }
                var dead by remember { mutableStateOf(com.wellsey.rudder.notify.DeadDownloads.enabled(ctx)) }
                var deadDays by remember { mutableStateOf(com.wellsey.rudder.notify.DeadDownloads.days(ctx)) }
                ToggleRow(
                    "Swap out dead downloads",
                    if (hasTorrent) "Torrents with no seeds for a few days: Sonarr/Radarr's are blocklisted and searched again. Ones you added yourself are only flagged"
                    else "Add a torrent app to use this",
                    dead && hasTorrent, hasTorrent
                ) {
                    dead = it
                    com.wellsey.rudder.notify.DeadDownloads.setEnabled(ctx, it)
                }
                if (dead && hasTorrent) Row(Modifier.layoutId(com.wellsey.rudder.ui.components.ATTACHED).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("After", color = Palette.Dim, fontSize = 13.sp)
                    listOf(1, 2, 3, 7).forEach { d ->
                        Pill(if (d == 1) "1 day" else "$d days", deadDays == d) { deadDays = d; com.wellsey.rudder.notify.DeadDownloads.setDays(ctx, d) }
                    }
                }
                }
                if (stab == STab.Alerts) {
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    "Server problems",
                    if (hasUnraid) "Disks over ${com.wellsey.rudder.notify.ServerAlerts.HOT_DISK}°C, failing or erroring disks, a stopped array, parity errors" else "Add Unraid to use this",
                    problems && hasUnraid, hasUnraid
                ) {
                    problems = it
                    com.wellsey.rudder.notify.ServerAlerts.setProblems(ctx, it)
                }
                Spacer(Modifier.height(10.dp))
                ToggleRow(
                    "Someone starts watching",
                    if (hasJellyfin) "When someone starts something on Jellyfin, Emby or Plex (checked every 15 minutes, so it can be a little late)" else "Add Jellyfin, Emby or Plex to use this",
                    watching && hasJellyfin, hasJellyfin
                ) {
                    watching = it
                    com.wellsey.rudder.notify.ServerAlerts.setWatching(ctx, it)
                }
                Spacer(Modifier.height(10.dp))
                var daily by remember { mutableStateOf(com.wellsey.rudder.notify.DailySummary.enabled(ctx)) }
                var dailyHour by remember { mutableStateOf(com.wellsey.rudder.notify.DailySummary.hour(ctx)) }
                val dailyScope = androidx.compose.runtime.rememberCoroutineScope()
                ToggleRow(
                    "Evening summary",
                    "Once a day: what's new to watch, requests waiting, downloads and whether everything's up",
                    daily, services.isNotEmpty()
                ) {
                    daily = it
                    com.wellsey.rudder.notify.DailySummary.setEnabled(ctx, it)
                }
                if (daily) Row(Modifier.layoutId(com.wellsey.rudder.ui.components.ATTACHED).padding(start = 16.dp, end = 16.dp, bottom = 12.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Around", color = Palette.Dim, fontSize = 13.sp)
                    listOf(17, 18, 19, 20, 21, 22).forEach { h ->
                        Pill("${if (h > 12) h - 12 else h}pm", dailyHour == h) {
                            dailyHour = h
                            com.wellsey.rudder.notify.DailySummary.setHour(ctx, h)
                        }
                    }
                }
                if (daily) TextButton(modifier = Modifier.layoutId(com.wellsey.rudder.ui.components.ATTACHED).padding(start = 6.dp), onClick = {
                    dailyScope.launch { runCatching { com.wellsey.rudder.notify.DailySummary.send(ctx) } }
                }) { Text("Send one now") }
                }
                if (stab == STab.Automation) {
                Spacer(Modifier.height(10.dp))
                TidySettings(nav, hasArr, hasJellyfin, services.any { it.type == ServiceType.SEERR })
                }

            }
        }

        if (stab == STab.Look) item { SectionHeader("Look") }
        if (stab == STab.Look) item {
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Text("Mode", color = Palette.Dim, fontSize = 13.sp)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Mode.entries.forEach { m -> Pill(m.label, mode == m) { Looks.setMode(m) } }
                }
                Text("Accent colour", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Accent.entries.forEach { a ->
                        Box(
                            Modifier.press { Looks.setAccent(a) }.size(36.dp).clip(CircleShape).background(Color(a.dark))
                                .border(if (a == accent) 3.dp else 0.dp, Palette.Text, CircleShape)
                                
                        )
                    }
                }
            }
        }

        if (stab == STab.Themes) item { ThemesSettings() }

        if (stab == STab.Look) item { OpeningCard() }
        if (stab == STab.Look) item { SectionHeader("Security") }
        if (stab == STab.Look) item { LockCard() }
        if (stab == STab.Look) item { SectionHeader("Tablet and screen") }
        if (stab == STab.Look) item { ScreenSettings() }

        if (stab == STab.About) item { SectionHeader("Backup") }
        if (stab == STab.About) item { BackupCard() }

        if (stab == STab.About) item { SectionHeader("About") }
        if (stab == STab.About) item { UpdateCard(vm) }
        if (stab == STab.About) item {
            Row(
                Modifier.padding(top = 10.dp).press { nav.open(Route.Problems) }.fillMaxWidth().glass().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Something's not right?", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                    Text(
                        com.wellsey.rudder.data.Problems.all().size.let { n -> if (n == 0) "Nothing's gone wrong lately" else "$n recent problems · copy a report to share" },
                        color = Palette.Dim, fontSize = 13.sp
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint)
            }
        }
    }
    }
}

/** Add a new service, or edit / remove an existing one. */
/** A service found on Unraid, waiting to fill in the Add a service form. */
object ServicePrefill {
    var next: com.wellsey.rudder.data.FoundService? = null
}

@Composable
private fun FindOnUnraidDialog(vm: RudderViewModel, nav: Nav, onClose: () -> Unit) {
    val services by vm.services.collectAsState()
    val unraid = services.firstOrNull { it.type == ServiceType.UNRAID }
    var found by remember { mutableStateOf<List<com.wellsey.rudder.data.FoundService>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(unraid?.id) {
        if (unraid == null) return@LaunchedEffect
        try {
            found = com.wellsey.rudder.data.UnraidClient(unraid).discover()
        } catch (e: Exception) {
            error = com.wellsey.rudder.data.Http.friendly(e)
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Services on your Unraid") },
        text = {
            Column {
                when {
                    error != null -> Text(error!!, color = Palette.Red)
                    found == null -> Text("Looking at your containers…", color = Palette.Dim)
                    found!!.isEmpty() -> Text("No containers Rudder recognises.", color = Palette.Dim)
                }
                val list = found.orEmpty()
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(list.size) { i ->
                        val f = list[i]
                        val added = services.any { it.type == f.type && (it.localUrl.trimEnd('/') == f.url || it.remoteUrl.trimEnd('/') == f.url) }
                        Row(
                            Modifier.fillMaxWidth().press(enabled = !added) {
                                ServicePrefill.next = f
                                onClose()
                                nav.open(Route.EditService(null))
                            }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Mascot(f.type, 36.dp)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(f.type.label, fontWeight = FontWeight.SemiBold, color = if (added) Palette.Faint else Palette.Text)
                                Text(if (added) "Already added" else f.url, fontSize = 12.sp, color = Palette.Dim, maxLines = 1)
                            }
                            if (!added) Text("Add", color = Palette.Accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (!found.isNullOrEmpty()) Text("Tap one to add it. You'll just need to paste its API key.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditServiceScreen(vm: RudderViewModel, id: String?, nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(id) { id?.let { ServiceStore.get(it) } }
    val prefill = remember(id) { if (id == null) ServicePrefill.next.also { ServicePrefill.next = null } else null }
    var type by remember { mutableStateOf(existing?.type ?: prefill?.type) }
    var name by remember { mutableStateOf(existing?.name ?: prefill?.type?.label ?: "") }
    var local by remember { mutableStateOf(existing?.localUrl ?: prefill?.url ?: "") }
    var remote by remember { mutableStateOf(existing?.remoteUrl ?: "") }
    var key by remember { mutableStateOf(existing?.apiKey ?: "") }
    var user by remember { mutableStateOf(existing?.username ?: "") }
    var pass by remember { mutableStateOf(existing?.password ?: "") }
    var extra by remember { mutableStateOf(ServiceConfig.headersText(existing?.headers ?: emptyMap())) }
    var showExtra by remember { mutableStateOf(existing?.headers?.isNotEmpty() == true) }
    var testing by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<String, String?>>>(emptyList()) }

    fun draft(t: ServiceType) = ServiceConfig(
        id = existing?.id ?: java.util.UUID.randomUUID().toString(),
        type = t, name = name.trim().ifBlank { t.label },
        localUrl = ServiceConfig.cleanUrl(local), remoteUrl = ServiceConfig.cleanUrl(remote),
        apiKey = key.trim(), username = user.trim(), password = pass,
        headers = ServiceConfig.parseHeaders(extra),
    )

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = nav.back, modifier = Modifier.padding(top = 4.dp)) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                ScreenTitle(if (existing == null) "Add a service" else existing.name)
            }
            val t = type
            if (t == null) {
                item { Text("What would you like to add?", color = Palette.Dim, modifier = Modifier.padding(bottom = 12.dp)) }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ServiceType.entries.forEach { st ->
                            Column(
                                Modifier.press {
                                        if (st.ready) {
                                            type = st
                                            if (name.isBlank()) name = st.label
                                        } else {
                                            Toast.makeText(ctx, "${st.label} support is coming in a later update", Toast.LENGTH_SHORT).show()
                                        }
                                    }.width(100.dp).glass().alpha(if (st.ready) 1f else 0.55f)
                                    
                                    .padding(vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ServiceBadge(st)
                                Text(st.label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                                if (!st.ready) Text("Coming soon", color = Palette.Faint, fontSize = 12.sp)
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                    ServiceBadge(t, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(t.label, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text("Usually on port ${t.defaultPort}", color = Palette.Dim, fontSize = 13.sp)
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        local, { local = it }, label = { Text("Home address") },
                        placeholder = { Text("192.168.1.10:${t.defaultPort}") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("Used when it answers, usually on your home Wi-Fi") }
                    )
                    OutlinedTextField(
                        remote, { remote = it }, label = { Text("Away address (optional)") },
                        placeholder = { Text("https://${t.label.lowercase()}.yourdomain.com") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text("Used when you're out: a domain, Tailscale or VPN address") }
                    )
                    if (t.usesLogin) {
                        if (t != ServiceType.DELUGE) OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (t != ServiceType.QBITTORRENT) Text(t.keyHelp, color = Palette.Dim, fontSize = 12.sp)
                        OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        if (t == ServiceType.QBITTORRENT) {
                            OutlinedTextField(
                                key, { key = it }, label = { Text("API key (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                supportingText = { Text("qBittorrent 5.2 or newer can use an API key instead (Options → Web UI). Leave blank to use the login above.") }
                            )
                        }
                    } else {
                        OutlinedTextField(
                            key, { key = it }, label = { Text(if (t == ServiceType.PLEX) "Plex token" else if (t.keyOptional) "API key (optional)" else "API key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text(t.keyHelp) }
                        )
                        if (t == ServiceType.JELLYFIN || t == ServiceType.EMBY) {
                            OutlinedTextField(
                                user, { user = it }, label = { Text("Your ${t.label} username (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                supportingText = { Text("Whose \"Continue watching\" to show. Leave blank for the first admin.") }
                            )
                        }
                    }
                    // Advanced: headers for a login service in front of the app.
                    if (!showExtra) Text(
                        "Add custom headers", color = Palette.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 6.dp).press { showExtra = true }
                    ) else OutlinedTextField(
                        extra, { extra = it }, label = { Text("Custom headers (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                        placeholder = { Text("CF-Access-Client-Id: abc123.access\nCF-Access-Client-Secret: …") },
                        supportingText = { Text("One per line, as Name: value. Sent with every request, for things like Cloudflare Access, Authelia or a reverse proxy that needs a header.") }
                    )
                }
            }
            item {
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (testing) "Testing…" else "Test connection",
                        color = Palette.Text, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.press(enabled = !testing) {
                            val d = draft(t)
                            testing = true
                            results = emptyList()
                            scope.launch {
                                results = withContext(Dispatchers.IO) {
                                    listOf("Home" to d.localUrl, "Away" to d.remoteUrl).filter { it.second.isNotBlank() }.map { (label, url) ->
                                        label to Reach.check(url, d)
                                    }
                                }
                                testing = false
                            }
                        }.glass(RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                    Text(
                        "Save", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.press {
                            val d = draft(t)
                            when {
                                d.localUrl.isBlank() && d.remoteUrl.isBlank() -> Toast.makeText(ctx, "Add a home or away address", Toast.LENGTH_SHORT).show()
                                !t.usesLogin && !t.keyOptional && d.apiKey.isBlank() -> Toast.makeText(ctx, "Add the API key", Toast.LENGTH_SHORT).show()
                                else -> {
                                    ServiceStore.save(d)
                                    RequestAlerts.schedule(ctx)
                                    nav.back()
                                }
                            }
                        }.clip(RoundedCornerShape(50)).background(Palette.Accent).padding(horizontal = 24.dp, vertical = 12.dp)
                    )
                    if (testing) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterVertically), color = Palette.Accent, strokeWidth = 2.dp)
                }
                results.forEach { (label, err) ->
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (err == null) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null,
                            tint = if (err == null) Palette.Green else Palette.Red, modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "$label address: ${err ?: "connected"}",
                            color = Palette.Text, fontSize = 14.sp, modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
            if (existing != null) {
                item {
                    Spacer(Modifier.height(28.dp))
                    TextButton(onClick = {
                        ServiceStore.delete(existing.id)
                        RequestAlerts.schedule(ctx)
                        nav.back()
                    }) { Text("Remove this service", color = Palette.Red) }
                }
            }
        }
    }
}


@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.press(enabled = enabled) { onChange(!checked) }.fillMaxWidth().glass().padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Palette.Dim, fontSize = 13.sp)
        }
        Switch(
            checked = checked, enabled = enabled, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, checkedBorderColor = Color.Transparent)
        )
    }
}

/** Version info and "Check for updates": finds a newer release on GitHub, downloads it and opens the installer. */
@Composable
fun UpdateCard(vm: RudderViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = remember { Updates.current(ctx) }
    val found by vm.update.collectAsState()
    var checking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }

    Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
        Text("Rudder", color = Palette.Text, fontWeight = FontWeight.SemiBold)
        Text("Version $current · Steer your self-hosted media", color = Palette.Dim, fontSize = 13.sp)
        val r = found
        if (r != null) {
            Text("Version ${r.version} is available", color = Palette.Accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            if (r.notes.isNotBlank()) Text(r.notes.take(300), color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            progress?.let {
                com.wellsey.rudder.ui.components.Progress(it, Modifier.padding(top = 10.dp))
                Text("Downloading… ${(it * 100).toInt()}%", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        message?.let { Text(it, color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (r == null) {
                Pill(if (checking) "Checking…" else "Check for updates", true) {
                    if (checking) return@Pill
                    checking = true
                    message = null
                    scope.launch {
                        message = try {
                            val latest = Updates.latest()
                            if (Updates.newer(latest.version, current)) {
                                vm.setUpdate(latest)
                                null
                            } else "You're up to date"
                        } catch (e: Exception) {
                            Http.friendly(e)
                        }
                        checking = false
                    }
                }
            } else if (progress == null) {
                Pill("Download and install", true) {
                    if (!Updates.canInstall(ctx)) {
                        message = "Allow Rudder to install updates, then tap again."
                        Updates.allowInstalls(ctx)
                        return@Pill
                    }
                    progress = 0f
                    message = null
                    scope.launch {
                        val err = Updates.downloadAndInstall(ctx, r) { progress = it }
                        progress = null
                        message = err ?: "Follow Android's prompt to install. Rudder will restart on the new version."
                    }
                }
            }
        }
    }
}


/** Choose which tabs sit in the bar and in what order. */
@Composable
private fun TabBarCard() {
    val ctx = LocalContext.current
    val bar by TabPrefs.bar.collectAsState()
    val order = bar.dropLast(1) + Tab.entries.filter { it !in bar } + Tab.More
    Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
        Text(
            "Up to ${TabPrefs.MAX} tabs fit in the bar. Everything else is under More.",
            color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        order.forEach { t ->
            val on = t in bar
            val i = bar.indexOf(t)
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(t.icon, null, tint = if (on) Palette.Accent else Palette.Faint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text(t.label, color = if (on) Palette.Text else Palette.Dim, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (on && t != Tab.Home && t != Tab.More) {
                    IconButton(onClick = { TabPrefs.move(t, -1) }, enabled = i > 1) {
                        Icon(Icons.Rounded.KeyboardArrowUp, "Move up", tint = if (i > 1) Palette.Dim else Palette.Faint.copy(alpha = 0.3f))
                    }
                    IconButton(onClick = { TabPrefs.move(t, 1) }, enabled = i < bar.size - 2) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Move down", tint = if (i < bar.size - 2) Palette.Dim else Palette.Faint.copy(alpha = 0.3f))
                    }
                }
                Switch(
                    checked = on, enabled = t != Tab.Home && t != Tab.More,
                    onCheckedChange = {
                        if (!TabPrefs.toggle(t)) Toast.makeText(ctx, "The bar is full. Take one out first.", Toast.LENGTH_SHORT).show()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, checkedBorderColor = Color.Transparent),
                    modifier = Modifier.padding(start = 4.dp, end = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun OpeningCard() {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(com.wellsey.rudder.Opening.isOn(ctx)) }
    ToggleRow("Opening animation", "Plays when you open Rudder", on, true) { want ->
        on = want
        com.wellsey.rudder.Opening.setOn(ctx, want)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LockCard() {
    val ctx = LocalContext.current
    val activity = ctx as? FragmentActivity
    val on by AppLock.enabled.collectAsState()
    val after by AppLock.after.collectAsState()
    var buzz by remember { mutableStateOf(com.wellsey.rudder.ui.components.Buzz.enabled) }
    Column {
        ToggleRow("Vibration", "A little buzz when you tap, toggle or something finishes (a double buzz if it fails)", buzz, true) { want ->
            com.wellsey.rudder.ui.components.Buzz.enabled = want
            buzz = want
            if (want) com.wellsey.rudder.ui.components.Buzz.ok()
        }
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            "Lock Rudder",
            if (AppLock.available(ctx)) "Ask for your fingerprint or screen lock when you open Rudder" else "Set up a fingerprint or screen lock on your phone to use this",
            on, activity != null && (on || AppLock.available(ctx))
        ) { want ->
            activity?.let { a -> AppLock.setEnabled(a, want) { err -> if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show() } }
        }
        if (on) {
            Column(Modifier.padding(top = 10.dp).fillMaxWidth().glass().padding(16.dp)) {
                Text("Lock again when Rudder has been in the background", color = Palette.Dim, fontSize = 13.sp)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLock.After.entries.forEach { a -> Pill(a.label, after == a) { AppLock.setAfter(a) } }
                }
            }
        }
    }
}

/** Save your services and settings to a file, or bring them back on a new phone. */
@Composable
private fun BackupCard() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var askExport by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf<String?>(null) }
    var importPassword by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pw = exportPassword
        exportPassword = ""
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching {
                    val text = Backup.export(ctx, pw.ifEmpty { null })
                    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }.exceptionOrNull()
            }
            toast(if (err == null) "Backup saved" else "Couldn't save the backup: ${err.message}")
        }
    }

    fun restore(text: String, pw: String?) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Backup.restore(ctx, text, pw) } }
            result.onSuccess { n ->
                importText = null
                importPassword = ""
                Looks.reload(ctx)
                TabPrefs.reload(ctx)
                HomeCards.reload(ctx)
                AppLock.reload(ctx)
                com.wellsey.rudder.ui.components.TabletPrefs.reload(ctx)
                RequestAlerts.schedule(ctx)
                toast("Restored $n ${if (n == 1) "service" else "services"} and your settings")
            }.onFailure { e ->
                when (e) {
                    is Backup.NeedsPassword -> importText = text
                    is Backup.WrongPassword -> importError = e.message
                    else -> {
                        importText = null
                        toast(e.message ?: "Couldn't read that backup")
                    }
                }
            }
        }
    }

    // A settings file shared from another device lands here.
    val incoming by Backup.incoming.collectAsState()
    var confirmIncoming by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(incoming) {
        val text = incoming ?: return@LaunchedEffect
        Backup.incoming.value = null
        if (Backup.isEncrypted(text)) {
            importError = null
            importText = text
        } else confirmIncoming = text
    }

    // Send everything to another device as a password-protected file.
    var askSend by remember { mutableStateOf(false) }
    var sendPassword by remember { mutableStateOf("") }
    fun send(pw: String) {
        scope.launch {
            val uri = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(ctx.cacheDir, "shared").apply { mkdirs() }
                    val f = java.io.File(dir, "rudder-settings.json")
                    f.writeText(Backup.export(ctx, pw))
                    androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                }.getOrNull()
            }
            if (uri == null) { toast("Couldn't make the settings file"); return@launch }
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/json")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(android.content.Intent.createChooser(share, "Send Rudder's settings to…"))
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            if (text == null) toast("Couldn't open that file") else if (Backup.isEncrypted(text)) {
                importError = null
                importText = text
            } else restore(text, null)
        }
    }

    Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
        Text("Your services, API keys, logins and every setting in one file, so another phone or tablet can show the same things without setting it all up again.", color = Palette.Dim, fontSize = 13.sp)
        Row(Modifier.padding(top = 12.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Send to another device", true) { askSend = true }
            Pill("Save a backup", false) { askExport = true }
            Pill("Restore", false) { open.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) }
        }
        Text(
            "On the other device: open the file you sent with Rudder (or share it to Rudder), or use Restore here and pick it.",
            color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
        )
    }

    if (askSend) {
        AlertDialog(
            onDismissRequest = { askSend = false; sendPassword = "" },
            title = { Text("Choose a password") },
            text = {
                Column {
                    Text("The file holds your API keys and logins, so it's locked with a password. You'll type it on the other device.", fontSize = 14.sp)
                    OutlinedTextField(
                        sendPassword, { sendPassword = it }, label = { Text("Password") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val pw = sendPassword
                    askSend = false
                    sendPassword = ""
                    send(pw)
                }, enabled = sendPassword.length >= 4) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = { askSend = false; sendPassword = "" }) { Text("Cancel") } }
        )
    }

    confirmIncoming?.let { text ->
        AlertDialog(
            onDismissRequest = { confirmIncoming = null },
            title = { Text("Use these settings?") },
            text = { Text("This replaces the services and settings on this device with the ones in the file.", fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { confirmIncoming = null; restore(text, null) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { confirmIncoming = null }) { Text("Cancel") } }
        )
    }

    if (askExport) {
        AlertDialog(
            onDismissRequest = { askExport = false },
            title = { Text("Protect it with a password?") },
            text = {
                Column {
                    Text("The backup holds your API keys and passwords. With a password it's encrypted, and you'll need the password to restore it.", fontSize = 14.sp)
                    OutlinedTextField(
                        exportPassword, { exportPassword = it }, label = { Text("Password (recommended)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    askExport = false
                    save.launch("rudder-backup-${java.time.LocalDate.now()}.json")
                }) { Text(if (exportPassword.isEmpty()) "Save without password" else "Save") }
            },
            dismissButton = { TextButton(onClick = { askExport = false; exportPassword = "" }) { Text("Cancel") } }
        )
    }

    importText?.let { text ->
        val problem = importError
        AlertDialog(
            onDismissRequest = { importText = null; importPassword = "" },
            title = { Text("Backup password") },
            text = {
                Column {
                    Text("Restoring replaces the services and settings on this device. Type the password the file was saved with.", fontSize = 14.sp)
                    OutlinedTextField(
                        importPassword, { importPassword = it; importError = null }, label = { Text("Password") }, singleLine = true,
                        isError = problem != null, supportingText = if (problem != null) { { Text(problem) } } else null,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    )
                }
            },
            confirmButton = { TextButton(onClick = { restore(text, importPassword) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { importText = null; importPassword = "" }) { Text("Cancel") } }
        )
    }
}


/** The tidy-up rules: what gets deleted after it's been watched, and the safety nets around it. */
@Composable
private fun TidySettings(nav: Nav, hasArr: Boolean, hasServer: Boolean, hasSeerr: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val T = com.wellsey.rudder.notify.Tidy
    val ok = hasArr && hasServer
    var on by remember { mutableStateOf(T.afterWatching(ctx)) }
    var idle by remember { mutableStateOf(T.unwatched(ctx)) }
    var idleDays by remember { mutableStateOf(T.unwatchedDays(ctx)) }
    var customIdle by remember { mutableStateOf(false) }
    var days by remember { mutableStateOf(T.days(ctx)) }
    var films by remember { mutableStateOf(T.films(ctx)) }
    var shows by remember { mutableStateOf(T.shows(ctx)) }
    var seerrOnly by remember { mutableStateOf(T.seerrOnly(ctx)) }
    var requester by remember { mutableStateOf(T.requester(ctx)) }
    var favs by remember { mutableStateOf(T.favourites(ctx)) }
    var clear by remember { mutableStateOf(T.clearSeerr(ctx)) }
    var warn by remember { mutableStateOf(T.warnDays(ctx)) }
    var custom by remember { mutableStateOf(false) }
    ToggleRow(
        "Tidy up after watching",
        if (ok) "Deletes films and shows a set time after they've been watched all the way through. You're warned first, with a Keep button"
        else "Needs Sonarr or Radarr, plus Jellyfin, Emby or Plex",
        on && ok, ok
    ) {
        on = it
        T.setEnabled(ctx, it)
    }
    if (on && ok) Column(Modifier.padding(start = 4.dp, top = 6.dp)) {
        Text("Delete after", color = Palette.Dim, fontSize = 13.sp)
        Row(Modifier.padding(top = 4.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 14, 30, 60, 90).forEach { d -> Pill("$d days", days == d) { days = d; T.setDays(ctx, d) } }
            Pill(if (days !in listOf(7, 14, 30, 60, 90)) "$days days" else "Custom…", days !in listOf(7, 14, 30, 60, 90)) { custom = true }
        }
    }
    Spacer(Modifier.height(10.dp))
    val idleOk = ok && hasSeerr
    ToggleRow(
        "Tidy up requests nobody watches",
        if (idleOk) "Deletes Seerr requests that haven't been started a while after they arrived. Anything someone's begun is left alone"
        else "Needs Seerr, Sonarr or Radarr, plus Jellyfin, Emby or Plex",
        idle && idleOk, idleOk
    ) {
        idle = it
        T.setUnwatched(ctx, it)
    }
    if (idle && idleOk) Column(Modifier.padding(start = 4.dp, top = 6.dp)) {
        Text("If not watched within", color = Palette.Dim, fontSize = 13.sp)
        val choices = listOf(30 to "1 month", 60 to "2 months", 90 to "3 months", 180 to "6 months", 365 to "A year")
        Row(Modifier.padding(top = 4.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (d, label) -> Pill(label, idleDays == d) { idleDays = d; T.setUnwatchedDays(ctx, d) } }
            val customOn = idleDays !in choices.map { it.first }
            Pill(if (customOn) "$idleDays days" else "Custom…", customOn) { customIdle = true }
        }
    }
    if (!((on && ok) || (idle && idleOk))) return
    Column(Modifier.padding(start = 4.dp, top = 10.dp)) {
        Text("Warn me", color = Palette.Dim, fontSize = 13.sp)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "A day before", 3 to "3 days before", 7 to "A week before").forEach { (d, label) -> Pill(label, warn == d) { warn = d; T.setWarnDays(ctx, d) } }
        }
    }
    Spacer(Modifier.height(10.dp))
    ToggleRow("Films", "Include films", films, true) { films = it; T.setFilms(ctx, it) }
    Spacer(Modifier.height(10.dp))
    ToggleRow("Shows", "Include shows (for the watched rule, every episode has to have been watched)", shows, true) { shows = it; T.setShows(ctx, it) }
    Spacer(Modifier.height(10.dp))
    ToggleRow(
        "Only Seerr requests",
        if (hasSeerr) "For the watched rule: leave alone anything that wasn't asked for through Seerr" else "Add Seerr to use this. Until then, everything counts",
        seerrOnly && hasSeerr, hasSeerr
    ) { seerrOnly = it; T.setSeerrOnly(ctx, it) }
    Spacer(Modifier.height(10.dp))
    ToggleRow(
        "Wait for the person who asked",
        "It's whoever requested it who has to watch it (or, for unwatched requests, start it). Works on Jellyfin and Emby, matched by name. On Plex, or if no name matches, anyone counts",
        requester && hasSeerr, hasSeerr
    ) { requester = it; T.setRequester(ctx, it) }
    Spacer(Modifier.height(10.dp))
    ToggleRow("Never delete favourites", "Anything someone has favourited on Jellyfin or Emby stays", favs, true) { favs = it; T.setFavourites(ctx, it) }
    Spacer(Modifier.height(10.dp))
    ToggleRow(
        "Let it be requested again",
        "Clears it in Seerr after deleting, so it doesn't show as available and can be asked for again",
        clear && hasSeerr, hasSeerr
    ) { clear = it; T.setClearSeerr(ctx, it) }
    Row(Modifier.padding(top = 6.dp)) {
        TextButton(onClick = { FreeSpacePick.view = "Tidy-up"; nav.open(Route.FreeSpace) }) { Text("See what would go") }
    }

    if (customIdle) {
        var text by remember { mutableStateOf(idleDays.toString()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { customIdle = false },
            title = { Text("Delete if not watched within") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    text, { v -> text = v.filter { it.isDigit() }.take(4) }, singleLine = true, suffix = { Text("days") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.coerceIn(1, 3650)?.let { idleDays = it; T.setUnwatchedDays(ctx, it) }
                    customIdle = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { customIdle = false }) { Text("Cancel") } }
        )
    }

    if (custom) {
        var text by remember { mutableStateOf(days.toString()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text("Delete after how many days?") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    text, { v -> text = v.filter { it.isDigit() }.take(4) }, singleLine = true, suffix = { Text("days") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toIntOrNull()?.coerceIn(1, 3650)?.let { days = it; T.setDays(ctx, it) }
                    custom = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { custom = false }) { Text("Cancel") } }
        )
    }
}


/** Settings' tabs. */
enum class STab(val label: String, val blurb: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val tint: Color, val finds: List<String>) {
    Services("Services", "Your apps, their addresses and keys", Icons.Rounded.Dns, Color(0xFF38BDF8),
        listOf("Add a service", "Address", "API key", "Sonarr", "Radarr", "Seerr", "qBittorrent", "Jellyfin", "Unraid", "Find services on Unraid", "Home and away address")),
    Alerts("Alerts", "What Rudder tells you about", Icons.Rounded.Notifications, Color(0xFFFB7185),
        listOf("Notifications", "New Seerr requests", "Ready to watch", "Downloads that need a hand", "Server problems", "Someone starts watching", "Evening summary")),
    Automation("Automation", "What Rudder sorts out for you in the background", Icons.Rounded.AutoMode, Color(0xFF34C759),
        listOf("Fix stuck imports for me", "Swap out dead downloads", "Tidy up", "Delete watched films", "Delete watched shows", "Never delete favourites")),
    Look("Look & lock", "Colours, and locking the app", Icons.Rounded.ColorLens, Color(0xFFA78BFA),
        listOf("Mode", "Dark", "Light", "Colour", "Tab bar", "Opening animation", "Lock", "Fingerprint", "Vibration", "Tablet layout", "Keep the screen on", "Dim at night")),
    Themes("Themes", "Change the whole look. Sensible or silly", Icons.Rounded.AutoAwesome, Color(0xFFFBBF24), listOf("Themes", "Skins", "Silly")),
    About("About", "Backups, updates and problem reports", Icons.Rounded.Info, Color(0xFF94A3B8),
        listOf("Backup", "Restore", "Check for updates", "Version", "Something's not right?", "Report a problem")),
}

/** Remembers the last Settings tab while the app's open. */
object SettingsTab { var last = STab.Services }


/** Tablet layout, keeping the screen on, and dimming it overnight. */
@Composable
private fun ScreenSettings() {
    val T = com.wellsey.rudder.ui.components.TabletPrefs
    val mode by T.mode.collectAsState()
    val keep by T.keepOn.collectAsState()
    val dim by T.dim.collectAsState()
    val from by T.dimFrom.collectAsState()
    val to by T.dimTo.collectAsState()
    fun hour(h: Int) = when { h == 0 -> "Midnight"; h == 12 -> "Noon"; h < 12 -> "${h}am"; else -> "${h - 12}pm" }
    Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
        Text("Tablet layout", color = Palette.Text, fontWeight = FontWeight.SemiBold)
        Text("A full-screen grid of service tiles on Home, each refreshing on its own timer.", color = Palette.Dim, fontSize = 13.sp)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "On tablets", "on" to "Always", "off" to "Never").forEach { (v, l) -> Pill(l, mode == v) { T.setMode(v) } }
        }
        Text("Keep the screen on", color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
        Text("Only while Rudder is open. Handy for a tablet on a stand.", color = Palette.Dim, fontSize = 13.sp)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("never" to "Never", "charging" to "While charging", "always" to "Always").forEach { (v, l) -> Pill(l, keep == v) { T.setKeepOn(v) } }
        }
        Spacer(Modifier.height(14.dp))
        ToggleRow("Dim at night", "Turns the brightness right down between the times below, while Rudder is open", dim, true) { T.setDim(it) }
        if (dim) {
            Text("From", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 4.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20, 21, 22, 23, 0, 1).forEach { h -> Pill(hour(h), from == h) { T.setDimFrom(h) } }
            }
            Text("Until", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 4.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 6, 7, 8, 9).forEach { h -> Pill(hour(h), to == h) { T.setDimTo(h) } }
            }
        }
    }
}
