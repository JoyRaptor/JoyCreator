package cc.joycreator.joybrush.android.timelapse

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import cc.joycreator.joybrush.android.board.BoardGlyphs
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.GlassPanel
import java.util.concurrent.Executors

/**
 * JB-TIMELAPSE: the kept pictures in the canvas's place and a slim bar below them: play, the scrubber from the first mark to now,
 * Save as video, close. It covers the drawing and takes every touch; a pen or a finger on the picture, or Back, returns to the
 * drawing. Without pictures it says why, and there is no bar.
 *
 * The bar lies where the picture stays largest ([Bar]): below it; beside it, for a tall page on a phone held sideways; or over its
 * foot, for a wide one, and then it is gone while the pictures play.
 */
@SuppressLint("ViewConstructor")
internal class TimeLapseView(
    context: Context,
    private val kit: ChromeKit,
    private val seen: List<TimeLapse.Seen>,
    private val paper: Int,
    private val nothing: String,
    private val canSave: Boolean,
    private val onClose: () -> Unit,
    /** Starts a film of so many seconds (null: all of it); told how far it is, null at its end. Gives back how to stop it. */
    private val onSave: (Int?, (Float?) -> Unit) -> () -> Unit,
) : FrameLayout(context) {

    private val frame = if (seen.size > 1) TimeLapseFrame(seen.map { it.page }) else null
    private val page = Page()
    private var bar: View? = null
    private var panel: View? = null
    private var scrubber: Scrubber? = null
    private var playButton: Glyph? = null
    private var insets = intArrayOf(0, 0, 0, 0)

    private enum class Bar { BELOW, BESIDE, OVER }
    private var where = Bar.BELOW

    private var at = seen.lastIndex
    private var playing = false
    private var playedFrom = 0
    private var playedSince = 0L
    private var filming: Float? = null
    private var stopFilm: (() -> Unit)? = null

    private val loader = Executors.newSingleThreadExecutor { Thread(it, "jb-lapse-show") }
    @Volatile private var wanted = at
    private var shown: Bitmap? = null
    private var shownAt = -1
    private var gone = false

    init {
        setBackgroundColor(kit.p.surface)
        isClickable = true
        isFocusable = true
        if (frame != null) addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        build()
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, i ->
            val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            insets = intArrayOf(b.left, b.top, b.right, b.bottom)
            choose()
            i
        }
        if (frame != null) load()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); ViewCompat.requestApplyInsets(this) }
    override fun onDetachedFromWindow() { gone = true; stop(); loader.shutdown(); super.onDetachedFromWindow() }

    override fun onConfigurationChanged(c: Configuration?) { super.onConfigurationChanged(c); build() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); post { if (!gone) choose() } }

    /** Where the picture may lie with the bar at [b]: left, top, width, height. */
    private fun room(b: Bar): FloatArray {
        val m = kit.dp(if (b == Bar.BELOW) 12f else 6f)
        val w = width - insets[0] - insets[2] - 2 * m
        val h = height - insets[1] - insets[3] - 2 * m
        return floatArrayOf(insets[0] + m, insets[1] + m,
            if (b == Bar.BESIDE) w - kit.dp(SIDE_DP + 12f) else w, if (b == Bar.BELOW) h - kit.dp((if (narrow()) TWO_ROWS_DP else ONE_ROW_DP) + 12f) else h)
    }

    private fun choose() {
        val f = frame ?: return place()
        if (width == 0 || height == 0) return
        fun size(b: Bar) = room(b).let { minOf(it[2] / f.w, it[3] / f.h) }
        val most = size(Bar.OVER) * .99f
        val now = when {
            width <= height || size(Bar.BELOW) >= most -> Bar.BELOW
            size(Bar.BESIDE) >= most -> Bar.BESIDE
            else -> Bar.OVER
        }
        if (now != where) { where = now; build() } else place()
    }

    // ── what is on it ──

    private fun build() {
        bar?.let(::removeView); bar = null
        closePanel()
        if (frame == null) { addView(emptyWords().also { bar = it }); place(); return }
        val line = Scrubber().also { scrubber = it }
        val play = Glyph("play", "Play the time-lapse") { if (playing) stop() else play() }.also { playButton = it }
        val save = if (canSave) button("Save as video", "Save this time-lapse as a short video in your Library") { chooseLength() } else null
        val close = Glyph("x", "Close the time-lapse and go back to your drawing", onClose)
        val b = LinearLayout(context).apply {
            isClickable = true   // a press between its buttons is no press on the picture
            tag = "dialogkit_keep_clear"   // the app's banners stand above it (JoyBanner)
            background = glass(18f)
            setPadding(kit.dpi(6f), kit.dpi(4f), kit.dpi(6f), kit.dpi(4f))
            clipToPadding = false
        }
        if (twoRows()) {
            b.orientation = LinearLayout.VERTICAL
            b.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, kit.dpi(44f)).apply { setMargins(kit.dpi(8f), 0, kit.dpi(8f), 0) })
            b.addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(play, side())
                addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                save?.let { addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, side().height)) }
                addView(close, side())
            })
        } else {
            b.gravity = Gravity.CENTER_VERTICAL
            b.addView(play, side())
            b.addView(line, LinearLayout.LayoutParams(0, kit.dpi(48f), 1f).apply { setMargins(kit.dpi(6f), 0, kit.dpi(10f), 0) })
            save?.let { b.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, side().height)) }
            b.addView(close, side())
        }
        bar = b
        addView(b)
        refreshPlay()
        place()
    }

    /** The app's panel with its grey art, but not see-through: over this dark room it would have no edge, over the picture no quiet. */
    private fun glass(radius: Float) = GlassPanel(context, FloatArray(8) { kit.dp(radius) }, kit.look).apply { setColor(kit.p.raised) }

    private fun plain(radius: Float, colour: Int) = GradientDrawable().apply { cornerRadius = kit.dp(radius); setColor(colour) }

    private fun button(s: String, label: String, press: () -> Unit) = words(s, label, press).apply {
        background = InsetDrawable(plain(18f, kit.p.line), 0, kit.dpi(6f), 0, kit.dpi(6f))
        setPadding(kit.dpi(16f), 0, kit.dpi(16f), 0)   // after the background, which brings its own
    }

    private fun side() = LinearLayout.LayoutParams(kit.dpi(48f), kit.dpi(48f))
    private fun narrow() = resources.configuration.screenWidthDp < 600
    private fun twoRows() = where == Bar.BESIDE || narrow()
    private fun barHigh() = kit.dpi(if (twoRows()) TWO_ROWS_DP else ONE_ROW_DP)

    private fun emptyWords() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        background = glass(18f)
        setPadding(kit.dpi(20f), kit.dpi(18f), kit.dpi(20f), kit.dpi(8f))
        addView(text(nothing, 15f).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.15f) })
        addView(button("Back to the drawing", "Close the time-lapse and go back to your drawing", onClose),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, kit.dpi(48f)).apply { topMargin = kit.dpi(6f) })
    }

    private fun place() {
        val m = kit.dpi(12f)
        val wide = barWide()
        bar?.layoutParams = LayoutParams(wide, LayoutParams.WRAP_CONTENT, when {
            frame == null -> Gravity.CENTER
            where == Bar.BESIDE -> Gravity.BOTTOM or Gravity.RIGHT
            else -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }).apply { setMargins(insets[0] + m, insets[1] + m, insets[2] + m, insets[3] + m) }
        panel?.let { p ->
            // Over the button it belongs to, all of it free of the bar and the edge.
            val rest = if (where == Bar.BESIDE) 0 else (across() - wide) / 2
            p.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.RIGHT).apply {
                bottomMargin = insets[3] + m + barHigh() + kit.dpi(if (where == Bar.BELOW) 24f else 10f)   // below: clear of the page's foot too
                rightMargin = insets[2] + m + rest + kit.dpi(if (where == Bar.BESIDE) 20f else 54f)
            }
        }
        page.invalidate()
    }

    private fun across() = (if (width > 0) width else resources.displayMetrics.widthPixels) - insets[0] - insets[2] - 2 * kit.dpi(12f)
    private fun barWide() = minOf(across(), kit.dpi(when { frame == null -> 420f; where == Bar.BESIDE -> SIDE_DP; else -> 760f }))

    private fun text(s: String, sp: Float) = TextView(context).apply {
        text = s; textSize = sp; setTextColor(kit.p.drawerInk); kit.words(this)
    }

    private fun words(s: String, label: String, press: () -> Unit) = text(s, 14f).apply {
        gravity = Gravity.CENTER
        setPadding(kit.dpi(12f), 0, kit.dpi(12f), 0)
        minHeight = kit.dpi(44f)
        kit.label(this, label)
        setOnClickListener { press() }
    }

    // ── saving ──

    private fun chooseLength() {
        if (panel != null) { closePanel(); return }
        stop()
        if (filming != null) { showFilming(); return }
        val all = TimeLapseFilm.seconds(seen.size)
        showPanel {
            addView(text("How long?", 12f).apply { setTextColor(kit.p.drawerDim); setPadding(kit.dpi(12f), kit.dpi(8f), kit.dpi(12f), 0) })
            val lengths = TimeLapseFilm.LENGTHS.filter { TimeLapseFilm.moves(seen.size, it) }
                .map { Triple<Int?, String, String>(it, "$it seconds", "A video of about $it seconds") }
            (lengths + Triple(null, if (lengths.isEmpty()) "Every picture once, ${spoken(all)}" else "All of it, ${spoken(all)}", "Every picture, each for an eighth of a second")).forEach { (s, name, label) ->
                addView(words(name, label) { save(s) }.apply { gravity = Gravity.CENTER_VERTICAL },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, kit.dpi(46f)))
            }
        }
    }

    private fun spoken(s: Int) = if (s < 60) "$s seconds" else "%d:%02d minutes".format(java.util.Locale.ROOT, s / 60, s % 60)

    private fun save(seconds: Int?) {
        filming = 0f
        showFilming()
        stopFilm = onSave(seconds) { done ->
            filming = done
            if (!gone) if (done == null) { stopFilm = null; closePanel() } else filmWords?.text = madeSoFar()
        }
    }

    private var filmWords: TextView? = null
    private fun madeSoFar() = "Making your video… ${((filming ?: 0f) * 100).toInt()} %"

    private fun showFilming() {
        closePanel()
        showPanel {
            addView(text(madeSoFar(), 14f).apply { setPadding(kit.dpi(12f), kit.dpi(12f), kit.dpi(12f), kit.dpi(2f)) }.also { filmWords = it })
            addView(words("Stop", "Stop making the video; nothing of it is kept") { stopFilm?.invoke() }.apply { gravity = Gravity.CENTER_VERTICAL },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, kit.dpi(46f)))
        }
    }

    private fun showPanel(fill: LinearLayout.() -> Unit) {
        val p = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = glass(16f)
            elevation = kit.dp(6f)
            setPadding(kit.dpi(4f), kit.dpi(4f), kit.dpi(4f), kit.dpi(4f))
            minimumWidth = kit.dpi(200f)
            fill()
        }
        panel = p
        addView(p)
        place()
    }

    private fun closePanel() { panel?.let(::removeView); panel = null; filmWords = null }

    /** Back closes the small panel first. */
    fun back(): Boolean = (panel != null).also { closePanel() }

    // ── looking ──

    private fun go(to: Int) {
        val i = to.coerceIn(0, seen.lastIndex)
        if (i == at) return
        at = i
        scrubber?.moved()
        load()
    }

    /** The newest wish is shown; those a quick finger passed over are not read. */
    private fun load() {
        wanted = at
        if (gone) return
        loader.execute {
            val i = wanted
            if (i == shownAt) { post { playOn() }; return@execute }
            val b = try { seen[i].bitmap() } catch (_: OutOfMemoryError) { null }
            shownAt = i
            post { if (!gone) { if (b != null) { shown = b; page.at = i; page.invalidate() }; playOn() } }
        }
    }

    private fun play() {
        closePanel()
        playing = true
        if (at == seen.lastIndex) { at = 0; scrubber?.moved() }
        playedFrom = at
        playedSince = SystemClock.uptimeMillis()
        refreshPlay()
        load()
    }

    /** All of it in 3 to 15 s, whatever it holds: the clock says which picture is next, not how fast the phone reads them. */
    private fun playOn() {
        if (!playing) return
        val each = (seen.size * 150L).coerceIn(3_000L, 15_000L) / seen.size.toFloat()
        val next = playedFrom + ((SystemClock.uptimeMillis() - playedSince) / each).toInt()
        when {
            at == seen.lastIndex -> stop()
            next > at -> go(next)
            else -> postDelayed({ playOn() }, 16L)
        }
    }

    fun stop() { if (playing) { playing = false; refreshPlay() } }

    private fun refreshPlay() {
        playButton?.show(if (playing) "pause" else "play", if (playing) "Pause" else "Play the time-lapse")
        bar?.visibility = if (playing && where == Bar.OVER) INVISIBLE else VISIBLE   // nothing lies on the picture while it plays
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // On the picture: the person wants to draw. The press itself draws nothing.
        if (e.actionMasked == MotionEvent.ACTION_DOWN && frame != null) when {
            panel != null -> closePanel()
            bar?.visibility == INVISIBLE -> stop()   // the bar is wanted back
            else -> post(onClose)
        }
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent) = true
    override fun onHoverEvent(e: MotionEvent): Boolean { super.onHoverEvent(e); return true }

    private inner class Page : View(context) {
        var at = -1
        private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        private val sheet = Paint().apply { color = paper }

        override fun onDraw(c: Canvas) {
            val f = frame ?: return
            val (x, y, w, h) = room(where)
            val whole = TimeLapse.fitted(f, w, h)
            whole.offset(x, y)
            c.drawRect(whole, sheet)
            shown?.takeIf { at >= 0 }?.let { c.drawBitmap(it, null, TimeLapse.placed(f, at, whole), smooth) }
        }
    }

    /** One of [BoardGlyphs]' icons in a full touch target. */
    private inner class Glyph(private var icon: String, label: String, press: () -> Unit) : View(context) {
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = kit.p.drawerInk }
        private val drawn = Path()
        private val box = android.graphics.RectF()

        init { kit.label(this, label); setOnClickListener { press() } }

        fun show(icon: String, label: String) { this.icon = icon; kit.label(this, label); invalidate() }

        override fun onDraw(c: Canvas) {
            // As large as JoyBrush's own icons look: those fill most of their 22 dp, these two are small in their square.
            val path = BoardGlyphs.path(icon)!!
            path.computeBounds(box, true)
            val s = kit.dp(if (isPressed) 15f else 17.5f) / maxOf(box.width(), box.height())
            drawn.reset()
            path.transform(Matrix().apply { setTranslate(-box.centerX(), -box.centerY()); postScale(s, s); postTranslate(width / 2f, height / 2f) }, drawn)
            c.drawPath(drawn, ink)
        }
        override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    }

    /** From the first mark (left) to now (right). */
    private inner class Scrubber : View(context) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = kit.dp(3f) }
        private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
            typeface = cc.joycreator.joybrush.android.chrome.JbType.body(context)
        }
        private var held = false
        private val inset = kit.dp(10f)

        init { moved() }

        private fun said() = if (at == seen.lastIndex) "Now" else if (at == 0) "Start" else "${at + 1} of ${seen.size}"

        fun moved() {
            kit.label(this, "Time-lapse: slide to look back. ${said()}")
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val y = kit.dp(16f)
            val from = inset
            val to = width - inset
            val x = from + (to - from) * at / seen.lastIndex
            line.color = ColorUtils.setAlphaComponent(kit.p.drawerInk, 60)
            c.drawLine(from, y, to, y, line)
            line.color = kit.p.stateSelected
            if (x > from) c.drawLine(from, y, x, y, line)
            c.drawCircle(x, y, kit.dp(if (held) 9f else 7f), line)
            small.color = kit.p.drawerDim
            val base = y + kit.dp(10f) - small.ascent()
            c.drawText("Start", from - kit.dp(2f), base, small)
            c.drawText("Now", to + kit.dp(2f) - small.measureText("Now"), base, small)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { held = true; stop(); closePanel(); parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { held = false; invalidate() }
            }
            go(Math.round((e.x - inset) / (width - 2 * inset).coerceAtLeast(1f) * seen.lastIndex))
            return true
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.SeekBar"
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }

        override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
            val by = (seen.size / 10).coerceAtLeast(1)
            when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> { stop(); go(at + by) }
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> { stop(); go(at - by) }
                else -> return super.performAccessibilityAction(action, args)
            }
            return true
        }
    }

    private companion object {
        /** The bar beside a tall page, and how high the bar is. */
        const val SIDE_DP = 256f
        const val ONE_ROW_DP = 56f
        const val TWO_ROWS_DP = 100f
    }
}
