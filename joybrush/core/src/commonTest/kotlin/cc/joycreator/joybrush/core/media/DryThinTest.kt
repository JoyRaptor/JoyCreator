package cc.joycreator.joybrush.core.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A big pencil behind the pen (MED-e): its line does not cost four times as much at twice the size, and lays the same paint. */
class DryThinTest {
    private val f = DabBatch.FLOATS

    /** [mm] of line with [name] grown [k] times, held at 50 degrees, all waiting for one frame. */
    private fun line(name: String, k: Double, p: Double = .6, mm: Int = 100): DabBatch {
        val s = Sticks.ALL.getValue(name).let { it.copy(tipR = it.tipR * k, tipMax = it.tipMax * k, side1 = it.side1 * k, side2 = it.side2 * k, face = it.face * k) }
        val stroke = DryStroke(s, .07, 20.0)
        for (i in 0..mm * 20 / 8) stroke.add(MediaSample(100.0 + i * 8, 500.0, p, 50 * PI / 180, -PI / 3, i * 4.0))
        return stroke.take()
    }
    private fun <T> everyMark(of: () -> T): T { DryThin.share = 0.0; return try { of() } finally { DryThin.share = DryThin.SHARE } }
    private fun pixels(b: DabBatch) = (0 until b.count).sumOf { ((b.dabs[it * f + 5] - b.dabs[it * f + 4]) * 2 * b.dabs[it * f + 6] * 400).toDouble() }
    private fun slid(b: DabBatch) = (0 until b.count).sumOf { b.dabs[it * f + 15].toDouble() }

    @Test fun twiceTheSizeIsNotFourTimesTheWork() {
        for (n in listOf("2B", "6B", "Charcoal pencil")) {
            val four = pixels(line(n, 4.0)); val eight = pixels(line(n, 8.0))
            assertTrue(eight < four * 2.8, "$n: ${four.toLong()} px, at twice the size ${eight.toLong()}")
        }
    }

    @Test fun theLineIsRubbedAsMuch() {
        for (k in listOf(1.0, 4.0, 8.0)) {
            val s = slid(line("Charcoal pencil", k)); val all = slid(everyMark { line("Charcoal pencil", k) })
            assertTrue(abs(s - all) < .01, "x$k slid $s mm, every mark $all")
        }
    }

    /** The straight edge of a wide mark shows at a line's end when the last one slid far (media lab, charcoal). */
    @Test fun aLineBeginsAndEndsAsItDid() {
        val thin = line("Charcoal pencil", 8.0); val all = everyMark { line("Charcoal pencil", 8.0) }
        assertTrue(thin.count < all.count / 3, "${thin.count} of ${all.count}")
        val e = DryThin.ENDS * f
        assertContentEquals(all.dabs.copyOfRange(0, e), thin.dabs.copyOfRange(0, e))
        assertContentEquals(all.dabs.copyOfRange(all.dabs.size - e, all.dabs.size), thin.dabs.copyOfRange(thin.dabs.size - e, thin.dabs.size))
        assertContentEquals(all.dirty, thin.dirty)
        assertEquals(thin.count * 4, thin.boxes!!.size)
    }

    @Test fun aPhoneThatKeepsUpAndAPencilAsShippedMarkAsBefore() {
        assertContentEquals(everyMark { line("Charcoal pencil", 8.0, mm = 2) }.dabs, line("Charcoal pencil", 8.0, mm = 2).dabs)
        for (n in listOf("2B", "2H", "6B", "Proto Pencil")) for (p in listOf(.2, .6)) assertContentEquals(everyMark { line(n, 1.0, p) }.dabs, line(n, 1.0, p).dabs, "$n at $p")
    }
}
