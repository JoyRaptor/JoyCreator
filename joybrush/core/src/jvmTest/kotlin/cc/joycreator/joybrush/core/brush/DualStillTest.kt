package cc.joycreator.joybrush.core.brush

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.RefCanvas
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.TipShape
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** v20: a second tip that lies still under the stroke, as Photoshop's does, so dabs that overlap keep its holes. */
class DualStillTest {
    private val grit = ImageMask.fromR8(64, 64, ByteArray(64 * 64).also { px ->
        val r = SplitMix(5)
        repeat(90) {
            val cx = r.nextFloat() * 64; val cy = r.nextFloat() * 64; val rad = 1f + r.nextFloat() * 5f
            val dark = (120 + r.nextFloat() * 135).toInt().toByte()
            for (y in 0 until 64) for (x in 0 until 64)
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) < rad * rad) px[y * 64 + x] = dark
        }
    })
    private val set = SampledTipSet(listOf("grit.png"), listOf(grit))

    private fun brush(still: Boolean, spacing: Float = .1f, mode: DualMode = DualMode.multiply) = BrushPreset(id = "b", name = "B",
        size = Param(60f), spacing = spacing, tip = TipSpec(hardness = Param(1f), dual = DualTipSpec(shape = null,
            image = DualImageSpec("grit.png"), scale = .9f, spacing = .6f, mode = mode, alongStroke = still)))

    private fun wave(x: Float) = 60f + 15f * sin((x - 50f) / 60f)

    private fun dabs(p: BrushPreset, dx: Float = 0f): List<Dab> {
        val mask = DualTips.bake(p.tip.dual!!, 11L, set)
        val placer = BrushDabber(p, 11L, dualMask = mask).placer()
        return placer.add((0..80).map { PenSample(50f + it * 5f + dx, wave(50f + it * 5f), it * 8.0, pressure = .7f) })
    }

    private fun paint(name: String, dabs: List<Dab>): Array<FloatArray> {
        val c = RefCanvas()
        c.beginStroke("l", 0f, 0f, 0f, 1f, Accumulate.WASH, StrokeBlend.NORMAL, TipShape(hardness = 1f))
        c.addDabs(dabs); c.endStroke()
        val w = 500; val h = 120
        val a = Array(h) { y -> FloatArray(w) { x -> c.pixel("l", x, y)[3] } }
        val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until h) for (x in 0 until w) im.setRGB(x, y, (255 * (1 - a[y][x])).toInt().coerceIn(0, 255) * 0x10101)
        File("build/dual-still").mkdirs(); ImageIO.write(im, "png", File("build/dual-still/$name.png"))
        return a
    }

    /** Along the stroke's middle, away from its ends. */
    private fun middle(a: Array<FloatArray>): List<Float> =
        (100..400).flatMap { x -> (-15..15).map { d -> a[wave(x.toFloat()).toInt() + d][x] } }

    @Test fun closeDabsKeepTheHolesOfAMaskThatLiesStill() {
        val riding = middle(paint("riding", dabs(brush(false))))
        val still = middle(paint("still", dabs(brush(true))))
        val mask = DualTips.bake(brush(true).tip.dual!!, 11L, set).bytes().map { (it.toInt() and 255) / 255f }
        assertTrue(riding.count { it < .3f } < riding.size * .02f, "a mask that rides on the dab fills its own holes")
        assertTrue(still.count { it < .3f } > still.size * .1f, "one that lies still keeps them: ${still.count { it < .3f }} of ${still.size}")
        assertEquals(mask.average(), still.average(), .1, "the stroke is about as dark as the mask itself")
    }

    @Test fun howCloseTheDabsStandDoesNotChangeHowDarkItIs() {
        for (mode in DualMode.entries) {
            val close = middle(paint("close-$mode", dabs(brush(true, .05f, mode)))).average()
            val far = middle(paint("far-$mode", dabs(brush(true, .25f, mode)))).average()
            assertTrue(abs(close - far) < .1, "$mode: $close and $far")
        }
    }

    @Test fun aMovedStrokeKeepsItsPattern() {
        val here = dabs(brush(true)); val there = dabs(brush(true), dx = 64f)
        assertEquals(here.size, there.size)
        for ((a, b) in here.zip(there)) {
            assertEquals(a.dualAt!!.x, b.dualAt!!.x, .02f); assertEquals(a.dualAt!!.y, b.dualAt!!.y, .02f)
        }
        assertTrue(dabs(brush(false)).all { it.dualAt == null })
    }

    @Test fun onlyABrushThatUsesItIsANewerFile() {
        val old = BrushJson.encode(brush(false)); val new = BrushJson.encode(brush(true))
        assertFalse(old.contains("alongStroke"))
        val back = BrushJson.decodeChecked(new)
        assertEquals(VERSION_DUAL_STILL, back.version); assertTrue(assertNotNull(back.tip.dual).alongStroke)
        assertFailsWith<BrushException> { BrushJson.decode(new.replace("\"version\": 20", "\"version\": 19")) }
    }
}
