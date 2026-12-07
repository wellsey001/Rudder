package com.wellsey.rudder.notify

import android.content.Context
import android.content.SharedPreferences
import com.wellsey.rudder.data.SeerrClient
import com.wellsey.rudder.data.SeerrRequest
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage
import java.time.Instant

/**
 * Instant notifications through UnifiedPush: the ntfy app (pointed at your ntfy server) holds
 * one connection for all apps, gives Rudder a push address, and Seerr's webhook posts to it.
 */
object InstantPush {
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _endpoint = MutableStateFlow<String?>(null)
    /** Rudder's push address, once the push app has given it one. */
    val endpoint: StateFlow<String?> = _endpoint
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    /** Seerr services whose webhook points at Rudder. */
    val connected: StateFlow<Set<String>> = _connected

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("instant_push", Context.MODE_PRIVATE)
        prefs = p
        _endpoint.value = p.getString("endpoint", null)
        _connected.value = p.getStringSet("connected", emptySet())!!.toSet()
    }

    fun hasPushApp(ctx: Context): Boolean = try {
        UnifiedPush.getDistributors(ctx).isNotEmpty()
    } catch (e: Exception) {
        false
    }

    /** Asks the push app for an address. Needs an Activity context in case it has to ask which app to use. */
    fun turnOn(activityContext: Context, done: (String?) -> Unit) {
        _error.value = null
        try {
            UnifiedPush.tryUseCurrentOrDefaultDistributor(activityContext) { ok ->
                if (ok) {
                    UnifiedPush.register(activityContext, messageForDistributor = "Rudder: Seerr requests")
                    done(null)
                } else {
                    done("No push app found. Install ntfy first.")
                }
            }
        } catch (e: Exception) {
            done(e.message ?: "Couldn't start instant notifications")
        }
    }

    fun turnOff(ctx: Context) {
        try {
            UnifiedPush.unregister(ctx)
        } catch (_: Exception) {
        }
        setEndpoint(null)
    }

    internal fun setEndpoint(url: String?) {
        _endpoint.value = url
        prefs?.edit()?.putString("endpoint", url)?.apply()
        if (url == null) setConnected(emptySet())
    }

    internal fun setError(msg: String?) {
        _error.value = msg
    }

    private fun setConnected(ids: Set<String>) {
        _connected.value = ids
        prefs?.edit()?.putStringSet("connected", ids)?.apply()
    }

    /** Points a Seerr's webhook at Rudder. Returns null on success, or a reason. */
    suspend fun connect(serviceId: String, test: Boolean = false): String? {
        val url = _endpoint.value ?: return "Turn on instant notifications first"
        val s = ServiceStore.get(serviceId) ?: return "That Seerr no longer exists"
        return try {
            SeerrClient(s).connectWebhook(url, test)
            setConnected(_connected.value + serviceId)
            null
        } catch (e: Exception) {
            com.wellsey.rudder.data.Http.friendly(e)
        }
    }

    /** If the push address changes, update every Seerr that was pointing at the old one. */
    internal fun reconnectAll() {
        val ids = _connected.value.filter { id -> ServiceStore.get(id)?.type == ServiceType.SEERR }
        scope.launch { ids.forEach { connect(it) } }
    }

    /** Turns a pushed webhook into a Rudder notification. */
    internal suspend fun handle(ctx: Context, raw: String) {
        val o = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return
        }
        val type = o.optString("type")
        val serviceId = o.optString("service")
        val requestId = o.optString("requestId").toIntOrNull() ?: 0
        val tv = o.optString("mediaType") == "tv"
        when (type) {
            "TEST_NOTIFICATION" -> RequestAlerts.postSimple(ctx, "Instant notifications are working", "Seerr requests will now reach you straight away.")
            "MEDIA_PENDING", "MEDIA_AUTO_APPROVED" -> {
                val r = SeerrRequest(
                    serviceId = serviceId.ifBlank { ServiceStore.services.value.firstOrNull { it.type == ServiceType.SEERR }?.id ?: "" },
                    id = requestId,
                    status = if (type == "MEDIA_PENDING") 1 else 2,
                    mediaStatus = 0,
                    tv = tv,
                    tmdbId = o.optString("tmdbId").toIntOrNull() ?: 0,
                    title = o.optString("subject").ifBlank { "Something new" },
                    year = "",
                    poster = o.optString("image").takeIf { it.startsWith("http") },
                    overview = o.optString("message"),
                    requestedBy = o.optString("by").ifBlank { "Someone" },
                    createdAt = Instant.now(),
                    seasons = emptyList(),
                    is4k = false,
                )
                RequestAlerts.postRequest(ctx, r, withActions = type == "MEDIA_PENDING")
            }
        }
    }
}

/** The push app delivers to this service. */
class PushServiceImpl : PushService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        ServiceStore.init(applicationContext)
        InstantPush.init(applicationContext)
        val changed = InstantPush.endpoint.value != endpoint.url
        InstantPush.setEndpoint(endpoint.url)
        InstantPush.setError(null)
        if (changed) InstantPush.reconnectAll()
    }

    override fun onMessage(message: PushMessage, instance: String) {
        ServiceStore.init(applicationContext)
        InstantPush.init(applicationContext)
        val text = String(message.content)
        scope.launch { InstantPush.handle(applicationContext, text) }
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        InstantPush.init(applicationContext)
        InstantPush.setError("The push app couldn't register Rudder ($reason)")
    }

    override fun onUnregistered(instance: String) {
        InstantPush.init(applicationContext)
        InstantPush.setEndpoint(null)
    }
}
