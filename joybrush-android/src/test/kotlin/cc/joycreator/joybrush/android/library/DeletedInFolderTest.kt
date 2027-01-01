package cc.joycreator.joybrush.android.library

import cc.joycreator.foldergone.GonePass
import cc.joycreator.foldergone.Mirrored
import cc.joycreator.foldergone.android.GoneHome
import cc.joycreator.joybrush.androidkit.JbCanvasView.Companion.LEGACY_SHARED_DOC_ID
import cc.joycreator.joybrush.androidkit.io.DrawingVersions
import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Versions
import org.json.JSONObject
import org.junit.After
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
import java.util.zip.ZipOutputStream

/** FOLDER-delete: a drawing deleted from the synced folder came back at the next look. The real list, the real pass. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DeletedInFolderTest {
    @get:Rule val temp = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val dino = "dino.joybrush"
    private val whale = "whale.joybrush"
    private lateinit var dir: File
    private lateinit var folder: File
    private lateinit var jf: JoyFolder
    private lateinit var pass: GonePass
    private var clock = 5_000L

    @Before fun setUp() {
        dir = temp.newFolder("joybrush")
        chooseFolder("Joy Creator")
        val entries = JSONObject()
        for ((file, name) in listOf(dino to "Dino", whale to "Whale")) {
            File(dir, file).writeBytes(drawing("jb-$name", "paint of $name"))
            entries.put(file, JSONObject().put("name", name).put("created", 1L).put("docId", "jb-$name"))
        }
        File(dir, "library.json").writeText(JSONObject().put("drawings", entries).toString())
        look()
    }

    /** The screen that has the drawing open in a case; gone with it, also when the case fails. */
    private val screen = Any()
    @After fun itCloses() = DrawingLibrary.held(screen, null)

    private fun chooseFolder(name: String) {
        folder = temp.newFolder(name)
        jf = JoyFolder.open(phoneFolder())
        pass = GonePass(GoneHome.notes(app), DrawingLibrary.goneShelf(app, dir))
    }

    /** Done once, as the folder is next given an earlier version of a drawing (a big one takes seconds). */
    private var meanwhile: (() -> Unit)? = null

    private fun phoneFolder() = object : FileJoyFs(folder) {
        override fun pickedAt() = 1L
        override fun create(rel: String): java.io.OutputStream {
            if (rel.startsWith(Versions.DIR)) meanwhile?.also { meanwhile = null }?.invoke()
            return super.create(rel)
        }
    }

    /** An app that has never kept notes, over the same folder and list. */
    private fun withoutNotes() {
        val open = Mirrored::class.java.getDeclaredField("OPEN").apply { isAccessible = true }
        (open.get(null) as MutableMap<*, *>).clear()
        File(app.noBackupFilesDir, "folder_gone.json").delete()
        jf = JoyFolder.open(phoneFolder())
        pass = GonePass(GoneHome.notes(app), DrawingLibrary.goneShelf(app, dir))
    }

    @Test fun deletedBeforeTheUpdateItIsNotWrittenBack() {
        jf.saveIndex()
        away("Dino.joybrush")
        withoutNotes()
        look()
        assertFalse("not written back", File(folder, "Dino.joybrush").exists())
        assertTrue("it waits", listed(dino) && trash().isEmpty())
        goesToTheTrash()
    }

    @Test fun deletedBeforeTheUpdateButNotProvedItIsWrittenAsEver() {
        away("Dino.joybrush")
        jf.index.scan(jf.fs)
        jf.saveIndex()
        withoutNotes()
        look()
        later()
        assertTrue(File(folder, "Dino.joybrush").isFile && listed(dino) && trash().isEmpty())
        away("Dino.joybrush")
        goesToTheTrash()
    }

    /** What the sync tool writes of this folder; made up here. */
    private fun syncRecord(completeTo: Long, removed: String = "", renamed: String = "") {
        val f = File(app.filesDir, "joyportal/synced-k3f9.json").apply { parentFile!!.mkdirs() }
        f.writeText("""{"v":1,"root":${JSONObject.quote(folder.absolutePath)},"complete_to":$completeTo,"removed":[$removed],"renamed":[$renamed]}""")
    }

    /** The copy is gone, and nothing in the folder proves that it was ever there. */
    private fun goneWithoutProof() {
        away("Dino.joybrush")
        jf.index.scan(jf.fs)
        jf.saveIndex()
        withoutNotes()
    }

    @Test fun whatTheSyncSaysItRemovedIsNotWrittenBackAndGoesToTheTrash() {
        val now = System.currentTimeMillis()
        goneWithoutProof()
        syncRecord(now - 60_000)
        look(); later()
        assertTrue("the record does not reach far enough: it waits", listed(dino) && trash().isEmpty())
        assertFalse("and is not written back", File(folder, "Dino.joybrush").exists())
        syncRecord(now + 3_600_000, removed = """{"path":"dino.joybrush","at":${now + 1_000},"size":5,"mtime":5}""")
        goesToTheTrash()
    }

    @Test fun whatTheSyncRemovedBeforeThisCopyWasMadeSaysNothingOfIt() {
        goneWithoutProof()
        syncRecord(System.currentTimeMillis() + 3_600_000, removed = """{"path":"Dino.joybrush","at":1000,"size":5,"mtime":5}""")
        look()
        assertTrue("written as ever", File(folder, "Dino.joybrush").isFile && listed(dino) && trash().isEmpty())
    }

    @Test fun whatTheSyncRenamedIsFoundUnderItsNewName() {
        val now = System.currentTimeMillis()
        goneWithoutProof()
        File(folder, "Trip").mkdirs()
        File(folder, "Trip/Rex.joybrush").writeBytes(drawing("jb-Dino", "paint of Dino"))
        syncRecord(now + 3_600_000, renamed = """{"was":"Dino.joybrush","path":"Trip/Rex.joybrush","at":${now + 1_000}}""")
        look(); later()
        assertEquals("Trip/Rex.joybrush", placeOf(dino))
        assertTrue(listed(dino) && trash().isEmpty())
        assertFalse("not written under its old name", File(folder, "Dino.joybrush").exists())
    }

    private fun drawing(id: String, paint: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("document.json"))
            zip.write("""{"id":"$id","name":"Joy Brush"}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("paint"))
            zip.write(paint.toByteArray())
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    /** One look of the lobby, in its order. */
    private fun look(): GonePass.Outcome {
        DrawingLibrary.backfillFolderCopies(app, jf, dir)
        jf.index.scan(jf.fs)
        DrawingLibrary.takeNews(app, jf, dir)
        return pass.look(jf, clock, 1_800_000_000_000L + clock)
    }

    private fun later(): GonePass.Outcome { clock += GonePass.STILL_MS + 1_000; return look() }
    private fun listed(file: String) = JSONObject(File(dir, "library.json").readText()).getJSONObject("drawings").has(file)
    private fun placeOf(file: String) =
        JSONObject(File(dir, "library.json").readText()).getJSONObject("drawings").getJSONObject(file).optString("folderPath")
    private fun trash() = jf.trashItems().map { it.originalName() }
    /** As the sync tool does it. */
    private fun away(name: String) {
        val to = File(folder, ".joy-portal/out/${System.nanoTime()}").apply { parentFile!!.mkdirs() }
        assertTrue(File(folder, name).renameTo(to))
    }

    private fun goesToTheTrash() {
        look()
        later()
        assertFalse("off the list", listed(dino))
        assertFalse(File(dir, dino).exists())
        assertEquals(1, trash().size)
        assertTrue("the other one is untouched", listed(whale) && File(folder, "Whale.joybrush").isFile)
    }

    @Test fun deletedFromTheFolderItGoesToTheTrashAndNeverComesBack() {
        val bytes = File(dir, dino).readBytes()
        val version = File(DrawingVersions.directory(File(dir, dino)).apply { mkdirs() }, "1765000000000-x.joybrush").apply { writeText("earlier") }
        away("Dino.joybrush")
        look()
        assertTrue("it waits", listed(dino) && trash().isEmpty())
        assertFalse("and is not written again", File(folder, "Dino.joybrush").exists())
        goesToTheTrash()
        look()
        later()
        assertFalse(File(folder, "Dino.joybrush").exists())
        assertFalse(version.exists())
        val back = jf.restore(jf.trashItems()[0].name)
        assertEquals("Dino.joybrush", back)
        assertArrayEquals(bytes, File(folder, back).readBytes())
        assertEquals("its earlier versions come back with it", listOf("earlier"),
            Versions.list(jf.fs, back).map { v -> jf.fs.open(v.rel).reader().use { it.readText() } })
    }

    @Test fun renamedInTheFolderItIsKeptUnderItsNewPlace() {
        File(folder, "Dino.joybrush").renameTo(File(folder, "Rex.joybrush"))
        look()
        later()
        assertTrue(listed(dino) && trash().isEmpty())
        assertEquals("Rex.joybrush", placeOf(dino))
        assertEquals(setOf("Rex.joybrush", "Whale.joybrush"), folder.list()!!.filter { it.endsWith(".joybrush") }.toSet())
        away("Rex.joybrush")
        goesToTheTrash()
    }

    @Test fun withTheOnceSharedIdItIsKnownByItsContents() {
        File(dir, dino).writeBytes(drawing(LEGACY_SHARED_DOC_ID, "an old one"))
        val list = JSONObject(File(dir, "library.json").readText())
        list.getJSONObject("drawings").getJSONObject(dino).put("docId", LEGACY_SHARED_DOC_ID)
        File(dir, "library.json").writeText(list.toString())
        File(dir, dino).setLastModified(File(dir, dino).lastModified() + 5_000)
        look()
        look()
        val place = placeOf(dino)
        assertTrue(File(folder, place).renameTo(File(folder, "Rex.joybrush")))
        look()
        later()
        assertTrue(listed(dino) && trash().isEmpty())
        assertEquals("Rex.joybrush", placeOf(dino))
        away("Rex.joybrush")
        goesToTheTrash()
    }

    @Test fun openOnTheScreenItIsLeftAlone() {
        DrawingLibrary.held(screen, dino)
        away("Dino.joybrush")
        look()
        later()
        assertTrue(listed(dino) && File(dir, dino).isFile && trash().isEmpty())
        DrawingLibrary.held(screen, null)
        goesToTheTrash()
    }

    /** It went to the Trash at the look before, was open then, and is opened again while its versions are taken to the folder. */
    @Test fun openedWhileItsVersionsAreTakenAway_itStaysWithItsNameAndVersions() {
        val version = { at: Long -> File(DrawingVersions.directory(File(dir, dino)).apply { mkdirs() }, "$at-x.joybrush").writeText("earlier $at") }
        val open = { DrawingLibrary.held(screen, dino) }
        version(1_765_000_000_000L)
        away("Dino.joybrush")
        look()
        meanwhile = open
        later()
        assertTrue("open, so it stays", listed(dino) && File(dir, dino).isFile)
        DrawingLibrary.held(screen, null)
        version(1_766_000_000_000L)
        meanwhile = open
        later()
        assertNull("it was opened while a version was being copied", meanwhile)
        assertTrue("still on the list", listed(dino))
        assertTrue("and its file is there", File(dir, dino).isFile)
        assertEquals("Dino", JSONObject(File(dir, "library.json").readText()).getJSONObject("drawings").getJSONObject(dino).getString("name"))
        assertTrue("with its earlier version", DrawingVersions.directory(File(dir, dino)).listFiles().orEmpty().any { it.readText() == "earlier 1766000000000" })
        DrawingLibrary.held(screen, null)
        later()
        assertFalse("closed again and not drawn on, it goes", listed(dino) || File(dir, dino).exists())
        assertEquals(1, trash().size)
    }

    @Test fun drawnOnSinceItIsWrittenAgain() {
        away("Dino.joybrush")
        val more = drawing("jb-Dino", "paint of Dino, and more")
        File(dir, dino).writeBytes(more)
        File(dir, dino).setLastModified(File(dir, dino).lastModified() + 5_000)
        look()
        later()
        assertTrue(listed(dino) && trash().isEmpty())
        assertArrayEquals(more, File(folder, "Dino.joybrush").readBytes())
        away("Dino.joybrush")
        goesToTheTrash()
    }

    @Test fun inAnotherFolderEverythingIsWritten() {
        chooseFolder("Another folder")
        look()
        later()
        assertTrue(listed(dino) && listed(whale) && trash().isEmpty())
        assertTrue(File(folder, "Dino.joybrush").isFile && File(folder, "Whale.joybrush").isFile)
        away("Dino.joybrush")
        goesToTheTrash()
    }

    @Test fun oneThatIsInTheTrashAlreadyKeepsItsEarlierVersions() {
        File(DrawingVersions.directory(File(dir, dino)).apply { mkdirs() }, "1765000000000-x.joybrush").writeText("earlier")
        jf.trash("Dino.joybrush", 1_800_000_000_000L)   // by the app on another device: the Trash travels
        goesToTheTrash()
        val back = jf.restore(jf.trashItems()[0].name)
        assertEquals(1, Versions.list(jf.fs, back).size)
    }
}
