package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.*
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.*

class CanvasPngTest {
    @Test fun explicitImageBoardExportsItsBoundsWithoutChangingSavedSelection() {
        val original = contents()
        val doc = BoardDocumentOps.createImage(original.doc, "Crop", RectPx(-1, 0, 2, 1)) { "crop" }.doc
            .copy(activeBoardId = original.doc.activeBoardId)
        val art = original.copy(doc = doc)
        val saved = DocJson.encode(doc)
        val image = ImageIO.read(ByteArrayInputStream(CanvasPng.encodeBoard(art, "crop", false)))
        assertEquals(0, image.getRGB(0, 0))
        assertEquals(0x80FF0000.toInt(), image.getRGB(1, 0))
        assertEquals(saved, DocJson.encode(art.doc))
        assertFailsWith<JbArchiveException> { CanvasPng.encodeBoard(art, "missing", false) }
        assertFailsWith<DocException> { CanvasPng.encodeBoard(art, "crop", false, "not-a-frame") }
    }

    @Test fun explicitFrameExportUsesStoredCelAndLeavesLiveNavigationUntouched() {
        val original = contents()
        var serial = 0
        val first = RegionDocumentOps.create(original.doc, "Loop", RectPx(0, 0, 1, 1)) { "frame-export-${++serial}" }.doc
        val boardId = first.boards.last().id
        val two = RegionDocumentOps.addFrame(first, boardId, NewFrame.BLANK) { "frame-export-${++serial}" }.doc
        val board = two.boards.last()
        val region = two.layers.single().regions.single()
        val firstCel = region.frameCel.getValue(board.frames.first().id)
        val secondCel = region.frameCel.getValue(board.frames.last().id)
        val layer = two.layers.single()
        val metadata = two.copy(layers = listOf(layer.copy(cels = layer.cels.map {
            if (it.id == firstCel || it.id == secondCel) it.copy(tiles = listOf("0_0")) else it
        })))
        val red = ByteArray(TILE_BYTES).apply { this[0] = -1; this[3] = -1 }
        val green = ByteArray(TILE_BYTES).apply { this[1] = -1; this[3] = -1 }
        val art = original.copy(doc = metadata, tiles = original.tiles + mapOf(
            Triple(layer.id, firstCel, "0_0") to red, Triple(layer.id, secondCel, "0_0") to green))
        val saved = DocJson.encode(metadata)
        val selected = ImageIO.read(ByteArrayInputStream(CanvasPng.encodeBoard(art, boardId, false)))
        val earlier = ImageIO.read(ByteArrayInputStream(CanvasPng.encodeBoard(art, boardId, false, board.frames.first().id)))
        assertEquals(0xFF00FF00.toInt(), selected.getRGB(0, 0))
        assertEquals(0xFFFF0000.toInt(), earlier.getRGB(0, 0))
        assertEquals(saved, DocJson.encode(art.doc))
        assertContentEquals(red, art.tiles.getValue(Triple(layer.id, firstCel, "0_0")))
    }

    @Test fun texturedPaperExportUsesDocumentCoordinatesAndLeavesTilesUntouched() {
        val art = contents()
        val savedTile = art.tiles.values.single().copyOf()
        var calls = 0
        val renderer: (RectPx) -> ByteArray = { rect ->
            assertEquals(RectPx(0, 0, 2, 1), rect); calls++
            byteArrayOf(0, 80, 160.toByte(), 255.toByte(), 20, 40, 60, 255.toByte())
        }
        val with = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, true, renderer)))
        val without = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, false, renderer)))
        assertEquals(1, calls)
        assertEquals(0xFF802850.toInt(), with.getRGB(0, 0))
        assertEquals(0xFF14283C.toInt(), with.getRGB(1, 0))
        assertEquals(0x80FF0000.toInt(), without.getRGB(0, 0)); assertEquals(0, without.getRGB(1, 0))
        assertContentEquals(savedTile, art.tiles.values.single())
    }
    @Test fun opaqueLayerPixelIsIdenticalWithAndWithoutTexturedPaper() {
        val art = contents().let { source ->
            val tile = source.tiles.values.single().copyOf().also { it[0] = 255.toByte(); it[3] = 255.toByte() }
            source.copy(tiles = source.tiles.mapValues { tile })
        }
        val renderer: (RectPx) -> ByteArray = { byteArrayOf(1, 2, 3, -1, 4, 5, 6, -1) }
        val with = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, true, renderer)))
        val without = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, false, renderer)))
        assertEquals(without.getRGB(0, 0), with.getRGB(0, 0))
        assertEquals(255, with.getRGB(1, 0) ushr 24); assertEquals(0, without.getRGB(1, 0) ushr 24)
    }
    private fun contents(rect: RectPx = RectPx(0, 0, 2, 1)): JbContents {
        var id = 0
        val base = DocOps.newDocument("doc", "Art", rect.w, rect.h) { "id${id++}" }
        val layer = base.layers.single()
        val doc = base.copy(
            paper = Paper("#204060"),
            boards = listOf(base.boards.single().copy(rect = rect)),
            layers = listOf(layer.copy(cels = listOf(layer.cels.single().copy(tiles = listOf("0_0"))))),
        )
        val tile = ByteArray(TILE_BYTES)
        // Half-alpha premultiplied red, followed by fully transparent art.
        tile[0] = 128.toByte(); tile[3] = 128.toByte()
        return JbContents(doc, mapOf(Triple(layer.id, layer.cels.single().id, "0_0") to tile), emptyMap())
    }
    @Test fun transparentExportPreservesAlphaAndUnpremultipliesColour() {
        val image = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(contents(), false)))
        assertEquals(2, image.width); assertEquals(1, image.height)
        assertEquals(0x80FF0000.toInt(), image.getRGB(0, 0))
        assertEquals(0, image.getRGB(1, 0))
    }
    @Test fun paperOptionCompositesOntoPaperWithoutChangingDocument() {
        val art = contents()
        val image = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, true)))
        assertEquals(0xFF204060.toInt(), image.getRGB(1, 0))
        assertEquals(255, image.getRGB(0, 0) ushr 24)
        assertFalse(art.doc.paper.includeInExport)
        assertContentEquals(byteArrayOf(128.toByte(), 0, 0, 128.toByte()), art.tiles.values.single().copyOf(4))
    }
    @Test fun exportUsesSignedBoardOriginInsteadOfScreenOrigin() {
        val art = contents(RectPx(-1, 0, 2, 1))
        val image = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, false)))
        assertEquals(0, image.getRGB(0, 0))
        assertEquals(0x80FF0000.toInt(), image.getRGB(1, 0))
    }
    /** EVD-p: the bands are the same picture as one render, byte for byte, across tile seams and with paper. */
    @Test fun bandsOfAnyHeightGiveTheSameFileAsOneRender() {
        val base = contents(RectPx(-64, 32, 128, 96))
        val layer = base.doc.layers.single()
        val cel = layer.cels.single().copy(tiles = listOf("-1_0", "0_0"))
        val tiles = (-1..0).associate { tx ->
            val bytes = ByteArray(TILE_BYTES)
            for (y in 0 until 256) for (x in 0 until 256) {
                val o = (y * 256 + x) * 4
                bytes[o] = (x * 3 + tx).toByte(); bytes[o + 1] = (y * 5).toByte(); bytes[o + 3] = ((x + y) % 256).toByte()
                // premultiplied: no colour above alpha
                val a = bytes[o + 3].toInt() and 0xFF
                if ((bytes[o].toInt() and 0xFF) > a) bytes[o] = a.toByte()
                if ((bytes[o + 1].toInt() and 0xFF) > a) bytes[o + 1] = a.toByte()
            }
            Triple(layer.id, cel.id, "${tx}_0") to bytes
        }
        val art = base.copy(doc = base.doc.copy(layers = listOf(layer.copy(cels = listOf(cel)))), tiles = tiles)
        for (paper in listOf(false, true)) {
            val whole = CanvasPng.encode(art, paper)
            for (rows in listOf(1, 7, 95)) {
                val banded = CanvasPng.encodeRegion(art, null, paper, null, {}, 128L * rows)
                assertContentEquals(whole, banded, "paper $paper, $rows-row bands")
            }
        }
    }

    @Test fun aBandIsWholeTilesOfRowsWhenATilesWorthFits() {
        assertEquals(512, CanvasPng.bandRows(4000, 3000, CanvasPng.STRIP_PX))
        assertEquals(50, CanvasPng.bandRows(100, 50, CanvasPng.STRIP_PX))
        assertEquals(32, CanvasPng.bandRows(65535, 4000, CanvasPng.STRIP_PX))
        assertEquals(1, CanvasPng.bandRows(10, 10, 3))
        assertEquals(3000, CanvasPng.bandRows(2000, 3000, Long.MAX_VALUE))
    }

    @Test fun missingDeclaredPixelsAreRefused() {
        assertFailsWith<JbArchiveException> { CanvasPng.encode(contents().copy(tiles = emptyMap()), false) }
    }
    @Test fun exportKeepsPaintOnBothSidesOfNegativeTileBoundary() {
        val base = contents(RectPx(-64, 32, 128, 96))
        val layer = base.doc.layers.single()
        val cel = layer.cels.single().copy(tiles = listOf("-1_0", "0_0"))
        val tiles = (-1..0).associate { tx ->
            val bytes = ByteArray(TILE_BYTES)
            for (y in 48 until 80) for (x in -32 until 32) {
                val localX = x - tx * 256
                if (localX !in 0 until 256) continue
                val offset = (y * 256 + localX) * 4
                bytes[offset] = 20; bytes[offset + 1] = 60
                bytes[offset + 2] = 240.toByte(); bytes[offset + 3] = 255.toByte()
            }
            Triple(layer.id, cel.id, "${tx}_0") to bytes
        }
        val art = base.copy(doc = base.doc.copy(layers = listOf(layer.copy(cels = listOf(cel)))), tiles = tiles)
        for (paper in listOf(false, true)) {
            val image = ImageIO.read(ByteArrayInputStream(CanvasPng.encode(art, paper)))
            assertEquals(128, image.width); assertEquals(96, image.height)
            for (y in 0 until 96) for (x in 0 until 128) {
                val expected = if (x in 32 until 96 && y in 16 until 48) 0xFF143CF0.toInt()
                    else if (paper) 0xFF204060.toInt() else 0
                assertEquals(expected, image.getRGB(x, y), "$paper: ($x,$y)")
            }
        }
    }
}
