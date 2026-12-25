package cc.joycreator.joybrush.androidkit

import java.util.concurrent.atomic.AtomicReference

/**
 * Work for a slower thread of which only the newest matters: a finger on a slider gives a new look every few milliseconds,
 * and a thread that draws each one in turn falls further behind with every one (12-25: straightening five lines took
 * 109 s on the cloud's phone, with Undo waiting behind every look the slider had passed).
 */
class NewestOnly<T : Any> {
    private val waiting = AtomicReference<T?>()

    /** [value] in place of what still waits. True: nothing waited, so the other thread is to be asked for one [take]. */
    fun offer(value: T): Boolean = waiting.getAndSet(value) == null

    /** The newest, once; null when it was taken or [drop]ped. */
    fun take(): T? = waiting.getAndSet(null)

    fun drop() { waiting.set(null) }
}
