package cc.joycreator.joybrush.core.symmetry

import cc.joycreator.joybrush.core.brush.BrushJson
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.InkReplay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SET-b mirror (queue 94, 12-11): the Sponge under a mirror kept two lines, but recolouring them redrew the copy with
 * different pixels. The live drawing is the reference: each lane's recording, replayed the way a line edit replays it
 * (`InkReplay.replay(record, brush)`, no lane arguments, as `GlPaintEngine.prepareRecordedLine` calls it), must give
 * back the very dabs that lane drew. The copy's angle frame (a mirror reflects the tip's base angle and its angle
 * jitter) and its scatter handedness are part of what it drew.
 */
class SymmetryReplayParityTest {

    /** The Sponge as shipped (brushes/sponge/brush.json): an image tip with a 180 degree angle jitter. */
    private val sponge: BrushPreset = BrushJson.decode(
        """
        {
          "format": "joybrush.brush", "version": 6, "id": "joybrush.sponge", "name": "Sponge", "engine": "stamp",
          "tip": { "corner": 2, "aspect": 0, "hardness": { "base": 0.55 }, "minPx": 1 },
          "size": { "base": 70, "inputs": [ { "input": "pressure", "curve": [ [0, 0.55], [1, 1] ] } ] },
          "opacity": { "base": 1, "inputs": [ { "input": "pressure", "curve": [ [0, 0.25], [0.5, 0.65], [1, 0.95] ] } ] },
          "flow": { "base": 0.7 },
          "spacing": 0.22,
          "tipTexture": { "enabled": true, "source": "image", "image": "sponge_256.png", "scale": 1, "depth": { "base": 1 }, "edge": 0.35 },
          "sizeJitter": 0.15,
          "angleJitter": 180,
          "paper": { "influence": 0.3, "directional": 0, "wet": 0.2 },
          "accumulate": "buildup",
          "blend": "normal",
          "smoothing": 0.2,
          "license": "CC0"
        }
        """.trimIndent() + "\n",
    )

    /** A brush whose tip angle, angle jitter and scatter all show a copy's frame and handedness. */
    private val scattered: BrushPreset = BrushJson.decode(
        """
        {
          "format": "joybrush.brush", "version": 5, "id": "test.scatter", "name": "Scatter", "engine": "stamp",
          "tip": { "corner": 2, "angle": { "base": 20 } },
          "size": { "base": 12 },
          "opacity": { "base": 1 }, "flow": { "base": 1 }, "spacing": 0.25,
          "angleJitter": 30, "sizeJitter": 0.3,
          "scatter": { "amount": { "base": 0.4 }, "count": 2, "bothAxes": true },
          "accumulate": "wash", "blend": "normal", "smoothing": 0.2, "license": "CC0"
        }
        """.trimIndent() + "\n",
    )

    private val seed = 20261211L
    private val smoothing = 0.2f
    private val samples = (0..24).map { i ->
        PenSample(100f + i * 9f, 300f + 40f * kotlin.math.sin(i * 0.3f), i * 8.0, pressure = 0.3f + 0.025f * i)
    }

    /** A vertical mirror at x = 500 (count 2), and a kaleidoscope of four about the same line. */
    private fun mirror(symmetric: Boolean) = Guide.Symmetry(Pt(500.0, -100.0), Pt(500.0, 900.0), count = 2, symmetric = symmetric)
    private fun kaleidoscope(symmetric: Boolean) = Guide.Symmetry(Pt(500.0, -100.0), Pt(500.0, 900.0), count = 4, symmetric = symmetric)

    /** The live lanes, as the canvas runs them: each lane fed and recorded, its dabs collected, then finished. */
    private fun live(brush: BrushPreset, guide: Guide.Symmetry): Pair<List<List<Dab>>, List<StrokeRecord>> {
        val set = SymmetryLanes.build(guide, LaneBrush.File(brush), SymmetryFamily.STAMP, seed, smoothing, 1f)
        val captures = set.lanes.mapIndexed { i, lane -> lane.capture("ln-$i", brush.id, smoothing, 1f, 0xFF356DAB.toInt()) }
        val dabs = set.lanes.map { ArrayList<Dab>() }
        for (s in samples) for (i in set.lanes.indices) {
            val released = set.lanes[i].feed(s, captures[i])
            dabs[i].addAll(set.lanes[i].dabs(released))
        }
        for (i in set.lanes.indices) dabs[i].addAll(set.lanes[i].finish())
        return dabs to captures.map { requireNotNull(it.finish()) }
    }

    private fun assertEveryLaneReplaysAsDrawn(brush: BrushPreset, guide: Guide.Symmetry, what: String) {
        val (drawn, records) = live(brush, guide)
        assertTrue(drawn.size >= 2, "$what: copies made")
        for (i in drawn.indices) {
            assertTrue(drawn[i].isNotEmpty(), "$what lane $i draws")
            val replayed = InkReplay.replay(records[i], brush).dabs
            assertEquals(drawn[i], replayed, "$what lane $i: the line's replay must be the dabs its lane drew")
        }
    }

    @Test fun theSpongesMirroredCopyReplaysAsDrawn() {
        assertEveryLaneReplaysAsDrawn(sponge, mirror(symmetric = true), "sponge mirror")
    }

    @Test fun everyCopyReplaysAsDrawnWithSymmetricOnOrOff() {
        for (symmetric in listOf(true, false)) {
            assertEveryLaneReplaysAsDrawn(sponge, mirror(symmetric), "sponge mirror symmetric=$symmetric")
            assertEveryLaneReplaysAsDrawn(sponge, kaleidoscope(symmetric), "sponge kaleidoscope symmetric=$symmetric")
            assertEveryLaneReplaysAsDrawn(scattered, mirror(symmetric), "scatter mirror symmetric=$symmetric")
            assertEveryLaneReplaysAsDrawn(scattered, kaleidoscope(symmetric), "scatter kaleidoscope symmetric=$symmetric")
        }
    }

    /** No symmetry: the one stroke's recording replays as drawn, exactly as before (the unchanged control). */
    @Test fun aPlainStrokeStillReplaysAsDrawn() {
        val lane = SymmetryLane.forFile(null, cc.joycreator.joybrush.core.brush.AngleFrame.IDENTITY, sponge, seed, true, smoothing, 1f)
        val capture = lane.capture("ln", sponge.id, smoothing, 1f, 0xFF356DAB.toInt())
        val drawn = ArrayList<Dab>()
        for (s in samples) drawn.addAll(lane.dabs(lane.feed(s, capture)))
        drawn.addAll(lane.finish())
        val record = requireNotNull(capture.finish())
        assertTrue(drawn.isNotEmpty())
        assertEquals(drawn, InkReplay.replay(record, sponge).dabs)
        // The plain stroke's record carries no lane frame, so it is still written as the v6 it always was.
        assertEquals(null, record.laneFrame)
        assertEquals(6, cc.joycreator.joybrush.core.stroke.StrokeCodec.encode(record)[4].toInt())
    }

    /** A copy's lane frame survives a save and reopen, and the reopened line still replays as its lane drew it. */
    @Test fun aCopysLaneFrameSurvivesTheFileAndStillReplaysAsDrawn() {
        val (drawn, records) = live(sponge, mirror(symmetric = true))
        val copy = records[1]
        val frame = kotlin.test.assertNotNull(copy.laneFrame, "the mirrored copy keeps its lane frame")
        assertTrue(frame.mirrorAxis != null && frame.flipAcross, "a mirror, scattered across the other way: $frame")
        assertEquals(null, records[0].laneFrame, "the original lane is the plain stroke")
        val bytes = cc.joycreator.joybrush.core.stroke.StrokeCodec.encode(copy)
        assertEquals(7, bytes[4].toInt())
        val reopened = cc.joycreator.joybrush.core.stroke.StrokeCodec.decode(bytes)
        assertEquals(copy, reopened)
        assertEquals(drawn[1], InkReplay.replay(reopened, sponge).dabs)
        // Every lane of a kaleidoscope round-trips with its own frame.
        val (_, turned) = live(scattered, kaleidoscope(symmetric = true))
        for (r in turned) assertEquals(r, cc.joycreator.joybrush.core.stroke.StrokeCodec.decode(cc.joycreator.joybrush.core.stroke.StrokeCodec.encode(r)))
    }

    /** The admitted replay (the engine's footprint path) draws the copy in its own frame too. */
    @Test fun theAdmittedReplayDrawsTheCopyAsDrawn() {
        for (brush in listOf(sponge, scattered)) {
            val (drawn, records) = live(brush, mirror(symmetric = true))
            for (i in drawn.indices) assertEquals(drawn[i], InkReplay.replayAdmitted(records[i], brush) {}.dabs, "${brush.id} lane $i")
        }
    }
}
