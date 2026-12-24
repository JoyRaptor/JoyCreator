package cc.joycreator.joybrush.android.board

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout

/**
 * JBW-6: where the boards' own icons and bars live, over the drawing and under the tool strip and the layer column.
 * Those two are see-through glass, so a board's icon lying under one showed between its tools and read as one of them,
 * though a tap there went to the strip. The export sheet is the same glass in a window of its own, so what it covers is
 * left out too (BRD-sheet), and places are measured on the screen. Nothing of a board is drawn where [covers] stand.
 */
@SuppressLint("ViewConstructor")
class BoardUnderChrome(context: Context, private val covers: () -> List<View>) : FrameLayout(context) {
    /** Where nothing of a board is drawn now. */
    var holes: List<Rect> = emptyList()
        private set
    /** The covers moved, came or went. */
    var onMoved: (() -> Unit)? = null
    private val watch = ViewTreeObserver.OnPreDrawListener { look(); true }

    /** Reads where the covers stand now; draws again when they moved, came or went. */
    fun look() {
        val me = IntArray(2).also { getLocationOnScreen(it) }
        val now = covers().filter { it.isShown && it.alpha > 0f && it.width > 0 }.map { v ->
            val at = IntArray(2).also { v.getLocationOnScreen(it) }
            Rect(at[0] - me[0], at[1] - me[1], at[0] - me[0] + v.width, at[1] - me[1] + v.height)
        }
        if (now != holes) { holes = now; invalidate(); onMoved?.invoke() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnPreDrawListener(watch) }

    override fun onDetachedFromWindow() { viewTreeObserver.removeOnPreDrawListener(watch); super.onDetachedFromWindow() }

    override fun dispatchDraw(canvas: Canvas) {
        val n = canvas.save()
        if (Build.VERSION.SDK_INT >= 26) for (r in holes) canvas.clipOutRect(r)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(n)
    }
}
