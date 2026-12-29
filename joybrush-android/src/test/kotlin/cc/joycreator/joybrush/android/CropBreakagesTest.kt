package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What a cropped page must not do. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class CropBreakagesTest {

    @Test fun deletingThePageBoardHandsThePageToTheNextOne() {
        val canvas = JbCanvasView(RuntimeEnvironment.getApplication())
        var n = 0
        val doc = DocOps.newDocument("d", "Page", 100, 100) { "id${++n}" }
        val second = doc.boards[0].copy(id = "second", rect = RectPx(10, 20, 50, 60))
        JbCanvasView::class.java.getDeclaredMethod("boardsChanged", JbDocument::class.java)
            .also { it.isAccessible = true }.invoke(canvas, doc.copy(boards = listOf(second)))
        assertEquals("second", canvas.pageBoardId)
        assertEquals(RectPx(10, 20, 50, 60), canvas.pageRect)
    }
}
