package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushDabber
import cc.joycreator.joybrush.core.brush.BrushException
import cc.joycreator.joybrush.core.brush.BrushInput
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.ColorMode
import cc.joycreator.joybrush.core.brush.DabInputs
import cc.joycreator.joybrush.core.brush.DualMode
import cc.joycreator.joybrush.core.brush.DualTips
import cc.joycreator.joybrush.core.brush.Dynamics
import cc.joycreator.joybrush.core.brush.ImageMask
import cc.joycreator.joybrush.core.brush.SampleCoverage
import cc.joycreator.joybrush.core.brush.TipAngleSource
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * BRA-1: does a brush someone brings along draw what its own program drew? The files are ours
 * (`tools/make_arrival_brushes.py`), one ask to a brush, in the layouts Photoshop, Procreate and Krita write.
 */
class ArrivingBrushesTest {
    private object Codec : ImportedTipPngCodec {
        override fun encodeAlpha(width: Int, height: Int, alpha: ByteArray): ByteArray {
            val im = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            for (i in alpha.indices) im.setRGB(i % width, i / width, ((alpha[i].toInt() and 255) shl 24) or 0xffffff)
            return ByteArrayOutputStream().also { ImageIO.write(im, "png", it) }.toByteArray()
        }
        override fun inspect(png: ByteArray): ImportedPngDimensions =
            ImageIO.read(ByteArrayInputStream(png))?.let { ImportedPngDimensions(it.width, it.height) } ?: throw BrushException("not a PNG")
    }

    private fun bytes(name: String) = ArrivingBrushesTest::class.java.getResourceAsStream("/arrivals/$name")!!.use { it.readBytes() }
    private val photoshop by lazy { AbrImport.convertWithAssets(bytes("Photoshop set.abr"), "p", Codec) }
    private val procreate by lazy { ProcreateImport.convertBrushSetWithAssets(bytes("Procreate set.brushset"), "p", Codec) }
    private val krita by lazy { KritaImport.convertBundleWithAssets(bytes("Krita set.bundle"), "p", Codec) }

    private fun MaterializedImportLibrary.get(name: String): BrushPreset = one(name).preset
    private fun MaterializedImportLibrary.one(name: String) =
        brushes.singleOrNull { it.preset.name.endsWith(name) } ?: error("$name not in ${brushes.map { it.preset.name }}, refused ${refused.map { it.name + ": " + it.reason }}")
    private fun lost(p: BrushPreset) = ImportNotes.lostOf(p)

    private fun pen(pressure: Float = 1f, tilt: Float = 0f, distance: Float = 0f, random: Float = 1f) = DabInputs(pressure = pressure, tilt = tilt,
        speedPxPerS = 0f, direction = 0f, lean = 0f, distancePx = distance, random = random, strokeRandom = 1f, barrel = 0f)

    @Test fun everyBrushOfEverySetComesInLegal() {
        for ((lib, n) in listOf(photoshop to 10, procreate to 7, krita to 11)) {
            assertEquals(emptyList(), lib.refused)
            assertEquals(n, lib.brushes.size)
            for (b in lib.brushes) assertEquals(emptyList(), BrushValidate.validate(b.preset), b.preset.name)
        }
    }

    // ---- Photoshop ----------------------------------------------------------------------------------------------

    /** Every object in the file carries 25 fade steps; with its control off that was read as a fade in from nothing. */
    @Test fun aControlThatIsOffChangesNothing() {
        val p = photoshop.get("Marker, all controls off")
        for (param in listOf(p.size, p.opacity, p.flow)) assertEquals(emptyList(), param.inputs)
        assertEquals(40f, Dynamics.eval(p.size, pen(pressure = 0.1f, distance = 0f)))
        assertEquals(0.6f, p.opacity.base, 1e-6f)
    }

    @Test fun aLightTouchKeepsTheMinimumDiameter() {
        val p = photoshop.get("Ink, pressure size")
        assertEquals(24f * 0.4f, Dynamics.eval(p.size, pen(pressure = 0f)), 1e-3f)
        assertEquals(24f, Dynamics.eval(p.size, pen(pressure = 1f)), 1e-3f)
    }

    /** Build-up reads the opacity at the first touch, which is the lightest: the whole stroke was all but invisible. */
    @Test fun aWashWhoseOpacityFollowsThePenIsNotFrozenAtItsFirstTouch() {
        val p = photoshop.get("Watercolor wash")
        assertEquals("wash", p.accumulate)
        assertEquals(listOf(BrushInput.pressure), p.opacity.inputs.map { it.input })
        assertEquals(listOf("wet edges"), lost(p))
    }

    @Test fun aFlatTipLeansTheWayItDidInPhotoshop() {
        val p = photoshop.get("Calligraphy 45")
        assertEquals(-45f, p.tip.angle.base) // up to the right, on a canvas whose y runs down
        assertEquals(-0.8f, p.tip.aspect, 1e-5f)
    }

    @Test fun leavesScatterTumbleAndChangeColour() {
        val one = photoshop.one("Leaves, scattered")
        val p = one.preset
        assertEquals(2f, p.scatter.amount.base) // 200 % of the brush
        assertEquals(2, p.scatter.count)
        assertTrue(p.scatter.bothAxes, "a leaf that does not follow the line scatters both ways, or an upright line stays a line")
        assertEquals(180f, p.angleJitter)
        assertEquals(40f, p.size.base, "the brush's own size, not its picture's 200 px")
        assertEquals(20f, Dynamics.eval(p.size, pen(random = 0f)), 1e-3f) // 50 % jitter leaves at least half
        assertEquals(40f, Dynamics.eval(p.size, pen(random = 1f)), 1e-3f) // and never more than the brush
        val colour = assertNotNull(p.color.dynamics)
        assertEquals(ColorMode.perDab, colour.mode)
        assertEquals(18f, colour.hueRangeDegrees, 1e-3f)
        assertEquals(0.2f, colour.valueRange, 1e-6f)
        assertEquals(emptyList(), lost(p))
    }

    @Test fun aRopeFollowsTheLineAndItsPictureIsTheMirroredOne() {
        val one = photoshop.one("Rope, follows the line")
        assertEquals(TipAngleSource.stroke, one.preset.tip.angleSource)
        fun weight(b: MaterializedBrushImport): Pair<Int, Int> {
            val im = ImageIO.read(ByteArrayInputStream(b.assets.getValue("tip.png")))
            assertEquals(2 * im.height, im.width, "its shape is kept")
            var left = 0; var right = 0
            for (y in 0 until im.height) for (x in 0 until im.width) (im.getRGB(x, y) ushr 24).let { if (x < im.width / 2) left += it else right += it }
            return left to right
        }
        val (l, r) = weight(photoshop.one("Leaves, scattered"))
        val (fl, fr) = weight(one)
        assertTrue(r > l, "the leaf is fuller at its right: $l, $r")
        assertEquals(l to r, fr to fl)
    }

    @Test fun aFadeStartsWholeAndEndsThin() {
        val p = photoshop.get("Tapered pen, fades out")
        assertEquals(20f, Dynamics.eval(p.size, pen(distance = 0f)))
        // 60 dabs, 10 % of 20 px apart: 120 px on it has faded.
        assertEquals(10f, Dynamics.eval(p.size, pen(distance = 60f)), 0.05f)
        assertEquals(0f, Dynamics.eval(p.size, pen(distance = 120f)), 0.2f) // the axis is read in 256 steps
        assertEquals(0f, Dynamics.eval(p.size, pen(distance = 900f)), 0.05f)
    }

    @Test fun aBlendModeComesAlongAndASecondTipIsMissed() {
        val p = photoshop.get("Shadow, multiply")
        assertEquals("multiply", p.blend)
        assertEquals(0.4f, p.opacity.base, 1e-6f)
        assertEquals(listOf("its second tip"), lost(p))
    }

    private fun dual(tip: ByteArray, mode: String, spacing: Double, count: Long, thrown: Long = 0) = itemOf("dualBrush", objcV("", "dualBrush",
        itemOf("useDualBrush", boolV(true)), itemOf("Brsh", tip), itemOf("BlnM", enumV("BlnM", mode)), itemOf("useScatter", boolV(true)),
        itemOf("Spcn", doubV(spacing)), itemOf("Cnt ", longV(count)), itemOf("scatterDynamics", dynamics(0, jitter = thrown))))

    /** BRA-c: Photoshop's Dual Brush, laid out as its own files have it, is the engine's second tip and is not told as lost. */
    @Test fun aSecondTipComesAlong() {
        val speck = TipEntry("speck", bottom = 4, right = 4, compression = 0, payload = ByteArray(16) { if (it % 3 == 0) 255.toByte() else 0 })
        val lib = AbrImport.convertWithAssets(file(desc = descSection(listOf(
            brush("Dry", itemOf("Brsh", computedTip(itemOf("Dmtr", longV(40)))),
                dual(sampledTip("speck", itemOf("Dmtr", longV(20))), "Drkn", 100.0, 4, thrown = 40)),
            brush("Round in round", itemOf("Brsh", sampledTip("speck", itemOf("Dmtr", longV(40)))),
                dual(computedTip(itemOf("Dmtr", longV(10)), itemOf("Rndn", longV(50)), itemOf("Angl", longV(90))), "Ovrl", 150.0, 1)),
            brush("Burnt", itemOf("Brsh", computedTip(itemOf("Dmtr", longV(40)))), dual(sampledTip("speck"), "linearBurn", 25.0, 1)),
            brush("Tiny and dense", itemOf("Brsh", computedTip(itemOf("Dmtr", longV(900)))), dual(computedTip(itemOf("Dmtr", longV(3))), "Mltp", 1.0, 16)),
            brush("Its picture is missing", itemOf("Brsh", computedTip(itemOf("Dmtr", longV(40)))), dual(sampledTip("gone"), "Mltp", 25.0, 1)),
        )), samp = sampSection(listOf(speck))), "p", Codec)
        assertEquals(emptyList(), lib.refused)
        for (b in lib.brushes) assertEquals(emptyList(), BrushValidate.validate(b.preset), b.preset.name)

        val dry = lib.one("Dry"); val d = assertNotNull(dry.preset.tip.dual)
        assertEquals(emptyList(), lost(dry.preset))
        assertEquals(0.5f, d.scale); assertEquals(0.5f, d.spacing) // four to a step stand twice as close
        assertEquals(0.8f, d.scatter, 1e-5f); assertEquals(DualMode.min, d.mode); assertTrue(d.alongStroke)
        assertEquals(setOf(assertNotNull(d.image).image), dry.assets.keys, "its picture travels with the brush")
        val im = ImageIO.read(ByteArrayInputStream(dry.assets.getValue(d.image!!.image)))
        assertEquals(255, im.getRGB(3, 0) ushr 24); assertEquals(0, im.getRGB(1, 0) ushr 24)

        val round = lib.one("Round in round"); val r = assertNotNull(round.preset.tip.dual)
        assertNotNull(round.preset.tip.sampled)
        assertEquals(0.5f, assertNotNull(r.shape).aspect, "a flat tip that stands up")
        assertEquals(listOf("how its second tip blends"), lost(round.preset))
        assertTrue(DualTips.bake(r, 7L).stats.candidateCount > 0)

        val burnt = assertNotNull(lib.get("Burnt").tip.dual)
        assertEquals(DualMode.subtract, burnt.mode); assertTrue(burnt.image!!.invert)
        DualTips.bake(assertNotNull(lib.get("Tiny and dense").tip.dual), 7L)

        val gone = lib.get("Its picture is missing")
        assertNull(gone.tip.dual); assertEquals(listOf("its second tip"), lost(gone))
    }

    @Test fun namesInOtherAlphabetsAreWhole() {
        assertEquals(listOf("Акварель", "筆ペン"), photoshop.brushes.takeLast(2).map { it.preset.name })
        procreate.get("Кисть"); krita.get("和筆")
    }

    /** Photoshop 6 and older: "very common in free sets", and refused outright before. */
    @Test fun anOldPhotoshopFileComesIn() {
        val lib = AbrImport.convertWithAssets(bytes("Photoshop old.abr"), "p", Codec)
        assertEquals(emptyList(), lib.refused)
        val (round, leaf) = lib.brushes.map { it.preset }
        assertEquals("brush 1", round.name)
        assertEquals(listOf(35f, 0.15f, -30f, 0.8f), listOf(round.size.base, round.spacing, round.tip.angle.base, round.tip.hardness.base))
        assertEquals(-0.5f, round.tip.aspect)
        assertEquals("Old leaf", leaf.name)
        assertEquals(48f, leaf.size.base)
        assertNotNull(leaf.tip.sampled)
    }

    /** One damaged tip costs its own brush, not the file. */
    @Test fun aDamagedTipCostsOnlyItsOwnBrush() {
        val good = TipEntry("good", bottom = 2, right = 2, compression = 0, payload = ByteArray(4) { 100 })
        val bad = TipEntry("bad", bottom = 2, right = 2, compression = 1, payload = byteArrayOf(0x7F, 0, 0x7F, 0))
        val lib = AbrImport.convert(file(desc = descSection(listOf(
            brush("Bad", itemOf("Brsh", sampledTip("bad"))), brush("Good", itemOf("Brsh", sampledTip("good"))))),
            samp = sampSection(listOf(bad, good))), "p")
        assertEquals(listOf("Good"), lib.brushes.map { it.preset.name })
        assertEquals(listOf("Bad"), lib.refused.map { it.name })
    }

    @Test fun aTipBiggerThanTheEngineTakesComesInSmaller() {
        val tip = TipEntry("big", bottom = 1500, right = 3000, compression = 0, payload = ByteArray(3000 * 1500) { 200.toByte() })
        val one = AbrImport.convertWithAssets(file(desc = descSection(listOf(brush("Big", itemOf("Brsh", sampledTip("big"))))),
            samp = sampSection(listOf(tip))), "p", Codec).brushes.single()
        val im = ImageIO.read(ByteArrayInputStream(one.assets.getValue("tip.png")))
        assertEquals(1500 to 750, im.width to im.height)
        assertEquals(200, im.getRGB(700, 300) ushr 24)
        assertEquals(3000f, one.preset.size.base)
    }

    // ---- Procreate ----------------------------------------------------------------------------------------------

    @Test fun aProcreateSizeIsAShareAndAPenTapers() {
        val p = procreate.get("Studio pen")
        assertEquals(18f, p.size.base, 1e-3f) // 30 %, and not 0.3 px
        assertEquals(0f, p.tip.aspect, "a round tip is round")
        assertEquals(18f * 0.2f, Dynamics.eval(p.size, pen(pressure = 0f)), 1e-3f)
        assertEquals(4f, assertNotNull(p.line).taperIn, 1e-3f)
        assertEquals(emptyList(), lost(p))
    }

    @Test fun aGlazeIsAsSoftAsItsFileSays() {
        val p = procreate.get("Soft glaze")
        assertEquals(0.4f, p.opacity.base, 1e-6f)
        assertEquals(0f, Dynamics.eval(p.opacity, pen(pressure = 0f)), 1e-6f)
    }

    @Test fun aGrainStaysBehindAndIsSaid() {
        for (name in listOf("Chalk", "Built-in grain")) {
            val p = procreate.get(name)
            assertEquals(listOf("its grain (your own paper shows instead)"), lost(p), name)
            assertTrue(p.paper.influence > 0f, "$name shows the drawing's paper")
        }
    }

    @Test fun aFlatTipTurnsWithTheLine() {
        val p = procreate.get("Flat, turns with the line")
        assertEquals(TipAngleSource.stroke, p.tip.angleSource)
        assertEquals(-0.7f, p.tip.aspect, 1e-5f)
    }

    @Test fun confettiIsManyColours() = assertEquals(90f, assertNotNull(procreate.get("Confetti").color.dynamics).hueRangeDegrees, 1e-3f)

    @Test fun aSetKnowsItsNameAndItsBrushesDoNotRepeatIt() {
        val p = ImportNotes.tagged(procreate.get("Studio pen"), "Procreate set", 0, 5)
        assertEquals("Studio pen", p.name)
        assertEquals("Arrivals", ImportNotes.setOf(p))
    }

    // ---- Krita --------------------------------------------------------------------------------------------------

    @Test fun aFlatKritaPenIsWideAndTurns() {
        val p = krita.get("Flat pen, turns")
        assertEquals(-0.7f, p.tip.aspect, 1e-5f)
        assertEquals(TipAngleSource.stroke, p.tip.angleSource)
    }

    @Test fun aSoftAirbrushIsSoftAndFaint() {
        val p = krita.get("Soft airbrush")
        assertEquals(0f, p.tip.hardness.base)
        assertEquals(0.3f, p.opacity.base, 1e-6f)
    }

    @Test fun aSquareTipIsSquareAndLeaningThePenWidensIt() {
        val p = krita.get("Square, tilts wide")
        assertTrue(p.tip.corner >= 16f)
        val upright = Dynamics.eval(p.size, pen(tilt = 0f))
        val flat = Dynamics.eval(p.size, pen(tilt = 1.5f))
        assertEquals(40f * 0.2f, upright, 1e-3f)
        assertTrue(flat > 38f, "leaned right over: $flat")
    }

    @Test fun aDottedBrushIsDots() = assertEquals(1.5f, krita.get("Dotted").spacing)

    @Test fun aPictureInsideThePresetIsItsTip() {
        val one = krita.one("Leaf inside")
        val tip = assertNotNull(one.preset.tip.sampled)
        assertEquals(60f, one.preset.size.base, "120 px at half its size, never the size curve's 1")
        // Ink on white: the leaf paints and the paper round it does not (the first try painted the paper; seen on the shelf).
        val im = ImageIO.read(ByteArrayInputStream(one.assets.values.single()))
        val mask = ImageMask.fromArgb(im.width, im.height, im.getRGB(0, 0, im.width, im.height, null, 0, im.width), tip.coverage, tip.invert)
        assertEquals(255, mask.bytes()[im.width * 20 + 60].toInt() and 255, "on the leaf")
        assertEquals(0, mask.bytes()[0].toInt() and 255, "the corner")
        assertEquals(1, one.assets.size)
        assertEquals(emptyList(), lost(one.preset))
    }

    @Test fun aGimpTipBesideThePresetIsItsTip() {
        val one = krita.one("GIMP leaf beside")
        assertEquals(60f, one.preset.size.base)
        assertEquals(SampleCoverage.alpha, assertNotNull(one.preset.tip.sampled).coverage)
    }

    @Test fun aTipThatIsNowhereIsAVisibleRoundBrushAndSaysSo() {
        val p = krita.get("Lost tip")
        assertNull(p.tip.sampled)
        assertEquals(40f, p.size.base)
        assertTrue(lost(p).single().contains("its own tip picture"), "${lost(p)}")
    }

    @Test fun anEraserErases() = assertEquals("erase", krita.get("Eraser").blend)

    @Test fun scatterIsAsWideAsItsNumber() {
        val p = krita.get("Scatter small")
        assertEquals(0.5f, p.scatter.amount.base)
        assertEquals(listOf(BrushInput.random), p.scatter.amount.inputs.map { it.input })
    }

    @Test fun aBlenderAddsNoColour() {
        val p = krita.get("Blender")
        assertEquals("smudge", p.engine)
        assertEquals(0f, p.smudge.load)
        assertFalse(p.smudge.paint)
        assertEquals(0.2f, p.smudge.pickup, 1e-5f)
    }

    /** Newer Krita writes a third part on a curve point ("is_corner"), and that lost the whole brush. */
    @Test fun aNewerCurveIsReadAndSpacingGrowsWithTheRootOfTheSize() {
        val p = krita.get("和筆")
        assertEquals(listOf(0.5f, 0.6f), p.size.inputs.single().curve[1])
        assertEquals(0.4f / kotlin.math.sqrt(24f), p.spacing, 1e-4f)
    }

    // ---- what the person is told ----------------------------------------------------------------------------------

    @Test fun theSentenceNamesWhatMostOfThemLost() {
        assertEquals(" 2 of them will paint a little differently: no wet edges, no second tip.",
            ImportNotes.summary(photoshop.brushes.map { it.preset }))
        assertEquals("", ImportNotes.summary(listOf(photoshop.get("Calligraphy 45"))))
        val p = ImportNotes.tagged(photoshop.get("Watercolor wash"), "Inks", 2, 7)
        assertEquals("From Photoshop, Inks. Not carried over: wet edges.", ImportNotes.line(p))
        assertEquals(photoshop.get("Watercolor wash"), ImportNotes.bare(p).copy(extensions = p.extensions - setOf(ImportNotes.SET, ImportNotes.AT, ImportNotes.WHEN)))
    }

    /** The dabber takes every one of them: a stroke is laid, and no dab is lost or endless. */
    @Test fun everyStampBrushLaysAStroke() {
        for (p in (photoshop.brushes + procreate.brushes + krita.brushes).map { it.preset }.filter { it.engine == "stamp" && it.tip.sampled == null && it.color.dynamics == null }) {
            val d = BrushDabber(p, 7L)
            for (i in 0..20) {
                val look = d.look(cc.joycreator.joybrush.core.input.PenSample(x = i * 5f, y = 0f, pressure = 0.6f, tilt = 0.4f, azimuth = 0f, timeMs = i * 8.0), i * 5f, i)
                assertTrue(look.radius.isFinite() && look.radius > 0f && look.angle.isFinite() && look.flow > 0f, "${p.name} dab $i: $look")
            }
        }
    }
}
