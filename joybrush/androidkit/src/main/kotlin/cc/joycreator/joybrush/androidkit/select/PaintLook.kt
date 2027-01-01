package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.paint.Tiles
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max

/**
 * DAY-13: a layer's tiles for somebody who looks at them on another thread. Only the drawing thread can read them, and it
 * must stay free for the pen: it reads for [ALONE_NS] at a time while no picture of the page is due, for [TURN_NS] in a frame
 * that is drawn anyway, and a few tiles ahead of what was asked for, the nearest first. A tile the layer does not have is
 * never asked of it.
 */
internal class PaintLook(
    keys: Collection<Long>,
    /** What was looked at is not there any more, or nobody waits for the answer. Any thread. */
    private val gone: () -> Boolean,
    /** Runs this on the drawing thread, soon; it is told whether that is within a frame. */
    private val turn: ((Boolean) -> Unit) -> Unit,
    /** Reads a tile. Drawing thread. */
    private val read: (Long) -> ByteArray?,
    /** A picture of the page became due: a turn beside the frames ends with the tile begun. */
    private val due: () -> Boolean = { false },
    private val now: () -> Long = System::nanoTime,
) {
    /** [gone], while a tile was waited for. */
    class Dropped : RuntimeException("the paint looked at has changed")

    private val lock = Object()
    private val has = HashSet(keys)
    private val unread = HashSet(keys)
    private val ready = HashMap<Long, ByteArray?>()
    private var wanted: Long? = null
    /** Being read just now: neither in [unread] any more nor in [ready] yet. */
    private var inHand: Long? = null
    private var near = 0L
    private var asked = false
    private var failed: Throwable? = null
    private var reading = 0L
    private var longest = 0L
    /** The last few given out: a look begins by going back and forth between the tiles round the tap. Looking thread only. */
    private val recent = LinkedHashMap<Long, ByteArray?>()

    /** The tile, once it is read; null when the layer has none there. Looking thread. */
    fun tile(key: Long): ByteArray? {
        if (key !in has) return null
        if (key in recent) return recent[key]
        val t = await(key)
        if (recent.size >= RECENT) recent.remove(recent.keys.first())
        recent[key] = t
        return t
    }

    private fun await(key: Long): ByteArray? {
        while (true) {
            var ask = false
            synchronized(lock) {
                if (gone()) throw Dropped()
                failed?.let { throw it }
                near = key
                if (key in ready) {
                    val t = ready.remove(key)
                    if (wanted == key) wanted = null
                    if (!asked && unread.isNotEmpty() && ready.size < AHEAD / 2) { asked = true; ask = true }
                    if (!ask) return t
                    turn(::readSome)
                    return t
                }
                if (key != inHand) unread.add(key)
                wanted = key
                if (!asked) { asked = true; ask = true }
            }
            if (ask) turn(::readSome)
            synchronized(lock) { if (key !in ready && failed == null) lock.wait(WAIT_MS) }
        }
    }

    private fun readSome(inFrame: Boolean) {
        val from = now()
        val most = if (inFrame) TURN_NS else ALONE_NS
        try {
            do {
                if (gone()) break
                val key = synchronized(lock) { next()?.also { unread.remove(it); inHand = it } } ?: break
                val t = read(key)
                synchronized(lock) { ready[key] = t; inHand = null; lock.notifyAll() }
            } while (now() - from < most && (inFrame || !due()))
        } catch (e: Throwable) {
            synchronized(lock) { failed = e }
        }
        val took = now() - from
        synchronized(lock) { asked = false; reading += took; longest = maxOf(longest, took); lock.notifyAll() }
    }

    /** For the log: how long the drawing thread was held for this look. */
    fun cost(): String = synchronized(lock) {
        "${has.size - unread.size} of ${has.size} tiles read in ${reading / 1_000_000} ms, at most ${longest / 1_000_000} ms at a time"
    }

    private fun next(): Long? {
        wanted?.let { if (it in unread) return it }
        if (ready.size >= AHEAD) return null
        val x = Tiles.tx(near); val y = Tiles.ty(near)
        return unread.minByOrNull { max(abs(Tiles.tx(it) - x), abs(Tiles.ty(it) - y)) }
    }

    companion object {
        /** How long the drawing thread reads in one go, in a frame and beside them; a tile begun is finished. */
        const val TURN_NS = 6_000_000L
        @JvmField @Volatile var ALONE_NS = 30_000_000L
        /** So many tiles (256 KB each) may lie read and not looked at. */
        const val AHEAD = 16
        private const val RECENT = 6
        private const val WAIT_MS = 100L

        /** The looking thread: one look at a time, and gone when nobody taps. */
        val looking: Executor by lazy {
            ThreadPoolExecutor(1, 1, 10L, TimeUnit.SECONDS, LinkedBlockingQueue()) { r ->
                Thread(r, "jb-paint-look").apply { isDaemon = true }
            }.apply { allowCoreThreadTimeOut(true) }
        }
    }
}
