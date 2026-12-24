package cc.joycreator.joybrush.androidkit.brush

import cc.joycreator.joybrush.androidkit.BrushFileImport
import cc.joycreator.joybrush.androidkit.MaterializedBrushImports
import cc.joycreator.joybrush.core.brush.BrushException
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.SampledTipSpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** BRUSH-IMPORT: one brush is one `.brush.json` file holding its recipe and its tip pictures. */
class BrushFileTest {
    private val png = MaterializedBrushImports.pngCodec.encodeAlpha(2, 2, byteArrayOf(0, 64, 127, -1))
    private val plain = BrushPreset(id = "imported.kyle.ink", name = "Kyle Ink", size = Param(9f), sourceFormat = "abr")
    private val sampled = plain.copy(tip = plain.tip.copy(sampled = SampledTipSpec(listOf("tips/one.png"))))

    @Test fun aBrushWithPicturesComesBackWholeFromOneFile() {
        val text = BrushFile.write(sampled, FrozenBrushPngs.snapshot(mapOf("tips/one.png" to png)))
        assertTrue(text.contains("\"assets\""))
        val back = BrushFile.read(text)
        assertEquals(sampled.id, back.preset.id)
        assertEquals(sampled.name, back.preset.name)
        assertEquals("abr", back.preset.sourceFormat)
        assertEquals(setOf("tips/one.png"), back.images.paths)
        assertContentEquals(png, back.images.requirePng("tips/one.png"))
    }

    @Test fun aBrushWithoutPicturesIsAnOrdinaryBrushFile() {
        val text = BrushFile.write(plain, FrozenBrushPngs.empty())
        assertFalse(text.contains("\"assets\""))
        assertEquals(plain.id, BrushFile.read(text).preset.id)
        assertTrue(BrushFile.read(text).images.paths.isEmpty())
    }

    @Test fun brokenFilesAreRefusedForTheLogNotMisread() {
        assertFailsWith<BrushException> { BrushFile.read("{not json") }
        val good = BrushFile.write(sampled, FrozenBrushPngs.snapshot(mapOf("tips/one.png" to png)))
        assertFailsWith<BrushException> { BrushFile.read(good.replace(Regex("\"tips/one.png\": \"[^\"]+\""), "\"tips/one.png\": \"%%%\"")) }
        assertFailsWith<BrushException> { BrushFile.read(good.replace("\"tips/one.png\": \"", "\"../escape.png\": \"")) }
    }

    @Test fun aPickedFileSaysWhatCameInInPlainWords() {
        val myb = """{"version": 3, "comment": "", "group": "", "parent_brush_name": "",
            "settings": {"radius_logarithmic": {"base_value": 1.5, "inputs": {}}}}"""
        val one = BrushFileImport.run("Soft charcoal.myb", myb.encodeToByteArray())
        assertEquals(1, one.brushes.size)
        assertEquals("Added 1 brush from \"Soft charcoal\".", one.sentence)
        val notBrush = BrushFileImport.run("holiday.jpg", byteArrayOf(-1, -40, -1, 0))
        assertTrue(notBrush.brushes.isEmpty())
        assertEquals("\"holiday\" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes.", notBrush.sentence)
        val broken = BrushFileImport.run("Broken.abr", byteArrayOf(0, 6, 0, 2, 1))
        assertTrue(broken.brushes.isEmpty())
        assertEquals("None of the brushes in \"Broken\" could come across. Nothing was added. The file may be damaged or only half downloaded.", broken.sentence)
        assertTrue(broken.reasons.isNotEmpty())
    }

    /** A photo saved as .png starts with PNG bytes, as a Krita .kpp does, and used to be tried as a Krita brush. */
    @Test fun aPlainPicturePickedByMistakeIsNotABrushFile() {
        val photo = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 0, 0, 0, 0)
        val said = "\"holiday\" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes."
        val r = BrushFileImport.run("holiday.png", photo)
        assertTrue(r.brushes.isEmpty())
        assertEquals(said, r.sentence)
        // A picture with no name at all gets the same plain answer.
        assertEquals(said, BrushFileImport.run("holiday", photo).sentence)
        // A real Krita brush keeps its own path, whatever the name: a .kpp is tried, and says why in the log.
        val kpp = BrushFileImport.run("pen.kpp", photo)
        assertTrue(kpp.sentence.startsWith("None of the brushes in \"pen\""))
    }

    // ---- BIM-a: the words for every kind of picked file -------------------------------------------------------------

    @Test fun anEmptyFileOrAnEmptySetSaysSoInPlainWordsAndNeverThrows() {
        val said = "isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes."
        assertEquals("\"empty\" $said", BrushFileImport.run("empty", ByteArray(0)).sentence)
        assertEquals("\"empty\" $said", BrushFileImport.run("empty.dat", ByteArray(0)).sentence)
        for (name in listOf("e.abr", "e.brush", "e.brushset", "e.kpp", "e.bundle", "e.myb")) {
            val r = BrushFileImport.run(name, ByteArray(0))
            assertTrue(r.brushes.isEmpty(), name)
            assertEquals("None of the brushes in \"e\" could come across. Nothing was added. The file may be damaged or only half downloaded.", r.sentence, name)
            assertFalse(r.sentence.contains("Exception"), name)
        }
        assertTrue(BrushFileImport.run(null, ByteArray(0)).sentence.startsWith("\"this file\""))
    }

    @Test fun noFileEverEscapesAsAnExceptionOrAnEmptySentence() {
        val junk = listOf(
            byteArrayOf(0), ByteArray(16) { 0 }, ByteArray(300) { -1 }, ByteArray(300) { (it * 31).toByte() },
            "PK".encodeToByteArray() + ByteArray(40), "{".encodeToByteArray(), "{\"settings\": 5}".encodeToByteArray(),
            byteArrayOf(0, 6, -1, -1, -1, -1, -1, -1, -1, -1))
        for (name in listOf("a.abr", "a.brush", "a.brushset", "a.kpp", "a.bundle", "a.myb", "a", "a.zip")) for (b in junk) {
            val r = BrushFileImport.run(name, b)
            assertTrue(r.sentence.isNotBlank(), "$name ${b.size}")
            assertTrue(r.brushes.isEmpty(), "$name ${b.size}")
        }
    }

    @Test fun fiveLeftOutOfEightSaysAndTwoMore() {
        val brushes = (1..3).map { BrushFileImport.Brush(plain, FrozenBrushPngs.empty(), emptyList()) }
        val r = BrushFileImport.describe("Big set", brushes, listOf("A", "B", "C", "D", "E"), emptyList())
        assertEquals("Added 3 brushes from \"Big set\". 5 could not come across: A, B, C and 2 more.", r.sentence)
        val one = BrushFileImport.describe("Set", brushes.take(1), listOf("A"), emptyList())
        assertEquals("Added 1 brush from \"Set\". 1 could not come across: A.", one.sentence)
        val none = BrushFileImport.describe("Set", emptyList(), listOf("A", "B"), emptyList())
        assertEquals("None of the brushes in \"Set\" could come across. Nothing was added.", none.sentence)
    }

    // ---- BIM-h: the "is this a Krita brush" test reads the picture's text chunks, not its pixels --------------------

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val n = data.size
        return byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) +
            type.encodeToByteArray() + data + ByteArray(4)
    }
    private val sig = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)

    @Test fun aPhotoWhosePixelsSpellPresetIsStillNotABrush() {
        val photo = sig + chunk("IHDR", ByteArray(13)) + chunk("IDAT", "xx preset xx".encodeToByteArray()) + chunk("IEND", ByteArray(0))
        val r = BrushFileImport.run("holiday.png", photo)
        assertEquals("\"holiday\" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes.", r.sentence)
    }

    @Test fun aPngWithAPresetTextChunkIsTriedAsAKritaBrushAndRefusedInWordsWhenItIsNotOne() {
        val fake = sig + chunk("IHDR", ByteArray(13)) + chunk("tEXt", "preset\u0000<x/>".encodeToByteArray()) + chunk("IEND", ByteArray(0))
        val r = BrushFileImport.run("pen.png", fake)
        assertTrue(r.brushes.isEmpty())
        assertTrue(r.sentence.startsWith("None of the brushes in \"pen\""), r.sentence)
        assertTrue(BrushFileImport.pngHasText(fake, "preset"))
        assertFalse(BrushFileImport.pngHasText(fake, "version"))
    }

    // ---- BIM-b / BIM-c: reading a picked file under a cap -----------------------------------------------------------

    private class Endless(var left: Long) : java.io.InputStream() {
        override fun read(): Int = if (left-- > 0) 7 else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = minOf(len.toLong(), left).toInt(); left -= n; java.util.Arrays.fill(b, off, off + n, 7); return n
        }
    }

    @Test fun aFileUnderTheCapIsReadWholeWhateverSizeThePickerSaid() {
        val data = ByteArray(1000) { it.toByte() }
        for (declared in listOf(-1L, 0L, 1L, 999L, 1000L, 1001L, 5000L)) {
            val r = BrushFileImport.readCapped(data.inputStream(), declared, 10_000)
            assertContentEquals(data, r.bytes, "declared $declared")
        }
        assertEquals(0, BrushFileImport.readCapped(ByteArray(0).inputStream(), 0, 100).bytes!!.size)
    }

    @Test fun aFileOverTheCapIsRefusedWhetherItAdmitsItOrLies() {
        val tooBig = BrushFileImport.tooBig(100)
        assertEquals(tooBig, BrushFileImport.readCapped(Endless(10), 101, 100).sentence)           // admits
        assertEquals(tooBig, BrushFileImport.readCapped(Endless(101), -1, 100).sentence)           // size unknown
        assertEquals(tooBig, BrushFileImport.readCapped(Endless(101), 5, 100).sentence)            // understates
        assertEquals(tooBig, BrushFileImport.readCapped(Endless(Long.MAX_VALUE), 100, 100).sentence) // never ends
        assertContentEquals(ByteArray(100) { 7 }, BrushFileImport.readCapped(Endless(100), -1, 100).bytes)  // exactly the cap
        assertContentEquals(ByteArray(100) { 7 }, BrushFileImport.readCapped(Endless(100), 100, 100).bytes)
    }

    @Test fun aMissingStreamIsOneSentence() {
        assertEquals("That file could not be opened.", BrushFileImport.readCapped(null, 10).sentence)
        assertTrue(BrushFileImport.MAX_BYTES >= 32L * 1024 * 1024)
    }
}
