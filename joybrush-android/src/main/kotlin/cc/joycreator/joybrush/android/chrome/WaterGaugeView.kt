package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils

/**
 * The water gauge in the tilt pad's top-right corner (UI-JBRAND §K "Water gauge"), shown only while a watercolour brush
 * is in hand. A drop whose water is the brush's water ([WaterGaugeModel]): it sits at the brush's Water step, falls
 * during a stroke, rises back on pen up with a faint tick at the stroke's lowest point, and can be scrubbed: a finger
 * drags down for a drier brush, up for a wetter one, naming the step while it drags.
 *
 * The drop shape is ART-1's `ic_jb_drop` once it arrives (drawn as the outline, with the water clipped inside); until
 * then a drawn drop stands in.
 */
@SuppressLint("ViewConstructor")
class WaterGaugeView(private val kit: ChromeKit) : View(kit.context) {

    /** The finger set a new Water step (0 dry .. 4 runny). */
    var onStep: ((Int) -> Unit)? = null

    /** The step name to show while scrubbing; null when the finger lets go. */
    var onScrubName: ((String?) -> Unit)? = null

    private var model = WaterGaugeModel(2)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val drop = Path()
    private val box = RectF()
    private var lastY = 0f

    init {
        isClickable = true
        isFocusable = true
        relabel()
    }

    private fun relabel() = kit.label(this,
        "Water: ${cc.joycreator.joybrush.core.media.WETNESS[model.step].name}. The brush's water now; it drops as you paint. Drag down for a drier brush, up for a wetter one")

    /** The brush in hand: its Water step, or null when it is not a watercolour brush (the gauge hides). */
    fun setBrush(step: Int?) {
        if (step == null) { visibility = GONE; return }
        visibility = VISIBLE
        if (model.scrub == null && step != model.step) { model.setStep(step); relabel() }
        invalidate()
    }

    /** The brush's water during a stroke, in the engine's units. */
    fun live(water: Double) { model.live(water); invalidate() }

    /**
     * Where the brush's water is read during a stroke (null between strokes). While the gauge shows it is read about
     * 20 times a second, a cheap read of one number; the change from a reading to null is the pen coming up.
     */
    var liveSource: (() -> Double?)? = null
    private var inStroke = false
    private val poll = object : Runnable {
        override fun run() {
            val w = liveSource?.invoke()
            if (w != null) { inStroke = true; live(w) } else if (inStroke) { inStroke = false; strokeEnded() }
            if (isAttachedToWindow && visibility == VISIBLE) postDelayed(this, POLL_MS)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        removeCallbacks(poll)
        if (isVisible) post(poll)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(poll)
        super.onDetachedFromWindow()
    }

    fun strokeEnded() { model.strokeEnded(SystemClock.uptimeMillis()); invalidate() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastY = e.rawY
                model.scrubStart()
                onScrubName?.invoke(model.scrubName())
            }
            MotionEvent.ACTION_MOVE -> {
                model.scrubBy(e.rawY - lastY, kit.dp(PX_PER_STEP_DP))
                lastY = e.rawY
                onScrubName?.invoke(model.scrubName())
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                onScrubName?.invoke(null)
                model.scrubEnd()?.let { onStep?.invoke(it); relabel() }
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val pad = kit.dp(2f)
        box.set(pad, pad, width - pad, height - pad)
        val art = JbArt.drawable(context, JbArt.DROP)
        drop.reset()
        if (art == null) {
            // A drawn drop: a point at the top, round at the bottom.
            val cx = box.centerX()
            val r = box.width() * 0.36f
            val cy = box.bottom - r
            drop.moveTo(cx, box.top)
            drop.cubicTo(cx + r * 0.25f, box.top + r * 0.9f, cx + r, cy - r * 0.55f, cx + r, cy)
            drop.arcTo(RectF(cx - r, cy - r, cx + r, cy + r), 0f, 180f)
            drop.cubicTo(cx - r, cy - r * 0.55f, cx - r * 0.25f, box.top + r * 0.9f, cx, box.top)
            drop.close()
        } else {
            drop.addRect(box, Path.Direction.CW)
        }
        // Water: the JoyBrush blue, clipped to the drop, up to the level.
        val level = model.level(now)
        val top = box.bottom - box.height() * level
        val save = c.save()
        c.clipPath(drop)
        paint.style = Paint.Style.FILL
        paint.color = kit.stripDark()
        c.drawRect(box, paint)
        paint.color = ColorUtils.setAlphaComponent(kit.p.roomEnd, 230)
        c.drawRect(box.left, top, box.right, box.bottom, paint)
        model.tick(now)?.let { t ->
            val y = box.bottom - box.height() * t
            paint.color = kit.ink(0.55f)
            c.drawRect(box.left, y - kit.dp(0.5f), box.right, y + kit.dp(0.5f), paint)
        }
        c.restoreToCount(save)
        if (art != null) {
            art.setTint(kit.p.drawerInk)
            art.setBounds(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
            art.draw(c)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.dp(1f)
            paint.color = kit.ink(if (model.scrub != null) 0.95f else 0.7f)
            c.drawPath(drop, paint)
        }
        if (model.animating(now)) postInvalidateOnAnimation()
    }

    companion object {
        const val SIZE_DP = 20f
        /** How far a finger drags for one Water step: the same thumb travel as the strip's size and opacity drags. */
        const val PX_PER_STEP_DP = 18f
        private const val POLL_MS = 50L
    }
}
