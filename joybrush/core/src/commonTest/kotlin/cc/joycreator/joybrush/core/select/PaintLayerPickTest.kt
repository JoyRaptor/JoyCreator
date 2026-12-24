package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import kotlin.test.Test
import kotlin.test.assertEquals

/** EVD-m: the layers a paint loop tries, in order. */
class PaintLayerPickTest {
    @Test
    fun theActiveLayerFirstThenTheOthersFromTheTopDown() {
        // bottom -> top: paper, photo a, photo b, photo c; photo a in the hand
        val stack = LayerStack(listOf(LayerState("paper", "Paper"), LayerState("a", "a"), LayerState("b", "b"), LayerState("c", "c")), "a")
        assertEquals(listOf("a", "c", "b", "paper"), PaintLayerPick.candidates(stack))
    }

    @Test
    fun hiddenAndLockedLayersAreLeftOutButTheActiveOneStaysFirst() {
        val stack = LayerStack(listOf(LayerState("paper", "Paper", locked = true), LayerState("a", "a", visible = false),
            LayerState("b", "b"), LayerState("c", "c", locked = true)), "c")
        assertEquals(listOf("c", "b"), PaintLayerPick.candidates(stack))
    }

    /** 12-23: a loop on a hidden layer picked up, moved and deleted paint nobody could see. */
    @Test
    fun theLayerInTheHandIsLeftOutWhileItIsHidden() {
        val stack = LayerStack(listOf(LayerState("a", "a", visible = false), LayerState("b", "b")), "a")
        assertEquals(listOf("b"), PaintLayerPick.candidates(stack))
        assertEquals(emptyList(), PaintLayerPick.candidates(LayerStack(listOf(LayerState("a", "a", visible = false)), "a")))
    }

    /** 12-24: a layer clipped to a hidden one shows nothing either, in the hand or not. */
    @Test
    fun aLayerClippedToAHiddenOneIsLeftOut() {
        val layers = listOf(LayerState("base", "Shape", visible = false), LayerState("over", "Shading", clip = true), LayerState("top", "Top"))
        assertEquals(listOf("top"), PaintLayerPick.candidates(LayerStack(layers, "top")))
        assertEquals(listOf("top"), PaintLayerPick.candidates(LayerStack(layers, "over")))
        assertEquals(listOf("over", "top", "base"), PaintLayerPick.candidates(LayerStack(layers.map { it.copy(visible = true) }, "over")))
        // Paint about to land there shows what hides it, and nothing else.
        assertEquals(listOf("base"), LayerStack(layers, "over").hiding("over").map { it.id })
        assertEquals(listOf("over", "base"), LayerStack(layers.map { it.copy(visible = false) }, "over").hiding("over").map { it.id })
        assertEquals(emptyList(), LayerStack(layers, "top").hiding("top"))
    }

    @Test
    fun oneLayerIsJustThatLayer() {
        assertEquals(listOf("layer-1"), PaintLayerPick.candidates(LayerStack.single()))
    }
}
