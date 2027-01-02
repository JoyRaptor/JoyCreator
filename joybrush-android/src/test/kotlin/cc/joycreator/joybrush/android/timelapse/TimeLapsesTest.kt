package cc.joycreator.joybrush.android.timelapse

import android.content.Context
import cc.joycreator.joybrush.android.library.DrawingLibrary
import cc.joycreator.joybrush.android.library.FolderAdoption
import cc.joycreator.joybrush.androidkit.JbCanvasView
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** JB-TIMELAPSE: a time-lapse goes with its drawing: into the Trash, back out of it, and away for good. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TimeLapsesTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private fun painted(id: String?, file: String): File = TimeLapses.of(app, id, file).also {
        assertTrue(TimeLapseStore(TimeLapses.board(it, "b/1"), free = { Long.MAX_VALUE }).add(byteArrayOf(1), 0, 0, 1, 1, null))
    }

    @Test fun clearedForGoodItGoesAndAnotherStays() {
        val cat = painted("cat", "drawing-1.joybrush"); val dog = painted("dog", "drawing-2.joybrush")
        TimeLapses.trashed(app, "cat", "drawing-1.joybrush", "Cat.joybrush", 1)
        TimeLapses.trashed(app, "dog", "drawing-2.joybrush", "Dog.joybrush", 1)
        assertTrue("in the Trash it waits", cat.isDirectory)
        TimeLapses.cleared(app, listOf("Cat.joybrush"))
        assertFalse(cat.exists()); assertTrue(dog.isDirectory)
    }

    @Test fun putBackUnderAnotherFileItIsFoundAndNoLongerTidiedAway() {
        painted("cat", "drawing-1.joybrush")
        TimeLapses.trashed(app, "cat", "drawing-1.joybrush", "Cat.joybrush", 1)
        val back = TimeLapses.of(app, "cat", "drawing-9.joybrush")
        TimeLapses.opened(back)
        TimeLapses.tidy(app, Long.MAX_VALUE)
        assertTrue(TimeLapseStore(TimeLapses.board(back, "b/1")).shown().size == 1)
    }

    @Test fun afterThirtyDaysInTheTrashItGoes() {
        val cat = painted("cat", "drawing-1.joybrush"); val day = 24L * 60 * 60 * 1000
        TimeLapses.trashed(app, "cat", "drawing-1.joybrush", "Cat.joybrush", 0)
        TimeLapses.tidy(app, 29 * day); assertTrue(cat.exists())
        TimeLapses.tidy(app, 31 * day); assertFalse(cat.exists())
    }

    @Test fun oldDrawingsThatShareOneIdShareNoTimeLapse() {
        val id = JbCanvasView.LEGACY_SHARED_DOC_ID
        assertFalse(FolderAdoption.identifies(id))
        assertNotEquals(TimeLapses.of(app, id, "a.joybrush"), TimeLapses.of(app, id, "b.joybrush"))
    }

    /** One that goes by its file's name too: a rename changes the list and the folder's copy, never the working file. */
    @Test fun aNewNameKeepsTheTimeLapseAlsoWhenTheFolderCannotFollow() {
        val dir = DrawingLibrary.dir(app)!!
        val old = JbCanvasView.LEGACY_SHARED_DOC_ID
        File(dir, "old.joybrush").writeBytes(byteArrayOf(1))
        File(dir, "library.json").writeText("""{"drawings":{"old.joybrush":{"name":"Cat","docId":"$old","folderPath":"Cat.joybrush"}}}""")
        val home = painted(old, "old.joybrush")
        assertTrue(home.name.startsWith("file-"))
        assertTrue(DrawingLibrary.rename(dir, "old.joybrush", "Dog") { throw java.io.IOException("the folder is away") })
        assertTrue(File(dir, "library.json").readText().contains("Dog"))
        assertTrue("the working file keeps its name", File(dir, "old.joybrush").isFile)
        assertTrue(TimeLapseStore(TimeLapses.board(TimeLapses.of(app, old, "old.joybrush"), "b/1")).shown().size == 1)
    }
}
