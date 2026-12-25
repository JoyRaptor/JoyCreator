package cc.joycreator.joybrush.androidkit.input

import cc.joycreator.joybrush.androidkit.BrushLibrary
import cc.joycreator.joybrush.core.input.PenSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JB-2.11c: the quick line looks like the brush it stands in for (Note 9, 2026-12-25: brick red for rose, a pencil twice as thick). */
class ShapeDraftTest {
    private val all = BrushLibrary.builtIn()
    private val heavy = all.filter { ShapeDraft.heavy(it) }
    private fun by(id: String) = all.first { it.id == id }
    private fun hand(p: Float) = List(9) { PenSample(10f * it, 0f, 8.0 * it, pressure = p, tilt = 0f, azimuth = 0f) }
    private fun channels(c: Int) = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)

    @Test fun itIsAsWideAsTheBrushAtThisPressAndAtHalfOfIt() {
        assertTrue(heavy.size > 20)
        for (b in heavy) for (p in listOf(.3f, .6f, 1f)) {
            val line = ShapeDraft.of(b, hand(p), RED)
            fun wide(q: Float) = line.sizePx * (line.minSizeFraction + (1 - line.minSizeFraction) * q)
            if (p == .6f) println("DRAFT ${b.id}: size ${b.size.base}, line ${wide(.3f)} .. ${wide(.6f)}")
            for (q in listOf(p, p / 2)) {
                val own = ShapeDraft.across(b, hand(p)[4], q).coerceIn(2f, 400f)
                assertTrue("${b.id} pressed $p, at $q: ${wide(q)} for $own", wide(q) in own * .85f - 1f..own * 1.15f + 1f)
            }
        }
    }

    @Test fun aPencilsPointIsThinnerThanItsSize() {
        val b = by("media:dry:Proto Pencil")
        assertTrue(ShapeDraft.of(b, hand(.45f), RED).sizePx < b.size.base * .95f)
        assertTrue("pressing widens it", ShapeDraft.across(b, hand(1f)[4], 1f) > ShapeDraft.across(b, hand(1f)[4], .3f))
    }

    @Test fun oilIsAsPaleAsItsPaint() {
        val c = channels(ShapeDraft.of(by("media:paste:All-round"), hand(.6f), RED).argb)
        assertTrue("rose, not brick: $c", c[0] in 170..185 && c[1] in 66..73 && c[2] in 66..73)
        val white = channels(ShapeDraft.shown(by("media:paste:All-round"), -1))
        assertTrue("$white", white.all { it in 247..251 })
    }

    @Test fun aColouredPencilKeepsItsColourAndABlackOneIsGraphite() {
        val b = by("media:dry:2B")
        assertEquals(RED, ShapeDraft.shown(b, RED))
        val grey = channels(ShapeDraft.shown(b, 0xFF000000.toInt()))
        assertTrue("$grey", grey.distinct().size == 1 && grey[0] in 1..150)
    }

    private companion object { val RED = 0xFFB02A1E.toInt() }
}
