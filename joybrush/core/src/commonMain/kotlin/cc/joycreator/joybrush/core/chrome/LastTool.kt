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

/**
 * JB-sel2: Select lent to the hand while a brought-in picture is placed. Once the picture is let go, the tool that was in
 * the hand comes back, so the next stroke paints. Asking for Select, or taking up any other tool, ends the loan. Pure.
 */
class LentSelect {
    private var kept: LastTool.Hand? = null

    /** Select is about to be put in the hand for a picture; [now] is what the hand holds. */
    fun lend(now: LastTool.Hand) { if (now.kind != LastTool.Kind.SELECT) kept = now }

    /** The person chose a tool themselves. */
    fun forget() { kept = null }

    /** The picture was let go: the tool to take up again, once; null when Select is the person's own choice. */
    fun back(): LastTool.Hand? = kept.also { kept = null }
}
