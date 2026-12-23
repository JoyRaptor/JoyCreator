package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * A big edit's changes to the lists of lines it touches. Each list is read once, not once per line: 5,000 lines recoloured
 * were 5,000 searches of a list of 5,000. A line that is gone refuses the whole edit.
 */
object LineListEdit {
    /** New recordings for lines, each in its own place in time. */
    fun replace(after: List<AddressedStroke>, listOf: (LineAddress) -> MutableList<StrokeRecord>) {
        for ((list, changes) in after.groupBy { Held(listOf(it.address)) }) {
            val new = changes.associateBy { it.address.recordId }
            var found = 0
            for (i in list.lines.indices) new[list.lines[i].id]?.let { list.lines[i] = it.record.copy(seq = list.lines[i].seq); found++ }
            require(found == new.size) { LineSplitApply.GONE }
        }
    }

    fun remove(ids: Collection<LineAddress>, listOf: (LineAddress) -> MutableList<StrokeRecord>) {
        for ((list, gone) in ids.groupBy { Held(listOf(it)) }) {
            val names = gone.mapTo(HashSet()) { it.recordId }
            val before = list.lines.size
            list.lines.removeAll { it.id in names }
            require(before - list.lines.size == names.size) { LineSplitApply.GONE }
        }
    }

    /** A list as itself: two lists that hold the same lines are two lists, and none is compared line by line. */
    private class Held(val lines: MutableList<StrokeRecord>) {
        override fun equals(other: Any?) = other is Held && other.lines === lines
        override fun hashCode() = System.identityHashCode(lines)
    }
}
