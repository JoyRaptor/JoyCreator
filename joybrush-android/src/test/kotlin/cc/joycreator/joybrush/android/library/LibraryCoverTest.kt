package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.doc.RectPx
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** FILE-a (brief §0 3b): "Use this view as the Library picture" keeps that view as the drawing's cover until taken off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LibraryCoverTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun clean() { DrawingLibrary.dir(app)!!.listFiles()?.forEach { it.deleteRecursively() } }

    @Test fun aChosenCoverWinsOverTheLastViewUntilTakenOff() {
        val file = DrawingLibrary.create(app)!!
        assertFalse(DrawingLibrary.hasCover(app, file))
        val cover = RectPx(100, 200, 640, 480)
        assertTrue(DrawingLibrary.setCover(app, file, cover))
        assertTrue(DrawingLibrary.hasCover(app, file))
        val entry = entryOf(file)
        assertEquals("the cover, whatever this save looked at", cover, DrawingLibrary.pictureView(entry, RectPx(0, 0, 50, 50)))
        assertEquals(cover, DrawingLibrary.pictureView(entry, null))

        assertTrue(DrawingLibrary.setCover(app, file, null))
        assertFalse(DrawingLibrary.hasCover(app, file))
        assertEquals("taken off: the picture follows the view again", RectPx(0, 0, 50, 50),
            DrawingLibrary.pictureView(entryOf(file), RectPx(0, 0, 50, 50)))
    }

    @Test fun withoutACoverItIsTheViewThenTheLastKeptView() {
        val kept = JSONObject().put("view", DrawingLibrary.viewJson(RectPx(10, 10, 300, 300)))
        assertEquals(RectPx(0, 0, 64, 64), DrawingLibrary.pictureView(kept, RectPx(0, 0, 64, 64)))
        assertEquals(RectPx(10, 10, 300, 300), DrawingLibrary.pictureView(kept, null))
        assertNull(DrawingLibrary.pictureView(null, null))
    }

    @Test fun aDrawingNotOnTheListOrAnEmptyViewKeepsNoCover() {
        assertFalse(DrawingLibrary.setCover(app, "drawing-0.joybrush", RectPx(0, 0, 10, 10)))
        val file = DrawingLibrary.create(app)!!
        DrawingLibrary.setCover(app, file, RectPx(0, 0, 0, 10))
        assertFalse(DrawingLibrary.hasCover(app, file))
    }

    /** The wiring: the save's picture asks [DrawingLibrary.pictureView], and JoyBrush's File menu offers the cover. */
    @Test fun theSaveAndTheMenuUseIt() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "joybrush-android/src/main").isDirectory }
        val lib = File(root, "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/library/DrawingLibrary.kt").readText()
        val room = File(root, "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText()
        assertTrue("onSaved frames the picture with pictureView", lib.contains("shown = pictureView(e, view)"))
        assertTrue("the File menu sets the cover", room.contains(".setCover(this, file, view)"))
    }

    private fun entryOf(file: String): JSONObject {
        val dir = DrawingLibrary.dir(app)!!
        return JSONObject(File(dir, "library.json").readText()).getJSONObject("drawings").getJSONObject(file)
    }
}
