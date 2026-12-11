package cc.joycreator.joybrush.android.bench

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_FILL
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.shape.Pt
import org.junit.Assert.assertEquals
import org.junit.Test

/** SET-b / DRG-c: how many lines the lineParity bench expects one stroke to make under the guide in hand at pen-down. */
class ParityLanesTest {
    private val sponge = BrushPreset(id = "joybrush.sponge", name = "Sponge", size = Param(70f))
    private val fill = BrushPreset(id = "fill", name = "Fill pen", size = Param(8f), engine = ENGINE_FILL)
    private fun guide(count: Int, kaleido: Boolean = false) = Guide.Symmetry(Pt(540.0, 1100.0), Pt(540.0, 700.0), count, kaleido)

    @Test fun noGuideOrAGuideThatIsOffIsOneLine() {
        assertEquals(1, ParityLanes.expected(null, sponge))
        assertEquals(1, ParityLanes.expected(guide(1), sponge))
    }

    @Test fun aMirrorIsTwoLinesAndRadialCopiesAreOneEach() {
        assertEquals(2, ParityLanes.expected(guide(2), fill))
        assertEquals(5, ParityLanes.expected(guide(5), sponge))
        assertEquals(10, ParityLanes.expected(guide(5, kaleido = true), sponge))
    }
}
