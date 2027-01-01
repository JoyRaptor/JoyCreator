package cc.joycreator.joybrush.core.paint

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import cc.joycreator.joybrush.core.media.MediaStores

/**
 * What one press of Undo takes back, in a few words: "3 lines on Sky", "opacity of Hair", "new paper". Read from what the
 * steps changed, so every way of drawing has a name without the tools naming anything. Null when that says too little: a
 * wrong name is worse than none.
 */
object StepWords {

    /** The words for [steps], oldest first (several when one press takes a group). [layerName]: a layer's name now. */
    fun of(steps: List<UndoLog.Step<*>>, layerName: (String) -> String?): String? {
        val before = steps.firstNotNullOfOrNull { it.stackBefore }
        val after = steps.asReversed().firstNotNullOfOrNull { it.stackAfter }
        val name = { id: String -> after?.get(id)?.name ?: before?.get(id)?.name ?: layerName(id) }
        return boards(steps) ?: layers(before, after) ?: paper(steps) ?: paint(steps, name)
    }

    private fun boards(steps: List<UndoLog.Step<*>>): String? {
        // which frame is looked at is no change of the person's
        val before = steps.firstNotNullOfOrNull { it.documentBefore }?.boards?.map { it.copy(currentFrameId = null) } ?: return null
        val after = steps.asReversed().firstNotNullOfOrNull { it.documentAfter }?.boards?.map { it.copy(currentFrameId = null) } ?: return null
        if (before == after) return null
        val was = before.associateBy { it.id }
        val now = after.associateBy { it.id }
        val made = after.filter { it.id !in was }
        val gone = before.filter { it.id !in now }
        if (made.isNotEmpty() && gone.isEmpty()) return some("new board", made.map { it.name })
        if (gone.isNotEmpty() && made.isEmpty()) return some("deleted board", gone.map { it.name })
        val b = after.filter { was[it.id] != it }.singleOrNull()?.takeIf { made.isEmpty() } ?: return "a change to the boards"
        return board(was.getValue(b.id), b)
    }

    private fun board(a: Board, b: Board): String = when (b) {
        a.copy(name = b.name) -> "new name for board ${b.name}"
        a.copy(rect = b.rect) -> if (a.rect.w == b.rect.w && a.rect.h == b.rect.h) "moved board ${b.name}" else "new size for board ${b.name}"
        a.copy(frames = b.frames) -> {
            val was = a.frames.map { it.id }
            val now = b.frames.map { it.id }
            when {
                now.size > was.size -> count(now.size - was.size, "new frame") + " in ${b.name}"
                now.size < was.size -> count(was.size - now.size, "deleted frame") + " in ${b.name}"
                was != now -> "new frame order in ${b.name}"
                else -> "frame timing in ${b.name}"
            }
        }
        a.copy(doc = b.doc) -> "the page on board ${b.name}"
        else -> "a change to board ${b.name}"
    }

    private fun layers(before: LayerStack?, after: LayerStack?): String? {
        if (before == null || after == null) return null
        val made = after.layers.filter { before[it.id] == null }
        val gone = before.layers.filter { after[it.id] == null }
        if (made.isNotEmpty() && gone.isEmpty()) return some("new layer", made.map { it.name })
        // a merge leaves by the same door as a delete
        if (gone.isNotEmpty() && made.isEmpty()) return some("deleted or merged layer", gone.map { it.name })
        if (made.isNotEmpty()) return "a change to the layers"
        val other = after.layers.filter { before[it.id] != it }
        if (other.size > 1) return "a change to ${other.size} layers"
        val b = other.singleOrNull() ?: return if (before.layers != after.layers) "new layer order" else null
        return layer(before[b.id]!!, b)
    }

    private fun layer(a: LayerState, b: LayerState): String = when (b) {
        a.copy(name = b.name) -> "new name for layer ${b.name}"
        a.copy(opacity = b.opacity) -> "opacity of ${b.name}"
        a.copy(blend = b.blend) -> "blending of ${b.name}"
        a.copy(visible = b.visible) -> if (b.visible) "showing ${b.name}" else "hiding ${b.name}"
        a.copy(locked = b.locked) -> if (b.locked) "locking ${b.name}" else "unlocking ${b.name}"
        a.copy(clip = b.clip) -> if (b.clip) "clipping ${b.name}" else "unclipping ${b.name}"
        a.copy(hasMask = b.hasMask, maskHides = b.maskHides) -> if (b.hasMask) "new mask on ${b.name}" else "deleted mask of ${b.name}"
        a.copy(text = b.text), a.copy(text = b.text, name = b.name) -> "the words on ${b.name}"
        else -> "a change to layer ${b.name}"
    }

    private fun paper(steps: List<UndoLog.Step<*>>): String? {
        val before = steps.firstNotNullOfOrNull { it.paperBefore }
        val after = steps.asReversed().firstNotNullOfOrNull { it.paperAfter }
        return if (before != null && after != null && before != after) "new paper" else null
    }

    private fun paint(steps: List<UndoLog.Step<*>>, name: (String) -> String?): String? {
        val touched = LinkedHashSet<String>()
        // a line over several steps of one press: whether it was there before the first, and is after the last
        val lines = LinkedHashMap<Triple<String, String?, String>, Pair<Boolean, Boolean>>()
        for (s in steps) {
            for (c in s.lines) {
                touched += c.layerId
                val key = Triple(c.layerId, c.celId, c.id)
                lines[key] = Pair(lines[key]?.first ?: (c.before != null), c.after != null)
            }
            s.changes.mapTo(touched) { MediaStores.parse(it.layerId)?.first ?: it.layerId }
            s.slabs.mapTo(touched) { it.layerId }
        }
        val made = lines.values.count { !it.first && it.second }
        val gone = lines.values.count { it.first && !it.second }
        val changed = lines.values.count { it.first && it.second }
        val what = when {
            made > 0 && gone + changed == 0 -> count(made, "line")
            gone > 0 && made + changed == 0 -> count(gone, "deleted line")
            changed > 0 && made + gone == 0 -> if (changed == 1) "a change to a line" else "a change to $changed lines"
            made + gone + changed > 0 -> "a change to the lines"
            touched.isNotEmpty() -> "painting"
            steps.any { it.sheet != null } -> return "watercolour"
            else -> return null
        }
        if (touched.size > 1) return "$what on ${touched.size} layers"
        val id = touched.first()
        name(id)?.let { return "$what on $it" }
        // a mask is kept under its layer's id with an ending of its own
        val of = id.substringBeforeLast('#', "").takeIf { it.isNotEmpty() }?.let(name) ?: return what
        return "$what on the mask of $of"
    }

    private fun count(n: Int, one: String) = if (n == 1) one else "$n ${one}s"

    private fun some(what: String, names: List<String>) = if (names.size == 1) "$what ${names[0]}" else count(names.size, what)
}
