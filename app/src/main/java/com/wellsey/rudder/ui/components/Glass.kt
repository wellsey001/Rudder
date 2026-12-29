package com.wellsey.rudder.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wellsey.rudder.R
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.theme.LocalRudder

object Palette {
    val Green = Color(0xFF34C759)
    val Red = Color(0xFFFF453A)
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.accent
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.onAccent
    val Text: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.text
    val Dim: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.dim
    val Faint: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.faint
    val Wash: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.wash
    val Bar: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.bar
    val Bg: Color @Composable @ReadOnlyComposable get() = LocalRudder.current.bg
    val Amber: Color @Composable @ReadOnlyComposable
        get() = if (LocalRudder.current.isLight) Color(0xFFB45309) else Color(0xFFFFB020)
}

@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp), fill: Color = LocalRudder.current.card): Modifier {
    val t = LocalRudder.current
    // Inside a Group the group is the card, so plain rows don't draw another one.
    if (LocalInGroup.current && fill == t.card) return this
    val sh = if (t.square) androidx.compose.ui.graphics.RectangleShape else shape
    return this.clip(sh).background(fill)
        .border(t.borderW, Brush.verticalGradient(listOf(t.edgeTop, t.edgeBottom)), sh)
}

fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val theme = LocalRudder.current
    val tr = rememberInfiniteTransition(label = "bg")
    val p by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
    Box(
        modifier.fillMaxSize().background(theme.bg).drawBehind {
            val w = size.width
            val h = size.height
            fun glow(c: Color, x: Float, y: Float, r: Float) =
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(x, y), radius = r), r, Offset(x, y))
            if (theme.backdrop != com.wellsey.rudder.ui.theme.Backdrop.None) {
                glow(theme.glows[0], w * (0.1f + 0.3f * p), h * 0.1f, w * 0.9f)
                glow(theme.glows[1], w * (0.95f - 0.25f * p), h * 0.5f, w * 0.9f)
                glow(theme.glows[2], w * (0.3f + 0.2f * p), h * 0.95f, w * 0.85f)
            }
            when (theme.backdrop) {
                com.wellsey.rudder.ui.theme.Backdrop.Grid -> {
                    // A neon floor running off to the horizon, sliding slowly towards you.
                    val top = h * 0.62f
                    val line = theme.accent.copy(alpha = 0.35f)
                    for (i in 0..14) {
                        val f = ((i + p * 2f) % 15f) / 15f
                        val y = top + (h - top) * f * f
                        drawLine(line, Offset(0f, y), Offset(w, y), 2f)
                    }
                    for (i in -8..8) drawLine(line, Offset(w / 2, top), Offset(w / 2 + i * w / 4f, h), 2f)
                    drawLine(Color(0xFF00E5FF).copy(alpha = 0.6f), Offset(0f, top), Offset(w, top), 3f)
                }
                com.wellsey.rudder.ui.theme.Backdrop.Scanlines -> {
                    val line = theme.text.copy(alpha = 0.05f)
                    var y = 0f
                    while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 2f); y += 6f }
                }
                com.wellsey.rudder.ui.theme.Backdrop.Grain -> {
                    val rnd = java.util.Random(7)
                    val dot = theme.text.copy(alpha = 0.06f)
                    repeat(600) { drawCircle(dot, 1.6f, Offset(rnd.nextFloat() * w, rnd.nextFloat() * h)) }
                }
                else -> Unit
            }
        },
        content = content
    )
}

/** The wheel badge and "rudder" wordmark. */
@Composable
fun Wordmark(subtitle: String?, modifier: Modifier = Modifier, spinning: Boolean = false) {
    val t = LocalRudder.current
    Column(modifier.padding(top = 8.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedLogo(44.dp, spinning)
            Spacer(Modifier.width(10.dp))
            Text("rudder", color = t.text, fontSize = 36.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.2).sp)
        }
        if (subtitle != null) Text(subtitle, color = t.dim, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 8.dp, bottom = 12.dp)) {
        SectionBack()
        val search = LocalOpenSearch.current
        if (search == null) Text(title, color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
        else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, modifier = Modifier.weight(1f))
            IconButton(onClick = search) { Icon(androidx.compose.material.icons.Icons.Rounded.Search, "Search everything", tint = Palette.Text) }
        }
        if (subtitle != null) Text(subtitle, color = Palette.Dim, fontSize = 15.sp)
        com.wellsey.rudder.ui.theme.Say.title(title)?.let {
            Text(it, color = Palette.Faint, fontSize = 14.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, modifier = Modifier.padding(top = 2.dp))
        }
        // On a tab: the pages inside it, when it last updated, and any of its services that can't be reached.
        SectionSwitchRow()
        LocalTabInfo.current?.let { TabInfoLines(it) }
        FirstTimeHint()
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    // One style for every section title in the app, in plain sentence case.
    val words = if (text.length > 3 && text == text.uppercase()) text.lowercase().replaceFirstChar { it.uppercase() } else text
    Text(words, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = modifier.padding(top = 24.dp, bottom = 10.dp))
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().glass().padding(16.dp)) { Text(text, color = Palette.Dim, fontSize = 14.sp) }
}

fun serviceIcon(t: ServiceType): ImageVector = when (t) {
    ServiceType.SONARR -> Icons.Rounded.Tv
    ServiceType.RADARR -> Icons.Rounded.Movie
    ServiceType.PROWLARR -> Icons.Rounded.Search
    ServiceType.SEERR -> Icons.Rounded.Inbox
    ServiceType.JELLYFIN -> Icons.Rounded.PlayCircle
    ServiceType.QBITTORRENT -> Icons.Rounded.Download
    ServiceType.JELLYSTAT -> Icons.Rounded.Insights
    ServiceType.UNRAID -> Icons.Rounded.Dns
    ServiceType.LIDARR -> Icons.Rounded.MusicNote
    ServiceType.BAZARR -> Icons.Rounded.Subtitles
    ServiceType.SABNZBD, ServiceType.NZBGET -> Icons.Rounded.CloudDownload
    ServiceType.TRANSMISSION, ServiceType.DELUGE -> Icons.Rounded.Download
    ServiceType.JACKETT, ServiceType.NZBHYDRA -> Icons.Rounded.TravelExplore
    ServiceType.PLEX, ServiceType.EMBY -> Icons.Rounded.PlayCircle
    ServiceType.TAUTULLI -> Icons.Rounded.BarChart
    ServiceType.TDARR -> Icons.Rounded.Transform
    ServiceType.UPTIME_KUMA -> Icons.Rounded.MonitorHeart
    ServiceType.PORTAINER -> Icons.Rounded.ViewInAr
    ServiceType.AUDIOBOOKSHELF -> Icons.Rounded.Headphones
}

@Composable
fun ServiceBadge(t: ServiceType, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(t.colour).copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(serviceIcon(t), null, tint = Color(t.colour), modifier = Modifier.size(size * 0.55f))
    }
}

/** A poster from the web, with a soft placeholder while it loads. */
@Composable
fun Poster(url: String?, modifier: Modifier = Modifier, corner: Dp = 14.dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(Palette.Wash.copy(alpha = 0.08f))) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Set on tabs: a search button beside every page's title. */
val LocalOpenSearch = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

@Composable
fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (on) Palette.OnAccent else Palette.Text,
        fontWeight = FontWeight.Medium, style = centred(13.sp),
        modifier = Modifier.press { if (!on) Buzz.tick(); onClick() }.clip(RoundedCornerShape(50)).background(if (on) Palette.Accent else Palette.Wash.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    )
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onSearch: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = Palette.Faint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, color = Palette.Faint, fontSize = 16.sp)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = Palette.Text, fontSize = 16.sp),
                cursorBrush = SolidColor(Palette.Accent), modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = if (onSearch != null) androidx.compose.ui.text.input.ImeAction.Search else androidx.compose.ui.text.input.ImeAction.Default
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch?.invoke() })
            )
        }
        if (value.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", tint = Palette.Faint, modifier = Modifier.press { onChange("") }.size(20.dp))
    }
}

/** A thin progress bar. */
@Composable
fun Progress(value: Float, modifier: Modifier = Modifier, colour: Color = Palette.Accent) {
    Box(modifier.fillMaxWidth().clip(CircleShape).background(Palette.Wash.copy(alpha = 0.10f))) {
        Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).clip(CircleShape).background(colour).padding(vertical = 2.dp))
    }
}

/**
 * Makes something tappable with a little squash: it shrinks and dims while pressed, then springs
 * back. Put it first in the chain so the whole thing (background, border and all) moves together.
 */
/** [press], plus a long-press (with a buzz) for quick actions. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.pressLong(onLongClick: () -> Unit, onClick: () -> Unit): Modifier = composed {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed) 0.94f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 700f), label = "press"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (pressed) 0.88f else 1f
    }.combinedClickable(
        interactionSource = source, indication = null, onClick = onClick,
        onLongClick = { Buzz.ok(); onLongClick() },
    )
}

fun Modifier.press(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed && enabled) 0.94f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 700f), label = "press"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (pressed && enabled) 0.88f else 1f
    }.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

/**
 * For numbers and short labels inside badges, pills and little tiles: no font padding and the line
 * trimmed to the text itself, so it sits in the middle instead of a touch low.
 */
fun centred(size: androidx.compose.ui.unit.TextUnit) = androidx.compose.ui.text.TextStyle(
    fontSize = size,
    lineHeight = size,
    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
        androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
    ),
)
