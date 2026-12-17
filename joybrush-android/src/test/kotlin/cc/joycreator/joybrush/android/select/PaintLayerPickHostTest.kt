package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EVD-m (collage re-run 12-17): every brought-in picture is a layer of its own, and a loop round a picture that is not
 * on the layer in the hand said "There is no paint inside that selection on this layer". The loop picks the top layer
 * that has paint there, brings it into the hand, says which, and one tap goes back.
 */
class PaintLayerPickHostTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test fun aLoopRoundPaintOnAnotherLayerPicksThatLayerAndMovesItsPaint() {
        val rig = Rig()
        val paint = rig.canvas.paint
        rig.canvas.paintLayers = listOf("L", "photo")   // the hand's layer first, then the others top down
        paint.rect(10, 10, 10, 10, red, layerId = "photo")
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        assertNotNull("the photo's paint lifts", lift)
        assertTrue("nothing refused", rig.ui.refusals.isEmpty())
        assertEquals("the photo's layer is in the hand", "photo", rig.canvas.activePaintLayer)
        assertEquals(listOf(PaintLayerWords.picked("Layer photo")), rig.ui.notes)
        lift!!.setTransform(Homography.translate(100.0, 0.0))
        assertTrue(lift.commit())
        assertEquals(1, paint.steps)
        assertEquals(0, paint.alphaAt(15, 15, "photo"))
        assertEquals(255, paint.alphaAt(115, 15, "photo"))
        assertEquals("the layer in the hand before is untouched", 0, paint.alphaAt(115, 15))
    }

    @Test fun theNoteGoesBackToTheLayerThatWasInTheHand() {
        val rig = Rig()
        rig.canvas.paintLayers = listOf("L", "photo")
        rig.canvas.paint.rect(10, 10, 10, 10, red, layerId = "photo")
        rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        val (words, back) = rig.ui.lastAction!!
        assertEquals(PaintLayerWords.back("Layer L"), words)
        back()
        assertEquals(listOf("L"), rig.canvas.layersSelected)
    }

    @Test fun theTopLayerWithPaintWinsAndTheHandsOwnPaintComesFirst() {
        val rig = Rig()
        val paint = rig.canvas.paint
        rig.canvas.paintLayers = listOf("L", "top", "under")
        paint.rect(10, 10, 10, 10, blue, layerId = "under")
        paint.rect(12, 12, 4, 4, red, layerId = "top")
        rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        assertEquals("top", rig.canvas.activePaintLayer)

        val own = Rig()
        own.canvas.paintLayers = listOf("L", "top")
        own.canvas.paint.rect(10, 10, 10, 10, blue)
        own.canvas.paint.rect(10, 10, 10, 10, red, layerId = "top")
        own.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        assertEquals("paint on the hand's own layer is what it always lifted", "L", own.canvas.activePaintLayer)
        assertTrue(own.ui.notes.isEmpty())
    }

    @Test fun noPaintOnAnyLayerStillSaysSo() {
        val rig = Rig()
        rig.canvas.paintLayers = listOf("L", "photo")
        val lift = rig.host.liftPixels(SelectionMask.rect(RectPx(0, 0, 40, 40)), keepSource = false)
        assertEquals(null, lift)
        assertEquals(listOf(cc.joycreator.joybrush.core.select.PaintFloat.NO_PAINT), rig.ui.notes)
        assertEquals("L", rig.canvas.activePaintLayer)
    }
}
