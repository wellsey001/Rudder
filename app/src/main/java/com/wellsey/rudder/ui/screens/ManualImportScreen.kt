package com.wellsey.rudder.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import com.wellsey.rudder.data.Episode
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.ImportFile
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Checkbox
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.TextButton
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** "S01E02", "S01E02E03", "S01E02-E03" or "1x02" in a file name → (season, episodes). */
private fun episodesInName(name: String): Pair<Int, List<Int>>? {
    Regex("""(?i)s(\d{1,2})[ ._-]?e(\d{1,3})((?:[ ._-]?-?e\d{1,3})*)""").find(name)?.let { m ->
        val more = Regex("""\d{1,3}""").findAll(m.groupValues[3]).map { it.value.toInt() }.toList()
        val first = m.groupValues[2].toInt()
        // "E02-E05" is a range; "E02E03" is a list.
        val eps = if (m.groupValues[3].contains('-') && more.size == 1 && more[0] > first) (first..more[0]).toList() else listOf(first) + more
        return m.groupValues[1].toInt() to eps
    }
    Regex("""(?i)\b(\d{1,2})x(\d{2,3})\b""").find(name)?.let { m -> return m.groupValues[1].toInt() to listOf(m.groupValues[2].toInt()) }
    return null
}

private fun qualityName(f: ImportFile) = f.quality?.optJSONObject("quality")?.optString("name").orEmpty()
private fun languageNames(f: ImportFile) = f.languages?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name") } }.orEmpty()

/**
 * Manual import for downloads Sonarr or Radarr can't sort out alone: pick files, then set the show or film,
 * episodes, quality and language for all of them at once, and import.
 */
@Composable
fun ManualImportScreen(vm: RudderViewModel, r: Route.ManualImport, nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val svc = remember(r.serviceId) { ServiceStore.get(r.serviceId) }
    val client = remember(svc) { svc?.let { ArrClient(it) } }
    val tv = svc?.type == com.wellsey.rudder.data.ServiceType.SONARR
    val library by vm.library.collectAsState()
    var files by remember { mutableStateOf<List<ImportFile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var picking by remember { mutableStateOf<String?>(null) } // "media", "quality", "language"
    var episodeFor by remember { mutableStateOf<ImportFile?>(null) }
    var qualities by remember { mutableStateOf<List<Pair<String, JSONObject>>>(emptyList()) }
    var languages by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val episodesCache = remember { HashMap<Int, List<Episode>>() }
    BackHandler { nav.back() }

    LaunchedEffect(r.downloadId) {
        val c = client ?: run { error = "That app isn't set up any more"; return@LaunchedEffect }
        try {
            val list = c.importCandidates(r.downloadId, r.folder)
            if (list.isEmpty()) error = "${svc?.name ?: "Sonarr/Radarr"} didn't find any video files there${if (r.folder.isNotBlank()) " (looked in ${r.folder})" else ""}."
            files = list
            selected = list.map { it.path }.toSet()
        } catch (e: Exception) {
            error = Http.friendly(e)
        }
        runCatching { qualities = c.qualities() }
        runCatching { languages = c.languages() }
    }

    fun update(paths: Set<String>, change: (ImportFile) -> ImportFile) {
        files = files?.map { if (it.path in paths) change(it) else it }
    }

    suspend fun episodesOf(seriesId: Int): List<Episode> =
        episodesCache[seriesId] ?: (client?.episodes(seriesId).orEmpty()).also { episodesCache[seriesId] = it }

    /** Works out each selected file's episodes from its name. */
    fun matchEpisodes(paths: Set<String>) {
        scope.launch {
            var done = 0
            var missed = 0
            files?.filter { it.path in paths && it.mediaId > 0 }?.forEach { f ->
                val eps = runCatching { episodesOf(f.mediaId) }.getOrDefault(emptyList())
                val found = episodesInName(f.name)?.let { (season, nums) -> nums.mapNotNull { n -> eps.firstOrNull { it.season == season && it.number == n } } }.orEmpty()
                if (found.isEmpty()) missed++ else {
                    done++
                    update(setOf(f.path)) { it.copy(episodeIds = found.map { e -> e.id }, episodes = found.joinToString(", ") { e -> "S%02dE%02d".format(e.season, e.number) }) }
                }
            }
            Toast.makeText(ctx, "Matched $done${if (missed > 0) ", couldn't tell for $missed" else ""}", Toast.LENGTH_SHORT).show()
        }
    }

    GlassBackground(Modifier.blockTouches()) {
        val list = files.orEmpty()
        val chosen = list.filter { it.path in selected }
        val ready = chosen.filter { it.matched }
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f).statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)) {
                item {
                    IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                    Text("Match by hand", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(r.title, color = Palette.Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (files == null && error == null) Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Palette.Accent) }
                    error?.let { Hint(it, Modifier.padding(top = 10.dp)) }
                    if (list.isNotEmpty()) {
                        Text(
                            "Tick the files to change, then set them all at once. ${chosen.size} ticked · ${ready.size} ready to import.",
                            color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp)
                        )
                        Row(Modifier.padding(top = 10.dp, bottom = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill(if (chosen.size == list.size) "Untick all" else "Tick all", false) { selected = if (chosen.size == list.size) emptySet() else list.map { it.path }.toSet() }
                            Pill(if (tv) "Set show…" else "Set film…", false) { if (chosen.isNotEmpty()) picking = "media" }
                            if (tv) Pill("Episodes from names", false) { if (chosen.isNotEmpty()) matchEpisodes(selected) }
                            Pill("Set quality…", false) { if (chosen.isNotEmpty()) picking = "quality" }
                            Pill("Set language…", false) { if (chosen.isNotEmpty()) picking = "language" }
                        }
                    }
                }
                items(list, key = { it.path }) { f ->
                    val on = f.path in selected
                    Row(
                        Modifier.padding(bottom = 8.dp).fillMaxWidth().glass()
                            .press { selected = if (on) selected - f.path else selected + f.path }
                            .padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = on, onCheckedChange = { selected = if (it) selected + f.path else selected - f.path })
                        Column(Modifier.weight(1f)) {
                            Text(f.name, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (f.mediaId > 0) listOfNotNull(f.mediaTitle, f.episodes.ifBlank { if (tv) "which episode?" else null }).joinToString(" · ") else "Not matched yet",
                                color = if (f.matched) Palette.Green else Palette.Amber, fontSize = 12.sp
                            )
                            Text(
                                listOf(qualityName(f).ifBlank { "Quality unknown" }, languageNames(f).joinToString().ifBlank { "Language unknown" }).joinToString(" · "),
                                color = Palette.Faint, fontSize = 12.sp
                            )
                            f.rejections.firstOrNull()?.let { Text(it, color = Palette.Amber, fontSize = 11.sp, maxLines = 2) }
                            if (tv && f.mediaId > 0) Text(
                                "Choose episode", color = Palette.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 4.dp).press { episodeFor = f }
                            )
                        }
                    }
                }
            }
            if (list.isNotEmpty()) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.End) {
                Text(
                    if (busy) "Importing…" else "Import ${ready.size}",
                    color = Palette.OnAccent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.press(enabled = ready.isNotEmpty() && !busy) {
                        val c = client ?: return@press
                        busy = true
                        scope.launch {
                            try {
                                c.manualImport(ready)
                                Toast.makeText(ctx, "Importing ${ready.size} ${if (ready.size == 1) "file" else "files"}", Toast.LENGTH_SHORT).show()
                                vm.refreshQueue()
                                nav.back()
                            } catch (e: Exception) {
                                Toast.makeText(ctx, Http.friendly(e), Toast.LENGTH_LONG).show()
                            }
                            busy = false
                        }
                    }.then(if (ready.isNotEmpty()) Modifier.glass(RoundedCornerShape(50), Palette.Accent) else Modifier.glass(RoundedCornerShape(50))).padding(horizontal = 22.dp, vertical = 13.dp)
                )
            }
        }
    }

    when (picking) {
        "media" -> {
            var q by remember { mutableStateOf("") }
            val mine = library.filter { it.serviceId == r.serviceId && (q.isBlank() || it.title.contains(q, true)) }.take(60)
            PickDialog(if (tv) "Which show?" else "Which film?", { picking = null }, search = q, onSearch = { q = it }) {
                if (mine.isEmpty()) Text("Nothing in your library matches. Add it first, then come back.", color = Palette.Dim, fontSize = 13.sp)
                mine.forEach { m: Media ->
                    PickRow(if (m.year > 0) "${m.title} (${m.year})" else m.title) {
                        update(selected) { it.copy(mediaId = m.id, mediaTitle = m.title, episodeIds = emptyList(), episodes = "") }
                        picking = null
                        if (tv) matchEpisodes(selected)
                    }
                }
            }
        }
        "quality" -> PickDialog("Quality for ${selected.size} files", { picking = null }) {
            qualities.forEach { (name, obj) ->
                PickRow(name) {
                    update(selected) { it.copy(quality = JSONObject(obj.toString())) }
                    picking = null
                }
            }
        }
        "language" -> PickDialog("Language for ${selected.size} files", { picking = null }) {
            languages.forEach { (id, name) ->
                PickRow(name) {
                    update(selected) { it.copy(languages = JSONArray().put(JSONObject().put("id", id).put("name", name))) }
                    picking = null
                }
            }
        }
    }

    episodeFor?.let { f ->
        var eps by remember { mutableStateOf<List<Episode>?>(null) }
        var season by remember { mutableStateOf<Int?>(episodesInName(f.name)?.first) }
        LaunchedEffect(f.mediaId) { eps = runCatching { episodesOf(f.mediaId) }.getOrDefault(emptyList()) }
        PickDialog("Which episode?", { episodeFor = null }) {
            val all = eps
            if (all == null) Text("Loading episodes…", color = Palette.Dim)
            else {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    all.map { it.season }.distinct().sorted().forEach { s -> Pill(if (s == 0) "Specials" else "S$s", season == s) { season = s } }
                }
                all.filter { season == null || it.season == season }.forEach { e ->
                    val picked = e.id in f.episodeIds
                    PickRow("${if (picked) "✓ " else ""}S%02dE%02d · %s".format(e.season, e.number, e.title)) {
                        // Tap more than one for a double episode.
                        val ids = if (picked) f.episodeIds - e.id else f.episodeIds + e.id
                        val chosenEps = all.filter { it.id in ids }
                        val nf = f.copy(episodeIds = ids, episodes = chosenEps.joinToString(", ") { x -> "S%02dE%02d".format(x.season, x.number) })
                        update(setOf(f.path)) { nf }
                        episodeFor = nf
                    }
                }
            }
        }
    }
}

@Composable
private fun PickDialog(title: String, onClose: () -> Unit, search: String? = null, onSearch: (String) -> Unit = {}, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column {
                if (search != null) OutlinedTextField(search, onSearch, singleLine = true, placeholder = { Text("Search") }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) { item { Column { content() } } }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } },
    )
}

@Composable
private fun PickRow(label: String, onClick: () -> Unit) {
    Text(label, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().press(onClick = onClick).padding(vertical = 10.dp))
}
