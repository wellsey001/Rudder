package com.wellsey.rudder.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Every kind of service Rudder knows about. To add a new one later: add it here, give it a
 * client, and mark it [ready]. Services that aren't ready yet show as "Coming soon".
 */
enum class ServiceType(
    val label: String,
    val defaultPort: Int,
    val ready: Boolean,
    /** A cheap request used to check an address works. */
    val pingPath: String,
    val colour: Long,
    val keyHelp: String,
    val usesLogin: Boolean = false,
    /** The header the API key goes in. */
    val keyHeader: String = "X-Api-Key",
    /** Some services take the key in the address instead (…?apikey=…). */
    val keyQuery: String? = null,
    /** True when it works without an API key (login, or no auth at all). */
    val keyOptional: Boolean = false,
) {
    SONARR("Sonarr", 8989, true, "/api/v3/system/status", 0xFF35C5F4, "In Sonarr: Settings → General → API Key"),
    RADARR("Radarr", 7878, true, "/api/v3/system/status", 0xFFFFC230, "In Radarr: Settings → General → API Key"),
    SEERR("Seerr", 5055, true, "/api/v1/request/count", 0xFF6366F1, "In Seerr: Settings → General → API Key"),
    QBITTORRENT("qBittorrent", 8080, true, "/api/v2/app/version", 0xFF2F80ED, "Your qBittorrent Web UI username and password", usesLogin = true),
    PROWLARR("Prowlarr", 9696, true, "/api/v1/system/status", 0xFFE66001, "In Prowlarr: Settings → General → API Key"),
    JELLYFIN("Jellyfin", 8096, true, "/System/Info", 0xFFAA5CC3, "In Jellyfin: Dashboard → API Keys"),
    JELLYSTAT("Jellystat", 3000, true, "/api/getconfig", 0xFF00A4DC, "In Jellystat: Settings → API Keys", keyHeader = "x-api-token"),
    UNRAID("Unraid", 80, true, "/graphql", 0xFFF15A2C, "In Unraid: Settings → Management Access → API Keys (give it the Admin role, or read access plus Docker control)", keyHeader = "x-api-key"),
    LIDARR("Lidarr", 8686, true, "/api/v1/system/status", 0xFF1DB954, "In Lidarr: Settings → General → API Key"),
    BAZARR("Bazarr", 6767, true, "/api/system/status", 0xFFD9A441, "In Bazarr: Settings → General → API Key", keyHeader = "X-API-KEY"),
    SABNZBD("SABnzbd", 8080, true, "/api?mode=version&output=json", 0xFFF2C744, "In SABnzbd: Config → General → API Key", keyQuery = "apikey"),
    NZBGET("NZBGet", 6789, true, "/jsonrpc/version", 0xFF6FBF4A, "Your NZBGet control username and password (Settings → Security)", usesLogin = true),
    TRANSMISSION("Transmission", 9091, true, "/transmission/rpc", 0xFFE0484A, "Your Transmission web username and password, if you set one", usesLogin = true),
    DELUGE("Deluge", 8112, true, "/json", 0xFF4B7BC9, "Your Deluge Web UI password (leave the username blank)", usesLogin = true),
    JACKETT("Jackett", 9117, true, "/api/v2.0/indexers/all/results/torznab/api?t=caps", 0xFFB5651D, "On Jackett's home page, top right: API Key", keyQuery = "apikey"),
    NZBHYDRA("NZBHydra2", 5076, true, "/api?t=caps", 0xFF2D8F85, "In NZBHydra2: Config → Main → Security → API key", keyQuery = "apikey"),
    PLEX("Plex", 32400, true, "/library/sections", 0xFFE5A00D, "Your Plex token: in Plex Web, open any item → ⋯ → Get Info → View XML, and copy X-Plex-Token from the address", keyHeader = "X-Plex-Token"),
    EMBY("Emby", 8096, true, "/System/Info", 0xFF52B54B, "In Emby: Settings → Advanced → API Keys", keyHeader = "X-Emby-Token"),
    TAUTULLI("Tautulli", 8181, true, "/api/v2?cmd=get_tautulli_info", 0xFFE6A01D, "In Tautulli: Settings → Web Interface → API key", keyQuery = "apikey"),
    TDARR("Tdarr", 8265, true, "/api/v2/status", 0xFF3F51B5, "Only if you turned on authentication: Tdarr → Tools → API keys. Otherwise leave blank.", keyHeader = "x-api-key", keyOptional = true),
    UPTIME_KUMA("Uptime Kuma", 3001, true, "/metrics", 0xFF5CDD8B, "In Uptime Kuma: Settings → API Keys → Add API Key"),
    PORTAINER("Portainer", 9000, true, "/api/endpoints", 0xFF13BEF9, "In Portainer: your profile (top right) → Access tokens → Add access token"),
    AUDIOBOOKSHELF("Audiobookshelf", 13378, true, "/api/libraries", 0xFFC88B3A, "In Audiobookshelf: Settings → Users → your user → API Token");

    val isArr: Boolean get() = this == SONARR || this == RADARR
    val isTorrent: Boolean get() = this == QBITTORRENT || this == TRANSMISSION || this == DELUGE
    val isUsenet: Boolean get() = this == SABNZBD || this == NZBGET
}

data class ServiceConfig(
    val id: String = UUID.randomUUID().toString(),
    val type: ServiceType,
    val name: String,
    /** Used when it answers, typically on your home Wi-Fi. */
    val localUrl: String,
    /** Used when the home address doesn't answer, e.g. a domain or VPN address. */
    val remoteUrl: String,
    val apiKey: String,
    val username: String = "",
    val password: String = "",
    /** Extra headers sent with every request, e.g. for Cloudflare Access or Authelia in front of the app. */
    val headers: Map<String, String> = emptyMap(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("type", type.name).put("name", name)
        .put("local", localUrl).put("remote", remoteUrl).put("key", apiKey)
        .put("user", username).put("pass", password)
        .put("headers", JSONObject(headers as Map<*, *>))

    /** The headers that prove who we are to this service. */
    fun authHeaders(): Map<String, String> = headers + when {
        apiKey.isBlank() -> emptyMap()
        type == ServiceType.JELLYFIN ->
            mapOf("Authorization" to "MediaBrowser Client=\"Rudder\", Device=\"Android\", DeviceId=\"rudder-$id\", Version=\"1.0\", Token=\"$apiKey\"")
        // qBittorrent 5.2+ can use an API key instead of a login.
        type == ServiceType.QBITTORRENT -> mapOf("Authorization" to "Bearer $apiKey")
        type == ServiceType.AUDIOBOOKSHELF -> mapOf("Authorization" to "Bearer $apiKey")
        // Uptime Kuma's metrics take the API key as the password, with no username.
        type == ServiceType.UPTIME_KUMA -> mapOf("Authorization" to basic("", apiKey))
        type.keyQuery != null -> emptyMap()
        else -> mapOf(type.keyHeader to apiKey)
    } + loginHeader()

    /** NZBGet and Transmission use a plain username and password. */
    private fun loginHeader(): Map<String, String> =
        if ((type == ServiceType.NZBGET || type == ServiceType.TRANSMISSION) && (username.isNotBlank() || password.isNotBlank()))
            mapOf("Authorization" to basic(username, password)) else emptyMap()

    private fun basic(u: String, p: String) = "Basic " + android.util.Base64.encodeToString("$u:$p".toByteArray(), android.util.Base64.NO_WRAP)

    /** [url] with the API key added for services that take it in the address. */
    fun withKey(url: String): String {
        val q = type.keyQuery ?: return url
        if (apiKey.isBlank()) return url
        return url + (if ('?' in url) "&" else "?") + q + "=" + java.net.URLEncoder.encode(apiKey, "UTF-8")
    }

    companion object {
        fun fromJson(o: JSONObject): ServiceConfig? {
            val type = ServiceType.entries.firstOrNull { it.name == o.optString("type") } ?: return null
            return ServiceConfig(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                type = type,
                name = o.optString("name", type.label),
                localUrl = o.optString("local"),
                remoteUrl = o.optString("remote"),
                apiKey = o.optString("key"),
                username = o.optString("user"),
                password = o.optString("pass"),
                headers = o.optJSONObject("headers")?.let { h -> h.keys().asSequence().associateWith { h.optString(it) } } ?: emptyMap(),
            )
        }

        /** "Name: value" lines → headers (blank and malformed lines are skipped). */
        fun parseHeaders(text: String): Map<String, String> = text.lines().mapNotNull { l ->
            val i = l.indexOf(':')
            if (i <= 0) null else l.substring(0, i).trim().takeIf { it.isNotEmpty() && ' ' !in it }?.let { it to l.substring(i + 1).trim() }
        }.toMap()

        fun headersText(h: Map<String, String>) = h.entries.joinToString("\n") { "${it.key}: ${it.value}" }

        /** "192.168.1.10:8989/" → "http://192.168.1.10:8989" */
        fun cleanUrl(raw: String): String {
            val t = raw.trim().trimEnd('/')
            if (t.isEmpty()) return ""
            return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "http://$t"
        }
    }
}

/** Your services, saved on the phone. */
object ServiceStore {
    /** Extra headers for a request to [url], from whichever saved service it belongs to. */
    fun headersFor(url: String): Map<String, String> {
        val list = _services.value
        if (list.none { it.headers.isNotEmpty() }) return emptyMap()
        return list.firstOrNull { s -> s.headers.isNotEmpty() && listOf(s.localUrl, s.remoteUrl).any { u -> u.isNotBlank() && url.startsWith(u.trimEnd('/')) } }?.headers ?: emptyMap()
    }

    private var prefs: SharedPreferences? = null
    private val _services = MutableStateFlow<List<ServiceConfig>>(emptyList())
    val services: StateFlow<List<ServiceConfig>> = _services

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("services", Context.MODE_PRIVATE)
        prefs = p
        val locked = p.getString("locked", null)
        val plain = p.getString("list", null)
        val text = when {
            locked != null -> runCatching { Secure.decrypt(locked) }.getOrNull()
            else -> plain
        } ?: "[]"
        _services.value = try {
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { ServiceConfig.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
        // Older versions saved keys as plain text: lock them now and remove the plain copy.
        if (locked == null && plain != null) persist(_services.value)
    }

    private fun persist(list: List<ServiceConfig>) {
        _services.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val text = arr.toString()
        val locked = runCatching { Secure.encrypt(text) }.getOrNull()
        prefs?.edit()?.apply {
            if (locked != null) putString("locked", locked).remove("list") else putString("list", text)
        }?.apply()
    }

    fun save(s: ServiceConfig) {
        val list = _services.value
        persist(if (list.any { it.id == s.id }) list.map { if (it.id == s.id) s else it } else list + s)
        Reach.forget(s.id)
        QbitClient.forget(s.id)
    }

    /** Replaces everything, e.g. after restoring a backup. */
    fun replaceAll(list: List<ServiceConfig>) {
        persist(list)
        Reach.forgetAll()
    }

    fun delete(id: String) {
        persist(_services.value.filter { it.id != id })
        Reach.forget(id)
    }

    fun get(id: String): ServiceConfig? = _services.value.firstOrNull { it.id == id }
}
