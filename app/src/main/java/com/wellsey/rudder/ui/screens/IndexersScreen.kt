package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import com.wellsey.rudder.ui.components.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.IndexerTest
import com.wellsey.rudder.data.ProwlarrClient
import com.wellsey.rudder.data.Release
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SearchField
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

/** Prowlarr: are your indexers healthy, and a search across all of them. */
@Composable
fun IndexersScreen(vm: RudderViewModel, switch: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val services by vm.services.collectAsState()
    val has = services.any { it.type == ServiceType.PROWLARR }
    val indexers by vm.indexers.collectAsState()
    val health by vm.health.collectAsState()
    val error by vm.prowlarrError.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Release>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var sort by com.wellsey.rudder.ui.components.rememberEnumPref("indexers.sort", ReleaseSort.Seeders)
    var confirm by remember { mutableStateOf<Release?>(null) }
    var grabbed by remember { mutableStateOf(setOf<String>()) }
    var testing by remember { mutableStateOf(false) }
    var tests by remember { mutableStateOf<Map<Int, IndexerTest>>(emptyMap()) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

    LaunchedEffect(has) { if (has) vm.refreshIndexers() }

    fun search() {
        val s = vm.prowlarrService() ?: return
        if (query.isBlank()) return
        focus.clearFocus()
        searching = true
        searchError = null
        scope.launch {
            try {
                results = ProwlarrClient(s).search(query.trim())
            } catch (e: Exception) {
                searchError = Http.friendly(e)
            }
            searching = false
        }
    }

    val list = indexers.orEmpty()
    val failing = list.count { it.troubled || (it.enabled && tests[it.id]?.ok == false) }
    var retesting by remember { mutableStateOf(setOf<Int>()) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            ScreenTitle(
                "Indexers",
                indexers?.let { "${it.count { i -> i.enabled }} on" + if (failing > 0) " · $failing having problems" else " · all working" }
            )
            switch()
            if (!has) {
                MascotEmpty(com.wellsey.rudder.data.ServiceType.PROWLARR, "Scout's waiting for a map", "Add Prowlarr in Settings to check your indexers and search all of them at once.")
                return@item
            }
            SearchField(
                query, {
                    query = it
                    if (it.isBlank()) results = null
                }, "Search every indexer", onSearch = { search() }
            )
            error?.let { Hint(it, Modifier.padding(top = 10.dp)) }
        }
        if (!has) return@LazyColumn

        // ---- Search results ----
        if (searching || results != null || searchError != null) {
            item {
                if (searching) com.wellsey.rudder.ui.components.HighSeasLoading()
                searchError?.let { Hint(it, Modifier.padding(top = 10.dp)) }
                results?.let { r ->
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) {
                        items(ReleaseSort.entries.filter { it != ReleaseSort.Best }) { s -> Pill(s.label, sort == s) { sort = s } }
                    }
                    Text("${r.size} results", color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
            items(results.orEmpty().sortedFor(sort), key = { "r" + it.guid + it.indexerId }) { rel ->
                ReleaseRow(rel, rel.guid in grabbed) { confirm = rel }
            }
            return@LazyColumn
        }

        // ---- Health ----
        if (health.isNotEmpty()) {
            item { SectionHeader("Prowlarr says") }
            items(health, key = { "h" + it.message }) { h ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(14.dp)) {
                    Box(Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape).background(if (h.error) Palette.Red else Palette.Amber))
                    Spacer(Modifier.width(10.dp))
                    Text(h.message, color = Palette.Text, fontSize = 14.sp)
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Your indexers", Modifier.weight(1f))
                Text(
                    if (testing) "Testing…" else "Test all", color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.press(enabled = !testing) {
                        testing = true
                        scope.launch {
                            val s = vm.prowlarrService()
                            try {
                                if (s != null) {
                                    val r = ProwlarrClient(s).testAll()
                                    tests = r.associateBy { it.id }
                                    val bad = r.count { !it.ok }
                                    toast(if (bad == 0) "Every indexer passed" else "$bad didn't pass")
                                }
                            } catch (e: Exception) {
                                toast(Http.friendly(e))
                            }
                            testing = false
                            vm.refreshIndexers()
                        }
                    }.padding(top = 12.dp)
                )
            }
            if (indexers == null && error == null) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Palette.Accent) }
            }
        }
        items(list, key = { "i" + it.id }) { ix ->
            val test = tests[ix.id]
            val (dot, note) = when {
                !ix.enabled -> Palette.Faint to "Turned off"
                test?.ok == false -> Palette.Red to (test?.problem ?: "Failed its test")
                ix.failing -> Palette.Red to "Paused after errors until ${ix.disabledTill?.let { Fmt.time(it) }}"
                test?.ok == true -> Palette.Green to "Passed just now"
                ix.troubled -> Palette.Amber to "Failing ${ix.failRate ?: (ix.failedGrabs * 100 / ix.grabs.coerceAtLeast(1))}% of ${if ((ix.failRate ?: 0) >= 25) "searches" else "grabs"}"
                else -> Palette.Green to "Working"
            }
            val extra = listOfNotNull(
                ix.failRate?.takeIf { it > 0 && !ix.troubled }?.let { "$it% of searches fail" },
                ix.lastFailure?.let { "last error ${Fmt.ago(it)}" }?.takeIf { ix.troubled || ix.failing },
            ).joinToString(" · ")
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).glass().padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(ix.name, color = Palette.Text, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${ix.protocol.replaceFirstChar { it.uppercase() }} · priority ${ix.priority} · $note",
                        color = if (dot == Palette.Red) Palette.Red else if (dot == Palette.Amber) Palette.Amber else Palette.Dim, fontSize = 12.sp, maxLines = 2
                    )
                    if (extra.isNotBlank()) Text(extra, color = Palette.Faint, fontSize = 12.sp)
                    if (ix.enabled && (ix.troubled || test?.ok == false)) Text(
                        if (ix.id in retesting) "Testing…" else "Test again",
                        color = Palette.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp).press(enabled = ix.id !in retesting) {
                            val s = vm.prowlarrService() ?: return@press
                            retesting = retesting + ix.id
                            scope.launch {
                                try {
                                    val problem = ProwlarrClient(s).testOne(ix)
                                    tests = tests + (ix.id to IndexerTest(ix.id, problem == null, problem))
                                    toast(problem?.let { "${ix.name}: $it" } ?: "${ix.name} passed")
                                } catch (e: Exception) {
                                    toast(Http.friendly(e))
                                }
                                retesting = retesting - ix.id
                                vm.refreshIndexers()
                            }
                        }
                    )
                }
                Switch(
                    checked = ix.enabled,
                    onCheckedChange = { on -> vm.prowlarrAct({ err -> if (err != null) toast(err) }) { it.setEnabled(ix, on) } },
                    colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, checkedBorderColor = Color.Transparent)
                )
            }
        }
    }

    confirm?.let { rel ->
        GrabDialog(rel, onDismiss = { confirm = null }) {
            confirm = null
            vm.prowlarrAct({ err ->
                if (err == null) grabbed = grabbed + rel.guid
                toast(err ?: "Sent to your download client")
            }, refresh = false) { it.grab(rel) }
        }
    }
}
