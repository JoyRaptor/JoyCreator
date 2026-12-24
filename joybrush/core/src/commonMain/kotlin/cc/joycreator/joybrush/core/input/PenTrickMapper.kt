package cc.joycreator.joybrush.core.input

/**
 * Turns the S Pen's side button and its remote button into [PenTrick]s (W1-P030, W1-P031). Pure: no Android types and
 * no real clock, so the whole thing runs in a unit test.
 *
 * The rule that keeps a stroke safe: while a stroke is in flight, a button is ignored, and a press that was waiting
 * for a possible second press is forgotten. A button can never end, bend or undo a line that is being drawn.
 */
class PenTrickMapper(
    private val settings: () -> PenTricksSettings,
    now: () -> Long,
    windowMs: Long = ClickResolver.DEFAULT_WINDOW_MS,
    private val holdMs: Long = REMOTE_HOLD_MS,
) {
    private val side = ClickResolver(windowMs, now)
    private val remote = ClickResolver(windowMs, now)
    private val clock = now
    private var sideDown = false
    private var sideDownAt = -1L   // a press waiting to be let go; -1: none, or the pen landed with it
    private var keyDownAt = 0L
    private var keyDown = false
    private var keyHeld = false

    /** True while a first press is waiting for a possible second one: the adapter should call [poll] shortly. */
    val waiting: Boolean get() = side.waiting || remote.waiting

    /**
     * The side button's state, as read from a hover or touch event ([down] = the button bit is set). Returns the trick
     * to run now, if any. A press counts when it is let go, soon and without the pen landing: held down, the button is for
     * drawing with ([PenSlot.SIDE_HELD]), and selecting with it must not also flip the knife (12-23).
     */
    fun onSideButton(down: Boolean, strokeActive: Boolean): PenTrick? {
        val edge = down != sideDown
        sideDown = down
        if (strokeActive) { side.reset(); sideDownAt = -1L; return null }
        if (!edge) return null
        if (down) { sideDownAt = clock(); return null }
        val quick = sideDownAt >= 0 && clock() - sideDownAt <= SIDE_PRESS_MS
        sideDownAt = -1L
        if (!quick) return null
        val s = settings()
        return side.press(s.of(PenSlot.SIDE_PRESS), s.of(PenSlot.SIDE_DOUBLE))
    }

    /** The pen left the screen's range: forget a half-seen press and a "down" that will never be released. */
    fun onPenGone() { sideDown = false; sideDownAt = -1L; side.reset() }

    /** True for the keycodes the remote button is known to send; the adapter only consumes these. */
    fun handles(keyCode: Int): Boolean = keyCode in REMOTE_KEYS

    /**
     * One key event from the remote. [repeatCount] is Android's (0 for the first press). A short press resolves on
     * release (so a hold is never also a press); holding past [holdMs] fires the hold slot once.
     */
    fun onKey(keyCode: Int, down: Boolean, repeatCount: Int, strokeActive: Boolean): PenTrick? {
        if (!handles(keyCode)) return null
        if (strokeActive) { remote.reset(); keyDown = false; keyHeld = false; return null }
        val s = settings()
        val hold = s.of(PenSlot.REMOTE_HOLD)
        if (down) {
            if (!keyDown) { keyDown = true; keyHeld = false; keyDownAt = clock() }
            val longEnough = repeatCount >= 1 || clock() - keyDownAt >= holdMs
            if (!keyHeld && hold != PenTrick.NONE && longEnough) {
                keyHeld = true
                remote.reset()
                return hold
            }
            return null
        }
        val wasHeld = keyHeld
        keyDown = false; keyHeld = false
        if (wasHeld) return null
        return remote.press(s.of(PenSlot.REMOTE_PRESS), s.of(PenSlot.REMOTE_DOUBLE))
    }

    /** Tricks whose "was it a double?" window has run out. Call it a little after [ClickResolver.DEFAULT_WINDOW_MS]. */
    fun poll(): List<PenTrick> = listOfNotNull(side.poll(), remote.poll())

    companion object {
        const val REMOTE_HOLD_MS = 500L
        /** A side button down for longer was held, not pressed. */
        const val SIDE_PRESS_MS = 700L

        /** Plain Android keycodes the S Pen remote may send without Samsung's SDK: CAMERA, HEADSETHOOK, MEDIA_PLAY_PAUSE, STYLUS_BUTTON_PRIMARY. */
        val REMOTE_KEYS: Set<Int> = setOf(27, 79, 85, 308)

        private val HEADSET = Regex("headset|headphone|earphone|avrcp|button jack", RegexOption.IGNORE_CASE)

        /** Whether the keys of the device of this name are a headset's: its play button pauses the music, never undoes a stroke. */
        fun isHeadset(device: String?): Boolean = device != null && HEADSET.containsMatchIn(device)
    }
}
