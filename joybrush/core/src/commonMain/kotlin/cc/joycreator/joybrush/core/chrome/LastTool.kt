package cc.joycreator.joybrush.core.chrome

/**
 * JB-FINGERS "Last tool": the brush or tool used before the one in the hand, so one gesture goes back to it and the same
 * again returns, as going between a pencil and an eraser wants.
 *
 * It counts what was USED, not what was tried: the screen calls [used] when a stroke or a touch of a tool lands, so picking
 * five brushes in the drawer and painting with the last still remembers the one painted with before them. Pure.
 */
class LastTool {
    /** Select, the bucket and clone are tools of the hand; every brush is one of its own. */
    enum class Kind { BRUSH, SELECT, FILL, CLONE }

    data class Hand(val kind: Kind, val slot: ToolSlot? = null, val state: SlotState? = null) {
        /** The same tool, whatever its size is now. */
        fun same(o: Hand) = kind == o.kind && slot == o.slot && state?.brushId == o.state?.brushId
    }

    private var current: Hand? = null
    private var before: Hand? = null

    fun used(now: Hand) {
        val c = current
        if (c != null && !c.same(now)) before = c
        current = now
    }

    /** The tool to take up from [now], or null when nothing else was used yet. */
    fun back(now: Hand): Hand? { used(now); return before }
}
