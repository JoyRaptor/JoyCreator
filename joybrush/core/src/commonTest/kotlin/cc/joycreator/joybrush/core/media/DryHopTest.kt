package cc.joycreator.joybrush.core.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A big pencil's marks lie further apart (MED-e), so its line does not cost four times as much at twice the size. */
class DryHopTest {
    private class Laid(val marks: Int, val pixels: Double, val slideMm: Double, val wide: Double)

    /** With the marks at most 2.5 px apart at any size, as until 2026-12-25, for 0. */
    private fun <T> hop(share: Double, of: () -> T): T { DryHop.share = share; return try { of() } finally { DryHop.share = DryHop.SHARE } }

    /** A 100 mm line with [name] grown [k] times, on its side at 50 degrees. */
    private fun line(name: String, k: Double, p: Double = .6): Laid {
        val s = Sticks.ALL.getValue(name).let { it.copy(tipR = it.tipR * k, tipMax = it.tipMax * k, side1 = it.side1 * k, side2 = it.side2 * k, face = it.face * k) }
        val stroke = DryStroke(s, .07, 20.0)
        for (i in 0..250) stroke.add(MediaSample(100.0 + i * 8, 500.0, p, 50 * PI / 180, -PI / 3, i * 4.0))
        val b = stroke.take()
        var pixels = 0.0; var slide = 0.0; var wide = 0.0
        for (i in 0 until b.count) {
            val o = i * 20
            pixels += (b.dabs[o + 5] - b.dabs[o + 4]) * 2 * b.dabs[o + 6] * 400
            slide += b.dabs[o + 15]; wide += 2 * b.dabs[o + 6] * 20
        }
        return Laid(b.count, pixels, slide, wide / b.count)
    }

    @Test fun twiceTheSizeIsNotFourTimesTheWork() {
        for (n in listOf("2B", "6B", "Charcoal pencil")) {
            val four = line(n, 4.0); val eight = line(n, 8.0)
            assertTrue(eight.pixels < four.pixels * 2.6, "$n: ${four.pixels.toLong()} px at ${four.wide.toInt()} wide, ${eight.pixels.toLong()} at ${eight.wide.toInt()}")
        }
    }

    /** Each mark says how far it slid, so fewer of them lay the same paint on every millimetre. */
    @Test fun theLineIsRubbedAsMuch() {
        for (k in listOf(1.0, 4.0, 8.0)) { val l = line("Charcoal pencil", k); assertTrue(abs(l.slideMm - 100) < 1.5, "x$k slid ${l.slideMm} mm") }
    }

    @Test fun aPencilAsShippedMarksAsBefore() {
        for (n in Sticks.ALL.keys) for (p in listOf(.2, .6, 1.0)) { val l = line(n, 1.0, p); if (l.wide < 100) assertEquals(l.marks, hop(0.0) { line(n, 1.0, p).marks }, "$n at $p, ${l.wide} px") }
    }
}
