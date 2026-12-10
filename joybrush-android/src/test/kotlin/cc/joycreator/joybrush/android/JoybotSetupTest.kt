package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.paper.LookEntry
import cc.joycreator.joybrush.core.paper.PaperCatalogue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** BOT4-b: Joybot's guide and paper words turn into exactly the settings the Guides menu and Paper sheet would make. */
class JoybotSetupTest {
    private val noLaunch: (String) -> GuideSettings? = { null }

    private fun refused(block: () -> Unit): String {
        try { block() } catch (e: HandsException) { return e.message ?: "" }
        fail("expected a refusal"); return ""
    }

    @Test fun symmetryIsAMirrorDownThePageMiddle() {
        val (g, said) = JoybotSetup.guides(GuideSettings.NONE, listOf("symmetry"), 2000, 1000, noLaunch)
        val s = g.symmetry!!
        assertEquals(2, s.count)
        assertEquals(1000.0, s.a.x, 0.0); assertEquals(1000.0, s.b.x, 0.0)
        assertTrue(said.single().contains("mirror"))
    }

    @Test fun radialKeepsItsCopyCountAndOffTakesItAway() {
        val (g, _) = JoybotSetup.guides(GuideSettings.NONE, listOf("radial 8", "grid 50"), 1000, 1000, noLaunch)
        assertEquals(8, g.symmetry!!.count)
        assertEquals(50.0, g.grid!!.spacing, 0.0)
        val (off, _) = JoybotSetup.guides(g, listOf("off symmetry"), 1000, 1000, noLaunch)
        assertNull(off.symmetry)
        assertEquals(50.0, off.grid!!.spacing, 0.0)
        val (clear, _) = JoybotSetup.guides(g, listOf("clear"), 1000, 1000, noLaunch)
        assertTrue(clear.isEmpty)
    }

    @Test fun perspectiveUsesTheScreensOwnPlacement() {
        val placed = GuideSettings(perspective = Guide.Perspective(listOf(cc.joycreator.joybrush.core.shape.Pt(1.0, 2.0))))
        val (g, _) = JoybotSetup.guides(GuideSettings.NONE, listOf("perspective 1"), 100, 100) { if (it == "perspective-1") placed else null }
        assertEquals(placed.perspective, g.perspective)
        assertTrue(refused { JoybotSetup.guides(GuideSettings.NONE, listOf("perspective 5"), 100, 100, noLaunch) }.contains("1, 2 or 3"))
    }

    @Test fun aBadLineRefusesTheWholeRequestInWords() {
        val why = refused { JoybotSetup.guides(GuideSettings.NONE, listOf("radial 8", "spiral"), 100, 100, noLaunch) }
        assertTrue(why, why.contains("spiral"))
        assertTrue(refused { JoybotSetup.guides(GuideSettings.NONE, listOf("radial 999"), 100, 100, noLaunch) }.contains("copies"))
    }

    private val cat = PaperCatalogue(surfaces = emptyList(), looks = listOf(
        LookEntry(id = "cold_press", name = "Cold press", base = "#F4F0E6"),
        LookEntry(id = "kraft", name = "Kraft", base = "#B08A5A")))

    @Test fun paperLookColourTintAndSliders() {
        val (p, _) = JoybotSetup.paper(Paper(), listOf("look cold", "tint #ff0000", "show 40", "bite 75"), cat)
        assertEquals("cold_press", p.lookId)
        assertEquals("#FF0000", p.tint)
        assertEquals(0.4f, p.show, 1e-6f); assertEquals(0.75f, p.bite, 1e-6f)
        val (flat, _) = JoybotSetup.paper(p, listOf("colour 112233", "tint none"), cat)
        assertNull(flat.lookId); assertEquals("#112233", flat.color); assertNull(flat.tint)
    }

    @Test fun anUnknownPaperListsTheChoices() {
        val why = refused { JoybotSetup.paper(Paper(), listOf("look velvet"), cat) }
        assertTrue(why, why.contains("Cold press") && why.contains("Kraft"))
        assertTrue(refused { JoybotSetup.paper(Paper(), listOf("show 140"), cat) }.contains("0 to 100"))
        assertTrue(refused { JoybotSetup.paper(Paper(), listOf("surface linen"), cat) }.contains("surface"))
    }
}
