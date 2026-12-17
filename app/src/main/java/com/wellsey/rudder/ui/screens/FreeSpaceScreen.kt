package com.wellsey.rudder.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Space
import com.wellsey.rudder.data.SpaceItem
import com.wellsey.rudder.data.SpaceReport
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

/** Which list Free up space opens on (Settings' "See what would go" opens the tidy-up preview). */
object FreeSpacePick { var view = "Watched" }

/** Suggestions for what to delete to make room, with a few seconds to change your mind. */
@Composable
fun FreeSpaceScreen(vm: RudderViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val library by vm.library.collectAsState()
    var report by remember { mutableStateOf<SpaceReport?>(null) }
    var view by remember { mutableStateOf(FreeSpacePick.view.also { FreeSpacePick.view = "Watched" }) }
    var tidy by remember { mutableStateOf<List<SpaceItem>?>(null) }
    LaunchedEffect(view) {
        if (view == "Tidy-up" && tidy == null) tidy = runCatching {
            com.wellsey.rudder.notify.Tidy.candidates(ctx).map { c ->
                val due = c.dueAt?.let { at ->
                    val hrs = (at - System.currentTimeMillis()) / 3_600_000
                    when { hrs <= 0 -> "goes at the next check"; hrs < 24 -> "goes in ${hrs}h"; else -> "goes in ${hrs / 24} days" }
                } ?: "you'll be warned first"
                SpaceItem(c.media, listOfNotNull(c.reason.replaceFirstChar { it.uppercase() }, c.requesters.firstOrNull()?.let { "asked for by $it" }, due).joinToString(" · "), c.lastWatched)
            }
        }.getOrDefault(emptyList())
    }
    var asking by remember { mutableStateOf<SpaceItem?>(null) }
    var pending by remember { mutableStateOf<Set<String>>(emptySet()) } // waiting out the undo time
    var gone by remember { mutableStateOf<Set<String>>(emptySet()) }
    var kept by remember { mutableStateOf(com.wellsey.rudder.notify.Tidy.kept(ctx)) }
    val scope = rememberCoroutineScope()
    BackHandler { nav.back() }
    LaunchedEffect(library.size) { report = Space.scan(library) }

    fun deleteLater(item: SpaceItem) {
        val m = item.media
        pending = pending + m.key
        scope.launch {
            delay(6_000)
            if (m.key !in pending) return@launch // undone
            pending = pending - m.key
            val s = ServiceStore.get(m.serviceId) ?: return@launch
            runCatching { ArrClient(s).delete(m, deleteFiles = true) }
                .onSuccess { gone = gone + m.key; Buzz.ok(); vm.refreshLibrary() }
                .onFailure { Buzz.error(); Toast.makeText(ctx, Http.friendly(it), Toast.LENGTH_LONG).show() }
        }
    }

    GlassBackground(Modifier.blockTouches()) {
        val r = report
        val list = when (view) {
            "Watched" -> r?.watched
            "Biggest" -> r?.biggest
            "Twice" -> r?.duplicates
            "Tidy-up" -> tidy
            else -> r?.lowQuality
        }.orEmpty().filter { it.media.key !in gone }
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Text("Free up space", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (r == null) "Looking through your library…" else "${Fmt.bytes(list.sumOf { it.media.sizeOnDisk })} in ${list.size} item${if (list.size == 1) "" else "s"} here",
                    color = Palette.Dim, fontSize = 14.sp
                )
                Row(Modifier.padding(top = 12.dp, bottom = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Watched", "Tidy-up", "Biggest", "Twice", "Low quality").forEach { v ->
                        val n = when (v) { "Watched" -> r?.watched; "Tidy-up" -> tidy; "Biggest" -> r?.biggest; "Twice" -> r?.duplicates; else -> r?.lowQuality }?.size
                        Pill(if (n != null && v != "Biggest") "$v · $n" else v, view == v) { view = v }
                    }
                }
                val explain = when (view) {
                    "Watched" -> r?.watchedNote ?: "Films and whole shows already watched, the longest-ago first."
                    "Tidy-up" -> if (!com.wellsey.rudder.notify.Tidy.enabled(ctx)) "What your tidy-up rules would delete, if you turn them on in Settings." else if (tidy == null) "Checking your rules…" else "What your tidy-up rules will delete. Tap the bookmark to keep something."
                    "Biggest" -> "What takes the most room."
                    "Twice" -> "The same film or show kept in two apps (like a 1080p and a 4K copy)."
                    else -> "Films whose file is low resolution or below your quality target."
                }
                Text(explain, color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
                if (r != null && list.isEmpty()) Hint("Nothing to suggest here.")
            }
            items(list, key = { view + it.media.key }) { item ->
                val m = item.media
                val waiting = m.key in pending
                Row(
                    Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().press { nav.open(Route.Detail(m.key)) }.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(if (m.year > 0) "${m.title} (${m.year})" else m.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                Fmt.bytes(m.sizeOnDisk), if (m.kind == Kind.TV) "Show" else "Film", item.reason,
                                item.lastWatched?.let { "last played ${Fmt.ago(it)}" },
                                if (m.key in kept) "keeping" else com.wellsey.rudder.notify.Tidy.dueAt(ctx, m.key)?.let { "tidying up soon" },
                            ).joinToString(" · "),
                            color = Palette.Dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!waiting && (view == "Watched" || view == "Tidy-up")) IconButton(onClick = {
                        val keep = m.key !in kept
                        com.wellsey.rudder.notify.Tidy.setKept(ctx, m.key, keep)
                        kept = com.wellsey.rudder.notify.Tidy.kept(ctx)
                        if (keep) tidy = tidy?.filter { it.media.key != m.key }
                        Toast.makeText(ctx, if (keep) "Keeping ${m.title}: tidy-up rules will leave it alone" else "${m.title} can be tidied up again", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(
                            if (m.key in kept) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            if (m.key in kept) "Kept" else "Keep", tint = if (m.key in kept) Palette.Accent else Palette.Faint
                        )
                    }
                    if (waiting) TextButton(onClick = { pending = pending - m.key }) { Text("Undo", color = Palette.Accent) }
                    else IconButton(onClick = { asking = item }) { Icon(Icons.Rounded.Delete, "Delete", tint = Palette.Red) }
                }
            }
        }
    }

    asking?.let { item ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text("Delete ${item.media.title}?" + (com.wellsey.rudder.ui.theme.Say.delete()?.let { "\n$it" } ?: "")) },
            text = {
                Text(
                    "Removes it from ${ServiceStore.get(item.media.serviceId)?.name ?: "Sonarr/Radarr"} and deletes its files (${Fmt.bytes(item.media.sizeOnDisk)}) from your server. You'll have a few seconds to undo.",
                    color = Palette.Dim
                )
            },
            confirmButton = { TextButton(onClick = { asking = null; deleteLater(item) }) { Text("Delete", color = Palette.Red) } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Cancel") } }
        )
    }
}
