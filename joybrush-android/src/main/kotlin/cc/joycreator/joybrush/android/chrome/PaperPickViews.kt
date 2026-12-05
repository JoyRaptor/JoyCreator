package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.accessibility.AccessibilityNodeInfo
import android.view.View
import cc.joycreator.joybrush.core.paper.PaperFlag

/** The colour of a paper's flag: cyan keeps, the careful amber may become a pack, the destroy red is cut. */
internal fun ChromeKit.flagColour(flag: PaperFlag): Int = when (flag) {
    PaperFlag.KEEP -> p.stateSelected
    PaperFlag.PACK -> p.stateCareful
    PaperFlag.CUT -> p.stateDestroy
}

/** The short sign drawn inside a flag: a tick, a dollar for a paid pack, a cross. */
internal fun flagSign(flag: PaperFlag): String = when (flag) {
    PaperFlag.KEEP -> "✓"
    PaperFlag.PACK -> "$"
    PaperFlag.CUT -> "✕"
}

/**
 * The one-tap flag under a paper in the Paper sheet (owner, 12-05). Unflagged it is a faint outlined pill with a small
 * flag; flagged it is a solid pill in the flag's colour with its word punched out. Each tap moves to the next flag.
 */
@SuppressLint("ViewConstructor")
internal class PaperFlagMark(private val kit: ChromeKit) : View(kit.context) {
    var flag: PaperFlag? = null
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = kit.dp(9f) }
    private val cut = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    init { isClickable = true; isFocusable = true }

    override fun onDraw(canvas: Canvas) {
        val h = minOf(height.toFloat(), kit.dp(16f)); val top = (height - h) / 2f
        val inset = kit.dp(6f); val r = h / 2f
        val f = flag
        val saved = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        if (f == null) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = kit.dp(1f); paint.color = kit.ink(if (isPressed) .5f else .28f)
            canvas.drawRoundRect(inset, top, width - inset, top + h, r, r, paint)
            words.color = kit.ink(.45f); words.xfermode = null
            canvas.drawText("⚑ flag", width / 2f, top + h / 2f - (words.ascent() + words.descent()) / 2f, words)
        } else {
            paint.style = Paint.Style.FILL; paint.color = kit.flagColour(f)
            canvas.drawRoundRect(inset, top, width - inset, top + h, r, r, paint)
            words.color = 0xFF000000.toInt(); words.xfermode = cut
            val caption = when (f) { PaperFlag.KEEP -> "✓ keep"; PaperFlag.PACK -> "$ pack?"; PaperFlag.CUT -> "✕ no" }
            canvas.drawText(caption, width / 2f, top + h / 2f - (words.ascent() + words.descent()) / 2f, words)
            words.xfermode = null
        }
        canvas.restoreToCount(saved)
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Button"
    }
}

/**
 * An on/off tick box in the house style (owner, 11-21): off is an outlined zinc square, on is solid cyan with the tick
 * punched out. A switch is only for two equal choices; this is on/off.
 */
@SuppressLint("ViewConstructor")
internal class JbTickBox(private val kit: ChromeKit, private val caption: String, description: String,
                         private val changed: (Boolean) -> Unit) : View(kit.context) {
    var isChecked = false
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = kit.dp(12f) }
    private val tick = Path()
    private val cut = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    init {
        isClickable = true; isFocusable = true
        minimumHeight = kit.dpi(ChromeKit.TOUCH_DP)
        kit.label(this, description)
        setOnClickListener { isChecked = !isChecked; changed(isChecked) }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = kit.dp(8f + 18f + 8f) + text.measureText(caption) + kit.dp(8f)
        setMeasuredDimension(resolveSize(w.toInt(), widthMeasureSpec), resolveSize(kit.dpi(ChromeKit.TOUCH_DP), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val s = kit.dp(18f); val left = kit.dp(8f); val top = (height - s) / 2f
        val saved = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        if (isChecked) {
            paint.style = Paint.Style.FILL; paint.color = kit.p.stateSelected; paint.xfermode = null
            canvas.drawRoundRect(left, top, left + s, top + s, kit.dp(3f), kit.dp(3f), paint)
            tick.reset()
            tick.moveTo(left + s * .22f, top + s * .52f); tick.lineTo(left + s * .43f, top + s * .72f)
            tick.lineTo(left + s * .78f, top + s * .3f)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = kit.dp(2.4f); paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND; paint.xfermode = cut
            canvas.drawPath(tick, paint)
            paint.xfermode = null
        } else {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = kit.dp(1.5f); paint.color = kit.ink(if (isPressed) .7f else .45f)
            canvas.drawRoundRect(left, top, left + s, top + s, kit.dp(3f), kit.dp(3f), paint)
        }
        canvas.restoreToCount(saved)
        text.color = kit.p.drawerInk
        canvas.drawText(caption, left + s + kit.dp(8f), height / 2f - (text.ascent() + text.descent()) / 2f, text)
    }

    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.CheckBox"; info.isCheckable = true; info.isChecked = isChecked
    }
}
