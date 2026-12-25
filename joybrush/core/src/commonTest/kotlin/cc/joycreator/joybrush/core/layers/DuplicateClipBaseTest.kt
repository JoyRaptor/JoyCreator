package cc.joycreator.joybrush.core.layers

import kotlin.test.Test
import kotlin.test.assertEquals

/** A copy of a layer others are clipped to must not take them over. */
class DuplicateClipBaseTest {
    private val stack = LayerStack(listOf(LayerState("shape", "Shape"), LayerState("shade", "Shade", clip = true)), "shape")

    @Test fun duplicatingAClippingBaseLeavesTheClippedLayersOnIt() {
        val after = stack.duplicate("shape", "copy")!!
        assertEquals("shape", after.clipBaseOf("shade")!!.id)
        assertEquals(listOf("shape", "shade", "copy"), after.layers.map { it.id })
    }

    @Test fun draggingABaseAmongItsOwnClippedLayersDoesNotClipIt() {
        val two = LayerStack(listOf(LayerState("base", "Base"), LayerState("c1", "One", clip = true), LayerState("c2", "Two", clip = true)), "base")
        assertEquals(false, two.move("base", 1)["base"]!!.clip)
        val over = LayerStack(listOf(LayerState("sky", "Sky")) + two.layers, "base")
        assertEquals(false, over.move("base", 2)["base"]!!.clip)
    }

    @Test fun duplicatingAClippedLayerKeepsBothOnTheBase() {
        val after = stack.duplicate("shade", "copy")!!
        assertEquals("shape", after.clipBaseOf("copy")!!.id)
    }
}
