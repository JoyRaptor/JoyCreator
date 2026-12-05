package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * TWEEN-LIVE piece 2: which tiles an in-between redraws and with what, decided from the engine's own line bookkeeping
 * without a GPU. A tile is base ∘ (its items in seq order), exactly as an edit composes it; only the lines change.
 */
class TweenOverlayPlanTest {
    /** One tile per 100 px column, by the samples' x: easy to reason about. */
    private fun columns(r: StrokeRecord): Set<Long> = r.samples.map { Tiles.key((it.x / 100f).toInt(), 0) }.toSet()
    private fun key(column: Int) = Tiles.key(column, 0)

    private fun line(id: String, x: Float, seq: Long) = StrokeRecord(id, "pen", 1L, 0f, 1f,
        listOf(PenSample(x, 10f, 0.0), PenSample(x + 5f, 10f, 8.0)), seq = seq)

    private val plane = LinePlane("L", "cel-a")

    private fun lines(vararg records: StrokeRecord) = NativeLines { r, _ -> columns(r) }.also { n ->
        records.forEach { n.put(plane, it.id, it) }
    }

    @Test
    fun anUnchangedSceneNeedsNoOverlay() {
        val a = line("a", 10f, 1); val b = line("b", 210f, 2)
        assertNull(TweenOverlayPlan.plan(lines(a, b), plane, listOf(a, b)) { columns(it) })
    }

    @Test
    fun aMovedLineRedrawsWhereItWasAndWhereItIsNowAndNothingElse() {
        val a = line("a", 10f, 1); val still = line("still", 410f, 2)
        val n = lines(a, still)
        n.setBase(plane, key(0), 77)
        val moved = a.copy(samples = a.samples.map { it.copy(x = it.x + 200f) })
        val plan = TweenOverlayPlan.plan(n, plane, listOf(moved, still)) { columns(it) }!!
        assertEquals(setOf(key(0), key(2)), plan.tiles.map { it.key }.toSet())
        val old = plan.tiles.first { it.key == key(0) }
        assertEquals(77, old.base, "the left tile goes back to its base")
        assertTrue(old.lines.isEmpty())
        val now = plan.tiles.first { it.key == key(2) }
        assertNull(now.base); assertTrue(now.baseIsTile, "a tile no item crossed before is its own base")
        assertEquals(listOf("a"), now.lines.map { it.id })
        // The still line is far away: it is not even rendered.
        assertEquals(listOf("a"), plan.render.map { it.id })
    }

    @Test
    fun unchangedLinesUnderAndOverKeepTheirPlaceInTime() {
        val under = line("under", 20f, 1); val mover = line("mover", 30f, 2); val over = line("over", 40f, 4)
        val n = lines(under, mover, over)
        n.setSlab(plane, 3, key(0), 55, "erase")
        val nudged = mover.copy(colorArgb = 0xFF00FF00.toInt())
        val plan = TweenOverlayPlan.plan(n, plane, listOf(under, nudged, over)) { columns(it) }!!
        val tile = plan.tiles.single()
        assertEquals(listOf(1L, 2L, 4L), tile.lines.map { it.seq })
        assertEquals(nudged, tile.lines[1])
        assertEquals(listOf(3L to "erase"), tile.slabs.map { it.seq to it.op })
        assertEquals(setOf("under", "mover", "over"), plan.render.map { it.id }.toSet())
    }

    @Test
    fun aWiderRenderThanTheEstimateIsCoveredOnTheSecondPass() {
        val a = line("a", 10f, 1)
        val n = lines(a)
        val moved = a.copy(samples = a.samples.map { it.copy(x = it.x + 1f) })
        val widened = TweenOverlayPlan.plan(n, plane, listOf(moved)) { columns(it) + key(5) }!!
        assertTrue(widened.tiles.any { it.key == key(5) })
    }
}
