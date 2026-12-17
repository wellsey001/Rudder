package com.wellsey.rudder.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.ui.theme.Looks
import com.wellsey.rudder.ui.theme.Rudeness
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The Savage-mode moves' drawing: hands on the arm, changes to the face, and the bits around the mascot
 * (bubbles, gas, a gob of spit). Everything is drawn in the mascots' 200-unit design space using each
 * mascot's [Face], so one set of moves fits every mascot.
 */

private const val Ink = 0xFF1A1D29
private val Tongue = Color(0xFFFF6F91)
private val TongueEdge = Color(0xFFC2405E)
private val Spit = Color(0xFFB5D33D)
private val SpitEdge = Color(0xFF7FA329)

/** 0 outside [on]..[off], 1 inside, with a short fade at each end. */
private fun vis(p: Float, on: Float, off: Float, fade: Float = 0.015f): Float = when {
    p < on - fade || p > off + fade -> 0f
    p < on -> (p - (on - fade)) / fade
    p > off -> 1f - (p - off) / fade
    else -> 1f
}

private fun lum(c: Long): Float {
    val col = Color(c)
    return 0.2126f * col.red + 0.7152f * col.green + 0.0722f * col.blue
}

private val cockney get() = Looks.rude.value == Rudeness.Cockney

/** Maps design units (-10..210 across the drawable) to pixels. */
private class U(val w: Float) {
    val k = w / 220f
    fun x(u: Float) = (u + 10f) * k
    fun o(x: Float, y: Float) = Offset(x(x), x(y))
    fun d(u: Float) = u * k
}

// ---------------- Hands (drawn on the arm, so they move with it) ----------------

fun DrawScope.rudeHand(move: Move, p: Float, face: Face) {
    val h = face.hand ?: return
    val u = U(size.width)
    val (hx, hy, r, px, py) = h.toList()
    val dx = hx - px
    val dy = hy - py
    val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    // Turn the drawing so "up" runs along the arm, out past the hand.
    val angle = atan2(dy / len, dx / len) * 180f / PI.toFloat() + 90f
    val fill = Color(face.handFill)
    val edge = Color(face.handStroke)
    val sw = u.d(2f)
    fun finger(cx: Float, length: Float, tilt: Float = 0f) {
        rotate(tilt, u.o(cx, hy - r * 0.2f)) {
            val fw = r * 0.95f
            val top = hy - r * 0.5f - length
            drawRoundRect(fill, u.o(cx - fw / 2, top), Size(u.d(fw), u.d(length + r * 0.6f)), CornerRadius(u.d(fw / 2)))
            drawRoundRect(edge, u.o(cx - fw / 2, top), Size(u.d(fw), u.d(length + r * 0.6f)), CornerRadius(u.d(fw / 2)), style = Stroke(sw))
            drawRoundRect(lerp(fill, Color.White, 0.45f), u.o(cx - fw * 0.28f, top + r * 0.25f), Size(u.d(fw * 0.56f), u.d(r * 0.5f)), CornerRadius(u.d(r * 0.2f)))
        }
    }
    fun fist(hole: Boolean = false) {
        val fw = r * 2.3f
        val fh = r * 2.1f
        drawRoundRect(fill, u.o(hx - fw / 2, hy - fh / 2), Size(u.d(fw), u.d(fh)), CornerRadius(u.d(r * 0.75f)))
        drawRoundRect(edge, u.o(hx - fw / 2, hy - fh / 2), Size(u.d(fw), u.d(fh)), CornerRadius(u.d(r * 0.75f)), style = Stroke(sw))
        if (hole) drawOval(Color(Ink), u.o(hx - r * 0.45f, hy - r * 0.6f), Size(u.d(r * 0.9f), u.d(r * 1.2f)))
        else {
            val path = Path().apply {
                moveTo(u.x(hx - r * 0.8f), u.x(hy + r * 0.45f))
                quadraticBezierTo(u.x(hx), u.x(hy + r * 0.85f), u.x(hx + r * 0.8f), u.x(hy + r * 0.45f))
            }
            drawPath(path, edge, style = Stroke(u.d(1.5f), cap = StrokeCap.Round))
            drawLine(edge, u.o(hx - r * 0.5f, hy - r * 0.6f), u.o(hx - r * 0.5f, hy + r * 0.1f), u.d(1.4f), StrokeCap.Round)
            drawLine(edge, u.o(hx + r * 0.5f, hy - r * 0.6f), u.o(hx + r * 0.5f, hy + r * 0.1f), u.d(1.4f), StrokeCap.Round)
        }
    }
    rotate(angle, u.o(hx, hy)) {
        when (move.extra) {
            MoveExtra.Bird -> {
                val s = Move.track(p, 0f to 0f, 0.26f to 0f, 0.32f to 1.25f, 0.36f to 1f, 0.74f to 1f, 0.79f to 0f, 1f to 0f)
                if (s > 0.01f) finger(hx, r * 3f * s)
                fist()
                val zip = vis(p, 0.38f, 0.43f) + vis(p, 0.5f, 0.55f)
                if (zip > 0f) {
                    val top = hy - r * 3.6f
                    drawLine(edge.copy(alpha = zip), u.o(hx + r * 1.4f, top + r * 0.4f), u.o(hx + r * 2.2f, top - r * 0.2f), u.d(2f), StrokeCap.Round)
                    drawLine(edge.copy(alpha = zip), u.o(hx + r * 1.5f, top + r * 1.4f), u.o(hx + r * 2.5f, top + r * 1.4f), u.d(2f), StrokeCap.Round)
                    drawLine(edge.copy(alpha = zip), u.o(hx - r * 1.4f, top + r * 0.4f), u.o(hx - r * 2.2f, top - r * 0.2f), u.d(2f), StrokeCap.Round)
                }
            }
            MoveExtra.VSign -> {
                val s = Move.track(p, 0f to 0f, 0.2f to 0f, 0.26f to 1.15f, 0.29f to 1f, 0.8f to 1f, 0.85f to 0f, 1f to 0f)
                if (s > 0.01f) {
                    finger(hx - r * 0.55f, r * 2.7f * s, -14f)
                    finger(hx + r * 0.55f, r * 2.8f * s, 14f)
                }
                fist()
            }
            MoveExtra.Wanker -> {
                val on = vis(p, 0.2f, 0.8f, 0.04f)
                val shake = sin(p * 2f * PI.toFloat() * 22f) * r * 0.7f * on
                translate(0f, u.d(shake)) {
                    rotate(sin(p * 2f * PI.toFloat() * 22f) * 6f * on, u.o(hx, hy)) { fist(hole = true) }
                    if (on > 0.5f) {
                        drawLine(edge, u.o(hx + r * 1.7f, hy - r * 1.4f), u.o(hx + r * 1.7f, hy - r * 0.4f), u.d(2f), StrokeCap.Round)
                        drawLine(edge, u.o(hx - r * 1.7f, hy - r * 1.4f), u.o(hx - r * 1.7f, hy - r * 0.4f), u.d(2f), StrokeCap.Round)
                    }
                }
            }
            else -> {}
        }
    }
}

// ---------------- Face (drawn with the body, so it hops and leans with it) ----------------

fun DrawScope.rudeFace(move: Move, p: Float, face: Face) {
    val u = U(size.width)
    val eL = face.eyeL
    val eR = face.eyeR
    val eyeBg = Color(face.eyeBg)
    val brow = Color(face.brow)
    val mBg = Color(face.mouthBg)
    val mInk = Color(face.mouthInk)
    val mx = face.mouthX
    val my = face.mouthY
    val mw = face.mouthW
    // Openings (an open mouth) are dark, unless the face itself is dark, like a screen.
    val hole = if (lum(face.mouthBg) < 0.3f) mInk else Color(Ink)

    fun patchEyes(a: Float, half: Boolean = false) {
        for (e in listOf(eL, eR)) {
            if (half) drawRect(eyeBg.copy(alpha = a), u.o(e[0] - e[2] - 1.2f, e[1] - e[3] - 1.2f), Size(u.d(e[2] * 2 + 2.4f), u.d(e[3] + 1.2f)))
            else drawOval(eyeBg.copy(alpha = a), u.o(e[0] - e[2] - 1.6f, e[1] - e[3] - 1.6f), Size(u.d(e[2] * 2 + 3.2f), u.d(e[3] * 2 + 3.2f)))
        }
    }
    fun patchMouth(a: Float, grow: Float = 0f) =
        drawRoundRect(mBg.copy(alpha = a), u.o(mx - mw / 2 - 3 - grow, my - 6.5f - grow), Size(u.d(mw + 6 + grow * 2), u.d(13 + grow * 2)), CornerRadius(u.d(4f)))
    fun line(c: Color, a: Offset, b: Offset, width: Float) = drawLine(c, a, b, u.d(width), StrokeCap.Round)
    fun angryBrows(c: Color, a: Float) {
        line(c.copy(alpha = a), u.o(eL[0] - eL[2] - 3, eL[1] - eL[3] - 5), u.o(eL[0] + eL[2] + 1, eL[1] - eL[3] + 0.5f), 3.4f)
        line(c.copy(alpha = a), u.o(eR[0] + eR[2] + 3, eR[1] - eR[3] - 5), u.o(eR[0] - eR[2] - 1, eR[1] - eR[3] + 0.5f), 3.4f)
    }
    fun curve(c: Color, x1: Float, y1: Float, cx: Float, cy: Float, x2: Float, y2: Float, width: Float) {
        val path = Path().apply { moveTo(u.x(x1), u.x(y1)); quadraticBezierTo(u.x(cx), u.x(cy), u.x(x2), u.x(y2)) }
        drawPath(path, c, style = Stroke(u.d(width), cap = StrokeCap.Round))
    }
    fun openMouth(a: Float, big: Float, tongue: Boolean) {
        val path = Path().apply {
            moveTo(u.x(mx - mw / 2 - big), u.x(my - 3))
            quadraticBezierTo(u.x(mx), u.x(my + 9 + big * 1.6f), u.x(mx + mw / 2 + big), u.x(my - 3))
            close()
        }
        drawPath(path, hole.copy(alpha = a))
        if (tongue) drawOval(Tongue.copy(alpha = a), u.o(mx - 4.5f, my + 1.5f + big * 0.6f), Size(u.d(9f), u.d(4.5f)))
    }

    when (move.extra) {
        MoveExtra.Bird -> {
            val a = vis(p, 0.32f, 0.76f)
            if (a <= 0f) return
            patchEyes(a, half = true)
            for (e in listOf(eL, eR)) line(brow.copy(alpha = a), u.o(e[0] - e[2], e[1]), u.o(e[0] + e[2], e[1]), 1.8f)
            curve(brow.copy(alpha = a), eL[0] - eL[2] - 1, eL[1] - eL[3] - 2.5f, eL[0], eL[1] - eL[3] - 7, eL[0] + eL[2] + 1, eL[1] - eL[3] - 3, 2.2f)
            patchMouth(a)
            curve(mInk.copy(alpha = a), mx - mw / 2, my, mx + 1, my + 4, mx + mw / 2 + 1, my - 4, 3f)
        }
        MoveExtra.VSign -> {
            val a = vis(p, 0.26f, 0.82f)
            if (a <= 0f) return
            angryBrows(brow, a)
            patchMouth(a)
            openMouth(a, 1f, false)
        }
        MoveExtra.Raspberry -> {
            val puff = vis(p, 0.14f, 0.24f, 0.01f)
            if (puff > 0f) {
                val gap = (eR[0] - eL[0]) * 0.85f
                val r = eL[3] * 1.4f
                for (side in listOf(-1f, 1f)) {
                    drawCircle(lerp(mBg, Color.White, 0.15f).copy(alpha = puff), u.d(r), u.o(mx + side * gap, my))
                    drawOval(Color(0xFFFF8FA3).copy(alpha = 0.7f * puff), u.o(mx + side * gap - r * 0.7f, my - r * 0.3f), Size(u.d(r * 1.4f), u.d(r * 0.7f)))
                }
                patchMouth(puff)
                drawCircle(hole.copy(alpha = puff), u.d(2.6f), u.o(mx, my))
            }
            val a = vis(p, 0.26f, 0.7f, 0.01f)
            if (a > 0f) {
                patchEyes(a)
                for ((e, dir) in listOf(eL to 1f, eR to -1f)) {
                    val path = Path().apply {
                        moveTo(u.x(e[0] - dir * e[2]), u.x(e[1] - e[3] * 0.75f))
                        lineTo(u.x(e[0] + dir * e[2] * 0.7f), u.x(e[1]))
                        lineTo(u.x(e[0] - dir * e[2]), u.x(e[1] + e[3] * 0.75f))
                    }
                    drawPath(path, brow.copy(alpha = a), style = Stroke(u.d(3.2f), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                }
                patchMouth(a, 2f)
                drawOval(hole.copy(alpha = a), u.o(mx - 7.5f, my - 4), Size(u.d(15f), u.d(9f)))
                rotate(sin(p * 2f * PI.toFloat() * 9f) * 12f, u.o(mx, my + 1)) {
                    val t = Path().apply {
                        moveTo(u.x(mx - 7), u.x(my + 1))
                        quadraticBezierTo(u.x(mx - 9), u.x(my + 20), u.x(mx), u.x(my + 21))
                        quadraticBezierTo(u.x(mx + 9), u.x(my + 20), u.x(mx + 7), u.x(my + 1))
                        close()
                    }
                    drawPath(t, Tongue.copy(alpha = a))
                    drawPath(t, TongueEdge.copy(alpha = a), style = Stroke(u.d(1.6f)))
                    line(TongueEdge.copy(alpha = a), u.o(mx, my + 4), u.o(mx, my + 15), 1.3f)
                }
            }
        }
        MoveExtra.Tantrum -> {
            val a = vis(p, 0.2f, 0.72f)
            if (a <= 0f) return
            val hd = face.head
            drawOval(Color(0xFFFF3B30).copy(alpha = 0.28f * a), u.o(hd[0], hd[1]), Size(u.d(hd[2] - hd[0]), u.d(hd[3] - hd[1])))
            angryBrows(brow, a)
            patchMouth(a, 1f)
            drawRoundRect(Color.White.copy(alpha = a), u.o(mx - 9, my - 4), Size(u.d(18f), u.d(8f)), CornerRadius(u.d(2f)))
            drawRoundRect(Color(Ink).copy(alpha = a), u.o(mx - 9, my - 4), Size(u.d(18f), u.d(8f)), CornerRadius(u.d(2f)), style = Stroke(u.d(1.6f)))
            for (dx in listOf(-4.5f, 0f, 4.5f)) line(Color(Ink).copy(alpha = a), u.o(mx + dx, my - 4), u.o(mx + dx, my + 4), 1f)
            line(Color(Ink).copy(alpha = a), u.o(mx - 9, my), u.o(mx + 9, my), 1f)
            // Steam from both sides of the head.
            for ((sx, delay) in listOf(hd[0] + 2f to 0f, hd[2] - 2f to 0.5f)) {
                repeat(3) { j ->
                    val q = ((p * 4.8f + delay + j / 3f) % 1f)
                    drawCircle(Color(0xFFEEF2F6).copy(alpha = a * (1f - q) * 0.95f), u.d(4f + q * 5f), u.o(sx, hd[1] + 12 - q * 26))
                    drawCircle(Color(0xFF9AA7B4).copy(alpha = a * (1f - q) * 0.6f), u.d(4f + q * 5f), u.o(sx, hd[1] + 12 - q * 26), style = Stroke(u.d(1.2f)))
                }
            }
        }
        MoveExtra.Wanker -> {
            val a = vis(p, 0.22f, 0.8f)
            if (a <= 0f) return
            patchEyes(a)
            for (e in listOf(eL, eR)) {
                drawOval(Color(face.eyeFill).copy(alpha = a), u.o(e[0] - e[2], e[1] - e[3]), Size(u.d(e[2] * 2), u.d(e[3] * 2)))
                drawCircle(Color(face.pupil).copy(alpha = a), u.d(min(e[2], e[3]) * 0.45f), u.o(e[0], e[1] - e[3] * 0.55f))
                drawRect(eyeBg.copy(alpha = a), u.o(e[0] - e[2] - 1.2f, e[1] - e[3] - 1.2f), Size(u.d(e[2] * 2 + 2.4f), u.d(e[3] * 0.55f)))
                line(brow.copy(alpha = a), u.o(e[0] - e[2], e[1] - e[3] * 0.45f), u.o(e[0] + e[2], e[1] - e[3] * 0.45f), 1.6f)
            }
            patchMouth(a)
            line(mInk.copy(alpha = a), u.o(mx - mw / 2 + 1, my), u.o(mx + mw / 2 - 1, my), 3f)
        }
        MoveExtra.Moon -> {
            val a = vis(p, 0.2f, 0.84f, 0.01f)
            if (a <= 0f) return
            // Turned away: no face, just the back of the head... and the bum.
            patchEyes(a)
            patchMouth(a, 2f)
            val b = face.body
            val bx = (b[0] + b[2]) / 2
            val r = min((b[2] - b[0]) * 0.17f, 19f)
            val by = b[3] - max((b[3] - b[1]) * 0.28f, r * 1.2f)
            rotate(sin(p * 2f * PI.toFloat() * 7f) * 7f * a, u.o(bx, by + r)) {
                val band = Color(0xFFFF8A4C).copy(alpha = a)
                drawRoundRect(band, u.o(bx - r * 2.2f, by + r * 0.55f), Size(u.d(r * 4.4f), u.d(r * 0.85f)), CornerRadius(u.d(3f)))
                var sx = bx - r * 1.8f
                while (sx < bx + r * 2.2f) { line(Color.White.copy(alpha = 0.7f * a), u.o(sx, by + r * 0.55f), u.o(sx, by + r * 1.4f), 2.4f); sx += r * 0.75f }
                for (side in listOf(-1f, 1f)) {
                    val c = u.o(bx + side * r * 0.82f, by)
                    drawCircle(Color(0xFFFFC9A8).copy(alpha = a), u.d(r), c)
                    drawCircle(Color(0xFFD98B6A).copy(alpha = a), u.d(r), c, style = Stroke(u.d(2f)))
                    drawOval(Color(0xFFFF8FA3).copy(alpha = 0.6f * a), u.o(bx + side * r * 0.9f - r * 0.38f, by + r * 0.1f), Size(u.d(r * 0.76f), u.d(r * 0.44f)))
                    drawOval(Color.White.copy(alpha = 0.55f * a), u.o(bx + side * r * 0.82f - r * 0.6f, by - r * 0.55f), Size(u.d(r * 0.5f), u.d(r * 0.3f)))
                }
                curve(Color(0xFFD98B6A).copy(alpha = a), bx, by - r * 0.85f, bx - r * 0.1f, by, bx, by + r * 0.95f, 2.2f)
            }
        }
        MoveExtra.Fart -> {
            val sly = vis(p, 0.14f, 0.3f, 0.01f)
            if (sly > 0f) {
                patchEyes(sly)
                for (e in listOf(eL, eR)) {
                    drawOval(Color(face.eyeFill).copy(alpha = sly), u.o(e[0] - e[2] * 0.9f + e[2] * 0.5f, e[1] - e[3] * 0.6f), Size(u.d(e[2] * 1.8f), u.d(e[3] * 1.2f)))
                    drawCircle(Color(face.pupil).copy(alpha = sly), u.d(min(e[2], e[3]) * 0.35f), u.o(e[0] + e[2] * 0.9f, e[1] - e[3] * 0.1f))
                }
                patchMouth(sly)
                curve(mInk.copy(alpha = sly), mx - mw / 2, my + 1, mx + 1, my + 4, mx + mw / 2 + 1, my - 3, 3f)
            }
            val ahh = vis(p, 0.31f, 0.74f, 0.005f)
            if (ahh > 0f) {
                patchMouth(ahh)
                openMouth(ahh, 0f, true)
            }
        }
        MoveExtra.Gob -> {
            val hock = vis(p, 0.12f, 0.32f, 0.01f)
            if (hock > 0f) {
                angryBrows(brow, hock)
                val gap = (eR[0] - eL[0]) * 0.8f
                for (side in listOf(-1f, 1f)) drawCircle(lerp(mBg, Color.White, 0.1f).copy(alpha = hock), u.d(eL[3] * 1.2f), u.o(mx + side * gap, my - 1))
                patchMouth(hock)
                drawOval(hole.copy(alpha = hock), u.o(mx - 5, my - 3.5f), Size(u.d(10f), u.d(7f)))
            }
            val lol = vis(p, 0.4f, 0.86f, 0.01f)
            if (lol > 0f) {
                patchMouth(lol, 2f)
                openMouth(lol, 2.5f, true)
                line(Color.White.copy(alpha = lol), u.o(mx - mw / 2 - 1, my - 2), u.o(mx + mw / 2 + 1, my - 2), 2.2f)
            }
        }
        else -> {}
    }
}

// ---------------- Around the mascot (on top of everything) ----------------

fun DrawScope.rudeExtras(move: Move, p: Float, face: Face?, armSide: Float, measurer: TextMeasurer) {
    val u = U(size.width)
    val w = size.width
    fun text(s: String, colour: Color, sizeU: Float, at: Offset, a: Float, tilt: Float = 0f, centre: Boolean = true) {
        if (a <= 0f) return
        val t = measurer.measure(s, TextStyle(color = colour.copy(alpha = a), fontSize = (u.d(sizeU) / density).sp, fontWeight = FontWeight.Black))
        rotate(tilt, at) { drawText(t, topLeft = if (centre) at - Offset(t.size.width / 2f, t.size.height / 2f) else at) }
    }
    fun bubble(s: String, on: Float, off: Float) {
        val a = vis(p, on, off, 0.01f)
        if (a <= 0f) return
        val pop = Move.track(p, 0f to 0f, on to 0f, on + 0.04f to 1.12f, on + 0.07f to 1f, off to 1f, off + 0.03f to 0f, 1f to 0f)
        val t = measurer.measure(s, TextStyle(color = Color(Ink), fontSize = (u.d(12f) / density).sp, fontWeight = FontWeight.ExtraBold))
        // The bubble sits on the side away from the arm.
        val cx = w / 2 - armSide * w * 0.26f
        val cy = u.x(24f)
        val bw = t.size.width + u.d(18f)
        val bh = t.size.height + u.d(8f)
        scale(pop, Offset(cx, cy + bh / 2 + u.d(8f))) {
            val tail = Path().apply {
                moveTo(cx + armSide * u.d(6f), cy + bh / 2 - u.d(1f))
                lineTo(cx + armSide * u.d(14f), cy + bh / 2 + u.d(10f))
                lineTo(cx + armSide * u.d(16f), cy + bh / 2 - u.d(1f))
                close()
            }
            drawPath(tail, Color.White)
            drawPath(tail, Color(Ink), style = Stroke(u.d(2f)))
            drawRoundRect(Color.White, Offset(cx - bw / 2, cy - bh / 2), Size(bw, bh), CornerRadius(bh / 2))
            drawRoundRect(Color(Ink), Offset(cx - bw / 2, cy - bh / 2), Size(bw, bh), CornerRadius(bh / 2), style = Stroke(u.d(2f)))
            drawText(t, topLeft = Offset(cx - t.size.width / 2f, cy - t.size.height / 2f))
        }
    }
    val mx = face?.mouthX ?: 100f
    val my = face?.mouthY ?: 110f
    when (move.extra) {
        MoveExtra.Bird -> bubble(if (cockney) "Swivel, mug!" else "Swivel.", 0.36f, 0.72f)
        MoveExtra.VSign -> bubble(if (cockney) "Up yours, mush!" else "Up yours!", 0.3f, 0.78f)
        MoveExtra.Wanker -> bubble(if (cockney) "Tosser!" else "Wanker.", 0.3f, 0.76f)
        MoveExtra.Moon -> bubble(if (cockney) "Kiss me arse!" else "KISS IT!", 0.3f, 0.8f)
        MoveExtra.Raspberry -> {
            val a = vis(p, 0.28f, 0.7f, 0.01f)
            if (a <= 0f) return
            val jit = sin(p * 2f * PI.toFloat() * 30f) * 2f
            text("PFFFT!", Color(0xFF2F80ED), 15f, u.o(164f + jit, 26f), a, -10f)
            repeat(5) { k ->
                val q = ((p * 7f + k / 5f) % 1f)
                val ang = (-30f + k * 18f) * PI.toFloat() / 180f
                val dist = q * 46f
                val c = u.o(mx + 6 + kotlin.math.cos(ang) * dist, my + 10 + sin(ang) * dist * 0.6f)
                drawCircle(Color(0xFFE4F2FF).copy(alpha = a * (1f - q)), u.d(2.4f - k * 0.2f), c)
                drawCircle(Color(0xFF2F80ED).copy(alpha = a * (1f - q)), u.d(2.4f - k * 0.2f), c, style = Stroke(u.d(0.9f)))
            }
        }
        MoveExtra.Tantrum -> {
            val a = vis(p, 0.24f, 0.7f, 0.01f)
            if (a <= 0f) return
            val pop = Move.track(p, 0f to 0f, 0.22f to 0f, 0.26f to 1.15f, 0.29f to 1f, 0.68f to 1f, 0.72f to 0f, 1f to 0f)
            val c = u.o(163f, 28f)
            scale(pop, c) {
                val pts = listOf(146 to 4, 154 to 14, 166 to 6, 168 to 18, 184 to 14, 178 to 26, 194 to 32, 180 to 38, 186 to 50, 170 to 46, 164 to 58, 156 to 46, 142 to 52, 146 to 40, 132 to 34, 146 to 28, 136 to 16, 150 to 18)
                val path = Path().apply {
                    pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(u.x(x.toFloat()), u.x(y.toFloat() - 2)) else lineTo(u.x(x.toFloat()), u.x(y.toFloat() - 2)) }
                    close()
                }
                drawPath(path, Color(0xFFFFE14D))
                drawPath(path, Color(Ink), style = Stroke(u.d(2f), join = androidx.compose.ui.graphics.StrokeJoin.Round))
                val words = listOf("#@$%!", "F#@K!", "&%$#!")
                text(words[((p * 4.4f / 0.9f).toInt()) % 3], Color(Ink), 9.5f, c, 1f)
            }
        }
        MoveExtra.Fart -> {
            val a = Move.track(p, 0f to 0f, 0.305f to 0f, 0.31f to 1f, 0.8f to 1f, 0.9f to 0f, 1f to 0f)
            if (a <= 0f) return
            val b = face?.body ?: floatArrayOf(50f, 50f, 150f, 160f)
            val ox = b[2] - 8f
            val oy = b[3] - 6f
            val grow = Move.track(p, 0f to 0.2f, 0.3f to 0.2f, 0.36f to 1.25f, 0.6f to 1.5f, 0.9f to 1.8f, 1f to 1.8f)
            val drift = Move.track(p, 0f to 0f, 0.36f to 0f, 0.9f to -14f, 1f to -14f)
            scale(grow, u.o(ox, oy)) {
                translate(u.d(drift), u.d(drift * 0.5f)) {
                    listOf(Triple(0f, 0f, 18f), Triple(18f, -12f, 14f), Triple(-16f, 12f, 13f), Triple(20f, 12f, 12f)).forEachIndexed { i, (dx, dy, r) ->
                        drawCircle(listOf(Color(0xFFA3C93A), Color(0xFFB9D94F), Color(0xFF8FB52E), Color(0xFFA3C93A))[i].copy(alpha = 0.72f * a), u.d(r), u.o(ox + dx, oy + dy))
                    }
                    drawCircle(Color(0xFFE3F2A6).copy(alpha = 0.8f * a), u.d(5f), u.o(ox - 5, oy - 6))
                }
            }
            repeat(3) { k ->
                val q = ((p * 3.6f + k / 3f) % 1f)
                val x = ox - 10f + k * 16f
                val y = oy - 12f - q * 24f
                val path = Path().apply {
                    moveTo(u.x(x), u.x(y)); quadraticBezierTo(u.x(x + 5), u.x(y - 6), u.x(x), u.x(y - 12)); quadraticBezierTo(u.x(x - 5), u.x(y - 18), u.x(x), u.x(y - 24))
                }
                drawPath(path, Color(0xFF6E8F1E).copy(alpha = a * sin(q * PI.toFloat())), style = Stroke(u.d(2.4f), cap = StrokeCap.Round))
            }
            val fq = (p * 2.8f) % 1f
            val fa = fq * 2f * PI.toFloat()
            val fly = u.o(ox + 6 + kotlin.math.cos(fa) * 18f, oy - 30 + sin(fa) * 10f)
            drawOval(Color(Ink).copy(alpha = a), fly - Offset(u.d(3.2f), u.d(2.6f)), Size(u.d(6.4f), u.d(5.2f)))
            val flap = 0.3f + 0.6f * kotlin.math.abs(sin(p * 2f * PI.toFloat() * 60f))
            drawOval(Color(0xFFDDEBFF).copy(alpha = a * flap), fly - Offset(u.d(4f), u.d(5f)), Size(u.d(4f), u.d(3f)))
            drawOval(Color(0xFFDDEBFF).copy(alpha = a * flap), fly - Offset(u.d(0f), u.d(5f)), Size(u.d(4f), u.d(3f)))
            val jit = sin(p * 2f * PI.toFloat() * 30f) * 1.5f
            text("BRAAAP!", Color(0xFF6E8F1E), 17f, u.o(56f + jit, 22f), vis(p, 0.31f, 0.78f, 0.01f), -8f)
        }
        MoveExtra.Gob -> {
            text("HHHRRRK…", Color.White, 13f, u.o(48f, 16f), vis(p, 0.16f, 0.31f, 0.01f))
            text("HHHRRRK…", Color(Ink), 13f, u.o(48.5f, 16.5f), vis(p, 0.16f, 0.31f, 0.01f) * 0.35f)
            val g = vis(p, 0.33f, 0.36f, 0.005f)
            if (g > 0f) {
                val q = ((p - 0.32f) / 0.05f).coerceIn(0f, 1f)
                val c = u.o(mx, my - q * 22f)
                drawCircle(Spit.copy(alpha = g), u.d(5f + q * 14f), c)
                drawCircle(SpitEdge.copy(alpha = g), u.d(5f + q * 14f), c, style = Stroke(u.d(1.5f)))
            }
            val a = vis(p, 0.37f, 0.88f, 0.01f)
            if (a <= 0f) return
            val pop = Move.track(p, 0f to 0.4f, 0.36f to 0.4f, 0.37f to 1.15f, 0.4f to 1f, 1f to 1f)
            val slide = Move.track(p, 0f to 0f, 0.4f to 0f, 0.88f to 34f, 1f to 34f)
            val drip = Move.track(p, 0f to 0f, 0.42f to 0f, 0.88f to 2.2f, 1f to 2.2f)
            val c = u.o(100f, 95f)
            scale(pop, c) {
                translate(0f, u.d(slide)) {
                    val pts = "100,62 112,58 116,70 126,66 138,62 140,76 134,84 146,88 146,102 134,106 140,118 128,126 118,120 114,132 98,134 92,124 80,132 66,124 70,112 56,110 54,94 66,90 58,78 70,66 82,72 84,62"
                        .split(" ").map { it.split(",").let { (x, y) -> x.toFloat() to y.toFloat() } }
                    val path = Path().apply {
                        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(u.x(x), u.x(y)) else lineTo(u.x(x), u.x(y)) }
                        close()
                    }
                    drawPath(path, Spit.copy(alpha = 0.93f * a))
                    drawPath(path, SpitEdge.copy(alpha = a), style = Stroke(u.d(2.4f), join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    for ((x, y, r) in listOf(Triple(150f, 72f, 4f), Triple(56f, 80f, 3f), Triple(148f, 118f, 2.6f), Triple(60f, 122f, 3.4f))) {
                        drawCircle(Spit.copy(alpha = a), u.d(r), u.o(x, y))
                        drawCircle(SpitEdge.copy(alpha = a), u.d(r), u.o(x, y), style = Stroke(u.d(1.4f)))
                    }
                    drawOval(Color.White.copy(alpha = 0.55f * a), u.o(80f, 76f), Size(u.d(16f), u.d(8f)))
                    val dh = 18f * drip
                    drawRoundRect(Spit.copy(alpha = a), u.o(96f, 120f), Size(u.d(10f), u.d(dh + 5f)), CornerRadius(u.d(5f)))
                    drawRoundRect(SpitEdge.copy(alpha = a), u.o(96f, 120f), Size(u.d(10f), u.d(dh + 5f)), CornerRadius(u.d(5f)), style = Stroke(u.d(2f)))
                }
            }
        }
        else -> {}
    }
}

private fun lerp(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t, green = a.green + (b.green - a.green) * t, blue = a.blue + (b.blue - a.blue) * t, alpha = a.alpha,
)
