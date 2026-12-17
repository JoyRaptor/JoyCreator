package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.EraserPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DRG-d: which lines a smudge cuts, the names their pieces get, and which pieces become paint. */
class SmudgeTakeTest {
    private val plane = LinePlane("layer", null)
    private val ink = BrushPreset(id = "ink", name = "Ink", engine = "stamp", size = Param(6f),
        tip = TipSpec(corner = 2f, hardness = Param(1f)), spacing = 0.04f, accumulate = "wash")
    private fun line(id: String, y: Float = 0f, seq: Long = 1L) = StrokeRecord(id, ink.id, 7L, 0f, 1f,
        (0..100).map { PenSample(it * 2f, y, it * 8.0, 1f) }, seq = seq)
    private val path = EraserPath(doubleArrayOf(100.0, 100.0), doubleArrayOf(-20.0, 20.0), 4.0)

    @Test fun theTouchedPieceIsBakedAndTheEndsGetFreeNames() {
        // "h~2" is taken by another line already, so the middle piece is h~3 and the far end h~4.
        val plan = SmudgeTake.plan(plane, listOf(line("h"), line("h~2", y = 500f, seq = 2L)), path) { ink }
        val cut = plan.cuts.single()
        assertEquals(plane.address("h"), cut.address)
        assertEquals(listOf("h", "h~3", "h~4"), cut.pieces.map { it.id })
        assertEquals(setOf(plane.address("h~3")), plan.bake)
    }

    @Test fun aLineCoveredEndToEndIsBakedWholeWithoutACut() {
        val short = StrokeRecord("s", ink.id, 1L, 0f, 1f, listOf(PenSample(99f, 0f, 0.0), PenSample(101f, 0f, 8.0)))
        val plan = SmudgeTake.plan(plane, listOf(short), path) { ink }
        assertTrue(plan.cuts.isEmpty())
        assertEquals(setOf(plane.address("s")), plan.bake)
    }

    @Test fun lockedLinesAndMissesAreLeftAlone() {
        val plan = SmudgeTake.plan(plane, listOf(line("a").copy(locked = true), line("b", y = 300f)), path) { ink }
        assertTrue(plan.cuts.isEmpty() && plan.bake.isEmpty())
    }

    @Test fun theTrailKeepsTheWidestDabAndThinsClosePoints() {
        val trail = SmudgeTrail()
        assertNull(trail.path())
        trail.add(listOf(Dab(0f, 0f, 4f), Dab(0.5f, 0f, 8f), Dab(10f, 0f, 6f)))
        val p = trail.path()!!
        assertEquals(8.0, p.radius)
        assertEquals(listOf(0.0, 10.0), p.xs.toList(), "a point closer than a quarter of the widest dab is skipped")
    }
}
