package com.wellsey.rudder.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun tr(vararg kv: Pair<Float, Float>) = Track(kv.map { it.first }.toFloatArray(), kv.map { it.second }.toFloatArray())
private infix fun Number.at(v: Number) = this.toFloat() to v.toFloat()

/** What a move draws around the mascot (signs, z's, notes and so on). */
enum class MoveExtra { None, Sparkles, Confetti, Sign, Dots, Zzz, Worry, Notes, Bird, VSign, Raspberry, Tantrum, Wanker, Moon, Fart, Gob }

/**
 * Character moves, in the same style as the wave: the arm, eyes and little parts (antennae, props) move,
 * not just the whole body. Arm values are how far it's raised: 0 hangs at rest, 100 is straight up,
 * 120 reaches over the head. Every mascot uses the same moves with its own arm and parts.
 */
enum class Move(
    val ms: Int,
    val arm: Track?,
    /** Normal eyes showing (1) or swapped for the happy/closed ones (0). */
    val eyes: Track?,
    val root: Anim?,
    /** Degrees for antennae, props and other wobbly parts. */
    val wobble: Track?,
    val extra: MoveExtra,
    /** Flips round once (a spin), 0–1. */
    val spin: Track? = null,
    /** Arm values are fractions of the arm's drawn pose (1 = as drawn) rather than degrees raised. */
    val armPose: Boolean = false,
    /** 0 for everyone, 1 rude, 2 very offensive (Savage modes only). */
    val rude: Int = 0,
) {
    DoubleWave(
        3600,
        tr(0 at 0, 0.06 at 0, 0.16 at 108, 0.24 at 82, 0.32 at 112, 0.40 at 82, 0.48 at 112, 0.56 at 90, 0.68 at 0, 1 at 0),
        tr(0 at 1, 0.12 at 1, 0.14 at 0, 0.62 at 0, 0.64 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.12 at -2, 0.2 at 1, 0.6 at 1, 0.7 at 0, 1 at 0), tx = null, ty = tr(0 at 0, 0.1 at 0, 0.18 at -6, 0.26 at 0, 0.34 at -5, 0.42 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.16 at -6, 0.26 at 5, 0.36 at -4, 0.46 at 3, 0.6 at 0, 1 at 0),
        MoveExtra.None,
    ),
    JumpForJoy(
        1800,
        tr(0 at 0, 0.1 at 0, 0.35 at 115, 0.55 at 115, 0.8 at 0, 1 at 0),
        tr(0 at 0, 1 at 0),
        Anim(rot = null, tx = null, ty = tr(0 at 0, 0.15 at 3, 0.4 at -34, 0.65 at 0, 0.72 at 2, 0.8 at 0, 1 at 0), scale = tr(0 at 1, 0.15 at 0.94, 0.4 at 1.04, 0.65 at 0.95, 0.8 at 1, 1 at 1), alpha = null),
        tr(0 at 0, 0.35 at -10, 0.55 at 8, 0.8 at 0, 1 at 0),
        MoveExtra.Sparkles,
    ),
    Cheer(
        1800,
        tr(0 at 0, 0.08 at 110, 0.2 at 75, 0.32 at 115, 0.44 at 75, 0.56 at 115, 0.68 at 75, 0.8 at 110, 0.92 at 0, 1 at 0),
        tr(0 at 0, 1 at 0),
        Anim(rot = tr(0 at 0, 0.2 at -3, 0.32 at 3, 0.44 at -3, 0.56 at 3, 0.68 at -3, 0.8 at 0, 1 at 0), tx = null, ty = tr(0 at 0, 0.2 at -6, 0.32 at 0, 0.44 at -6, 0.56 at 0, 0.68 at -6, 0.8 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.2 at 8, 0.32 at -8, 0.44 at 8, 0.56 at -8, 0.68 at 8, 0.8 at 0, 1 at 0),
        MoveExtra.Confetti,
    ),
    Wink(
        3000,
        tr(0 at 0, 0.2 at 0, 0.3 at 40, 0.52 at 40, 0.64 at 0, 1 at 0),
        tr(0 at 1, 0.3 at 1, 0.31 at 0, 0.38 at 0, 0.39 at 1, 0.44 at 1, 0.45 at 0, 0.52 at 0, 0.53 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.22 at 0, 0.32 at 4, 0.52 at 4, 0.64 at 0, 1 at 0), tx = null, ty = null, scale = null, alpha = null),
        tr(0 at 0, 0.3 at 0, 0.36 at -6, 0.42 at 5, 0.48 at 0, 1 at 0),
        MoveExtra.None,
    ),
    HoldSign(
        2400,
        tr(0 at 70, 0.5 at 80, 1 at 70),
        tr(0 at 1, 1 at 1),
        Anim(rot = null, tx = null, ty = tr(0 at 0, 0.5 at -3, 1 at 0), scale = null, alpha = null),
        tr(0 at -4, 0.5 at 4, 1 at -4),
        MoveExtra.Sign,
    ),
    TapTap(
        2000,
        tr(0 at 25, 0.125 at 5, 0.25 at 25, 0.375 at 5, 0.5 at 25, 0.625 at 5, 0.75 at 25, 0.875 at 5, 1 at 25),
        tr(0 at 1, 0.88 at 1, 0.9 at 0, 0.95 at 0, 0.96 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.25 at 1.5, 0.5 at 0, 0.75 at 1.5, 1 at 0), tx = null, ty = null, scale = null, alpha = null),
        null,
        MoveExtra.Dots,
    ),
    Yawn(
        4000,
        tr(0 at 0, 0.1 at 0, 0.35 at 105, 0.6 at 105, 0.8 at 0, 1 at 0),
        tr(0 at 1, 0.24 at 1, 0.26 at 0, 0.7 at 0, 0.72 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.35 at -3, 0.6 at 3, 0.8 at 0, 1 at 0), tx = null, ty = tr(0 at 0, 0.35 at -5, 0.6 at -5, 0.8 at 0, 1 at 0), scale = tr(0 at 1, 0.35 at 1.05, 0.6 at 1.05, 0.8 at 1, 1 at 1), alpha = null),
        tr(0 at 0, 0.35 at -8, 0.6 at -8, 0.8 at 0, 1 at 0),
        MoveExtra.None,
    ),
    Asleep(
        3200,
        tr(0 at 0, 1 at 0),
        tr(0 at 0, 1 at 0),
        Anim(rot = tr(0 at -3, 1 at -3), tx = null, ty = tr(0 at 0, 0.5 at 1.5, 1 at 0), scale = tr(0 at 1, 0.5 at 1.03, 1 at 1), alpha = null),
        tr(0 at 14, 1 at 14),
        MoveExtra.Zzz,
    ),
    LookAround(
        4000,
        tr(0 at 0, 0.1 at 0, 0.2 at 62, 0.66 at 62, 0.78 at 0, 1 at 0),
        tr(0 at 1, 0.44 at 1, 0.45 at 0, 0.47 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.1 at 0, 0.2 at -9, 0.38 at -9, 0.48 at 9, 0.66 at 9, 0.76 at 0, 1 at 0), tx = tr(0 at 0, 0.1 at 0, 0.2 at -8, 0.38 at -8, 0.48 at 8, 0.66 at 8, 0.76 at 0, 1 at 0), ty = tr(0 at 0, 0.2 at -3, 0.66 at -3, 0.76 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.7 at 0, 0.78 at -8, 0.84 at 6, 0.9 at 0, 1 at 0),
        MoveExtra.None,
    ),
    Worried(
        2400,
        tr(0 at 0, 0.4 at 0, 0.55 at 95, 0.8 at 95, 0.95 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = null, tx = tr(0 at -3, 0.04 at 3, 0.08 at -3, 0.12 at 3, 0.16 at -3, 0.2 at 3, 0.24 at -3, 0.28 at 3, 0.32 at -3, 0.36 at 0, 1 at 0), ty = null, scale = null, alpha = null),
        tr(0 at -6, 0.04 at 6, 0.08 at -6, 0.12 at 6, 0.16 at -6, 0.2 at 6, 0.24 at -6, 0.28 at 6, 0.36 at 0, 1 at 0),
        MoveExtra.Worry,
    ),
    Dance(
        2400,
        tr(0 at 30, 0.25 at 110, 0.5 at 30, 0.75 at 110, 1 at 30),
        tr(0 at 0, 1 at 0),
        Anim(rot = tr(0 at -6, 0.125 at 0, 0.25 at 6, 0.375 at 0, 0.5 at -6, 0.625 at 0, 0.75 at 6, 0.875 at 0, 1 at -6), tx = null, ty = tr(0 at 0, 0.125 at -6, 0.25 at 0, 0.375 at -6, 0.5 at 0, 0.625 at -6, 0.75 at 0, 0.875 at -6, 1 at 0), scale = null, alpha = null),
        tr(0 at 8, 0.25 at -8, 0.5 at 8, 0.75 at -8, 1 at 8),
        MoveExtra.Notes,
    ),
    SpinBow(
        3000,
        tr(0 at 0, 0.4 at 0, 0.58 at 125, 0.72 at 125, 0.86 at 0, 1 at 0),
        tr(0 at 1, 0.48 at 1, 0.5 at 0, 0.86 at 0, 0.88 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.45 at 0, 0.58 at 14, 0.72 at 14, 0.86 at 0, 1 at 0), tx = null, ty = tr(0 at 0, 0.45 at 0, 0.58 at 4, 0.72 at 4, 0.86 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.2 at 10, 0.32 at -6, 0.45 at 0, 1 at 0),
        MoveExtra.None,
        spin = tr(0 at 0, 0.08 at 0, 0.32 at 1, 1 at 1),
    ),
    // ---- Savage modes only ----
    Bird(
        4200,
        tr(0 at 0, 0.16 at 1.08, 0.22 at 0.96, 0.27 at 1, 0.40 at 1.08, 0.44 at 1, 0.52 at 1.08, 0.56 at 1, 0.76 at 1, 0.88 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.28 at 0, 0.34 at -4, 0.74 at -4, 0.82 at 0, 1 at 0), tx = null, ty = tr(0 at 0, 0.34 at -2, 0.74 at -2, 0.82 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.40 at -5, 0.44 at 3, 0.52 at -5, 0.56 at 3, 0.62 at 0, 1 at 0),
        MoveExtra.Bird, armPose = true, rude = 1,
    ),
    VSign(
        4600,
        tr(0 at 0, 0.15 at 1.08, 0.2 at 0.97, 0.25 at 1, 0.33 at 1, 0.36 at 1.15, 0.40 at 0.98, 0.46 at 1, 0.49 at 1.15, 0.53 at 0.98, 0.59 at 1, 0.62 at 1.15, 0.66 at 1, 0.80 at 1, 0.90 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.24 at 0, 0.28 at 3, 0.82 at 3, 0.9 at 0, 1 at 0), tx = null, ty = tr(0 at 0, 0.33 at 0, 0.36 at -3, 0.40 at 0, 0.49 at -3, 0.53 at 0, 0.62 at -3, 0.66 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.36 at 0, 0.39 at -7, 0.43 at 4, 0.49 at 0, 0.52 at -7, 0.56 at 4, 0.62 at 0, 0.65 at -7, 0.69 at 3, 0.74 at 0, 1 at 0),
        MoveExtra.VSign, armPose = true, rude = 1,
    ),
    Raspberry(
        3800,
        tr(0 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = null, tx = tr(0 at 0, 0.27 at 0, 0.30 at -2, 0.33 at 2, 0.36 at -2, 0.39 at 2, 0.42 at -2, 0.45 at 2, 0.48 at -2, 0.51 at 2, 0.54 at -2, 0.57 at 2, 0.60 at -2, 0.63 at 2, 0.66 at -2, 0.69 at 2, 0.72 at 0, 1 at 0), ty = null,
            scale = tr(0 at 1, 0.12 at 1, 0.22 at 1.06, 0.27 at 0.98, 0.32 at 1, 1 at 1), alpha = null),
        tr(0 at 0, 0.3 at -4, 0.4 at 4, 0.5 at -4, 0.6 at 4, 0.72 at 0, 1 at 0),
        MoveExtra.Raspberry, armPose = true, rude = 1,
    ),
    Tantrum(
        4400,
        tr(0 at 0, 0.2 at 0, 0.26 at 0.9, 0.32 at 0.5, 0.38 at 0.9, 0.44 at 0.5, 0.5 at 0.9, 0.56 at 0.5, 0.62 at 0.9, 0.7 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = null, tx = null,
            ty = tr(0 at 0, 0.2 at 0, 0.24 at -9, 0.28 at 1, 0.32 at 0, 0.36 at -9, 0.40 at 1, 0.44 at 0, 0.48 at -9, 0.52 at 1, 0.56 at 0, 0.60 at -9, 0.64 at 1, 0.68 at 0, 1 at 0),
            scale = tr(0 at 1, 0.26 at 1, 0.28 at 0.96, 0.3 at 1, 0.38 at 1, 0.40 at 0.96, 0.42 at 1, 0.50 at 1, 0.52 at 0.96, 0.54 at 1, 0.62 at 1, 0.64 at 0.96, 0.66 at 1, 1 at 1), alpha = null),
        tr(0 at 0, 0.2 at 0, 0.24 at -14, 0.28 at 14, 0.32 at -14, 0.36 at 14, 0.40 at -14, 0.44 at 14, 0.48 at -14, 0.52 at 14, 0.56 at -14, 0.60 at 14, 0.64 at -14, 0.70 at 0, 1 at 0),
        MoveExtra.Tantrum, armPose = true, rude = 1,
    ),
    Wanker(
        4000,
        tr(0 at 0, 0.14 at 0, 0.24 at 0.55, 0.78 at 0.55, 0.9 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.22 at 0, 0.28 at -3, 0.78 at -3, 0.86 at 0, 1 at 0), tx = null, ty = null, scale = null, alpha = null),
        null,
        MoveExtra.Wanker, armPose = true, rude = 2,
    ),
    Moon(
        4600,
        tr(0 at 0, 0.3 at 0, 0.36 at 0.5, 0.42 at 0.3, 0.48 at 0.5, 0.54 at 0.3, 0.6 at 0.5, 0.76 at 0.5, 0.86 at 0, 1 at 0),
        tr(0 at 1, 1 at 1),
        Anim(rot = null, tx = null, ty = tr(0 at 0, 0.28 at 0, 0.32 at -3, 0.36 at 0, 0.40 at -3, 0.44 at 0, 0.48 at -3, 0.52 at 0, 0.56 at -3, 0.60 at 0, 0.64 at -3, 0.68 at 0, 0.72 at -3, 0.76 at 0, 1 at 0), scale = null, alpha = null),
        tr(0 at 0, 0.3 at -6, 0.36 at 6, 0.42 at -6, 0.48 at 6, 0.54 at -6, 0.60 at 6, 0.66 at -6, 0.72 at 6, 0.8 at 0, 1 at 0),
        MoveExtra.Moon, spin = tr(0 at 0, 0.14 at 0, 0.24 at 0.5, 0.80 at 0.5, 0.90 at 1, 1 at 1), armPose = true, rude = 2,
    ),
    Fart(
        4400,
        tr(0 at 0, 1 at 0),
        tr(0 at 1, 0.305 at 1, 0.31 at 0, 0.74 at 0, 0.745 at 1, 1 at 1),
        Anim(rot = null, tx = null, ty = tr(0 at 0, 0.28 at 0, 0.31 at -10, 0.36 at -2, 0.40 at 0, 1 at 0),
            scale = tr(0 at 1, 0.16 at 1, 0.24 at 0.97, 0.28 at 0.95, 0.31 at 1.04, 0.36 at 1, 1 at 1), alpha = null),
        tr(0 at 0, 0.31 at 0, 0.34 at 10, 0.4 at -6, 0.46 at 0, 1 at 0),
        MoveExtra.Fart, armPose = true, rude = 2,
    ),
    Gob(
        4800,
        tr(0 at 0, 1 at 0),
        tr(0 at 1, 0.395 at 1, 0.40 at 0, 0.86 at 0, 0.865 at 1, 1 at 1),
        Anim(rot = tr(0 at 0, 0.10 at 0, 0.26 at -7, 0.30 at -8, 0.33 at 6, 0.38 at 0, 1 at 0), tx = null,
            ty = tr(0 at 0, 0.10 at 0, 0.26 at -4, 0.30 at -5, 0.33 at 0, 1 at 0), scale = tr(0 at 1, 0.30 at 1, 0.33 at 1.05, 0.38 at 1, 1 at 1), alpha = null),
        tr(0 at 0, 0.40 at 0, 0.46 at -5, 0.52 at 5, 0.58 at -5, 0.64 at 5, 0.70 at -5, 0.76 at 5, 0.86 at 0, 1 at 0),
        MoveExtra.Gob, armPose = true, rude = 2,
    );

    companion object {
        /** Straight-line keyframes for the drawn extras. */
        fun track(p: Float, vararg k: Pair<Float, Float>): Float {
            if (p <= k[0].first) return k[0].second
            for (i in 0 until k.size - 1) {
                val (t0, v0) = k[i]
                val (t1, v1) = k[i + 1]
                if (p <= t1) return if (t1 <= t0) v1 else v0 + (v1 - v0) * (p - t0) / (t1 - t0)
            }
            return k.last().second
        }
    }
}


private enum class Role { Arm, Eyes, Happy, Wobble, Still }

private class Parts(val roles: List<Role>, val armRest: Float, val armSign: Float, val face: Face?, val hasArm: Boolean)

/** Works out which drawn part is the arm, the eyes and so on, from the part's name and how it moves in the hello. */
@Composable
private fun partsOf(rig: Rig): Parts {
    val res = LocalContext.current.resources
    return remember(rig) {
        val names = rig.layers.map { runCatching { res.getResourceEntryName(it.res) }.getOrDefault("") }
        val armIdx = names.indexOfFirst { it.endsWith("_arm") }.takeIf { it >= 0 }
            ?: rig.layers.indexOfFirst { l -> l.anim?.rot?.v?.let { (it.max() - it.min()) > 60f } == true }
        val roles = rig.layers.mapIndexed { i, l ->
            when {
                i == armIdx -> Role.Arm
                names[i].endsWith("_eyes") -> Role.Eyes
                names[i].endsWith("_happy") -> Role.Happy
                l.anim?.rot != null -> Role.Wobble
                else -> Role.Still
            }
        }
        val rest = rig.layers.getOrNull(armIdx)?.anim?.rot?.v?.firstOrNull() ?: 0f
        // A left arm rests around -95° and raises by turning clockwise; a right arm is the mirror image.
        val face = names.firstNotNullOfOrNull { n -> MascotFaces.all.keys.filter { n.startsWith(it + "_") }.maxByOrNull { it.length } }?.let { MascotFaces.all[it] }
        Parts(roles, rest, if (rest <= 0f) 1f else -1f, face, names.any { it.endsWith("_arm") } && face?.hand != null)
    }
}

private fun Modifier.pose(a: Anim?, px: Float, py: Float, p: Float, unit: Float): Modifier =
    if (a == null) this else graphicsLayer {
        transformOrigin = TransformOrigin((px + 10f) / 220f, (py + 10f) / 220f)
        a.rot?.let { rotationZ = it.at(p) }
        a.tx?.let { translationX = it.at(p) * unit }
        a.ty?.let { translationY = it.at(p) * unit }
        a.scale?.let { val s = it.at(p); scaleX = s; scaleY = s }
        a.alpha?.let { alpha = it.at(p).coerceIn(0f, 1f) }
    }

/**
 * A mascot doing [move] at point [p] (0–1). [label] is the text on a held-up sign.
 */
@Composable
fun MovingMascot(rig: Rig, move0: Move, p: Float, size: Dp, label: String = "", modifier: Modifier = Modifier) {
    val parts = partsOf(rig)
    // Hand gestures need a hand: mascots without one pull a face instead.
    val move = if (parts.hasArm) move0 else when (move0) {
        Move.Bird -> Move.Tantrum
        Move.VSign -> Move.Raspberry
        Move.Wanker -> Move.Gob
        else -> move0
    }
    val d = androidx.compose.ui.platform.LocalDensity.current.density
    val unit = size.value / 220f * d
    val eyes = move.eyes?.at(p) ?: 1f
    Box(modifier.size(size)) {
        Box(
            Modifier.matchParentSize().graphicsLayer {
                move.spin?.let { rotationY = it.at(p) * 360f }
            }
        ) {
            var i = 0
            val layers = rig.layers
            val hat = xmasHat(rig)
            while (i < layers.size) {
                if (!layers[i].root) {
                    Part(layers[i], parts.roles[i], move, parts, p, eyes, unit)
                    i++
                } else {
                    var j = i
                    while (j < layers.size && layers[j].root) j++
                    val last = (i until j).last
                    Box(Modifier.matchParentSize().pose(move.root, rig.px, rig.py, p, unit)) {
                        for (k in i until j) Part(layers[k], parts.roles[k], move, parts, p, eyes, unit)
                        // The rude moves' faces go over the last of the body's parts.
                        val f = parts.face
                        if (move.rude > 0 && f != null && last == layers.indexOfLast { it.root }) {
                            Canvas(Modifier.matchParentSize()) { rudeFace(move, p, f) }
                        }
                        if (hat != 0 && last == layers.indexOfLast { it.root }) Image(painterResource(hat), null, Modifier.matchParentSize())
                    }
                    i = j
                }
            }
        }
        if (move.rude > 0) {
            val measurer = rememberTextMeasurer()
            Canvas(Modifier.matchParentSize()) { rudeExtras(move, p, parts.face, -parts.armSign, measurer) }
        } else Extras(move, p, label, parts.armSign)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Part(l: RigLayer, role: Role, move: Move, parts: Parts, p: Float, eyes: Float, unit: Float) {
    val m = Modifier.matchParentSize()
    val styled = when (role) {
        Role.Arm -> m.graphicsLayer {
            transformOrigin = TransformOrigin((l.px + 10f) / 220f, (l.py + 10f) / 220f)
            val raise = move.arm?.at(p) ?: 0f
            rotationZ = if (move.armPose) parts.armRest * (1f - raise) else parts.armRest + raise * parts.armSign
        }
        Role.Eyes -> m.graphicsLayer { alpha = eyes }
        Role.Happy -> m.graphicsLayer { alpha = 1f - eyes }
        Role.Wobble -> m.graphicsLayer {
            transformOrigin = TransformOrigin((l.px + 10f) / 220f, (l.py + 10f) / 220f)
            rotationZ = move.wobble?.at(p) ?: 0f
        }
        // Parts that are hidden at rest (speed lines, sparkles) stay hidden.
        Role.Still -> l.anim?.alpha?.let { a -> m.graphicsLayer { alpha = a.at(0f).coerceIn(0f, 1f) } } ?: m
    }
    val f = parts.face
    if (role == Role.Arm && move.rude > 0 && f != null && parts.hasArm) {
        Box(styled) {
            Image(painterResource(xmasRes(l.res)), null, Modifier.matchParentSize())
            Canvas(Modifier.matchParentSize()) { rudeHand(move, p, f) }
        }
    } else Image(painterResource(xmasRes(l.res)), null, styled)
}

/** The bits drawn around a move: sparkles, confetti, a sign, z's, a worried drop, music notes. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Extras(move: Move, p: Float, label: String, armSign: Float) {
    if (move.extra == MoveExtra.None) return
    val measurer = rememberTextMeasurer()
    val colours = listOf(Color(0xFFFF8A4C), Color(0xFF5BD08A), Color(0xFFFFC24D), Color(0xFF7FB2FF), Color(0xFFFF8FB1))
    // The side the arm is on (signs and notes go there): left arms on the left.
    val side = if (armSign > 0f) -1f else 1f
    Canvas(Modifier.matchParentSize()) {
        val w = size.width
        val h = size.height
        fun star(c: Offset, r: Float, col: Color, a: Float) {
            val path = Path()
            for (k in 0 until 8) {
                val ang = k * PI.toFloat() / 4f
                val rr = if (k % 2 == 0) r else r * 0.35f
                val x = c.x + cos(ang) * rr
                val y = c.y + sin(ang) * rr
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, col.copy(alpha = a))
        }
        when (move.extra) {
            MoveExtra.Sparkles -> {
                val a = when { p < 0.25f -> 0f; p < 0.45f -> (p - 0.25f) / 0.2f; p < 0.7f -> 1f - (p - 0.45f) / 0.25f; else -> 0f }
                val s = 0.6f + p * 0.6f
                star(Offset(w * 0.12f, h * 0.18f), w * 0.05f * s, colours[2], a)
                star(Offset(w * 0.88f, h * 0.22f), w * 0.04f * s, colours[2], a)
                star(Offset(w * 0.72f, h * 0.04f), w * 0.03f * s, colours[0], a)
            }
            MoveExtra.Confetti -> {
                val r = kotlin.random.Random(7)
                repeat(18) { k ->
                    val start = r.nextFloat() * 0.5f
                    val q = ((p - start) / 0.5f).coerceIn(0f, 1f)
                    if (q <= 0f || q >= 1f) return@repeat
                    val x = w * (0.1f + r.nextFloat() * 0.8f) + sin(q * 9f + k) * w * 0.03f
                    val y = -h * 0.05f + q * h * 0.9f
                    drawRect(colours[k % colours.size].copy(alpha = 1f - q), Offset(x, y), Size(w * 0.03f, w * 0.018f))
                }
            }
            MoveExtra.Sign -> {
                val bob = sin(p * 2 * PI.toFloat()) * h * 0.02f
                val sw = w * 0.42f
                val sh = h * 0.24f
                val cx = w * 0.5f + side * w * 0.34f
                val top = h * 0.02f + bob
                drawLine(Color(0xFFC9A36A), Offset(cx, top + sh), Offset(cx, top + sh + h * 0.2f), strokeWidth = w * 0.025f)
                drawRoundRect(Color(0xFFFFF6E2), Offset(cx - sw / 2, top), Size(sw, sh), androidx.compose.ui.geometry.CornerRadius(w * 0.04f))
                drawRoundRect(Color(0xFFE0A050), Offset(cx - sw / 2, top), Size(sw, sh), androidx.compose.ui.geometry.CornerRadius(w * 0.04f), style = Stroke(w * 0.012f))
                val t = measurer.measure(label.ifBlank { "Hey!" }, TextStyle(color = Color(0xFFB35A1F), fontSize = (w * 0.075f / density).sp, fontWeight = FontWeight.ExtraBold), maxLines = 2)
                drawText(t, topLeft = Offset(cx - t.size.width / 2f, top + (sh - t.size.height) / 2f))
            }
            MoveExtra.Dots -> repeat(3) { k ->
                val q = ((p * 2f - k * 0.15f) % 1f + 1f) % 1f
                val up = sin(q * PI.toFloat()) * h * 0.03f
                drawCircle(Color(0xFF9BE6FC).copy(alpha = 0.3f + 0.7f * sin(q * PI.toFloat())), w * 0.025f, Offset(w * (0.66f + k * 0.08f), h * 0.12f - up))
            }
            MoveExtra.Zzz -> repeat(3) { k ->
                val q = ((p + k * 0.33f) % 1f)
                val t = measurer.measure("z", TextStyle(color = Color(0xFF9BE6FC).copy(alpha = sin(q * PI.toFloat())), fontSize = (w * (0.09f - k * 0.015f) / density).sp, fontWeight = FontWeight.ExtraBold))
                drawText(t, topLeft = Offset(w * (0.7f + q * 0.12f), h * (0.25f - q * 0.2f)))
            }
            MoveExtra.Worry -> {
                val q = ((p - 0.3f) / 0.7f).coerceIn(0f, 1f)
                if (q > 0f) {
                    val c = Offset(w * 0.74f, h * 0.34f + q * h * 0.12f)
                    val path = Path().apply {
                        moveTo(c.x, c.y - w * 0.04f)
                        quadraticBezierTo(c.x + w * 0.03f, c.y + w * 0.01f, c.x, c.y + w * 0.025f)
                        quadraticBezierTo(c.x - w * 0.03f, c.y + w * 0.01f, c.x, c.y - w * 0.04f)
                    }
                    drawPath(path, Color(0xFF7FD3FF).copy(alpha = 1f - q * 0.8f))
                }
                val pulse = 1f + sin(p * 2 * PI.toFloat()) * 0.12f
                drawCircle(Color(0xFFFF6B6B), w * 0.07f * pulse, Offset(w * 0.14f, h * 0.14f))
                val t = measurer.measure("!", TextStyle(color = Color(0xFF2A0A0A), fontSize = (w * 0.09f / density).sp, fontWeight = FontWeight.ExtraBold))
                drawText(t, topLeft = Offset(w * 0.14f - t.size.width / 2f, h * 0.14f - t.size.height / 2f))
            }
            MoveExtra.Notes -> repeat(2) { k ->
                val q = ((p + k * 0.5f) % 1f)
                val x = if (k == 0) w * 0.82f else w * 0.12f
                val y = h * (0.3f - q * 0.2f)
                val col = if (k == 0) Color(0xFFFF8FB1) else Color(0xFFFFC24D)
                val a = sin(q * PI.toFloat())
                drawLine(col.copy(alpha = a), Offset(x + w * 0.025f, y), Offset(x + w * 0.025f, y - h * 0.08f), strokeWidth = w * 0.012f)
                drawOval(col.copy(alpha = a), Offset(x - w * 0.01f, y - w * 0.015f), Size(w * 0.04f, w * 0.03f))
            }
            else -> {}
        }
    }
}

/**
 * A mascot that greets you with [first] (if any), then — with [idle] — looks around, winks and waves now
 * and then. Each time [tap] goes up it does a spin and bow. For mascots that aren't tied to a service's state.
 */
@Composable
fun ActingRig(rig: Rig, size: Dp, first: Move? = Move.DoubleWave, idle: Boolean = true, tap: Int = 0, seed: Int = 1, show: Int = 0, modifier: Modifier = Modifier) {
    val p = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    var move by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Move?>(null) }
    suspend fun play(m0: Move) {
        val m = MovePicker.swap(m0)
        move = m
        p.snapTo(0f)
        p.animateTo(1f, androidx.compose.animation.core.tween(m.ms, easing = androidx.compose.animation.core.LinearEasing))
        move = null
        p.snapTo(0f)
    }
    androidx.compose.runtime.LaunchedEffect(tap, show) {
        if (show > 0) play(MovePicker.showList().let { it[(show - 1) % it.size] })
        else if (tap > 0) play(Move.SpinBow)
        else first?.let { kotlinx.coroutines.delay(300); play(it) }
        if (!idle) return@LaunchedEffect
        val rnd = kotlin.random.Random(seed + tap + show)
        var last: Move? = null
        while (true) {
            kotlinx.coroutines.delay(6000L + rnd.nextLong(9000))
            val m = MovePicker.idle(rnd, last)
            last = m
            play(m)
        }
    }
    val m = move
    if (m != null) MovingMascot(rig, m, p.value, size, modifier = modifier) else RigView(rig, size, 0f, modifier)
}


/** Picks what a happy, idle mascot does next: a good mix, never the same thing twice in a row. */
object MovePicker {
    /** Savage and Savage Cockney: the mascots get rude. */
    val savage: Boolean
        get() = com.wellsey.rudder.ui.theme.Looks.skin.value == com.wellsey.rudder.ui.theme.Skin.Ruder &&
            com.wellsey.rudder.ui.theme.Looks.rude.value.let { it == com.wellsey.rudder.ui.theme.Rudeness.Savage || it == com.wellsey.rudder.ui.theme.Rudeness.Cockney }

    // Moves that mean something (asleep, worried, holding up a sign, someone's watching) stay as they are.
    private val keep = setOf(Move.Asleep, Move.Worried, Move.HoldSign, Move.TapTap, Move.Dance)
    private var lastRude: Move? = null

    /** In the Savage modes, swaps a friendly move for a rude one: about one in four very offensive. */
    fun swap(m: Move, rnd: kotlin.random.Random = kotlin.random.Random.Default): Move {
        if (!savage || m.rude > 0 || m in keep) return m
        val level = if (rnd.nextInt(4) == 0) 2 else 1
        val pool = Move.entries.filter { it.rude == level && it != lastRude }
        return pool[rnd.nextInt(pool.size)].also { lastRude = it }
    }

    /** What a long-press cycles through: every move, rude ones first in the Savage modes, none of them otherwise. */
    fun showList(): List<Move> = if (savage) Move.entries.filter { it.rude > 0 } + Move.entries.filter { it.rude == 0 }
        else Move.entries.filter { it.rude == 0 }

    private val day = listOf(
        Move.LookAround to 18, Move.Wink to 16, Move.Dance to 12, Move.Cheer to 10, Move.SpinBow to 10,
        Move.JumpForJoy to 8, Move.DoubleWave to 8, Move.Yawn to 5, Move.TapTap to 5,
    )

    fun idle(rnd: kotlin.random.Random, last: Move?): Move {
        val h = java.time.LocalTime.now().hour
        val evening = h >= 21 || h < 6
        val pool = day.map { (m, w) -> m to if (m == Move.Yawn && evening) 25 else w }.filter { it.first != last }
        var r = rnd.nextInt(pool.sumOf { it.second })
        for ((m, w) in pool) { if (r < w) return m; r -= w }
        return Move.LookAround
    }

    /** How a mascot says hello when it first appears. */
    fun hello(rnd: kotlin.random.Random): Move = listOf(Move.DoubleWave, Move.DoubleWave, Move.JumpForJoy, Move.Cheer, Move.Dance, Move.SpinBow)[rnd.nextInt(6)]
}
