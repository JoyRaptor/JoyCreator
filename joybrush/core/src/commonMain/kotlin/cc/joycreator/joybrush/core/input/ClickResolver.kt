package cc.joycreator.joybrush.core.input

/**
 * Tells one press from two quick presses. The clock is injected so tests never wait.
 *
 * [press] answers at once when the double slot is off; otherwise the first press is held back until the window ends
 * ([poll]) so a double press never also fires the single action.
 */
class ClickResolver(private val windowMs: Long, private val now: () -> Long) {

    private var pending: PenTrick? = null
    private var pendingAt = 0L

    /** A first press whose window ran out before [poll] saw it; it is still owed. */
    private var overdue: PenTrick? = null

    /** True while a first press is waiting to see whether a second follows, or is owed. */
    val waiting: Boolean get() = pending != null || overdue != null

    /** A press. Returns the trick to run now, or null (held back, or nothing assigned). */
    fun press(single: PenTrick, double: PenTrick): PenTrick? {
        val t = now()
        val p = pending
        pending = null
        if (p != null) {
            if (t - pendingAt <= windowMs) return double.takeIf { it != PenTrick.NONE }
            if (p != PenTrick.NONE) overdue = p
        }
        if (double == PenTrick.NONE) return single.takeIf { it != PenTrick.NONE }
        // A double is possible, so hold this press back. With no single assigned it is remembered all the same,
        // so a second press still counts as a double.
        pending = single; pendingAt = t
        return null
    }

    /** Call after the window has passed: the held-back single press, if it was never followed. */
    fun poll(): PenTrick? {
        overdue?.let { overdue = null; return it }
        val p = pending ?: return null
        if (now() - pendingAt <= windowMs) return null
        pending = null
        return p.takeIf { it != PenTrick.NONE }
    }

    fun reset() { pending = null; overdue = null }

    companion object { const val DEFAULT_WINDOW_MS = 350L }
}
