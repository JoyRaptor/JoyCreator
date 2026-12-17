package cc.joycreator.joybrush.core.brush

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * EVD-h: the liquify field's maths (the GPU passes mirror it). A push CARRIES what is under the pen: a plain sum of the
 * dabs' offsets left a small block smeared about 12 px along a 22 px stroke (centroid 32), the composed field carries it to
 * within 2 px of the pen (39.7 of 41.5). Pinch draws a ring in, bloat pushes it out.
 */
class LiquifyTest {
    private val w = 64
    private val h = 64

    private fun centroid(a: FloatArray, axis: (Int) -> Float): Float {
        var s = 0f; var m = 0f
        for (i in a.indices) { s += a[i] * axis(i); m += a[i] }
        return s / m
    }

    @Test fun push_carries_the_paint_along_with_the_pen() {
        val src = FloatArray(w * h); for (y in 31..33) for (x in 18..20) src[y * w + x] = 1f
        val f = Liquify.Field(w, h)
        var px = 19.5f
        f.dab(Liquify.modeCode(Liquify.PUSH), 1f, px, 32.5f, 12f)
        repeat(22) { val nx = px + 1f; f.dab(0, 1f, nx, 32.5f, 12f, nx - px, 0f); px = nx }
        val out = f.warp(src)
        val cx = centroid(out) { it % w + 0.5f }
        assertTrue(cx > 37f, "the block was carried to x=$cx, pen ended at $px")
        // Nothing is read outside the pen's reach: far away the picture is untouched.
        assertEquals(0f, out[5 * w + 5])
    }

    @Test fun pinch_draws_in_and_bloat_pushes_out() {
        fun ring() = FloatArray(w * h) { i -> if (kotlin.math.abs(hypot(i % w + 0.5f - 32f, i / w + 0.5f - 32f) - 8f) < 1f) 1f else 0f }
        fun meanRadius(mode: String): Float {
            val f = Liquify.Field(w, h)
            repeat(10) { f.dab(Liquify.modeCode(mode), 1f, 32f, 32f, 16f) }
            return centroid(f.warp(ring())) { i -> hypot(i % w + 0.5f - 32f, i / w + 0.5f - 32f) }
        }
        val before = centroid(ring()) { i -> hypot(i % w + 0.5f - 32f, i / w + 0.5f - 32f) }
        assertTrue(meanRadius(Liquify.PINCH) < before - 2f)
        assertTrue(meanRadius(Liquify.BLOAT) > before + 1.5f)
    }

    @Test fun the_field_is_capped_so_reads_stay_in_the_neighbourhood() {
        val f = Liquify.Field(w, h, cap = 4f)
        var px = 10.5f
        repeat(40) { val nx = px + 1f; f.dab(0, 1f, nx, 32.5f, 12f, 1f, 0f); px = nx }
        for (i in f.dx.indices) assertTrue(hypot(f.dx[i], f.dy[i]) <= 4.0001f)
    }

    @Test fun falloff_is_one_at_the_centre_and_zero_at_the_rim() {
        assertEquals(1f, Liquify.falloff(0f, 10f))
        assertEquals(0f, Liquify.falloff(10f, 10f))
        assertEquals(0f, Liquify.falloff(3f, 0f))
    }
}
