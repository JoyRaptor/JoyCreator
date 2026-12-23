package cc.joycreator.joybrush.core.input

/**
 * JB-FINGERS: finger settings in plain words, on the phone, with no key and no network ("I'm presenting", "lock turning",
 * "four fingers up and down for brush size"). [read] answers null for anything it is not sure about, so ordinary chat goes on.
 */
object FingerWords {

    /** What was understood: the modes after it, and the sentence to say. [opens] asks for the settings instead. */
    class Heard(val modes: FingerModes, val said: String, val opens: Boolean = false)

    fun read(words: String, now: FingerModes, at: Long): Heard? {
        val t = words.lowercase().replace('’', '\'').replace(Regex("[^a-z0-9' ]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (t.isEmpty() || t.length > 160) return null
        fun has(r: String) = Regex(r).containsMatchIn(t)
        fun set(said: String, f: (FingerSettings) -> FingerSettings) = Heard(now.change(at, f), said)
        val off = has(NO) && !has("\\bunlock")
        val on = has(YES)

        val turning = has("\\b(rotat\\w*|twist\\w*|turning)\\b") || (has("\\bturns?\\b") && has("\\b(page|canvas|paper)\\b"))
        val zooming = has("\\b(zoom\\w*|pinch\\w*)\\b")
        if ((turning || zooming) && (off || on) && !has("\\b(selection|layer|picture|image|line|lines)\\b")) {
            val what = if (turning && zooming) "Turning and zooming" else if (turning) "Turning" else "Zooming"
            val are = if (turning && zooming) "are" else "is"
            return set(if (off) "$what $are locked." else "$what ${if (turning && zooming) "work" else "works"} again.") {
                it.copy(turn = if (turning) !off else it.turn, zoom = if (zooming) !off else it.zoom)
            }
        }
        if (has("\\b(every|all|any|each) (of )?(my |the )?fingers?\\b.*\\b(paint|draw)"))
            return set(if (off) "One finger at a time again." else "Every finger paints now.") { it.copy(everyFingerPaints = !off) }

        fingerCount(t)?.let { n ->
            val kind = when {
                has("\\b(hold|holding|held)\\b") -> FingerMove.Kind.HOLD
                has("\\btap\\w*\\b") -> FingerMove.Kind.TAP
                n == 1 -> FingerMove.Kind.DRAG
                has("\\b(up|down|vertical\\w*)\\b") -> FingerMove.Kind.UP_DOWN
                has("\\b(side\\w*|across|left|right|horizontal\\w*)\\b") -> FingerMove.Kind.SIDEWAYS
                else -> return null
            }
            val move = FingerMove.of(n, kind) ?: return null
            // A one-finger drag is a loose thing to say ("draw one finger"), so its job must be said of the finger.
            val from = if (kind == FingerMove.Kind.DRAG) t.substring(Regex("\\bfingers?\\b").find(t)!!.range.last + 1) else t
            val job = move.options.firstOrNull { Regex(SAID.getValue(it)).containsMatchIn(from) } ?: return null
            return set("${move.label}: ${job.label.lowercase()}.") { it.with(move, job) }
        }
        if (has("\\b(finger|pen|gesture)s? (and pen )?(settings?|options)\\b|\\bsettings? for (my |the )?(fingers?|pen)\\b"))
            return Heard(now, "Here are your finger and pen settings.", opens = true)

        val hit = now.modes.sortedByDescending { it.name.length }.firstOrNull { asks(t, Regex.escape(it.name.lowercase())) }
            ?: ALIASES.entries.firstOrNull { asks(t, it.value) }?.let { a -> now.modes.firstOrNull { it.id == a.key } }
            ?: INTENTS.entries.firstOrNull { has(it.value) }?.let { a -> now.modes.firstOrNull { it.id == a.key } }
            ?: return null
        return Heard(now.switchTo(hit.id, at), "${hit.name} is on.")
    }

    /** The mode called [name] is asked for by name: alone, as "X mode", or as somewhere to go. "Draw a cat" is not that. */
    private fun asks(t: String, name: String): Boolean =
        Regex("^(the |my )?($name)( please)?$|^(\\w+ )?(\\w+ )?(\\w+ )?($name) (mode|settings)( please)?$|" +
            "\\b(switch|go|change|back|settings|mode|profile|everything) (back )?(to|for|into) (the |my )?($name)( mode| settings)?( please)?$").containsMatchIn(t)

    private val ALIASES = mapOf(
        FingerModes.PRESENT to "presenting|presentation|lecture|teaching|recording",
        FingerModes.KIDS to "kid|child|children|toddlers?|kid's|kids'",
        FingerModes.DRAW to "drawing|painting",
    )
    private const val I_AM = "\\b(i'm|i am|im|i'll|we're)\\b.*"
    private val INTENTS = mapOf(
        FingerModes.PRESENT to "$I_AM\\b(presenting|teaching|lecturing|demoing|(present|teach|lecture|demo|screen ?share)|record(ing)? (a |my |the )?(lecture|lesson|class|talk|screen|video))\\b",
        FingerModes.KIDS to "\\b(kids?|child|children|toddlers?)\\b( \\w+){0,3} (paint|draw|play)$|\\b(kids?|children|toddlers?) (are|is) (here|painting|drawing|playing)\\b",
        FingerModes.DRAW to "$I_AM\\bgoing to (draw|paint)( now)?$",
    )

    private const val NO = "\\b(lock|locked|off|no|don't|dont|stop|never|disable|without)\\b"
    private const val YES = "\\b(unlock|unlocked|on|again|allow|enable)\\b"

    private fun fingerCount(t: String): Int? {
        val m = Regex("\\b(one|two|three|four|1|2|3|4|a|single) fingers?\\b").find(t) ?: return null
        return when (m.groupValues[1]) { "two", "2" -> 2; "three", "3" -> 3; "four", "4" -> 4; else -> 1 }
    }

    /** How a person says each job, tried in the order the gesture lists them. */
    private val SAID: Map<FingerJob, String> = mapOf(
        FingerJob.NOTHING to "\\b(nothing|off|ignore)\\b",
        FingerJob.PAINT to "\\b(paint|draw)s?\\b",
        FingerJob.MOVE_PAGE to "\\b(move|pan|scroll|slide)s?( the| my)? (page|canvas|paper)\\b|\\bpans?\\b",
        FingerJob.SELECT to "\\bselect(s|ion)?\\b|\\blasso\\b",
        FingerJob.NUDGE to "\\bnudges?\\b",
        FingerJob.PICK_COLOUR to "\\b(pick|take)s?\\b.*\\bcolou?r\\b|\\beyedropper\\b|\\bcolou?r pick",
        FingerJob.UNDO to "\\bundo(es)?\\b",
        FingerJob.REDO to "\\bredo(es)?\\b",
        FingerJob.HIDE to "\\b(hide|clear)s?\\b",
        FingerJob.NEXT_MODE to "\\bmodes?\\b",
        FingerJob.LAST_COLOUR to "\\b(last|previous|other|swap)s?\\b.*\\bcolou?rs?\\b",
        FingerJob.BRUSH_SIZE to "\\b(size|bigger|smaller|brush)\\b",
        FingerJob.HISTORY to "\\b(history|time|undo|redo)\\b",
        FingerJob.HARDNESS to "\\b(hard|hardness|soft|softness|edge)\\b",
        FingerJob.LAYER_OPACITY to "\\b(opacity|fade|see through|transparen\\w*)\\b",
        FingerJob.ERASE to "\\b(erase|rub)s?\\b",
    )
}
