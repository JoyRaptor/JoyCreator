package cc.joycreator.joybrush.androidkit.lines

import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord

/**
 * How a [LineEdit.Split] changes a plane's line list, kept apart from the engine so it is tested on a plain JVM
 * (the engine's tile work needs GL). [GlPaintEngine.editLines] calls this for a Split and for nothing else; the other
 * edit kinds keep their own code untouched.
 *
 * A shortened line keeps its place: same id, same seq (time order is the only order, and a seq belongs to one thing,
 * LineRules D1), so nothing above or below it changes. An erased line leaves its list. A line that is gone already
 * refuses the whole edit, in the same words the other kinds use.
 */
object LineSplitApply {
    const val GONE = "That line is gone (undone or deleted)"

    fun apply(edit: LineEdit.Split, listOf: (LineAddress) -> MutableList<StrokeRecord>) {
        LineListEdit.replace(edit.after, listOf)
        LineListEdit.remove(edit.removed, listOf)
    }
}
