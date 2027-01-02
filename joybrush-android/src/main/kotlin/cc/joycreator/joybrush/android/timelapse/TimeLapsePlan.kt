package cc.joycreator.joybrush.android.timelapse

/** JB-TIMELAPSE: when a picture is taken. Times in ms. */
class TimeLapseRhythm {
    var owed = 0
        private set
    private var since = 0L
    /** The first mark of a visit gets its picture at once, before a quick second one joins it. */
    private var first = true

    fun changed(now: Long) { if (owed++ == 0) since = now }
    fun taken(shown: Int) { first = false; owed = (owed - shown).coerceAtLeast(0) }
    fun forget() { owed = 0 }

    /**
     * How long the pen must rest before the next picture, when one in [every] changes is kept: null when none is due. Someone who
     * never rests gets one in the gap after the tenth stroke, or after 15 s: 0.
     */
    fun wait(now: Long, every: Int): Long? = when {
        owed < every || owed == 0 -> null
        first || owed >= maxOf(MANY, every) || now - since >= LONG_MS -> 0
        else -> REST_MS
    }

    companion object {
        const val REST_MS = 700L
        private const val MANY = 10
        private const val LONG_MS = 15_000L
    }
}

/**
 * JB-TIMELAPSE: the one frame all pictures are seen in. [pages] are where the page lay in the drawing at each picture (x, y, width,
 * height). A page that was cropped or made larger keeps its paint where it was and only its edges move; a board that was moved as a
 * whole took its paint along, so that is no change. Nothing jumps and nothing is stretched.
 */
class TimeLapseFrame(pages: List<IntArray>) {
    private val at: List<IntArray>
    val x: Int
    val y: Int
    val w: Int
    val h: Int

    init {
        require(pages.isNotEmpty())
        val out = ArrayList<IntArray>(pages.size)
        var dx = 0
        var dy = 0
        for (i in pages.indices.reversed()) {
            val p = pages[i]
            pages.getOrNull(i + 1)?.let { n -> if (n[2] == p[2] && n[3] == p[3]) { dx += n[0] - p[0]; dy += n[1] - p[1] } }
            out += intArrayOf(p[0] + dx, p[1] + dy, p[2], p[3])
        }
        at = out.asReversed()
        x = at.minOf { it[0] }
        y = at.minOf { it[1] }
        w = at.maxOf { it[0] + it[2] } - x
        h = at.maxOf { it[1] + it[3] } - y
    }

    /** Where picture [i] lies in the frame: left, top, right, bottom as shares of it. */
    fun place(i: Int): FloatArray = at[i].let { p ->
        floatArrayOf((p[0] - x) / w.toFloat(), (p[1] - y) / h.toFloat(), (p[0] + p[2] - x) / w.toFloat(), (p[1] + p[3] - y) / h.toFloat())
    }

    /** The film's picture: even sides, [longSide] at most, no side under [least]. */
    fun filmSize(longSide: Int = 960, least: Int = 240): IntArray {
        val by = minOf(1.0, longSide / maxOf(w, h).toDouble())
        fun even(v: Int) = (Math.round(v * by / 2).toInt() * 2).coerceAtLeast(least)
        return intArrayOf(even(w), even(h))
    }
}

/** JB-TIMELAPSE: a film's timing at [FPS] pictures a second: which pictures, and for how many of the film's each. */
object TimeLapseFilm {
    const val FPS = 30
    private const val HELD = FPS * 3 / 2
    /** "All of it": this many a second. */
    private const val EACH = FPS / 8

    /** Index and count, in order. [seconds] null: every picture, each as long as the other. The last is held a moment. */
    fun plan(pictures: Int, seconds: Int?): List<IntArray> {
        require(pictures > 0)
        val out = ArrayList<IntArray>()
        if (seconds == null) for (i in 0 until pictures) out += intArrayOf(i, EACH)
        else {
            val frames = seconds * FPS - HELD
            for (f in 0 until frames) {
                val i = (f.toLong() * pictures / frames).toInt()
                if (out.lastOrNull()?.get(0) == i) out.last()[1]++ else out += intArrayOf(i, 1)
            }
            if (out.last()[0] != pictures - 1) out += intArrayOf(pictures - 1, 0)
        }
        out.last()[1] += HELD
        return out
    }

    val LENGTHS = listOf(15, 30)

    /** Whether so few pictures fill [seconds] without any standing longer than a second (the last, held, aside). */
    fun moves(pictures: Int, seconds: Int): Boolean = pictures * FPS >= seconds * FPS - HELD

    fun seconds(pictures: Int): Int = Math.round(plan(pictures, null).sumOf { it[1] } / FPS.toFloat())
}
