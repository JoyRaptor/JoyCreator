package cc.joycreator.joybrush.android.select

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SelectPlacementTest {
    private val strip = RectF(0f, 1000f, 120f, 1800f)       // the tool strip, left edge
    private val button = RectF(900f, 2050f, 1060f, 2210f)   // the round button, bottom right

    /** The row wanted at x=40 slides right of the strip (the Select bench's tap on a line near the left edge). */
    @Test fun aRowOverTheStripSlidesRightOfIt() {
        assertEquals(126f, SelectPlacement.freeX(1400f, 1520f, 40f, 600f, 1080f, 6f, listOf(strip))!!, 0.01f)
    }

    @Test fun aBandWithoutTheStripKeepsTheWantedPlace() {
        assertEquals(40f, SelectPlacement.freeX(600f, 720f, 40f, 600f, 1080f, 6f, listOf(strip))!!, 0.01f)
    }

    /** The bar centred at the bottom slides left of the round button. */
    @Test fun theBarSlidesLeftOfTheRoundButton() {
        assertEquals(894f - 700f, SelectPlacement.freeX(2060f, 2170f, 300f, 700f, 1080f, 6f, listOf(button))!!, 0.01f)
    }

    /** Note 9, 12-25 (dp): strip on the left from 249 down, layer column on the right to 286; a row 393 wide. */
    @Test fun theRowNeverGoesUnderTheLayerColumn() {
        val blocks = listOf(RectF(0f, 249f, 44f, 673f), RectF(351f, 54f, 411f, 286f), RectF(267f, 746f, 339f, 818f))
        fun spot(above: Float, below: Float, full: Float = 393f, short: Float = 306f) =
            SelectPlacement.rowSpot(listOf(above, below), 44f, full, short, 205f, 411f, 6f, blocks, 54f, 780f)!!.also {
                val w = if (it.short) short else full
                org.junit.Assert.assertFalse("covers a control", SelectPlacement.hits(RectF(it.x, it.y, it.x + w, it.y + 44f), blocks))
            }
        assertEquals("the short row under the box", SelectPlacement.Spot(52f, 438f, true), spot(217f, 438f))
        assertEquals("wide enough for all of it: nothing folds", false, spot(217f, 438f, full = 350f).short)
        assertEquals("nowhere by the box: the nearest free band", 199f, spot(230f, 240f).y, 0.01f)
    }

    @Test fun noGapWideEnoughGivesNull() {
        assertNull(SelectPlacement.freeX(2060f, 2170f, 100f, 1000f, 1080f, 6f, listOf(button)))
    }
}
