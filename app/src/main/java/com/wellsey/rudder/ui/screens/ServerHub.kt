package com.wellsey.rudder.ui.screens

import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.FolderOpen
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SectionHeader

/** Server's overview: a card for each tool that looks after your server. Each opens its page. */
@Composable
fun ServerHub(vm: RudderViewModel, nav: Nav) {
    val services by vm.services.collectAsState()
    val status by vm.status.collectAsState()
    LaunchedEffect(Unit) { vm.refreshSummaries() }
    val groups = listOf(
        "Your server" to listOf(ServiceType.UNRAID, ServiceType.PORTAINER, ServiceType.UPTIME_KUMA, ServiceType.TDARR),
        "Watch stats" to listOf(ServiceType.JELLYSTAT, ServiceType.TAUTULLI),
        "Finding things" to listOf(ServiceType.PROWLARR, ServiceType.JACKETT, ServiceType.NZBHYDRA, ServiceType.BAZARR),
    ).map { (title, types) -> title to services.filter { it.type in types }.sortedBy { types.indexOf(it.type) } }.filter { it.second.isNotEmpty() }
    val down = services.filter { s -> groups.any { g -> s in g.second } && status[s.id]?.online == false }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(top = 8.dp, bottom = BottomBarSpace)) {
        item {
            androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp)) {
                ScreenTitle(
                    "Server",
                    when {
                        groups.isEmpty() -> null
                        down.isEmpty() -> "Everything's running"
                        down.size == 1 -> com.wellsey.rudder.ui.theme.Say.offline(down[0].name) ?: "${down[0].name} can't be reached"
                        else -> "${down.size} services can't be reached"
                    }
                )
            }
            if (groups.isEmpty()) {
                androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp)) {
                    MascotEmpty(
                        ServiceType.UNRAID, "Nothing here yet",
                        "Add Unraid, Uptime Kuma, Portainer, Tdarr, Jellystat, Tautulli, Prowlarr, Jackett, NZBHydra2 or Bazarr in Settings to look after your server from here."
                    )
                }
            }
        }
        if (services.any { it.type == ServiceType.SONARR || it.type == ServiceType.RADARR }) item {
            androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                androidx.compose.foundation.layout.Row(
                    Modifier.press { nav.open(Route.FreeSpace) }.fillMaxWidth().glass().padding(16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text("Free up space", color = Palette.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("Watched films and shows, the biggest items, copies kept twice", color = Palette.Dim, fontSize = 13.sp)
                    }
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.CleaningServices, null, tint = Palette.Accent)
                }
            }
        }
        if (services.any { it.type == ServiceType.UNRAID }) item {
            androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                androidx.compose.foundation.layout.Row(
                    Modifier.press { nav.open(Route.Manage()) }.fillMaxWidth().glass().padding(16.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                        Text("Manage server", color = Palette.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        Text("Files, compose stacks, updates, shares, array, VMs, plugins and settings", color = Palette.Dim, fontSize = 13.sp)
                    }
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.FolderOpen, null, tint = Palette.Accent)
                }
                androidx.compose.foundation.layout.Row(
                    Modifier.padding(top = 8.dp).horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Files", "Compose", "Updates", "Shares", "Tools").forEach { t ->
                        com.wellsey.rudder.ui.components.Pill(t, false) { nav.open(Route.Manage(t)) }
                    }
                }
            }
        }
        groups.forEach { (title, list) ->
            item {
                androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp)) { SectionHeader(title) }
                androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 20.dp)) { ServiceCardsGrid(vm, nav, list) }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            Text("Tap a card to open it. Back returns here.", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
}
