package cc.joycreator.joybrush.core.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * JB-2.40 requirement 3 and §Q1, by hand-worked pixels: media lies on the pixels under it without changing one it does
 * not paint, and what it paints reads right over the paper.
 */
class MediaGroundTest {
    private val paper = doubleArrayOf(0.96, 0.94, 0.90)

    // Premultiplied grounds: an opaque ink line, a half-transparent grey wash, a soft red edge, and nothing.
    private val ink = doubleArrayOf(0.05, 0.05, 0.08, 1.0)
    private val grey = doubleArrayOf(0.25, 0.25, 0.25, 0.5)
    private val edge = doubleArrayOf(0.2, 0.0, 0.0, 0.2)
    private val clear = doubleArrayOf(0.0, 0.0, 0.0, 0.0)

    @Test fun renderOfNoMediaOverAGroundIsTheGroundToTheBit() {
        // u_relief = 0 in the app, so an empty pixel is lit as its base exactly: the result must be the ground itself,
        // not something that only looks the same over the paper (a grey wash at half alpha is not an opaque light grey).
        for (g in listOf(ink, grey, edge, clear)) {
            val px = MediaGround.layerPixel(MediaGround.base(g, paper), g, paper)
            for (i in 0 until 4) assertEquals(g[i], px[i], 0.0, "channel $i of ${g.toList()}")
        }
    }

    @Test fun eightBitGroundsSurviveTheTripExactly() {
        // Every 8-bit premultiplied value a look tile can hold, through the same arithmetic and back to bytes.
        for (a in 0..255 step 15) for (c in 0..a step 7) {
            val g = doubleArrayOf(c / 255.0, (a - c) / 255.0, c / 510.0, a / 255.0)
            val px = MediaGround.layerPixel(MediaGround.base(g, paper), g, paper)
            for (i in 0 until 4) assertEquals(Math8.byte(g[i]), Math8.byte(px[i]), "a=$a c=$c channel $i")
        }
    }

    @Test fun paintOverAGroundReadsAsTheLitResultOverThePaper() {
        // Watercolour glazed over an ink line, and over a grey wash: whatever the media made of the base, the layer pixel
        // over the paper colour is exactly that.
        for (g in listOf(ink, grey, edge, clear)) {
            val base = MediaGround.base(g, paper)
            for (lit in listOf(DoubleArray(3) { base[it] * 0.6 }, doubleArrayOf(0.2, 0.5, 0.7), doubleArrayOf(0.99, 0.98, 0.97))) {
                val shown = MediaGround.overPaper(MediaGround.layerPixel(lit, g, paper), paper)
                for (i in 0 until 3) assertEquals(lit[i], shown[i], 1e-9, "ground ${g.toList()} lit ${lit.toList()}")
            }
        }
    }

    @Test fun aGlazeOverInkDoesNotEraseIt() {
        // Check 3 of the spec: watercolour over ink glazes it. The ink stays at least as dark as it was.
        val base = MediaGround.base(ink, paper)
        val glazed = MediaGround.layerPixel(DoubleArray(3) { base[it] * 0.9 }, ink, paper)
        assertEquals(1.0, glazed[3], 1e-12, "an opaque ground stays opaque")
        assertTrue((0 until 3).all { glazed[it] <= ink[it] + 1e-12 })
    }

    @Test fun unmixGivesBackWhatTheMediaHandedOver() {
        // K26: the stroke's paint alone, out of the layer pixel and its ground, is the coverage the look laid over it; laid
        // over the ground again it is the layer pixel.
        for (g in listOf(ink, grey, edge, clear)) {
            val base = MediaGround.base(g, paper)
            for (lit in listOf(DoubleArray(3) { base[it] * 0.6 }, doubleArrayOf(0.2, 0.5, 0.7), doubleArrayOf(0.99, 0.98, 0.97), base)) {
                val px = MediaGround.layerPixel(lit, g, paper)
                val d = MediaGround.unmix(px, g)
                // Never more coverage than the media handed over (the half-byte slack only ever lowers it, on dark grounds).
                assertTrue(d[3] <= MediaGround.leastCover(lit, base)[3] + 1e-9, "ground ${g.toList()} lit ${lit.toList()}")
                for (i in 0 until 4) assertEquals(px[i], d[i] + g[i] * (1.0 - d[3]), 0.5 / 255.0 + 1e-9, "channel $i, ground ${g.toList()} lit ${lit.toList()}")
            }
        }
    }

    @Test fun unmixOfEightBitTilesStaysAValidPixelThatComposesBack() {
        // The tiles are RGBA8: a layer pixel is some paint over its ground, rounded to bytes. Whatever the rounding, D is
        // premultiplied (colour <= alpha) and D over G is within half a byte of it.
        fun bytes(v: DoubleArray) = DoubleArray(4) { Math8.byte(v[it]) / 255.0 }
        for (a in 0..255 step 17) for (c in 0..a step 11) for (pa in 0..255 step 23) for (pc in 0..pa step 19) {
            val g = doubleArrayOf(c / 255.0, (a - c) / 255.0, c / 510.0, a / 255.0)
            val p = doubleArrayOf(pc / 255.0, (pa - pc) / 255.0, pc / 510.0, pa / 255.0)
            val l = bytes(DoubleArray(4) { p[it] + g[it] * (1.0 - p[3]) })
            val d = MediaGround.unmix(l, g)
            assertTrue(d[3] in 0.0..1.0 && (0 until 3).all { d[it] in 0.0..d[3] }, "D ${d.toList()}")
            for (i in 0 until 4) assertTrue(kotlin.math.abs(l[i] - (d[i] + g[i] * (1.0 - d[3]))) <= 0.5 / 255.0 + 1e-9,
                "channel $i, L ${l.toList()} G ${g.toList()} D ${d.toList()}")
        }
    }

    private object Math8 { fun byte(v: Double) = kotlin.math.round(v * 255.0).toInt() }

    @Test
    fun opaqueOilOverADarkLineKeepsItsOwnColourWhenTheLineGoes() {
        val paper = doubleArrayOf(0.95, 0.93, 0.88)
        val line = doubleArrayOf(0.05, 0.05, 0.05, 1.0)
        val oil = doubleArrayOf(0.3, 0.3, 0.3, 1.0)   // thick grey: the same over the line and over the paper
        val d = MediaGround.unmixHiding(oil, line, oil, paper)
        for (i in 0 until 4) assertEquals(oil[i], d[i] + line[i] * (1.0 - d[3]), 1e-9, "composes back, channel $i")
        // The line deleted: what is left over the paper is the oil, not the faint white of the least coverage.
        val gone = MediaGround.overPaper(d, paper)
        for (i in 0 until 3) assertEquals(0.3, gone[i], 1e-9, "channel $i")
        val least = MediaGround.overPaper(MediaGround.unmix(oil, line), paper)
        assertTrue(least[0] > 0.8, "the least coverage alone would leave a pale gap (${least.toList()})")
    }

    @Test
    fun translucentPaintOverALineIsRecoveredAsItWas() {
        val paper = doubleArrayOf(0.95, 0.93, 0.88)
        val line = doubleArrayOf(0.05, 0.1, 0.05, 1.0)
        val paint = doubleArrayOf(0.1, 0.05, 0.2, 0.5)   // premultiplied, half see-through
        val layer = DoubleArray(4) { paint[it] + line[it] * (1.0 - paint[3]) }
        val d = MediaGround.unmixHiding(layer, line, paint, paper)
        for (i in 0 until 4) assertEquals(paint[i], d[i], 1e-9, "channel $i")
    }

    @Test
    fun hidingIsOnlyTakenWhereTheGroundIsOpaqueAndDiffersFromThePaper() {
        val paper = doubleArrayOf(0.95, 0.93, 0.88)
        val oil = doubleArrayOf(0.3, 0.3, 0.3, 1.0)
        for (ground in listOf(doubleArrayOf(0.025, 0.025, 0.025, 0.5), doubleArrayOf(0.9, 0.9, 0.85, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 0.0))) {
            val layer = MediaGround.layerPixel(doubleArrayOf(0.3, 0.3, 0.3), ground, paper)
            assertEquals(MediaGround.unmix(layer, ground).toList(), MediaGround.unmixHiding(layer, ground, oil, paper).toList(), "ground ${ground.toList()}")
        }
        val line = doubleArrayOf(0.05, 0.05, 0.05, 1.0)
        assertEquals(MediaGround.unmix(oil, line).toList(), MediaGround.unmixHiding(oil, line, null, paper).toList())
        // No paint here at all: nothing comes out.
        assertEquals(listOf(0.0, 0.0, 0.0, 0.0), MediaGround.unmixHiding(line, line, doubleArrayOf(0.0, 0.0, 0.0, 0.0), paper).toList())
    }
}
