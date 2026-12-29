package cc.joycreator.joybrush.android.bench

import android.os.Looper

/**
 * What the screen's own thread is doing during a bench: its stack is read every [everyMs] from a second thread, and every
 * method on it is counted once a reading. [top] is the share of readings each method was somewhere on the stack, so a
 * method's share includes all it calls. Benches only; the readings cost a little, so compare shares, not speeds.
 */
internal class MainThreadSampler(private val everyMs: Long = 4L) {
    private val counts = HashMap<String, Int>()
    private var readings = 0
    @Volatile private var on = true
    private val thread = Thread({
        val main = Looper.getMainLooper().thread
        while (on) { note(main.stackTrace); Thread.sleep(everyMs) }
    }, "jb-bench-sampler").apply { isDaemon = true }

    fun start(): MainThreadSampler = apply { thread.start() }

    internal fun note(stack: Array<StackTraceElement>) {
        readings++
        stack.mapTo(HashSet()) { "${it.className.substringAfterLast('.')}.${it.methodName}" }.forEach { counts[it] = (counts[it] ?: 0) + 1 }
    }

    /** Stops, and says the [n] busiest methods as "share% name". */
    fun stop(n: Int = 60): List<String> {
        on = false; if (thread.isAlive) thread.join(200)
        return counts.entries.sortedByDescending { it.value }.take(n).map { "${it.value * 100 / readings.coerceAtLeast(1)}% ${it.key}" }
    }
}
