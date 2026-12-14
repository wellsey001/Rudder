package com.wellsey.rudder.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What a shared link or bit of text points at. */
data class SharedRef(val tv: Boolean?, val tmdb: Int?, val imdb: String?, val title: String?) {
    companion object {
        fun parse(text: String): SharedRef {
            Regex("""tt\d{5,10}""").find(text)?.let { return SharedRef(null, null, it.value, null) }
            Regex("""themoviedb\.org/(movie|tv)/(\d+)""").find(text)?.let { m -> return SharedRef(m.groupValues[1] == "tv", m.groupValues[2].toInt(), null, null) }
            Regex("""letterboxd\.com/film/([a-z0-9-]+)""").find(text)?.let { m ->
                // Letterboxd's address is the film's name, sometimes with the year on the end.
                val slug = m.groupValues[1].replace(Regex("""-\d{4}$"""), "")
                return SharedRef(false, null, null, slug.replace('-', ' '))
            }
            Regex("""thetvdb\.com/series/([a-z0-9-]+)""").find(text)?.let { m -> return SharedRef(true, null, null, m.groupValues[1].replace('-', ' ')) }
            // Anything else: use the text itself (an app often shares "Title (2023) https://…").
            val plain = text.replace(Regex("""https?://\S+"""), "").replace(Regex("""\s+"""), " ").trim().take(80)
            return SharedRef(null, null, null, plain.ifBlank { null })
        }
    }
}

/** Shared from another app: finds the film or show, then add it to Sonarr/Radarr or request it in Seerr. */
@Composable
fun SharedScreen(vm: RudderViewModel, text: String, nav: Nav) {
    val ref = remember(text) { SharedRef.parse(text) }
    var found by remember { mutableStateOf<List<Media>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val seerr = remember { ServiceStore.services.value.firstOrNull { it.type == ServiceType.SEERR } }
    BackHandler { nav.back() }

    LaunchedEffect(text) {
        val services = ServiceStore.services.value
        val radarr = services.firstOrNull { it.type == ServiceType.RADARR }
        val sonarr = services.firstOrNull { it.type == ServiceType.SONARR }
        if (radarr == null && sonarr == null) { error = "Add Sonarr or Radarr in Settings first."; found = emptyList(); return@LaunchedEffect }
        found = coroutineScope {
            fun terms(tv: Boolean): List<String> = buildList {
                ref.imdb?.let { add("imdb:$it") }
                if (ref.tmdb != null && ref.tv == tv) add("tmdb:${ref.tmdb}")
                ref.title?.let { add(it) }
            }
            val jobs = buildList {
                if (radarr != null && ref.tv != true) add(async { terms(false).firstNotNullOfOrNull { t -> runCatching { ArrClient(radarr).lookup(t) }.getOrNull()?.takeIf { it.isNotEmpty() } }.orEmpty() })
                if (sonarr != null && ref.tv != false) add(async {
                    var list = terms(true).firstNotNullOfOrNull { t -> runCatching { ArrClient(sonarr).lookup(t) }.getOrNull()?.takeIf { it.isNotEmpty() } }.orEmpty()
                    // Older Sonarr can't look up TMDB ids: ask Seerr for the name instead.
                    if (list.isEmpty() && ref.tmdb != null && ref.tv == true && seerr != null) {
                        val name = runCatching { SeerrClient(seerr).byTmdb(true, ref.tmdb)?.title }.getOrNull()
                        if (name != null) list = runCatching { ArrClient(sonarr).lookup(name) }.getOrDefault(emptyList())
                    }
                    list
                })
            }
            // An exact id match is one result; a title search shows the best few.
            jobs.awaitAll().flatMap { if (ref.imdb != null || ref.tmdb != null) it.take(1) else it.take(4) }
        }
        if (found.isNullOrEmpty()) error = "Couldn't find anything for that. Try searching by name instead."
    }

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Text("Shared with Rudder", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(text.take(140), color = Palette.Faint, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 12.dp))
                if (found == null) CircularProgressIndicator(color = Palette.Accent)
                error?.let { Hint(it) }
                if (error != null && ref.title != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Pill("Search films", false) { nav.open(Route.Add(Kind.MOVIE, ref.title)) }
                    Pill("Search shows", false) { nav.open(Route.Add(Kind.TV, ref.title)) }
                }
            }
            items(found.orEmpty(), key = { "${it.kind}:${it.raw.optInt("tmdbId")}:${it.raw.optInt("tvdbId")}:${it.title}" }) { m ->
                val tv = m.kind == Kind.TV
                val inLibrary = vm.library.value.firstOrNull { l ->
                    l.kind == m.kind && ((m.raw.optInt("tmdbId") > 0 && l.raw.optInt("tmdbId") == m.raw.optInt("tmdbId")) || (tv && m.raw.optInt("tvdbId") > 0 && l.raw.optInt("tvdbId") == m.raw.optInt("tvdbId")))
                }
                Row(Modifier.padding(bottom = 10.dp).fillMaxWidth().glass().padding(12.dp), verticalAlignment = Alignment.Top) {
                    Poster(m.poster, Modifier.width(70.dp).height(105.dp))
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(if (m.year > 0) "${m.title} (${m.year})" else m.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(if (tv) "Show" else "Film", color = Palette.Dim, fontSize = 12.sp)
                        Text(m.overview, color = Palette.Faint, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (inLibrary != null) Pill("Open", true) { nav.open(Route.Detail(inLibrary.key)) }
                            else {
                                Pill(if (tv) "Add to Sonarr" else "Add to Radarr", true) { nav.open(Route.Add(m.kind, m.title)) }
                                val tmdb = m.raw.optInt("tmdbId")
                                if (seerr != null && tmdb > 0) Pill("Request", false) {
                                    scope.launch {
                                        runCatching { SeerrClient(seerr).byTmdb(tv, tmdb) }.getOrNull()?.let { nav.open(Route.SeerrItem(seerr.id, it)) }
                                            ?: run { error = "Seerr couldn't find it." }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
