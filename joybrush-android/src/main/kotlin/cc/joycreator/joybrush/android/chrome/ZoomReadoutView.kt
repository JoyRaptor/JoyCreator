package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import androidx.core.graphics.ColorUtils
import cc.joycreator.joybrush.core.view.ZoomReadout

/**
 * JBX-07: the zoom as a percent while the page is zoomed, fading a moment after the fingers stop. Away from 100% the
 * pill says "100%" is a tap away: tapping it puts the page back to 100% (the caller does the maths, [onBackToHundred]).
 * The view only takes touches while it is showing, so it never gets in the way of drawing.
 */
@SuppressLint("ViewConstructor")
class ZoomReadoutView(private val kit: ChromeKit, private val wholePage: () -> Boolean = { false }, private val onWholePage: () -> Unit = {},
    private val onBackToHundred: () -> Unit) : View(kit.context) {

    private var zoom = 1f
    private var lastShown = Float.NaN
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = JbType.mono(context)
        textAlign = Paint.Align.CENTER
        textSize = kit.dp(13f)
    }
    private val pill = RectF()
    private val fade = Runnable { animate().alpha(0f).setDuration(FADE_MS).withEndAction { visibility = INVISIBLE }.start() }

    init {
        alpha = 0f
        visibility = INVISIBLE
        contentDescription = "Zoom. Tap for the whole page"
        tooltipText = "Zoom. Tap for the whole page, again for 100%"
        // DAY-1: the whole page first, 100% from there; on a big photo 100% is far in, and there was no way out to all of it.
        setOnClickListener {
            if (!wholePage()) onWholePage()
            else if (!ZoomReadout.isHundred(zoom)) { onBackToHundred(); zoomMoved(1f, force = true) }
        }
    }

    /** Call whenever the page may have moved. Only a change of zoom wakes the pill; panning and turning do not. */
    fun zoomMoved(now: Float, force: Boolean = false) {
        zoom = now
        if (!force && lastShown == now) return
        val first = lastShown.isNaN()
        lastShown = now
        if (first && ZoomReadout.isHundred(now)) return // opening a drawing is not a zoom
        removeCallbacks(fade)
        animate().cancel()
        visibility = VISIBLE
        alpha = 1f
        contentDescription = "Zoom ${ZoomReadout.text(now)}" + if (!wholePage()) ". Tap for the whole page" else if (ZoomReadout.isHundred(now)) "" else ". Tap for 100%"
        invalidate()
        postDelayed(fade, if (ZoomReadout.isHundred(now)) HOLD_MS else HOLD_MS * 2)
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(kit.dpi(92f), kit.dpi(40f))
    }

    override fun onDraw(c: Canvas) {
        val label = ZoomReadout.text(zoom)
        val back = !ZoomReadout.isHundred(zoom)
        pill.set(0f, kit.dp(4f), width.toFloat(), height - kit.dp(4f))
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.setAlphaComponent(kit.p.ground, 200)
        c.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, paint)
        if (back) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.dp(1.5f)
            paint.color = kit.p.drawerInk
            c.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, paint)
        }
        text.color = kit.p.drawerInk
        c.drawText(label, width / 2f, height / 2f + text.textSize / 3f, text)
    }

    companion object {
        private const val HOLD_MS = 900L
        private const val FADE_MS = 300L
    }
}
