package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.abs
import kotlin.math.hypot

/**
 * DAY-5: a paint selection made of several loops: one more added, a piece cut out, or everything but it.
 *
 * A selection stays ONE list of points, so the box, Bend, Copy and the clip carry it as they always did. Several contours
 * are strung on it: the first closed (its first point said again), then for each other one a step to it, round it, and the
 * same step back to the first point. The steps there and back enclose nothing, and a hole runs the other way round, so
 * [SelectionMask.polygon]'s winding rule fills exactly the shape. Moving every point through one map keeps all of that.
 */
object LoopShapes {
    fun add(a: List<Pt>, b: List<Pt>): List<Pt> = trace(SelectionMask.polygon(a).add(SelectionMask.polygon(b)))

    /** [a] without [b]; empty when nothing is left. */
    fun cut(a: List<Pt>, b: List<Pt>): List<Pt> = trace(SelectionMask.polygon(a).subtract(SelectionMask.polygon(b)))

    /** The rest of [within]. */
    fun rest(a: List<Pt>, within: RectPx): List<Pt> = trace(SelectionMask.polygon(a).invert(within))

    /** The contours [loop] is strung from; one that was never strung is itself. */
    fun contours(loop: List<Pt>): List<List<Pt>> {
        if (loop.size < 3) return listOf(loop)
        val home = loop[0]
        val out = ArrayList<List<Pt>>()
        var at = 0
        while (at < loop.size) {
            var end = at + 1
            while (end < loop.size && loop[end] != loop[at]) end++
            if (end >= loop.size) { if (out.isEmpty()) return listOf(loop); break }
            out += loop.subList(at, end)
            at = end + 1
            if (out.size > 1) { if (at < loop.size && loop[at] == home) at++ else break }
        }
        // a hand-drawn loop may touch its own start; only a list strung here uses every point up
        return if (at >= loop.size) out else listOf(loop)
    }

    fun strung(contours: List<List<Pt>>): List<Pt> {
        val all = contours.filter { it.size >= 3 }
        if (all.size <= 1) return all.firstOrNull().orEmpty()
        val out = ArrayList<Pt>(all.sumOf { it.size + 2 })
        val home = all[0][0]
        out += all[0]; out += home
        for (c in all.drop(1)) { out += c; out += c[0]; out += home }
        return out
    }

    /** The outline of what [mask] covers by at least half, strung. */
    fun trace(mask: SelectionMask, near: Double = NEAR, speck: Double = SPECK): List<Pt> = traced(rings(mask), near, speck)

    /** The same of contours found before ([rings], [Edges.rings]). */
    internal fun traced(rings: List<List<IntArray>>, near: Double, speck: Double): List<Pt> = strung(shaped(rings, near, speck))

    // A corner's four edges out of it: right, down, left, up. The inside is on the right hand of each.
    private const val E = 1; private const val S = 2; private const val W = 4; private const val N = 8

    private fun corner(x: Int, y: Int) = (x.toLong() shl 32) or (y.toLong() and 0xFFFFFFFFL)

    /** The sides of taken pixels that have nothing taken beyond them. */
    internal class Edges {
        private val edges = HashMap<Long, Int>()
        private fun put(x: Int, y: Int, way: Int) { val k = corner(x, y); edges[k] = (edges[k] ?: 0) or way }
        fun above(px: Int, py: Int) = put(px, py, E)
        fun rightOf(px: Int, py: Int) = put(px + 1, py, S)
        fun below(px: Int, py: Int) = put(px + 1, py + 1, W)
        fun leftOf(px: Int, py: Int) = put(px, py + 1, N)

        /** The contours they make, pixel step by pixel step. Uses the edges up. */
        fun rings(): List<List<IntArray>> {
            val found = ArrayList<List<IntArray>>()
            // Every contour has a corner an edge leaves to the right from; the edges come in no order, so starts are sorted.
            for (start in edges.keys.sortedWith(compareBy<Long> { it.toInt() }.thenBy { (it shr 32).toInt() })) {
                while ((edges[start] ?: 0) != 0) {
                    var x = (start shr 32).toInt(); var y = start.toInt()
                    val ring = ArrayList<IntArray>()
                    var way = 0
                    do {
                        val here = corner(x, y)
                        val out = edges.getValue(here)
                        // Two ways out where two pixels meet at a point: turn right, which keeps them apart.
                        val next = if (way == 0) out and -out else turns(way).first { out and it != 0 }
                        edges[here] = out and next.inv()
                        if (next != way) ring += intArrayOf(x, y)
                        way = next
                        when (way) { E -> x++; S -> y++; W -> x--; else -> y-- }
                    } while (corner(x, y) != start)
                    found += ring
                }
            }
            return found
        }
    }

    /** The contours of what [mask] covers by at least half. */
    internal fun rings(mask: SelectionMask): List<List<IntArray>> {
        val s = Tiles.SIZE
        val edges = Edges()
        for ((key, t) in mask.tiles) {
            val ox = Tiles.tx(key) * s; val oy = Tiles.ty(key) * s
            for (y in 0 until s) for (x in 0 until s) {
                if (t[y * s + x] >= 0) continue   // under half: a byte over 127 reads negative
                val px = ox + x; val py = oy + y
                fun open(dx: Int, dy: Int): Boolean {
                    val nx = x + dx; val ny = y + dy
                    return if (nx in 0 until s && ny in 0 until s) t[ny * s + nx] >= 0 else mask.coverage(px + dx, py + dy) < 128
                }
                if (open(0, -1)) edges.above(px, py)
                if (open(1, 0)) edges.rightOf(px, py)
                if (open(0, 1)) edges.below(px, py)
                if (open(-1, 0)) edges.leftOf(px, py)
            }
        }
        return edges.rings()
    }

    private fun shaped(rings: List<List<IntArray>>, near: Double, speck: Double): List<List<Pt>> {
        val found = ArrayList<List<Pt>>()
        for (ring in rings) if (abs(area(ring)) >= speck) found += simplified(ring, near)
        // the largest first: it is the one the rest hang from
        return found.sortedByDescending { abs(areaOf(it)) }
    }

    private fun turns(way: Int): IntArray = when (way) {
        E -> intArrayOf(S, E, N); S -> intArrayOf(W, S, E); W -> intArrayOf(N, W, S); else -> intArrayOf(E, N, W)
    }

    private fun area(r: List<IntArray>): Double {
        var a = 0.0
        for (i in r.indices) { val p = r[i]; val q = r[(i + 1) % r.size]; a += p[0].toDouble() * q[1] - q[0].toDouble() * p[1] }
        return a / 2
    }

    private fun areaOf(r: List<Pt>): Double {
        var a = 0.0
        for (i in r.indices) { val p = r[i]; val q = r[(i + 1) % r.size]; a += p.x * q.y - q.x * p.y }
        return a / 2
    }

    /** Pixel steps back into the line that made them: short steps give their middles, long straight sides keep their ends. */
    private fun simplified(ring: List<IntArray>, near: Double): List<Pt> {
        val pts = ArrayList<Pt>(ring.size)
        fun put(x: Double, y: Double) { val p = Pt(x, y); if (pts.lastOrNull() != p) pts += p }
        for (i in ring.indices) {
            val a = ring[i]; val b = ring[(i + 1) % ring.size]
            if (abs(b[0] - a[0]) + abs(b[1] - a[1]) >= LONG) { put(a[0].toDouble(), a[1].toDouble()); put(b[0].toDouble(), b[1].toDouble()) }
            else put((a[0] + b[0]) / 2.0, (a[1] + b[1]) / 2.0)
        }
        if (pts.size > 1 && pts.first() == pts.last()) pts.removeAt(pts.size - 1)
        if (pts.size < 5) return pts
        var far = 0; var most = 0.0
        for (i in pts.indices) { val d = hypot(pts[i].x - pts[0].x, pts[i].y - pts[0].y); if (d > most) { most = d; far = i } }
        val keep = BooleanArray(pts.size); keep[0] = true; keep[far] = true
        thin(pts, 0, far, keep, near); thin(pts, far, pts.size, keep, near)
        val out = pts.filterIndexed { i, _ -> keep[i] }
        return if (out.size >= 3) out else pts
    }

    /** Douglas-Peucker from [from] to [to] (one past the end is the start again), without recursion: outlines are long. */
    private fun thin(pts: List<Pt>, from: Int, to: Int, keep: BooleanArray, near: Double) {
        val todo = ArrayDeque<IntArray>().apply { add(intArrayOf(from, to)) }
        while (todo.isNotEmpty()) {
            val (i, j) = todo.removeLast()
            if (j - i < 2) continue
            val a = pts[i]; val b = pts[j % pts.size]
            val dx = b.x - a.x; val dy = b.y - a.y; val n = hypot(dx, dy)
            var worst = -1; var off = near
            for (k in i + 1 until j) {
                val p = pts[k]
                val d = if (n < 1e-9) hypot(p.x - a.x, p.y - a.y) else abs((p.x - a.x) * dy - (p.y - a.y) * dx) / n
                if (d > off) { off = d; worst = k }
            }
            if (worst >= 0) { keep[worst] = true; todo.add(intArrayOf(i, worst)); todo.add(intArrayOf(worst, j)) }
        }
    }

    private const val LONG = 8
    internal const val NEAR = 0.6
    /** Smaller than this (px) is a crumb left where two edges nearly met. */
    private const val SPECK = 6.0
}
