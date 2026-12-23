package cc.joycreator.joybrush.android.picture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot

/**
 * JBF-a (owner's pick B, 12-23): the quiet line in the middle of an empty page, "Draw, or start from a photo".
 *
 * It never takes a stroke. A touch that lands on it is held for a moment: a quick tap that stays put opens the photos, and
 * anything else (it moves, it stays down, a second finger or the pen joins) goes to the page from its first point on, with
 * its own times ([StartTouch]). It goes when paint lands and only comes back, slowly, when the page is empty again.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class StartLine(context: Context, ink: Int, ground: Int, onPhoto: () -> Unit) : LinearLayout(context) {
    /** What the page says and what the screen says: the line shows only when both allow it. */
    private var blank = false
    private var allowed = false
    /** Counts the strokes begun, so an answer asked for before one never brings the line back over it. */
    private var strokes = 0
    private var shownOnce = false
    val showing: Boolean get() = blank && allowed

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val d = resources.displayMetrics.density
        setPadding((14 * d).toInt(), (10 * d).toInt(), (16 * d).toInt(), (10 * d).toInt())
        background = GradientDrawable().apply {
            setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ground, 153)); cornerRadius = 24 * d
        }
        addView(ImageView(context).apply {
            setImageResource(com.fadcam.studiokit.R.drawable.ic_board_image)
            setColorFilter(ink)
        }, LayoutParams((18 * d).toInt(), (18 * d).toInt()).apply { marginEnd = (8 * d).toInt() })
        addView(TextView(context).apply { text = WORDS; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f) })
        contentDescription = WORDS
        visibility = GONE
        // A screen reader's or a keyboard's click; a finger's or a pen's tap comes through [StartTouch].
        setOnClickListener { onPhoto() }
    }

    // The page under it gets every touch and the pen's hover (the brush's outline shows over the line too).
    override fun onTouchEvent(event: MotionEvent) = false
    override fun onHoverEvent(event: MotionEvent) = false

    /** Taken before asking the page whether it is blank, and handed back with the answer ([pageIs]). */
    fun question(): Int = strokes

    /** The page's answer to a [question]. A "blank" from before a stroke began is out of date. */
    fun pageIs(blank: Boolean, asked: Int) {
        if (blank && asked != strokes) return
        if (this.blank != blank) { this.blank = blank; settle() }
    }

    /** Paint is landing now. */
    fun strokeBegins() {
        strokes++
        if (blank) { blank = false; settle() }
    }

    /** The screen's side: not in Kids, the buttons showing, nothing open over it. */
    fun allow(on: Boolean) {
        if (allowed != on) { allowed = on; settle() }
    }

    private fun settle() {
        animate().cancel()
        if (!showing) {
            if (visibility != VISIBLE) return
            animate().alpha(0f).setStartDelay(0L).setDuration(90L).withEndAction { if (!showing) visibility = GONE }.start()
            return
        }
        if (visibility != VISIBLE) alpha = 0f
        visibility = VISIBLE
        // Back after an Undo: later and slower, so it does not jump at a hand that is about to draw again.
        animate().alpha(1f).setStartDelay(if (shownOnce) 700L else 0L).setDuration(if (shownOnce) 600L else 200L).start()
        shownOnce = true
    }

    /** True when a touch at [x], [y] (this view's parent's px) is on the line: it can be seen, and nothing lies over it there. */
    fun takesTouchAt(x: Float, y: Float): Boolean {
        val host = parent as? ViewGroup ?: return false
        if (!hits(this, x, y)) return false
        if (!showing || alpha < 0.5f) { said("not to be seen yet ($showing, $alpha)"); return false }
        for (i in host.indexOfChild(this) + 1 until host.childCount) {
            val v = host.getChildAt(i)
            if (v.visibility != View.VISIBLE || v.alpha == 0f || !hits(v, x, y)) continue
            // The see-through full-screen layers (the drag readout) take no touches.
            if (v.isClickable || v.width < host.width - host.paddingLeft - host.paddingRight || v.height < host.height - host.paddingTop - host.paddingBottom) { said("under ${v.javaClass.simpleName} ${v.width}x${v.height}"); return false }
        }
        return true
    }

    private fun said(why: String) { android.util.Log.i("JoyBrushPage", "a touch on the empty page's words goes to the page: $why") }

    private fun hits(v: View, x: Float, y: Float) = x >= v.x && x < v.x + v.width && y >= v.y && y < v.y + v.height

    companion object {
        const val WORDS = "Draw, or start from a photo"
    }
}

/**
 * Holds a touch that landed on the [StartLine] until it is clear what it is: a quick tap that stays put is [tapped]; anything
 * else is given to [page] from its first point, every event as it came. Main thread.
 */
class StartTouch(
    context: Context,
    private val lands: (MotionEvent) -> Boolean,
    private val page: (MotionEvent) -> Unit,
    private val tapped: () -> Unit,
) {
    private val held = ArrayList<MotionEvent>()
    private val fingerSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val penSlop = 3f * context.resources.displayMetrics.density
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val tooLong = Runnable { said("held too long"); give() }

    /** True: the event is held, or was the tap. False: it goes to the page as always, after anything held before it. */
    fun seen(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            give()
            if (!lands(e)) return false
            held += MotionEvent.obtain(e)
            ui.postDelayed(tooLong, TAP_MS)
            return true
        }
        val first = held.firstOrNull() ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_CANCEL -> { drop(); return true }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP ->
                if (e.eventTime - first.eventTime < TAP_MS && !moved(first, e)) {
                    if (e.actionMasked == MotionEvent.ACTION_UP) { drop(); tapped() } else held += MotionEvent.obtain(e)
                    return true
                }
        }
        said("moved or slow: ${e.eventTime - first.eventTime} ms, ${e.x - first.x}, ${e.y - first.y}, action ${e.actionMasked}")
        give()
        return false
    }

    private fun said(why: String) { android.util.Log.i("JoyBrushPage", "a touch on the empty page's words is a stroke: $why") }

    private fun moved(first: MotionEvent, e: MotionEvent): Boolean {
        val slop = if (first.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER) fingerSlop else penSlop
        for (h in 0 until e.historySize) if (hypot(e.getHistoricalX(h) - first.x, e.getHistoricalY(h) - first.y) > slop) return true
        return hypot(e.x - first.x, e.y - first.y) > slop
    }

    private fun give() {
        ui.removeCallbacks(tooLong)
        if (held.isEmpty()) return
        val all = held.toList()
        held.clear()
        for (h in all) { page(h); h.recycle() }
    }

    private fun drop() {
        ui.removeCallbacks(tooLong)
        held.forEach { it.recycle() }
        held.clear()
    }

    companion object {
        /** Longer than this on the line is a stroke or a hold, not a tap. */
        const val TAP_MS = 300L
    }
}
