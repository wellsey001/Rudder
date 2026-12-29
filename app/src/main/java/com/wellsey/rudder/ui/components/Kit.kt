package com.wellsey.rudder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Rudder's building blocks. Every page is made from these, so spacing, sizes and colours line up everywhere:
 * a page title, section titles, grouped lists (one card, rows split by hairlines), stat tiles, chips,
 * alert banners and poster shelves.
 */

/** The spacing scale. Pages keep to these. */
object Gap {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    /** Space from the screen edge to the content. */
    val page = 20.dp
}

/** True inside a [Group]: rows drawn there skip their own card, because the group is the card. */
val LocalInGroup = compositionLocalOf { false }

/** A title above a block of a page, with an optional action on the right ("See all", "Edit"). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, color = Palette.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.press(onClick = onAction).padding(4.dp))
        }
    }
}

/**
 * One card holding several rows, split by thin lines: the tidy way to show a list of settings, services or downloads.
 * Rows inside that use [glass] lose their own card automatically.
 */
@Composable
fun Group(modifier: Modifier = Modifier, title: String? = null, action: String? = null, onAction: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) SectionTitle(title, action = action, onAction = onAction)
        val line = Palette.Wash.copy(alpha = 0.09f)
        Box(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp))) {
            CompositionLocalProvider(LocalInGroup provides true) { Divided(line, content) }
        }
    }
}

/** Stacks rows and draws a hairline between each, leaving out rows that drew nothing. */
@Composable
private fun Divided(line: Color, content: @Composable () -> Unit) {
    val tops = remember { ArrayList<Float>() }
    Layout(
        content,
        Modifier.fillMaxWidth().drawWithContent {
            drawContent()
            val inset = 16.dp.toPx()
            for (y in tops) drawLine(line, Offset(inset, y), Offset(size.width, y), 1.dp.toPx())
        }
    ) { measurables, c ->
        val loose = c.copy(minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val attached = measurables.map { it.layoutId == ATTACHED }
        // Gaps left over from before rows were grouped (Spacers) are dropped: the lines do that job now.
        val gap = 14.dp.roundToPx()
        val keep = placeables.indices.filter { placeables[it].height > 0 && (attached[it] || placeables[it].height > gap || placeables[it].width > gap * 3) }
        val width = c.maxWidth
        var y = 0
        tops.clear()
        keep.forEach { i -> if (y > 0 && !attached[i]) tops += y.toFloat(); y += placeables[i].height }
        layout(width, y) {
            var at = 0
            keep.forEach { i -> placeables[i].place(0, at); at += placeables[i].height }
        }
    }
}

/** Put on something in a [Group] that belongs to the row above it (its options), so no line is drawn between them. */
const val ATTACHED = "attached"

/** A row in a list: an icon, a title, a line under it, and something on the right (a switch, a value, an arrow). */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tint: Color = Palette.Accent,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    danger: Boolean = false,
    subtitleColour: Color = Palette.Dim,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val tap = when {
        onClick != null && onLongClick != null -> Modifier.pressLong(onLongClick = onLongClick, onClick = onClick)
        onClick != null -> Modifier.press(enabled = enabled, onClick = onClick)
        else -> Modifier
    }
    Row(
        Modifier.fillMaxWidth().then(tap).then(if (LocalInGroup.current) Modifier else Modifier.glass(RoundedCornerShape(18.dp)))
            .heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(14.dp)) }
        else if (icon != null) { IconTile(icon, if (danger) Palette.Red else tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = if (danger) Palette.Red else if (enabled) Palette.Text else Palette.Faint, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = subtitleColour, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 1.dp))
        }
        if (trailing != null) { Spacer(Modifier.width(10.dp)); trailing() }
        else if (onClick != null) Icon(Icons.Rounded.ChevronRight, null, tint = Palette.Faint)
    }
}

/** A small rounded square with an icon in it, in the row's colour. */
@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Dp = 34.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.58f))
    }
}

/** A tile with one number that matters, for the Home and Server dashboards. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, sub: String? = null, icon: ImageVector? = null, tint: Color = Palette.Accent, onClick: (() -> Unit)? = null) {
    Column(
        modifier.then(if (onClick != null) Modifier.press(onClick = onClick) else Modifier).glass(RoundedCornerShape(20.dp)).padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
            Text(label, color = Palette.Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(value, color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        if (!sub.isNullOrBlank()) Text(sub, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small tile: a number and a word under it. Four fit across a phone. */
@Composable
fun MiniTile(value: String, label: String, icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Palette.Accent, alert: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.press(onClick = onClick).glass(RoundedCornerShape(16.dp)).padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (alert) Palette.Amber else tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(value, color = if (alert) Palette.Amber else Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
        Text(label, color = Palette.Dim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Two tiles side by side. */
@Composable
fun TileRow(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** A short coloured label: "Got it", "Problem", "Importing". */
@Composable
fun Chip(text: String, tint: Color, modifier: Modifier = Modifier) {
    Text(
        text, color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(tint.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 4.dp)
    )
}

/** A small round dot: green for fine, amber for needs a look, red for broken. */
@Composable
fun StatusDot(colour: Color, size: Dp = 8.dp) = Box(Modifier.size(size).clip(CircleShape).background(colour))

/** Something that needs you: a coloured strip with a dot, a sentence and an action word. */
@Composable
fun Banner(text: String, action: String, tint: Color, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().press(onClick = onClick).clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.13f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) leading() else StatusDot(tint)
        Spacer(Modifier.width(10.dp))
        Text(text, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(action, color = tint, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

/** One poster on a [Shelf]. */
data class ShelfItem(
    val key: String,
    val poster: String?,
    val title: String,
    val caption: String,
    val badge: String? = null,
    val badgeTint: Color? = null,
    val progress: Float? = null,
    val onClick: () -> Unit,
)

/** A row of posters you scroll sideways: recently added, coming up, downloading. */
@Composable
fun Shelf(items: List<ShelfItem>, modifier: Modifier = Modifier, width: Dp = 112.dp, edge: Dp = Gap.page) {
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = edge), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items, key = { it.key }) { s ->
            Column(Modifier.width(width).press(onClick = s.onClick)) {
                Box(Modifier.fillMaxWidth().height(width * 1.5f)) {
                    Poster(s.poster, Modifier.fillMaxSize())
                    if (s.poster == null) {
                        Text(s.title, color = Palette.Text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 16.sp,
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
                    }
                    if (s.badge != null) Chip(s.badge, s.badgeTint ?: Palette.Accent, Modifier.padding(6.dp).background(Palette.Bg.copy(alpha = 0.55f), RoundedCornerShape(50)))
                }
                if (s.progress != null) Progress(s.progress, Modifier.padding(top = 6.dp))
                Text(s.title, color = Palette.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                Text(s.caption, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
