package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.BrushFileImport
import cc.joycreator.joybrush.androidkit.MaterializedBrushImports
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.SampledTipSpec
import cc.joycreator.joybrush.core.chrome.BrushShelf
import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** BRUSH-IMPORT step 2: imported brushes become files in Supplies/Brushes and come back as the drawer's Imported shelf. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SuppliesBrushesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val png = MaterializedBrushImports.pngCodec.encodeAlpha(2, 2, byteArrayOf(0, 64, 127, -1))
    private fun imported(name: String) = BrushFileImport.Brush(
        BrushPreset(id = "imported.x", name = name, size = Param(9f), sourceFormat = "abr")
            .let { it.copy(tip = it.tip.copy(sampled = SampledTipSpec(listOf("tips/one.png")))) },
        FrozenBrushPngs.snapshot(mapOf("tips/one.png" to png)), emptyList())

    @Test fun importedBrushesAreWrittenAsReadableFilesAndReadBackOnTheImportedShelf() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        val written = SuppliesBrushes.add(jf, listOf(imported("Kyle Ink"), imported("Kyle Ink"), imported("Dry/Rake")))
        assertEquals(listOf("Supplies/Brushes/Kyle Ink.brush.json", "Supplies/Brushes/Kyle Ink 2.brush.json"),
            written.take(2))
        assertEquals(3, written.size)
        assertTrue(written.all { java.io.File(tmp.root, it).isFile })

        val back = SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root)))
        assertEquals(3, back.size)
        assertEquals(setOf("Kyle Ink", "Kyle Ink 2"), back.map { it.preset.name }.filter { it.startsWith("Kyle") }.toSet())
        assertEquals(back.size, back.map { it.preset.id }.toSet().size)
        assertTrue(back.all { it.preset.id.startsWith(SuppliesBrushes.ID_PREFIX) })
        assertArrayEquals(png, back.first().images.requirePng("tips/one.png"))
        assertTrue(back.all { BrushShelf.kindOf(it.preset) == BrushShelf.Kind.IMPORTED })
    }

    @Test fun aBrokenOrForeignFileInTheFolderIsSkippedNotFatal() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(jf, listOf(imported("Good")))
        val dir = java.io.File(tmp.root, "Supplies/Brushes")
        java.io.File(dir, "Broken.brush.json").writeText("{ not a brush")
        java.io.File(dir, "notes.txt").writeText("hello")
        val back = SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root)))
        assertEquals(listOf("Good"), back.map { it.preset.name })
    }

    @Test fun readingAFolderWithNoBrushesCreatesNothing() {
        val back = SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root)))
        assertTrue(back.isEmpty())
        assertTrue(!java.io.File(tmp.root, "Supplies").exists())
    }

    private fun packWith(pack: String, brushFile: String, content: String, socket: String = "brush") {
        val d = java.io.File(tmp.root, "Supplies/Packs/$pack"); d.mkdirs()
        java.io.File(d, "joypack.json").writeText(
            "{\"id\":\"${pack.lowercase()}\",\"name\":\"$pack\",\"contents\":[{\"socket\":\"$socket\",\"file\":\"brushes/$brushFile\"}]}")
        java.io.File(d, "brushes").mkdirs()
        java.io.File(d, "brushes/$brushFile").writeText(content)
    }

    @Test fun brushesFromInstalledPacksJoinTheImportedShelf() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(jf, listOf(imported("Mine")))
        val text = java.io.File(tmp.root, "Supplies/Brushes/Mine.brush.json").readText()
        packWith("Ink pack", "Quill.brush.json", text)
        packWith("Other pack", "Quill.brush.json", text)          // same brush name in a second pack: no id clash
        packWith("Fonts only", "Tube.brush.json", text, socket = "font")   // not a brush socket: left out
        packWith("Broken pack", "Bad.brush.json", "{ not a brush")        // unreadable: skipped
        val back = SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root)))
        assertEquals(listOf("Mine", "Quill", "Quill"), back.map { it.preset.name })
        assertEquals(back.size, back.map { it.preset.id }.toSet().size)
        assertTrue(back.all { it.preset.id.startsWith(SuppliesBrushes.ID_PREFIX) })
        assertTrue(back.all { BrushShelf.kindOf(it.preset) == BrushShelf.Kind.IMPORTED })
    }

    @Test fun aRenamedFileIsARenamedBrush() {
        val a = SuppliesBrushes.named(BrushPreset(id = "x", name = "Old", size = Param(4f)), "New name.brush.json")
        assertEquals("New name", a.name)
        assertNotEquals(a.id, SuppliesBrushes.named(BrushPreset(id = "x", name = "Old", size = Param(4f)), "New name 2.brush.json").id)
    }

    // ---- BIM-d: the same set imported twice ----------------------------------------------------------------------

    @Test fun theSameBrushesImportedTwiceAreNotAddedAgainAndSayWhy() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        val set = listOf(imported("Kyle Ink"), imported("Kyle Ink"), imported("Rake"))
        val first = SuppliesBrushes.addCounted(jf, set)
        assertEquals(3, first.written.size)
        assertEquals(0, first.alreadyHad)
        val again = SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set)
        assertEquals(emptyList<String>(), again.written)
        assertEquals(3, again.alreadyHad)
        assertEquals(3, SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).size)
        assertEquals(" 3 were already in your brushes.", SuppliesBrushes.alreadySentence(3))
        assertEquals(" 1 was already in your brushes.", SuppliesBrushes.alreadySentence(1))
        assertEquals("", SuppliesBrushes.alreadySentence(0))
    }

    @Test fun aDifferentBrushWithTheSameNameIsStillKept() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(jf, listOf(imported("Ink")))
        val other = BrushFileImport.Brush(
            BrushPreset(id = "imported.y", name = "Ink", size = Param(21f), sourceFormat = "abr"), FrozenBrushPngs.empty(), emptyList())
        val r = SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), listOf(other))
        assertEquals(1, r.written.size)
        assertEquals(0, r.alreadyHad)
        assertEquals(2, SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).size)
    }

    // ---- BIM-f: a damaged brush is counted, not silently lost -------------------------------------------------------

    @Test fun damagedBrushFilesAreCountedSoTheShelfCanSaySo() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(jf, listOf(imported("Good")))
        val dir = java.io.File(tmp.root, "Supplies/Brushes")
        java.io.File(dir, "Broken.brush.json").writeText("{ not a brush")
        java.io.File(dir, "Empty.brush.json").writeText("")
        java.io.File(dir, "notes.txt").writeText("hello")
        val got = SuppliesBrushes.loadReport(JoyFolder.open(FileJoyFs(tmp.root)))
        assertEquals(listOf("Good"), got.brushes.map { it.preset.name })
        assertEquals(2, got.skipped)
        assertEquals("2 brushes in your folder could not be read, so they are not on the shelf.", SuppliesBrushes.skippedSentence(2))
        assertEquals("1 brush in your folder could not be read, so it is not on the shelf.", SuppliesBrushes.skippedSentence(1))
        assertEquals(null, SuppliesBrushes.skippedSentence(0))
    }

    @Test fun aCleanFolderSkipsNothing() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(jf, listOf(imported("Good")))
        assertEquals(0, SuppliesBrushes.loadReport(JoyFolder.open(FileJoyFs(tmp.root))).skipped)
    }

    // BIM-e: one tap takes back exactly what an import just wrote; brushes from before, and one changed since, stay.
    @Test fun takingBackAnImportRemovesOnlyTheFilesItWroteAndKeepsOnesChangedSince() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(jf, listOf(imported("Mine")))
        val added = SuppliesBrushes.addCounted(jf, listOf(imported("Mine"), imported("Rake"), imported("Wash"), imported("Dot")))
        assertEquals(1, added.alreadyHad)
        assertEquals(3, added.written.size)
        val changed = java.io.File(tmp.root, added.written[2])
        changed.appendText(" ")
        val back = SuppliesBrushes.takeBack(jf, added)
        assertEquals(2, back.removed)
        assertEquals(1, back.keptChanged)
        val left = SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).map { it.preset.name }.toSet()
        assertEquals(setOf("Mine", "Dot"), left)
        assertEquals("Remove these 3", SuppliesBrushes.takeBackLabel(3))
        assertEquals("Remove it", SuppliesBrushes.takeBackLabel(1))
        assertEquals("Took back the 2 brushes that just came in. 1 you changed since is still there.", SuppliesBrushes.takenBackSentence(back))
    }

    /** Android's picked folder answers each look-up by listing the whole folder, so the count of look-ups is the time (BR-slow). */
    private class CountingFs(val real: FileJoyFs) : com.fadcam.joyfolder.JoyFs by real {
        var looks = 0
        override fun list(relDir: String): MutableList<com.fadcam.joyfolder.JoyFs.Entry> { looks++; return real.list(relDir) }
        override fun stat(rel: String): com.fadcam.joyfolder.JoyFs.Entry? { looks++; return real.stat(rel) }
        override fun writeNew(rel: String, data: ByteArray): com.fadcam.joyfolder.JoyFs.Entry = real.writeNew(rel, data)
    }

    @Test fun addingAndTakingBackManyBrushesDoesNotLookThroughTheFolderOncePerBrush() {
        SuppliesBrushes.add(JoyFolder.open(FileJoyFs(tmp.root)), (1..30).map { imported("Old $it") })
        val fs = CountingFs(FileJoyFs(tmp.root))
        val jf = JoyFolder.open(fs)
        fs.looks = 0
        val added = SuppliesBrushes.addCounted(jf, (1..60).map { imported("New $it") })
        assertEquals(60, added.written.size)
        assertTrue("looked ${fs.looks} times for 60 brushes", fs.looks <= 20)
        fs.looks = 0
        assertEquals(60, SuppliesBrushes.takeBack(jf, added).removed)
        assertTrue("looked ${fs.looks} times taking 60 back", fs.looks <= 20)
        assertEquals(30, SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).size)
    }

    @Test fun anImportToldToStopWritesNoMoreAndSaysSoAndCanBeTakenBack() {
        val jf = JoyFolder.open(FileJoyFs(tmp.root))
        val seen = ArrayList<Int>()
        val added = SuppliesBrushes.addCounted(jf, (1..20).map { imported("Set $it") }) { done, total -> seen += done; assertEquals(20, total); done < 7 }
        assertTrue(added.stopped)
        assertEquals(7, added.written.size)
        assertEquals((0..7).toList(), seen)
        val left = ArrayList<Int>()
        assertEquals(7, SuppliesBrushes.takeBack(jf, added) { left += it }.removed)
        assertEquals((7 downTo 1).toList(), left)
        assertEquals(0, SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).size)
    }

    // ---- BIM-h: the same set again, whatever its brushes are called; a full phone; a kill half way ----------------------

    private fun sized(name: String, px: Float) = BrushFileImport.Brush(
        BrushPreset(id = "imported.x", name = name, size = Param(px), sourceFormat = "abr"), FrozenBrushPngs.empty(), emptyList())

    /** Free Photoshop sets are full of brushes all called the same: past the 40th each came in again. */
    @Test fun aSetWhoseBrushesAllShareOneNameIsStillKnownTheSecondTime() {
        val set = (1..60).map { sized("Sampled Brush", it.toFloat()) }
        assertEquals(60, SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set).written.size)
        // One of them is gone since: the ones after it are still known.
        assertTrue(java.io.File(tmp.root, "Supplies/Brushes/Sampled Brush 5.brush.json").delete())
        val again = SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set)
        assertEquals(listOf("Supplies/Brushes/Sampled Brush 5.brush.json"), again.written)
        assertEquals(59, again.alreadyHad)
    }

    @Test fun aBrushWithAVeryLongNameIsKnownTheSecondTime() {
        val set = listOf(sized("Watercolour texture with a very long name ".repeat(9), 9f), sized("水彩".repeat(90), 9f), sized("...", 9f), sized(" / ", 8f))
        val first = SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set)
        assertEquals(4, first.written.size)
        assertEquals(4, SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).size)
        assertEquals(4, SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set).alreadyHad)
    }

    /** The app was killed while a brush was being written: its unfinished file does not stay, and the set comes in whole. */
    @Test fun aSetCutOffHalfWayIsCompletedByBringingItInAgain() {
        val set = (1..9).map { imported("Set $it") }
        val dir = java.io.File(tmp.root, "Supplies/Brushes")
        SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set.take(4))
        // Killed before the folder's list was saved, so opening the folder does not know to look in here.
        java.io.File(tmp.root, ".joycreator/index.json").delete()
        java.io.File(dir, "Set 5.brush.json.joytmp").writeText("{ half")
        java.io.File(dir, "Gone.brush.json.joytmp").writeText("{ half")
        val rest = SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), set)
        assertEquals(5, rest.written.size)
        assertEquals(4, rest.alreadyHad)
        assertEquals((1..9).map { "Set $it.brush.json" }, dir.list()!!.sorted())
    }

    /** Has room for [room] more files, then answers as a full phone does. */
    private class FullFs(val real: FileJoyFs, var room: Int) : com.fadcam.joyfolder.JoyFs by real {
        var tried = 0
        override fun writeNew(rel: String, data: ByteArray): com.fadcam.joyfolder.JoyFs.Entry {
            tried++
            if (room-- <= 0) throw java.io.IOException("write failed: ENOSPC (No space left on device)")
            return real.writeNew(rel, data)
        }
        override fun create(rel: String): java.io.OutputStream {
            if (room <= 0) throw java.io.IOException("write failed: ENOSPC (No space left on device)")
            return real.create(rel)
        }
    }

    @Test fun aFullPhoneStopsAtOnceKeepsWhatCameAndDoesNotThrow() {
        val fs = FullFs(FileJoyFs(tmp.root), 100)
        val jf = JoyFolder.open(fs)
        fs.room = 3
        val added = SuppliesBrushes.addCounted(jf, (1..50).map { imported("New $it") })
        assertEquals(3, added.written.size)
        assertTrue("tried ${fs.tried} times on a full phone", fs.tried <= 5)
        assertEquals(3, SuppliesBrushes.load(JoyFolder.open(FileJoyFs(tmp.root))).size)
    }

    @Test fun whatTheSentenceCountsIsWhatCameIn() {
        val six = (1..6).map { imported("New $it") }
        val outcome = BrushFileImport.Outcome(six, emptyList(), emptyList(), "Added 6 brushes from \"Inks\".", "Inks")
        fun said(a: SuppliesBrushes.Added) = outcome.sentenceFor(a.came.map { six[it] }) + SuppliesBrushes.alreadySentence(a.alreadyHad) + SuppliesBrushes.missedSentence(a)
        val fs = FullFs(FileJoyFs(tmp.root), 100)
        val jf = JoyFolder.open(fs)
        fs.room = 2
        assertEquals("Added 2 brushes from \"Inks\". Your phone is full, so 4 brushes could not come in. Free some space, then import the file again for the rest.",
            said(SuppliesBrushes.addCounted(jf, six)))
        assertEquals("Added 4 brushes from \"Inks\". 2 were already in your brushes.", said(SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), six)))
        tmp.root.resolve("Supplies/Brushes").deleteRecursively()
        assertEquals("Added 6 brushes from \"Inks\".", said(SuppliesBrushes.addCounted(JoyFolder.open(FileJoyFs(tmp.root)), six)))
    }

    /** A set goes to Trash whole, the others stay, and Undo brings every one back as the same brush, so its star holds. */
    @Test fun aSetTakenOutGoesToTrashAndComesBackAsTheSameBrushes() {
        fun folder() = JoyFolder.open(FileJoyFs(tmp.root))
        SuppliesBrushes.add(folder(), listOf(imported("Mine")))
        val set = SuppliesBrushes.add(folder(), (1..120).map { imported("Ink") })
        val before = SuppliesBrushes.load(folder()).map { it.preset.id }.toSet()
        val told = ArrayList<Int>()
        val out = SuppliesBrushes.removeSet(folder(), set, 1000L) { told += it }
        assertEquals(120, out.inTrash.size)
        assertEquals(0, out.stayed)
        assertEquals(listOf(120, 20), told)
        assertEquals(listOf("Mine"), SuppliesBrushes.load(folder()).map { it.preset.name })
        assertEquals(120, folder().trashItems().size)
        assertEquals("\"Inks\" is out of your brushes. Its 120 brushes are in Trash.", SuppliesBrushes.removedSentence("Inks", out))
        val back = SuppliesBrushes.putBack(folder(), out)
        assertEquals(120, back)
        assertEquals(before, SuppliesBrushes.load(folder()).map { it.preset.id }.toSet())
        assertEquals("\"Inks\" is back in your brushes.", SuppliesBrushes.putBackSentence("Inks", 120, back))
    }

    @Test fun aSetTakenOutAndImportedAgainKeepsItsStars() {
        fun folder() = JoyFolder.open(FileJoyFs(tmp.root))
        val set = listOf(imported("Ink"), imported("Ink"), imported("Rake"))
        val rels = SuppliesBrushes.add(folder(), set)
        val ids = SuppliesBrushes.load(folder()).map { it.preset.id }
        SuppliesBrushes.removeSet(folder(), rels, 1000L)
        SuppliesBrushes.add(folder(), set)
        assertEquals(ids, SuppliesBrushes.load(folder()).map { it.preset.id })
    }
}
