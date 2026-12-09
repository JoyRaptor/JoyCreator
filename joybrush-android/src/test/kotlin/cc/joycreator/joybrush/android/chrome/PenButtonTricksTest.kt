package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.input.PenAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PenButtonTricksTest {
    private val shelf = setOf("media:paste:Palette knife 1", "media:paste:Palette knife 2", "media:paste:Palette knife 3",
        "media:paste:Scraper", "unibrush.soft")

    @Test fun aKnifeGoesToTheScraperAndBackToThatSameKnife() {
        assertEquals(PenButtonTricks.SCRAPER, PenButtonTricks.knifeTarget("media:paste:Palette knife 3", null, shelf))
        assertEquals("media:paste:Palette knife 3",
            PenButtonTricks.knifeTarget(PenButtonTricks.SCRAPER, "media:paste:Palette knife 3", shelf))
    }

    @Test fun theScraperWithNoKnifeRememberedGoesToPaletteKnife2() {
        assertEquals("media:paste:Palette knife 2", PenButtonTricks.knifeTarget(PenButtonTricks.SCRAPER, null, shelf))
    }

    @Test fun anyOtherBrushOrNoneIsRefusedInWords() {
        assertNull(PenButtonTricks.knifeTarget("unibrush.soft", null, shelf))
        assertNull(PenButtonTricks.knifeTarget(null, null, shelf))
    }

    @Test fun aKnifeTheShelfDoesNotHoldIsNotATarget() {
        assertNull(PenButtonTricks.knifeTarget("media:paste:Palette knife 1", null, shelf - PenButtonTricks.SCRAPER))
    }

    @Test fun everyChoiceIsATapActionAndEyedropperComesFirst() {
        assertEquals(PenAction.EYEDROPPER, PenButtonTricks.CHOICES.first())
        assertTrue(PenButtonTricks.CHOICES.all { it.style != PenAction.Style.HOLD })
        assertTrue(PenAction.KNIFE_MODE in PenButtonTricks.CHOICES && PenAction.SWAP_COLOURS in PenButtonTricks.CHOICES)
    }
}
