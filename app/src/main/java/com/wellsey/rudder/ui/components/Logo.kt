package com.wellsey.rudder.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The Rudder logo, animated: the wheel's rim draws itself while the wheel turns into place,
 * the handles pop out one by one, then the play button springs in. While [spinning] is true
 * (e.g. refreshing) the wheel keeps turning, then settles back on a handle.
 */
@Composable
fun AnimatedLogo(size: Dp, spinning: Boolean = false, modifier: Modifier = Modifier) {
    val wheelColour = Palette.Accent
    val intro = remember { Animatable(0f) }
    val play = remember { Animatable(0f) }
    val turn = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { intro.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
        delay(750)
        play.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
    }
    LaunchedEffect(spinning) {
        if (spinning) {
            while (true) turn.animateTo(turn.value + 360f, tween(1400, easing = LinearEasing))
        } else {
            // Settle on the nearest handle, so the wheel always rests upright.
            val target = (turn.value / 45f).roundToInt() * 45f
            turn.animateTo(target, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
        }
    }

    Box(modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Color(0xFF0E1A2B))) {
        Canvas(Modifier.size(size)) {
            // Drawn on the same 108-unit grid as the app icon, scaled up.
            val u = this.size.minDimension / 108f * 1.45f
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val p = intro.value
            val stroke = 5f * u

            rotate(degrees = (1f - p) * -140f + turn.value, pivot = c) {
                // Rim
                val r = 18f * u
                drawArc(
                    wheelColour, startAngle = -90f, sweepAngle = 360f * (p / 0.6f).coerceIn(0f, 1f), useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2), style = Stroke(stroke, cap = StrokeCap.Round)
                )
                // Handles, appearing one after another
                for (i in 0 until 8) {
                    val grow = ((p - 0.35f - i * 0.04f) / 0.25f).coerceIn(0f, 1f)
                    if (grow <= 0f) continue
                    val a = Math.toRadians(i * 45.0 - 90.0)
                    val inner = 18f * u
                    val outer = inner + 9f * u * grow
                    drawLine(
                        wheelColour,
                        Offset(c.x + inner * cos(a).toFloat(), c.y + inner * sin(a).toFloat()),
                        Offset(c.x + outer * cos(a).toFloat(), c.y + outer * sin(a).toFloat()),
                        strokeWidth = stroke, cap = StrokeCap.Round
                    )
                }
            }

            // Play button: stays upright, springs in at the end.
            scale(play.value, pivot = c) {
                val tri = Path().apply {
                    moveTo(c.x - 5f * u, c.y - 9.5f * u)
                    lineTo(c.x - 5f * u, c.y + 9.5f * u)
                    lineTo(c.x + 10.5f * u, c.y)
                    close()
                }
                drawPath(tri, Color.White)
            }
        }
    }
}
