package com.wellsey.rudder.ui

import kotlinx.coroutines.withContext
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.CalItem
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.data.QbitClient
import com.wellsey.rudder.data.QueueItem
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.SeerrRequest
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.data.Torrent
import com.wellsey.rudder.data.Transfer
import com.wellsey.rudder.data.Updates
import com.wellsey.rudder.widget.WidgetData
import kotlinx.coroutines.delay
import com.wellsey.rudder.data.JellyStats
import com.wellsey.rudder.data.JellystatClient
import com.wellsey.rudder.data.UnraidClient
import com.wellsey.rudder.data.UnraidOverview
import com.wellsey.rudder.notify.RequestAlerts
import com.wellsey.rudder.data.Health
import com.wellsey.rudder.data.Indexer
import com.wellsey.rudder.data.JOverview
import com.wellsey.rudder.data.JellyfinClient
import com.wellsey.rudder.data.ProwlarrClient
import com.wellsey.rudder.data.SeerrMedia
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ServiceStatus(val online: Boolean, val version: String = "", val error: String? = null)

class RudderViewModel(app: Application) : AndroidViewModel(app) {
    val services: StateFlow<List<ServiceConfig>> = ServiceStore.services

    private val _library = MutableStateFlow<List<Media>>(emptyList())
    val library: StateFlow<List<Media>> = _library
    private val _calendar = MutableStateFlow<List<CalItem>>(emptyList())
    val calendar: StateFlow<List<CalItem>> = _calendar
    private val _queue = MutableStateFlow<List<QueueItem>>(emptyList())
    val queue: StateFlow<List<QueueItem>> = _queue
    private val _requests = MutableStateFlow<List<SeerrRequest>>(emptyList())
    val requests: StateFlow<List<SeerrRequest>> = _requests
    private val _torrents = MutableStateFlow<List<Torrent>>(emptyList())
    val torrents: StateFlow<List<Torrent>> = _torrents
    private val _transfer = MutableStateFlow<Transfer?>(null)
    val transfer: StateFlow<Transfer?> = _transfer
    private val _unraid = MutableStateFlow<UnraidOverview?>(null)
    val unraid: StateFlow<UnraidOverview?> = _unraid
    private val _unraidError = MutableStateFlow<String?>(null)
    val unraidError: StateFlow<String?> = _unraidError
    private val _jelly = MutableStateFlow<JellyStats?>(null)
    val jelly: StateFlow<JellyStats?> = _jelly
    /** How far back the Jellystat page looks. */
    val jellyDays = MutableStateFlow(com.wellsey.rudder.ui.components.ViewPrefs.get("jellystat.days", "30").toIntOrNull() ?: 30)

    fun setJellyDays(d: Int) {
        if (jellyDays.value == d) return
        jellyDays.value = d
        com.wellsey.rudder.ui.components.ViewPrefs.set("jellystat.days", d.toString())
        viewModelScope.launch {
            services.value.firstOrNull { it.type == ServiceType.JELLYSTAT }?.let { s ->
                runCatching { JellystatClient(s).stats(d) }.getOrNull()?.let { _jelly.value = it }
            }
        }
    }
    private val _status = MutableStateFlow<Map<String, ServiceStatus>>(emptyMap())
    val status: StateFlow<Map<String, ServiceStatus>> = _status
    private val _updatedAt = MutableStateFlow(0L)
    /** When fresh data last arrived from your services. */
    val updatedAt: StateFlow<Long> = _updatedAt
    private fun touched() {
        _updatedAt.value = System.currentTimeMillis()
    }
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private var refreshJob: Job? = null


    private fun of(type: ServiceType) = services.value.filter { it.type == type }
    private fun arr() = services.value.filter { it.type.isArr }
    /** Sonarr, Radarr and Lidarr: everything with a download queue and a calendar. */
    private fun queueApps() = services.value.filter { it.type.isArr || it.type == ServiceType.LIDARR }
    fun seerr() = of(ServiceType.SEERR)
    fun qbit() = of(ServiceType.QBITTORRENT)
    /** qBittorrent, Transmission and Deluge. */
    fun torrentApps() = services.value.filter { it.type.isTorrent }
    /** SABnzbd and NZBGet. */
    fun usenetApps() = services.value.filter { it.type.isUsenet }
    fun lidarr() = of(ServiceType.LIDARR)

    fun client(serviceId: String): ArrClient? = ServiceStore.get(serviceId)?.let { ArrClient(it) }

    fun servicesFor(kind: Kind) = arr().filter { (it.type == ServiceType.SONARR) == (kind == Kind.TV) }

    private suspend fun statusOf(s: ServiceConfig): ServiceStatus {
        return try {
            val v = when (s.type) {
                ServiceType.SONARR, ServiceType.RADARR -> ArrClient(s).version()
                ServiceType.SEERR -> SeerrClient(s).version()
                ServiceType.QBITTORRENT -> QbitClient(s).version()
                ServiceType.UNRAID -> UnraidClient(s).version()
                ServiceType.PROWLARR -> ProwlarrClient(s).version()
                ServiceType.JELLYFIN -> JellyfinClient(s).version()
                ServiceType.JELLYSTAT -> {
                    JellystatClient(s).ping()
                    ""
                }
                ServiceType.LIDARR -> com.wellsey.rudder.data.LidarrClient(s).let { c -> c.ping(); "" }
                ServiceType.EMBY -> JellyfinClient(s).version()
                ServiceType.TRANSMISSION, ServiceType.DELUGE -> {
                    com.wellsey.rudder.data.TorrentClient.of(s)!!.transfer()
                    ""
                }
                ServiceType.BAZARR, ServiceType.SABNZBD, ServiceType.NZBGET, ServiceType.JACKETT, ServiceType.NZBHYDRA, ServiceType.PLEX,
                ServiceType.TAUTULLI, ServiceType.TDARR, ServiceType.UPTIME_KUMA, ServiceType.PORTAINER, ServiceType.AUDIOBOOKSHELF -> {
                    val err = withContext(kotlinx.coroutines.Dispatchers.IO) { com.wellsey.rudder.data.Reach.check(com.wellsey.rudder.data.Reach.base(s), s) }
                    if (err != null) throw com.wellsey.rudder.data.HttpError(0, err)
                    ""
                }
            }
            ServiceStatus(true, v)
        } catch (e: Exception) {
            ServiceStatus(false, error = Http.friendly(e))
        }
    }

    fun refreshAll() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _loading.value = true
            val statuses = services.value.filter { it.type.ready }.map { s -> async { s.id to statusOf(s) } }
            val online = statuses.awaitAll().toMap()
            _status.value = online
            com.wellsey.rudder.data.DiskCache.saveStatus(online)
            // A service that can't be reached keeps what was last loaded from it.
            val oldLib = _library.value
            val oldCal = _calendar.value
            val lib = arr().map { s ->
                async { if (online[s.id]?.online == true) runCatching { ArrClient(s).library() }.getOrElse { oldLib.filter { it.serviceId == s.id } } else oldLib.filter { it.serviceId == s.id } }
            }
            val cal = queueApps().map { s ->
                async { if (online[s.id]?.online == true) runCatching { ArrClient(s).calendar() }.getOrElse { oldCal.filter { it.serviceId == s.id } } else oldCal.filter { it.serviceId == s.id } }
            }
            val upAll = queueApps().filter { online[it.id]?.online == true }
            val q = upAll.map { s -> async { runCatching { ArrClient(s).queue() }.getOrDefault(emptyList()) } }
            launch { refreshRequests() }
            launch { refreshTorrents() }
            launch { refreshUsenet() }
            launch { refreshMusic() }
            launch { refreshSummaries() }
            launch { refreshServer() }
            refreshIndexers()
            refreshJellyfin()
            // The calendar page's months are kept fresh too.
            _months.value.keys.forEach { loadMonth(it, force = true) }
            _library.value = lib.awaitAll().flatten()
            _calendar.value = cal.awaitAll().flatten().sortedBy { it.date }
            _queue.value = q.awaitAll().flatten()
            _loading.value = false
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.wellsey.rudder.data.DiskCache.saveLibrary(_library.value)
                com.wellsey.rudder.data.DiskCache.saveCalendar(_calendar.value)
                com.wellsey.rudder.data.DiskCache.saveQueue(_queue.value)
            }
            touched()
            saveWidgets()
        }
    }

    /** Refreshes just what one service's tablet tile shows (each tile has its own timer). */
    suspend fun refreshService(s: ServiceConfig) {
        if (!s.type.ready) return
        val st = statusOf(s)
        _status.value = _status.value + (s.id to st)
        if (!st.online) return
        when (s.type) {
            ServiceType.SONARR, ServiceType.RADARR -> {
                val c = ArrClient(s)
                runCatching { c.library() }.onSuccess { l -> _library.value = _library.value.filter { it.serviceId != s.id } + l }
                runCatching { c.calendar() }.onSuccess { l -> _calendar.value = (_calendar.value.filter { it.serviceId != s.id } + l).sortedBy { it.date } }
                runCatching { c.queue() }.onSuccess { l -> _queue.value = _queue.value.filter { it.serviceId != s.id } + l }
            }
            ServiceType.LIDARR -> refreshMusic()
            ServiceType.SEERR -> refreshRequests()
            ServiceType.QBITTORRENT, ServiceType.TRANSMISSION, ServiceType.DELUGE -> refreshTorrents()
            ServiceType.SABNZBD, ServiceType.NZBGET -> refreshUsenet()
            ServiceType.PROWLARR -> refreshIndexers()
            ServiceType.JELLYFIN -> refreshJellyfin(sessionsOnly = true)
            ServiceType.JELLYSTAT, ServiceType.UNRAID -> refreshServer()
            else -> if (s.type in com.wellsey.rudder.data.Summaries.types) {
                runCatching { com.wellsey.rudder.data.Summaries.of(s) }.getOrNull()?.let { v -> _summaries.value = _summaries.value + (s.id to v) }
            }
        }
    }

    private val _update = MutableStateFlow<Updates.Release?>(null)
    /** A newer Rudder on GitHub, if there is one. */
    val update: StateFlow<Updates.Release?> = _update
    private var lastUpdateCheck = 0L

    /** Checks GitHub at most every 6 hours while the app is open. */
    fun checkForUpdateQuietly() {
        if (System.currentTimeMillis() - lastUpdateCheck < 6 * 3600_000L) return
        lastUpdateCheck = System.currentTimeMillis()
        viewModelScope.launch {
            runCatching { Updates.latest() }.getOrNull()?.let { r ->
                _update.value = r.takeIf { Updates.newer(it.version, Updates.current(getApplication())) }
            }
        }
    }

    fun setUpdate(r: Updates.Release?) {
        _update.value = r
    }

    private fun saveWidgets() {
        viewModelScope.launch {
            delay(1500) // let the server and torrent refreshes land first
            runCatching {
                WidgetData.save(
                    getApplication(), _torrents.value, _transfer.value, _queue.value, _calendar.value,
                    _unraid.value, _jelly.value?.watching?.size
                )
            }
        }
    }

    /** Just the download queue, for frequent refreshes while you're watching it. */
    fun refreshQueue() {
        viewModelScope.launch {
            _queue.value = queueApps().map { s -> async { runCatching { ArrClient(s).queue() }.getOrDefault(emptyList()) } }.awaitAll().flatten()
            touched()
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            _library.value = arr().map { s -> async { runCatching { ArrClient(s).library() }.getOrDefault(emptyList()) } }.awaitAll().flatten()
        }
    }

    suspend fun refreshRequests() {
        val all = seerr().map { s -> viewModelScope.async { runCatching { SeerrClient(s).requests() }.getOrDefault(emptyList()) } }
            .awaitAll().flatten().sortedByDescending { it.createdAt }
        _requests.value = all
        // Anything you've now seen in the app doesn't need a notification.
        RequestAlerts.markSeen(getApplication(), all.filter { it.pending })
    }

    fun reloadRequests() {
        viewModelScope.launch { refreshRequests() }
    }

    suspend fun refreshTorrents() {
        val list = torrentApps()
        val t = list.map { s -> viewModelScope.async { runCatching { com.wellsey.rudder.data.TorrentClient.of(s)!!.torrents() }.getOrDefault(emptyList()) } }
        // Speeds added up across torrent apps; slow mode is the first app's.
        val infos = list.map { s -> viewModelScope.async { runCatching { com.wellsey.rudder.data.TorrentClient.of(s)!!.transfer() }.getOrNull() } }.awaitAll().filterNotNull()
        val info = infos.firstOrNull()?.let { f -> Transfer(infos.sumOf { it.dlSpeed }, infos.sumOf { it.upSpeed }, f.altSpeed) }
        _torrents.value = t.awaitAll().flatten()
        _transfer.value = info
        touched()
    }

    /** Unraid's overview and Jellystat's stats (uses the first of each). */
    suspend fun refreshServer(watchingOnly: Boolean = false) {
        services.value.firstOrNull { it.type == ServiceType.JELLYSTAT }?.let { s ->
            val c = JellystatClient(s)
            if (watchingOnly && _jelly.value != null) {
                runCatching { c.watching() }.getOrNull()?.let { w -> _jelly.value = _jelly.value?.copy(watching = w) }
            } else {
                _jelly.value = runCatching { c.stats(jellyDays.value) }.getOrNull()
            }
        } ?: run { _jelly.value = null }
        if (watchingOnly) return
        services.value.firstOrNull { it.type == ServiceType.UNRAID }?.let { s ->
            try {
                _unraid.value = UnraidClient(s).overview()
                _unraidError.value = null
            } catch (e: Exception) {
                _unraidError.value = Http.friendly(e)
            }
        } ?: run {
            _unraid.value = null
            _unraidError.value = null
        }
    }

    fun reloadServer() {
        viewModelScope.launch { refreshServer() }
    }

    fun unraidAct(done: (String?) -> Unit, block: suspend (UnraidClient) -> Unit) {
        val s = services.value.firstOrNull { it.type == ServiceType.UNRAID } ?: return done("Add Unraid first")
        run(done, { reloadServer() }) { block(UnraidClient(s)) }
    }

    // ---- Calendar, a month at a time ----

    private val _months = MutableStateFlow<Map<java.time.YearMonth, List<CalItem>>>(emptyMap())
    val months: StateFlow<Map<java.time.YearMonth, List<CalItem>>> = _months
    private val monthLoadedAt = HashMap<java.time.YearMonth, Long>()

    fun loadMonth(ym: java.time.YearMonth, force: Boolean = false) {
        if (!force && System.currentTimeMillis() - (monthLoadedAt[ym] ?: 0L) < 10 * 60_000) return
        monthLoadedAt[ym] = System.currentTimeMillis()
        val zone = java.time.ZoneId.systemDefault()
        // A day either side, so time zones don't lose anything at the edges.
        val start = ym.atDay(1).atStartOfDay(zone).toInstant().minusSeconds(86_400)
        val end = ym.atEndOfMonth().plusDays(2).atStartOfDay(zone).toInstant()
        viewModelScope.launch {
            val items = queueApps().map { s -> async { runCatching { ArrClient(s).calendarBetween(start, end) }.getOrDefault(emptyList()) } }
                .awaitAll().flatten().sortedBy { it.date }
            _months.value = _months.value + (ym to items)
        }
    }

    // ---- Jellyfin ----

    private val _jellyfin = MutableStateFlow<JOverview?>(null)
    val jellyfin: StateFlow<JOverview?> = _jellyfin
    private val _jellyfinError = MutableStateFlow<String?>(null)
    val jellyfinError: StateFlow<String?> = _jellyfinError

    /** Jellyfin or Emby: they share a page (Emby is where Jellyfin came from). */
    val mediaServerType = MutableStateFlow(ServiceType.JELLYFIN)

    fun jellyfinService() = services.value.firstOrNull { it.type == mediaServerType.value }
        ?: services.value.firstOrNull { it.type == ServiceType.JELLYFIN || it.type == ServiceType.EMBY }

    fun useMediaServer(t: ServiceType) {
        if (mediaServerType.value == t) return
        mediaServerType.value = t
        _jellyfin.value = null
        _jellyfinError.value = null
        refreshJellyfin()
    }

    fun refreshJellyfin(sessionsOnly: Boolean = false) {
        val s = jellyfinService() ?: run { _jellyfin.value = null; return }
        viewModelScope.launch {
            try {
                val c = JellyfinClient(s)
                val cur = _jellyfin.value
                _jellyfin.value = if (sessionsOnly && cur != null) cur.copy(sessions = c.sessions()) else c.overview()
                _jellyfinError.value = null
            } catch (e: Exception) {
                if (!sessionsOnly) _jellyfinError.value = Http.friendly(e)
            }
        }
    }

    fun jellyfinAct(done: (String?) -> Unit, block: suspend (JellyfinClient) -> Unit) {
        val s = jellyfinService() ?: return done("Add Jellyfin first")
        run(done, { refreshJellyfin(sessionsOnly = true) }) { block(JellyfinClient(s)) }
    }

    // ---- Prowlarr ----

    private val _indexers = MutableStateFlow<List<Indexer>?>(null)
    val indexers: StateFlow<List<Indexer>?> = _indexers
    private val _health = MutableStateFlow<List<Health>>(emptyList())
    val health: StateFlow<List<Health>> = _health
    private val _prowlarrError = MutableStateFlow<String?>(null)
    val prowlarrError: StateFlow<String?> = _prowlarrError

    fun prowlarrService() = services.value.firstOrNull { it.type == ServiceType.PROWLARR }

    fun refreshIndexers() {
        val s = prowlarrService() ?: run { _indexers.value = null; return }
        viewModelScope.launch {
            try {
                val c = ProwlarrClient(s)
                val h = async { runCatching { c.health() }.getOrDefault(emptyList()) }
                _indexers.value = c.indexers()
                _health.value = h.await()
                _prowlarrError.value = null
            } catch (e: Exception) {
                _prowlarrError.value = Http.friendly(e)
            }
        }
    }

    fun prowlarrAct(done: (String?) -> Unit, refresh: Boolean = true, block: suspend (ProwlarrClient) -> Unit) {
        val s = prowlarrService() ?: return done("Add Prowlarr first")
        run(done, { if (refresh) refreshIndexers() }) { block(ProwlarrClient(s)) }
    }

    // ---- Seerr discover ----

    private val _discover = MutableStateFlow<Map<String, List<SeerrMedia>>>(emptyMap())
    /** Rows for the Discover page, keyed by trending / movies / tv / movies/upcoming. */
    val discover: StateFlow<Map<String, List<SeerrMedia>>> = _discover
    private var discoverAt = 0L

    fun loadDiscover(force: Boolean = false) {
        val s = seerr().firstOrNull() ?: return
        if (!force && _discover.value.isNotEmpty() && System.currentTimeMillis() - discoverAt < 15 * 60_000) return
        discoverAt = System.currentTimeMillis()
        viewModelScope.launch {
            val c = SeerrClient(s)
            val rows = listOf("trending", "movies", "tv", "movies/upcoming").map { k -> async { k to runCatching { c.discover(k) }.getOrDefault(emptyList()) } }
            _discover.value = rows.awaitAll().toMap()
        }
    }

    fun reloadTorrents() {
        viewModelScope.launch { refreshTorrents() }
    }

    /** Runs [block] against an *arr service, then reports success or a friendly error. */
    fun act(serviceId: String, done: (String?) -> Unit, refresh: Boolean = true, block: suspend (ArrClient) -> Unit) {
        val c = client(serviceId) ?: return done("That service no longer exists")
        run(done, { if (refresh) refreshLibrary() }) { block(c) }
    }

    fun seerrAct(serviceId: String, done: (String?) -> Unit, block: suspend (SeerrClient) -> Unit) {
        val s = ServiceStore.get(serviceId) ?: return done("That service no longer exists")
        run(done, { reloadRequests() }) { block(SeerrClient(s)) }
    }

    fun qbitAct(serviceId: String, done: (String?) -> Unit, block: suspend (QbitClient) -> Unit) {
        val s = ServiceStore.get(serviceId) ?: return done("That service no longer exists")
        run(done, { reloadTorrents() }) { block(QbitClient(s)) }
    }

    /** Like [qbitAct], for any torrent app. */
    fun torrentAct(serviceId: String, done: (String?) -> Unit, block: suspend (com.wellsey.rudder.data.TorrentClient) -> Unit) {
        val s = ServiceStore.get(serviceId) ?: return done("That service no longer exists")
        val c = com.wellsey.rudder.data.TorrentClient.of(s) ?: return done("Not a torrent app")
        run(done, { reloadTorrents() }) { block(c) }
    }

    // ---- Choose release: searches keep running if you leave the page, and results are kept for 20 minutes ----
    sealed interface ReleaseSearch {
        data class Running(val started: Long) : ReleaseSearch
        data class Found(val list: List<com.wellsey.rudder.data.Release>, val at: Long) : ReleaseSearch
        data class Failed(val error: String, val timedOut: Boolean) : ReleaseSearch
    }

    private val _releaseSearches = MutableStateFlow<Map<String, ReleaseSearch>>(emptyMap())
    val releaseSearches: StateFlow<Map<String, ReleaseSearch>> = _releaseSearches
    private val releaseJobs = HashMap<String, kotlinx.coroutines.Job>()

    fun searchReleases(serviceId: String, query: String, again: Boolean = false) {
        val key = "$serviceId|$query"
        val now = System.currentTimeMillis()
        when (val cur = _releaseSearches.value[key]) {
            is ReleaseSearch.Running -> if (!again) return
            is ReleaseSearch.Found -> if (!again && now - cur.at < 20 * 60_000) return
            else -> {}
        }
        releaseJobs[key]?.cancel()
        _releaseSearches.value = _releaseSearches.value + (key to ReleaseSearch.Running(now))
        releaseJobs[key] = viewModelScope.launch {
            val c = client(serviceId)
            val result = if (c == null) ReleaseSearch.Failed("That service no longer exists", false) else try {
                ReleaseSearch.Found(c.releases(query), System.currentTimeMillis())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val timedOut = e is java.net.SocketTimeoutException || (e is com.wellsey.rudder.data.HttpError && e.code in setOf(502, 504, 522, 524))
                ReleaseSearch.Failed(Http.friendly(e), timedOut)
            }
            _releaseSearches.value = _releaseSearches.value + (key to result)
            if (result is ReleaseSearch.Found) com.wellsey.rudder.ui.components.Buzz.ok()
        }
    }

    fun cancelReleases(serviceId: String, query: String) {
        val key = "$serviceId|$query"
        releaseJobs.remove(key)?.cancel()
        _releaseSearches.value = _releaseSearches.value - key
    }

    // ---- Usenet (SABnzbd, NZBGet) ----
    private val _usenet = MutableStateFlow<List<com.wellsey.rudder.data.UsenetState>>(emptyList())
    val usenet: StateFlow<List<com.wellsey.rudder.data.UsenetState>> = _usenet

    suspend fun refreshUsenet() {
        _usenet.value = usenetApps().map { s -> viewModelScope.async { runCatching { com.wellsey.rudder.data.UsenetClient.of(s)!!.state() }.getOrNull() } }.awaitAll().filterNotNull()
    }

    fun usenetAct(serviceId: String, done: (String?) -> Unit, block: suspend (com.wellsey.rudder.data.UsenetClient) -> Unit) {
        val s = ServiceStore.get(serviceId) ?: return done("That service no longer exists")
        val c = com.wellsey.rudder.data.UsenetClient.of(s) ?: return done("Not a Usenet app")
        run(done, { viewModelScope.launch { refreshUsenet() } }) { block(c) }
    }

    // ---- Home card numbers for the newer services ----
    private val _summaries = MutableStateFlow<Map<String, com.wellsey.rudder.data.Summary>>(emptyMap())
    val summaries: StateFlow<Map<String, com.wellsey.rudder.data.Summary>> = _summaries

    suspend fun refreshSummaries() {
        val list = services.value.filter { it.type in com.wellsey.rudder.data.Summaries.types }
        val got = list.map { s ->
            viewModelScope.async {
                s.id to (runCatching { com.wellsey.rudder.data.Summaries.of(s) }.getOrElse { e ->
                    if (e !is java.io.IOException) com.wellsey.rudder.data.Problems.recordAction("${s.name} (${s.type.label})", "Home card: ${e.javaClass.simpleName}: ${e.message}")
                    com.wellsey.rudder.data.Summary("–", "", "Couldn't get the numbers: ${com.wellsey.rudder.data.Http.friendly(e)}", warn = true)
                })
            }
        }.awaitAll()
        // Keep the last good numbers for a card when a service can't be reached right now.
        val fresh = got.filterNotNull().mapNotNull { (id, v) -> v?.let { id to it } }.toMap()
        _summaries.value = fresh.mapValues { (id, v) -> if (v.big == "–") _summaries.value[id] ?: v else v }
        com.wellsey.rudder.data.DiskCache.saveSummaries(_summaries.value.filterValues { it.big != "–" })
    }

    // ---- Music (Lidarr) ----
    private val _artists = MutableStateFlow<List<com.wellsey.rudder.data.Artist>>(emptyList())
    val artists: StateFlow<List<com.wellsey.rudder.data.Artist>> = _artists

    suspend fun refreshMusic() {
        val old = _artists.value
        _artists.value = lidarr().map { s -> viewModelScope.async { runCatching { com.wellsey.rudder.data.LidarrClient(s).artists() }.getOrElse { old.filter { it.serviceId == s.id } } } }.awaitAll().flatten()
        com.wellsey.rudder.data.DiskCache.saveArtists(_artists.value)
    }

    fun reloadMusic() {
        viewModelScope.launch { refreshMusic() }
    }

    private fun run(done: (String?) -> Unit, after: () -> Unit, block: suspend () -> Unit) {
        viewModelScope.launch {
            val err = try {
                block()
                null
            } catch (e: Exception) {
                if (e !is java.io.IOException) com.wellsey.rudder.data.Problems.recordAction("Rudder", "${e.javaClass.simpleName}: ${e.message}")
                Http.friendly(e)
            }
            // Every action through Rudder: a buzz when it worked, a double buzz when it didn't.
            if (err == null) com.wellsey.rudder.ui.components.Buzz.ok() else com.wellsey.rudder.ui.components.Buzz.error()
            done(err)
            if (err == null) after()
        }
    }

    // Last, so everything above exists before the first refresh runs (it can run straight away).
    init {
        // Show what was loaded last time straight away, then refresh in the background.
        runCatching {
            with(com.wellsey.rudder.data.DiskCache) {
                _library.value = loadLibrary()
                _calendar.value = loadCalendar()
                _queue.value = loadQueue()
                _status.value = loadStatus()
                _summaries.value = loadSummaries()
                _artists.value = loadArtists()
            }
        }
        viewModelScope.launch { services.collect { refreshAll() } }
    }
}
