package cc.joycreator.joybrush.android.chrome

import android.content.Context
import cc.joycreator.joybrush.core.input.PenAction
import cc.joycreator.joybrush.core.input.PenButton
import cc.joycreator.joybrush.core.input.PenButtonMap

/**
 * W1-P030: what a tap of the S Pen's side button does, chosen under Joybot → Pen → Pen button, and remembered.
 * Eyedropper stays the default. The tricks: Undo, Redo, a palette knife switching between laying paint and scraping it
 * (your knife ⇄ the Scraper), and swapping the colour pair so the second colour loads into the brush.
 *
 * Only actions that really do something are offered (a dead choice is worse than a missing one), so the map's older
 * Previous / Next brush and Toggle the panels stay out of the list until they are wired.
 */
class PenButtonTricks(context: Context, private val host: Host) {
    interface Host {
        fun undo()
        fun redo()
        /** The brush in hand's id, or null. */
        fun brushId(): String?
        /** Every brush id the shelf can pick. */
        fun brushIds(): Set<String>
        fun chooseBrush(id: String)
        fun swapColours()
        fun say(words: String)
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The whole saved map (other buttons and unknown entries kept as they were). */
    var map: PenButtonMap = PenButtonMap.fromJson(prefs.getString(KEY, null) ?: "")
        private set

    /** The knife to go back to from the Scraper (the last one in hand). */
    private var lastKnife: String? = null

    val tapAction: PenAction get() = map.tapActionFor(BUTTON)

    /** Sets the side button's tap; saved at once. */
    fun setTap(action: PenAction) {
        val done = map.withTap(BUTTON, action)
        if (done is PenButtonMap.Assigned.Ok) {
            map = done.map
            prefs.edit().putString(KEY, map.toJson()).apply()
        }
    }

    /** Runs a tap the canvas handed over (the eyedropper is the canvas's own and never comes here). */
    fun run(action: PenAction) {
        when (action) {
            PenAction.UNDO -> host.undo()
            PenAction.REDO -> host.redo()
            PenAction.SWAP_COLOURS -> host.swapColours()
            PenAction.KNIFE_MODE -> {
                val now = host.brushId()
                if (now != null && now != SCRAPER && isKnife(now)) lastKnife = now
                when (val next = knifeTarget(now, lastKnife, host.brushIds())) {
                    null -> host.say("Pick up a palette knife first, then the pen button switches it between laying and scraping.")
                    else -> { host.chooseBrush(next); host.say(if (next == SCRAPER) "Scraping" else "Laying paint") }
                }
            }
            else -> Unit
        }
    }

    companion object {
        private const val PREFS = "joybrush_pen_buttons"
        private const val KEY = "penbuttons.json"
        val BUTTON = PenButton.bit(PenButton.BIT_STYLUS_PRIMARY)
        const val SCRAPER = "media:paste:Scraper"
        private const val KNIFE_PREFIX = "media:paste:Palette knife"
        private const val DEFAULT_KNIFE = "media:paste:Palette knife 2"

        /** The side button's tap choices, in the order shown. */
        val CHOICES: List<PenAction> = listOf(PenAction.EYEDROPPER, PenAction.UNDO, PenAction.REDO,
            PenAction.KNIFE_MODE, PenAction.SWAP_COLOURS, PenAction.NONE)

        fun isKnife(id: String) = id.startsWith(KNIFE_PREFIX)

        /**
         * Where the knife trick goes from [now]: a knife goes to the Scraper; the Scraper goes back to [lastKnife] (or
         * Palette knife 2); anything else is null (said in words). A target the shelf does not hold is null too.
         */
        fun knifeTarget(now: String?, lastKnife: String?, available: Set<String>): String? {
            val target = when {
                now == null -> null
                now == SCRAPER -> lastKnife?.takeIf { it in available } ?: DEFAULT_KNIFE
                isKnife(now) -> SCRAPER
                else -> null
            }
            return target?.takeIf { it in available }
        }
    }
}
