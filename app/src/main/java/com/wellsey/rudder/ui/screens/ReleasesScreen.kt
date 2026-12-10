package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
    var releases by remember { mutableStateOf<List<Release>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sort by com.wellsey.rudder.ui.components.rememberEnumPref("releases.sort", ReleaseSort.Best)
    var showRejected by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Release?>(null) }
    var grabbed by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(r) {
        val c = vm.client(r.serviceId) ?: run {
            error = "That service no longer exists"
            return@LaunchedEffect
        }
        try {
            releases = c.releases(r.query)
        } catch (e: Exception) {
            error = Http.friendly(e)
        }
    }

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
                }
                error?.let { Hint(it) }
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
                }
            }
            items(shown, key = { it.guid + it.indexerId }) { rel ->
                ReleaseRow(rel, rel.guid in grabbed) {
                    // Releases Sonarr/Radarr would skip still ask first, with the reasons; the rest go after a few seconds to Undo.
                    if (rel.rejected) confirm = rel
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
            vm.act(r.serviceId, { err ->
                if (err == null) grabbed = grabbed + rel.guid
                Toast.makeText(ctx, err ?: "Sent to your download client", Toast.LENGTH_SHORT).show()
            }, refresh = false) { it.grab(rel) }
        }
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
