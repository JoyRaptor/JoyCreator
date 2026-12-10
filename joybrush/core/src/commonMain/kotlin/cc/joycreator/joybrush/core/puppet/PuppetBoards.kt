package cc.joycreator.joybrush.core.puppet

/**
 * W1-P026 character board: the drawing's other boards, each given a part to play in the character Avatar Studio makes.
 * A board is either a mouth shape (one of the room's sounds, [PuppetSlots.SOUNDS]) or a face button
 * ([PuppetSlots.BUTTON], an expression the room shows at the press of a button named for the board).
 *
 * Saved beside the pins (the same sidecar, `"boards"`), staged as extra PNGs listed in puppet.json's `"drawings"`.
 */
data class PuppetBoard(val boardId: String, val slot: String)

/** The boards given a part, in the order they were given one. Never holds a board twice or one sound on two boards. */
data class PuppetBoards(val list: List<PuppetBoard> = emptyList()) {
    fun of(boardId: String): PuppetBoard? = list.firstOrNull { it.boardId == boardId }
    val isEmpty: Boolean get() = list.isEmpty()
}

object PuppetSlots {
    /** An expression: the board becomes a look with its own button in Avatar Studio. */
    const val BUTTON = "button"

    /**
     * The Avatar room's mouth shapes, in its order: the app's `cc.joycreator.avatar.ui.SignalMap.SHAPES` (JoyBrush cannot
     * see the app; `tools/jvm-harness/JoyBrushDoorTest` fails if the two lists part). Never rename: saved files hold them.
     */
    val SOUNDS: List<String> = listOf("Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F", "L", "S", "D", "R", "Uh", "Smile", "Surprised")

    fun isSound(slot: String?): Boolean = slot != null && slot in SOUNDS

    fun isSlot(slot: String?): Boolean = slot == BUTTON || isSound(slot)
}

object PuppetBoardMath {
    /**
     * Give [boardId] the part [slot]; null takes its part away. A sound is on one board at most, so giving it here takes it
     * from any other board. A blank id or an unknown slot leaves the set unchanged.
     */
    fun assign(set: PuppetBoards, boardId: String, slot: String?): PuppetBoards {
        if (boardId.isBlank()) return set
        if (slot == null) return if (set.of(boardId) == null) set else PuppetBoards(set.list.filter { it.boardId != boardId })
        if (!PuppetSlots.isSlot(slot)) return set
        if (set.of(boardId)?.slot == slot) return set
        val kept = if (PuppetSlots.isSound(slot)) set.list.filter { it.slot != slot } else set.list
        val at = kept.indexOfFirst { it.boardId == boardId }
        val one = PuppetBoard(boardId, slot)
        return PuppetBoards(if (at < 0) kept + one else kept.toMutableList().also { it[at] = one })
    }

    /** Only the boards still in the drawing ([ids]). */
    fun keep(set: PuppetBoards, ids: Collection<String>): PuppetBoards =
        if (set.list.all { it.boardId in ids }) set else PuppetBoards(set.list.filter { it.boardId in ids })
}

/** One extra picture of the stage: its slot, the button's name (null for a sound), the file beside art.png and its board. */
data class StagedDrawing(val boardId: String, val slot: String, val name: String?, val file: String)

object PuppetStage {
    /**
     * What to stage for [set]: one picture per board still in the drawing ([names]: board id to its name). A sound is
     * `mouth-<sound>.png`; a button is `button-<n>.png`, named for its board (a blank name reads "Face <n>", a repeated one
     * gets " 2", " 3"), so the room never gets two buttons of one name.
     */
    fun plan(set: PuppetBoards, names: Map<String, String>): List<StagedDrawing> {
        val out = ArrayList<StagedDrawing>()
        val used = HashSet<String>()
        var buttons = 0
        for (b in set.list) {
            val boardName = names[b.boardId] ?: continue
            if (PuppetSlots.isSound(b.slot)) {
                out += StagedDrawing(b.boardId, b.slot, null, "mouth-${b.slot}.png")
                continue
            }
            buttons++
            val base = boardName.trim().ifEmpty { "Face $buttons" }
            var name = base
            var n = 2
            while (!used.add(name.lowercase())) name = "$base ${n++}"
            out += StagedDrawing(b.boardId, b.slot, name, "button-$buttons.png")
        }
        return out
    }
}
