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
) {
    SONARR("Sonarr", 8989, true, "/api/v3/system/status", 0xFF35C5F4, "In Sonarr: Settings → General → API Key"),
    RADARR("Radarr", 7878, true, "/api/v3/system/status", 0xFFFFC230, "In Radarr: Settings → General → API Key"),
    SEERR("Seerr", 5055, true, "/api/v1/request/count", 0xFF6366F1, "In Seerr: Settings → General → API Key"),
    QBITTORRENT("qBittorrent", 8080, true, "/api/v2/app/version", 0xFF2F80ED, "Your qBittorrent Web UI username and password", usesLogin = true),
    PROWLARR("Prowlarr", 9696, true, "/api/v1/system/status", 0xFFE66001, "In Prowlarr: Settings → General → API Key"),
    JELLYFIN("Jellyfin", 8096, true, "/System/Info", 0xFFAA5CC3, "In Jellyfin: Dashboard → API Keys"),
    JELLYSTAT("Jellystat", 3000, true, "/api/getconfig", 0xFF00A4DC, "In Jellystat: Settings → API Keys", keyHeader = "x-api-token"),
    UNRAID("Unraid", 80, true, "/graphql", 0xFFF15A2C, "In Unraid: Settings → Management Access → API Keys (give it the Admin role, or read access plus Docker control)", keyHeader = "x-api-key");

    val isArr: Boolean get() = this == SONARR || this == RADARR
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
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("type", type.name).put("name", name)
        .put("local", localUrl).put("remote", remoteUrl).put("key", apiKey)
        .put("user", username).put("pass", password)

    /** The headers that prove who we are to this service. */
    fun authHeaders(): Map<String, String> = when {
        apiKey.isBlank() -> emptyMap()
        type == ServiceType.JELLYFIN ->
            mapOf("Authorization" to "MediaBrowser Client=\"Rudder\", Device=\"Android\", DeviceId=\"rudder-$id\", Version=\"1.0\", Token=\"$apiKey\"")
        // qBittorrent 5.2+ can use an API key instead of a login.
        type == ServiceType.QBITTORRENT -> mapOf("Authorization" to "Bearer $apiKey")
        else -> mapOf(type.keyHeader to apiKey)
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
            )
        }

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
    private var prefs: SharedPreferences? = null
    private val _services = MutableStateFlow<List<ServiceConfig>>(emptyList())
    val services: StateFlow<List<ServiceConfig>> = _services

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("services", Context.MODE_PRIVATE)
        prefs = p
        _services.value = try {
            val arr = JSONArray(p.getString("list", "[]"))
            (0 until arr.length()).mapNotNull { ServiceConfig.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun persist(list: List<ServiceConfig>) {
        _services.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs?.edit()?.putString("list", arr.toString())?.apply()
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
