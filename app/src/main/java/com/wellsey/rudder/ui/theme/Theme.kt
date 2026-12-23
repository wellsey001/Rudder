package com.wellsey.rudder.ui.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Mode(val label: String) { System("Match system"), Dark("Dark"), Light("Light") }

enum class Accent(val label: String, val dark: Long, val light: Long) {
    Coral("Coral", 0xFFFF8A4C, 0xFFE0602A),
    Teal("Teal", 0xFF2DD4BF, 0xFF0D9488),
    Sky("Sky", 0xFF38BDF8, 0xFF0284C7),
    Violet("Violet", 0xFFA78BFA, 0xFF7C3AED),
    Gold("Gold", 0xFFFBBF24, 0xFFB45309),
    Rose("Rose", 0xFFFB7185, 0xFFE11D48),
}

@Immutable
data class RudderColors(
    val isLight: Boolean,
    val bg: Color,
    val glows: List<Color>,
    val text: Color,
    val dim: Color,
    val faint: Color,
    val accent: Color,
    val onAccent: Color,
    val wash: Color,
    val card: Color,
    val edgeTop: Color,
    val edgeBottom: Color,
    val bar: Color,
    val popup: Color,
    /** The skin this came from, and the extras that make the silly ones look the part. */
    val skin: Skin = Skin.Standard,
    val font: androidx.compose.ui.text.font.FontFamily? = null,
    val square: Boolean = false,
    val borderW: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp(1f),
    val backdrop: Backdrop = Backdrop.Glow,
)

fun darkColors(accent: Accent) = RudderColors(
    isLight = false,
    bg = Color(0xFF081019),
    glows = listOf(Color(accent.dark).copy(alpha = 0.30f), Color(0x4D2563EB), Color(0x3314B8A6)),
    text = Color.White,
    dim = Color(0xB3FFFFFF),
    faint = Color(0x73FFFFFF),
    accent = Color(accent.dark),
    onAccent = Color(0xFF0B1020),
    wash = Color.White,
    card = Color(0x14FFFFFF),
    edgeTop = Color(0x38FFFFFF),
    edgeBottom = Color(0x0AFFFFFF),
    bar = Color(0xE6111A28),
    popup = Color(0xFF172234),
)

fun lightColors(accent: Accent) = RudderColors(
    isLight = true,
    bg = Color(0xFFF1F4F8),
    glows = listOf(Color(accent.light).copy(alpha = 0.22f), Color(0x3393C5FD), Color(0x335EEAD4)),
    text = Color(0xFF0F1B2D),
    dim = Color(0xB30F1B2D),
    faint = Color(0x800F1B2D),
    accent = Color(accent.light),
    onAccent = Color.White,
    wash = Color.Black,
    card = Color(0xB3FFFFFF),
    edgeTop = Color(0xFFFFFFFF),
    edgeBottom = Color(0x1A0F1B2D),
    bar = Color(0xF2FFFFFF),
    popup = Color(0xFFFFFFFF),
)

val LocalRudder = staticCompositionLocalOf { darkColors(Accent.Coral) }

object Looks {
    private var prefs: SharedPreferences? = null
    private val _mode = MutableStateFlow(Mode.System)
    val mode: StateFlow<Mode> = _mode
    private val _accent = MutableStateFlow(Accent.Coral)
    val accent: StateFlow<Accent> = _accent
    private val _skin = MutableStateFlow(Skin.Standard)
    val skin: StateFlow<Skin> = _skin
    private val _rude = MutableStateFlow(Rudeness.Cheeky)
    val rude: StateFlow<Rudeness> = _rude

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("look", Context.MODE_PRIVATE)
        prefs = p
        _mode.value = Mode.entries.firstOrNull { it.name == p.getString("mode", null) } ?: Mode.System
        _accent.value = Accent.entries.firstOrNull { it.name == p.getString("accent", null) } ?: Accent.Coral
        _skin.value = Skin.entries.firstOrNull { it.name == p.getString("skin", null) } ?: Skin.Standard
        _rude.value = Rudeness.entries.firstOrNull { it.name == p.getString("rude", null) } ?: Rudeness.Cheeky
    }

    /** Reads the saved look again, e.g. after restoring a backup. */
    fun reload(ctx: Context) {
        prefs = null
        init(ctx)
    }

    fun setMode(m: Mode) {
        _mode.value = m
        prefs?.edit()?.putString("mode", m.name)?.apply()
    }

    fun setSkin(k: Skin) {
        _skin.value = k
        prefs?.edit()?.putString("skin", k.name)?.apply()
    }

    fun setRude(r: Rudeness) {
        _rude.value = r
        prefs?.edit()?.putString("rude", r.name)?.apply()
    }

    fun setAccent(a: Accent) {
        _accent.value = a
        prefs?.edit()?.putString("accent", a.name)?.apply()
    }
}

@Composable
fun RudderTheme(content: @Composable () -> Unit) {
    val mode by Looks.mode.collectAsState()
    val accent by Looks.accent.collectAsState()
    val skin by Looks.skin.collectAsState()
    val dark = when (mode) {
        Mode.System -> isSystemInDarkTheme()
        Mode.Dark -> true
        Mode.Light -> false
    }
    // The accent picked for every app in Knock-Off, if there is one. The silly skins keep their own.
    val picked = com.wellsey.rudder.Suite.accent(androidx.compose.ui.platform.LocalContext.current)
    val ctx0 = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.remember { com.wellsey.rudder.Seasonal.load(ctx0) }
    val festive = com.wellsey.rudder.Seasonal.christmas && (skin == Skin.Standard || skin == Skin.Ruder)
    val colors = skinColors(skin, dark, accent).let {
        if (picked == 0 || festive || (skin != Skin.Standard && skin != Skin.Ruder)) it
        else it.copy(accent = Color(com.wellsey.rudder.Suite.tuned(picked, !it.isLight)))
    }.let {
        // Christmas: a pine-night background with red, gold and green glows, and a festive red.
        if (!festive) it
        else if (!it.isLight) it.copy(
            bg = Color(0xFF071A13), accent = Color(0xFFE23D4F), onAccent = Color.White,
            glows = listOf(Color(0x55D7263D), Color(0x40F5C451), Color(0x403BB273)),
        )
        else it.copy(
            accent = Color(0xFFC8102E), onAccent = Color.White,
            glows = listOf(Color(0x33D7263D), Color(0x30F5C451), Color(0x333BB273)),
        )
    }
    val base = if (!colors.isLight) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        background = colors.bg,
        onBackground = colors.text,
        surface = colors.popup,
        onSurface = colors.text,
        onSurfaceVariant = colors.dim,
        surfaceContainerLow = colors.popup,
        surfaceContainer = colors.popup,
        surfaceContainerHigh = colors.popup,
        outline = colors.faint,
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { w ->
                val c = WindowCompat.getInsetsController(w, view)
                c.isAppearanceLightStatusBars = colors.isLight
                c.isAppearanceLightNavigationBars = colors.isLight
            }
        }
    }
    CompositionLocalProvider(LocalRudder provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typographyFor(colors.font), content = content)
    }
}
