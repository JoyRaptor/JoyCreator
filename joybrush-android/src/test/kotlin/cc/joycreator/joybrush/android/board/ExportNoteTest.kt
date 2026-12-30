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
        note.begin(at(staged)); closed()
        assertTrue(note.leftOver().single().startsWith("\"Cat.png\" wasn't finished"))
        assertFalse(staged.exists())
    }

    // Android's Uri.fromFile takes "C:\..." for a host name, so on a Windows PC the same place is written Java's way
    private fun at(file: File) = if (File.separatorChar == '\\') Uri.parse(file.toURI().toString()) else Uri.fromFile(file)

    private val picture = ByteArray(1000) { it.toByte() }

    /** As JoyBrush writes a picture to [file]: what is there is kept safe first ([ExportNote.before]). */
    private fun write(file: File, uri: Uri = at(file)) = ExportWrite.write(picture, { file.outputStream() },
        { if (file.isFile) file.length() else throw java.io.FileNotFoundException("no such file") }, { file.delete() }, note.before(uri))

    /** Back to Avatar, Send to Studio, Share a picture and an export into the Joy Creator folder all write a file that is not there yet (12-30). */
    @Test fun aPictureIsWrittenWhereNoFileIsYet() {
        val file = FolderExport.stage(RuntimeEnvironment.getApplication().cacheDir, "part.png")
        assertFalse(file.exists())
        write(file)
        assertTrue(picture.contentEquals(file.readBytes()))
    }

    @Test fun whatIsThereAndCannotBeReadIsNotWrittenOver() {
        val folder = File(RuntimeEnvironment.getApplication().cacheDir, "not a file").apply { mkdirs() }
        val untouched = File(RuntimeEnvironment.getApplication().cacheDir, "untouched.png").apply { writeText("old") }
        for (uri in listOf(at(folder), place)) {   // a place that is there, and one of another app's that will not say
            val said = try { write(untouched, uri); "written" } catch (e: cc.joycreator.joybrush.androidkit.io.JbArchiveException) { e.message!! }
            assertTrue("$uri: $said", "has not been touched" in said)
            assertEquals("old", untouched.readText())
        }
    }
}
