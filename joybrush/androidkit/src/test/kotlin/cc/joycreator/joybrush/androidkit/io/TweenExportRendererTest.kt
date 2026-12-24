package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocException
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.export.AnimExport
import cc.joycreator.joybrush.core.export.GifImport
import cc.joycreator.joybrush.core.render.RegionRenderer
import cc.joycreator.joybrush.core.render.TileSource
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TWEEN-LIVE piece 4: an exported tween frame is the plain export everywhere except the tiles the engine redrew for an
 * in-between, so preview and export can only differ where the in-between itself differs.
 */
class TweenExportRendererTest {
    private val tile = 256 * 256 * 4
    private fun solid(r: Int, g: Int, b: Int) = ByteArray(tile).also { a ->
        for (i in 0 until tile step 4) { a[i] = r.toByte(); a[i + 1] = g.toByte(); a[i + 2] = b.toByte(); a[i + 3] = 255.toByte() }
    }

    private fun contents(): Pair<JbContents, Triple<String, String, String>> {
        val base = JbDocument(id = "d", name = "D", boards = listOf(Board("page", "Page", BoardKind.CANVAS, RectPx(0, 0, 512, 512))),
            layers = listOf(Layer("paint", "Paint", LayerKind.PAINT, cels = listOf(Cel("shared")))))
        var n = 0
        var doc = RegionDocumentOps.create(base, "Clip", RectPx(0, 0, 256, 256)) { "id-${++n}" }.doc
        val clip = doc.boards.last().id
        doc = RegionDocumentOps.addFrame(doc, clip, NewFrame.BLANK) { "id-${++n}" }.doc
        val first = doc.boards.last().frames.first().id
        doc = RegionDocumentOps.setTween(RegionDocumentOps.setHold(doc, clip, first, 4), clip, first, true)
        val cel = doc.layers.single().regions.single().frameCel.getValue(first)
        val key = Triple("paint", cel, DocOps.key(0, 0))
        return JbContents(doc, mapOf(key to solid(255, 0, 0)), emptyMap()) to key
    }

    private fun sample(doc: JbDocument, tick: Long) =
        TweenFrameSample.atTick(doc.boards.last().frames, tick)

    @Test
    fun aFrameThatIsNotAnInBetweenIsExactlyThePlainExportAndAsksTheEngineNothing() {
        val (c, _) = contents()
        var asked = 0
        val r = TweenExportRenderer({ asked++; emptyMap() })
        val rect = c.doc.boards.last().rect
        val plain = RegionRenderer.render(c.doc, TileSource { l, cel, x, y -> c.tiles[Triple(l, cel, DocOps.key(x, y))] },
            rect, c.doc.boards.last().frames.first().id, null)
        assertContentEquals(plain, r(c, sample(c.doc, 0L), rect, false))
        assertEquals(0, asked)
    }

    @Test
    fun anInBetweenShowsTheRedrawnTilesInPlaceOfTheSavedOnes() {
        val (c, key) = contents()
        val seen = ArrayList<Double>()
        val r = TweenExportRenderer({ s -> seen += s.fraction; mapOf(key to solid(0, 0, 255)) })
        val out = r(c, sample(c.doc, 2L), c.doc.boards.last().rect, false)
        assertEquals(listOf(0.5), seen)
        assertEquals(listOf(0, 0, 255, 255), (0 until 4).map { out[it].toInt() and 0xFF })
    }

    @Test
    fun aTileTheInBetweenLeftEmptyExportsEmpty() {
        val (c, key) = contents()
        val out = TweenExportRenderer({ mapOf(key to null) })(c, sample(c.doc, 1L), c.doc.boards.last().rect, false)
        assertTrue(out.all { it == 0.toByte() })
    }

    /** ANIM-H: a slide the player shows as its plain frame exports as that frame, with the reason said once. */
    @Test
    fun aSlideThatCannotBeDrawnExportsItsFrameAndSaysWhyOnce() {
        val (c, _) = contents()
        val said = ArrayList<String>()
        val r = TweenExportRenderer({ throw DocException("This wash cannot slide") }, { said += it })
        val rect = c.doc.boards.last().rect
        val plain = r(c, sample(c.doc, 0L), rect, false)
        for (tick in 1L..3L) assertContentEquals(plain, r(c, sample(c.doc, tick), rect, false))
        assertEquals(1, said.size); assertTrue("This wash cannot slide" in said.single())
    }

    /** A real failure (the clip changed, the painter gave no answer) still stops the export. */
    @Test
    fun aRealFailureStillStopsTheExport() {
        val (c, _) = contents()
        val r = TweenExportRenderer({ throw JbArchiveException("the tween could not be drawn in time; export it again") })
        kotlin.test.assertFailsWith<JbArchiveException> { r(c, sample(c.doc, 1L), c.doc.boards.last().rect, false) }
    }

    /** ANIM-H: a quick tween (60 fps) is a GIF like any other quick clip: as long as it plays, saying what was left out. */
    @Test
    fun aQuickTweenIsAGifThatLastsAsLongAsItPlays() {
        val (c, key) = contents()
        val quick = c.copy(doc = c.doc.copy(boards = c.doc.boards.map { if (it.kind == BoardKind.ANIMATION) it.copy(fps = 60f,
            frames = listOf(it.frames[0].copy(holdFrames = 59), it.frames[1])) else it }))
        val clip = quick.doc.boards.last()
        val said = ArrayList<String>()
        val gif = AnimExportRunner.encodeOne(AnimFormat.GIF, quick, clip.id, AnimExport.plan(clip, "Clip"), false,
            onWarning = { said += it }, tweenRenderer = TweenExportRenderer({ s -> mapOf(key to solid(0, 0, 4 * s.tickOffset.toInt())) })).single()
        val pictures = GifImport.decode(gif.bytes).frames.map { it.delayMs }
        assertEquals(1000, pictures.sum())
        assertEquals(40, pictures.size) // GifTiming's rule for any 60 fps clip: two drawings of every three
        assertTrue(said.any { "50 drawings a second" in it })
    }
}
