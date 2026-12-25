package cc.joycreator.joybrush.android.chrome

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import cc.joycreator.joybrush.android.select.testBrush
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.imports.ImportNotes
import cc.joycreator.joybrush.core.chrome.BrushShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** BRA-1: finding a brush. The Find field, the sets brought in, and what a brought-in brush's settings say it lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
class BrushDrawerFindTest {
    private val app = RuntimeEnvironment.getApplication()
    private val kit = ChromeKit(app)

    private fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
    private fun words(v: View) = all(v).filterIsInstance<TextView>().filter { it !is EditText }.map { it.text.toString() }
    private fun field(v: View) = all(v).filterIsInstance<EditText>().single()

    private fun imported(id: String, name: String, set: String, at: Int = 0, day: Long = 1, lost: String? = null): BrushPreset {
        val p = testBrush(id, name = name)
        val origin = p.copy(sourceFormat = "abr",
            extensions = p.extensions + listOfNotNull(lost?.let { ImportNotes.LOST to it }))
        return ImportNotes.tagged(origin, set, at, day)
    }

    @Test fun aBrushIsFoundByNameAccentsAsideInAnyAlphabet() {
        val list = listOf(testBrush("a", name = "Dry ink"), testBrush("b", name = "Inker"), testBrush("c", name = "Crayón"),
            testBrush("d", name = "Акварель"), testBrush("e", name = "筆ペン"))
        fun ids(q: String) = BrushFinder.find(list, q).map { it.id }
        assertEquals("a name that starts with it first", listOf("b", "a"), ids("INK"))
        assertEquals(listOf("c"), ids("crayon"))
        assertEquals(listOf("d"), ids("аквар"))
        assertEquals(listOf("e"), ids("筆"))
        assertEquals(emptyList<String>(), ids("zebra"))
        assertEquals(5, ids("  ").size)
    }

    @Test fun aBrushIsFoundByItsSet() {
        val list = listOf(testBrush("a", name = "Round"), imported("b", "Leaf", "Autumn"), imported("c", "Leaf", "Spring"))
        assertEquals(listOf("b"), BrushFinder.find(list, "leaf autumn").map { it.id })
    }

    @Test fun typingShowsWhatIsFoundAndClearingGivesTheShelfBack() {
        val drawer = BrushDrawerView(kit, listOf(testBrush("a", name = "Round"), testBrush("b", name = "Feather")), BrushShelf.Kind.ALL, null, onPick = {})
        field(drawer).setText("fea")
        assertTrue("Feather" in words(drawer)); assertFalse("Round" in words(drawer))
        field(drawer).setText("zebra")
        assertTrue(words(drawer).any { it.startsWith("No brush called") && "zebra" in it })
        all(drawer).single { it.contentDescription == "Clear: back to the shelf" }.performClick()
        assertTrue("Feather" in words(drawer)); assertTrue("Round" in words(drawer))
    }

    @Test fun importStandsAboveTheStrokesAndNotAtTheFootOfTheKinds() {
        val drawer = BrushDrawerView(kit, listOf(testBrush("a", name = "Round")), BrushShelf.Kind.ALL, null, onPick = {}, onImport = {})
        val button = all(drawer).filterIsInstance<TextView>().single { it.text.toString() == "Import…" }
        assertTrue("beside the Find field", all(button.parent as View).any { it is EditText })
    }

    @Test fun broughtInBrushesStandUnderTheirSetsTheNewestOpen() {
        val list = listOf(imported("o1", "Old one", "Old set", 0, day = 1), imported("n2", "Second", "New set", 1, day = 2),
            imported("n1", "First", "New set", 0, day = 2))
        val drawer = BrushDrawerView(kit, list, BrushShelf.Kind.IMPORTED, null, onPick = {}, openOnStart = true)
        val seen = words(drawer)
        assertTrue("$seen", seen.any { it.contains("New set  (2)") })
        assertEquals("in the set's own order, the older set folded", listOf("First", "Second"), seen.filter { it in setOf("First", "Second", "Old one") })
        all(drawer).filterIsInstance<TextView>().single { it.text.contains("Old set") }.performClick()
        assertTrue("Old one" in words(drawer))
    }

    /** 500 rows with a drawer-wide picture each would be about 160 MB. */
    @Test fun aSetOfHundredsFillsOnlyTheRowsNearTheScreen() {
        val list = (0 until 500).map { imported("b$it", "Brush $it", "Big", it) }
        val drawer = BrushDrawerView(kit, list, BrushShelf.Kind.IMPORTED, null, onPick = {}, openOnStart = true)
        val filled = words(drawer).count { it.startsWith("Brush ") }
        assertTrue("$filled rows filled", filled in 1..60)
    }

    @Test fun aHeldBrushCountsAsUsed() {
        val marks = BrushMarks(app)
        val drawer = BrushDrawerView(kit, listOf(testBrush("held", name = "Held")), BrushShelf.Kind.ALL, null, onPick = {}, onSettings = {}, marks = marks)
        all(drawer).first { it.contentDescription?.startsWith("Held. Hold") == true }.performLongClick()
        assertTrue("held" in marks.mine())
    }

    @Test fun itsSettingsSayWhereItCameFromAndWhatStayedBehind() {
        val line = BroughtInLine.of(kit, imported("w", "Wash", "Inks", lost = "wet edges")) as TextView
        assertEquals("From Photoshop, Inks. Not carried over: wet edges.", line.text.toString())
        assertFalse("words, not a button", line.isClickable)
        assertNull(BroughtInLine.of(kit, testBrush("a", name = "Ours")))
    }

    // ---- BIM-h: a set can be taken out where it stands, and hundreds of brushes stay quick -----------------------------

    @Test fun anOpenSetCanBeRemovedAndOthersAreNotOfferedIt() {
        val list = listOf(imported("o1", "Old one", "Old set", 0, day = 1), imported("n1", "First", "New set", 0, day = 2),
            imported("n2", "Second", "New set", 1, day = 2), imported("p1", "Shop", "Pack set", 0, day = 3), imported("x1", "Loose", "", 0, day = 0))
        val asked = ArrayList<String>()
        val drawer = BrushDrawerView(kit, list, BrushShelf.Kind.IMPORTED, "n1", onPick = {}, openOnStart = true,
            onRemoveSet = { name, set -> asked += name + set.map { it.id } }, canRemoveSet = { s -> s.none { it.id == "p1" } })
        fun buttons() = all(drawer).filter { it.contentDescription?.startsWith("Remove ") == true }
        assertEquals(listOf("Remove New set: its 2 brushes go to Trash"), buttons().map { it.contentDescription.toString() })
        for (name in listOf("Old set", "Other brushes")) all(drawer).filterIsInstance<TextView>().single { it.text.contains(name) }.performClick()
        assertEquals("the folded one now open; never the loose ones or a pack's", listOf("Remove New set: its 2 brushes go to Trash",
            "Remove Old set: its brush goes to Trash"), buttons().map { it.contentDescription.toString() })
        buttons()[0].performClick()
        assertEquals(listOf("New set[n1, n2]"), asked)
        assertFalse("not twice", buttons()[0].isEnabled)
    }

    private fun rest() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))

    /** One letter finds 900 of 900: the list was made anew for each letter, and the screen stood still meanwhile. */
    @Test fun withHundredsOfBrushesTheListWaitsForTheTypingToRest() {
        val list = (0 until 900).map { imported("b$it", "Bench $it", "Big", it) }
        val drawer = BrushDrawerView(kit, list, BrushShelf.Kind.ALL, null, onPick = {})
        val before = words(drawer).filter { it.startsWith("Bench") }
        assertTrue("${before.size} rows made before anything is seen", before.size <= 12)
        for (t in listOf("b", "be", "bench", "bench 48", "bench 487")) {
            field(drawer).setText(t)
            assertEquals("nothing is made while typing", before, words(drawer).filter { it.startsWith("Bench") })
        }
        rest()
        assertEquals(listOf("Bench 487"), words(drawer).filter { it.startsWith("Bench") })
        field(drawer).setText("ben")
        field(drawer).setText("")
        rest()
        assertEquals("a cleared field stays cleared", before, words(drawer).filter { it.startsWith("Bench") })
    }

    @Test fun twoThousandBrushesAreSearchedWhileTyping() {
        val list = (0 until 2000).map { imported("b$it", "Encré sèche $it", "Set ${it / 100}", it % 100) }
        val index = BrushFinder.Index(list)
        index.find("encre")
        val t = System.nanoTime()
        repeat(20) { assertEquals(2000, index.find("encre seche").size) }
        val ms = (System.nanoTime() - t) / 20_000_000
        assertTrue("$ms ms a letter", ms < 40)
        assertEquals("b1999", index.find("1999").first().id)
    }

    @Test fun aStarSetOnAFoundBrushStandsInMineAmongHundreds() {
        val list = (0 until 600).map { imported("b$it", "Brush $it", "Big", it) }
        val marks = BrushMarks(app)
        val drawer = BrushDrawerView(kit, list, BrushShelf.Kind.ALL, null, onPick = {}, marks = marks)
        for (n in listOf(599, 300)) {
            field(drawer).setText("brush $n")
            rest()
            all(drawer).single { it.contentDescription == "Star Brush $n: keep it at the top of Mine" }.performClick()
        }
        field(drawer).setText("")
        all(drawer).filterIsInstance<TextView>().single { it.text.toString() == "Mine" }.performClick()
        assertEquals(listOf("Brush 300", "Brush 599"), words(drawer).filter { it.startsWith("Brush ") })
        // The set was taken out: its stars wait, nothing breaks, and they are there when it is back.
        val without = BrushDrawerView(kit, list.filter { it.id != "b300" }, BrushShelf.Kind.ALL, null, onPick = {}, marks = marks)
        all(without).filterIsInstance<TextView>().single { it.text.toString() == "Mine" }.performClick()
        assertEquals(listOf("Brush 599"), words(without).filter { it.startsWith("Brush ") })
        assertTrue(marks.isStarred("b300"))
    }
}
