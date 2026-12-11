package cc.joycreator.joybrush.androidkit.gl

import kotlin.test.*

/**
 * SEL-d "Dim the rest" (G7): the sums that decide which screen points stay bright. The fading itself is GL (jb_dim.frag)
 * and is proven on the phone; here: the screen's document box, and "is this document point inside the selection, even
 * while it is being dragged".
 */
class DimMathTest {
    private fun near(a: Float, b: Float, what: String) = assertTrue(kotlin.math.abs(a - b) < 1e-4f, "$what: $a vs $b")

    @Test fun invertingUndoesAMatrix() {
        // scale 2, turn 90 degrees, move (30, -7): column-major
        val m = floatArrayOf(0f, 2f, 0f, -2f, 0f, 0f, 30f, -7f, 1f)
        val inv = DimMath.invert3(m)
        assertNotNull(inv)
        val (x, y) = DimMath.apply(m, 5f, 9f)
        val (bx, by) = DimMath.apply(inv, x, y)
        near(bx, 5f, "x back"); near(by, 9f, "y back")
        assertNull(DimMath.invert3(FloatArray(9)), "a flat matrix has no inverse")
    }

    @Test fun theScreensDocumentBoxComesFromClipSpace() {
        // a 1000 x 500 document view: doc -> clip = x / 500 - 1, 1 - y / 250
        val docToClip = floatArrayOf(1f / 500f, 0f, 0f, 0f, -1f / 250f, 0f, -1f, 1f, 1f)
        val box = DimMath.visibleDoc(DimMath.invert3(docToClip)!!)
        near(box[0].toFloat(), 0f, "left"); near(box[1].toFloat(), 0f, "top")
        near(box[2].toFloat(), 1000f, "right"); near(box[3].toFloat(), 500f, "bottom")
    }

    @Test fun aPointInsideTheSelectionLandsInsideItsTexture() {
        val m = DimMath.docToKeep(100, 200, 50, 40, drag = null)
        val (u0, v0) = DimMath.apply(m, 100f, 200f)
        near(u0, 0f, "left edge"); near(v0, 0f, "top edge")
        val (u1, v1) = DimMath.apply(m, 150f, 240f)
        near(u1, 1f, "right edge"); near(v1, 1f, "bottom edge")
        val (uo, _) = DimMath.apply(m, 300f, 220f)
        assertTrue(uo > 1f, "a point right of the selection is outside it")
    }

    @Test fun whileDraggedTheBrightRegionMovesWithThePaint() {
        // the paint is dragged 100 px right: its region is bright where it is NOW, not where it was
        val drag = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 100f, 0f, 1f)
        val m = DimMath.docToKeep(100, 200, 50, 40, drag)
        val (u, v) = DimMath.apply(m, 225f, 220f)   // the middle of the moved region
        near(u, 0.5f, "middle across"); near(v, 0.5f, "middle down")
        val (uOld, _) = DimMath.apply(m, 125f, 220f) // where it was: now dimmed
        assertTrue(uOld < 0f, "the old place is outside")
    }
}
