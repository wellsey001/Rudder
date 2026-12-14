package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SearchField
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import kotlinx.coroutines.delay

@Composable
fun AddScreen(vm: RudderViewModel, kind: Kind, nav: Nav, initial: String = "") {
    val services = vm.servicesFor(kind)
    var serviceId by remember { mutableStateOf(services.firstOrNull()?.id) }
    var query by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<Media>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<Media?>(null) }

    LaunchedEffect(query, serviceId) {
        val id = serviceId ?: return@LaunchedEffect
        if (query.trim().length < 2) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(450)
        searching = true
        error = null
        results = try {
            vm.client(id)?.lookup(query.trim()) ?: emptyList()
        } catch (e: Exception) {
            error = Http.friendly(e)
            emptyList()
        }
        searching = false
    }

    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = nav.back, modifier = Modifier.padding(top = 4.dp)) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                ScreenTitle(if (kind == Kind.TV) "Add a show" else "Add a film")
                if (services.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        services.forEach { s -> Pill(s.name, s.id == serviceId) { serviceId = s.id } }
                    }
                }
                SearchField(query, { query = it }, if (kind == Kind.TV) "Search for a show" else "Search for a film")
                if (searching) CircularProgressIndicator(Modifier.padding(top = 16.dp), color = Palette.Accent)
                error?.let { Hint(it, Modifier.padding(top = 12.dp)) }
                Spacer(Modifier.height(12.dp))
            }
            items(results) { m ->
                Row(
                    Modifier.press { if (m.inLibrary) nav.open(Route.Detail(m.key)) else picked = m }.fillMaxWidth().padding(bottom = 10.dp).glass()
                        .padding(10.dp)
                ) {
                    Poster(m.poster, Modifier.width(64.dp).height(96.dp), corner = 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(m.year.takeIf { it > 0 }?.toString(), m.subtitle.ifBlank { null }).joinToString(" · "),
                            color = Palette.Dim, fontSize = 13.sp
                        )
                        if (m.inLibrary) Text("In your library", color = Palette.Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        else Text(m.overview, color = Palette.Faint, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    val p = picked
    val sid = serviceId
    if (p != null && sid != null) AddDialog(vm, sid, p, onDone = { added ->
        picked = null
        if (added) nav.back()
    })
}

private val MONITOR_OPTIONS = listOf(
    "all" to "All episodes",
    "future" to "Future episodes",
    "missing" to "Missing episodes",
    "firstSeason" to "First season",
    "none" to "None",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDialog(vm: RudderViewModel, serviceId: String, m: Media, onDone: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var profiles by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var profile by remember { mutableStateOf<Int?>(null) }
    var folder by remember { mutableStateOf<String?>(null) }
    var monitor by remember { mutableStateOf("all") }
    var searchNow by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    LaunchedEffect(serviceId) {
        try {
            val c = vm.client(serviceId) ?: return@LaunchedEffect
            profiles = c.qualityProfiles()
            folders = c.rootFolders()
            profile = profiles.firstOrNull()?.first
            folder = folders.firstOrNull()
        } catch (e: Exception) {
            loadError = Http.friendly(e)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!adding) onDone(false) },
        title = { Text("Add ${m.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                loadError?.let { Text(it, color = Palette.Red) }
                if (profiles.isEmpty() && loadError == null) CircularProgressIndicator(color = Palette.Accent)
                if (profiles.isNotEmpty()) {
                    Text("Quality", color = Palette.Dim, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        profiles.forEach { (id, name) -> Pill(name, profile == id) { profile = id } }
                    }
                }
                if (folders.size > 1) {
                    Text("Folder", color = Palette.Dim, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        folders.forEach { f -> Pill(f, folder == f) { folder = f } }
                    }
                }
                if (m.kind == Kind.TV) {
                    Text("Auto-download", color = Palette.Dim, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MONITOR_OPTIONS.forEach { (value, label) -> Pill(label, monitor == value) { monitor = value } }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.press { searchNow = !searchNow }.fillMaxWidth()) {
                    Text("Start searching straight away", color = Palette.Text, modifier = Modifier.weight(1f))
                    Switch(
                        checked = searchNow, onCheckedChange = { searchNow = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = Palette.Accent, checkedThumbColor = Palette.OnAccent, checkedBorderColor = Color.Transparent)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !adding && profile != null && folder != null,
                onClick = {
                    adding = true
                    vm.act(serviceId, { err ->
                        adding = false
                        Toast.makeText(ctx, err ?: "Added ${m.title}", Toast.LENGTH_SHORT).show()
                        if (err == null) onDone(true)
                    }) { it.add(m, profile!!, folder!!, monitor, searchNow) }
                }
            ) { Text(if (adding) "Adding…" else "Add") }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Cancel") } }
    )
}
