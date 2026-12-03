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
