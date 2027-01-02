package cc.joycreator.joybrush.android.timelapse

import java.io.File
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.IdentityHashMap

/**
 * JB-TIMELAPSE: the small pictures of one board of one drawing, oldest first, as files in [dir]. One thread at a time.
 *
 * A picture's name says which it is and where its page lay: `<number>_<x>_<y>_<width>_<height>.jpg`. It is written beside and
 * renamed, so a name without an ending of its own is a whole picture.
 *
 * Undo: a picture remembers the undo step it was taken after. Is that step undone, the picture is put aside (`.off`); Redo
 * brings the same one back; once new work replaces the undone steps it is deleted. Undo does not outlive the screen, so what was
 * aside when it closed is deleted too ([load]).
 *
 * Full ([most] pictures or [mostBytes]): every second one goes, the first and the last stay, and from then on only every second
 * change is pictured ([every]), so start to now stays covered.
 */
class TimeLapseStore(
    val dir: File,
    private val most: Int = MOST,
    private val mostBytes: Long = MOST_BYTES,
    private val free: () -> Long = { roomAt(dir) },
) {
    class Shot internal constructor(val number: Int, val x: Int, val y: Int, val w: Int, val h: Int, internal val bytes: Long,
                                    internal var step: WeakReference<Any>?) {
        internal var aside = false
        internal val name: String get() = "%08d_%d_%d_%d_%d.jpg".format(java.util.Locale.ROOT, number, x, y, w, h)
    }

    private val shots = ArrayList<Shot>()
    private var undo: List<WeakReference<Any>> = emptyList()
    private var redo: List<WeakReference<Any>> = emptyList()

    /** One change in so many is pictured. */
    @Volatile var every = 1
        private set

    init { load() }

    private fun fileOf(s: Shot, aside: Boolean = s.aside) = File(dir, if (aside) s.name + OFF else s.name)

    private fun load() {
        for (f in dir.listFiles() ?: return) {
            val m = NAME.matchEntire(f.name)
            when {
                m != null && f.length() > 0 -> {
                    val n = m.groupValues.drop(1).map { it.toIntOrNull() }
                    if (n.any { it == null } || n[3]!! <= 0 || n[4]!! <= 0) continue
                    shots += Shot(n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4]!!, f.length(), null)
                }
                m != null || f.name.endsWith(OFF) || f.name.endsWith(HALF) -> f.delete()
            }
        }
        shots.sortBy { it.number }
        every = try { File(dir, EVERY).readText().trim().toInt().coerceIn(1, 1 shl 20) } catch (_: Exception) { 1 }
    }

    /** The pictures of what the drawing is now, oldest first. */
    fun shown(): List<Shot> = shots.filter { !it.aside }
    fun file(s: Shot): File = fileOf(s)
    fun bytes(): Long = shots.sumOf { it.bytes }

    /** Whether the newest picture was taken after the newest step: it shows the drawing as it is. */
    fun showsNow(): Boolean = shown().lastOrNull()?.step?.get()?.let { it === undo.lastOrNull()?.get() } == true

    /** The undo steps as they are after a change, an undo or a redo. */
    fun steps(nowUndo: List<Any>, nowRedo: List<Any>) {
        val was = undo
        val known = IdentityHashMap<Any, WeakReference<Any>>()
        (was + redo).forEach { r -> r.get()?.let { known[it] = r } }
        undo = nowUndo.map { known[it] ?: WeakReference(it) }
        redo = nowRedo.map { known[it] ?: WeakReference(it) }
        if (shots.isEmpty()) return
        val done = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()).apply { addAll(undo) }
        val undone = Collections.newSetFromMap(IdentityHashMap<Any, Boolean>()).apply { addAll(redo) }
        val gone = ArrayList<Shot>()
        for (s in shots) {
            val step = s.step ?: continue
            when {
                step in done -> if (s.aside) move(s, false)
                step in undone -> if (!s.aside) move(s, true)
                s.aside -> gone += s
                // Let go at the old end for memory (a later one is still there): it can never be undone, the picture stays for
                // good. Else it became part of the newest step.
                else -> {
                    val at = was.indexOfFirst { it === step }
                    val later = at < 0 || was.drop(at + 1).any { it in done || it in undone }
                    s.step = if (later) null else undo.lastOrNull()
                }
            }
        }
        gone.forEach(::remove)
    }

    /**
     * One more picture, taken after [step]. False when it was not kept: no room on the phone, or that step is undone or gone
     * by now. Never throws for a full phone.
     */
    fun add(jpg: ByteArray, x: Int, y: Int, w: Int, h: Int, step: Any?): Boolean {
        if (jpg.isEmpty() || free() < LEAST_FREE) return false
        val of = if (step == null) null else undo.lastOrNull { it.get() === step } ?: return false
        val s = Shot((shots.lastOrNull()?.number ?: 0) + 1, x, y, w, h, jpg.size.toLong(), of)
        val half = File(dir, s.name + HALF)
        try {
            if (!dir.isDirectory && !dir.mkdirs()) return false
            half.writeBytes(jpg)
            if (!half.renameTo(fileOf(s))) { half.delete(); return false }
        } catch (_: java.io.IOException) { half.delete(); return false }
        shots += s
        while (shown().size > 2 && (shown().size > most || bytes() > mostBytes)) thin()
        return true
    }

    private fun thin() {
        val all = shown()
        // Counted from the newest, so that one stays; the first stays as the beginning.
        all.forEachIndexed { i, s -> if (i != 0 && (all.lastIndex - i) % 2 != 0) remove(s) }
        every = (every * 2).coerceAtMost(1 shl 20)
        try { File(dir, EVERY).writeText(every.toString()) } catch (_: java.io.IOException) { }
    }

    private fun move(s: Shot, aside: Boolean) {
        if (fileOf(s).renameTo(fileOf(s, aside))) s.aside = aside
    }

    private fun remove(s: Shot) { fileOf(s).delete(); shots.remove(s) }

    companion object {
        const val MOST = 400
        const val MOST_BYTES = 24L * 1024 * 1024
        /** With less than this free on the phone no picture is kept: the room is the drawing's. */
        const val LEAST_FREE = 256L * 1024 * 1024
        private const val OFF = ".off"
        private const val HALF = ".half"
        private const val EVERY = "every"
        private val NAME = Regex("(\\d{8,})_(-?\\d+)_(-?\\d+)_(\\d+)_(\\d+)\\.jpg")

        /** What is free where [dir] is, or will be. */
        internal fun roomAt(dir: File): Long {
            var d: File? = dir
            while (d != null && !d.exists()) d = d.parentFile
            return d?.usableSpace ?: 0
        }
    }
}

/**
 * The stores of the drawing in hand, one for each board, opened when first needed. What the drawing's steps are is kept here too, so
 * that a store opened by its first picture knows every step there is by then: with only the one it was asked for, a second quick
 * stroke would have cost the very first picture.
 */
class TimeLapseStores(private val opened: (File) -> Unit = {}, private val make: (File) -> TimeLapseStore = { TimeLapseStore(it) }) {
    private var drawing: File? = null
    private val stores = HashMap<File, TimeLapseStore>()
    private var heardOf: File? = null
    private var undo: List<WeakReference<Any>> = emptyList()
    private var redo: List<WeakReference<Any>> = emptyList()

    /** The store in [dir] of the drawing at [home]. */
    fun of(home: File, dir: File): TimeLapseStore {
        if (drawing != home) { stores.clear(); drawing = home; opened(home) }
        return stores.getOrPut(dir) {
            make(dir).also { if (heardOf == home) it.steps(undo.mapNotNull { r -> r.get() }, redo.mapNotNull { r -> r.get() }) }
        }
    }

    fun steps(home: File, nowUndo: List<Any>, nowRedo: List<Any>) {
        heardOf = home
        undo = nowUndo.map { WeakReference(it) }
        redo = nowRedo.map { WeakReference(it) }
        if (drawing == home) stores.values.forEach { it.steps(nowUndo, nowRedo) }
    }
}
