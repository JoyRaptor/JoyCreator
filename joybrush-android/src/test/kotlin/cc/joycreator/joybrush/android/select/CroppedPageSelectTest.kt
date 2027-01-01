package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.PaintHit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** JB-croppaste, JB-cropbackdrop: a page cropped at its left and top edges does not begin at 0,0, and Select knows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CroppedPageSelectTest {
    private val page = RectPx(300, 200, 1000, 800)

    @Test fun aLineIsOnThePageWhereThePageIs() {
        assertTrue("near its right edge", PastePlace.onPage(1250f, 500f, page))
        assertTrue("near its bottom edge", PastePlace.onPage(700f, 950f, page))
        assertFalse("in what was cut off at the left", PastePlace.onPage(100f, 500f, page))
        assertFalse("in what was cut off at the top", PastePlace.onPage(700f, 100f, page))
    }

    @Test fun aPictureMostlyCutOffIsNotThePagesOwn() {
        val canvas = JbCanvasView(RuntimeEnvironment.getApplication())
        var n = 0
        val doc = DocOps.newDocument("d", "Page", 1300, 1000) { "id${++n}" }
        JbCanvasView::class.java.getDeclaredMethod("boardsChanged", JbDocument::class.java).also { it.isAccessible = true }
            .invoke(canvas, doc.copy(boards = listOf(doc.boards[0].copy(rect = page))))
        assertEquals(page, canvas.pageRect)
        val host = CanvasSelectionHost(JbHostCanvas(canvas), FakeUi())
        assertTrue("a photo under all of it", host.isBackdrop(PaintHit("photo", RectPx(0, 0, 1300, 1000))))
        assertTrue("one that fills just the page", host.isBackdrop(PaintHit("photo", page)))
        assertFalse("one as big as the page, half of it cut off", host.isBackdrop(PaintHit("other", RectPx(-200, 0, 1000, 800))))
    }
}
