package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import cc.joycreator.joybrush.core.media.PaperSlope
import cc.joycreator.joybrush.core.media.PaperTilt

/**
 * The tilt pad (M5.6, owner 2026-10-11; reworked UI-JBRAND §K "Tilt pad", owner 12-04): a small see-through disc in a
 * bottom corner whose puck tips the paper, for the hand that cannot tip the phone. How far the puck is from the middle
 * is how steep the paper is, which way it points is where the paint runs.
 *
 * - A **soft rest circle** the size of the puck marks level; the half-way ring stays faint.
 * - A **toggle** at the pad's lower edge switches **Phone** (the start: the puck shows the phone's tilt; a finger
 *   overrides it, and on release the puck glides back) and **Manual** (the puck stays where it is put; double-tap
 *   levels it, as before). A phone that cannot feel tilt starts in Manual, the toggle hatched ("switched off for now").
 * - The **water gauge** sits in the pad's top-right corner while a watercolour brush is in hand ([WaterGaugeView]).
 *
 * The rules live in [TiltPadModel] and [WaterGaugeModel]. The pad speaks in SCREEN axes (y down); [PaperTiltController]
 * turns that into the page's.
 */
@SuppressLint("ViewConstructor")
class TiltPadView(private val kit: ChromeKit, hasSensor: Boolean = true, startPhone: Boolean = true) : FrameLayout(kit.context) {

    /** The tilt the puck makes, in screen axes ([PaperSlope.FLAT] when it is in the middle or the phone rules). */
    var onPad: ((PaperSlope) -> Unit)? = null

    /** The toggle switched mode: true = Phone. */
    var onModeChanged: ((Boolean) -> Unit)? = null

    val model = TiltPadModel(hasSensor, startPhone)
    private val disc = Disc()
    private val toggle = Toggle()
    val water = WaterGaugeView(kit)
    private val stepName = TextView(context).apply {
        textSize = 11f
        setTextColor(kit.p.drawerInk)
        typeface = JbType.mono(context)
        setShadowLayer(kit.dp(2f), 0f, kit.dp(1f), kit.p.ground)
        visibility = GONE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var wanted = false
    private var chromeShown = true

    /** True while the puck is off the middle: the pad is tipping the paper. */
    val tipped: Boolean get() = model.puck(SystemClock.uptimeMillis(), disc.travel()).let { (x, y) -> PaperTilt.padToSlope(x, y, disc.travel()) != PaperSlope.FLAT }

    val phoneMode: Boolean get() = model.mode == TiltPadModel.Mode.PHONE

    init {
        clipChildren = false
        val s = kit.dpi(SIZE_DP)
        addView(disc, LayoutParams(s, s, Gravity.TOP or Gravity.START))
        // Just inside the disc's lower rim: the pad stays one 72 dp disc, so nothing hangs past its own bounds.
        addView(toggle, LayoutParams(kit.dpi(TOGGLE_DP), kit.dpi(TOGGLE_DP), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = kit.dpi(2f)
        })
        addView(water, LayoutParams(kit.dpi(WaterGaugeView.SIZE_DP), kit.dpi(WaterGaugeView.SIZE_DP), Gravity.TOP or Gravity.END))
        addView(stepName, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
            topMargin = kit.dpi(1f); marginStart = kit.dpi(4f)
        })
        water.onScrubName = { name -> stepName.text = name ?: ""; stepName.visibility = if (name == null) GONE else VISIBLE }
        water.visibility = GONE
        toggle.refresh()
        visibility = GONE
    }

    /** Where the pad sits: the bottom corner on the [left] or right, [endInsetPx] in from that edge (clear of the layer column). */
    fun dock(left: Boolean, endInsetPx: Int) {
        docked = left to endInsetPx
        val lp = (layoutParams as? FrameLayout.LayoutParams) ?: return
        val g = Gravity.BOTTOM or (if (left) Gravity.START else Gravity.END)
        val m = kit.dpi(MARGIN_DP)
        // The pad sits clear of the navigation bar even while the bar is hidden: when it slides back in (a swipe,
        // the Back key) it must never cover the toggle or the puck.
        val nav = navBar()
        val start = (if (left) m + endInsetPx else m) + nav.left
        val end = (if (left) m else m + endInsetPx) + nav.right
        val bottom = m + nav.bottom
        if (lp.gravity != g || lp.marginStart != start || lp.marginEnd != end || lp.bottomMargin != bottom) {
            lp.gravity = g
            lp.marginStart = start
            lp.marginEnd = end
            lp.bottomMargin = bottom
            layoutParams = lp
        }
    }

    private var docked: Pair<Boolean, Int>? = null

    /** The navigation bar's room on each edge, shown or hidden (stable insets before API 30). */
    private fun navBar(): android.graphics.Rect {
        val w = rootWindowInsets ?: return android.graphics.Rect()
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            val i = w.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars())
            android.graphics.Rect(i.left, 0, i.right, i.bottom)
        } else {
            @Suppress("DEPRECATION")
            android.graphics.Rect(w.stableInsetLeft, 0, w.stableInsetRight, w.stableInsetBottom)
        }
    }

    override fun onApplyWindowInsets(insets: android.view.WindowInsets): android.view.WindowInsets {
        docked?.let { (l, e) -> post { dock(l, e) } }
        return super.onApplyWindowInsets(insets)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        docked?.let { (l, e) -> post { dock(l, e) } }
    }

    /** The "Tilt pad" switch. Switching it off levels the paper. */
    fun setWanted(on: Boolean) {
        wanted = on
        if (!on) flatten()
        refreshVisibility()
    }

    /** Four fingers hide the chrome; the pad goes with it and comes back with it. */
    fun setChromeShown(shown: Boolean) {
        chromeShown = shown
        refreshVisibility()
    }

    private fun refreshVisibility() {
        visibility = if (wanted && chromeShown) VISIBLE else GONE
    }

    /** Puck back to the middle: level (Manual). */
    fun flatten() {
        model.level()
        disc.invalidate()
        onPad?.invoke(PaperSlope.FLAT)
    }

    /** The phone's tilt in screen axes ([PaperTiltController.onPhoneScreen]); Phone mode shows it on the puck. */
    fun phoneMoved(screenSlope: PaperSlope) {
        model.phoneMoved(screenSlope)
        if (phoneMode) disc.invalidate()
    }

    /** Sets the mode from outside (the ⋯ menu's "Tilt with phone"), without calling [onModeChanged]. */
    fun showPhoneMode(phone: Boolean) {
        if (phoneMode != phone && model.toggle()) { toggle.refresh(); disc.invalidate() }
    }

    private inner class Disc : View(kit.context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lastDownAt = Long.MIN_VALUE

        init {
            isClickable = true
            isFocusable = true
            kit.surface(this, SIZE_DP / 2f)
            relabel()
        }

        fun relabel() = kit.label(this, if (phoneMode)
            "Tilt pad: the puck shows how the phone is tipped. Hold it to tip the paper yourself; let go and the phone takes over"
            else "Tilt pad: drag the puck to tip the paper so wet paint runs downhill; double-tap to level it")

        fun travel(): Float = (width / 2f - kit.dp(PUCK_DP) - kit.dp(2f)).coerceAtLeast(1f)

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val dx = e.x - width / 2f
            val dy = e.y - height / 2f
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    // The lab's double tap (Manual): a second press within 300 ms levels it (main.js 557).
                    if (!phoneMode && e.eventTime - lastDownAt < DOUBLE_TAP_MS) { flatten(); lastDownAt = e.eventTime; return true }
                    lastDownAt = e.eventTime
                    onPad?.invoke(model.down(dx, dy, travel()))
                }
                MotionEvent.ACTION_MOVE -> if (model.touching) onPad?.invoke(model.move(dx, dy, travel()))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (model.touching) onPad?.invoke(model.up(e.eventTime, travel()))
            }
            invalidate()
            return true
        }

        /** A screen reader's "activate" is the double tap: level the paper. */
        override fun performClick(): Boolean {
            flatten()
            return super.performClick()
        }

        override fun onDraw(c: Canvas) {
            val now = SystemClock.uptimeMillis()
            val cx = width / 2f
            val cy = height / 2f
            val hair = Math.max(1f, kit.dp(1f))
            val puckR = kit.dp(PUCK_DP)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = hair
            // The half-way ring, faint.
            paint.color = kit.ink(0.10f)
            c.drawCircle(cx, cy, travel() * 0.5f, paint)
            // The rest circle: the puck's own size, about 20 % drawer ink, so the puck can be lined up with level.
            paint.color = kit.ink(REST_ALPHA)
            c.drawCircle(cx, cy, puckR, paint)
            val (ox, oy) = model.puck(now, travel())
            val tilted = PaperTilt.padToSlope(ox, oy, travel()) != PaperSlope.FLAT
            paint.style = Paint.Style.FILL
            paint.color = kit.ink(if (tilted || model.touching) 0.85f else 0.55f)
            c.drawCircle(cx + ox, cy + oy, puckR, paint)
            if (tilted && !phoneMode) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = kit.dp(1.5f)
                paint.color = kit.p.stateSelected
                c.drawCircle(cx + ox, cy + oy, puckR + kit.dp(2f), paint)
            }
            if (model.gliding(now)) postInvalidateOnAnimation()
        }
    }

    /** The mode toggle: Manual = solid cyan with the icon punched out; Phone = outlined; no sensor = hatched. */
    private inner class Toggle : View(kit.context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val punch = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT) }

        init {
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (model.toggle()) {
                    refresh(); disc.relabel(); disc.invalidate()
                    if (phoneMode) onPad?.invoke(PaperSlope.FLAT)
                    onModeChanged?.invoke(phoneMode)
                }
            }
        }

        fun refresh() {
            kit.label(this, when {
                !model.hasSensor -> "This phone can't feel tilt"
                phoneMode -> "Tilt pad follows the phone. Tap for Manual: the puck stays where you put it"
                else -> "Tilt pad is Manual: the puck stays where you put it. Tap to follow the phone's tilt"
            })
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = width / 2f - kit.dp(1f)
            val dot = r * 0.38f
            when {
                !model.hasSensor -> {
                    // The kit's hatched "switched off for now".
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = kit.dp(1f)
                    paint.color = kit.ink(0.35f)
                    c.drawCircle(cx, cy, r, paint)
                    val save = c.save()
                    val clip = android.graphics.Path().apply { addCircle(cx, cy, r, android.graphics.Path.Direction.CW) }
                    c.clipPath(clip)
                    var x = -height.toFloat()
                    while (x < width) { c.drawLine(x, height.toFloat(), x + height, 0f, paint); x += kit.dp(3f) }
                    c.restoreToCount(save)
                }
                phoneMode -> {
                    paint.style = Paint.Style.FILL
                    paint.color = kit.stripDark()
                    c.drawCircle(cx, cy, r, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = kit.dp(1.2f)
                    paint.color = kit.ink(0.7f)
                    c.drawCircle(cx, cy, r, paint)
                    paint.style = Paint.Style.FILL
                    c.drawCircle(cx, cy, dot, paint)
                }
                else -> {
                    // House rule: on = solid cyan with the icon punched out.
                    val layer = c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
                    paint.style = Paint.Style.FILL
                    paint.color = kit.p.stateSelected
                    c.drawCircle(cx, cy, r, paint)
                    c.drawCircle(cx, cy, dot, punch)
                    c.restoreToCount(layer)
                }
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = kit.dpi(SIZE_DP)
        super.onMeasure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY))
    }

    companion object {
        /** The pad's diameter, dp (owner brief: about 72). */
        const val SIZE_DP = 72f
        private const val PUCK_DP = 12f
        private const val MARGIN_DP = 12f
        private const val TOGGLE_DP = 18f
        private const val DOUBLE_TAP_MS = 300L
        /** The rest circle's strength: about 20 % drawer ink (owner, 12-04). */
        const val REST_ALPHA = 0.20f
    }
}
