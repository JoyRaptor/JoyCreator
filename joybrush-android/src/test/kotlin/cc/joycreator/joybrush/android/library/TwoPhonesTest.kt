package cc.joycreator.joybrush.android.library

import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Versions
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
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

/**
 * BAK-2 (12-23): one drawing, one synced folder, two phones. This phone's list and working copy are real; the other phone is
 * whatever writes the file in the folder. Before this the folder's copy was written over without a look.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TwoPhonesTest {
    @get:Rule val temp = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val file = "drawing-1792100806803-1.joybrush"
    private lateinit var dir: File
    private lateinit var folder: File
    private lateinit var jf: JoyFolder

    private fun drawing(paint: String, id: String = "jb-dino", version: Int = 1): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("document.json"))
            zip.write("""{"version": $version,"id":"$id","name":"Joy Brush"}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("paint"))
            zip.write(paint.toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    private fun paintIn(f: File) = ZipFile(f).use { z -> String(z.getInputStream(z.getEntry("paint")).readBytes()) }
    private fun idIn(f: File) = ZipFile(f).use { z -> JSONObject(String(z.getInputStream(z.getEntry("document.json")).readBytes())).getString("id") }

    private var clock = 1_792_000_000_000L
    private fun put(f: File, bytes: ByteArray) { f.writeBytes(bytes); clock += 60_000; f.setLastModified(clock) }

    @Before fun aDrawingBothPhonesHave() {
        dir = temp.newFolder("joybrush")
        folder = temp.newFolder("Joy Creator")
        put(File(dir, file), drawing("start"))
        File(dir, "library.json").writeText(JSONObject().put("drawings", JSONObject()
            .put(file, JSONObject().put("name", "Dino").put("docId", "jb-dino"))).toString())
        jf = JoyFolder.open(FileJoyFs(folder))
        assertEquals("Dino.joybrush", save())
    }

    private fun save() = DrawingLibrary.mirrorFile(app, jf, dir, file, "jb-dino")
    private fun look() { jf.index.scan(jf.fs); DrawingLibrary.takeNews(app, jf, dir) }
    private fun others() = folder.listFiles()!!.filter { it.name.endsWith(".joybrush") && it.name != "Dino.joybrush" }
    private val inFolder get() = File(folder, "Dino.joybrush")

    /** The next look at the folder is met by [meanwhile] as it begins to keep this phone's copy, which takes a big drawing seconds. */
    private fun whileItKeepsOurs(meanwhile: () -> Unit) {
        var todo: (() -> Unit)? = meanwhile
        jf = JoyFolder.open(object : FileJoyFs(folder) {
            override fun create(rel: String): java.io.OutputStream {
                if (rel.startsWith(Versions.DIR)) todo?.also { todo = null }?.invoke()
                return super.create(rel)
            }
        })
    }

    /** Whether any file in the person's folder, the hidden ones too, still holds [paint]. */
    private fun keptSomewhere(paint: String) = folder.walk().any { f -> f.isFile && try { paintIn(f) == paint } catch (_: Exception) { false } }

    /**
     * The other phone's version comes in by File.renameTo onto the drawing. Android and Linux replace the file; Windows
     * refuses, so on a Windows PC the test stops here and is counted as skipped.
     */
    private fun aRenameHereReplaces() = assumeFalse("Windows does not rename onto a file that is there", File.separatorChar == '\\')

    @Test fun bothPainted_bothAreKept() {
        put(inFolder, drawing("the other phone's evening"))
        put(File(dir, file), drawing("this phone's evening"))
        save()
        assertEquals("this phone's evening", paintIn(inFolder))
        val beside = others().single()
        assertEquals("the other phone's evening", paintIn(beside))
        assertNotEquals("jb-dino", idIn(beside))
        assertTrue(beside.name, beside.name.startsWith("Dino (other device "))
    }

    @Test fun onlyTheOtherPainted_itsVersionComesInAndOursIsAnEarlierOne() {
        aRenameHereReplaces()
        put(inFolder, drawing("the other phone's evening"))
        look()
        assertEquals("the other phone's evening", paintIn(File(dir, file)))
        assertEquals(1, Versions.list(jf.fs, "Dino.joybrush").size)
        assertTrue(others().isEmpty())
        put(File(dir, file), drawing("then this phone"))
        save()
        assertEquals("then this phone", paintIn(inFolder))
        assertTrue("taking turns makes no copies", others().isEmpty())
    }

    @Test fun aDrawingOnTheScreenIsNotReplacedUnderThePen() {
        DrawingLibrary.held(this, file)
        put(inFolder, drawing("the other phone's evening"))
        look()
        assertEquals("start", paintIn(File(dir, file)))
        put(File(dir, file), drawing("still painting"))
        save()
        assertEquals("the other phone's evening", paintIn(others().single()))
        DrawingLibrary.held(this, null)
    }

    @Test fun openedWhileOursIsBeingKept_bothAreKept() {
        aRenameHereReplaces()
        val screen = Any()
        put(inFolder, drawing("the other phone's evening"))
        whileItKeepsOurs { DrawingLibrary.held(screen, file) }   // it opens, and reads "start"
        look()
        val under = paintIn(File(dir, file))
        put(File(dir, file), drawing("start, and a line"))
        save()
        DrawingLibrary.held(screen, null)
        assertTrue("the other phone's work is still somewhere", keptSomewhere("the other phone's evening"))
        assertEquals("the file is not changed under the open drawing", "start", under)
        assertEquals("start, and a line", paintIn(inFolder))
    }

    @Test fun openedWhileOursIsBeingKept_notReplacedByANewerAppsEither() {
        aRenameHereReplaces()
        val screen = Any()
        put(inFolder, drawing("the other phone's evening", version = 999))
        whileItKeepsOurs { DrawingLibrary.held(screen, file) }
        look()
        DrawingLibrary.held(screen, null)
        assertEquals("start", paintIn(File(dir, file)))
    }

    @Test fun steppedBackForAnOpenDrawing_onlyThatLooksCopyGoes_andItComesInAtTheNextLook() {
        aRenameHereReplaces()
        for (n in 1..Versions.KEEP) Versions.add(jf, "Dino.joybrush", 1_791_000_000_000L + n * 60_000L, drawing("older $n").inputStream())
        val older = Versions.list(jf.fs, "Dino.joybrush").map { it.rel }
        val screen = Any()
        put(inFolder, drawing("the other phone's evening"))
        whileItKeepsOurs { DrawingLibrary.held(screen, file) }
        look()
        look()
        assertEquals("start", paintIn(File(dir, file)))
        assertEquals("the older ones are all there, and no more", older, Versions.list(jf.fs, "Dino.joybrush").map { it.rel })
        DrawingLibrary.held(screen, null)
        look()
        assertEquals("the other phone's evening", paintIn(File(dir, file)))
        assertEquals("start", paintIn(File(folder, Versions.list(jf.fs, "Dino.joybrush").first().rel)))
        assertTrue(others().isEmpty())
    }

    @Test fun openOnTwoScreens_itIsOpenUntilTheLastOneCloses() {
        val one = Any()
        val two = Any()
        DrawingLibrary.held(one, file)
        DrawingLibrary.held(two, file)
        put(inFolder, drawing("the other phone's evening"))
        DrawingLibrary.held(one, null)
        look()
        DrawingLibrary.held(two, null)
        assertEquals("start", paintIn(File(dir, file)))
    }

    @Test fun anOldCopyThatComesBackLateIsNotTheNews() {
        val was = inFolder.readBytes()
        put(File(dir, file), drawing("today"))
        save()
        put(inFolder, was)
        look()
        assertEquals("today", paintIn(File(dir, file)))
        assertEquals("today", paintIn(inFolder))
        assertTrue(others().isEmpty())
    }

    @Test fun theSameThingWrittenAgainChangesNothing() {
        put(inFolder, inFolder.readBytes())
        look()
        assertTrue(others().isEmpty())
        assertTrue(Versions.list(jf.fs, "Dino.joybrush").isEmpty())
    }

    @Test fun aListFromBeforeTheNotes() {
        val index = File(dir, "library.json")
        val root = JSONObject(index.readText())
        root.getJSONObject("drawings").getJSONObject(file).remove("folderSaw")
        index.writeText(root.toString())
        look()
        assertTrue("noted, nothing copied", JSONObject(index.readText()).getJSONObject("drawings").getJSONObject(file).has("folderSaw"))
        assertTrue(others().isEmpty())
        aRenameHereReplaces()
        put(inFolder, drawing("the other phone's evening"))
        look()
        assertEquals("the other phone's evening", paintIn(File(dir, file)))
    }

    /** Never to land: how long a drawing can be opened between the question and the swap. Says it by failing. */
    @Test fun theGapTimed() {
        aRenameHereReplaces()
        val said = StringBuilder()
        for (mb in intArrayOf(5, 50, 200)) {
            val part = ByteArray(1 shl 20).also { java.util.Random(mb.toLong()).nextBytes(it) }
            val big = File(dir, file)
            ZipOutputStream(big.outputStream().buffered()).use { zip ->
                zip.setLevel(0)
                zip.putNextEntry(ZipEntry("document.json")); zip.write("""{"version": 1,"id":"jb-dino","name":"Joy Brush"}""".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("paint")); repeat(mb) { zip.write(part) }; zip.closeEntry()
            }
            clock += 60_000; big.setLastModified(clock)
            save()
            put(inFolder, drawing("the other phone's $mb"))
            var from = 0L
            whileItKeepsOurs { from = System.nanoTime() }
            look()
            said.append("$mb MB ${(System.nanoTime() - from) / 1_000_000} ms, in: ${paintIn(big) == "the other phone's $mb"}; ")
        }
        fail("TIMED $said")
    }
}
