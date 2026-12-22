package cc.joycreator.joybrush.android.bench

import cc.joycreator.joybrush.core.brush.UnibrushModes
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

class BenchBrushInHandTest {
    private val modes = UnibrushModes.presets()

    @Test fun theBrushAskedForIsNoMismatch() = assertNull(BenchBrushInHand.mismatch(modes[0], modes[0].copy()))

    @Test fun anotherBrushOrAnotherSizeOrNoneIsNamed() {
        val wanted = modes[0]
        assertEquals("${modes[1].id} at ${modes[1].size.base} px in hand instead of ${wanted.id} at ${wanted.size.base} px",
            BenchBrushInHand.mismatch(wanted, modes[1]))
        assertNotNull(BenchBrushInHand.mismatch(wanted, wanted.copy(size = wanted.size.copy(base = wanted.size.base + 1f))))
        assertNotNull(BenchBrushInHand.mismatch(wanted, null))
    }
}
