package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.render.RegionRenderer
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** JBX-19: the drawing as a layered Photoshop file. A small reader here reads the bytes back, with no Photoshop in the room. */
class PsdExportTest {
    private class Got(val name: String, val unicode: String?, val opacity: Int, val key: String, val rgba: ByteArray)
    private class Psd(val w: Int, val h: Int, val layers: List<Got>, val merged: ByteArray)

    private fun unpack(b: ByteBuffer, n: Int): ByteArray {
        val out = ByteArray(n); var o = 0
        while (o < n) {
            val c = b.get().toInt()
            if (c >= 0) { repeat(c + 1) { out[o++] = b.get() } }
            else if (c != -128) { val v = b.get(); repeat(1 - c) { out[o++] = v } }
        }
        return out
    }

    private fun skip(b: ByteBuffer) { val n = b.int; b.position(b.position() + n) }

    private fun read(bytes: ByteArray): Psd {
        val b = ByteBuffer.wrap(bytes)
        val sig = ByteArray(4).also { b.get(it) }
        assertEquals("8BPS", String(sig)); assertEquals(1, b.short.toInt())
        b.position(b.position() + 6)
        assertEquals(4, b.short.toInt()); val h = b.int; val w = b.int
        assertEquals(8, b.short.toInt()); assertEquals(3, b.short.toInt())
        skip(b) // colour mode data
        skip(b) // resources
        val lmLen = b.int; val lmEnd = b.position() + lmLen
        val infoLen = b.int; val infoStart = b.position()
        val count = -b.short.toInt()
        class Rec(val ids: List<Int>, val lens: List<Int>, val name: String, val uni: String?, val op: Int, val key: String)
        val recs = ArrayList<Rec>()
        repeat(count) {
            assertEquals(listOf(0, 0, h, w), listOf(b.int, b.int, b.int, b.int))
            val nch = b.short.toInt(); val ids = ArrayList<Int>(); val lens = ArrayList<Int>()
            repeat(nch) { ids.add(b.short.toInt()); lens.add(b.int) }
            assertEquals("8BIM", String(ByteArray(4).also { b.get(it) }))
            val key = String(ByteArray(4).also { b.get(it) }); val op = b.get().toInt() and 0xFF
            b.get(); b.get(); b.get()
            val extraLen = b.int; val extraEnd = b.position() + extraLen
            skip(b); skip(b)
            val nl = b.get().toInt() and 0xFF; val nm = String(ByteArray(nl).also { b.get(it) })
            b.position(b.position() + ((4 - (1 + nl) % 4) % 4))
            var uni: String? = null
            while (b.position() < extraEnd) {
                assertEquals("8BIM", String(ByteArray(4).also { b.get(it) }))
                val k = String(ByteArray(4).also { b.get(it) }); val l = b.int; val end = b.position() + l
                if (k == "luni") { val n = b.int; uni = String(CharArray(n) { b.short.toInt().toChar() }) }
                b.position(end)
            }
            recs.add(Rec(ids, lens, nm, uni, op, key))
        }
        val layers = recs.map { r ->
            val planes = r.ids.map { _ -> 0 }.indices.map { i ->
                val end = b.position() + r.lens[i]
                assertEquals(1, b.short.toInt())
                val counts = IntArray(h) { b.short.toInt() and 0xFFFF }
                val plane = ByteArray(w * h)
                for (y in 0 until h) { val row = unpack(b, w); System.arraycopy(row, 0, plane, y * w, w) }
                assertEquals(end, b.position())
                plane
            }
            val rgba = ByteArray(w * h * 4)
            for (c in 0 until 4) for (i in 0 until w * h) rgba[i * 4 + c] = planes[c][i]
            Got(r.name, r.uni, r.op, r.key, rgba)
        }
        b.position(infoStart + infoLen)
        assertTrue(b.position() <= lmEnd, "pos ${b.position()} lmEnd $lmEnd lmLen $lmLen infoLen $infoLen")
        b.position(lmEnd)
        assertEquals(1, b.short.toInt())
        val counts = IntArray(4 * h) { b.short.toInt() and 0xFFFF }
        val merged = ByteArray(w * h * 4)
        for (c in 0 until 4) for (y in 0 until h) {
            val row = unpack(b, w); for (x in 0 until w) merged[(y * w + x) * 4 + c] = row[x]
        }
        assertEquals(0, b.remaining())
        return Psd(w, h, layers, merged)
    }

    private fun solid(r: Int, g: Int, b: Int, a: Int): ByteArray {
        val t = ByteArray(RegionRenderer.TILE_BYTES)
        var i = 0
        while (i < t.size) { t[i] = r.toByte(); t[i + 1] = g.toByte(); t[i + 2] = b.toByte(); t[i + 3] = a.toByte(); i += 4 }
        return t
    }

    private fun layer(id: String, name: String, op: Float = 1f, blend: BlendMode = BlendMode.NORMAL, visible: Boolean = true) =
        Layer(id = id, name = name, kind = LayerKind.PAINT, visible = visible, opacity = op, blend = blend,
            cels = listOf(Cel(id = "$id-cel", tiles = listOf("0_0"))))

    private fun contents(layers: List<Layer>): JbContents {
        val doc = JbDocument(
            version = cc.joycreator.joybrush.core.doc.DOC_VERSION, id = "d", name = "n", paper = Paper(color = "#FFFFFF"),
            boards = listOf(Board("b1", "Board 1", BoardKind.CANVAS, RectPx(0, 0, 40, 30))),
            layers = layers, activeLayerId = layers.first().id, activeBoardId = "b1",
        )
        val colours = listOf(solid(200, 10, 20, 255), solid(10, 200, 20, 128), solid(10, 20, 200, 255))
        return JbContents(doc, layers.indices.associate { Triple(layers[it].id, "${layers[it].id}-cel", "0_0") to colours[it % 3] }, emptyMap())
    }

    private fun export(c: JbContents, paper: Boolean = false, warn: (String) -> Unit = {}): Psd {
        val o = ByteArrayOutputStream()
        PsdExport.write(o, c, "b1", null, paper, onWarning = warn)
        return read(o.toByteArray())
    }

    @Test fun packBitsRoundTripsRunsAndLiterals() {
        val rnd = java.util.Random(7)
        for (n in listOf(1, 2, 3, 127, 128, 129, 300, 1000)) {
            val src = ByteArray(n) { if (rnd.nextInt(3) == 0) 5 else rnd.nextInt(4).toByte() }
            val packed = PsdWriter.packBits(src)
            assertContentEquals(src, unpack(ByteBuffer.wrap(packed), n), "n=$n")
        }
        assertTrue(PsdWriter.packBits(ByteArray(1000)).size < 20, "a clear row costs a few bytes")
    }

    @Test fun layersComeOutBottomFirstWithNameOpacityAndBlend() {
        val psd = export(contents(listOf(layer("a", "Background"), layer("b", "Gloss é", 0.5f, BlendMode.MULTIPLY))))
        assertEquals(40 to 30, psd.w to psd.h)
        assertEquals(listOf("Background", "Gloss ?"), psd.layers.map { it.name })
        assertEquals(listOf<String?>("Background", "Gloss é"), psd.layers.map { it.unicode })
        assertEquals(listOf("norm", "mul "), psd.layers.map { it.key })
        assertEquals(listOf(255, 128), psd.layers.map { it.opacity })
    }

    @Test fun layerPixelsSurviveAndTheCompositeHasTheArt() {
        val psd = export(contents(listOf(layer("a", "Red"))))
        val px = psd.layers[0].rgba
        assertEquals(listOf(200, 10, 20, 255), (0 until 4).map { px[it].toInt() and 0xFF })
        // outside tile 0_0's drawn area nothing exists; whole 40x30 board sits inside tile 0_0 so it is all red
        assertEquals(listOf(200, 10, 20, 255), (0 until 4).map { psd.merged[(29 * 40 + 39) * 4 + it].toInt() and 0xFF })
    }

    @Test fun hiddenLayersAreLeftOutWithAWarning() {
        val said = ArrayList<String>()
        val psd = export(contents(listOf(layer("a", "Keep"), layer("b", "Hide", visible = false))), warn = { said.add(it) })
        assertEquals(listOf("Keep"), psd.layers.map { it.name })
        assertTrue(said.single().contains("Hide"))
    }

    @Test fun paperIsALayerAtTheBottom() {
        val psd = export(contents(listOf(layer("a", "Red"))), paper = true)
        assertEquals(listOf("Paper", "Red"), psd.layers.map { it.name })
        assertEquals(listOf(255, 255, 255, 255), (0 until 4).map { psd.layers[0].rgba[it].toInt() and 0xFF })
    }

    @Test fun everyBlendModeButEraseHasAKey() {
        val keys = BlendMode.entries.filter { it != BlendMode.ERASE_BELOW }.map { PsdWriter.blendKey(it)!! }
        assertEquals(keys.size, keys.toSet().size, "no two modes share a key")
        assertTrue(keys.all { it.length == 4 })
    }

    @Test fun eraseBelowIsRefusedNotApproximated() {
        val c = contents(listOf(layer("a", "Rubber", blend = BlendMode.ERASE_BELOW)))
        val msg = assertFailsWith<JbArchiveException> { PsdExport.write(ByteArrayOutputStream(), c, "b1", null, false) }.message.orEmpty()
        assertTrue(msg.contains("erase below") && msg.contains("Rubber"), msg)
    }

    @Test fun anOversizeSideIsRefusedBeforeAnyByte() {
        assertFailsWith<IllegalArgumentException> { PsdWriter.write(ByteArrayOutputStream(), 30001, 1, emptyList(), ByteArray(30001 * 4)) }
    }

    @Test fun aFileWrittenInSmallBandsReadsBackTheSame() {
        val w = 37; val h = 23
        fun noise(seed: Int) = ByteArray(w * h * 4).also { java.util.Random(seed.toLong()).nextBytes(it) }
        val a = noise(1); val b = ByteArray(w * h * 4); val merged = noise(3)
        fun cut(all: ByteArray): (Int, Int) -> ByteArray = { y, n -> all.copyOfRange(y * w * 4, (y + n) * w * 4) }
        val asked = ArrayList<Int>()
        for (rows in listOf(1, 5, 23, 100)) {
            val out = ByteArrayOutputStream()
            PsdWriter.writeInBands(out, w, h, rows, listOf(PsdBandLayer("noise", 1f, "norm", cut(a)),
                PsdBandLayer("clear", 0.5f, "mul ", { y, n -> asked.add(n); cut(b)(y, n) })), cut(merged))
            val got = read(out.toByteArray())
            assertContentEquals(a, got.layers[0].rgba)
            assertContentEquals(b, got.layers[1].rgba)
            assertContentEquals(onWhite(merged), got.merged)
            assertTrue(asked.all { it <= rows }); asked.clear()
        }
    }

    /** What Photoshop keeps in the flat picture: the colours laid on white, the see-through part beside them as a channel. */
    private fun onWhite(px: ByteArray) = ByteArray(px.size) { i ->
        val a = px[i / 4 * 4 + 3].toInt() and 0xFF
        if (i % 4 == 3) px[i] else (((px[i].toInt() and 0xFF) * a + 255 * (255 - a) + 127) / 255).toByte()
    }

    /** 12-24: written as they were, a reader took the white out of a line's soft edge that was never put in, and a preview was black. */
    @Test fun theFlatPictureIsLaidOnWhiteAsPhotoshopKeepsIt() {
        val px = byteArrayOf(-56, 10, 20, -1, -56, 10, 20, -128, 0, 0, 0, 0)
        val out = ByteArrayOutputStream()
        PsdWriter.write(out, 3, 1, listOf(PsdLayer("a", 1f, "norm", px)), px)
        val got = read(out.toByteArray())
        assertContentEquals(px, got.layers.single().rgba, "the layer itself stays as it was")
        assertEquals(listOf(200, 10, 20, 255, 227, 132, 137, 128, 255, 255, 255, 0), got.merged.map { it.toInt() and 0xFF })
    }

    @Test fun aRefusedBandLeavesNothingWrittenAndNoSpoolBehind() {
        val dir = java.nio.file.Files.createTempDirectory("psd-spool").toFile()
        val out = ByteArrayOutputStream()
        assertFailsWith<JbArchiveException> {
            PsdWriter.writeInBands(out, 4, 4, 2, listOf(PsdBandLayer("a", 1f, "norm", { _, _ -> throw JbArchiveException("no") })),
                { _, n -> ByteArray(4 * n * 4) }, dir)
        }
        assertEquals(0, out.size())
        assertEquals(0, dir.listFiles()!!.size)
        dir.delete()
    }
}
