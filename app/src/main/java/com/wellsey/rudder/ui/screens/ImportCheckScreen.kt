package com.wellsey.rudder.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.ImportSetup
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass

private const val GUIDE = "https://trash-guides.info/File-and-Folder-Structure/How-to-set-up/Unraid/"

private enum class CheckLevel { Good, Info, Warn, Bad }

/** One thing the check found, and the fix for it if Rudder can make it. */
private data class Finding(val level: CheckLevel, val title: String, val text: String, val fix: String? = null, val guide: Boolean = false, val run: (suspend (ArrClient) -> Unit)? = null)

private fun findings(app: String, setup: ImportSetup?, health: List<Pair<String, String>>?): List<Finding> = buildList {
    if (setup == null) {
        add(Finding(CheckLevel.Bad, "Couldn't read $app's settings", "Check $app is reachable from Rudder, then try again."))
        return@buildList
    }
    when (setup.hardlinks) {
        false -> add(Finding(
            CheckLevel.Bad, "Hardlinks are off",
            "$app copies every finished download into your library instead of linking it, which can take minutes per file and doubles the space used while seeding.",
            fix = "Turn hardlinks on", run = { it.turnOnHardlinks() },
        ))
        true -> add(Finding(CheckLevel.Good, "Hardlinks are on", "$app links files instead of copying them, when it can."))
        null -> {}
    }
    if (setup.completedHandling == false) add(Finding(
        CheckLevel.Bad, "Finished downloads aren't imported automatically",
        "$app is set to leave finished downloads where they are. Turn on completed download handling so they move into your library.",
        fix = "Turn it on", run = { it.turnOnCompletedHandling() },
    ))
    when {
        setup.recent.isEmpty() -> add(Finding(CheckLevel.Info, "No recent imports to check", "Once $app imports something, this can tell whether it was moved instantly or copied."))
        setup.separateMounts -> {
            val (from, to) = setup.recent.first { (a, b) -> ImportSetup.topFolder(a) != ImportSetup.topFolder(b) }
            add(Finding(
                CheckLevel.Warn, "Downloads and your library are on separate paths",
                "$app sees downloads in /${ImportSetup.topFolder(from)} and your library in /${ImportSetup.topFolder(to)}. To it they're different drives, so every import is a full copy, which is the usual reason imports are slow or sit at Importing.\n\n" +
                    "The fix (in Unraid, not Rudder): give your download app and $app the same folder, e.g. /mnt/user/data → /data, with downloads in /data/torrents and media in /data/media. Then imports become instant moves.",
                guide = true,
            ))
        }
        else -> add(Finding(CheckLevel.Good, "Downloads and library share one path", "Imports can be instant moves or hardlinks (seen in /${ImportSetup.topFolder(setup.recent.first().first)})."))
    }
    if (setup.roots.isEmpty()) add(Finding(CheckLevel.Bad, "No library folder set", "Add a root folder in $app so it knows where to put imports."))
    health?.forEach { (type, msg) ->
        add(Finding(if (type.equals("error", true)) CheckLevel.Bad else CheckLevel.Warn, "$app says", msg))
    }
}

@Composable
fun ImportCheckScreen(vm: RudderViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val services by vm.services.collectAsState()
    val apps = services.filter { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR || it.type == ServiceType.LIDARR }
    var tick by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<Map<String, List<Finding>>?>(null) }
    BackHandler { nav.back() }
    LaunchedEffect(tick, apps.map { it.id }) {
        results = apps.associate { s ->
            val c = ArrClient(s)
            val setup = runCatching { c.importSetup() }.getOrNull()
            val health = runCatching { c.health() }.getOrNull()
            s.id to findings(s.name, setup, health)
        }
    }
    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Text("Import check", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Why finished downloads are slow or stuck getting into your media share.", color = Palette.Dim, fontSize = 15.sp)
                if (apps.isEmpty()) Hint("Add Sonarr, Radarr or Lidarr to check how they import.")
                if (results == null && apps.isNotEmpty()) Hint("Checking…")
            }
            apps.forEach { s ->
                val list = results?.get(s.id) ?: return@forEach
                item { SectionHeader(s.name) }
                items(list) { f -> FindingCard(vm, s, f) { tick++ } }
            }
            item {
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Check again", false) { results = null; tick++ }
                }
            }
        }
    }
}

@Composable
private fun FindingCard(vm: RudderViewModel, s: ServiceConfig, f: Finding, done: () -> Unit) {
    val ctx = LocalContext.current
    val (icon, tint) = when (f.level) {
        CheckLevel.Good -> Icons.Rounded.CheckCircle to Palette.Green
        CheckLevel.Info -> Icons.Rounded.Info to Palette.Dim
        CheckLevel.Warn -> Icons.Rounded.Warning to Palette.Amber
        CheckLevel.Bad -> Icons.Rounded.ErrorOutline to Palette.Red
    }
    Column(Modifier.padding(bottom = 10.dp).fillMaxWidth().glass().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            Text(f.title, color = Palette.Text, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
        }
        Text(f.text, color = Palette.Dim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 6.dp))
        if (f.fix != null || f.guide) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            f.run?.let { run ->
                Pill(f.fix ?: "Fix it", true) {
                    vm.act(s.id, { err -> Toast.makeText(ctx, err ?: "Done", Toast.LENGTH_SHORT).show(); if (err == null) done() }, refresh = false) { run(it) }
                }
            }
            if (f.guide) Pill("How to set it up", false) {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GUIDE))) }
            }
        }
    }
}
