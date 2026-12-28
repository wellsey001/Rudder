package com.wellsey.rudder.ui.screens

import androidx.compose.runtime.collectAsState
import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import com.wellsey.rudder.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Release
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt

enum class ReleaseSort(val label: String) { Best("Best match"), Seeders("Seeders"), Size("Size"), Newest("Newest") }

fun List<Release>.sortedFor(sort: ReleaseSort): List<Release> = when (sort) {
    ReleaseSort.Best -> this
    ReleaseSort.Seeders -> sortedByDescending { it.seeders ?: -1 }
    ReleaseSort.Size -> sortedByDescending { it.size }
    ReleaseSort.Newest -> sortedBy { it.ageHours }
}

/** Pick an exact release from Sonarr's or Radarr's indexers instead of letting them choose. */
@Composable
fun ReleasesScreen(vm: RudderViewModel, r: Route.Releases, nav: Nav) {
    val ctx = LocalContext.current
    val searches by vm.releaseSearches.collectAsState()
    val state = searches["${r.serviceId}|${r.query}"]
    val releases = (state as? RudderViewModel.ReleaseSearch.Found)?.list
    val failed = state as? RudderViewModel.ReleaseSearch.Failed
    val error = failed?.error
    val app = com.wellsey.rudder.data.ServiceStore.get(r.serviceId)?.type?.label ?: "Sonarr"
    val services by vm.services.collectAsState()
    val prowlarr = services.firstOrNull { it.type == com.wellsey.rudder.data.ServiceType.PROWLARR }
    // How long it's been searching, and (from Prowlarr) which indexers are slowing it down.
    var elapsed by remember { mutableStateOf(0) }
    var slow by remember { mutableStateOf<List<Pair<String, Double>>>(emptyList()) }
    LaunchedEffect(state) {
        val running = state as? RudderViewModel.ReleaseSearch.Running ?: return@LaunchedEffect
        while (true) {
            elapsed = ((System.currentTimeMillis() - running.started) / 1000).toInt()
            kotlinx.coroutines.delay(1000)
        }
    }
    LaunchedEffect(prowlarr?.id) {
        prowlarr?.let { p -> slow = runCatching { com.wellsey.rudder.data.ProwlarrClient(p).slowest().filter { it.second >= 5 }.take(3) }.getOrDefault(emptyList()) }
    }
    fun letAppPick() {
        vm.cancelReleases(r.serviceId, r.query)
        vm.act(r.serviceId, { err -> Toast.makeText(ctx, err ?: "$app will pick the best one and download it", Toast.LENGTH_SHORT).show() }, refresh = false) { it.autoSearch(r.query) }
        nav.back()
    }
    var sort by com.wellsey.rudder.ui.components.rememberEnumPref("releases.sort", ReleaseSort.Best)
    var showRejected by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Release?>(null) }
    var grabbed by remember { mutableStateOf(setOf<String>()) }
    // What's already on disk, so a different version can replace it.
    var existing by remember { mutableStateOf<List<com.wellsey.rudder.data.ArrClient.ExistingFile>>(emptyList()) }
    var replacing by remember { mutableStateOf<Release?>(null) }
    LaunchedEffect(r.serviceId, r.query) {
        existing = runCatching { vm.client(r.serviceId)?.existingFiles(r.query) }.getOrNull().orEmpty()
    }
    fun send(rel: Release, delete: Boolean) {
        vm.act(r.serviceId, { err ->
            if (err == null) { grabbed = grabbed + rel.guid; if (delete) existing = emptyList() }
            Toast.makeText(ctx, err ?: if (delete) "Old version deleted. The new one is downloading." else "Sent to your download client", Toast.LENGTH_SHORT).show()
        }, refresh = delete) { c ->
            c.grab(rel)
            // Only delete once the new one has gone to the download client, so a failed grab never leaves you with nothing.
            if (delete) c.deleteExisting(r.query, existing)
        }
    }

    // Starts the search, or picks up one still running (or finished in the last 20 minutes).
    LaunchedEffect(r) { vm.searchReleases(r.serviceId, r.query) }

    val all = releases.orEmpty()
    val rejectedCount = all.count { it.rejected }
    val shown = remember(all, sort, showRejected) { all.filter { showRejected || !it.rejected }.sortedFor(sort) }

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)
        ) {
            item {
                IconButton(onClick = nav.back) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                ScreenTitle(r.title, r.subtitle)
                if (releases == null && error == null) {
                    com.wellsey.rudder.ui.components.HighSeasLoading()
                    Text(
                        if (elapsed < 20) "$app is asking each of your indexers. This usually takes under a minute."
                        else "Still searching · ${elapsed / 60}:${"%02d".format(elapsed % 60)}. $app waits for your slowest indexer before showing anything.",
                        color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)
                    )
                    if (elapsed >= 20 && slow.isNotEmpty()) Text(
                        "Slowest lately: " + slow.joinToString(", ") { "${it.first} (${it.second.toInt()}s)" } + ". Turning these off or lowering their timeout in Prowlarr speeds this up.",
                        color = Palette.Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                    Text("You can leave this page; the search carries on and the results will be here when you come back.", color = Palette.Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Let $app pick for me", false) { letAppPick() }
                        Pill("Stop", false) { vm.cancelReleases(r.serviceId, r.query); nav.back() }
                    }
                }
                error?.let { e ->
                    Hint(
                        if (failed?.timedOut == true) "The search took too long and was cut off. Away from home, some connections (like Cloudflare) give up after about 100 seconds; at home it can wait up to 5 minutes. Slow indexers in Prowlarr are the usual cause."
                        else e
                    )
                    Row(Modifier.padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Try again", true) { vm.searchReleases(r.serviceId, r.query, again = true) }
                        Pill("Let $app pick for me", false) { letAppPick() }
                    }
                }
                if (releases != null) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        items(ReleaseSort.entries) { s -> Pill(s.label, sort == s) { sort = s } }
                    }
                    Text(
                        "${all.size - rejectedCount} suitable" + if (rejectedCount > 0) " · $rejectedCount rejected" else "",
                        color = Palette.Dim, fontSize = 13.sp,
                    )
                    if (rejectedCount > 0) {
                        Text(
                            if (showRejected) "Hide rejected" else "Show rejected", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.press { showRejected = !showRejected }.padding(top = 4.dp, bottom = 10.dp)
                        )
                    } else Box(Modifier.padding(bottom = 10.dp))
                    if (all.isEmpty()) MascotEmpty(com.wellsey.rudder.data.ServiceType.PROWLARR, "Nothing on the horizon", "Your indexers may not have this yet. Try again later.")
                    Text(
                        "Search again", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.press { vm.searchReleases(r.serviceId, r.query, again = true) }.padding(vertical = 6.dp)
                    )
                }
            }
            items(shown, key = { it.guid + it.indexerId }) { rel ->
                ReleaseRow(rel, rel.guid in grabbed) {
                    // Releases Sonarr/Radarr would skip still ask first, with the reasons; the rest go after a few seconds to Undo.
                    if (rel.rejected) confirm = rel
                    else if (existing.isNotEmpty()) replacing = rel
                    else com.wellsey.rudder.ui.components.Undo.later("Downloading ${rel.title.take(40)}", emptySet(), done = { err ->
                        if (err == null) grabbed = grabbed + rel.guid
                        Toast.makeText(ctx, err ?: "Sent to your download client", Toast.LENGTH_SHORT).show()
                    }) {
                        try {
                            vm.client(r.serviceId)?.grab(rel)
                            com.wellsey.rudder.ui.components.Buzz.ok()
                            null
                        } catch (e: Exception) {
                            com.wellsey.rudder.ui.components.Buzz.error()
                            com.wellsey.rudder.data.Http.friendly(e)
                        }
                    }
                }
            }
        }
    }

    confirm?.let { rel ->
        GrabDialog(rel, onDismiss = { confirm = null }) {
            confirm = null
            if (existing.isNotEmpty()) replacing = rel else send(rel, delete = false)
        }
    }
    replacing?.let { rel ->
        AlertDialog(
            onDismissRequest = { replacing = null },
            title = { Text(if (existing.size == 1) "You already have this" else "You already have ${existing.size} of these") },
            text = {
                Column {
                    Text("Replace what's on your drive with this version?", fontSize = 14.sp)
                    Column(Modifier.padding(vertical = 10.dp).heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                        existing.forEach { f ->
                            Text(
                                listOf(f.quality, com.wellsey.rudder.util.Fmt.bytes(f.size)).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                            Text(f.name, fontSize = 11.sp, color = Palette.Faint, maxLines = 2)
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    Text("New: ${rel.quality.ifBlank { "?" }} · ${com.wellsey.rudder.util.Fmt.bytes(rel.size)}", fontSize = 13.sp, color = Palette.Accent, fontWeight = FontWeight.SemiBold)
                    Text(
                        "\"Delete and download\" removes the old ${if (existing.size == 1) "file" else "files"} as soon as the new one is on its way, so the two never sit side by side." +
                            " \"Keep until it's done\" leaves the old one until the new one arrives (if ${app} sees it as an upgrade it swaps them then).",
                        fontSize = 12.sp, color = Palette.Dim, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { replacing = null; send(rel, delete = true) }) { Text("Delete and download", color = Palette.Red) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { replacing = null }) { Text("Cancel") }
                    TextButton(onClick = { replacing = null; send(rel, delete = false) }) { Text("Keep until it's done") }
                }
            }
        )
    }
}

@Composable
fun GrabDialog(rel: Release, onDismiss: () -> Unit, onGrab: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download this release?") },
        text = {
            Column {
                Text(rel.title, fontSize = 14.sp)
                if (rel.rejected && rel.rejections.isNotEmpty()) {
                    Text(
                        "Normally skipped because: " + rel.rejections.joinToString("; "),
                        color = Palette.Red, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onGrab) { Text("Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun ReleaseRow(rel: Release, grabbed: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.press(onClick = onClick).fillMaxWidth().padding(bottom = 8.dp).glass().padding(14.dp)
            .alpha(if (rel.rejected) 0.6f else 1f)
    ) {
        Text(rel.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 3)
        val peers = rel.seeders?.let { s -> "▲ $s" + (rel.leechers?.let { " ▼ $it" } ?: "") }
        Text(
            listOfNotNull(
                rel.quality.ifBlank { null }, Fmt.bytes(rel.size), peers ?: rel.protocol.ifBlank { null }?.replaceFirstChar { it.uppercase() },
                ageText(rel.ageHours),
            ).joinToString(" · "),
            color = Palette.Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
        )
        Row(Modifier.padding(top = 2.dp)) {
            Text(
                listOfNotNull(rel.indexer.ifBlank { null }, rel.languages.ifBlank { null }, rel.score.takeIf { it != 0 }?.let { "score $it" }).joinToString(" · "),
                color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.weight(1f)
            )
            if (grabbed) Text("Sent", color = Palette.Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        if (rel.rejected && rel.rejections.isNotEmpty()) {
            Text(rel.rejections.first(), color = Palette.Red, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

private fun ageText(hours: Double): String? = when {
    hours <= 0 -> null
    hours < 1 -> "${(hours * 60).toInt()}m old"
    hours < 48 -> "${hours.toInt()}h old"
    hours < 24 * 60 -> "${(hours / 24).toInt()}d old"
    else -> "${(hours / 24 / 30).toInt()}mo old"
}
