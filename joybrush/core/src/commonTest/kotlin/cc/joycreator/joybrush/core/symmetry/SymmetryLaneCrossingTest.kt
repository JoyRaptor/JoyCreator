package cc.joycreator.joybrush.core.symmetry

import cc.joycreator.joybrush.core.brush.BrushJson
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * SET-b mirror, second half (Note 9 queue 98, APK of 92a1514cc): every copy's recording now replays the very dabs its
 * lane drew (SymmetryReplayParityTest), yet the recoloured-and-back Sponge mirror still came back with other pixels.
 *
 * The dabs are the same; what differs is how they reach the layer. Live, ALL lanes' dabs go into ONE engine stroke
 * (`JbCanvasView.paintLanes`, one `addDabs`), so where the copies cross their paint merges in one buffer and goes on once.
 * A line edit redraws each copy's line as its OWN unit (`GlPaintEngine.prepareRecordedLine`) and lays the units one over
 * the other, so where they cross the paint goes on twice. The bench's slowC is a C round the middle of the view and the
 * mirror's axis runs through that middle, so the copy lies on the same circle: half of each C lies on the other.
 *
 * The stroke-wide numbers the GPU takes once per stroke (opacity, hardness, grain) are lane 0's live; a copy's line takes
 * its own. Those agree for every lane, so they are not the difference (pinned here so they stay that way).
 *
 * So the canvas must know, at the lift, whether two lanes' dabs share a pixel; copies that cross stay pixels, as the fill
 * pen's overlapping copies do (`FillLine.overlap`). [LaneCrossing] is fed exactly as `paintLanes` feeds the engine.
 */
class SymmetryLaneCrossingTest {

    /** The Sponge as shipped (brushes/sponge/brush.json), frozen for a line (version 7, as `BrushBehaviors.forLine`). */
    private val sponge: BrushPreset = BrushJson.decode(
        """
        {
          "format": "joybrush.brush", "version": 7, "id": "joybrush.sponge", "name": "Sponge", "engine": "stamp",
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

    private val seed = 20261211L
    private val smoothing = 0.2f
    private val w = 1080f
    private val h = 1920f

    /** The bench's mirror (BenchRunner.applySymmetry, jb_symmetry 2): a vertical axis through the middle of the view. */
    private val mirror = Guide.Symmetry(Pt(w / 2.0, h / 2.0), Pt(w / 2.0, h / 2.0 - 400.0), count = 2)

    /** StrokeReplay's sweep: pressure swells and fades, the pen leans ~35 degrees and turns slowly. */
    private fun sweep(ms: Double, path: (Double) -> Pair<Float, Float>): List<PenSample> {
        val n = (ms / 1000.0 * 120).toInt()
        return List(n + 1) { i ->
            val t = i.toDouble() / n
            val (x, y) = path(t)
            PenSample(x, y, t * ms, pressure = (0.25 + 0.55 * sin(PI * t)).toFloat(), tilt = 0.6f,
                azimuth = (0.9 + 0.4 * sin(2 * PI * t)).toFloat())
        }
    }

    /** The bench's slowC: a C of radius 35% of the width round the middle of the view, 600 ms. */
    private val slowC = sweep(600.0) { t ->
        val a = (135.0 + (-135.0 - 135.0) * t) * PI / 180
        (w * 0.5f + (w * 0.35f * cos(a)).toFloat()) to (h * 0.5f - (w * 0.35f * sin(a)).toFloat())
    }

    /** The bench's blue1: a line on the left half only, well clear of the axis and so of its own copy. */
    private val blue1 = sweep(900.0) { t ->
        (w * 0.05f + (w * 0.40f * t).toFloat()) to (h * 0.55f - (h * 0.25f * t).toFloat())
    }

    private class Drawn(val crossing: LaneCrossing, val lanes: List<SymmetryLane>, val dabs: List<List<Dab>>)

    /** The lanes as the canvas runs them (feed, then `paintLanes` per event, then `finishLanes`), each lane's dabs counted. */
    private fun draw(samples: List<PenSample>, guide: Guide.Symmetry): Drawn {
        val set = SymmetryLanes.build(guide, LaneBrush.File(sponge), SymmetryFamily.STAMP, seed, smoothing, 1f)
        val crossing = LaneCrossing()
        val dabs = set.lanes.map { ArrayList<Dab>() }
        for (s in samples) for (i in set.lanes.indices) {
            val laid = set.lanes[i].dabs(set.lanes[i].feed(s))
            crossing.add(i, laid)
            dabs[i].addAll(laid)
        }
        for (i in set.lanes.indices) set.lanes[i].finish().also { crossing.add(i, it); dabs[i].addAll(it) }
        return Drawn(crossing, set.lanes, dabs)
    }

    @Test fun theBenchsMirroredSpongeCCrossesItsCopy() {
        val drawn = draw(slowC, mirror)
        assertEquals(2, drawn.lanes.size)
        assertTrue(drawn.dabs.all { it.isNotEmpty() })
        assertTrue(drawn.crossing.crossed, "the mirrored C lies on its own circle: the copies share pixels on both sides of the axis")
    }

    @Test fun copiesThatNeverMeetDoNotCross() {
        val drawn = draw(blue1, mirror)
        assertTrue(drawn.dabs.all { it.isNotEmpty() })
        assertFalse(drawn.crossing.crossed, "a line on the left half and its copy on the right never meet")
    }

    @Test fun aLaneCrossingItselfIsNotTwoLanesCrossing() {
        // One lane's dabs merge in its own line's buffer on replay just as they did live: only two lanes can cross.
        val crossing = LaneCrossing()
        val dab = Dab(x = 100f, y = 100f, radius = 20f, angle = 0f, flow = 1f, cap = 1f)
        crossing.add(0, listOf(dab, dab.copy(x = 105f), dab.copy(x = 110f)))
        crossing.add(1, listOf(dab.copy(x = 900f)))
        assertFalse(crossing.crossed)
    }

    @Test fun twoLanesCrossWhereTheirTipsReachEachOtherAndNotBefore() {
        val dab = Dab(x = 100f, y = 100f, radius = 20f, angle = 0f, flow = 1f, cap = 1f)
        val reach = cc.joycreator.joybrush.core.paint.TipMath.extent(dab.radius, dab.anchor, dab.sampled, dab.aspect)
        val apart = LaneCrossing()
        apart.add(0, listOf(dab))
        apart.add(1, listOf(dab.copy(x = dab.x + 2f * reach + 1f)))
        assertFalse(apart.crossed, "tips whose whole extents stay apart")
        val touching = LaneCrossing()
        touching.add(0, listOf(dab))
        touching.add(1, listOf(dab.copy(x = dab.x + 2f * reach - 1f)))
        assertTrue(touching.crossed, "tips whose extents meet")
    }

    @Test fun theStrokeWideNumbersAgreeForEveryLane() {
        // Live, a copy is drawn with lane 0's stroke-wide uniforms; its line, with its own. They must not differ.
        val drawn = draw(slowC, mirror)
        val first = drawn.lanes[0]
        for (lane in drawn.lanes) {
            assertEquals(first.strokeOpacity, lane.strokeOpacity)
            assertEquals(first.strokeHardness, lane.strokeHardness)
            assertEquals(first.strokeGrain, lane.strokeGrain)
        }
    }
}
