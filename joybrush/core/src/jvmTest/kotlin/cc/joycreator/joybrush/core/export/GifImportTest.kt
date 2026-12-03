package cc.joycreator.joybrush.core.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** GIF -> sprite sheet conversion: frame count, timing, size, loop, cap. Round-trips our own encoder. */
class GifImportTest {

    private fun flat(w: Int, h: Int, r: Int, g: Int, b: Int, a: Int = 255): ByteArray {
        val px = ByteArray(w * h * 4)
        for (i in 0 until w * h) {
            px[i * 4] = r.toByte(); px[i * 4 + 1] = g.toByte(); px[i * 4 + 2] = b.toByte(); px[i * 4 + 3] = a.toByte()
        }
        return px
    }

    private fun gif(frames: Int, delayMs: Int = 100, w: Int = 8, h: Int = 6, loop: Boolean = true): ByteArray {
        val enc = GifEncoder(w, h, loop)
        for (i in 0 until frames) enc.addFrame(flat(w, h, (i * 40) % 256, 255 - (i * 40) % 256, 0), delayMs)
        return enc.finish()
    }

    @Test
    fun decodesFrameCountSizeAndColours() {
        val r = GifImport.decode(gif(3))
        assertEquals(8, r.width); assertEquals(6, r.height)
        assertEquals(3, r.frames.size)
        assertEquals(0, r.frames[0].rgba[0].toInt() and 0xFF)
        assertEquals(255, r.frames[0].rgba[1].toInt() and 0xFF)
        assertEquals(40, r.frames[1].rgba[0].toInt() and 0xFF)
        assertEquals(255, r.frames[1].rgba[3].toInt() and 0xFF)
    }

    @Test
    fun keepsPerFrameDelays() {
        val enc = GifEncoder(4, 4)
        enc.addFrame(flat(4, 4, 255, 0, 0), 100)
        enc.addFrame(flat(4, 4, 0, 255, 0), 250)
        enc.addFrame(flat(4, 4, 0, 0, 255), 40)
        val r = GifImport.decode(enc.finish())
        assertEquals(listOf(100, 250, 40), r.frames.map { it.delayMs })
    }

    @Test
    fun transparentPixelsStayTransparent() {
        val enc = GifEncoder(2, 1)
        val px = byteArrayOf(10, 20, 30, -1, 0, 0, 0, 0)
        enc.addFrame(px, 100)
        val r = GifImport.decode(enc.finish())
        assertEquals(255, r.frames[0].rgba[3].toInt() and 0xFF)
        assertEquals(0, r.frames[0].rgba[7].toInt() and 0xFF)
    }

    @Test
    fun loopSettingIsKept() {
        assertTrue(GifImport.decode(gif(2, loop = true)).loops)
        assertTrue(!GifImport.decode(gif(2, loop = false)).loops)
    }

    @Test
    fun becomesAnOrdinarySpriteSheetWithTimingAsWeights() {
        val enc = GifEncoder(4, 4)
        enc.addFrame(flat(4, 4, 255, 0, 0), 100)
        enc.addFrame(flat(4, 4, 0, 255, 0), 300)
        val out = GifImport.toSpriteSheet(enc.finish(), "Dance")
        val sheet = (out as GifImport.Outcome.Ready).sheet
        assertEquals(2, out.frameCount)
        // 100 ms and 300 ms: tick 100 ms = 10 fps, weights 1 and 3.
        assertTrue(sheet.sidecarJson.contains("\"weights\""), sheet.sidecarJson)
        assertTrue(sheet.sidecarJson.contains("\"fps\": 10"), sheet.sidecarJson)
        assertEquals(8, sheet.width); assertEquals(4, sheet.height)
    }

    @Test
    fun tooManyFramesGivesAPlainMessageNotACrash() {
        val out = GifImport.toSpriteSheet(gif(GifImport.MAX_FRAMES + 1, 100, 2, 2), "Big")
        val tooBig = out as GifImport.Outcome.TooBig
        assertTrue(tooBig.message.contains("${GifImport.MAX_FRAMES}"), tooBig.message)
        assertTrue(!tooBig.message.contains("Exception"))
    }

    @Test
    fun notAGifGivesAPlainMessage() {
        val out = GifImport.toSpriteSheet(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8), "x")
        assertTrue(out is GifImport.Outcome.Unreadable)
        assertTrue(!(out as GifImport.Outcome.Unreadable).message.contains("Exception"))
    }
}
