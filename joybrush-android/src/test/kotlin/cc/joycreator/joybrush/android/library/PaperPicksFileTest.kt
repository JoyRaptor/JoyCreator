package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.paper.PaperFlag
import cc.joycreator.joybrush.core.paper.PaperFlags
import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Paper picks (owner, 12-05): the flags live in his Joy Creator folder as `Supplies/Papers/Paper picks.json`, so they
 * survive a reinstall and can be pulled off the phone; a private copy keeps them when no folder can be reached.
 * Real files in a real folder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PaperPicksFileTest {
    @get:Rule val temp = TemporaryFolder()

    private fun picks() = PaperFlags.EMPTY
        .set("eval_linen_1", "Linen canvas 1", PaperFlag.KEEP, "2026-12-05")
        .set("eval_silk_2", "Silk 2", PaperFlag.CUT, "2026-12-05")

    @Test fun picksAreWrittenToTheFolderAsReadableJsonAndReadBackAfterAReinstall() {
        val root = temp.newFolder("Joy Creator")
        val jf = JoyFolder.open(FileJoyFs(root))
        PaperPicksFile(File(temp.newFolder("app1"), "paper-picks.json")) { jf }.save(picks())
        val file = File(root, "Supplies/Papers/Paper picks.json")
        assertTrue("the file is in the folder: ${root.walk().toList()}", file.isFile)
        assertTrue(file.readText().contains("\"name\": \"Linen canvas 1\""))
        // A reinstall: the app's private copy is gone, the folder stays.
        val fresh = PaperPicksFile(File(temp.newFolder("app2"), "paper-picks.json")) { JoyFolder.open(FileJoyFs(root)) }
        assertEquals(PaperFlag.KEEP, fresh.load().flagOf("eval_linen_1"))
        assertEquals(PaperFlag.CUT, fresh.flags.flagOf("eval_silk_2"))
    }

    @Test fun withoutAFolderThePrivateCopyKeepsThemAndTheFolderGetsThemOnceItIsThere() {
        val private = File(temp.newFolder("app"), "paper-picks.json")
        var jf: JoyFolder? = null
        PaperPicksFile(private) { jf }.save(picks())
        assertTrue(private.isFile)
        val later = PaperPicksFile(private) { jf }
        assertEquals(PaperFlag.KEEP, later.load().flagOf("eval_linen_1"))
        val root = temp.newFolder("Joy Creator")
        jf = JoyFolder.open(FileJoyFs(root))
        later.save(later.flags.set("eval_papyrus_3", "Papyrus 3", PaperFlag.PACK, "2026-12-06"))
        val inFolder = PaperFlags.parseOrNull(File(root, "Supplies/Papers/Paper picks.json").readText())!!
        assertEquals(PaperFlag.KEEP, inFolder.flagOf("eval_linen_1"))
        assertEquals(PaperFlag.PACK, inFolder.flagOf("eval_papyrus_3"))
    }

    @Test fun aHandEditInTheFolderWinsOverThePrivateCopy() {
        val root = temp.newFolder("Joy Creator")
        val jf = JoyFolder.open(FileJoyFs(root))
        val private = File(temp.newFolder("app"), "paper-picks.json")
        PaperPicksFile(private) { jf }.save(picks())
        File(root, "Supplies/Papers/Paper picks.json").writeText(
            """{"papers":[{"id":"eval_linen_1","name":"Linen canvas 1","flag":"don't like"}]}""")
        val read = PaperPicksFile(private) { jf }.load()
        assertEquals(PaperFlag.CUT, read.flagOf("eval_linen_1"))
        assertNull("the folder file is the truth: a line he deleted stays deleted", read.flagOf("eval_silk_2"))
    }

    @Test fun anUnreadableFolderFileIsSetAsideBeforeTheNextSaveNeverOverwritten() {
        val root = temp.newFolder("Joy Creator")
        val jf = JoyFolder.open(FileJoyFs(root))
        val papers = File(root, "Supplies/Papers").apply { mkdirs() }
        val broken = "{ \"papers\": [ { \"id\": \"eval_linen_1\", \"flag\": \"keep\" "
        File(papers, "Paper picks.json").writeText(broken)
        val store = PaperPicksFile(File(temp.newFolder("app"), "paper-picks.json")) { jf }
        assertTrue(store.load().entries.isEmpty())
        assertTrue(store.folderFileUnreadable)
        store.save(picks())
        val aside = papers.listFiles()!!.filter { it.name != "Paper picks.json" && it.name.startsWith("Paper picks") }
        assertEquals(papers.listFiles()!!.map { it.name }.toString(), 1, aside.size)
        assertEquals(broken, aside.single().readText())
        assertEquals(PaperFlag.KEEP, PaperFlags.parseOrNull(File(papers, "Paper picks.json").readText())!!.flagOf("eval_linen_1"))
        assertFalse(store.folderFileUnreadable)
    }
}
