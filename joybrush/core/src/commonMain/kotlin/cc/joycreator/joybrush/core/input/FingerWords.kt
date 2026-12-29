package cc.joycreator.joybrush.core.input

import cc.joycreator.joybrush.core.input.FingerMove.Kind

/**
 * JB-FINGERS: finger and pen settings in plain words, on the phone, with no key and no network ("I'm presenting", "lock
 * turning", "make four fingers change my hardness").
 *
 * Joybot asks this BEFORE the help book and before any AI, so a wrong match would swallow a real request. The guard is the
 * words themselves: [read] answers only when it knows EVERY word of the sentence ([FingerVocabulary.KNOWN]) and they make a
 * setting. "Draw a hand with four fingers" has a hand in it, so it is null and goes on. The one exception is a sentence that
 * plainly gives a gesture a job there is no such job for ("a three finger tap should play music"): that gets a kind no.
 */
object FingerWords {

    /** An answer offered as a button: [label] on it, [words] what it says for the person when tapped. */
    class Choice(val label: String, val words: String)

    /**
     * What was understood: the modes after it (the same ones when nothing changes: it is so already, it can't be done, or
     * [said] is a question with [choices]). [opens] asks for the settings screen.
     */
    class Heard(val modes: FingerModes, val said: String, val opens: Boolean = false, val choices: List<Choice> = emptyList())

    /** What it understands, for a help text and an AI tool's reply. */
    val PHRASES: List<String> = listOf(
        "a mode's name, or \"switch to Present\"; \"I'm presenting\", \"I'm going to draw\", \"the kids want to paint\"",
        "\"lock turning\", \"let it zoom again\", \"stop the page rotating\"",
        "a gesture and its job: \"four fingers up and down for hardness\", \"three finger tap: undo\", \"hold one finger for the last tool\". " +
            "Gestures: one finger drag, tap or hold; two fingers tap or hold; three or four fingers tap, hold, up and down, or sideways",
        "jobs: " + FingerJob.entries.filter { it != FingerJob.ERASE }.joinToString(", ") { it.word },
        "\"quick pinch off\", \"quick pinch shows the whole page\"",
        "\"every finger paints\", \"one finger at a time\"",
        "\"the side button nudges\", \"double press the pen button for undo\", \"the eraser end does nothing\"",
        "\"make holding quicker\", \"make holding slower\"",
        "\"hold longer for shapes\", \"hold shorter for shapes\", \"stop holding for shapes\", \"turn holding for shapes on\"; also \"tidy shapes\" on, off, quicker, slower",
        "\"save these finger settings as Lecture\", \"put my fingers back to normal\", \"finger settings\"",
    )

    fun read(words: String, now: FingerModes, at: Long): Heard? {
        val plain = clean(words)
        if (plain.isEmpty() || plain.length > 200) return null
        // A mode's own name always means that mode, whatever it is called.
        now.modes.firstOrNull { clean(it.name) == plain }?.let { return switch(now, it, at) }
        saveAs(words, now, at)?.let { return it }
        val t = trimmed(plain)
        askedMode(t, now)?.let { return switch(now, it, at) }
        if (drawnFinger(t)) return null
        if (t.has("\\b(finger|pen|gesture|touch)s? (and pen )?(settings?|options|shortcuts?|controls)$|\\bsettings? for (my |the )?(fingers?|pen|gestures?)$") &&
            !t.has("\\b(reset|default|normal|undo)\\b") && known(t.replace(Regex("^(open|show me|find) "), ""))) return Heard(now, "Here are your finger and pen settings.", opens = true)
        shapeTime(t, now, at)?.let { return it }
        if (!known(t)) return cannot(t, now)
        return quickPinch(t, now, at) ?: lock(t, now, at) ?: everyFinger(t, now, at) ?: back(t, now, at) ?: holdTime(t, now, at) ?: pen(t, now, at) ?: gesture(t, now, at)
    }

    /** A finger in the picture, not on the glass: "draw two fingers", "make the finger thinner", "a painting of a finger". */
    private fun drawnFinger(t: String): Boolean {
        val which = "((the|my|a|all|these|both|every|each) )*(\\w+ )?fingers?"
        return (t.has("^(draw|paint|select|erase|hide|nudge|move|clear|rotate|turn|fade|pick|take|colou?r|rub)\\w* (out )?$which\\b") && !t.has("^turn off\\b|^\\w+ (with|by|using)\\b")) ||
            t.has("^make $which (a )?(bit |little )?\\w+er$") || t.has("\\b(drawing|painting) (of|with)\\b")
    }

    // ── modes ──

    private fun switch(now: FingerModes, m: FingerMode, at: Long) =
        if (m.id == now.currentId) Heard(now, "${m.name} is already on.") else Heard(now.switchTo(m.id, at), "${m.name} is on.")

    /** The mode asked for by name, or by what the person is about to do. The whole sentence must say so. */
    private fun askedMode(t: String, now: FingerModes): FingerMode? {
        val go = "(?:(?:switch|go|change|get|put it|put me|take me|set (?:my |the )?(?:fingers?|settings|everything|it)|put everything)(?: me| it| back| over| up)*(?: to| into| in| on| for)|use|turn on|load|back to|start|open|choose)"
        val saysMode = t.has("\\b(mode|profile|settings|setup|switch|change|go|back)\\b")
        fun named(name: String) = Regex("^(?:$go )?(?:the |my |our )?(?:$name)(?: mode| profile| settings| setup)*(?: on)?$").matches(t)
        // "Use hand" is a mode called Hand only when it says mode; a bare order of ours ("start present") is plain enough.
        now.modes.sortedByDescending { it.name.length }.firstOrNull { (it.shipped || saysMode) && named(Regex.escape(clean(it.name))) }?.let { return it }
        // "Start recording" is the recorder's; "recording mode" is ours.
        if (saysMode) FingerVocabulary.ALIASES.entries.firstOrNull { named(it.value) }?.let { a -> return now.modes.firstOrNull { it.id == a.key } }
        return FingerVocabulary.INTENTS.entries.firstOrNull { Regex(it.value).matches(t) }?.let { a -> now.modes.firstOrNull { it.id == a.key } }
    }

    private fun saveAs(words: String, now: FingerModes, at: Long): Heard? {
        val m = Regex("^\\W*(?:please |joybot,? )?(?:save|keep|store) (?:this |these |my |the )?(?:new )?(?:mode|finger settings|fingers?|gestures|finger and pen settings) as (?:a )?(?:new )?(?:mode )?(?:called |named )?[\"“']?([^\"”]{1,40}?)[\"”'.!]*$",
            RegexOption.IGNORE_CASE).find(words.trim()) ?: return null
        val next = now.saveAs(m.groupValues[1], "m$at", at)
        return Heard(next, "Saved as ${next.current.name}, and it is on.")
    }

    // ── the page, every finger, back to normal, hold time ──

    private fun quickPinch(t: String, now: FingerModes, at: Long): Heard? {
        if (!t.has("\\bquick(ly)? pinch(es|ing)?\\b|\\bpinch(es|ing)? quick(ly)?\\b")) return null
        val on = !t.has(NO)
        if (now.settings.quickPinch == on) return Heard(now, if (on) "A quick pinch already shows the whole page." else "A quick pinch only zooms already.")
        return Heard(now.change(at) { it.copy(quickPinch = on) }, if (on) "A quick pinch shows the whole page." else "A quick pinch only zooms now.")
    }

    private fun lock(said: String, now: FingerModes, at: Long): Heard? {
        val t = said.replace(Regex("\\bturns? (it |that )?(off|on)\\b"), "$2")   // "turn off zooming" turns nothing round
        val turning = t.has("\\b(rotat\\w*|twist\\w*|turning|spin\\w*)\\b") || (t.has("\\bturns?\\b") && t.has("\\b(page|canvas|paper|screen|it)\\b"))
        val zooming = t.has("\\b(zoom\\w*|pinch\\w*)\\b")
        if (!turning && !zooming || t.has("\\b(selection|layer|lines?|knife|mode)\\b")) return null
        if (count(t) != null && t.has("\\b(tap\\w*|hold\\w*|three|four|3|4|one|1)\\b")) return null   // a job for a gesture: [gesture] answers
        val off = t.has(NO) && !t.has("\\bunlock\\w*")
        if (!off && !t.has("\\b(unlock|unlocks|unlocked|on|allow|enable|let)\\b|\\bmake\\b.*\\bagain\\b")) return null
        val s = now.settings
        if (s.everyFingerPaints) return resting(now)
        val both = turning && zooming
        val what = if (both) "Turning and zooming" else if (turning) "Turning" else "Zooming"
        val are = if (both) "are" else "is"
        val work = if (both) "work" else "works"
        val next = s.copy(turn = if (turning) !off else s.turn, zoom = if (zooming) !off else s.zoom)
        if (next == s) return Heard(now, if (off) "$what $are already locked." else "$what already $work: use two fingers.")
        return Heard(now.change(at) { next }, if (off) "$what $are locked." else "$what $work again.")
    }

    private fun everyFinger(t: String, now: FingerModes, at: Long): Heard? {
        val every = t.has("\\b(every|all|any|each) (of )?(my |the |our |their )?(little )?fingers?\\b") && t.has("\\b(paint|draw)")
        val oneAtATime = t.has("\\b(one|1|single) finger (only )?at a time\\b|\\b(only|just) (one|1) finger\\b.*\\b(paint|draw)")
        if (!every && !oneAtATime) return null
        val on = every && !t.has(NO)
        if (now.settings.everyFingerPaints == on) return Heard(now, if (on) "Every finger paints already." else "It is one finger at a time already.")
        return Heard(now.change(at) { it.copy(everyFingerPaints = on) }, if (on) "Every finger paints now." else "One finger at a time again.")
    }

    private fun back(t: String, now: FingerModes, at: Long): Heard? {
        if (!t.has("\\b(reset|default|defaults|normal)\\b|\\bhow (it|they) (was|were|came)\\b") || !t.has("\\b(fingers?|gestures?|modes?|pen)\\b")) return null
        val m = now.current
        if (!m.shipped) return Heard(now, "${m.name} is your own mode, so there is no first version to go back to. Draw, Present and Kids have one.")
        if (!m.changed) return Heard(now, "${m.name} is already as it came.")
        return Heard(now.reset(m.id, at), "${m.name} is back to how it came.")
    }

    /** The hold at the end of a stroke that makes it a clean shape. */
    private fun shapeTime(t: String, now: FingerModes, at: Long): Heard? {
        // "Hold" beside a shape, or tidying shapes in general. One shape to be put right is about the picture.
        val tidy = "(tidy|tidies|tidying|straighten|straightens|straightening)"
        if (!(t.has("\\bhold(s|ing)?\\b") && t.has("\\b(shapes?|$tidy)\\b")) && !t.has("\\b$tidy (up )?(my |the )?shapes\\b|\\bshape $tidy\\b")) return null
        val s = now.settings
        val less = t.has("\\b(quicker|faster|shorter|sooner|less|quick)\\b")
        val more = t.has("\\b(slower|longer|later|more|slow)\\b")
        val off = t.has(NO); val on = t.has("\\b(on|again|allow|enable)\\b")
        if (!less && !more && !off && !on) return null
        if (s.everyFingerPaints) return Heard(now, "In ${now.current.name}, holding still never makes a shape, so a resting hand changes nothing.")
        if (off && !less && !more) return if (s.shapeHoldMs == 0) Heard(now, "Holding still already leaves your stroke as you drew it.")
            else Heard(now.change(at) { it.copy(shapeHoldMs = 0) }, "Holding still leaves your stroke as you drew it now.")
        val base = if (s.shapeHoldMs == 0) FingerSettings.SHAPE_HOLD_MS else s.shapeHoldMs
        val ms = (base + if (less) -200 else if (more) 200 else 0).coerceIn(FingerSettings.SHAPE_HOLD_MIN_MS, FingerSettings.SHAPE_HOLD_MAX_MS)
        if (ms == s.shapeHoldMs) return Heard(now, if (less) "That's as quick as it goes." else if (more) "That's as slow as it goes." else "It is already on.")
        return Heard(now.change(at) { it.copy(shapeHoldMs = ms) }, "Hold still for ${ms / 100 / 10.0} seconds at the end of a stroke and it becomes a clean shape.")
    }

    private fun holdTime(t: String, now: FingerModes, at: Long): Heard? {
        if (!t.has("\\bhold(s|ing)?\\b") || count(t) != null) return null
        val less = t.has("\\b(quicker|faster|shorter|sooner|less|quick)\\b")
        if (!less && !t.has("\\b(slower|longer|later|more|slow)\\b")) return null
        val ms = (now.settings.holdMs + if (less) -150 else 150).coerceIn(FingerSettings.HOLD_MIN_MS, FingerSettings.HOLD_MAX_MS)
        if (ms == now.settings.holdMs) return Heard(now, "That's as ${if (less) "quick" else "slow"} as holding goes.")
        return Heard(now.change(at) { it.copy(holdMs = ms) }, "Holding takes ${ms / 100 / 10.0} seconds now.")
    }

    // ── the pen ──

    private fun pen(t: String, now: FingerModes, at: Long): Heard? {
        if (t.has("\\beraser end\\b|\\b(end|back|top) of (the |my )?pen\\b")) {
            val rest = t.replace("eraser end", " ")
            val job = (if (t.has(NO)) FingerJob.NOTHING else null) ?: FingerSettings.ERASER_JOBS.firstOrNull { rest.has(FingerVocabulary.SAID.getValue(it)) }
                ?: return Heard(now, "The eraser end can erase, paint, or do nothing.", choices =
                    listOf(Choice("Erase", "eraser end erases"), Choice("Paint", "eraser end paints"), Choice("Nothing", "eraser end does nothing")))
            if (now.settings.eraserEnd == job) return Heard(now, "The pen's eraser end is already: ${job.label.lowercase()}.")
            return Heard(now.change(at) { it.copy(eraserEnd = job) }, "The pen's eraser end: ${job.label.lowercase()}.")
        }
        if (!t.has("\\b(side|pen|pen's|stylus) button\\b|\\bbutton on (the |my )?(side of (the |my )?)?(pen|stylus)\\b")) return null
        val trick = when {
            t.has("\\bselect|\\blasso") -> PenTrick.SELECT
            t.has("\\bnudg") -> PenTrick.NUDGE
            t.has(FingerVocabulary.SAID.getValue(FingerJob.LAST_TOOL)) -> PenTrick.LAST_TOOL
            t.has("\\bcolou?rs?\\b") -> PenTrick.NEXT_COLOUR
            t.has("\\b(knife|flip)") -> PenTrick.KNIFE_FLIP
            t.has("\\bundo") -> PenTrick.UNDO
            t.has("\\b(nothing|off|ignore)\\b") -> PenTrick.NONE
            else -> return Heard(now, "Held down while you draw, the side button can select or nudge. One press can bring back your last tool " +
                "or colour, undo, or flip a knife. Which?", choices = listOf(
                    Choice("Select", "side button selects"), Choice("Nudge", "side button nudges"), Choice("Last tool", "side button last tool")))
        }
        val slot = when {
            t.has("\\b(double|twice|two)\\b") -> PenSlot.SIDE_DOUBLE
            trick in PenSlot.SIDE_HELD.options && (trick != PenTrick.NONE || t.has("\\bh[eo]ld")) -> PenSlot.SIDE_HELD
            else -> PenSlot.SIDE_PRESS
        }
        if (trick !in slot.options) return Heard(now, "${trick.label} needs the button held down while you draw.",
            choices = listOf(Choice("Hold to ${trick.label.lowercase()}", "side button ${trick.label.lowercase()}")))
        val pen = PenTricksSettings.decode(now.settings.penButtons)
        if (pen.of(slot) == trick) return Heard(now, "${slot.label}, is already: ${trick.label.lowercase()}.")
        return Heard(now.change(at) { it.copy(penButtons = pen.copy(slots = pen.slots + (slot to trick)).encode()) },
            "${slot.label}: ${trick.label.lowercase()}.")
    }

    // ── a gesture and its job ──

    private fun resting(now: FingerModes) = Heard(now, "Every finger paints in ${now.current.name}, so the other gestures rest.",
        choices = if (now.currentId != FingerModes.DRAW) listOf(Choice("Go to Draw", "Draw")) else listOf(Choice("One finger at a time", "one finger at a time")))

    private fun gesture(t: String, now: FingerModes, at: Long): Heard? {
        val n = count(t) ?: return null
        if (n > 4) return Heard(now, "I can tell up to four fingers apart. Three or four can have that job.")
        val jobs = jobsIn(t)
        if (t.has("\\blines?\\b") && FingerJob.NUDGE !in jobs) return null
        if (jobs.isEmpty() && !t.has(NO) && !t.has("\\b(turn|rotat|twist|zoom|pinch)")) {
            // A gesture with no job said: only when it is plainly about setting one.
            return if (t.has("\\b(change|set|do|something)\\b")) Heard(now, "What should ${name(n)} do? ${can(n)}") else null
        }
        if (now.settings.everyFingerPaints) return resting(now)
        val up = t.has(UP); val side = t.has(SIDE)
        val kind = when {
            t.has("\\b(hold|holds|holding|held|still|resting|rest|long)\\b") -> Kind.HOLD
            t.has("\\b(tap\\w*|touch\\w*)\\b") -> Kind.TAP
            n == 1 -> Kind.DRAG
            up && side -> return bothWays(t, n, now, at)
            up -> Kind.UP_DOWN
            side -> Kind.SIDEWAYS
            else -> null
        }
        return give(t, n, kind, now, at)
    }

    /** "Up and down for size and sideways for undo": each way with the words that follow it. */
    private fun bothWays(t: String, n: Int, now: FingerModes, at: Long): Heard? {
        val u = Regex(UP).find(t)!!.range.first; val s = Regex(SIDE).find(t)!!.range.first
        val cut = maxOf(u, s)
        val first = t.substring(0, cut); val second = t.substring(cut)
        val one = give(if (jobsIn(first).isNotEmpty()) first else t, n, if (u < s) Kind.UP_DOWN else Kind.SIDEWAYS, now, at) ?: return null
        val two = give(if (jobsIn(second).isNotEmpty()) second else t, n, if (u < s) Kind.SIDEWAYS else Kind.UP_DOWN, one.modes, at) ?: return null
        return Heard(two.modes, "${one.said} ${two.said}", choices = one.choices + two.choices)
    }

    private fun give(t: String, n: Int, kind: Kind?, now: FingerModes, at: Long): Heard? {
        val s = now.settings
        val jobs = jobsIn(t)
        val wanted = jobs.firstOrNull()
        if (t.has(NO) && wanted != FingerJob.NOTHING) return stop(t, n, kind, jobs, now, at)
        if (wanted == null) return if (!t.has("\\b(turn|rotat|twist|zoom|pinch)")) null
            else Heard(now, "Turning and zooming take two fingers: twist or pinch the page." + (if (s.turn && s.zoom) "" else " ${now.current.name} keeps the page still."),
                choices = if (s.turn && s.zoom) emptyList() else listOf(Choice("Unlock them", "unlock turning and zooming")))
        if (wanted == FingerJob.NOTHING) return rest(n, kind, now, at)
        // Undo with three fingers is a tap; travelling through what you did is a drag.
        val tapped = jobs.any { it in TAPS } && !(FingerJob.HISTORY in jobs && t.has("\\b(history|time|back and forth|through)\\b|\\bundo\\b.*\\bredo\\b|\\bredo\\b.*\\bundo\\b"))
        if (kind == null && !tapped && n > 2) return whichWay(n, jobs.first { it in DRAGS || it !in TAPS }, now, at)
        val move = FingerMove.of(n, kind ?: if (tapped) Kind.TAP else Kind.DRAG)
        if (move == null) {   // two fingers, dragged
            if (wanted == FingerJob.MOVE_PAGE) return Heard(now, "Two fingers always move the page.")
            val way = when (kind) { Kind.UP_DOWN -> " up and down"; Kind.SIDEWAYS -> " sideways"; else -> "" }
            val job = jobs.firstOrNull { it in DRAGS } ?: return misfit(FingerMove.TWO_TAP, wanted, now)
            return Heard(now, "Two fingers dragging always move the page. Three or four can do that:", choices = listOf(
                Choice("Three fingers", "three fingers$way ${job.word}"), Choice("Four fingers", "four fingers$way ${job.word}")))
        }
        val job = jobs.firstOrNull { it in move.options } ?: return misfit(move, wanted, now)
        if (move == FingerMove.ONE_TAP && !s.oneTapIsFree) {
            val drag = s.job(FingerMove.ONE_DRAG)
            if (job == drag) return Heard(now, "A tap with one finger does that already.")
            return Heard(now, "One finger already uses its tap to ${drag.label.lowercase()}, but holding still can do that.",
                choices = if (job in s.choices(FingerMove.ONE_HOLD)) listOf(Choice("Hold still", "one finger hold ${job.word}")) else emptyList())
        }
        if (job !in s.choices(move)) return Heard(now, "One finger paints here, so it can't also ${job.label.lowercase()} when you hold it.")
        if (s.job(move) == job) return Heard(now, "${move.label}, is already: ${job.label.lowercase()}.")
        return Heard(now.change(at) { it.with(move, job) }, "${move.label}: ${job.label.lowercase()}.")
    }

    /** "Stop four fingers hiding the buttons": the gesture that does that now rests. */
    private fun stop(t: String, n: Int, kind: Kind?, jobs: List<FingerJob>, now: FingerModes, at: Long): Heard? {
        val s = now.settings
        if (jobs.isEmpty()) return if (t.has("\\b(off|disable|ignore)\\b")) rest(n, kind, now, at) else null
        if (n == 1 && jobs.first() == FingerJob.PAINT) {
            if (!s.oneFingerPaints(penSeen = false)) return Heard(now, "One finger doesn't paint now, only the pen.")
            return Heard(now.change(at) { x -> x.copy(paintUntilPen = false).let { if (it.job(FingerMove.ONE_DRAG) == FingerJob.PAINT) it.with(FingerMove.ONE_DRAG, FingerJob.SELECT) else it } },
                "One finger doesn't paint any more, only the pen.")
        }
        val doing = FingerMove.entries.filter { it.fingers == n && (kind == null || it.kind == kind) && s.job(it) in jobs }
        if (doing.isEmpty()) return Heard(now, "${name(n).cap()} ${if (n == 1) "doesn't" else "don't"} do that now.")
        return Heard(now.change(at) { x -> doing.fold(x) { y, m -> y.with(m, FingerJob.NOTHING) } }, doing.joinToString(" ") { "${it.label}: nothing." })
    }

    /** A drag job with no direction said: the one free way, or a question. */
    private fun whichWay(n: Int, job: FingerJob, now: FingerModes, at: Long): Heard {
        val s = now.settings
        val ways = listOf(FingerMove.of(n, Kind.UP_DOWN)!!, FingerMove.of(n, Kind.SIDEWAYS)!!)
        if (job !in ways[0].options) return misfit(ways[0], job, now)
        if (job == FingerJob.MOVE_PAGE) return if (ways.all { s.job(it) == job }) Heard(now, "${name(n).cap()} move the page already.")
            else Heard(now.change(at) { x -> ways.fold(x) { y, m -> y.with(m, job) } }, "${name(n).cap()} move the page, any way you drag.")
        ways.firstOrNull { s.job(it) == job }?.let { return Heard(now, "${it.label}, is already: ${job.label.lowercase()}.") }
        ways.singleOrNull { s.job(it) == FingerJob.NOTHING }?.let {
            return Heard(now.change(at) { x -> x.with(it, job) }, "${it.label}: ${job.label.lowercase()}. That way was free.")
        }
        fun does(m: FingerMove) = s.job(m).label.lowercase()
        val today = if (s.job(ways[0]) == s.job(ways[1])) "Both are ${does(ways[0])} now." else "Up and down is ${does(ways[0])} now, sideways is ${does(ways[1])}."
        return Heard(now, "Up and down, or sideways? $today", choices = bothDirections(n, job))
    }

    private fun bothDirections(n: Int, job: FingerJob) = listOf(
        Choice("Up and down", "${name(n)} up and down ${job.word}"), Choice("Sideways", "${name(n)} sideways ${job.word}"))

    private fun rest(n: Int, kind: Kind?, now: FingerModes, at: Long): Heard {
        val all = FingerMove.entries.filter { it.fingers == n && (if (kind != null) it.kind == kind else n > 1) }
        if (all.isEmpty()) return Heard(now, "Two fingers dragging always move the page. Turning and zooming can be locked.",
            choices = listOf(Choice("Lock them", "lock turning and zooming")))
        val one = all.singleOrNull()
        if (all.all { now.settings.job(it) == FingerJob.NOTHING }) return Heard(now, if (one != null) "${one.label}, does nothing already." else "${name(n).cap()} do nothing already.")
        return Heard(now.change(at) { x -> all.fold(x) { y, m -> y.with(m, FingerJob.NOTHING) } }, when {
            one != null -> "${one.label}: nothing."
            n == 2 -> "Tapping or holding two fingers does nothing now. Dragging still moves the page."
            else -> "${name(n).cap()} do nothing now."
        })
    }

    /** The job exists, but not on that gesture: why, and where it can go. */
    private fun misfit(move: FingerMove, job: FingerJob, now: FingerModes): Heard {
        val n = maxOf(move.fingers, 3)
        return when (job) {
            FingerJob.BRUSH_SIZE, FingerJob.HARDNESS, FingerJob.LAYER_OPACITY, FingerJob.HISTORY ->
                Heard(now, "${job.label} needs a drag, so you can say how much. ${name(n).cap()} can do it:", choices = bothDirections(n, job))
            FingerJob.MOVE_PAGE -> Heard(now, "Moving the page needs a drag: two fingers always can, and one if you like.", choices = listOf(Choice("One finger moves it", "one finger moves the page")))
            FingerJob.PAINT -> Heard(now, "One finger paints, or every finger at once as in Kids.", choices = listOf(Choice("One finger", "one finger paints"), Choice("Every finger", "every finger paints")))
            FingerJob.PICK_COLOUR -> Heard(now, "Picking a colour takes one finger, held still on it.", choices = listOf(Choice("One finger, hold", "one finger hold pick colour")))
            FingerJob.SELECT, FingerJob.NUDGE -> Heard(now, "${job.label} takes one finger, so you can point at what you mean.", choices = listOf(Choice("One finger, drag", "one finger ${job.word}")))
            FingerJob.ERASE -> Heard(now, "Fingers can't erase by themselves yet. Take the Eraser, or use the pen's eraser end.")
            else -> {   // undo, redo, hide, next mode, last colour or tool: a tap or a hold
                val m = if (move.fingers == 1) 2 else move.fingers
                Heard(now, "${job.label} is a tap or a hold.", choices = listOf(
                    Choice("Tap", "${name(m)} tap ${job.word}"), Choice("Hold still", "${name(m)} hold ${job.word}")))
            }
        }
    }

    /** A sentence with a word nobody here knows: a kind no when it plainly gives a gesture a job, else null. */
    private fun cannot(t: String, now: FingerModes): Heard? {
        val finger = "(one|two|three|four|five|1|2|3|4|5) fingers? "
        val gesture = "(?:tap|taps|tapping|double tap|hold|holding|drag|dragging|swipe|swiping|slide|up and down|sideways|side to side) "
        val m = Regex("^(?:(?:make|let|have|set|get|use|give) )?(?:my |the |a |an )?$finger(?:$gesture)?(?:should|could|can) \\w").find(t)
            ?: Regex("^(?:(?:make|let|have|set|get|use|give) )?(?:my |the |a |an )?$finger${gesture}(?:to|for) \\w").find(t)
            ?: Regex("^(?:make|let|have|set|get|use) (?:my |the |a )?$finger(?:$gesture)?(?:to )?${FingerVocabulary.DOES}\\b").find(t)
            ?: return null
        return Heard(now, "Fingers can't do that yet, sorry. ${can(numberOf(m.groupValues[1]).coerceAtMost(4))}")
    }

    private fun can(n: Int): String = when (n) {
        1 -> "One finger can paint, select, nudge lines or move the page. Held still, it can pick a colour or bring back your last tool."
        2 -> "Two fingers always move the page. A tap or a hold with two can undo, redo, hide the buttons, or bring back your last tool or colour."
        else -> "A tap with ${name(n)} can undo, redo, hide the buttons, or bring back your last tool or colour. " +
            "A drag can change brush size, hardness or layer opacity, or travel in time."
    }

    // ── reading ──

    private const val UP = "\\b(up|down|upwards?|downwards?|vertical\\w*)\\b"
    private const val SIDE = "\\b(side|sides|sideways|sidewards|across|left|right|horizontal\\w*)\\b"
    private const val NO = "\\b(lock|locks|locked|locking|off|no|not|don't|dont|doesn't|shouldn't|can't|stop|stops|never|disable|without|prevent)\\b"
    private val TAPS = FingerMove.TWO_TAP.options.toSet() - FingerJob.NOTHING
    private val DRAGS = FingerMove.THREE_UP_DOWN.options.toSet() - FingerJob.NOTHING

    private fun String.has(r: String) = Regex(r).containsMatchIn(this)
    private fun String.cap() = replaceFirstChar { it.uppercase() }
    private fun name(n: Int) = when (n) { 1 -> "one finger"; 2 -> "two fingers"; 3 -> "three fingers"; else -> "four fingers" }

    private fun clean(w: String) = w.lowercase().replace('’', '\'').replace(Regex("[^\\p{L}\\p{N}' ]+"), " ").replace(Regex("\\s+"), " ").trim()
    private fun known(t: String) = t.split(' ').all { it in FingerVocabulary.KNOWN }

    /** Without the politeness round it. */
    private fun trimmed(t: String): String {
        var s = t
        while (true) {
            val r = s.replace(Regex("^(hey|hi|ok|okay|so|now|just|please|joybot|well|and|can you|could you|would you|will you|can we|can i|could i|i want you to|i want to|i want|i'd like you to|i'd like to|i'd like|i would like to|i would like|i need to|i need|i wish|let's|let us) (?=.)"), "")
                .replace(Regex("(?<=.) (please|thanks|thank you|for me|instead|from now on|joybot|now|then|ok|okay)$"), "")
            if (r == s) return s
            s = r
        }
    }

    private fun numberOf(w: String) = when (w) { "two", "2", "both" -> 2; "three", "3" -> 3; "four", "4" -> 4; "five", "5", "six", "6", "ten", "10" -> 5; else -> 1 }

    private fun count(t: String): Int? {
        Regex("\\b(one|two|three|four|five|six|ten|10|1|2|3|4|5|6|single|both) (?:of )?(?:my )?fingers?\\b").find(t)?.let { return numberOf(it.groupValues[1]) }
        return if (t.has("\\b(my|a) finger\\b|\\bfinger (tap|hold|drag)")) 1 else null
    }

    /** Every job the sentence could mean, the narrowest first; the gesture then takes the first it can have. */
    private fun jobsIn(t: String): List<FingerJob> {
        val s = t.replace(Regex("\\bat a time\\b"), " ")
        return FingerVocabulary.SAID.keys.filter { s.has(FingerVocabulary.SAID.getValue(it)) }
    }
}
