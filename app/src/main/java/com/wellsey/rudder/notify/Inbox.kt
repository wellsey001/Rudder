package com.wellsey.rudder.notify

import android.content.Context
import android.content.SharedPreferences
import com.wellsey.rudder.data.ServiceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** One thing Rudder told you about. [type] picks the mascot and where tapping goes. */
data class InboxItem(val id: Long, val time: Long, val type: ServiceType?, val title: String, val text: String, val tab: String, val item: String? = null)

/** Every notification Rudder posts is also kept here (newest first) for the bell on Home. */
object Inbox {
    private const val MAX = 100
    private var prefs: SharedPreferences? = null
    private val _items = MutableStateFlow<List<InboxItem>>(emptyList())
    val items: StateFlow<List<InboxItem>> = _items
    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("inbox", Context.MODE_PRIVATE)
        reload()
    }

    /** Picks up anything a background check added while the app wasn't looking. */
    @Synchronized
    fun reload() {
        val p = prefs ?: return
        _items.value = runCatching {
            val a = JSONArray(p.getString("items", "[]"))
            (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
                InboxItem(
                    o.optLong("id"), o.optLong("time"),
                    runCatching { ServiceType.valueOf(o.optString("type")) }.getOrNull(),
                    o.optString("title"), o.optString("text"), o.optString("tab"), o.optString("item").ifBlank { null },
                )
            }
        }.getOrDefault(emptyList())
        _unread.value = p.getInt("unread", 0)
    }

    @Synchronized
    fun add(ctx: Context, type: ServiceType?, title: String, text: String, tab: String, link: String? = null) {
        init(ctx)
        val now = System.currentTimeMillis()
        val item = InboxItem(now, now, type, title, text, tab, link)
        val list = (listOf(item) + _items.value).take(MAX)
        save(list, _unread.value + 1)
    }

    @Synchronized
    fun markRead() {
        if (_unread.value == 0) return
        save(_items.value, 0)
    }

    @Synchronized
    fun remove(id: Long) = save(_items.value.filter { it.id != id }, _unread.value.coerceAtMost(_items.value.size - 1).coerceAtLeast(0))

    @Synchronized
    fun clear() = save(emptyList(), 0)

    private fun save(list: List<InboxItem>, unread: Int) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("time", it.time).put("type", it.type?.name ?: "").put("title", it.title).put("text", it.text).put("tab", it.tab).put("item", it.item ?: "")) }
        prefs?.edit()?.putString("items", a.toString())?.putInt("unread", unread)?.commit()
        _items.value = list
        _unread.value = unread
    }
}
