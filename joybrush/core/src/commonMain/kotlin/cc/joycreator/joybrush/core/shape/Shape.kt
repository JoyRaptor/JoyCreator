package cc.joycreator.joybrush.core.shape

/** A point in document (or, inside the recogniser, screen) px. */
data class Pt(val x: Double, val y: Double)

/** A perfect shape that a rough stroke was recognised as (JB-2.10). All values in document px. */
sealed class Shape {
    data class Line(val a: Pt, val b: Pt) : Shape()

    /** Circle when rx == ry. rotation in radians. */
    data class Ellipse(val center: Pt, val rx: Double, val ry: Double, val rotation: Double) : Shape()

    /** Arc of a circle from startAngle sweeping sweep radians (sign = direction drawn). */
    data class Arc(val center: Pt, val radius: Double, val startAngle: Double, val sweep: Double) : Shape()

    /** One smooth curve from [a] to [d], bent toward [b] and [c] (a cubic). */
    data class Curve(val a: Pt, val b: Pt, val c: Pt, val d: Pt) : Shape() {
        fun at(t: Double): Pt {
            val u = 1 - t
            val p = u * u * u; val q = 3 * u * u * t; val r = 3 * u * t * t; val s = t * t * t
            return Pt(p * a.x + q * b.x + r * c.x + s * d.x, p * a.y + q * b.y + r * c.y + s * d.y)
        }
    }

    /** Closed polygon with corners in drawing order: triangle (3) or rectangle/quad (4). */
    data class Polygon(val corners: List<Pt>) : Shape()

    /** A straight arrow in one stroke: [tail] to [tip], out to [first], back to the tip and out to [second]. */
    data class Arrow(val tail: Pt, val tip: Pt, val first: Pt, val second: Pt) : Shape() {
        /** The way the pen goes over it. */
        val way: List<Pt> get() = listOf(tail, tip, first, tip, second)
    }
}
