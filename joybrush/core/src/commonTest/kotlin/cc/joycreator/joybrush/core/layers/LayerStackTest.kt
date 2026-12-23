package cc.joycreator.joybrush.core.layers

import cc.joycreator.joybrush.core.doc.BlendMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JB-2.04's pure half, as the Lead built it for the thumbnail column: the stack, the names, the budget. */
class LayerStackTest {

    private fun ids(s: LayerStack) = s.layers.map { it.id }

    /** Bottom → top: a, b, c; b active. */
    private val abc = LayerStack(listOf(LayerState("a", "A"), LayerState("b", "B"), LayerState("c", "C")), "b")

    @Test
    fun aNewLayerGoesDirectlyAboveTheActiveOneAndTakesTheBrush() {
        val s = abc.add("d", "D")
        assertEquals(listOf("a", "b", "d", "c"), ids(s))
        assertEquals("d", s.activeId)
        assertFailsWith<IllegalArgumentException> { abc.add("a") }
    }

    @Test
    fun namesCountUpAndNeverRepeat() {
        val one = LayerStack.single()
        assertEquals("Layer 2", one.nextName())
        val three = one.add("x").add("y")
        assertEquals(listOf("Layer 1", "Layer 2", "Layer 3"), three.layers.map { it.name })
        // Deleting Layer 2 does not hand its name out again.
        assertEquals("Layer 4", three.delete("x")!!.nextName())
        assertEquals("layer-4", three.freshId())
    }

    @Test
    fun aDuplicateSitsAboveItsSourceWithItsSettingsAndACopyName() {
        val src = abc.withOpacity("a", 0.4f).withBlend("a", BlendMode.MULTIPLY)
        val s = src.duplicate("a", "a2")!!
        assertEquals(listOf("a", "a2", "b", "c"), ids(s))
        assertEquals(LayerState("a2", "A copy", 0.4f, true, BlendMode.MULTIPLY), s["a2"])
        assertEquals("a2", s.activeId)
        assertNull(abc.duplicate("nope", "z"))
        assertEquals("Hair copy", LayerStack.copyName("Hair"))
        assertEquals("Hair copy 2", LayerStack.copyName("Hair copy"))
        assertEquals("Hair copy 3", LayerStack.copyName("Hair copy 2"))
    }

    @Test
    fun theLastLayerCannotBeDeletedAndTheBrushGoesToTheLayerBelow() {
        assertNull(LayerStack.single().delete("layer-1"))
        assertEquals("a", abc.delete("b")!!.activeId)
        // The bottom layer active and deleted: the one that was above it.
        assertEquals("b", abc.select("a").delete("a")!!.activeId)
        // Deleting another layer leaves the brush where it is.
        assertEquals("b", abc.delete("c")!!.activeId)
        assertNull(abc.delete("nope"))
    }

    @Test
    fun movingIsClampedAndKeepsTheBrush() {
        assertEquals(listOf("b", "c", "a"), ids(abc.move("a", 99)))
        assertEquals(listOf("c", "a", "b"), ids(abc.move("c", -5)))
        assertEquals("b", abc.move("b", 0).activeId)
        assertEquals(abc, abc.move("nope", 0))
    }

    @Test
    fun settingsAreClampedAndABlankNameIsRefused() {
        assertEquals(0f, abc.withOpacity("a", -1f)["a"]!!.opacity)
        assertEquals(1f, abc.withOpacity("a", 7f)["a"]!!.opacity)
        assertEquals(1f, abc.withOpacity("a", Float.NaN)["a"]!!.opacity)
        assertEquals("Sky", abc.rename("a", "  Sky ")["a"]!!.name)
        assertEquals("A", abc.rename("a", "   ")["a"]!!.name)
        assertEquals(LayerStack.MAX_NAME, abc.rename("a", "x".repeat(200))["a"]!!.name.length)
        assertEquals(abc, abc.select("nope"))
    }

    @Test
    fun undoingAStackChangeKeepsTheLayersAsTheyAreShownOrHidden() {
        // Before: b at 100%. The person set it to 30%, then hid c. Undoing the opacity must not bring c back.
        val before = abc
        val now = abc.withOpacity("b", 0.3f).withVisible("c", false)
        val undone = now.restoring(before)
        assertEquals(1f, undone["b"]!!.opacity)
        assertEquals(false, undone["c"]!!.visible)
        // A layer the target has and "now" does not (undoing a delete) comes back as the target had it.
        val deleted = abc.delete("c")!!
        assertEquals(true, deleted.restoring(abc)["c"]!!.visible)
        // The brush stays put when its layer survives, and follows the target when it does not.
        assertEquals("b", abc.select("b").restoring(abc.select("a")).activeId)
        assertEquals("d", abc.restoring(LayerStack(listOf(LayerState("d", "D")), "d")).activeId)
    }

    @Test
    fun aStackIsNeverEmptyAndItsIdsAreUnique() {
        assertFailsWith<IllegalArgumentException> { LayerStack(emptyList(), "a") }
        assertFailsWith<IllegalArgumentException> { LayerStack(listOf(LayerState("a", "A"), LayerState("a", "B")), "a") }
        assertFailsWith<IllegalArgumentException> { LayerStack(listOf(LayerState("a", "A")), "z") }
    }

    @Test
    fun everyBlendModeIsInThePickerExactlyOnceAndHasANameAndAShortName() {
        assertEquals(BlendMode.entries.toSet(), BlendNames.ORDER.toSet())
        assertEquals(BlendMode.entries.size, BlendNames.ORDER.size)
        for (m in BlendMode.entries) {
            assertTrue(BlendNames.name(m).isNotBlank())
            assertTrue(BlendNames.short(m).length <= 5, "${m.name} short name too long")
        }
        assertEquals("", BlendNames.short(BlendMode.NORMAL))
        assertEquals("Colour dodge", BlendNames.name(BlendMode.COLOR_DODGE))
    }

    @Test
    fun theBudgetOnANote9IsThirtyTwoLayers() {
        // 6 GiB × 6% = 386,547,056 B; a 1080 × 2220 page is 5 × 9 = 45 tiles × 262,144 B = 11,796,480 B; → 32.77 → 32.
        assertEquals(32, LayerBudget.maxLayers(6L shl 30, 1080, 2220))
    }

    @Test
    fun theBudgetIsClampedAndNeverBreaksOnNonsense() {
        assertEquals(LayerBudget.MIN, LayerBudget.maxLayers(0L, 1080, 2220))
        assertEquals(LayerBudget.MIN, LayerBudget.maxLayers(-5L, 1080, 2220))
        assertEquals(LayerBudget.MIN, LayerBudget.maxLayers(6L shl 30, 0, 2220))
        assertEquals(LayerBudget.MIN, LayerBudget.maxLayers(1L shl 20, 4096, 4096))
        assertEquals(LayerBudget.MAX, LayerBudget.maxLayers(64L shl 30, 256, 256))
        // More memory never means fewer layers; a bigger page never means more.
        assertTrue(LayerBudget.maxLayers(8L shl 30, 1080, 2220) >= LayerBudget.maxLayers(6L shl 30, 1080, 2220))
        assertTrue(LayerBudget.maxLayers(6L shl 30, 2560, 1600) <= LayerBudget.maxLayers(6L shl 30, 1080, 2220))
    }

    // ── masks and clipping (JB-2.23) ──

    @Test
    fun theBottomLayerCannotBeClippedAndNeverEndsUpClipped() {
        assertEquals(false, abc.withClip("a", true)["a"]!!.clip, "nothing below the bottom layer to clip to")
        val clippedB = abc.withClip("b", true)
        assertEquals(true, clippedB["b"]!!.clip)
        // Moving the clipped layer to the bottom unclips it: a clipped bottom layer is a file that cannot be saved.
        assertEquals(false, clippedB.move("b", 0)["b"]!!.clip)
        // Deleting what was under it does the same.
        assertEquals(false, clippedB.delete("a")!!["b"]!!.clip)
    }

    @Test
    fun aMaskIsAFlagOnTheStackAndADuplicateKeepsIt() {
        val masked = abc.withMask("a", true)
        assertEquals(true, masked["a"]!!.hasMask)
        assertEquals(true, masked.duplicate("a", "a2")!!["a2"]!!.hasMask)
        assertEquals(false, masked.withMask("a", false)["a"]!!.hasMask)
    }

    // Just-works sweep: a move or delete that leaves a clipped layer at the bottom unclips it, and the screen says so.
    @Test fun aClippedLayerThatBecomesTheBottomIsUnclippedAndTheStackCanTellTheScreen() {
        val stack = LayerStack(listOf(LayerState("a", "A"), LayerState("b", "B", clip = true)), "b")
        val moved = stack.move("b", 0)
        assertFalse(moved.layers.first().clip)
        assertTrue(stack.lostClipIn(moved))
        val deleted = assertNotNull(stack.delete("a"))
        assertFalse(deleted["b"]!!.clip)
        assertTrue(stack.lostClipIn(deleted))
        assertEquals("Unclipped: there's nothing below to clip to.", LayerStack.UNCLIPPED)
    }

    // JBL-15: dropped between a clipped layer and what it is clipped to, a layer joins the clip (as a new layer already never
    // comes between them): the clipped one keeps showing where it did, not where the newcomer has paint.
    @Test fun aLayerDroppedInsideAClipJoinsItAndTheOthersKeepTheirShape() {
        val s = LayerStack(listOf(LayerState("shape", "Shape"), LayerState("shade", "Shade", clip = true), LayerState("sky", "Sky")), "sky")
        val moved = s.move("sky", 1)
        assertEquals(listOf("shape", "sky", "shade"), moved.layers.map { it.id })
        assertEquals(listOf(false, true, true), moved.layers.map { it.clip })
        assertEquals(false, s.move("sky", 0)["sky"]!!.clip, "under the shape it is not in the clip")
        assertEquals(s, s.move("sky", 2))
        // The shape itself, let go where it was, stays the shape.
        assertEquals(s, s.move("shape", 0))
    }

    @Test fun nothingIsSaidWhenNoClipWasLost() {
        val stack = LayerStack(listOf(LayerState("a", "A"), LayerState("b", "B", clip = true), LayerState("c", "C")), "b")
        assertFalse(stack.lostClipIn(stack.move("c", 0)))                 // b is still above something
        assertFalse(stack.lostClipIn(stack.rename("a", "Base")))
        assertFalse(LayerStack.single().lostClipIn(LayerStack.single()))
    }

    @Test fun lockingIsALayerSettingThatTravelsWithItsCopy() {
        val locked = abc.withLocked("a", true)
        assertTrue(locked["a"]!!.locked)
        assertFalse(locked["b"]!!.locked)
        assertFalse(locked.withLocked("a", false)["a"]!!.locked)
        assertEquals(abc, abc.withLocked("a", false), "unlocking an unlocked layer changes nothing")
    }

    @Test
    fun aNewLayerNeverComesBetweenAClippedLayerAndWhatItIsClippedTo() {
        val clipped = LayerStack(listOf(LayerState("shape", "Shape"), LayerState("colour", "Colour", clip = true), LayerState("top", "Top")), "shape")
        assertEquals(listOf("shape", "colour", "n", "top"), clipped.add("n").layers.map { it.id })
        assertEquals("n", clipped.add("n").activeId)
        assertEquals(listOf("shape", "colour", "n", "top"), clipped.select("colour").add("n").layers.map { it.id })
    }

    @Test
    fun aChangeWorkedOutFromAnOlderStackIsMadeOnTheOneThatIsThere() {
        assertEquals(abc to abc.rename("b", "Hair"), abc.replay(abc, abc.rename("b", "Hair")), "nothing else changed: as given")
        // An undo brought x back meanwhile: a new layer keeps it, and lands above the one it was put above.
        val now = LayerStack(abc.layers.take(2) + LayerState("x", "X") + abc.layers.drop(2), abc.activeId)
        val added = abc.select("a").let { now.replay(it, it.add("n")) }!!
        assertEquals(listOf("a", "n", "b", "x", "c"), added.second.layers.map { it.id })
        assertEquals("n", added.second.activeId)
        assertEquals(now.layers, added.first.layers, "and undo goes back to all four")
        // A layer that went meanwhile does not come back, and a change of only that layer is no change.
        val less = LayerStack(abc.layers.filter { it.id != "b" }, "a")
        assertEquals(null, less.replay(abc, abc.rename("b", "Hair")))
        assertEquals(null, less.replay(abc, abc.delete("b")!!))
        assertEquals(listOf("a", "c"), less.replay(abc, abc.withBlend("c", BlendMode.MULTIPLY))!!.second.layers.map { it.id })
        // Only what the change touched: an opacity set meanwhile is not put back by a new name.
        val faded = abc.withOpacity("b", .5f)
        assertEquals(.5f, faded.replay(abc, abc.rename("b", "Hair"))!!.second["b"]!!.opacity)
        assertEquals(1f, faded.replay(abc, abc.withOpacity("b", .3f))!!.first["b"]!!.opacity, "a slider's undo goes to where the finger went down")
        // Moved, with a layer the mover did not know of: it stays where it is.
        assertEquals(listOf("c", "a", "x", "b"), now.replay(abc, abc.move("c", 0))!!.second.layers.map { it.id })
        // The last layer stays.
        assertEquals(null, LayerStack.single("a").replay(abc, abc.delete("a")!!))
    }
}
