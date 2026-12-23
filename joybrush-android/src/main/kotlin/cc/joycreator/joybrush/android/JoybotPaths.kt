package cc.joycreator.joybrush.android

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact vector shapes for Joybot's drawing hands (P111: the AI draws logos and geometric art with our own vector tools):
 * SVG path data (M L H V C S Q T A Z, absolute and relative) and the geometric shapes a logo is made of (star, regular
 * polygon, arc). Pure: points come back in the caller's units (Joybot uses percent of the page), curves flattened finely
 * enough that the caller's own densify step only fills straight runs. Each subpath is one list (one stroke).
 */
object JoybotPaths {

    class PathError(message: String) : IllegalArgumentException(message)

    /**
     * Straight pieces a curve [len] units long is drawn with. A turn of up to a full circle strays from its curve by at most
     * 2 pi len / (8 n n), so n grows with the root of the length: a 1% circle keeps its flat sides under 0.0025 units (a
     * tenth of a pixel on a 4000 px page) as a 100% one does. At 1.5 pieces a unit, small circles came out as octagons and a
     * huge one took millions of points.
     */
    private fun pieces(len: Float): Int = max(8, kotlin.math.ceil(18.0 * sqrt(len.toDouble())).toInt())

    /** SVG path data to subpaths. Throws [PathError] with a plain sentence on anything it can't read. */
    fun svg(d: String): List<List<Pair<Float, Float>>> {
        val t = tokens(d)
        if (t.isEmpty()) throw PathError("The path is empty: give SVG path data like “M 10 10 L 90 10 L 50 80 Z”.")
        if (t[0] !is Char || (t[0] as Char).uppercaseChar() != 'M') throw PathError("A path starts with M (move to).")
        val out = ArrayList<MutableList<Pair<Float, Float>>>()
        var cur: MutableList<Pair<Float, Float>>? = null
        var x = 0f; var y = 0f
        var sx = 0f; var sy = 0f
        var lastCtrlX = 0f; var lastCtrlY = 0f
        var lastCmd = ' '
        var i = 0
        var cmd = ' '
        fun num(): Float {
            val v = t.getOrNull(i) as? Float ?: throw PathError("“$cmd” is missing a number in the path.")
            i++
            return v
        }
        fun add(px: Float, py: Float) { cur!!.add(px to py) }
        while (i < t.size) {
            val tok = t[i]
            if (tok is Char) { cmd = tok; i++ } else if (cmd == ' ') throw PathError("A path starts with M (move to).")
            val rel = cmd.isLowerCase()
            val ox = if (rel) x else 0f; val oy = if (rel) y else 0f
            when (cmd.uppercaseChar()) {
                'M' -> {
                    x = ox + num(); y = oy + num()
                    cur = mutableListOf(x to y); out.add(cur)
                    sx = x; sy = y
                    cmd = if (rel) 'l' else 'L'       // more pairs after a move are lines
                    lastCmd = 'M'; continue
                }
                'L' -> { x = ox + num(); y = oy + num(); add(x, y) }
                'H' -> { x = ox + num(); add(x, y) }
                'V' -> { y = (if (rel) y else 0f) + num(); add(x, y) }
                'C' -> {
                    val x1 = ox + num(); val y1 = oy + num(); val x2 = ox + num(); val y2 = oy + num()
                    val ex = ox + num(); val ey = oy + num()
                    cubic(cur!!, x, y, x1, y1, x2, y2, ex, ey)
                    lastCtrlX = x2; lastCtrlY = y2; x = ex; y = ey
                }
                'S' -> {
                    val smooth = lastCmd == 'C' || lastCmd == 'S'
                    val x1 = if (smooth) 2 * x - lastCtrlX else x; val y1 = if (smooth) 2 * y - lastCtrlY else y
                    val x2 = ox + num(); val y2 = oy + num(); val ex = ox + num(); val ey = oy + num()
                    cubic(cur!!, x, y, x1, y1, x2, y2, ex, ey)
                    lastCtrlX = x2; lastCtrlY = y2; x = ex; y = ey
                }
                'Q' -> {
                    val qx = ox + num(); val qy = oy + num(); val ex = ox + num(); val ey = oy + num()
                    quad(cur!!, x, y, qx, qy, ex, ey)
                    lastCtrlX = qx; lastCtrlY = qy; x = ex; y = ey
                }
                'T' -> {
                    val smooth = lastCmd == 'Q' || lastCmd == 'T'
                    val qx = if (smooth) 2 * x - lastCtrlX else x; val qy = if (smooth) 2 * y - lastCtrlY else y
                    val ex = ox + num(); val ey = oy + num()
                    quad(cur!!, x, y, qx, qy, ex, ey)
                    lastCtrlX = qx; lastCtrlY = qy; x = ex; y = ey
                }
                'A' -> {
                    val rx = num(); val ry = num(); val rot = num(); val large = num() != 0f; val sweep = num() != 0f
                    val ex = ox + num(); val ey = oy + num()
                    arcTo(cur!!, x, y, rx, ry, rot, large, sweep, ex, ey)
                    x = ex; y = ey
                }
                'Z' -> {
                    if (cur!!.last() != (sx to sy)) add(sx, sy)
                    x = sx; y = sy
                    // drawing on without an M starts a new stroke at the start point (an unused one is dropped below)
                    cur = mutableListOf(sx to sy); out.add(cur)
                    lastCmd = 'Z'
                    // Z takes no numbers: a number straight after it would loop here for ever
                    if (i < t.size && t[i] !is Char) throw PathError("Z takes no numbers; start the next part with M.")
                    continue
                }
                else -> throw PathError("I can't read “$cmd” in a path. I know M L H V C S Q T A Z.")
            }
            lastCmd = cmd.uppercaseChar()
        }
        val strokes = out.filter { it.size >= 2 }
        if (strokes.isEmpty()) throw PathError("The path has nothing to draw: give at least one line or curve after M.")
        return strokes
    }

    /** A star: [points] tips at radius [r] around ([cx],[cy]), the inner corners at [inner] of r. Closed. */
    fun star(cx: Float, cy: Float, r: Float, points: Int, inner: Float, ry: Float = r): List<Pair<Float, Float>> {
        if (points < 3 || points > 64) throw PathError("A star has 3 to 64 points.")
        if (inner <= 0f || inner >= 1f) throw PathError("A star's inner size is between 0 and 1 of its size.")
        val out = ArrayList<Pair<Float, Float>>()
        for (k in 0..points * 2) {
            val a = -PI / 2 + PI * k / points
            val f = if (k % 2 == 0) 1f else inner
            out.add((cx + r * f * cos(a)).toFloat() to (cy + ry * f * sin(a)).toFloat())
        }
        return out
    }

    /** A regular polygon with [sides] sides, a corner at the top. Closed. */
    fun regular(cx: Float, cy: Float, r: Float, sides: Int, ry: Float = r): List<Pair<Float, Float>> {
        if (sides < 3 || sides > 64) throw PathError("A regular shape has 3 to 64 sides.")
        return (0..sides).map { k ->
            val a = -PI / 2 + 2 * PI * k / sides
            (cx + r * cos(a)).toFloat() to (cy + ry * sin(a)).toFloat()
        }
    }

    /** An open arc of a circle, degrees clockwise from 3 o'clock (screen y-down), from [startDeg] to [endDeg]. */
    fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, endDeg: Float, ry: Float = r): List<Pair<Float, Float>> {
        val span = endDeg - startDeg
        if (span == 0f) throw PathError("An arc needs different start and end angles.")
        val turns = max(1.0, abs(span) / 360.0)   // each turn keeps a circle's own pieces
        val steps = kotlin.math.ceil(turns * pieces((min(abs(span) / 360.0, 1.0) * 2 * PI * max(r, ry)).toFloat())).toInt()
        return (0..steps).map { k ->
            val a = Math.toRadians((startDeg + span * k / steps).toDouble())
            (cx + r * cos(a)).toFloat() to (cy + ry * sin(a)).toFloat()
        }
    }

    // ------------------------------------------------------------------ internals

    /** Ten thousand pages away: past it a place is a mistake, and Float can no longer tell two pixels apart. */
    private const val TOO_BIG = 1_000_000f

    private fun tokens(d: String): List<Any> {
        val out = ArrayList<Any>()
        val re = Regex("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
        var last = 0
        var arc = false; var place = -1
        for (m in re.findAll(d)) {
            val gap = d.substring(last, m.range.first)
            if (gap.any { !it.isWhitespace() && it != ',' }) throw PathError("I can't read “${gap.trim()}” in the path.")
            val v = m.value
            last = m.range.last + 1
            if (v.length == 1 && v[0].isLetter()) { out.add(v[0]); place = -1; arc = v[0] == 'A' || v[0] == 'a'; continue }
            place++
            // an arc's 4th and 5th numbers are flags, one digit each, and may run into what follows ("0 01.5.5" = 0, 0, 1.5, .5)
            var rest = v
            while (arc && place % 7 in 3..4 && rest.length > 1 && (rest[0] == '0' || rest[0] == '1')) {
                out.add(if (rest[0] == '1') 1f else 0f); rest = rest.substring(1); place++
            }
            // what is left of ".5.5"-style runs is one number again; anything else was never a number
            val n = rest.toFloatOrNull() ?: throw PathError("I can't read “$v” in the path.")
            if (!n.isFinite() || abs(n) > TOO_BIG) throw PathError("“$v” is too big: 0 to 100 is the page.")
            out.add(n)
        }
        if (d.substring(last).any { !it.isWhitespace() && it != ',' }) throw PathError("I can't read “${d.substring(last).trim()}” in the path.")
        return out
    }

    private fun cubic(o: MutableList<Pair<Float, Float>>, x0: Float, y0: Float, x1: Float, y1: Float,
                      x2: Float, y2: Float, x3: Float, y3: Float) {
        val n = pieces(hypot(x1 - x0, y1 - y0) + hypot(x2 - x1, y2 - y1) + hypot(x3 - x2, y3 - y2))
        for (k in 1..n) {
            val t = k.toFloat() / n; val u = 1 - t
            o.add((u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3) to
                  (u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3))
        }
    }

    private fun quad(o: MutableList<Pair<Float, Float>>, x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
        val n = pieces(hypot(x1 - x0, y1 - y0) + hypot(x2 - x1, y2 - y1))
        for (k in 1..n) {
            val t = k.toFloat() / n; val u = 1 - t
            o.add((u * u * x0 + 2 * u * t * x1 + t * t * x2) to (u * u * y0 + 2 * u * t * y1 + t * t * y2))
        }
    }

    /** SVG's endpoint arc, converted to centre form (SVG 1.1 implementation notes F.6.5). */
    private fun arcTo(o: MutableList<Pair<Float, Float>>, x1: Float, y1: Float, rxIn: Float, ryIn: Float, rotDeg: Float,
                      large: Boolean, sweep: Boolean, x2: Float, y2: Float) {
        var rx = abs(rxIn).toDouble(); var ry = abs(ryIn).toDouble()
        if (rx == 0.0 || ry == 0.0 || (x1 == x2 && y1 == y2)) { o.add(x2 to y2); return }
        val phi = Math.toRadians(rotDeg.toDouble()); val cp = cos(phi); val sp = sin(phi)
        val dx = (x1 - x2) / 2.0; val dy = (y1 - y2) / 2.0
        val xp = cp * dx + sp * dy; val yp = -sp * dx + cp * dy
        val lam = xp * xp / (rx * rx) + yp * yp / (ry * ry)
        if (lam > 1) { val s = sqrt(lam); rx *= s; ry *= s }
        val num = rx * rx * ry * ry - rx * rx * yp * yp - ry * ry * xp * xp
        val den = rx * rx * yp * yp + ry * ry * xp * xp
        var co = sqrt(max(0.0, num / den))
        if (large == sweep) co = -co
        val cxp = co * rx * yp / ry; val cyp = -co * ry * xp / rx
        val cx = cp * cxp - sp * cyp + (x1 + x2) / 2.0
        val cy = sp * cxp + cp * cyp + (y1 + y2) / 2.0
        fun ang(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val a = acos(((ux * vx + uy * vy) / (hypot(ux, uy) * hypot(vx, vy))).coerceIn(-1.0, 1.0))
            return if (ux * vy - uy * vx < 0) -a else a
        }
        val t1 = ang(1.0, 0.0, (xp - cxp) / rx, (yp - cyp) / ry)
        var dt = ang((xp - cxp) / rx, (yp - cyp) / ry, (-xp - cxp) / rx, (-yp - cyp) / ry)
        if (!sweep && dt > 0) dt -= 2 * PI else if (sweep && dt < 0) dt += 2 * PI
        val n = pieces((abs(dt) * max(rx, ry)).toFloat())
        for (k in 1..n) {
            val a = t1 + dt * k / n
            val ex = rx * cos(a); val ey = ry * sin(a)
            o.add((cp * ex - sp * ey + cx).toFloat() to (sp * ex + cp * ey + cy).toFloat())
        }
    }

    private fun hypot(a: Float, b: Float) = kotlin.math.hypot(a.toDouble(), b.toDouble()).toFloat()
}
