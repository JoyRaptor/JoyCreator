package cc.joycreator.joybrush.android.chrome

import android.view.View
import android.view.ViewGroup
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.paper.LookEntry
import cc.joycreator.joybrush.core.paper.PaperCatalogue
import cc.joycreator.joybrush.core.paper.PaperFlag
import cc.joycreator.joybrush.core.paper.PaperFlags
import cc.joycreator.joybrush.core.paper.SurfaceEntry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Paper picks in the Paper sheet (owner, 12-05): a one-tap flag per paper, the paper-here flag, Only flagged, Share. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PaperPicksSheetTest {
    private val linen = SurfaceEntry("eval_linen_1", "Linen canvas 1", "linen.png", 64, 1f, 1f, 16f, true)
    private val silk = SurfaceEntry("eval_silk_2", "Silk 2", "silk.png", 64, 1f, 1f, 16f, true)
    private val catalogue = PaperCatalogue(surfaces = listOf(linen, silk), looks = listOf(
        LookEntry("eval_linen_1", "Linen canvas 1", "#D8C8A0", defaultSurface = linen.id),
        LookEntry("eval_silk_2", "Silk 2", "#E0E0E0", defaultSurface = silk.id),
    ))

    private class Host : PaperSheetView.Host {
        override fun apply(paper: Paper) {}
        override fun pickColour(tint: Boolean, current: Int, onPicked: (Int?) -> Unit) {}
        override fun close() {}
    }
    private class Picks : PaperSheetView.Picks {
        var f = PaperFlags.EMPTY
        var shares = 0
        override fun flags() = f
        override fun set(id: String, name: String, flag: PaperFlag?) { f = f.set(id, name, flag, "2026-12-05") }
        override fun share() { shares++ }
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun labelled(sheet: View, prefix: String) = descendants(sheet).filter {
        it.contentDescription?.toString()?.startsWith(prefix) == true
    }
    private fun sheet(picks: PaperSheetView.Picks?, start: Paper = Paper(lookId = "eval_linen_1", textureId = "eval_linen_1")) =
        PaperSheetView(ChromeKit(RuntimeEnvironment.getApplication()), start, catalogue, Host(), picks)

    @Test fun withoutPicksTheSheetShowsNoFlags() {
        assertTrue(labelled(sheet(null), "Flag ").isEmpty())
        assertTrue(labelled(sheet(null), "Share my paper picks").isEmpty())
    }

    @Test fun oneTapUnderAPaperCyclesItsFlagWithoutChoosingIt() {
        val picks = Picks(); val s = sheet(picks)
        val marks = labelled(s, "Flag Silk 2")
        assertEquals("one under the background, one under the surface", 2, marks.size)
        marks.first().performClick()
        assertEquals(PaperFlag.KEEP, picks.f.flagOf("eval_silk_2"))
        assertEquals("Silk 2", picks.f.entries.single().name)
        assertTrue("the label says what the next tap does",
            labelled(s, "Flag Silk 2 (now: Keep). Tap for Maybe a pack").isNotEmpty())
        labelled(s, "Flag Silk 2").first().performClick()
        labelled(s, "Flag Silk 2").first().performClick()
        assertEquals(PaperFlag.CUT, picks.f.flagOf("eval_silk_2"))
        labelled(s, "Flag Silk 2").first().performClick()
        assertNull(picks.f.flagOf("eval_silk_2"))
        assertTrue("every flag has a hover label", descendants(s).filterIsInstance<PaperFlagMark>().all {
            it.contentDescription?.isNotBlank() == true })
    }

    @Test fun theFlagsBesideThePaperHereFlagTheCanvasPaperAndClearOnASecondTap() {
        val picks = Picks(); val s = sheet(picks)
        val keep = labelled(s, "Flag this paper: Keep").single()
        keep.performClick()
        assertEquals(PaperFlag.KEEP, picks.f.flagOf("eval_linen_1"))
        assertTrue(keep.isSelected)
        labelled(s, "Flag this paper: Don't like").single().performClick()
        assertEquals(PaperFlag.CUT, picks.f.flagOf("eval_linen_1"))
        assertFalse(keep.isSelected)
        labelled(s, "Flag this paper: Don't like").single().performClick()
        assertNull(picks.f.flagOf("eval_linen_1"))
    }

    @Test fun onlyFlaggedHidesEveryUnflaggedChoiceAndShareAsksTheHost() {
        val picks = Picks().apply { f = f.set("eval_silk_2", "Silk 2", PaperFlag.PACK, "2026-12-05") }
        val s = sheet(picks)
        val linenCells = labelled(s, "Linen canvas 1:").map { it.parent as View }
        assertTrue(linenCells.all { it.visibility == View.VISIBLE })
        val tick = descendants(s).filterIsInstance<JbTickBox>().single()
        tick.performClick()
        assertTrue(tick.isChecked)
        assertTrue(linenCells.all { it.visibility == View.GONE })
        assertTrue(labelled(s, "Silk 2:").all { (it.parent as View).visibility == View.VISIBLE })
        assertTrue(labelled(s, "Smooth:").all { (it.parent as View).visibility == View.GONE })
        labelled(s, "Share my paper picks").single().performClick()
        assertEquals(1, picks.shares)
    }
}
