package cc.joycreator.joybrush.android.library

import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** JB-newerfile: the drawing in the person's folder was saved by a newer app. This app's own copy never goes over it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NewerInFolderTest {
    @get:Rule val temp = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val file = "drawing-1792100806803-1.joybrush"
    private lateinit var dir: File
    private lateinit var folder: File
    private lateinit var jf: JoyFolder
    private val inFolder get() = File(folder, "Dino.joybrush")

    private fun drawing(paint: String, version: Int): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("document.json"))
            zip.write("""{"format":"joybrush.document","version":$version,"id":"jb-dino","name":"Joy Brush"}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("paint"))
            zip.write(paint.toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun paintIn(f: File) = ZipFile(f).use { z -> String(z.getInputStream(z.getEntry("paint")).readBytes()) }
    private fun put(f: File, bytes: ByteArray, at: Long) { f.writeBytes(bytes); f.setLastModified(at) }
    private fun save() = DrawingLibrary.mirrorFile(app, jf, dir, file, "jb-dino")
    private fun others() = folder.listFiles()!!.filter { it.name.endsWith(".joybrush") && it.name != "Dino.joybrush" }

    @Before fun aFolder() {
        dir = temp.newFolder("joybrush")
        folder = temp.newFolder("Joy Creator")
        File(dir, "library.json").writeText(JSONObject().put("drawings", JSONObject()
            .put(file, JSONObject().put("name", "Dino").put("docId", "jb-dino").put("folderPath", "Dino.joybrush"))).toString())
        jf = JoyFolder.open(FileJoyFs(folder))
    }

    /** This phone has no note of what it saw in the folder, and its own copy has the later date: it used to go straight over the other. */
    @Test fun aNewerOneNeverSeenHereIsKept() {
        put(inFolder, drawing("the newer app's", 999), 1_792_000_000_000L)
        put(File(dir, file), drawing("the older app's", 18), 1_792_000_060_000L)
        save()
        assertEquals("the older app's", paintIn(inFolder))
        assertEquals("the newer app's", paintIn(others().single()))
    }

    /** This phone put it there itself, with the newer app it had then; now an older one saves. */
    @Test fun aNewerOneThisPhoneWroteItselfIsKept() {
        put(File(dir, file), drawing("the newer app's", 999), 1_792_000_000_000L)
        assertEquals("Dino.joybrush", save())
        put(File(dir, file), drawing("the older app's", 18), 1_792_000_060_000L)
        save()
        assertEquals("the older app's", paintIn(inFolder))
        assertEquals("the newer app's", paintIn(others().single()))
    }

    /** What lies in the app and came from a newer one goes to the folder as it is. */
    @Test fun aNewerOneInTheAppIsCopiedAsItLies() {
        val was = drawing("the newer app's", 999)
        put(File(dir, file), was, 1_792_000_000_000L)
        save()
        assertArrayEquals(was, inFolder.readBytes())
        assertArrayEquals(was, File(dir, file).readBytes())
        assertTrue(others().isEmpty())
    }

    /** Two saves of this app's own time still make no copies. */
    @Test fun savingAgainMakesNoCopies() {
        put(File(dir, file), drawing("one", 18), 1_792_000_000_000L)
        save()
        put(File(dir, file), drawing("two", 18), 1_792_000_060_000L)
        save()
        assertEquals("two", paintIn(inFolder))
        assertTrue(others().isEmpty())
    }
}
