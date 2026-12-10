package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.media.WETNESS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-JBRAND §K "Water gauge": set level, live fall, pen-up refill with a low tick, scrub through five steps. */
class WaterGaugeModelTest {

    @Test fun restsAtTheBrushsWaterStep() {
        val g = WaterGaugeModel(2)
        assertEquals(WaterGaugeModel.fraction(WETNESS[2].load), g.level(0L), 1e-6f)
        assertTrue(WaterGaugeModel(0).level(0L) < WaterGaugeModel(4).level(0L))
        assertEquals(1f, WaterGaugeModel(4).level(0L), 1e-6f)
    }

    @Test fun fallsDuringTheStrokeThenRefillsWithATickAtTheLowestPoint() {
        val g = WaterGaugeModel(3)
        g.live(0.9); g.live(0.5); g.live(0.3); g.live(0.35)
        assertEquals(WaterGaugeModel.fraction(0.35), g.level(0L), 1e-6f)
        g.strokeEnded(1000L)
        val tick = g.tick(1000L)
        assertNotNull(tick)
        assertEquals(WaterGaugeModel.fraction(0.3), tick!!, 1e-6f)
        val mid = g.level(1000L + WaterGaugeModel.RISE_MS / 2)
        val full = WaterGaugeModel.fraction(WETNESS[3].load)
        assertTrue("rising, not snapped", mid > WaterGaugeModel.fraction(0.35) && mid < full)
        assertEquals(full, g.level(1000L + WaterGaugeModel.RISE_MS), 1e-6f)
        assertNull("the tick fades after two seconds", g.tick(1000L + WaterGaugeModel.TICK_MS))
    }

    @Test fun scrubDownForDrierUpForWetterNamingEachStep() {
        val g = WaterGaugeModel(2)
        g.scrubStart()
        assertEquals("wet", g.scrubName())
        g.scrubBy(40f, 40f)                 // one step down
        assertEquals("damp", g.scrubName())
        g.scrubBy(20f, 40f)                 // half a step more: smooth, between damp and dry
        val between = g.level(0L)
        assertTrue(between < WaterGaugeModel.fraction(WETNESS[1].load) && between > WaterGaugeModel.fraction(WETNESS[0].load))
        g.scrubBy(400f, 40f)                // past the bottom stops at dry
        assertEquals("dry", g.scrubName())
        assertEquals(0, g.scrubEnd())
        assertEquals(0, g.step)
        g.scrubStart(); g.scrubBy(-1000f, 40f)
        assertEquals("runny", g.scrubName())
        assertEquals(4, g.scrubEnd())
    }

    @Test fun aScrubThatEndsWhereItStartedChangesNothing() {
        val g = WaterGaugeModel(1)
        g.scrubStart(); g.scrubBy(10f, 40f)
        assertNull(g.scrubEnd())
        assertEquals(1, g.step)
    }

    @Test fun aBrushThatKeepsItsWaterRestsAtWhatTheLastStrokeLeft() {
        val g = WaterGaugeModel(4)
        g.resting = WETNESS[1].load
        assertEquals(WaterGaugeModel.fraction(WETNESS[1].load), g.level(0L), 1e-6f)
        g.live(WETNESS[0].load); g.strokeEnded(0L)
        g.resting = WETNESS[0].load
        assertEquals(WaterGaugeModel.fraction(WETNESS[0].load), g.level(WaterGaugeModel.RISE_MS), 1e-6f)
        g.resting = null // the jar
        assertEquals(WaterGaugeModel.fraction(WETNESS[4].load), g.level(WaterGaugeModel.RISE_MS), 1e-6f)
    }

    @Test fun mediaChoicesDefaultsAndSavedTicks() {
        val keeps = MediaChoices.Choice(MediaChoices.KEEPS_WATER, "", "", false)
        val oil = MediaChoices.Choice(MediaChoices.OIL_PICKS_UP, "", "", true)
        assertTrue(!MediaChoices.isOn(null, keeps))
        assertTrue(MediaChoices.isOn(emptyMap(), oil))
        assertTrue(MediaChoices.isOn(mapOf(MediaChoices.KEEPS_WATER to 1f), keeps))
        assertTrue(!MediaChoices.isOn(mapOf(MediaChoices.OIL_PICKS_UP to 0f), oil))
        assertTrue(MediaChoices.forBrush(null).isEmpty())
        assertTrue(MediaChoices.oilPicksUp(null, null))
        assertTrue(!MediaChoices.keepsWater(null, mapOf(MediaChoices.KEEPS_WATER to 1f)))
    }
}
