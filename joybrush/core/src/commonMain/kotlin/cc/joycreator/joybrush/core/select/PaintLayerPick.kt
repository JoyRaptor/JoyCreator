package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.layers.LayerStack

/**
 * EVD-m (collage, 12-17 re-run): a loop round paint that is on another layer than the one in the hand. Each brought-in
 * picture is a layer of its own, so "no paint inside that selection on this layer" stopped every collage move. The
 * layers a paint selection tries, in order: the active layer first (what it always did), then every other layer from
 * the top down, as the eye sees them. Layers that cannot be seen ([LayerStack.shows]: nothing to loop round) and locked
 * ones (their paint can't move) are left out; the layer in the hand too when it is hidden (12-23: Delete took paint nobody could see), so the
 * list can be empty.
 */
object PaintLayerPick {
    /** DAY-8: the layers whose paint moves together, bottom to top: every one that can be seen and is not locked. */
    fun everywhere(stack: LayerStack): List<String> = stack.layers.filter { stack.shows(it.id) && !it.locked }.map { it.id }

    fun candidates(stack: LayerStack): List<String> {
        val out = ArrayList<String>(stack.size)
        if (stack.shows(stack.activeId)) out += stack.activeId
        for (l in stack.layers.asReversed()) if (l.id != stack.activeId && stack.shows(l.id) && !l.locked) out += l.id
        return out
    }
}
