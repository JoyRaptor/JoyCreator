package cc.joycreator.joybrush.android.chrome

/**
 * TAB-b: where the layer column may float (pure, for the JVM test).
 *
 * The column lives on the right edge under the top bar. On a wide window, hold its grip and drag to float it anywhere
 * over the drawing: [clampX] keeps it inside the window (it can go left as far as its own left edge allows, never past
 * the right edge), [clampY] keeps it below its place under the top bar and above the bottom. Let go within [SNAP_DP]
 * of the right edge and [settleX] puts it back on the edge, where the strip, the tilt pad and the panels make room
 * for it again ([edgeInset]); while it floats they do not, since it no longer covers the edge.
 */
object ColumnFloat {

    /** Let go this close to the right edge (dp) and the column docks again. */
    const val SNAP_DP = 48f

    /** translationX: 0 on the edge, at most [leftPx] to the left (the column's own left in its parent). */
    fun clampX(tx: Float, leftPx: Int): Float = tx.coerceIn(-leftPx.coerceAtLeast(0).toFloat(), 0f)

    /** translationY: from its place under the top bar down to [roomPx] (parent height − its height − its top). */
    fun clampY(ty: Float, roomPx: Int): Float = ty.coerceIn(0f, roomPx.coerceAtLeast(0).toFloat())

    /** Where the column rests once let go: back on the edge when it is within [snapPx] of it. */
    fun settleX(tx: Float, snapPx: Float): Float = if (-tx < snapPx) 0f else tx

    /** True while the column floats off the edge. */
    fun floating(tx: Float): Boolean = tx < 0f

    /** How much of the right edge the column takes: its width when docked, nothing while it floats. */
    fun edgeInset(open: Boolean, widthPx: Int, tx: Float): Int = if (open && !floating(tx)) widthPx else 0
}
