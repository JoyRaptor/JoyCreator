package cc.joycreator.joybrush.core.chrome

import cc.joycreator.joybrush.core.brush.MediaPresets
import cc.joycreator.joybrush.core.media.PressMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KnifeFlipTest {

    private val knives = MediaPresets.ALL.filter { p -> BrushKnobs.forBrush(p).any { it.key == KnifeFlip.KEY } }

    @Test fun aKnifeWithThePressureChoiceFlipsBothWaysAndBack() {
        assertTrue(knives.isNotEmpty(), "some shipped knife has the lay/scrape choice")
        for (k in knives) {
            val before = k.media?.paste?.press
            val up = KnifeFlip.nextPosition(k)
            assertNotNull(up)
            val knob = BrushKnobs.forBrush(k).first { it.key == KnifeFlip.KEY }
            val flipped = knob.set(k, up)
            val after = flipped.media?.paste?.press
            assertTrue(before != after, "${k.id} changes mode")
            // Flipping again returns to where it began.
            val back = BrushKnobs.forBrush(flipped).first { it.key == KnifeFlip.KEY }.set(flipped, KnifeFlip.nextPosition(flipped)!!)
            assertEquals(before ?: PressMode.LOAD, back.media?.paste?.press ?: PressMode.LOAD)
        }
    }

    @Test fun sayNamesTheModeInPlainWords() {
        val k = knives.first()
        val s = KnifeFlip.say(k)
        assertTrue(s == "Knife: laying paint" || s == "Knife: scraping")
    }

    @Test fun aBrushWithoutTheChoiceIsLeftAlone() {
        val other = MediaPresets.ALL.first { p -> BrushKnobs.forBrush(p).none { it.key == KnifeFlip.KEY } }
        assertNull(KnifeFlip.nextPosition(other))
        assertNull(KnifeFlip.say(other))
    }
}
