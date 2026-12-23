package cc.joycreator.joybrush.core.input

/**
 * Things the S Pen's side button and its Bluetooth remote button can do (JB W1-P030, W1-P031). A name is saved in
 * settings, so this list is APPEND-ONLY.
 */
enum class PenTrick(val label: String) {
    NONE("Off"),
    KNIFE_FLIP("Flip the knife between laying and scraping"),
    NEXT_COLOUR("Swap to your previous colour"),
    UNDO("Undo"),
    PLAY_PAUSE("Play or pause the animation"),
    ONION("Show or hide onion skin"),
    SELECT("Select"),
    NUDGE("Nudge"),
    LAST_TOOL("Last tool"),
}

/** The places a trick can be assigned. [SIDE_HELD] is what a stroke is while the button is down; the others are presses. */
enum class PenSlot(val label: String, val options: List<PenTrick>) {
    SIDE_HELD("Side button, held while you draw", listOf(PenTrick.SELECT, PenTrick.NUDGE, PenTrick.NONE)),
    SIDE_PRESS("Side button, one press", listOf(PenTrick.NONE, PenTrick.LAST_TOOL, PenTrick.KNIFE_FLIP, PenTrick.NEXT_COLOUR, PenTrick.UNDO)),
    SIDE_DOUBLE("Side button, two quick presses", listOf(PenTrick.NONE, PenTrick.LAST_TOOL, PenTrick.NEXT_COLOUR, PenTrick.KNIFE_FLIP, PenTrick.UNDO)),
    REMOTE_PRESS("Remote button, one press", listOf(PenTrick.NONE, PenTrick.UNDO, PenTrick.PLAY_PAUSE, PenTrick.ONION)),
    REMOTE_HOLD("Remote button, held", listOf(PenTrick.NONE, PenTrick.PLAY_PAUSE, PenTrick.ONION, PenTrick.UNDO)),
    REMOTE_DOUBLE("Remote button, two quick presses", listOf(PenTrick.NONE, PenTrick.ONION, PenTrick.PLAY_PAUSE, PenTrick.UNDO)),
}

/**
 * What each slot does. Defaults: held, the side button selects; one press flips a knife; the remote button undoes, everything else is off.
 * Saved as names; anything unreadable falls back to the default for that slot (never an error).
 */
data class PenTricksSettings(val slots: Map<PenSlot, PenTrick> = DEFAULTS) {

    fun of(slot: PenSlot): PenTrick = slots[slot] ?: DEFAULTS.getValue(slot)

    /** The next choice for [slot], going round its list; used by the settings row. */
    fun cycled(slot: PenSlot): PenTricksSettings {
        val opts = slot.options
        val next = opts[(opts.indexOf(of(slot)) + 1).mod(opts.size)]
        return copy(slots = slots + (slot to next))
    }

    fun encode(): String = PenSlot.entries.joinToString(",") { "${it.name}=${of(it).name}" }

    companion object {
        val DEFAULTS: Map<PenSlot, PenTrick> = mapOf(
            PenSlot.SIDE_HELD to PenTrick.SELECT,
            PenSlot.SIDE_PRESS to PenTrick.KNIFE_FLIP,
            PenSlot.SIDE_DOUBLE to PenTrick.NONE,
            PenSlot.REMOTE_PRESS to PenTrick.UNDO,
            PenSlot.REMOTE_HOLD to PenTrick.NONE,
            PenSlot.REMOTE_DOUBLE to PenTrick.NONE,
        )

        fun decode(text: String?): PenTricksSettings {
            if (text.isNullOrBlank()) return PenTricksSettings()
            val out = HashMap(DEFAULTS)
            for (part in text.split(',')) {
                val kv = part.split('=')
                if (kv.size != 2) continue
                val slot = PenSlot.entries.firstOrNull { it.name == kv[0].trim() } ?: continue
                val trick = PenTrick.entries.firstOrNull { it.name == kv[1].trim() } ?: continue
                if (trick in slot.options) out[slot] = trick
            }
            return PenTricksSettings(out)
        }
    }
}
