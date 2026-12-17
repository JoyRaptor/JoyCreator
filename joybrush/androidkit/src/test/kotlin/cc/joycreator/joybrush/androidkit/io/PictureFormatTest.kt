package cc.joycreator.joybrush.androidkit.io

import kotlin.test.*

/** JBX-20: JPEG and WebP beside PNG. JPEG has no transparency, so a clear pixel must become paper, never black. */
class PictureFormatTest {
    @Test fun eachFormatNamesItsFileAndKind() {
        assertEquals("image/png" to ".png", PictureFormat.PNG.let { it.mime to it.extension })
        assertEquals("image/jpeg" to ".jpg", PictureFormat.JPEG.let { it.mime to it.extension })
        assertEquals("image/webp" to ".webp", PictureFormat.WEBP.let { it.mime to it.extension })
        assertTrue(PictureFormat.PNG.keepsTransparency)
        assertFalse(PictureFormat.JPEG.keepsTransparency)
    }

    @Test fun aClearPixelBecomesTheBackgroundNotBlack() {
        val out = PictureFormat.flattenOnto(intArrayOf(0x00000000), 0xFFFFFFFF.toInt())
        assertEquals(0xFFFFFFFF.toInt(), out[0])
    }

    @Test fun anOpaquePixelIsUntouchedAndAHalfClearOneBlends() {
        val out = PictureFormat.flattenOnto(intArrayOf(0xFFFF0000.toInt(), 0x80000000.toInt()), 0xFFFFFFFF.toInt())
        assertEquals(0xFFFF0000.toInt(), out[0])
        // black at alpha 128 over white: 255 * (127/255) = 127 on every channel, fully opaque.
        assertEquals(0xFF7F7F7F.toInt(), out[1])
    }

    /** EVD-p: a band of straight RGBA flattens exactly as the ARGB path does. */
    @Test fun aBandOfRgbaFlattensLikeTheArgbPath() {
        val argb = intArrayOf(0xFFFF0000.toInt(), 0x80000000.toInt(), 0x00112233, 0x40C08020)
        val rgba = ByteArray(argb.size * 4)
        for (i in argb.indices) {
            val p = argb[i]
            rgba[i * 4] = (p shr 16).toByte(); rgba[i * 4 + 1] = (p shr 8).toByte()
            rgba[i * 4 + 2] = p.toByte(); rgba[i * 4 + 3] = (p ushr 24).toByte()
        }
        val into = IntArray(argb.size + 1) { 7 }
        PictureFormat.flattenRgbaOnto(rgba, argb.size, 0xFFFFFFFF.toInt(), into)
        assertContentEquals(PictureFormat.flattenOnto(argb, 0xFFFFFFFF.toInt()), into.copyOf(argb.size))
        assertEquals(7, into[argb.size], "only count pixels are written")
    }

    @Test fun theInputIsNotChanged() {
        val src = intArrayOf(0x00112233)
        PictureFormat.flattenOnto(src, 0xFFFFFFFF.toInt())
        assertEquals(0x00112233, src[0])
    }

    @Test fun anUnknownNameFallsBackToPng() {
        assertEquals(PictureFormat.PNG, PictureFormat.fromName("nope"))
        assertEquals(PictureFormat.JPEG, PictureFormat.fromName("JPEG"))
    }
}
