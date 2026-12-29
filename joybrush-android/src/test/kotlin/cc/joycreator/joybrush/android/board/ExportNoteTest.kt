package cc.joycreator.joybrush.android.board

import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** An export the app is closed in the middle of: cleaned up and said the next time, and nothing of the person's taken. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExportNoteTest {
    private val note = ExportNote(RuntimeEnvironment.getApplication())
    private val run = ExportNote.RUN
    private val place = Uri.parse("content://files/document/cat.png")
    private val removed = ArrayList<Uri>()
    private fun closed() { ExportNote.RUN = "the next one" }
    private fun left(size: Long?, goes: Boolean = true) = note.leftOver({ size }, { "Cat.png" }, remove = { removed += it; goes })
    @After fun back() { ExportNote.RUN = run }

    @Test fun nothingIsSaidWhileTheAppIsStillOpenOrWhenItFinished() {
        note.begin(place)
        assertEquals(emptyList<String>(), left(0))
        note.end(place); closed()
        assertEquals(emptyList<String>(), left(0)); assertTrue(removed.isEmpty())
    }

    @Test fun anEmptyOrCutOffFileIsRemovedAndSaidOnce() {
        note.begin(place); closed()
        val said = left(0).single()
        assertTrue(said, said.startsWith("\"Cat.png\" wasn't finished") && "cut-off file was removed" in said && "drawing is safe" in said)
        assertEquals(listOf(place), removed)
        assertEquals("said once", emptyList<String>(), left(0))
    }

    @Test fun oneShorterThanItShouldBeIsCutOffAndOneThatIsAllThereStays() {
        note.begin(place); note.writing(place, 900); closed()
        assertTrue("removed" in left(400).single())
        removed.clear(); ExportNote.RUN = run
        note.begin(place); note.writing(place, 900); closed()
        assertEquals("it had arrived", emptyList<String>(), left(900)); assertTrue(removed.isEmpty())
    }

    @Test fun aFileThatWasThereBeforeAndNotYetWrittenOverIsLeftAlone() {
        note.begin(place); closed()
        val said = left(5000).single()
        assertFalse(said, "removed" in said || "delete" in said); assertTrue(removed.isEmpty())
    }

    @Test fun oneThatWillNotGoOrCannotBeSeenIsLeftToThePerson() {
        note.begin(place); note.writing(place, 900); closed()
        assertTrue("delete it" in left(10, goes = false).single())
        ExportNote.RUN = run; note.begin(place); closed()
        assertTrue("delete it" in left(null).single())
    }

    @Test fun aHalfMadeFolderGoesAndTheFolderItIsInStays() {
        val tree = Uri.parse("content://files/tree/Pictures"); val made = Uri.parse("content://files/tree/Pictures/document/Walk%20export")
        note.begin(tree); note.folder(tree, made); closed()
        assertTrue("half-made folder was removed" in left(null).single())
        assertEquals(listOf(made), removed)
    }

    @Test fun oneOnItsWayToTheJoyCreatorFolderIsClearedFromTheCache() {
        val app = RuntimeEnvironment.getApplication()
        val staged = FolderExport.stage(app.cacheDir, "Cat.png").apply { writeText("half") }
        // Android's Uri.fromFile takes "C:\..." for a host name, so on a Windows PC the same place is written Java's way
        note.begin(if (File.separatorChar == '\\') Uri.parse(staged.toURI().toString()) else Uri.fromFile(staged)); closed()
        assertTrue(note.leftOver().single().startsWith("\"Cat.png\" wasn't finished"))
        assertFalse(staged.exists())
    }
}
