package cc.joycreator.joybrush.androidkit

/**
 * L6: starting the canvas's graphics (the engine's programs and buffers, in onSurfaceCreated) may throw on a phone short of
 * graphics memory or with a driver that refuses a program. Uncaught on the GL thread that ended the app, and with it any
 * drawing not yet saved. Here a failed start is said once ([tell]) and tried again on a later frame, [gapMs] apart, at most
 * [tries] times per graphics context; meanwhile the canvas shows only its paper. Java's own errors (out of memory) are not
 * caught. GL thread.
 */
class GraphicsStart(private val tries: Int = 3, private val gapMs: Long = 1000, private val tell: (String) -> Unit) {
    private var failures = 0
    private var nextTry = 0L
    private var told = false

    /** True while the last start failed (the canvas holds its paper). */
    val failed: Boolean get() = failures > 0

    /** Runs [start]; true when it worked. A failure is counted, said once, and its retry planned. */
    fun start(nowMs: Long, start: () -> Unit): Boolean = try {
        start()
        failures = 0; told = false
        true
    } catch (e: RuntimeException) {
        failures++
        nextTry = nowMs + gapMs
        android.util.Log.e("JoyBrushCanvas", "the graphics did not start (try $failures of $tries)", e)
        if (!told) { told = true; tell(SENTENCE) }
        false
    }

    /** A new graphics context: its own tries. */
    fun newContext() { failures = 0; told = false }

    /** True while a failed start has tries left (the canvas asks for a later frame). */
    val willRetry: Boolean get() = failures in 1 until tries

    /** True when a failed start may be tried again now. */
    fun retryDue(nowMs: Long): Boolean = failures in 1 until tries && nowMs >= nextTry

    companion object {
        const val SENTENCE = "The graphics could not start, so the canvas is paused. Your saved drawing is safe. " +
            "If it stays empty, leave JoyBrush and open it again."
    }
}
