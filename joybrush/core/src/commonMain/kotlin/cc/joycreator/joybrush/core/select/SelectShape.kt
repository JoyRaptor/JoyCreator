package cc.joycreator.joybrush.core.select

/**
 * Concepts parity (12-05): the Select drag's shape. LASSO keeps the path as drawn; BOX turns it into the rectangle from
 * where the drag started to where it is now (screen px, so the box is square to the screen even on a turned canvas), in
 * the order top-left, top-right, bottom-right, bottom-left of the drag. Everything after (what a loop takes, the chips,
 * paint or lines) is the same for both.
 */
enum class SelectShape {
    LASSO, BOX;

    /** [points] (x, y pairs) as this shape's loop. */
    fun loop(points: FloatArray): FloatArray {
        if (this == LASSO || points.size < 4) return points
        val x0 = points[0]; val y0 = points[1]
        val x1 = points[points.size - 2]; val y1 = points[points.size - 1]
        return floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1, x0, y0)
    }
}
