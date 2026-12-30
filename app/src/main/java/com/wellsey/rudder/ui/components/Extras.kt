package com.wellsey.rudder.ui.components

import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import android.content.Context
import android.content.SharedPreferences
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.util.Fmt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant

// ---------- Haptics ----------

/** A short buzz for things that went through: approve, grab, remove. */
fun View.confirmBuzz() {
    Buzz.ok()
}

/**
 * Rudder's vibrations: [tick] for taps, [toggle] for switches, [ok] when something worked and
 * [error] (a double buzz) when it didn't. All of them respect the Vibration switch in Settings.
 */
object Buzz {
    private var app: Context? = null
    private var prefs: SharedPreferences? = null
    fun init(ctx: Context) {
        app = ctx.applicationContext
        prefs = ctx.applicationContext.getSharedPreferences("views", Context.MODE_PRIVATE)
    }

    var enabled: Boolean
        get() = prefs?.getBoolean("haptics", true) ?: true
        set(v) {
            prefs?.edit()?.putBoolean("haptics", v)?.apply()
        }

    private fun play(effect: Int) {
        if (!enabled) return
        runCatching {
            val v = app?.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator ?: return
            v.vibrate(android.os.VibrationEffect.createPredefined(effect))
        }
    }

    fun tick() = play(android.os.VibrationEffect.EFFECT_TICK)
    fun toggle(on: Boolean) = play(if (on) android.os.VibrationEffect.EFFECT_CLICK else android.os.VibrationEffect.EFFECT_TICK)
    fun ok() = play(android.os.VibrationEffect.EFFECT_CLICK)
    fun error() = play(android.os.VibrationEffect.EFFECT_DOUBLE_CLICK)
}

// ---------- Remembered filters ----------

/** Sorts, filters and views each page should come back to. */
object ViewPrefs {
    private var prefs: SharedPreferences? = null
    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("views", Context.MODE_PRIVATE)
    }
    fun get(key: String, default: String): String = prefs?.getString(key, null) ?: default
    fun set(key: String, value: String) {
        prefs?.edit()?.putString(key, value)?.apply()
    }
}

/** Like rememberSaveable, but survives closing the app too. */
@Composable
fun rememberPref(key: String, default: String): MutableState<String> {
    val state = remember(key) { mutableStateOf(ViewPrefs.get(key, default)) }
    return remember(key) {
        object : MutableState<String> {
            override var value: String
                get() = state.value
                set(v) {
                    state.value = v
                    ViewPrefs.set(key, v)
                }
            override fun component1() = value
            override fun component2(): (String) -> Unit = { value = it }
        }
    }
}

/** For enum filters: falls back to [default] if a saved name no longer exists. */
@Composable
inline fun <reified E : Enum<E>> rememberEnumPref(key: String, default: E): MutableState<E> {
    val raw = rememberPref(key, default.name)
    return remember(key) {
        object : MutableState<E> {
            override var value: E
                get() = enumValues<E>().firstOrNull { it.name == raw.value } ?: default
                set(v) {
                    raw.value = v.name
                }
            override fun component1() = value
            override fun component2(): (E) -> Unit = { value = it }
        }
    }
}

// ---------- Updated time and offline banner (shown under each tab's title) ----------

data class OfflineService(val name: String, val error: String)

/** What the tab around a page knows: when data last arrived and which of its services can't be reached. */
data class TabInfo(val updatedAt: Long, val offline: List<OfflineService>, val retry: () -> Unit)

val LocalTabInfo = compositionLocalOf<TabInfo?> { null }

@Composable
fun TabInfoLinesPublic(info: TabInfo) = TabInfoLines(info)

@Composable
internal fun TabInfoLines(info: TabInfo) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    if (info.updatedAt > 0) {
        val ago = Fmt.ago(Instant.ofEpochMilli(info.updatedAt)).ifBlank { "just now" }
        Text("Updated $ago · pull down to refresh", color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
    info.offline.forEach { o ->
        Row(
            Modifier.padding(top = 10.dp).fillMaxWidth().glass(RoundedCornerShape(14.dp), fill = Palette.Red.copy(alpha = 0.10f))
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.CloudOff, null, tint = Palette.Red, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text("Can't reach ${o.name}", color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                com.wellsey.rudder.ui.theme.Say.offline(o.name)?.let { Text(it, color = Palette.Dim, fontSize = 13.sp) }
                if (o.error.isNotBlank()) Text(o.error, color = Palette.Dim, fontSize = 12.sp, maxLines = 2)
            }
            Text("Try again", color = Palette.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.press(onClick = info.retry).padding(6.dp))
        }
    }
}

// ---------- Undo ----------

/** Something about to happen, with a few seconds to take it back. [keys] hide the item from lists meanwhile. */
data class Pending(val id: Long, val message: String, val keys: Set<String>, val done: (String?) -> Unit, val commit: suspend () -> String?)

object Undo {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _current = MutableStateFlow<Pending?>(null)
    val current: StateFlow<Pending?> = _current
    private val _hidden = MutableStateFlow<Set<String>>(emptySet())
    /** Keys of things waiting to be removed: lists leave them out. */
    val hidden: StateFlow<Set<String>> = _hidden
    private var job: Job? = null

    /** Shows [message] with Undo; after a few seconds runs [commit] (which returns an error, or null). */
    fun later(message: String, keys: Set<String>, done: (String?) -> Unit = {}, commit: suspend () -> String?) {
        flush()
        val p = Pending(System.nanoTime(), message, keys, done, commit)
        _current.value = p
        _hidden.value = _hidden.value + keys
        job = scope.launch {
            delay(5000)
            run(p)
        }
    }

    fun undo() {
        val p = _current.value ?: return
        job?.cancel()
        _current.value = null
        _hidden.value = _hidden.value - p.keys
    }

    /** Commits whatever's waiting now (e.g. when another removal starts). */
    fun flush() {
        val p = _current.value ?: return
        job?.cancel()
        scope.launch { run(p) }
    }

    private suspend fun run(p: Pending) {
        if (_current.value?.id == p.id) _current.value = null
        val err = runCatching { p.commit() }.getOrElse { it.message ?: "Something went wrong" }
        // Leave it hidden briefly so it doesn't flash back before the list refreshes.
        delay(if (err == null) 4000 else 0)
        _hidden.value = _hidden.value - p.keys
        p.done(err)
    }
}

@Composable
fun UndoBar(modifier: Modifier = Modifier) {
    val p by Undo.current.collectAsState()
    AnimatedVisibility(p != null, modifier, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        val last = remember { mutableStateOf<Pending?>(null) }
        p?.let { last.value = it }
        val shown = last.value ?: return@AnimatedVisibility
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().glass(RoundedCornerShape(16.dp), fill = Palette.Bg.copy(alpha = 0.96f))
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(shown.message, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 2)
            Text("Undo", color = Palette.Accent, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.press { Buzz.tick(); Undo.undo() }.padding(12.dp))
        }
    }
}


// ---------- Switching pages inside a tab ----------

/**
 * The pages of the tab you're in (Library: Shows, Films, Music, Books) or, on a page inside
 * Server, a way back to Server's overview. Shown under each page's title.
 */
data class SectionSwitchInfo(val pages: List<Pair<String, Boolean>>, val onPick: (Int) -> Unit, val back: (() -> Unit)? = null, val backLabel: String = "")

val LocalSectionSwitch = compositionLocalOf<SectionSwitchInfo?> { null }

@Composable
fun SectionBack() {
    val info = LocalSectionSwitch.current ?: return
    val back = info.back ?: return
    Row(
        Modifier.press { back() }.padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.ChevronLeft, null, tint = Palette.Accent, modifier = Modifier.size(22.dp))
        Text(info.backLabel, color = Palette.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SectionSwitchRow() {
    val info = LocalSectionSwitch.current ?: return
    if (info.back != null || info.pages.size < 2) return
    androidx.compose.foundation.lazy.LazyRow(
        Modifier.padding(top = 12.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        items(info.pages.size) { i ->
            val (label, on) = info.pages[i]
            Text(
                label,
                color = if (on) Palette.OnAccent else Palette.Text, fontWeight = FontWeight.Bold, style = centred(15.sp),
                modifier = Modifier.press { if (!on) { Buzz.tick(); info.onPick(i) } }
                    .clip(RoundedCornerShape(50)).background(if (on) Palette.Accent else Palette.Wash.copy(alpha = 0.08f))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            )
        }
    }
}


// ---------- Pop-up sheets that don't close by accident ----------

/**
 * A pop-up sheet's state that only closes when you mean it: Back, a tap outside, or dragging it at least halfway down.
 * A small nudge or a flick while scrolling inside it springs back.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun rememberSteadySheetState(): androidx.compose.material3.SheetState {
    val holder = remember { arrayOfNulls<androidx.compose.material3.SheetState>(1) }
    val rest = remember { floatArrayOf(Float.MAX_VALUE) }
    val screen = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val state = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { v ->
        if (v != androidx.compose.material3.SheetValue.Hidden) true
        else {
            val top = rest[0]
            val at = runCatching { holder[0]!!.requireOffset() }.getOrDefault(top)
            // Resting where it opened means Back or a tap outside; otherwise it has to have been dragged well down.
            top == Float.MAX_VALUE || at <= top + 12f || at >= top + (screen - top) * 0.5f
        }
    })
    holder[0] = state
    androidx.compose.runtime.LaunchedEffect(state) {
        androidx.compose.runtime.snapshotFlow { runCatching { state.requireOffset() }.getOrNull() }.collect { o ->
            if (o != null && state.currentValue == androidx.compose.material3.SheetValue.Expanded) rest[0] = minOf(rest[0], o)
        }
    }
    return state
}

// ---------- Quick actions (long-press) ----------

data class QuickAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val danger: Boolean = false, val run: () -> Unit)

/** A short menu from the bottom of the screen: what you can do with the thing you long-pressed. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun QuickActions(title: String, subtitle: String = "", actions: List<QuickAction>, onDismiss: () -> Unit) {
    val sheet = rememberSteadySheetState()
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = Palette.Bg) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text(title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            if (subtitle.isNotBlank()) Text(subtitle, color = Palette.Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
            actions.forEach { a ->
                Row(
                    Modifier.fillMaxWidth().press { onDismiss(); a.run() }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    a.icon?.let { Icon(it, null, tint = if (a.danger) Palette.Red else Palette.Accent, modifier = Modifier.size(24.dp)) }
                    Text(a.label, color = if (a.danger) Palette.Red else Palette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = if (a.icon != null) 16.dp else 0.dp))
                }
            }
        }
    }
}


// ---------- First-time explanations ----------

/** The page you're on and a line explaining it, shown once until dismissed. */
data class PageHint(val key: String, val text: String)

val LocalPageHint = compositionLocalOf<PageHint?> { null }

@Composable
fun FirstTimeHint() {
    val hint = LocalPageHint.current ?: return
    var gone by remember(hint.key) { mutableStateOf(ViewPrefs.get("hint." + hint.key, "") == "seen") }
    if (gone) return
    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth().glass(RoundedCornerShape(14.dp), fill = Palette.Accent.copy(alpha = 0.10f))
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(hint.text, color = Palette.Text, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = { ViewPrefs.set("hint." + hint.key, "seen"); gone = true }) {
            Icon(androidx.compose.material.icons.Icons.Rounded.Close, "Got it", tint = Palette.Dim)
        }
    }
}
