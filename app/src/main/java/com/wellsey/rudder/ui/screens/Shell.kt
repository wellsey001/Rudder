package com.wellsey.rudder.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.MusicNote
import com.wellsey.rudder.ui.components.press
import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.SeerrMedia
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class Tab(val label: String, val icon: ImageVector, val needs: Set<ServiceType> = emptySet()) {
    Home("Home", Icons.Rounded.Home),
    ServerHub("Server", Icons.Rounded.Dns),
    Shows("TV Shows", Icons.Rounded.Tv, setOf(ServiceType.SONARR)),
    Films("Films", Icons.Rounded.Movie, setOf(ServiceType.RADARR)),
    Requests("Requests", Icons.Rounded.Inbox, setOf(ServiceType.SEERR)),
    More("More", Icons.Rounded.MoreHoriz),
    Downloads("Downloads", Icons.Rounded.Download),
    Calendar("Calendar", Icons.Rounded.CalendarMonth),
    Discover("Discover", Icons.Rounded.Explore, setOf(ServiceType.SEERR)),
    Watch("Watch", Icons.Rounded.PlayCircle, setOf(ServiceType.JELLYFIN, ServiceType.EMBY, ServiceType.PLEX)),
    Indexers("Indexers", Icons.Rounded.TravelExplore, setOf(ServiceType.PROWLARR, ServiceType.JACKETT, ServiceType.NZBHYDRA)),
    Server("Server", Icons.Rounded.Dns),
    Music("Music", Icons.Rounded.MusicNote, setOf(ServiceType.LIDARR)),
    Subtitles("Subtitles", Icons.Rounded.Subtitles, setOf(ServiceType.BAZARR)),
    Books("Audiobooks", Icons.Rounded.Headphones, setOf(ServiceType.AUDIOBOOKSHELF)),
}

/** The five tabs in the bar. Each holds one or more pages (the [Tab]s): Library holds Shows, Films, Music and Books. */
enum class Section(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Library("Library", Icons.Rounded.VideoLibrary),
    Activity("Activity", Icons.Rounded.Download),
    Requests("Requests", Icons.Rounded.Inbox),
    Server("Server", Icons.Rounded.Dns),
}

fun sectionOf(t: Tab): Section = when (t) {
    Tab.Home, Tab.More -> Section.Home
    Tab.Shows, Tab.Films, Tab.Music, Tab.Books -> Section.Library
    Tab.Downloads, Tab.Watch, Tab.Calendar -> Section.Activity
    Tab.Requests, Tab.Discover -> Section.Requests
    Tab.ServerHub, Tab.Server, Tab.Indexers, Tab.Subtitles -> Section.Server
}

/** The pages a tab switches between at the top, with their short names; only those you have services for. */
fun pagesOf(sec: Section, types: Set<ServiceType>): List<Pair<Tab, String>> {
    fun has(t: Tab) = t.needs.isEmpty() || t.needs.any { it in types }
    return when (sec) {
        Section.Home -> listOf(Tab.Home to "Home")
        Section.Library -> listOf(Tab.Shows to "Shows", Tab.Films to "Films", Tab.Music to "Music", Tab.Books to "Books").filter { has(it.first) }
        Section.Activity -> listOf(Tab.Downloads to "Downloads", Tab.Watch to "Watching", Tab.Calendar to "Calendar").filter { has(it.first) }
        Section.Requests -> listOf(Tab.Requests to "Requests")
        Section.Server -> listOf(Tab.ServerHub to "Server")
    }
}

/** Which tabs sit in the bar, in what order. Home is always first and More always last. (Older layout; kept for settings backups.) */
object TabPrefs {
    const val MAX = 6
    private val DEFAULT = listOf(Tab.Home, Tab.Shows, Tab.Films, Tab.Requests, Tab.More)
    private var prefs: SharedPreferences? = null
    private val _bar = MutableStateFlow(DEFAULT)
    val bar: StateFlow<List<Tab>> = _bar

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("look", Context.MODE_PRIVATE)
        prefs = p
        // "tabs2": the new layout starts everyone on the new tabs.
        val saved = p.getString("tabs2", null)?.split(",")?.mapNotNull { n -> Tab.entries.firstOrNull { it.name == n } }
        _bar.value = saved?.let { clean(it) } ?: DEFAULT
    }

    fun reload(ctx: Context) {
        prefs = null
        init(ctx)
    }

    private fun clean(list: List<Tab>) =
        listOf(Tab.Home) + list.filter { it != Tab.Home && it != Tab.More }.distinct().take(MAX - 2) + Tab.More

    fun set(list: List<Tab>) {
        val c = clean(list)
        _bar.value = c
        prefs?.edit()?.putString("tabs2", c.joinToString(",") { it.name })?.apply()
    }

    /** Adds or removes a tab. False if the bar is already full. */
    fun toggle(t: Tab): Boolean {
        if (t == Tab.Home || t == Tab.More) return true
        val now = _bar.value
        if (t in now) set(now - t) else {
            if (now.size >= MAX) return false
            set(now.dropLast(1) + t)
        }
        return true
    }

    fun move(t: Tab, by: Int) {
        val l = _bar.value.toMutableList()
        val i = l.indexOf(t)
        val j = i + by
        if (i <= 0 || i >= l.size - 1 || j <= 0 || j >= l.size - 1) return
        l.removeAt(i)
        l.add(j, t)
        set(l)
    }
}

/** Screens that slide over the tabs. */
sealed interface Route {
    data class Detail(val key: String) : Route
    data class Add(val kind: Kind, val query: String = "") : Route
    /** Something shared into Rudder from another app (a link or a title). */
    data class Shared(val text: String) : Route
    /** Match the files in a download to a show/film, episodes, quality and language by hand, then import. */
    data class ManualImport(val serviceId: String, val downloadId: String, val title: String, val folder: String = "") : Route
    data class EditService(val id: String?) : Route
    data object Settings : Route
    data class Season(val key: String, val season: Int) : Route
    /** An interactive search: [query] is the *arr release query, e.g. "movieId=4". */
    data class Releases(val serviceId: String, val query: String, val title: String, val subtitle: String) : Route
    data class SeerrItem(val serviceId: String, val media: SeerrMedia) : Route
    data object Search : Route
    /** Why imports are slow or stuck, across Sonarr, Radarr and Lidarr. */
    data object ImportCheck : Route
    /** The private log of things that went wrong, to copy as a report. */
    data object Problems : Route
    /** Suggestions for what to delete to make room. */
    data object FreeSpace : Route
    /** Files, compose stacks, shares and tools for the Unraid server. */
    data class Manage(val tab: String = "Files") : Route
}

/** A request from outside (e.g. a notification) to show a tab. [id] makes repeats count. */
data class OpenTab(val name: String, val id: Long = System.nanoTime(), val route: Route? = null)

/** One line explaining each page, shown the first time you open it. */
private fun hintFor(t: Tab): String? = when (t) {
    Tab.Shows -> "Your shows. Long-press a poster for quick actions like searching or turning auto-download on or off."
    Tab.Films -> "Your films. Long-press a poster to search for it, play it or change auto-download."
    Tab.Music -> "Your artists from Lidarr. Tap one to see its albums, or long-press for quick actions."
    Tab.Books -> "What you're listening to in Audiobookshelf, and your libraries."
    Tab.Downloads -> "Everything downloading, in one place. Swipe a download to pause or remove it, and long-press for more."
    Tab.Watch -> "Who's watching right now, and what to carry on with."
    Tab.Calendar -> "New episodes, films and albums coming up. Tap a day to see what's on it."
    Tab.Requests -> "What people have asked for. Approve or decline here, or long-press a request."
    Tab.ServerHub -> "Everything that looks after your server. Tap a card to open it; Back brings you here."
    Tab.Indexers -> "Indexers are the sites your apps search for downloads. This shows which are working, and lets you search them all."
    Tab.Subtitles -> "Subtitles Bazarr is still looking for. Tap one to search again."
    else -> null
}

/** The app's [Nav], for screens deep inside a tab that aren't handed one. */
val LocalNav = androidx.compose.runtime.staticCompositionLocalOf<Nav?> { null }

/** What screens use to open other screens. */
class Nav(val open: (Route) -> Unit, val back: () -> Unit, val tab: (Tab) -> Unit, val menu: () -> Unit = {})

@Composable
fun Shell(vm: RudderViewModel, openTab: OpenTab?) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val services by vm.services.collectAsState()
    val types = services.map { it.type }.toSet()
    // The bar: Library and Requests only when you have something for them.
    val sections = Section.entries.filter { sec ->
        when (sec) {
            Section.Library -> pagesOf(sec, types).isNotEmpty()
            Section.Requests -> ServiceType.SEERR in types
            else -> true
        }
    }
    // Each tab comes back to the page you last had open in it.
    val lastPage = remember { androidx.compose.runtime.mutableStateMapOf<Section, Tab>() }
    LaunchedEffect(tab) { lastPage[sectionOf(tab)] = tab }
    // Scroll positions and filters survive switching tabs.
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var stack by remember { mutableStateOf(listOf<Route>()) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // Goes up each time the services menu opens, so the mascots wave hello.
    var waves by remember { mutableIntStateOf(0) }
    LaunchedEffect(drawer.targetValue) { if (drawer.targetValue == DrawerValue.Open) waves++ }
    val nav = remember {
        Nav(
            open = { stack = stack + it },
            back = { stack = stack.dropLast(1) },
            tab = { tab = it },
            menu = { scope.launch { drawer.open() } },
        )
    }

    LaunchedEffect(openTab) {
        openTab?.let { o ->
            val name = if (o.name == "Library") Tab.Shows.name else o.name // older notifications
            Tab.entries.firstOrNull { it.name == name }?.let { tab = it; stack = emptyList() }
            o.route?.let { r -> stack = listOf(r) }
        }
    }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && stack.isNotEmpty()) { stack = stack.dropLast(1) }
    // A page inside Server goes back to Server's overview; every other tab goes back to Home.
    BackHandler(enabled = !drawer.isOpen && stack.isEmpty() && tab != Tab.Home) {
        tab = if (sectionOf(tab) == Section.Server && tab != Tab.ServerHub) Tab.ServerHub else Tab.Home
    }

    Box(Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = drawer.isOpen,
            scrimColor = Color.Black.copy(alpha = 0.55f),
            drawerContent = {
                ServicesDrawer(
                    vm, waves,
                    onPick = { t -> tab = t; scope.launch { drawer.close() } },
                    onOpen = { r -> stack = stack + r; scope.launch { drawer.close() } },
                    onClose = { scope.launch { drawer.close() } },
                )
            },
        ) {
            GlassBackground {
                AnimatedContent(tab, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) }, label = "tabs") { t ->
                    val sec = sectionOf(t)
                    val pages = pagesOf(sec, types)
                    val switch = com.wellsey.rudder.ui.components.SectionSwitchInfo(
                        pages.map { (p, label) -> label to (p == t) },
                        onPick = { i -> tab = pages[i].first },
                        back = if (sec == Section.Server && t != Tab.ServerHub) ({ tab = Tab.ServerHub }) else null,
                        backLabel = "Server",
                    )
                    saved.SaveableStateProvider(t.name) {
                        androidx.compose.runtime.CompositionLocalProvider(com.wellsey.rudder.ui.components.LocalSectionSwitch provides switch, LocalNav provides nav,
                            com.wellsey.rudder.ui.components.LocalOpenSearch provides { nav.open(Route.Search) },
                            com.wellsey.rudder.ui.components.LocalPageHint provides hintFor(t)?.let { com.wellsey.rudder.ui.components.PageHint(t.name, it) }) {
                            TabFrame(vm, t) {
                                when (t) {
                                    Tab.Home -> if (tabletLayout()) TabletHome(vm, nav) else HomeScreen(vm, nav)
                                    Tab.ServerHub -> ServerHub(vm, nav)
                                    Tab.Shows -> LibraryScreen(vm, nav, Kind.TV)
                                    Tab.Films -> LibraryScreen(vm, nav, Kind.MOVIE)
                                    Tab.Requests -> RequestsScreen(vm, nav)
                                    Tab.More -> MoreScreen(vm, nav)
                                    Tab.Downloads -> DownloadsScreen(vm)
                                    Tab.Calendar -> MonthCalendarScreen(vm, nav)
                                    Tab.Discover -> DiscoverPage(vm, nav) { tab = Tab.Requests }
                                    Tab.Server -> ServerScreen(vm)
                                    Tab.Watch -> WatchTab(vm)
                                    Tab.Indexers -> IndexersTab(vm)
                                    Tab.Music -> MusicScreen(vm, nav)
                                    Tab.Subtitles -> SubtitlesScreen(vm)
                                    Tab.Books -> BooksScreen(vm)
                                }
                            }
                        }
                    }
                }
                // Tablet full screen: Home takes the whole display, with no tab bar or system bars.
                val fullPref by com.wellsey.rudder.ui.components.TabletPrefs.fullscreen.collectAsState()
                val full = fullPref && tab == Tab.Home && tabletLayout()
                val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
                LaunchedEffect(full) {
                    val w = activity?.window ?: return@LaunchedEffect
                    val c = androidx.core.view.WindowCompat.getInsetsController(w, w.decorView)
                    if (full) {
                        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    } else c.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                }
                androidx.activity.compose.BackHandler(enabled = full) { com.wellsey.rudder.ui.components.TabletPrefs.setFullscreen(false) }
                com.wellsey.rudder.ui.components.UndoBar(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (full) 16.dp else 92.dp))
                if (!full) BottomBar(sections, sectionOf(tab), { sec ->
                    val current = sectionOf(tab)
                    tab = when {
                        // Tapping Server again goes back to its overview.
                        sec == current && sec == Section.Server -> Tab.ServerHub
                        sec == current -> tab
                        else -> lastPage[sec]?.takeIf { p -> pagesOf(sec, types).any { it.first == p } || sec == Section.Server || sec == Section.Requests }
                            ?: pagesOf(sec, types).firstOrNull()?.first ?: Tab.Home
                    }
                }, Modifier.align(Alignment.BottomCenter))
            }
        }

        AnimatedContent(
            targetState = stack.lastOrNull(),
            transitionSpec = { (slideInHorizontally { it } + fadeIn()) togetherWith (slideOutHorizontally { it } + fadeOut()) },
            label = "route",
            modifier = Modifier.fillMaxSize()
        ) { r ->
            when (r) {
                is Route.Detail -> DetailScreen(vm, r.key, nav)
                is Route.Add -> AddScreen(vm, r.kind, nav, r.query)
                is Route.Shared -> SharedScreen(vm, r.text, nav)
                is Route.ManualImport -> ManualImportScreen(vm, r, nav)
                is Route.EditService -> EditServiceScreen(vm, r.id, nav)
                Route.Settings -> SettingsScreen(vm, nav)
                is Route.Season -> SeasonScreen(vm, r.key, r.season, nav)
                is Route.Releases -> ReleasesScreen(vm, r, nav)
                is Route.SeerrItem -> SeerrItemScreen(vm, r.serviceId, r.media, nav)
                Route.Search -> SearchScreen(vm, nav)
                Route.ImportCheck -> ImportCheckScreen(vm, nav)
                Route.Problems -> ProblemsScreen(nav)
                Route.FreeSpace -> FreeSpaceScreen(vm, nav)
                is Route.Manage -> ManageScreen(vm, nav, r.tab)
                null -> Box(Modifier)
            }
        }
    }
}

/** A full-width bar where every tab shows its name. */
@Composable
private fun BottomBar(tabs: List<Section>, selected: Section, onSelect: (Section) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().background(Palette.Bar)) {
        HorizontalDivider(color = Palette.Wash.copy(alpha = 0.10f))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp)) {
            tabs.forEach { t ->
                val on = t == selected
                val fg by animateColorAsState(if (on) Palette.Accent else Palette.Dim, label = "tf")
                Column(
                    Modifier.press { if (t != selected) com.wellsey.rudder.ui.components.Buzz.tick(); onSelect(t) }.semantics { contentDescription = t.label }.weight(1f).height(56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(t.icon, null, tint = fg, modifier = Modifier.size(24.dp))
                    Text(
                        t.label, color = fg, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Clip,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

/** Space at the bottom of scrolling screens so the tab bar doesn't cover the last item. */
val BottomBarSpace = 112.dp


/** Services each tab depends on, for its "can't reach" banner. */
private fun servicesFor(t: Tab): Set<ServiceType> = when (t) {
    Tab.Shows -> setOf(ServiceType.SONARR)
    Tab.Films -> setOf(ServiceType.RADARR)
    Tab.Requests, Tab.Discover -> setOf(ServiceType.SEERR)
    Tab.Downloads -> setOf(ServiceType.QBITTORRENT, ServiceType.TRANSMISSION, ServiceType.DELUGE, ServiceType.SABNZBD, ServiceType.NZBGET, ServiceType.SONARR, ServiceType.RADARR)
    Tab.Calendar -> setOf(ServiceType.SONARR, ServiceType.RADARR)
    Tab.Watch -> setOf(ServiceType.JELLYFIN, ServiceType.EMBY, ServiceType.PLEX)
    Tab.Indexers -> setOf(ServiceType.PROWLARR, ServiceType.JACKETT, ServiceType.NZBHYDRA)
    Tab.Server -> setOf(ServiceType.UNRAID, ServiceType.JELLYSTAT, ServiceType.TAUTULLI, ServiceType.TDARR, ServiceType.UPTIME_KUMA, ServiceType.PORTAINER)
    Tab.Music -> setOf(ServiceType.LIDARR)
    Tab.Subtitles -> setOf(ServiceType.BAZARR)
    Tab.Books -> setOf(ServiceType.AUDIOBOOKSHELF)
    Tab.Home, Tab.More, Tab.ServerHub -> emptySet()
}

/** Pull to refresh, "updated" time and offline banners for every tab (Home has its own). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TabFrame(vm: RudderViewModel, t: Tab, content: @Composable () -> Unit) {
    if (t == Tab.Home || t == Tab.More) {
        content()
        return
    }
    val services by vm.services.collectAsState()
    val status by vm.status.collectAsState()
    val updated by vm.updatedAt.collectAsState()
    val loading by vm.loading.collectAsState()
    val types = servicesFor(t)
    val offline = services.filter { it.type in types && status[it.id]?.online == false }
        .map { com.wellsey.rudder.ui.components.OfflineService(it.name, status[it.id]?.error.orEmpty()) }
    val info = com.wellsey.rudder.ui.components.TabInfo(updated, offline) { vm.refreshAll() }
    androidx.compose.runtime.CompositionLocalProvider(com.wellsey.rudder.ui.components.LocalTabInfo provides info) {
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = loading, onRefresh = { com.wellsey.rudder.ui.components.Buzz.ok(); vm.refreshAll() }, modifier = Modifier.fillMaxSize()) {
            content()
        }
    }
}


/** Whether Home uses the tablet grid: your choice in Settings, or automatically on a tablet-sized screen. */
@Composable
fun tabletLayout(): Boolean {
    val mode by com.wellsey.rudder.ui.components.TabletPrefs.mode.collectAsState()
    return when (mode) {
        "on" -> true
        "off" -> false
        else -> androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
    }
}
