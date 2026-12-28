package com.wellsey.rudder.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** How the ship is feeling: bobbing along, dozing off on a long search, or hopping for joy at results. */
enum class ShipMood { Sailing, Sleepy, Happy }

private fun p(d: String): Path = PathParser().parsePathString(d).toPath()

/** Chubby Chops: the artwork in a 280 × 280 box. Built once. */
private class ShipArt {
    val hull = p("M62,196 Q60,180 78,178 H206 Q224,180 222,196 Q214,246 142,248 Q70,246 62,196 Z")
    val plank = p("M66,200 Q142,214 218,200")
    val prow = p("M62,192 Q44,184 40,170 Q56,176 70,182 Z")
    val sail = p("M144,102 C204,98 214,132 208,160 C204,182 184,190 144,186 Z")
    val jib = p("M137,122 C104,126 98,150 102,170 L137,172 Z")
    val skull = p("M-10,-2 A10,10 0 1,1 10,-2 V3 H6 V7 H-6 V3 H-10 Z")
    val smile = p("M134,228 Q142,235 150,228")
    val grin = p("M132,226 Q142,240 152,226 Z")
    val splash = p("M0,0 Q4,-12 8,-2 Q12,-16 16,0")
    val back = p("M-120,246" + " q12,-7 24,0 t24,0".repeat(20) + " V320 H-120 Z")
    val front = p("M-120,256" + " q12,-7 24,0 t24,0".repeat(20) + " V320 H-120 Z")

    val wood = Color(0xFF9A5B33)
    val woodDark = Color(0xFF6B3E24)
    val gold = Color(0xFFF5C451)
    val goldDark = Color(0xFFC99A2E)
    val cream = Color(0xFFFFF4E0)
    val creamEdge = Color(0xFFE8CFA5)
    val ink = Color(0xFF2B1D2E)
    val blush = Color(0xFFFF8FA3)
    val pink = Color(0xFFFF3EA5)
}

/**
 * A cute, chubby pirate ship bobbing on the waves: porthole eyes that blink, a puffing sail and a flapping flag.
 * [mood] Sleepy closes its eyes and lets a few "z"s drift up; Happy makes it hop with a big grin and sparkles.
 */
@Composable
fun PirateShip(modifier: Modifier = Modifier, mood: ShipMood = ShipMood.Sailing) {
    val art = remember { ShipArt() }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { t = (it - start) / 1000f }
    }
    val label = when (mood) {
        ShipMood.Sailing -> "A little pirate ship bobbing on the waves"
        ShipMood.Sleepy -> "A little pirate ship dozing on the waves"
        ShipMood.Happy -> "A little pirate ship hopping for joy"
    }
    Canvas(modifier.size(280.dp, 280.dp).semantics { contentDescription = label }) {
        val s = min(size.width, size.height) / 280f
        withTransform({
            translate((size.width - 280f * s) / 2f, (size.height - 280f * s) / 2f)
            scale(s, s, pivot = Offset.Zero)
        }) {
            clipRect(0f, 0f, 280f, 280f) { drawShip(art, t, mood) }
        }
    }
}

private fun wave(x: Float) = sin(2 * PI * x).toFloat()

private fun DrawScope.drawShip(a: ShipArt, t: Float, mood: ShipMood) {
    val sleepy = mood == ShipMood.Sleepy
    val happy = mood == ShipMood.Happy
    // One bob takes 1.8s (slower when sleepy). The ship rolls, rises twice per bob and squashes as it lands.
    val period = if (sleepy) 3.2f else 1.8f
    val ph = (t / period) % 1f
    val roll = (if (sleepy) -2.5f else -4f) * kotlin.math.cos(2 * PI * ph).toFloat()
    var lift = (if (sleepy) -2f else -4f) * (0.5f + 0.5f * wave(2 * ph - 0.25f))
    var squash = 0.025f * wave(2 * ph)
    if (happy) {
        // Two quick hops, then a rest, over and over.
        val h = (t % 1.4f) / 1.4f
        val hop = if (h < 0.7f) abs(sin(PI * (h / 0.35f))).toFloat() else 0f
        lift = -30f * hop
        squash = if (hop < 0.12f && h < 0.7f) -0.06f else 0.03f * hop
    }

    // The sea behind.
    translate(((t / 5.6f) % 1f) * 48f - 48f, 0f) { drawPath(a.back, Color(0xFF6B2E8A).copy(alpha = 0.55f)) }

    withTransform({
        translate(0f, lift)
        rotate(if (happy) 0f else roll, pivot = Offset(140f, 228f))
        scale(1f + squash, 1f - squash, pivot = Offset(140f, 248f))
    }) {
        // Mast, flag and the little gold ball on top.
        drawRoundRect(a.woodDark, Offset(137f, 88f), Size(7f, 118f), CornerRadius(3.5f))
        val flap = if (happy) 1.8f else 1f
        val fy = 3f * wave(t / 0.6f * 0.5f) * flap
        val flagLen = if (happy) 32f else 26f
        val flag = Path().apply {
            moveTo(144f, 88f)
            quadraticBezierTo(144f + flagLen / 2, 88f + fy, 144f + flagLen, 88f + fy * 1.6f)
            lineTo(144f + flagLen - 6f, 94f + fy * 1.2f)
            lineTo(144f + flagLen, 100f + fy * 1.6f)
            quadraticBezierTo(144f + flagLen / 2, 100f + fy, 144f, 100f)
            close()
        }
        drawPath(flag, a.pink)
        drawCircle(a.gold, 4.5f, Offset(140.5f, 86f))

        // Sails puff out and in with the wind.
        val puff = 1f + (if (sleepy) 0.05f else 0.11f) * (0.5f + 0.5f * wave(t / 1.8f))
        withTransform({ scale(puff, 1f, pivot = Offset(144f, 140f)) }) {
            drawPath(a.sail, a.cream)
            drawPath(a.sail, a.creamEdge, style = Stroke(3f, join = StrokeJoin.Round))
            translate(176f, 142f) {
                val bones = Stroke(4.5f, cap = StrokeCap.Round)
                drawLine(a.ink, Offset(-15f, 9f), Offset(15f, 19f), bones.width, StrokeCap.Round)
                drawLine(a.ink, Offset(15f, 9f), Offset(-15f, 19f), bones.width, StrokeCap.Round)
                for (o in listOf(Offset(-15f, 9f), Offset(15f, 9f), Offset(-15f, 19f), Offset(15f, 19f))) drawCircle(a.ink, 2.6f, o)
                drawPath(a.skull, a.ink)
                drawCircle(a.cream, 2.8f, Offset(-4f, -1f))
                drawCircle(a.cream, 2.8f, Offset(4f, -1f))
            }
        }
        withTransform({ scale(puff, 1f, pivot = Offset(137f, 150f)) }) {
            drawPath(a.jib, a.cream)
            drawPath(a.jib, a.creamEdge, style = Stroke(3f, join = StrokeJoin.Round))
        }

        // Hull, prow and the gold rail.
        drawPath(a.prow, a.wood)
        drawPath(a.prow, a.woodDark, style = Stroke(3f, join = StrokeJoin.Round))
        drawPath(a.hull, a.wood)
        drawPath(a.hull, a.woodDark, style = Stroke(4f, join = StrokeJoin.Round))
        drawPath(a.plank, a.woodDark.copy(alpha = 0.5f), style = Stroke(3f))
        drawRoundRect(a.gold, Offset(64f, 176f), Size(156f, 10f), CornerRadius(5f))
        drawRoundRect(a.goldDark, Offset(64f, 176f), Size(156f, 10f), CornerRadius(5f), style = Stroke(2f))

        // The face: porthole eyes, cheeks and a smile.
        for (ex in listOf(112f, 172f)) {
            drawCircle(a.cream, 11f, Offset(ex, 214f))
            when {
                happy -> {
                    // Happy eyes: little upside-down U's.
                    val arc = Path().apply { moveTo(ex - 6f, 217f); quadraticBezierTo(ex, 207f, ex + 6f, 217f) }
                    drawPath(arc, a.ink, style = Stroke(3f, cap = StrokeCap.Round))
                }
                sleepy -> {
                    // Heavy lids: the top of the porthole is covered, with a sleepy line under it.
                    drawCircle(a.ink, 5f, Offset(ex + 1f, 218f))
                    clipRect(ex - 12f, 200f, ex + 12f, 215.5f) { drawCircle(a.wood, 11.5f, Offset(ex, 214f)) }
                    drawLine(a.woodDark, Offset(ex - 9f, 215.5f), Offset(ex + 9f, 215.5f), 2.4f, StrokeCap.Round)
                }
                else -> {
                    // Blink every four seconds.
                    val b = (t % 4f) / 4f
                    val open = if (b in 0.92f..0.98f) 0.12f else 1f
                    withTransform({ scale(1f, open, pivot = Offset(ex, 214f)) }) {
                        drawCircle(a.ink, 5.5f, Offset(ex + 2f, 215f))
                        drawCircle(Color.White, 2f, Offset(ex + 4f, 212f))
                    }
                }
            }
            drawCircle(a.gold, 11f, Offset(ex, 214f), style = Stroke(4f))
        }
        drawOval(a.blush.copy(alpha = if (happy) 0.85f else 0.6f), Offset(87f, 226f), Size(14f, 8f))
        drawOval(a.blush.copy(alpha = if (happy) 0.85f else 0.6f), Offset(183f, 226f), Size(14f, 8f))
        if (happy) drawPath(a.grin, a.ink)
        else if (sleepy) drawCircle(a.ink, 3f, Offset(142f, 230f), style = Stroke(2.2f))
        else drawPath(a.smile, a.ink, style = Stroke(3f, cap = StrokeCap.Round))
    }

    // The sea in front, with foam bobbing on it.
    translate(-((t / 3.4f) % 1f) * 48f, 0f) { drawPath(a.front, Color(0xFF3B6FD0).copy(alpha = 0.85f)) }
    for (i in 0 until 6) {
        val f = wave(t / 2.7f + i * 0.17f)
        drawCircle(Color.White.copy(alpha = 0.35f + 0.3f * f), 2.2f, Offset(40f + i * 42f, 266f - 2f * f))
    }

    when {
        // A splash at the bow each time it dips.
        !sleepy && !happy -> {
            val sp = ((t / 1.8f) % 1f)
            if (sp in 0.4f..0.9f) {
                val k = (sp - 0.4f) / 0.5f
                val alpha = if (k < 0.3f) k / 0.3f else 1f - (k - 0.3f) / 0.7f
                translate(222f, 238f - 4f * k) {
                    scale(0.4f + 0.8f * k, 0.4f + 0.8f * k, pivot = Offset(8f, 0f)) {
                        drawPath(a.splash, Color.White.copy(alpha = alpha), style = Stroke(2.5f, cap = StrokeCap.Round))
                    }
                }
            }
        }
        // Little z's floating up and away.
        sleepy -> for (i in 0 until 3) {
            val k = ((t / 3f) + i / 3f) % 1f
            val alpha = if (k < 0.2f) k / 0.2f else 1f - (k - 0.2f) / 0.8f
            val sz = 6f + 4f * i
            val x = 190f + 14f * i + 10f * k
            val y = 176f - 50f * k - 14f * i
            val z = Path().apply { moveTo(x, y); lineTo(x + sz, y); lineTo(x, y + sz); lineTo(x + sz, y + sz) }
            drawPath(z, Color.White.copy(alpha = alpha * 0.9f), style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Sparkles popping around the ship.
        else -> for (i in 0 until 6) {
            val k = ((t / 1.1f) + i / 6f) % 1f
            val alpha = 1f - k
            val cx = listOf(50f, 230f, 80f, 210f, 140f, 30f)[i]
            val cy = listOf(140f, 120f, 90f, 80f, 60f, 200f)[i] - 10f * k
            val r = 3f + 5f * k
            val col = listOf(a.gold, a.pink, Color.White)[i % 3].copy(alpha = alpha)
            drawLine(col, Offset(cx - r, cy), Offset(cx + r, cy), 2.4f, StrokeCap.Round)
            drawLine(col, Offset(cx, cy - r), Offset(cx, cy + r), 2.4f, StrokeCap.Round)
        }
    }
}

/** Shows the sleepy ship once a search has gone on for over a minute. */
@Composable
fun rememberShipMood(found: Boolean): ShipMood {
    var since by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) {
            kotlinx.coroutines.delay(1000)
            since = (withFrameMillis { it } - start) / 1000f
        }
    }
    return when {
        found -> ShipMood.Happy
        since >= 60f -> ShipMood.Sleepy
        else -> ShipMood.Sailing
    }
}

