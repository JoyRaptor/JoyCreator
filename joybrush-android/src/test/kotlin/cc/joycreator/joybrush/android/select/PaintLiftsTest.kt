package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.androidkit.select.PaintLifts
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.PaintFloat
import cc.joycreator.joybrush.core.select.SelectionMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DAY-8: the paint of several layers in one hand. Each layer keeps its own; whatever is done is one Undo. */
class PaintLiftsTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val gl = FakePaintGl()
    private val said = ArrayList<String>()
    private val loop = SelectionMask.rect(RectPx(0, 0, 40, 40))
    private val right = Homography.translate(100.0, 0.0)

    private fun lift(vararg layers: String, keepSource: Boolean = false) = PaintLifts.lift(gl, layers.toList(), "L", loop, keepSource) { said += it }

    private fun paint() { gl.rect(10, 10, 10, 10, red); gl.rect(15, 15, 10, 10, blue, layerId = "photo") }

    @Test fun allMoveTogetherInOneStepAndEachStaysOnItsLayer() {
        paint()
        val all = lift("L", "empty", "photo")
        assertTrue("a layer with nothing there is no reason to stop: $said", said.isEmpty())
        assertEquals("both are in the hand, the upper one last", listOf("photo"), gl.liftedLayers)
        assertTrue(gl.lifted)
        assertEquals("picking up is no step", 0, gl.steps)
        all.setTransform(right)
        assertEquals(100.0, gl.transform!![2], 0.0)
        assertTrue(all.commit())
        assertEquals("one Undo", 1, gl.steps)
        assertEquals(0, gl.alphaAt(12, 12)); assertEquals(255, gl.alphaAt(112, 12))
        assertEquals(0, gl.alphaAt(22, 22, "photo")); assertEquals(255, gl.alphaAt(122, 22, "photo"))
        assertEquals("not on each other's layer", 0, gl.alphaAt(122, 22))
        all.setTransform(right); assertTrue(all.commit())
        assertEquals("and again", 2, gl.steps)
        assertEquals(255, gl.alphaAt(212, 12)); assertEquals(255, gl.alphaAt(222, 22, "photo"))
        assertTrue("shown again after a step", gl.lifted && gl.liftedLayers == listOf("photo"))
        all.release()
        assertFalse(gl.lifted)
        assertTrue(said.toString(), said.isEmpty())
    }

    @Test fun aCopyStaysOnEachLayerAndDeleteTakesAll() {
        paint()
        val copy = lift("L", "photo", keepSource = true)
        copy.setTransform(right); copy.commit()
        assertEquals(1, gl.steps)
        for (x in listOf(16, 116)) { assertEquals(255, gl.alphaAt(x, 16)); assertEquals(255, gl.alphaAt(x, 16, "photo")) }
        assertTrue(copy.clear())
        assertEquals("deleted in one step", 2, gl.steps)
        assertEquals(0, gl.alphaAt(116, 16)); assertEquals(0, gl.alphaAt(116, 16, "photo"))
        assertEquals("what was copied stays", 255, gl.alphaAt(16, 16))
        assertFalse(copy.commit())
    }

    @Test fun copyIsOnePictureWithTheUpperLayerOnTop() {
        paint()
        var clip: PaintClip? = null
        lift("L", "photo").copy { clip = it }
        val t = clip!!.tiles.values.single()
        fun px(x: Int, y: Int) = ((y * 256 + x) * 4).let { listOf(t[it].toInt() and 255, t[it + 2].toInt() and 255) }
        assertEquals(listOf(255, 0), px(12, 12))
        assertEquals("both there: the upper one", listOf(0, 255), px(17, 17))
        assertEquals(listOf(0, 255), px(22, 22))
        assertEquals(0, gl.steps)
    }

    @Test fun whenTheDrawingChangedNothingMovesAndItIsSaidOnce() {
        paint()
        val all = lift("L", "photo")
        gl.somethingElseChanged()
        all.setTransform(right); all.commit()
        assertEquals(0, gl.steps)
        assertEquals("$said", 1, said.size)
        assertFalse("let go", gl.lifted)
        assertEquals(255, gl.alphaAt(12, 12))
    }

    @Test fun nothingAnywhereIsSaidOnce() {
        lift("L", "photo")
        assertEquals(listOf(PaintFloat.NO_PAINT), said)
    }

    @Test fun fillAndALookAreOneLayersBusiness() {
        paint()
        val all = lift("L", "photo")
        assertFalse(all.fill(red))
        assertNull(all.replaceWith(PaintClip(emptyMap(), loop)))
        assertEquals(0, gl.steps)
    }
}
