package cc.joycreator.joybrush.android.library

import cc.joycreator.foldergone.GonePass
import cc.joycreator.foldergone.android.GoneHome
import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.json.JSONObject
import org.junit.Assert.*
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
 * FOLD-whichfolder: this device changes to another Joy Creator folder and back, while another device works in the first one. The
 * real list on real folders. What a device last saw in one folder says nothing about the other.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FoldersInTurnTest {
    @get:Rule val temp = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val dino = "dino.joybrush"
    private lateinit var dir: File
    private lateinit var x: File
    private lateinit var y: File
    private lateinit var folder: File
    private lateinit var jf: JoyFolder
    private var clock = 5_000L
    private var written = 0

    @Before fun aDrawingInTheFirstFolder() {
        dir = temp.newFolder("joybrush")
        x = temp.newFolder("X")
        y = temp.newFolder("Y")
        put(File(dir, dino), "start")
        File(dir, "library.json").writeText(JSONObject().put("drawings", JSONObject()
            .put(dino, JSONObject().put("name", "Dino").put("created", 1L).put("docId", "jb-dino"))).toString())
        use(x)
        look()
        assertEquals("start", paint(copy(x)))
    }

    /** The folder is chosen; a note without a folder's name is about [x], the one in use when the app was updated. */
    private fun use(it: File) {
        folder = it
        jf = JoyFolder.open(object : FileJoyFs(it) {
            override fun pickedAt() = 1L
            override fun create(rel: String): java.io.OutputStream { written++; return super.create(rel) }
        })
        // By its name, so that this also runs against the code from before the mend.
        try { JoyFolder::class.java.getField("nameless").set(jf, FileJoyFs(x).place()) } catch (_: NoSuchFieldException) { }
    }

    private fun look(): GonePass.Outcome {
        DrawingLibrary.backfillFolderCopies(app, jf, dir)
        jf.index.scan(jf.fs)
        DrawingLibrary.takeNews(app, jf, dir)
        return GonePass(GoneHome.notes(app), DrawingLibrary.goneShelf(app, dir)).look(jf, clock, 1_800_000_000_000L + clock)
    }
    private fun later() { clock += GonePass.STILL_MS + 1_000; look() }

    private var date = 1_792_000_000_000L
    private fun put(f: File, paint: String, id: String = "jb-dino") {
        ZipOutputStream(ByteArrayOutputStream().also { bytes = it }).use { zip ->
            zip.putNextEntry(ZipEntry("document.json"))
            zip.write("""{"version": 1,"id":"$id","name":"Joy Brush"}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("paint"))
            zip.write(paint.toByteArray())
            zip.closeEntry()
        }
        f.writeBytes(bytes.toByteArray())
        date += 60_000
        f.setLastModified(date)
    }
    private var bytes = ByteArrayOutputStream()

    private fun paint(f: File) = ZipFile(f).use { z -> String(z.getInputStream(z.getEntry("paint")).readBytes()) }
    private fun copy(of: File) = File(of, "Dino.joybrush")
    private fun ours() = paint(File(dir, dino))
    private fun beside(of: File) = of.listFiles()!!.filter { it.name.endsWith(".joybrush") && it.name != "Dino.joybrush" }.map { paint(it) }
    private fun draw(paint: String) {
        put(File(dir, dino), paint)
        DrawingLibrary.mirrorFile(app, jf, dir, dino, "jb-dino")
    }
    private fun listed() = JSONObject(File(dir, "library.json").readText()).getJSONObject("drawings").has(dino)

    /** The note as an app from before this wrote it. */
    private fun noteOfBefore() {
        val list = JSONObject(File(dir, "library.json").readText())
        val e = list.getJSONObject("drawings").getJSONObject(dino)
        val note = JSONObject(e.getString("folderSaw"))
        note.remove("in")
        note.remove("elsewhere")
        e.put("folderSaw", note.toString())
        File(dir, "library.json").writeText(list.toString())
    }

    private fun everything(of: File) = of.walk().filter { it.isFile }.associate { it.path to (it.lastModified() to it.readBytes().contentHashCode()) }

    @Test fun afterTheUpdateWithOneFolderNothingIsWritten() {
        look()
        noteOfBefore()
        val before = everything(x) + everything(dir)
        written = 0
        use(x)
        look()
        later()
        assertEquals("files made in the folder", 0, written)
        assertEquals(before, everything(x) + everything(dir))
    }

    @Test fun afterTheUpdateAnotherDevicesWorkStillComesIn() {
        noteOfBefore()
        use(x)
        put(copy(x), "theirs")
        look()
        assertEquals("theirs", ours())
        assertEquals(emptyList<String>(), beside(x))
    }

    @Test fun workDoneInTheOtherFolderIsNotReplacedByTheirs() {
        use(y); look()
        draw("drawn in Y")
        put(copy(x), "theirs")
        use(x); look()
        assertEquals("ours stays", "drawn in Y", ours())
        assertEquals("drawn in Y", paint(copy(x)))
        assertEquals("and theirs is beside it", listOf("theirs"), beside(x))
    }

    @Test fun theSameWhenTheUpdateCameInBetween() {
        noteOfBefore()
        use(y); look()
        draw("drawn in Y")
        put(copy(x), "theirs")
        use(x); look()
        assertEquals("drawn in Y", ours())
        assertEquals(listOf("theirs"), beside(x))
    }

    @Test fun backWithNobodyElseThereNothingIsDoubled() {
        use(y); look()
        draw("drawn in Y")
        use(x); look()
        assertEquals("drawn in Y", ours())
        assertEquals("drawn in Y", paint(copy(x)))
        assertEquals(emptyList<String>(), beside(x))
        use(y); look()
        assertEquals("drawn in Y", paint(copy(y)))
        assertEquals(emptyList<String>(), beside(y))
    }

    @Test fun backWithoutWorkInTheOtherFolderTheirsComesIn() {
        use(y); look()
        put(copy(x), "theirs")
        use(x); look()
        assertEquals("theirs", ours())
        assertEquals(emptyList<String>(), beside(x))
    }

    /** Two more drawings beside Dino, all three copied into [x]. */
    private fun threeDrawings() {
        val list = JSONObject(File(dir, "library.json").readText())
        for (n in listOf("rex", "whale")) {
            put(File(dir, "$n.joybrush"), "paint of $n", "jb-$n")
            list.getJSONObject("drawings").put("$n.joybrush", JSONObject().put("name", n).put("created", 1L).put("docId", "jb-$n"))
        }
        File(dir, "library.json").writeText(list.toString())
        look()
        assertEquals(3, drawingsIn(x))
    }
    private fun drawingsIn(of: File) = of.list()!!.count { it.endsWith(".joybrush") }
    private fun inTheTrash(of: File) = File(of, JoyFolder.TRASH).walk().filter { it.isFile && it.name.endsWith(".joybrush") }.map { it.path }.toList()

    /** FOLD-oldfolder: each drawing is counted as it is copied; one that could not be is told, and copied at the next visit. */
    @Test fun theCopyingIntoAnotherFolderIsCountedAndGoesOn() {
        threeDrawings()
        folder = y
        var broken = true
        jf = JoyFolder.open(object : FileJoyFs(y) {
            override fun pickedAt() = 1L
            override fun create(rel: String): java.io.OutputStream {
                if (broken && "whale" in rel) throw java.io.IOException("no room")
                return super.create(rel)
            }
        })
        val told = ArrayList<String>()
        val count = { DrawingLibrary.backfillFolderCopies(app, jf, dir) { at, of -> told += "$at of $of" }.without }
        assertEquals("one is not over", 1, count())
        assertEquals(listOf("1 of 3", "2 of 3", "3 of 3"), told)
        broken = false
        told.clear()
        assertEquals("the next visit does the rest", 0, count())
        assertEquals(listOf("1 of 1"), told)
        assertEquals(3, drawingsIn(y))
        told.clear()
        assertEquals(0, count())
        assertEquals("nothing is copied again", emptyList<String>(), told)
    }

    /** The new folder's storage fills up after the first drawing, in the middle of the second. */
    @Test fun aFullStorageLeavesNothingHalfThereAndNothingInTheTrash() {
        threeDrawings()
        folder = y
        var room = 1
        jf = JoyFolder.open(object : FileJoyFs(y) {
            override fun pickedAt() = 1L
            override fun create(rel: String): java.io.OutputStream {
                val out = super.create(rel)
                if (".joybrush" !in rel || room-- > 0) return out
                return object : java.io.FilterOutputStream(out) {
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        out.write(b, off, len / 2)
                        throw java.io.IOException("write failed: ENOSPC (No space left on device)")
                    }
                }
            }
        })
        val before = everything(x)
        val told = ArrayList<String>()
        val first = DrawingLibrary.backfillFolderCopies(app, jf, dir) { at, of -> told += "$at of $of" }
        assertTrue("it is known that there is no room", first.full)
        assertEquals("two are not over", 2, first.without)
        assertEquals("the third is not tried", listOf("1 of 3", "2 of 3"), told)
        assertEquals(1, drawingsIn(y))
        assertEquals("nothing half there", emptyList<String>(), y.list()!!.filter { it.endsWith(".joytmp") })
        assertEquals(emptyList<String>(), inTheTrash(y))
        assertEquals("the old folder is as it was", before, everything(x))
        room = 9
        look()
        assertEquals("with room again the rest comes", 3, drawingsIn(y))
        assertEquals(emptyList<String>(), inTheTrash(y))
    }

    /** Back to the first folder while the copying into the second goes on, and the first drawing worked on in between. */
    @Test fun backInTheMiddleOfTheCopyingAndNothingIsLostOrDoubled() {
        threeDrawings()
        use(y)
        val into = jf
        DrawingLibrary.backfillFolderCopies(app, into, dir) { at, _ ->
            if (at == 2) { use(x); draw("drawn meanwhile") }
        }
        look(); later()
        assertEquals("drawn meanwhile", ours())
        assertEquals("drawn meanwhile", paint(copy(x)))
        assertEquals(3, drawingsIn(x))
        assertEquals(emptyList<String>(), inTheTrash(x))
        use(y); look(); later()
        assertEquals("drawn meanwhile", paint(copy(y)))
        assertEquals("drawn meanwhile", ours())
        assertEquals(3, drawingsIn(y))
    }

    /** A drawing already copied is worked on while the others still go over. */
    @Test fun whatIsDrawnDuringTheCopyingIsInTheNewFolderInItsNewestForm() {
        threeDrawings()
        use(y)
        DrawingLibrary.backfillFolderCopies(app, jf, dir) { at, _ -> if (at == 3) for (f in dir.listFiles()!!) if (f.name.endsWith(".joybrush")) put(f, "newest of ${f.name}", "jb-" + f.name.removeSuffix(".joybrush")) }
        look()
        assertEquals("newest of dino.joybrush", paint(copy(y)))
        assertEquals("newest of rex.joybrush", paint(File(y, "rex.joybrush")))
        assertEquals("newest of whale.joybrush", paint(File(y, "whale.joybrush")))
        assertEquals(3, drawingsIn(y))
    }

    private fun rename(to: String) = assertTrue(DrawingLibrary.rename(dir, dino, to) { jf })
    private fun holds(of: File) = of.listFiles()!!.filter { it.name.endsWith(".joybrush") }.associate { it.name to paint(it) }

    /** FOLD-renameafter: renamed before the new folder was looked at, where another drawing has the very name. */
    @Test fun renamedRightAfterTheChangeTheOtherDrawingThereKeepsItsName() {
        put(copy(y), "another drawing", "jb-other")
        use(y)
        com.fadcam.joyfolder.Versions.add(jf, "Dino.joybrush", 1_792_000_000_000L, "its version".byteInputStream())
        rename("Rex")
        assertEquals(mapOf("Dino.joybrush" to "another drawing"), holds(y))
        assertEquals("its earlier version stays with it", 1, com.fadcam.joyfolder.Versions.list(jf.fs, "Dino.joybrush").size)
        look()
        assertEquals(mapOf("Dino.joybrush" to "another drawing", "Rex.joybrush" to "start"), holds(y))
    }

    /** The file there does not say which drawing it is: left alone, and nothing of either is lost. */
    @Test fun aFileThatDoesNotSayWhoseItIsKeepsItsNameToo() {
        for ((says, id) in listOf("no id" to "", "the once-shared id" to cc.joycreator.joybrush.androidkit.JbCanvasView.LEGACY_SHARED_DOC_ID)) {
            val of = temp.newFolder("Y, $says")
            put(copy(of), "whose", id)
            use(of)
            rename("Rex")
            assertEquals(says, mapOf("Dino.joybrush" to "whose"), holds(of))
            look()
            assertTrue("$says: both are there: ${holds(of)}", holds(of).values.containsAll(listOf("whose", "start")))
            assertEquals(says, "start", ours())
        }
    }

    /** In the folder it was copied to, the copy is renamed as ever, and its versions with it: also one from the time of the shared id. */
    @Test fun inItsOwnFolderTheCopyIsRenamed() {
        rename("Rex")
        assertEquals(mapOf("Rex.joybrush" to "start"), holds(x))
        for (id in listOf("", cc.joycreator.joybrush.androidkit.JbCanvasView.LEGACY_SHARED_DOC_ID)) {
            val list = JSONObject(File(dir, "library.json").readText())
            list.getJSONObject("drawings").getJSONObject(dino).put("docId", id)
            File(dir, "library.json").writeText(list.toString())
            rename("Rex ${id.length}")
            assertEquals(mapOf("Rex ${id.length}.joybrush" to "start"), holds(x))
        }
    }

    /** What the sync tool writes of the folder in use; made up here. */
    private fun syncRemoved(name: String) {
        val now = System.currentTimeMillis()
        File(app.filesDir, "joyportal/synced-k3f9.json").apply { parentFile!!.mkdirs() }.writeText(
            """{"v":1,"root":${JSONObject.quote(folder.absolutePath)},"complete_to":${now + 3_600_000},"removed":[{"path":"$name","at":${now + 1_000},"size":5,"mtime":5}],"renamed":[]}""")
    }

    /** One of this name was deleted there, before this device ever used that folder. */
    @Test fun whatWasDeletedInAFolderNeverUsedBeforeIsNotOurs() {
        use(y)
        syncRemoved("Dino.joybrush")
        look(); later()
        assertTrue("on the list", listed() && File(dir, dino).isFile)
        assertEquals("nothing in the Trash", 0, jf.trashItems().size)
        assertEquals("start", paint(copy(y)))
    }

    /** Deleted elsewhere, drawn on here since the last copy, and this device has no note that it was there. */
    @Test fun drawnOnSinceItsCopyItIsWrittenAgainWhateverTheSyncSays() {
        val open = cc.joycreator.foldergone.Mirrored::class.java.getDeclaredField("OPEN").apply { isAccessible = true }
        (open.get(null) as MutableMap<*, *>).clear()
        File(app.noBackupFilesDir, "folder_gone.json").delete()
        assertTrue(copy(x).delete())
        put(File(dir, dino), "start, and more")
        use(x)
        syncRemoved("Dino.joybrush")
        look(); later()
        assertTrue(listed() && File(dir, dino).isFile)
        assertEquals(0, jf.trashItems().size)
        assertEquals("start, and more", paint(copy(x)))
    }
}
