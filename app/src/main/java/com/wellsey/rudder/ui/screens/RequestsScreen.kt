package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.pressLong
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.SeerrRequest
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt

private enum class ReqFilter(val label: String) { Pending("Waiting"), Approved("Approved"), All("All") }

@Composable
fun RequestsScreen(vm: RudderViewModel, nav: Nav) {
    var discover by rememberSaveable { mutableStateOf(false) }
    val pick by RequestsPick.discover.collectAsState()
    androidx.compose.runtime.LaunchedEffect(pick) {
        pick?.let { discover = it }
        RequestsPick.discover.value = null
    }
    if (discover) DiscoverPage(vm, nav) { discover = false } else RequestsList(vm, nav) { discover = true }
}

/** The Requests / Discover switch at the top of the tab. */
@Composable
fun RequestsSwitch(discover: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        Pill("Requests", !discover) { onChange(false) }
        Pill("Discover", discover) { onChange(true) }
    }
}

@Composable
private fun RequestsList(vm: RudderViewModel, nav: Nav, toDiscover: () -> Unit) {
    val ctx = LocalContext.current
    val requests by vm.requests.collectAsState()
    var filter by com.wellsey.rudder.ui.components.rememberEnumPref("requests.filter", ReqFilter.Pending)
    var busy by remember { mutableStateOf(setOf<String>()) }
    var quickR by remember { mutableStateOf<SeerrRequest?>(null) }
    val services by vm.services.collectAsState()
    val hasSeerr = services.any { it.type == com.wellsey.rudder.data.ServiceType.SEERR }
    val pending = requests.count { it.pending }
    val hiddenKeys by com.wellsey.rudder.ui.components.Undo.hidden.collectAsState()
    val shown = remember(requests, filter, hiddenKeys) {
        when (filter) {
            ReqFilter.Pending -> requests.filter { it.pending }
            ReqFilter.Approved -> requests.filter { it.status == 2 }
            ReqFilter.All -> requests
        }.filter { "req:" + it.key !in hiddenKeys }
    }

    LaunchedEffect(Unit) { vm.reloadRequests() }

    fun decide(r: SeerrRequest, approve: Boolean) {
        if (!approve) {
            // Declining waits a few seconds so a mis-tap can be undone.
            com.wellsey.rudder.ui.components.Undo.later("Declined ${r.title}", setOf("req:" + r.key), done = { err -> if (err != null) Toast.makeText(ctx, err, Toast.LENGTH_SHORT).show() }) {
                val svc = com.wellsey.rudder.data.ServiceStore.get(r.serviceId) ?: return@later null
                val err = runCatching { com.wellsey.rudder.data.SeerrClient(svc).decline(r.id) }.exceptionOrNull()?.let { com.wellsey.rudder.data.Http.friendly(it) }
                if (err == null) com.wellsey.rudder.ui.components.Buzz.ok() else com.wellsey.rudder.ui.components.Buzz.error()
                vm.reloadRequests()
                err
            }
            return
        }
        busy = busy + r.key
        vm.seerrAct(r.serviceId, { err ->
            busy = busy - r.key
            Toast.makeText(ctx, err ?: if (approve) "Approved ${r.title}" else "Declined ${r.title}", Toast.LENGTH_SHORT).show()
        }) { if (approve) it.approve(r.id) else it.decline(r.id) }
    }

    // Tapping a request opens it in your library, or Seerr's page for it if it isn't there yet.
    fun open(r: SeerrRequest) {
        val kind = if (r.tv) com.wellsey.rudder.data.Kind.TV else com.wellsey.rudder.data.Kind.MOVIE
        val inLibrary = vm.library.value.firstOrNull { l ->
            l.kind == kind && ((r.tmdbId > 0 && l.raw.optInt("tmdbId") == r.tmdbId) || (r.tv && r.tvdbId > 0 && l.raw.optInt("tvdbId") == r.tvdbId))
        }
        if (inLibrary != null) nav.open(Route.Detail(inLibrary.key))
        else nav.open(Route.SeerrItem(r.serviceId, com.wellsey.rudder.data.SeerrMedia(r.tmdbId, r.tv, r.title, r.year, r.poster, null, r.overview, r.mediaStatus, 0.0)))
    }

    quickR?.let { r ->
        com.wellsey.rudder.ui.components.QuickActions(r.title, "Asked for by ${r.requestedBy}", requestQuickActions(r, { ok -> decide(r, ok) }, null)) { quickR = null }
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            ScreenTitle("Requests", if (pending > 0) "$pending waiting for you" else "All sorted")
            if (!hasSeerr) {
                MascotEmpty(com.wellsey.rudder.data.ServiceType.SEERR, "No Seerr yet", "Add Seerr in Settings to see and approve requests here, and get a notification when someone asks for something.")
                return@item
            }
            RequestsSwitch(false) { if (it) toDiscover() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                ReqFilter.entries.forEach { f -> Pill(f.label, filter == f) { filter = f } }
            }
            if (shown.isEmpty()) MascotEmpty(com.wellsey.rudder.data.ServiceType.SEERR, if (filter == ReqFilter.Pending) "No requests waiting" else "No requests yet", if (filter == ReqFilter.Pending) "Nice. Twinkle will let you know when someone asks." else "When someone asks for something, it shows up here.")
        }
        items(shown, key = { it.key }) { r ->
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).pressLong(onLongClick = { quickR = r }) { open(r) }.glass().padding(12.dp)) {
                Row {
                    Poster(r.poster, Modifier.width(70.dp).height(105.dp), corner = 10.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                r.year.ifBlank { null }, if (r.tv) "TV" else "Film",
                                r.seasonsLabel.ifBlank { null }, if (r.is4k) "4K" else null
                            ).joinToString(" · "),
                            color = Palette.Dim, fontSize = 13.sp
                        )
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(22.dp).clip(CircleShape).background(Palette.Accent.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(r.requestedBy.take(1).uppercase(), color = Palette.Accent, fontWeight = FontWeight.Bold, style = com.wellsey.rudder.ui.components.centred(12.sp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("${r.requestedBy} · ${Fmt.ago(r.createdAt)}", color = Palette.Dim, fontSize = 13.sp, maxLines = 1)
                        }
                        val (colour, _) = statusColour(r)
                        Text(r.statusLabel, color = colour, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                if (r.pending) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val working = r.key in busy
                        Decision(Icons.Rounded.Close, "Decline", Palette.Wash.copy(alpha = 0.08f), Palette.Text, Modifier.weight(1f)) {
                            if (!working) decide(r, false)
                        }
                        Decision(Icons.Rounded.Check, if (working) "Working…" else "Approve", Palette.Accent, Palette.OnAccent, Modifier.weight(1f)) {
                            if (!working) decide(r, true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusColour(r: SeerrRequest): Pair<Color, Unit> = when {
    r.pending -> Palette.Amber to Unit
    r.status == 3 -> Palette.Red to Unit
    r.mediaStatus == 5 -> Palette.Green to Unit
    else -> Palette.Accent to Unit
}

@Composable
private fun Decision(icon: ImageVector, label: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.press(onClick = onClick).clip(RoundedCornerShape(50)).background(bg).padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontWeight = FontWeight.SemiBold)
    }
}
