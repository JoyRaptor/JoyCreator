package cc.joycreator.joybrush.core.brush

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * EVD-h: the liquify brush (engine "push"; modes push, pinch, bloat). Pure maths, the CPU twin of the GPU passes
 * (GlPaintEngine liquify, `jb_liquify_dab.frag` / `jb_liquify_resample.frag`).
 *
 * The picture under a liquify stroke is the pen-down picture read through a displacement field D (document px):
 * `out(p) = penDown(p - D(p))`. Every dab COMPOSES with the field so far, `D'(p) = d(p) + D(p - d(p))`, so content is
 * carried along with the pen (a smear of pixels pulled from a fixed distance behind is what a plain sum would give).
 *
 * - push: `d(p) = step * amount * falloff(p)`, where step is how far the pen moved since the last dab: content follows
 *   the pen, all of it at amount 1.
 * - pinch / bloat: `d(p) = -/+ k * (p - c) * falloff(p)` with `k = amount * RADIAL`: content drawn in or pushed out.
 *
 * |D| never exceeds [MAX_REACH_TILES] of a tile, so every read lies in the pen-down 3x3 tile neighbourhood.
 */
object Liquify {
    const val PUSH = "push"
    const val PINCH = "pinch"
    const val BLOAT = "bloat"
    val MODES = listOf(PUSH, PINCH, BLOAT)

    /** Shader code of a mode (u_mode). */
    fun modeCode(mode: String): Int = when (mode) { PINCH -> 1; BLOAT -> 2; else -> 0 }

    /** A pinch or bloat dab moves content by this share of its distance from the centre, times the amount. */
    const val RADIAL = 0.08f

    /** The farthest any pixel is read from, in tiles: the pen-down 3x3 neighbourhood with a margin. */
    const val MAX_REACH_TILES = 0.5f

    /**
     * Why a liquify stroke can't start here, in words; null = it can. [canWarp] false: the phone's graphics have no
     * half-float targets for the warp field.
     */
    fun refusal(canWarp: Boolean, tiledBoard: Boolean, symmetry: Boolean): String? = when {
        !canWarp -> "This phone's graphics can't liquify."
        tiledBoard -> "Liquify doesn't work on a tiled board yet."
        symmetry -> "Liquify works without symmetry for now. Turn the symmetry off to warp."
        else -> null
    }

    /** 1 at the centre, 0 at the radius, smooth both ends. */
    fun falloff(dist: Float, radius: Float): Float {
        if (!(radius > 0f) || dist >= radius) return 0f
        val t = 1f - (dist / radius) * (dist / radius)
        return t * t
    }

    /**
     * The displacement one dab applies at ([px], [py]) into [out] (`{dx, dy}`): centre ([cx], [cy]), [radius], the pen's
     * step since the last dab ([sx], [sy]) for push, [amount] 0..1 (pressure-scaled flow).
     */
    fun dabOffset(mode: Int, amount: Float, cx: Float, cy: Float, radius: Float, sx: Float, sy: Float, px: Float, py: Float, out: FloatArray) {
        val rx = px - cx; val ry = py - cy
        val f = falloff(sqrt(rx * rx + ry * ry), radius) * amount.coerceIn(0f, 1f)
        when (mode) {
            1 -> { out[0] = -RADIAL * rx * f; out[1] = -RADIAL * ry * f }
            2 -> { out[0] = RADIAL * rx * f; out[1] = RADIAL * ry * f }
            else -> { out[0] = sx * f; out[1] = sy * f }
        }
    }

    /** Clamps a displacement to [cap] document px (the GPU clamps the same way). */
    fun clamp(out: FloatArray, cap: Float) {
        val l = sqrt(out[0] * out[0] + out[1] * out[1])
        if (l > cap && l > 0f) { out[0] *= cap / l; out[1] *= cap / l }
    }

    /**
     * The CPU twin of one stroke's field on a [w] x [h] grid of document px (origin 0,0): host tests and the desktop lab.
     * The GPU keeps the same field per tile, in half floats.
     */
    class Field(val w: Int, val h: Int, private val cap: Float = Float.MAX_VALUE) {
        val dx = FloatArray(w * h)
        val dy = FloatArray(w * h)
        private val d = FloatArray(2)

        fun dab(mode: Int, amount: Float, cx: Float, cy: Float, radius: Float, sx: Float = 0f, sy: Float = 0f) {
            val x0 = floor(cx - radius).toInt().coerceIn(0, w); val x1 = (floor(cx + radius).toInt() + 1).coerceIn(0, w)
            val y0 = floor(cy - radius).toInt().coerceIn(0, h); val y1 = (floor(cy + radius).toInt() + 1).coerceIn(0, h)
            val nx = dx.copyOf(); val ny = dy.copyOf()
            for (y in y0 until y1) for (x in x0 until x1) {
                val px = x + 0.5f; val py = y + 0.5f
                dabOffset(mode, amount, cx, cy, radius, sx, sy, px, py, d)
                if (d[0] == 0f && d[1] == 0f) continue
                val ox = d[0] + sample(dx, px - d[0], py - d[1])
                val oy = d[1] + sample(dy, px - d[0], py - d[1])
                d[0] = ox; d[1] = oy; clamp(d, cap)
                nx[y * w + x] = d[0]; ny[y * w + x] = d[1]
            }
            nx.copyInto(dx); ny.copyInto(dy)
        }

        /** The pen-down picture [src] (one channel, w x h) read through the field. */
        fun warp(src: FloatArray): FloatArray = FloatArray(w * h) { i ->
            val x = i % w; val y = i / w
            sample(src, x + 0.5f - dx[i], y + 0.5f - dy[i])
        }

        /** Bilinear at pixel-centre coordinates, clamped at the edges (as the GPU's linear filter with clamp). */
        fun sample(a: FloatArray, px: Float, py: Float): Float {
            val fx = (px - 0.5f).coerceIn(0f, (w - 1).toFloat()); val fy = (py - 0.5f).coerceIn(0f, (h - 1).toFloat())
            val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
            val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
            val tx = fx - x0; val ty = fy - y0
            val top = a[y0 * w + x0] * (1 - tx) + a[y0 * w + x1] * tx
            val bot = a[y1 * w + x0] * (1 - tx) + a[y1 * w + x1] * tx
            return top * (1 - ty) + bot * ty
        }
    }
}
