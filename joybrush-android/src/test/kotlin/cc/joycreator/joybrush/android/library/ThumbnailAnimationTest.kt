package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L4a / JBX-15: an animation drawing's Library picture is its clip at the frame the person left it on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ThumbnailAnimationTest {
    private fun red() = ByteArray(TILE_SIZE * TILE_SIZE * 4).also {
        for (i in 0 until TILE_SIZE * TILE_SIZE) { it[i * 4] = -1; it[i * 4 + 3] = -1 }
    }

    /** A clip of two frames on a page: frame 1 has a red tile, frame 2 is blank; the clip is the board in view. */
    private fun clip(onFrame: Int): JbContents {
        val base = JbDocument(id = "d", name = "D", boards = listOf(Board("page", "Page", BoardKind.CANVAS, RectPx(0, 0, 1024, 1024))),
            layers = listOf(Layer("paint", "Paint", LayerKind.PAINT, cels = listOf(Cel("shared")))))
        var n = 0
        var doc = RegionDocumentOps.create(base, "Clip", RectPx(0, 0, 512, 512)) { "id-${++n}" }.doc
        val clip = doc.boards.last().id
        doc = RegionDocumentOps.addFrame(doc, clip, NewFrame.BLANK) { "id-${++n}" }.doc
        val frames = doc.boards.last().frames
        val cel = doc.layers.single().regions.single().frameCel.getValue(frames[0].id)
        doc = doc.copy(activeBoardId = clip, boards = doc.boards.map { if (it.id == clip) it.copy(currentFrameId = frames[onFrame].id) else it })
        return JbContents(doc, mapOf(Triple("paint", cel, DocOps.key(0, 0)) to red()), emptyMap())
    }

    @Test fun theClipShowsTheFrameItWasLeftOn() {
        val thumb = DrawingLibrary.thumbnailOf(clip(onFrame = 0))
        assertNotNull(thumb)
        assertEquals("the clip's own size", 512, thumb!!.width)
        assertEquals(0xFFFF0000.toInt(), thumb.getPixel(100, 100))
    }

    @Test fun anotherFrameShowsThatFrame() {
        val thumb = DrawingLibrary.thumbnailOf(clip(onFrame = 1))
        assertNotNull(thumb)
        assertEquals("frame 2 is blank: paper", 0xFFFFFFFF.toInt(), thumb!!.getPixel(100, 100))
    }
}
