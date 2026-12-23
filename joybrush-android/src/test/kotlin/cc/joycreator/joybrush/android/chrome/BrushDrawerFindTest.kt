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

/** JBR-1: finding a brush. The Find field, the sets brought in, and what a brought-in brush's settings say it lost. */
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
}
