package cc.joycreator.joybrush.core.brush

import java.io.File
import kotlin.test.*

/** WC-COMPLETE cold first stroke: a drawing opened with any brush in hand warms the Watercolour line. */
class WatercolourWarmupTest {
    private val line = BrushJson.decodeChecked(File(joybrushRoot(), "brushes/watercolour/brush.json").readText())
    private val ink = BrushJson.decodeChecked(File(joybrushRoot(), "brushes/lines/line_pen.json").readText())

    @Test fun anotherBrushInHandStillWarmsTheShippedLine() {
        assertEquals(line.watercolourRuntime(), WatercolourWarmup.specFor(ink, listOf(ink, line)))
        assertEquals(line.watercolourRuntime(), WatercolourWarmup.specFor(null, listOf(ink, line)))
    }

    @Test fun theChosenLineWinsWithItsOwnKnobs() {
        val bigger = line.copy(size = line.size.copy(base = 120f))
        assertEquals(bigger.watercolourRuntime(), WatercolourWarmup.specFor(bigger, listOf(line)))
    }

    @Test fun noWatercolourAnywhereWarmsNothing() {
        assertNull(WatercolourWarmup.specFor(ink, listOf(ink)))
    }
}
