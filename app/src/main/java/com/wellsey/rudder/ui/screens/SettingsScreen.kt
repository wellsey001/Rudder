package com.wellsey.rudder.ui.screens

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
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.wellsey.rudder.notify.InstantPush
import com.wellsey.rudder.notify.RequestAlerts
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: RudderViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val services by vm.services.collectAsState()
    val status by vm.status.collectAsState()
    val routes by Reach.routes.collectAsState()
    val mode by Looks.mode.collectAsState()
    val accent by Looks.accent.collectAsState()

    var alerts by remember { mutableStateOf(RequestAlerts.enabled(ctx)) }
    val hasSeerr = services.any { it.type == ServiceType.SEERR }

    GlassBackground(Modifier.blockTouches()) {
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)
    ) {
        item {
            IconButton(onClick = nav.back) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
            ScreenTitle("Settings")
        }
        item { SectionHeader("Services") }
        items(services, key = { it.id }) { s ->
            val st = status[s.id]
            val line = when {
                !s.type.ready -> "Saved · support coming in a later update"
                st == null -> "Checking…"
                st.online -> "${s.type.label} ${st.version} · ${if (routes[s.id]?.home == false) "using away address" else "using home address"}"
                else -> st.error ?: "Offline"
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().clickable { nav.open(Route.EditService(s.id)) }.padding(12.dp),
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
        item {
            Row(
                Modifier.fillMaxWidth().glass().clickable { nav.open(Route.EditService(null)) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Add, null, tint = Palette.Accent)
                Spacer(Modifier.width(10.dp))
                Text("Add a service", color = Palette.Accent, fontWeight = FontWeight.SemiBold)
            }
        }

        item { SectionHeader("Notifications") }
        item {
            Row(
                Modifier.fillMaxWidth().glass().clickable(enabled = hasSeerr) {
                    alerts = !alerts
                    RequestAlerts.setEnabled(ctx, alerts)
                }.padding(16.dp),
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

        if (hasSeerr) item { InstantCard(vm) }

        item { SectionHeader("Look") }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Text("Mode", color = Palette.Dim, fontSize = 13.sp)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Mode.entries.forEach { m -> Pill(m.label, mode == m) { Looks.setMode(m) } }
                }
                Text("Accent colour", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp))
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Accent.entries.forEach { a ->
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(Color(a.dark))
                                .border(if (a == accent) 3.dp else 0.dp, Palette.Text, CircleShape)
                                .clickable { Looks.setAccent(a) }
                        )
                    }
                }
            }
        }

        item { SectionHeader("About") }
        item {
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                Text("Rudder", color = Palette.Text, fontWeight = FontWeight.SemiBold)
                val version = try {
                    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
                } catch (e: Exception) {
                    null
                }
                Text("Version ${version ?: "?"} · Steer your self-hosted media", color = Palette.Dim, fontSize = 13.sp)
            }
        }
    }
    }
}

/** Add a new service, or edit / remove an existing one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditServiceScreen(vm: RudderViewModel, id: String?, nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = remember(id) { id?.let { ServiceStore.get(it) } }
    var type by remember { mutableStateOf(existing?.type) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var local by remember { mutableStateOf(existing?.localUrl ?: "") }
    var remote by remember { mutableStateOf(existing?.remoteUrl ?: "") }
    var key by remember { mutableStateOf(existing?.apiKey ?: "") }
    var user by remember { mutableStateOf(existing?.username ?: "") }
    var pass by remember { mutableStateOf(existing?.password ?: "") }
    var testing by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<String, String?>>>(emptyList()) }

    fun draft(t: ServiceType) = ServiceConfig(
        id = existing?.id ?: java.util.UUID.randomUUID().toString(),
        type = t, name = name.trim().ifBlank { t.label },
        localUrl = ServiceConfig.cleanUrl(local), remoteUrl = ServiceConfig.cleanUrl(remote),
        apiKey = key.trim(), username = user.trim(), password = pass,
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
                                Modifier.width(100.dp).glass().alpha(if (st.ready) 1f else 0.55f)
                                    .clickable {
                                        if (st.ready) {
                                            type = st
                                            if (name.isBlank()) name = st.label
                                        } else {
                                            Toast.makeText(ctx, "${st.label} support is coming in a later update", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    .padding(vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ServiceBadge(st)
                                Text(st.label, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                                if (!st.ready) Text("Coming soon", color = Palette.Faint, fontSize = 11.sp)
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
                        OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    } else {
                        OutlinedTextField(
                            key, { key = it }, label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text(t.keyHelp) }
                        )
                    }
                }
            }
            item {
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (testing) "Testing…" else "Test connection",
                        color = Palette.Text, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.glass(RoundedCornerShape(50)).clickable(enabled = !testing) {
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
                        }.padding(horizontal = 18.dp, vertical = 12.dp)
                    )
                    Text(
                        "Save", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.Accent).clickable {
                            val d = draft(t)
                            when {
                                d.localUrl.isBlank() && d.remoteUrl.isBlank() -> Toast.makeText(ctx, "Add a home or away address", Toast.LENGTH_SHORT).show()
                                !t.usesLogin && d.apiKey.isBlank() -> Toast.makeText(ctx, "Add the API key", Toast.LENGTH_SHORT).show()
                                else -> {
                                    ServiceStore.save(d)
                                    RequestAlerts.schedule(ctx)
                                    nav.back()
                                }
                            }
                        }.padding(horizontal = 24.dp, vertical = 12.dp)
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

/** Set up instant request notifications through ntfy (UnifiedPush). */
@Composable
private fun InstantCard(vm: RudderViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val endpoint by InstantPush.endpoint.collectAsState()
    val error by InstantPush.error.collectAsState()
    val connected by InstantPush.connected.collectAsState()
    var hasApp by remember { mutableStateOf(InstantPush.hasPushApp(ctx)) }
    var working by remember { mutableStateOf<String?>(null) }
    var replace by remember { mutableStateOf<Pair<String, String>?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { hasApp = InstantPush.hasPushApp(ctx) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()

    fun connect(serviceId: String, test: Boolean) {
        working = serviceId
        scope.launch {
            val err = InstantPush.connect(serviceId, test)
            working = null
            toast(err ?: if (test) "Test sent. A notification should arrive in a few seconds." else "Seerr will now notify Rudder instantly")
        }
    }

    /** Checks first whether Seerr's webhook is already used for something else. */
    fun tryConnect(serviceId: String) {
        val s = ServiceStore.get(serviceId) ?: return
        working = serviceId
        scope.launch {
            val current = try {
                com.wellsey.rudder.data.SeerrClient(s).webhookUrl()
            } catch (e: Exception) {
                null
            }
            working = null
            if (current != null && current != endpoint) replace = serviceId to current else connect(serviceId, false)
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp).glass().padding(16.dp)) {
        Text("Instant notifications", color = Palette.Text, fontWeight = FontWeight.SemiBold)
        when {
            !hasApp -> {
                Text(
                    "Get requests within seconds instead of every 15 minutes. Install the ntfy app, point it at your ntfy server " +
                        "(an Unraid Docker container) or ntfy.sh, then come back here.",
                    color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Get ntfy", true) {
                        try {
                            ctx.startActivity(
                                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://ntfy.sh/docs/subscribe/phone/"))
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            endpoint == null -> {
                Text(
                    "ntfy is installed. Turn this on and ntfy will give Rudder a push address.",
                    color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)
                )
                error?.let { Text(it, color = Palette.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)) }
                Row(Modifier.padding(top = 12.dp)) {
                    Pill("Turn on instant notifications", true) {
                        InstantPush.turnOn(ctx) { err -> if (err != null) toast(err) }
                    }
                }
            }
            else -> {
                Text("Push address", color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                Text(endpoint ?: "", color = Palette.Text, fontSize = 13.sp, maxLines = 2)
                vm.seerr().forEach { s ->
                    val on = s.id in connected
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, color = Palette.Text, fontWeight = FontWeight.Medium)
                            Text(
                                if (working == s.id) "Working…" else if (on) "Connected: requests arrive instantly" else "Not connected yet",
                                color = if (on) Palette.Green else Palette.Dim, fontSize = 13.sp
                            )
                        }
                        if (on) Pill("Test", false) { connect(s.id, true) } else Pill("Connect", true) { tryConnect(s.id) }
                    }
                }
                Row(Modifier.padding(top = 14.dp)) {
                    Text(
                        "Turn off", color = Palette.Red, fontSize = 13.sp,
                        modifier = Modifier.clickable { InstantPush.turnOff(ctx) }.padding(vertical = 4.dp)
                    )
                }
                Text(
                    "Connect sets up Seerr's webhook (Settings → Notifications → Webhook) for new and auto-approved requests. " +
                        "The 15-minute check keeps running as a backup.",
                    color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }

    replace?.let { (serviceId, current) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { replace = null },
            title = { Text("Replace Seerr's webhook?") },
            text = { Text("Seerr's webhook already sends to $current. Rudder needs to use it instead. Anything relying on the old webhook will stop getting updates.") },
            confirmButton = {
                TextButton(onClick = {
                    replace = null
                    connect(serviceId, false)
                }) { Text("Replace") }
            },
            dismissButton = { TextButton(onClick = { replace = null }) { Text("Cancel") } }
        )
    }
}
