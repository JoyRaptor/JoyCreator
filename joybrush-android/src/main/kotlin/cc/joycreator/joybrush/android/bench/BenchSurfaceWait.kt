package cc.joycreator.joybrush.android.bench

/**
 * The bench's wait for the drawing surface before its first job (BenchRunner.waitForSurface), on the UI thread.
 * [ready] is asked every [POLL_MS]; [schedule] posts the next ask (a Handler in the app, a fake clock in tests).
 *
 * It always ends: [onReady] once the surface is there, or [onGiveUp] with a reason after [LIMIT_MS] (DRG-e queue 343:
 * the screen was not in front, the surface never came, and the bench polled for 12 minutes without a word). Every
 * [HEARTBEAT_MS] of waiting is said through [say], so a log shows where a run stands.
 */
internal class BenchSurfaceWait(
    private val ready: () -> Boolean,
    private val schedule: (delayMs: Long, step: () -> Unit) -> Unit,
    private val now: () -> Long,
    private val say: (String) -> Unit,
) {
    fun await(onReady: () -> Unit, onGiveUp: (String) -> Unit) {
        val t0 = now()
        var nextBeat = t0 + HEARTBEAT_MS
        fun poll() {
            if (ready()) { onReady(); return }
            val waited = now() - t0
            if (waited >= LIMIT_MS) {
                onGiveUp("no drawing surface after ${waited / 1000} s (was the screen in front? see the 'screen:' lines)")
                return
            }
            if (now() >= nextBeat) { say("waiting for the drawing surface: ${waited / 1000} s"); nextBeat += HEARTBEAT_MS }
            schedule(POLL_MS) { poll() }
        }
        poll()
    }

    companion object {
        const val POLL_MS = 200L
        const val HEARTBEAT_MS = 10_000L
        const val LIMIT_MS = 60_000L
    }
}
