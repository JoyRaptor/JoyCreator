package cc.joycreator.joybrush.android.bench

/**
 * The bench's wait for the drawing surface before its first job (BenchRunner.waitForSurface), on the UI thread.
 * [ready] is asked every [POLL_MS]; [schedule] posts the next ask (a Handler in the app, a fake clock in tests).
 */
internal class BenchSurfaceWait(
    private val ready: () -> Boolean,
    private val schedule: (delayMs: Long, step: () -> Unit) -> Unit,
    private val now: () -> Long,
    private val say: (String) -> Unit,
) {
    fun await(onReady: () -> Unit, onGiveUp: (String) -> Unit) {
        fun poll() {
            if (!ready()) { schedule(POLL_MS) { poll() }; return }
            onReady()
        }
        poll()
    }

    companion object {
        const val POLL_MS = 200L
        const val LIMIT_MS = 60_000L
    }
}
