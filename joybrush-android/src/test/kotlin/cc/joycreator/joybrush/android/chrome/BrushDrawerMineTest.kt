package cc.joycreator.joybrush.android.chrome

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import cc.joycreator.joybrush.android.select.testBrush
import cc.joycreator.joybrush.core.chrome.BrushShelf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** JBF-2: the phone's drawer has the stars and Mine too, and still opens on the shelf of the brush in hand. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
class BrushDrawerMineTest {
    private fun words(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { words(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun drawer(tall: Boolean): List<String> {
        val app = RuntimeEnvironment.getApplication()
        val marks = BrushMarks(app).apply { noteUsed("b") }
        return words(BrushDrawerView(ChromeKit(app), listOf(testBrush("a", name = "First"), testBrush("b", name = "Second")),
            BrushShelf.Kind.ALL, "a", onPick = {}, marks = marks, tall = tall))
    }

    @Test fun thePhoneOpensOnTheShelfWithMineOneTapAway() {
        val seen = drawer(tall = false)
        assertEquals(1, seen.count { it == "Mine" })
        assertEquals("both brushes, not only the last one used", listOf("First", "Second"), seen.filter { it == "First" || it == "Second" })
        assertEquals("a star on each row", 2, seen.count { it == "\u2606" })
    }

    @Test fun aStarOnThePhonePutsTheBrushInMine() {
        val app = RuntimeEnvironment.getApplication()
        val drawer = BrushDrawerView(ChromeKit(app), listOf(testBrush("a", name = "First"), testBrush("b", name = "Second")),
            BrushShelf.Kind.ALL, "a", onPick = {}, marks = BrushMarks(app))
        fun all(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
        all(drawer).first { it.contentDescription?.startsWith("Star Second") == true }.performClick()
        all(drawer).first { it.contentDescription?.startsWith("Your starred brushes") == true }.performClick()
        assertEquals(listOf("Second"), words(drawer).filter { it == "First" || it == "Second" })
    }

    @Test fun theTabletsPanelStillOpensOnMine() {
        assertEquals(listOf("Second"), drawer(tall = true).filter { it == "First" || it == "Second" })
    }
}
