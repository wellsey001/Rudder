package com.wellsey.rudder.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun svg(d: String): Path = PathParser().parsePathString(d).toPath()

/** The skull-and-crossbones artwork, in a 300 × 260 box. Built once. */
private class FlagArt {
    val shape = svg("M40 30 L240 30 L235 43 L241 57 L233 70 L240 86 L232 101 L239 117 L234 136 L240 154 L40 154 Z")
    val cranium = svg("M140 38 C115 38 102 55 102 76 C102 89 108 97 116 101 L118 107 L162 107 L164 101 C172 97 178 89 178 76 C178 55 165 38 140 38 Z")
    val jaw = svg("M118 114 L162 114 L160 121 C158 126 152 129 140 129 C128 129 122 126 120 121 Z")
    val temple = svg("M163 50 C174 58 178 70 177 80 C176 88 172 94 166 98 C171 88 172 70 163 50 Z")
    val cheeks = svg("M110 88 Q116 93 124 92 M170 88 Q164 93 156 92")
    val eyeL = svg("M115 72 C115 64 124 61 131 65 C136 68 136 76 132 81 C128 86 117 85 115 78 Z")
    val eyeR = svg("M165 72 C165 64 156 61 149 65 C144 68 144 76 148 81 C152 86 163 85 165 78 Z")
    val nose = svg("M140 84 C137 88 134 93 135 96 C136 98 139 97 140 95 C141 97 144 98 145 96 C146 93 143 88 140 84 Z")
    val crack = svg("M127 43 l4 6 -3 5 4 6 -1 4")
    val boneShade = svg("M-44 3.2 Q0 1.2 44 3.2")
    val hem = svg("M46 34 V150")
    val sea = svg("M-60 236 q15 -9 30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0 t30 0")
    val upperGaps = listOf(127.2f, 133.6f, 139.2f, 144.8f, 151.2f)
    val lowerGaps = listOf(128.2f to 5f, 134.4f to 5.5f, 140.6f to 5.5f, 146.8f to 5f, 152.6f to 4.5f)
}

private val Cloth = Color(0xFF0B0F16)
private val Bone = Color(0xFFEDE6D6)
private val BoneShadow = Color(0xFFC9BFA8)
private val BoneSide = Color(0xFFD3C9B2)
private const val STRIPS = 26

private fun DrawScope.drawArt(a: FlagArt, hole: Color) {
    drawPath(a.shape, Cloth)
    drawPath(a.hem, Color(0xFF1E2836), style = Stroke(1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f))))
    // Crossbones, behind the skull.
    for (angle in listOf(28f, -28f)) {
        withTransform({
            translate(140f, 110f)
            rotate(angle, pivot = Offset.Zero)
        }) {
            drawRoundRect(Bone, Offset(-50f, -4.5f), Size(100f, 9f), CornerRadius(4f))
            for (x in listOf(-55f, 55f)) for (y in listOf(-5.5f, 5.5f)) drawCircle(Bone, 7f, Offset(x, y))
            drawPath(a.boneShade, BoneShadow, style = Stroke(1.6f, cap = StrokeCap.Round))
        }
    }
    // The skull, with a dark outline that cuts it out from the bones.
    val outline = Stroke(4f, join = StrokeJoin.Round)
    drawPath(a.cranium, Cloth, style = outline)
    drawPath(a.jaw, Cloth, style = outline)
    drawRoundRect(Cloth, Offset(121f, 106f), Size(38f, 7.5f), CornerRadius(1.5f), style = outline)
    drawPath(a.cranium, Bone)
    drawPath(a.jaw, Bone)
    drawRoundRect(Bone, Offset(121f, 106f), Size(38f, 7.5f), CornerRadius(1.5f))
    drawPath(a.temple, BoneSide)
    drawPath(a.cheeks, BoneShadow, style = Stroke(2f, cap = StrokeCap.Round))
    drawPath(a.eyeL, Cloth)
    drawPath(a.eyeR, Cloth)
    drawPath(a.nose, Cloth)
    a.upperGaps.forEach { x -> drawRect(Cloth, Offset(x, 106f), Size(1.6f, 7.5f)) }
    a.lowerGaps.forEach { (x, h) -> drawRect(Cloth, Offset(x, 114f), Size(1.5f, h)) }
    drawCircle(Color(0xFF3A4556), 1.6f, Offset(124f, 73f))
    drawCircle(Color(0xFF3A4556), 1.6f, Offset(156f, 73f))
    drawPath(a.crack, Cloth, style = Stroke(1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    // Bullet holes show whatever is behind the flag.
    drawCircle(hole, 2.6f, Offset(214f, 136f))
    drawCircle(hole, 1.8f, Offset(226f, 48f))
}

/** A skull-and-crossbones flag rippling in the wind, over a rolling sea. */
@Composable
fun PirateFlag(modifier: Modifier = Modifier) {
    val art = remember { FlagArt() }
    val accent = Palette.Accent
    val bg = Palette.Bg
    val sea = Palette.Faint.copy(alpha = 0.6f)
    val tr = rememberInfiniteTransition(label = "flag")
    val wave by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing)), label = "wave")
    val roll by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "roll")
    val stripW = 200f / STRIPS

    Canvas(modifier.size(300.dp, 260.dp).semantics { contentDescription = "A pirate flag rippling in the wind" }) {
        val s = size.width / 300f
        withTransform({ scale(s, s, pivot = Offset.Zero) }) {
            clipRect(0f, 0f, 300f, 260f) {
                translate(roll * 60f, 0f) { drawPath(art.sea, sea, style = Stroke(3f, cap = StrokeCap.Round)) }
            }
            drawRoundRect(Color(0xFF8A6A48), Offset(34f, 18f), Size(7f, 222f), CornerRadius(3.5f))
            drawCircle(accent, 6f, Offset(37.5f, 16f))
            // The flag is cut into thin strips that rise and fall a little out of step, so a wave
            // runs from the pole to the torn end, which flaps the most.
            for (i in 0 until STRIPS) {
                val x = 40f + i * stripW
                val p = wave - i * 0.07f / 1.7f
                val amp = 1f + i * 0.42f
                val dy = -amp * cos(2 * PI * p).toFloat()
                val shade = (0.14f + 0.14f * sin(2 * PI * p).toFloat()).coerceIn(0f, 0.28f)
                clipRect(x - 0.4f, 0f, x + stripW + 0.4f, 260f) {
                    translate(0f, dy) {
                        drawArt(art, bg)
                        drawPath(art.shape, Color.Black.copy(alpha = shade))
                    }
                }
            }
        }
    }
}

/** The loading state for release searches: "Searching the High Seas…". */
@Composable
fun HighSeasLoading(modifier: Modifier = Modifier, found: Boolean = false) {
    val mood = rememberShipMood(found)
    val tr = rememberInfiniteTransition(label = "dots")
    val dot by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "dot")
    Column(modifier.fillMaxWidth().padding(top = 24.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        PirateShip(Modifier.size(270.dp, 270.dp), mood)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                when (mood) { ShipMood.Happy -> "Land ho!"; ShipMood.Sleepy -> "Still searching the High Seas"; else -> "Searching the High Seas" },
                color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold
            )
            if (mood != ShipMood.Happy) for (i in 0 until 3) {
                // Each dot brightens in turn.
                val p = ((dot - i * 0.17f) % 1f + 1f) % 1f
                val a = if (p < 0.4f) 0.2f + 0.8f * (p / 0.4f) else 1f - 0.8f * ((p - 0.4f) / 0.6f)
                Text(".", color = Palette.Text.copy(alpha = a), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}
