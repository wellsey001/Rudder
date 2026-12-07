package com.wellsey.rudder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wellsey.rudder.data.ArrClient
import com.wellsey.rudder.data.CalItem
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.data.Media
import com.wellsey.rudder.data.QueueItem
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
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
    private val _status = MutableStateFlow<Map<String, ServiceStatus>>(emptyMap())
    val status: StateFlow<Map<String, ServiceStatus>> = _status
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            services.distinctUntilChanged().collect { refreshAll() }
        }
    }

    private fun arr() = services.value.filter { it.type.isArr && it.type.ready }

    fun client(serviceId: String): ArrClient? = ServiceStore.get(serviceId)?.let { ArrClient(it) }

    fun servicesFor(kind: Kind) = arr().filter { (it.type.name == "SONARR") == (kind == Kind.TV) }

    fun refreshAll() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _loading.value = true
            val list = arr()
            val results = list.map { s ->
                async {
                    val c = ArrClient(s)
                    try {
                        val version = c.version()
                        val lib = runCatching { c.library() }.getOrDefault(emptyList())
                        val cal = runCatching { c.calendar() }.getOrDefault(emptyList())
                        val q = runCatching { c.queue() }.getOrDefault(emptyList())
                        Result(s.id, ServiceStatus(true, version), lib, cal, q)
                    } catch (e: Exception) {
                        Result(s.id, ServiceStatus(false, error = Http.friendly(e)), emptyList(), emptyList(), emptyList())
                    }
                }
            }.awaitAll()
            _status.value = results.associate { it.id to it.status }
            _library.value = results.flatMap { it.library }
            _calendar.value = results.flatMap { it.calendar }.sortedBy { it.date }
            _queue.value = results.flatMap { it.queue }
            _loading.value = false
        }
    }

    private data class Result(
        val id: String,
        val status: ServiceStatus,
        val library: List<Media>,
        val calendar: List<CalItem>,
        val queue: List<QueueItem>,
    )

    /** Just the download queue, for frequent refreshes while you're watching it. */
    fun refreshQueue() {
        viewModelScope.launch {
            val all = arr().map { s -> async { runCatching { ArrClient(s).queue() }.getOrDefault(emptyList()) } }.awaitAll()
            _queue.value = all.flatten()
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            val all = arr().map { s -> async { runCatching { ArrClient(s).library() }.getOrDefault(emptyList()) } }.awaitAll()
            _library.value = all.flatten()
        }
    }

    /** Runs [block] against a service, then reports success or a friendly error. */
    fun act(serviceId: String, done: (String?) -> Unit, refresh: Boolean = true, block: suspend (ArrClient) -> Unit) {
        val c = client(serviceId) ?: return done("That service no longer exists")
        viewModelScope.launch {
            val err = try {
                block(c)
                null
            } catch (e: Exception) {
                Http.friendly(e)
            }
            done(err)
            if (err == null && refresh) refreshLibrary()
        }
    }
}
