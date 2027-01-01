package cc.joycreator.joybrush.core.layers

import cc.joycreator.joybrush.core.doc.BlendMode

/** One layer as the stack knows it: everything about a layer except its pixels. */
data class LayerState(
    val id: String,
    val name: String,
    val opacity: Float = 1f,
    val visible: Boolean = true,
    val blend: BlendMode = BlendMode.NORMAL,
    /** It has a mask (JB-2.23). The mask's pixels live with the engine; the stack only says it is there. */
    val hasMask: Boolean = false,
    /** Clipped to the nearest unclipped layer below (JB-2.23). Never true of the bottom layer: see [LayerStack.normalized]. */
    val clip: Boolean = false,
    /** Locked (LAYER_OPS L1): its pixels, lines and mask can't change; its settings (opacity, blend, show) still can. */
    val locked: Boolean = false,
    /** GOTO-d: a text layer's words (null = plain paint). The pixels are the engine's; this is how to draw them again. */
    val text: cc.joycreator.joybrush.core.text.TextRecipe? = null,
    /** JB-maskselect: its mask hides where nothing was painted on it (made from a selection). Only ever true with [hasMask]. */
    val maskHides: Boolean = false,
)

/**
 * The layer stack, bottom → top, and which layer the brush paints on (JB-2.04, built by the Lead to the compact
 * thumbnail column of the approved JB-2.01 mockup). Immutable and pure: every operation returns a new stack, so the
 * screen, the engine's undo steps and the tests all speak about the same thing. A refused operation returns null or the
 * stack unchanged, never a half-made stack.
 *
 * The stack is never empty: there is always a layer to paint on.
 */
data class LayerStack(val layers: List<LayerState>, val activeId: String) {

    init {
        require(layers.isNotEmpty()) { "a stack always has a layer" }
        require(layers.map { it.id }.toSet().size == layers.size) { "layer ids are unique" }
        require(layers.any { it.id == activeId }) { "the active layer is in the stack" }
    }

    val active: LayerState get() = layers.first { it.id == activeId }
    val activeIndex: Int get() = indexOf(activeId)
    val size: Int get() = layers.size

    fun indexOf(id: String): Int = layers.indexOfFirst { it.id == id }
    operator fun get(id: String): LayerState? = layers.firstOrNull { it.id == id }

    /** Paint on [id]. An id not in the stack changes nothing. */
    fun select(id: String): LayerStack = if (this[id] == null) this else copy(activeId = id)

    /** A new empty layer directly ABOVE the active one (and what is clipped to it), and it becomes the active one (what every painting app does). */
    fun add(id: String, name: String = nextName()): LayerStack {
        require(this[id] == null) { "layer id $id is taken" }
        // Above the layers clipped to it too: between them the new, empty layer would become what they are clipped to, and
        // their paint would vanish.
        var at = activeIndex + 1
        while (at < layers.size && layers[at].clip) at++
        val list = layers.toMutableList()
        list.add(at, LayerState(id, name))
        return LayerStack(list, id)
    }

    /** A copy of [sourceId] (its settings; the engine copies its pixels) directly above it, active. Null if no such layer. */
    fun duplicate(sourceId: String, id: String): LayerStack? {
        require(this[id] == null) { "layer id $id is taken" }
        val src = this[sourceId] ?: return null
        val list = layers.toMutableList()
        var at = indexOf(sourceId) + 1
        // Past the layers clipped to it: between them the copy would become what they are clipped to.
        if (!src.clip) while (at < list.size && list[at].clip) at++
        list.add(at, src.copy(id = id, name = copyName(src.name)))
        return LayerStack(list, id)
    }

    /**
     * Without [id]. Refused (null) for the last layer: a drawing always has somewhere to paint. The layer below takes the
     * brush; with none below, the one that was above.
     */
    fun delete(id: String): LayerStack? {
        val i = indexOf(id)
        if (i < 0 || layers.size == 1) return null
        val list = layers.toMutableList()
        list.removeAt(i)
        val active = if (id != activeId) activeId else list[(i - 1).coerceAtLeast(0)].id
        return LayerStack(list, active).normalized()
    }

    /** [id] moved to position [toIndex] (0 = bottom), clamped. The active layer stays active. */
    /**
     * [id] at [toIndex]. Dropped between a clipped layer and what it is clipped to, it joins the clip (as [add] never puts a
     * new layer there): the clipped layer keeps its shape instead of taking the newcomer's.
     */
    fun move(id: String, toIndex: Int): LayerStack {
        val i = indexOf(id)
        if (i < 0) return this
        val list = layers.toMutableList()
        val item = list.removeAt(i)
        val at = toIndex.coerceIn(0, list.size)
        if (at == i) return this
        // A base dragged up among the layers clipped to it is not joining them: clipped to its own former child, it vanished.
        val intoOwn = !item.clip && at > i && (i until at).all { list[it].clip }
        list.add(at, if (at > 0 && !intoOwn && list.getOrNull(at)?.clip == true) item.copy(clip = true) else item)
        return copy(layers = list).normalized()
    }

    fun withOpacity(id: String, opacity: Float): LayerStack =
        update(id) { it.copy(opacity = if (opacity.isFinite()) opacity.coerceIn(0f, 1f) else it.opacity) }

    fun withBlend(id: String, blend: BlendMode): LayerStack = update(id) { it.copy(blend = blend) }
    fun withVisible(id: String, visible: Boolean): LayerStack = update(id) { it.copy(visible = visible) }

    /** With or without a mask; a new one shows everything, or [hides] everything until painted on. Removing one is the engine's to record (its pixels go into the undo step). */
    fun withMask(id: String, on: Boolean, hides: Boolean = false): LayerStack = update(id) { it.copy(hasMask = on, maskHides = on && hides) }

    /** Clipped or not. The bottom layer has nothing to clip to, so asking to clip it changes nothing. */
    fun withLocked(id: String, on: Boolean): LayerStack = update(id) { it.copy(locked = on) }
    /** GOTO-d: keeps [text] as the layer's words, or forgets them (null: Flatten text, a merge, a flatten). */
    fun withText(id: String, text: cc.joycreator.joybrush.core.text.TextRecipe?): LayerStack = update(id) { it.copy(text = text) }
    fun withClip(id: String, on: Boolean): LayerStack = if (on && indexOf(id) == 0) this else update(id) { it.copy(clip = on) }

    /**
     * The bottom layer is never clipped: a file with a clipped bottom layer is refused at open (DocOps.validate), so a
     * move or a delete that would leave one there unclips it instead of making a drawing that cannot be saved.
     */
    fun normalized(): LayerStack = if (layers.first().clip) copy(layers = listOf(layers.first().copy(clip = false)) + layers.drop(1)) else this

    /** The layer [id] is clipped to, or null when it is not clipped. */
    fun clipBaseOf(id: String): LayerState? {
        val i = indexOf(id)
        if (i < 0 || !layers[i].clip) return null
        return layers.take(i).lastOrNull { !it.clip }
    }

    /** The hidden layers that keep [id] from being seen: itself, and the one it is clipped to (a clipped layer draws nothing then). */
    fun hiding(id: String): List<LayerState> = listOfNotNull(this[id], clipBaseOf(id)).filter { !it.visible }

    /** Can [id] be seen ([hiding])? */
    fun shows(id: String): Boolean = this[id] != null && hiding(id).isEmpty()

    /**
     * What to tell the person when the change to [after] clipped a layer, or clipped it to another one: a sentence, or null
     * when every clip is as it was. [first] (the layer just moved) is the one named when several changed.
     */
    fun clipNews(after: LayerStack, first: String? = null): String? {
        val changed = after.layers.filter { a -> this[a.id] != null && after.clipBaseOf(a.id).let { it != null && it.id != clipBaseOf(a.id)?.id } }
        val a = changed.firstOrNull { it.id == first } ?: changed.firstOrNull() ?: return null
        return "\"${a.name}\" is clipped to \"${after.clipBaseOf(a.id)!!.name}\" now: it shows only where that has paint."
    }

    /** True when a layer clipped in this stack is not clipped in [after]: a move or delete left the bottom layer nothing to clip to. */
    fun lostClipIn(after: LayerStack): Boolean = layers.any { b -> b.clip && after[b.id]?.clip == false }

    /** A new name, trimmed; a blank one keeps the old name (a layer with no name cannot be found in a list). */
    fun rename(id: String, name: String): LayerStack {
        val clean = name.trim().take(MAX_NAME)
        return if (clean.isEmpty()) this else update(id) { it.copy(name = clean) }
    }

    /**
     * [target] with every layer this stack also has keeping ITS visibility — what undo applies: hiding a layer changes no
     * pixel and is not an undo step (JB-2.04 Decision 7), so undoing an opacity change must not bring a hidden layer back.
     * The active layer stays where it is when it survives; otherwise it is [target]'s.
     */
    fun restoring(target: LayerStack): LayerStack {
        val list = target.layers.map { t -> this[t.id]?.let { t.copy(visible = it.visible) } ?: t }
        val active = if (list.any { it.id == activeId }) activeId else target.activeId
        return LayerStack(list, active)
    }

    /**
     * The change [before] -> [after], made on THIS stack instead: the screen works a change out from the stack it last heard
     * of, and an undo, a delete or a merge still on its way may have changed the real one since. Layers that came or went
     * meanwhile stay as they are here; only what the change itself touched is changed. Null when nothing is left of it (or
     * it would leave no layer). The answer is the step to record: what undo goes back to, and what it becomes.
     */
    fun replay(before: LayerStack, after: LayerStack): Pair<LayerStack, LayerStack>? {
        if (this == before) return if (before == after) null else before to after
        val was = before.layers.associateBy { it.id }
        val will = after.layers.associateBy { it.id }
        fun <T> field(b: T, a: T, now: T, undo: Boolean): T = if (b == a) now else if (undo) b else a
        fun changed(n: LayerState, undo: Boolean): LayerState {
            val b = was[n.id] ?: return n
            val a = will[n.id] ?: return n
            return n.copy(
                name = field(b.name, a.name, n.name, undo), opacity = field(b.opacity, a.opacity, n.opacity, undo),
                visible = field(b.visible, a.visible, n.visible, undo), blend = field(b.blend, a.blend, n.blend, undo),
                hasMask = field(b.hasMask, a.hasMask, n.hasMask, undo), clip = field(b.clip, a.clip, n.clip, undo),
                locked = field(b.locked, a.locked, n.locked, undo), text = field(b.text, a.text, n.text, undo),
                maskHides = field(b.maskHides, a.maskHides, n.maskHides, undo))
        }
        val from = copy(layers = layers.map { changed(it, undo = true) },
            activeId = if (this[before.activeId] != null) before.activeId else activeId)
        val next = ArrayList<LayerState>()
        for (n in layers) if (n.id in will || n.id !in was) next.add(changed(n, undo = false))
        // Moved: the layers both know take [after]'s order, in the places they hold here.
        val common = before.layers.map { it.id }.filter { it in will }
        val order = after.layers.map { it.id }.filter { it in was }
        if (common != order) {
            val here = next.associateBy { it.id }
            val sorted = order.mapNotNull { here[it] }.iterator()
            for (i in next.indices) if (next[i].id in was) next[i] = sorted.next()
        }
        // Added: right above the layer it was put above.
        for ((i, a) in after.layers.withIndex()) if (a.id !in was && next.none { it.id == a.id }) {
            val below = after.layers.take(i).lastOrNull { b -> next.any { it.id == b.id } }
            next.add(if (below == null) 0 else next.indexOfFirst { it.id == below.id } + 1, a)
        }
        if (next.isEmpty()) return null
        val ids = next.map { it.id }
        val active = listOf(after.activeId, activeId).firstOrNull { it in ids } ?: ids.last()
        val to = LayerStack(next, active).normalized()
        return if (from.layers == to.layers) null else from to to
    }

    /** "Layer N", one more than the highest N already used, so names never repeat as layers come and go. */
    fun nextName(): String {
        val n = layers.mapNotNull { NAME.matchEntire(it.name)?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "Layer ${n + 1}"
    }

    /** An id not in the stack: "layer-N". */
    fun freshId(): String {
        var n = layers.size + 1
        while (this["layer-$n"] != null) n++
        return "layer-$n"
    }

    private fun update(id: String, f: (LayerState) -> LayerState): LayerStack =
        copy(layers = layers.map { if (it.id == id) f(it) else it })

    companion object {
        const val MAX_NAME = 40

        /** What the person is told when [normalized] unclips a layer for them. */
        const val UNCLIPPED = "Unclipped: there's nothing below to clip to."
        private val NAME = Regex("Layer (\\d+)")

        /** "Hair" → "Hair copy", "Hair copy" → "Hair copy 2", "Hair copy 2" → "Hair copy 3". */
        fun copyName(name: String): String {
            val m = Regex("^(.*) copy(?: (\\d+))?$").matchEntire(name)
            return if (m == null) "$name copy".take(MAX_NAME)
            else "${m.groupValues[1]} copy ${(m.groupValues[2].toIntOrNull() ?: 1) + 1}".take(MAX_NAME)
        }

        /** A new drawing: one layer. */
        fun single(id: String = "layer-1", name: String = "Layer 1"): LayerStack = LayerStack(listOf(LayerState(id, name)), id)
    }
}
