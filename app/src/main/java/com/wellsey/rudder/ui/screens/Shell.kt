package com.wellsey.rudder.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.glass

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Library("Library", Icons.Rounded.GridView),
    Requests("Requests", Icons.Rounded.Inbox),
    Downloads("Downloads", Icons.Rounded.Download),
    Calendar("Calendar", Icons.Rounded.CalendarMonth),
    Server("Server", Icons.Rounded.Dns),
}

/** Screens that slide over the tabs. */
sealed interface Route {
    data class Detail(val key: String) : Route
    data class Add(val kind: Kind) : Route
    data class EditService(val id: String?) : Route
    data object Settings : Route
}

/** A request from outside (e.g. a notification) to show a tab. [id] makes repeats count. */
data class OpenTab(val name: String, val id: Long = System.nanoTime())

/** What screens use to open other screens. */
class Nav(val open: (Route) -> Unit, val back: () -> Unit, val tab: (Tab) -> Unit)

@Composable
fun Shell(vm: RudderViewModel, openTab: OpenTab?) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var stack by remember { mutableStateOf(listOf<Route>()) }
    val nav = remember { Nav(open = { stack = stack + it }, back = { stack = stack.dropLast(1) }, tab = { tab = it }) }

    LaunchedEffect(openTab) {
        openTab?.let { o -> Tab.entries.firstOrNull { it.name == o.name }?.let { tab = it; stack = emptyList() } }
    }
    BackHandler(enabled = stack.isNotEmpty()) { stack = stack.dropLast(1) }
    BackHandler(enabled = stack.isEmpty() && tab != Tab.Home) { tab = Tab.Home }

    GlassBackground {
        AnimatedContent(tab, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) }, label = "tabs") { t ->
            when (t) {
                Tab.Home -> HomeScreen(vm, nav)
                Tab.Library -> LibraryScreen(vm, nav)
                Tab.Requests -> RequestsScreen(vm)
                Tab.Downloads -> DownloadsScreen(vm)
                Tab.Calendar -> CalendarScreen(vm, nav)
                Tab.Server -> ServerScreen(vm)
            }
        }
        BottomBar(tab, { tab = it }, Modifier.align(Alignment.BottomCenter))

        AnimatedContent(
            targetState = stack.lastOrNull(),
            transitionSpec = { (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut()) },
            label = "route",
            modifier = Modifier.fillMaxSize()
        ) { r ->
            when (r) {
                is Route.Detail -> DetailScreen(vm, r.key, nav)
                is Route.Add -> AddScreen(vm, r.kind, nav)
                is Route.EditService -> EditServiceScreen(vm, r.id, nav)
                Route.Settings -> SettingsScreen(vm, nav)
                null -> Box(Modifier)
            }
        }
    }
}

@Composable
private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    Row(
        modifier.navigationBarsPadding().padding(bottom = 12.dp)
            .glass(RoundedCornerShape(32.dp), fill = Palette.Bar).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Tab.entries.forEach { t ->
            val on = t == selected
            val bg by animateColorAsState(if (on) Palette.Accent.copy(alpha = 0.16f) else Color.Transparent, label = "tb")
            val fg by animateColorAsState(if (on) Palette.Accent else Palette.Faint, label = "tf")
            // Only the selected tab shows its name, so six tabs fit comfortably.
            Row(
                Modifier.clip(RoundedCornerShape(26.dp)).background(bg).clickable { onSelect(t) }
                    .animateContentSize().padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(t.icon, t.label, tint = fg, modifier = Modifier.size(22.dp))
                if (on) Text(t.label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** Space at the bottom of scrolling screens so the tab bar doesn't cover the last item. */
val BottomBarSpace = 120.dp
