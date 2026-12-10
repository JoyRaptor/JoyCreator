package cc.joycreator.joybrush.android.chrome

/**
 * Back closes what stands over the drawing (Joybot's chat, an open menu or panel) before it can end JoyBrush.
 *
 * The app opts into Android 13's back callbacks (enableOnBackInvokedCallback), so there `onBackPressed` is never
 * called: with nothing registered, Back with a menu open ended JoyBrush and could lose an unsaved drawing (tablet,
 * 12-10). A callback is held only while something is open ([anyOpen]); with nothing open, Back is the system's again
 * (it leaves JoyBrush and keeps the predictive-back animation). Call [sync] whenever something opens or closes.
 *
 * [register] hands the Back step to the window and returns its token; [unregister] takes that token back. Older
 * Androids register nothing and keep using `onBackPressed`, which calls [closeOne] too.
 */
class BackWatch(
    private val anyOpen: () -> Boolean,
    private val closeOne: () -> Boolean,
    private val register: (step: () -> Unit) -> Any?,
    private val unregister: (token: Any) -> Unit,
) {
    private var token: Any? = null
    private var held = false

    /** True while Back is held here (something is open). */
    val watching: Boolean get() = held

    /** Holds Back while something is open and lets it go once nothing is. */
    fun sync() {
        val open = anyOpen()
        if (open && !held) {
            held = true
            token = register { back() }
        } else if (!open && held) {
            held = false
            val t = token
            token = null
            if (t != null) unregister(t)
        }
    }

    /** Back pressed while held: one thing closes (the chat first, then a menu), never JoyBrush. */
    fun back() {
        closeOne()
        sync()
    }
}
