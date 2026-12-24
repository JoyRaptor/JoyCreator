package cc.joycreator.joybrush.androidkit.gl.media

/**
 * JB-2.11c: which of the atlas's tiles are read back from the layer when a step or a stroke is taken back.
 *
 * All of them were, whatever had changed: about 40 tiles on the Note 9, each cleared, filled from its stores and its paper
 * baked again. A shape held in pencil or oil takes its stroke back for every drawing of it, so that was most of the wait.
 * With no water about, a tile the taken-back paint never reached already holds what its stores hold, so only the ones that
 * changed are read. With water (running, asleep, parked, or owed to the stores) every tile still is, as before: it stops
 * everywhere at once, and what the stores hold is then the only whole state.
 */
internal object MediaRestore {
    /** CHANGED in the app. Bench (`jb_restore`): ALL is the old way; CHECK compares the two; NONE_CHECK is the check's control. */
    enum class Mode { CHANGED, ALL, CHECK, NONE_CHECK }

    @Volatile var mode = Mode.CHANGED

    /** Bench: tiles compared by CHECK, and how many of them were not what a full read gives. GL thread. */
    var checked = 0
    var wrong = 0

    /** The tiles of [held] to read again: [changed] by the step, or [unwritten] (painted since the last write), or all. */
    fun tiles(held: Collection<Long>, changed: Set<Long>, unwritten: Set<Long>, water: Boolean, mode: Mode = this.mode): List<Long> = when {
        water || mode == Mode.ALL -> held.toList()
        mode == Mode.NONE_CHECK -> emptyList()
        else -> held.filter { it in changed || it in unwritten }
    }
}
