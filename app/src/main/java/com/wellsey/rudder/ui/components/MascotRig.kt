package com.wellsey.rudder.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/** Keyframes: times (0–1) and the value at each. Eased in and out between frames, like the canvas. */
class Track(val t: FloatArray, val v: FloatArray) {
    fun at(p: Float): Float {
        if (p <= t[0]) return v[0]
        for (i in 0 until t.size - 1) {
            if (p <= t[i + 1]) {
                val span = t[i + 1] - t[i]
                if (span <= 0f) return v[i + 1]
                return v[i] + (v[i + 1] - v[i]) * Ease.transform((p - t[i]) / span)
            }
        }
        return v.last()
    }

    companion object {
        private val Ease = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    }
}

class Anim(val rot: Track?, val tx: Track?, val ty: Track?, val scale: Track?, val alpha: Track?)

/** One drawn part of a mascot, moving around [px],[py] (in the 200-unit design space). */
class RigLayer(val res: Int, val anim: Anim?, val px: Float, val py: Float, val root: Boolean)

/** A mascot in parts. [root] moves the whole character (hops, floats); a few parts like the shadow stay put. */
class Rig(val layers: List<RigLayer>, val root: Anim?, val px: Float, val py: Float)

private fun Modifier.animate(a: Anim?, px: Float, py: Float, p: Float, unit: Float): Modifier =
    if (a == null) this else graphicsLayer {
        // The drawables run from -10 to 210, so shift the pivot to match.
        transformOrigin = TransformOrigin((px + 10f) / 220f, (py + 10f) / 220f)
        a.rot?.let { rotationZ = it.at(p) }
        a.tx?.let { translationX = it.at(p) * unit }
        a.ty?.let { translationY = it.at(p) * unit }
        a.scale?.let { val s = it.at(p); scaleX = s; scaleY = s }
        a.alpha?.let { alpha = it.at(p).coerceIn(0f, 1f) }
    }

/** Draws a mascot at a point [p] (0–1) in its hello animation. 0 is standing still. */
@Composable
fun RigView(rig: Rig, size: Dp, p: Float, modifier: Modifier = Modifier) {
    Box(modifier.size(size)) {
        val unit = size.value / 220f
        var i = 0
        val layers = rig.layers
        while (i < layers.size) {
            if (!layers[i].root) {
                val l = layers[i]
                Image(painterResource(l.res), null, Modifier.matchParentSize().animate(l.anim, l.px, l.py, p, unit * density()))
                i++
            } else {
                // A run of parts that move together with the whole character.
                var j = i
                while (j < layers.size && layers[j].root) j++
                val group = layers.subList(i, j)
                Box(Modifier.matchParentSize().animate(rig.root, rig.px, rig.py, p, unit * density())) {
                    group.forEach { l -> Image(painterResource(l.res), null, Modifier.matchParentSize().animate(l.anim, l.px, l.py, p, unit * density())) }
                }
                i = j
            }
        }
    }
}

@Composable
private fun density(): Float = androidx.compose.ui.platform.LocalDensity.current.density
