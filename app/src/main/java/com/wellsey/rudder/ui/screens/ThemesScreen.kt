package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.ui.components.Buzz
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.ui.theme.Looks
import com.wellsey.rudder.ui.theme.Rudeness
import com.wellsey.rudder.ui.theme.Say
import com.wellsey.rudder.ui.theme.Skin
import com.wellsey.rudder.ui.theme.skinColors

/** The Themes tab in Settings: a card for every skin, drawn in its own colours. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemesSettings() {
    val skin by Looks.skin.collectAsState()
    val rude by Looks.rude.collectAsState()
    val accent by Looks.accent.collectAsState()
    val mode by Looks.mode.collectAsState()
    val dark = when (mode) {
        com.wellsey.rudder.ui.theme.Mode.System -> androidx.compose.foundation.isSystemInDarkTheme()
        com.wellsey.rudder.ui.theme.Mode.Dark -> true
        com.wellsey.rudder.ui.theme.Mode.Light -> false
    }

    Column {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp).glass().padding(16.dp)) {
            com.wellsey.rudder.SeasonalSetting()
        }
        // What it sounds like right now.
        Say.greeting()?.let {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).glass().padding(16.dp)) {
                Text("Right now it says", color = Palette.Faint, fontSize = 12.sp)
                Text(it, color = Palette.Text, fontSize = 16.sp, fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (skin == Skin.Ruder) {
            SectionHeader("How rude?")
            Column(Modifier.fillMaxWidth().glass().padding(16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Rudeness.entries.forEach { r -> Pill(r.label, rude == r) { Looks.setRude(r) } }
                }
                Text(rude.blurb, color = Palette.Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                Text(
                    "Real problems are never hidden: a broken service or a failing disk still says exactly what's wrong, with the insult added on.",
                    color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        SectionHeader("Sensible")
        Grid(Skin.entries.filter { !it.silly }, skin, dark, accent)
        SectionHeader("Silly")
        Grid(Skin.entries.filter { it.silly }, skin, dark, accent)
        Text(
            "Light and dark mode and your accent colour apply to Standard, True Black and Ruder. The rest have their own colours.",
            color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
private fun Grid(list: List<Skin>, current: Skin, dark: Boolean, accent: com.wellsey.rudder.ui.theme.Accent) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        list.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { k -> SkinCard(k, k == current, dark, accent, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SkinCard(k: Skin, on: Boolean, dark: Boolean, accent: com.wellsey.rudder.ui.theme.Accent, modifier: Modifier) {
    val c = skinColors(k, dark, accent)
    val shape = if (c.square) RectangleShape else RoundedCornerShape(18.dp)
    val inner = if (c.square) RectangleShape else RoundedCornerShape(10.dp)
    Column(
        modifier.press { Buzz.ok(); Looks.setSkin(k) }.clip(shape)
            .background(Brush.verticalGradient(listOf(c.glows[0].copy(alpha = (c.glows[0].alpha * 2).coerceAtMost(1f)).compositeOver(c.bg), c.bg)))
            .border(if (on) 3.dp else c.borderW, if (on) Palette.Accent else c.edgeTop, shape)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(k.label, color = c.text, fontFamily = c.font, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (on) Icon(Icons.Rounded.CheckCircle, "In use", tint = Palette.Accent, modifier = Modifier.size(18.dp))
        }
        // A tiny card and button, drawn the way this skin draws them.
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(26.dp).clip(inner).background(c.card)
                    .border(c.borderW, Brush.verticalGradient(listOf(c.edgeTop, c.edgeBottom)), inner)
            )
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(22.dp).clip(if (c.square) RectangleShape else CircleShape).background(c.accent))
        }
        Text(k.blurb, color = c.dim, fontFamily = c.font, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun androidx.compose.ui.graphics.Color.compositeOver(bg: androidx.compose.ui.graphics.Color) =
    androidx.compose.ui.graphics.Color(
        red = red * alpha + bg.red * (1 - alpha),
        green = green * alpha + bg.green * (1 - alpha),
        blue = blue * alpha + bg.blue * (1 - alpha),
    )
