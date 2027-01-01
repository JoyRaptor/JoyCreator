package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import cc.joycreator.joybrush.core.chrome.IconInk
import androidx.core.graphics.ColorUtils
import cc.joycreator.joybrush.core.chrome.StripPlacement
import cc.joycreator.joybrush.core.chrome.ToolSlot
import cc.joycreator.joybrush.core.tool.BrushButtonDrag
import cc.joycreator.joybrush.core.tool.SizeOpacityDrag
import cc.joycreator.joybrush.android.select.SelectAccent
import com.fadcam.ui.faditor.tools.RecentColorsBar
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.cos
import kotlin.math.PI

/**
 * The tool strip (JB-2.01, owner decision 1): one slim column hugging a side edge with everything a painter touches a
 * hundred times — paint, smudge, erase, size, colour, opacity — and the recent-colour hair beside it. The grip at the
 * top drags the whole strip; let go and it snaps to the nearer edge ([StripPlacement.dropAt]).
 *
 * Size and opacity change by DRAGGING on them, up for more (blueprint §3.5, the JB-2.16a maths); a tap opens their
 * slider. The strip only reports; [Host] owns the values and the canvas.
 */
@SuppressLint("ViewConstructor")
class ToolStripView(private val kit: ChromeKit, private val host: Host) : LinearLayout(kit.context) {

    interface Host {
        fun toolTapped(slot: ToolSlot, anchor: View)
        /** A tool button was held: the settings of that tool's brush, without the drawer on the way. */
        fun toolHeld(slot: ToolSlot, anchor: View) {}
        /** The brush in hand's shelf kind, for the brush button's category icon (UI-JBRAND); null keeps the plain brush icon. */
        fun brushKind(): cc.joycreator.joybrush.core.chrome.BrushShelf.Kind? = null
        fun sizeNow(): Float
        fun opacityNow(): Float
        fun zoom(): Float
        /** A size drag moved ([done] = false) or ended ([done] = true). Document px. */
        fun sizeDragged(px: Float, done: Boolean)
        fun opacityDragged(value: Float, done: Boolean)
        fun sizeTapped(anchor: View)
        fun opacityTapped(anchor: View)
        /** The strip was let go of with its centre at ([cx], [cy]) in its parent's coordinates. */
        fun stripDropped(cx: Float, cy: Float)
        /** JB-5.20e: the Select button was tapped (first tap: the Select tool; again: its menu). Shown only via [showSelect]. */
        fun selectTapped(anchor: View) {}
        /** JB-2.06b: the paint bucket was tapped (it fills the closed shape you tap next). Shown only via [showFill]. */
        fun fillTapped(anchor: View) {}
        /** GOTO-a: the paint bucket was held: its settings (solid or gradient fill, colours, shape or whole layer). */
        fun fillHeld(anchor: View) {}
        /** JB-TEXT (W1-P037): the Text button was tapped (type words, pick a TextLab look). Shown only via [showText]. */
        fun textTapped(anchor: View) {}
        /** GOTO-e: the clone / heal button was tapped (it comes into the hand, or goes back down). Shown via [showClone]. */
        fun cloneTapped(anchor: View) {}
        /** GOTO-e: the clone / heal button was held: its settings (Clone, Heal, Spot heal; size, softness). */
        fun cloneHeld(anchor: View) {}
        /**
         * The brush button's drag (owner, 12-04) is offered now. False while lines are selected: the button then
         * re-brushes them, and the size button beside it already changes their weight.
         */
        fun brushDragAllowed(): Boolean = false
        /** The brush button's up/down drag moved ([done] = false) or ended ([done] = true). Document px. */
        fun brushSizeDragged(px: Float, done: Boolean) = sizeDragged(px, done)
        /** The brush button's drag went sideways: the eyedropper under the finger, at screen ([rawX], [rawY]). */
        fun brushPickMoved(rawX: Float, rawY: Float, finger: Boolean) {}
        /** The sideways pick ended: [take] = lift on the drawing (take that colour), false = came back or cancelled. */
        fun brushPickEnded(take: Boolean) {}
    }

    /** The strip's column; in a window shorter than it, the rest goes on in a second column beside it (first one at the edge). */
    private class FoldingColumn(context: android.content.Context) : LinearLayout(context) {
        var room = 0
        var fromRight = false
        private var folded = false
        private val spots = HashMap<View, android.graphics.Point>()

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            val shown = (0 until childCount).map { getChildAt(it) }.filter { it.visibility != GONE }
            folded = room > 0 && paddingTop + paddingBottom + shown.sumOf { it.measuredHeight } > room
            if (!folded) return
            val wide = shown.maxOf { it.measuredWidth }
            var col = 0; var y = paddingTop; var tallest = 0
            spots.clear()
            for (child in shown) {
                if (y > paddingTop && y + child.measuredHeight + paddingBottom > room) { col++; y = paddingTop }
                spots[child] = android.graphics.Point(col, y)
                y += child.measuredHeight
                tallest = maxOf(tallest, y + paddingBottom)
            }
            setMeasuredDimension(paddingLeft + paddingRight + (col + 1) * wide, tallest)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            if (!folded) { super.onLayout(changed, l, t, r, b); return }
            val wide = spots.keys.maxOf { it.measuredWidth }
            for ((child, at) in spots) {
                val inset = paddingLeft + at.x * wide
                val x = (if (fromRight) r - l - inset - wide else inset) + (wide - child.measuredWidth) / 2
                child.layout(x, at.y, x + child.measuredWidth, at.y + child.measuredHeight)
            }
        }
    }

    private val column = FoldingColumn(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(kit.dpi(2f), kit.dpi(2f), kit.dpi(2f), kit.dpi(6f))
    }
    val recentBar = RecentColorsBar(context).apply { setOrientation(true) }
    /** What of the strip lies over the drawing: its column, and beside it the recent colours (no height while there are none). */
    val bars: List<View> get() = listOf(column, recentBar)
    /** The height the strip may take, in px; 0 = as tall as it likes. */
    var room = 0
        set(value) { if (field != value) { field = value; column.room = value; column.requestLayout() } }

    private val grip = Item(Kind.GRIP)
    private val tools = mapOf(
        ToolSlot.BRUSH to Item(Kind.TOOL, JbIcon.BRUSH),
        ToolSlot.SMUDGE to Item(Kind.TOOL, JbIcon.SMUDGE),
        ToolSlot.ERASER to Item(Kind.TOOL, JbIcon.ERASER),
    )
    /** JB-5.20e D1.1. Not a [ToolSlot]: a slot remembers a brush, and Select holds none. Hidden until the tool exists. */
    private val select = Item(Kind.TOOL, JbIcon.SELECT).apply { visibility = GONE }
    /** JB-2.06b: the paint bucket (tap fill). Not a [ToolSlot] either: it holds no brush. */
    private val bucket = Item(Kind.TOOL, JbIcon.BUCKET).apply { visibility = GONE }
    /** JB-TEXT (W1-P037): words in a TextLab look. An action, not a held tool: it opens its pop-up. */
    private val text = Item(Kind.TOOL, JbIcon.TEXT).apply { visibility = GONE }
    /** GOTO-e: the clone and heal brushes. A held tool like the bucket: it reads the layer, it holds no brush. */
    private val clone = Item(Kind.TOOL, JbIcon.CLONE).apply { visibility = GONE }
    private val size = Item(Kind.SIZE)
    private val swatchItem = Item(Kind.SWATCH)
    val swatch: View get() = swatchItem
    private val opacity = Item(Kind.OPACITY)
    /** The brush button's stand-in icon until ART-1's category icons arrive; its colour follows the contrast guard. */
    private val brushIcon = JbIcon.BRUSH.drawable(kit.p.drawerInk)
    /** The Look sheet's listener (Number / Wedge), held here: shared preferences keep listeners weakly. */
    private var lookHeld: android.content.SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var selectionRestyle = false
    private var selectionPulse: ValueAnimator? = null
    private val selectionTargets get() = listOf(size, swatchItem, tools.getValue(ToolSlot.BRUSH))

    /**
     * UI-JBRAND "Invisible" backing: the marks read the picture behind them, as the top icons do. [inkTargets] are the
     * shown marks (empty unless the backing is Invisible); [setInks] gives each its ink in the same order.
     */
    fun inkTargets(): List<View> =
        if (!kit.stripInvisible) emptyList()
        else (listOf(grip) + tools.values + listOf(select, bucket, text, clone, size, swatchItem, opacity)).filter { it.isShown && it.width > 0 }

    /** Redraws every mark (the backing changed: Invisible marks take their ink, the others go back to the drawer ink). */
    fun invalidateMarks() {
        for (v in listOf(grip) + tools.values + listOf(select, bucket, text, clone, size, swatchItem, opacity)) v.invalidate()
    }

    /** A mark's current ink (so the reading keeps its hysteresis), or null for a view that is not one. */
    fun inkOf(v: View): IconInk? = (v as? Item)?.ink

    fun setInks(targets: List<View>, inks: List<IconInk>) {
        for ((v, ink) in targets.zip(inks)) (v as? Item)?.ink = ink
    }

    var edge: StripPlacement.Edge = StripPlacement.Edge.LEFT
        set(value) { field = value; arrange() }

    init {
        orientation = HORIZONTAL
        val touch = kit.dpi(ChromeKit.TOUCH_DP)
        column.addView(grip, LayoutParams(touch, kit.dpi(18f)))
        for ((slot, item) in tools) {
            column.addView(item, LayoutParams(touch, touch))
            kit.label(item, when (slot) {
                ToolSlot.BRUSH -> BRUSH_LABEL
                ToolSlot.SMUDGE -> "Smudge — tap again for the smudge brushes, hold for this one's settings"
                ToolSlot.ERASER -> "Eraser — tap again for the erasers, hold for this one's settings"
            })
            item.setOnClickListener { host.toolTapped(slot, item) }
            item.setOnLongClickListener { host.toolHeld(slot, item); true }
            if (slot == ToolSlot.BRUSH) item.setOnTouchListener(BrushTouch())
        }
        column.addView(select, LayoutParams(touch, touch))
        kit.label(select, SELECT_LABEL)
        select.setOnClickListener { host.selectTapped(select) }
        column.addView(bucket, LayoutParams(touch, touch))
        kit.label(bucket, "Paint bucket — tap inside a closed shape to fill it; hold for gradient fill and its settings")
        bucket.setOnClickListener { host.fillTapped(bucket) }
        bucket.setOnLongClickListener { host.fillHeld(bucket); true }
        column.addView(text, LayoutParams(touch, touch))
        kit.label(text, context.getString(cc.joycreator.joybrush.android.R.string.jb_text_button))
        text.setOnClickListener { host.textTapped(text) }
        column.addView(clone, LayoutParams(touch, touch))
        kit.label(clone, "Clone and heal — long-press where to copy from, then brush; hold for Heal, Spot heal and the size")
        clone.setOnClickListener { host.cloneTapped(clone) }
        clone.setOnLongClickListener { host.cloneHeld(clone); true }
        column.addView(size, LayoutParams(touch, touch))
        column.addView(swatchItem, LayoutParams(touch, touch))
        column.addView(opacity, LayoutParams(touch, touch))
        kit.label(grip, "Move the tool strip — drag it to either edge")
        updateRestyleLabels()
        kit.label(opacity, "Opacity — drag up or down, or tap for a slider")
        grip.setOnTouchListener(GripTouch())
        size.setOnTouchListener(ValueTouch(sizeAxis = true))
        lookHeld = kit.look.listen { size.postInvalidate(); tools.getValue(ToolSlot.BRUSH).postInvalidate() }
        opacity.setOnTouchListener(ValueTouch(sizeAxis = false))
        arrange()
    }

    /** Column against the edge, the hair on the inside; the column's outer corners square so it reads as part of the edge. */
    private fun arrange() {
        removeAllViews()
        val left = edge == StripPlacement.Edge.LEFT
        column.fromRight = !left
        val r = kit.dp(23f)
        val radii = if (left) floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f) else floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        kit.chromeSurface(column, radii)
        // The bar's 32 dp touch strip centres a 6 dp hair; pulled in so the hair sits just off the column, as drawn.
        val tuck = -kit.dpi(10f)
        val hair = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (left) marginStart = tuck else marginEnd = tuck
        }
        if (left) { addView(column); addView(recentBar, hair) } else { addView(recentBar, hair); addView(column) }
    }

    /** Which tools exist (a library with no smudge brush has no smudge button) and which is in the hand (null: Select is). */
    fun showTools(available: Set<ToolSlot>, active: ToolSlot?) {
        for ((slot, item) in tools) {
            item.visibility = if (slot in available) VISIBLE else GONE
            item.chosen = slot == active
            item.invalidate()
        }
    }

    /**
     * The lines-or-pixels mark on each tool button, for the brush that slot holds (null hides it). Its spoken name says
     * the same, so TalkBack and the hover label know too.
     */
    fun setMakesLines(marks: Map<ToolSlot, Boolean?>) {
        for ((slot, item) in tools) {
            val mark = marks[slot]
            if (item.makesLines == mark) continue
            item.makesLines = mark
            item.invalidate()
        }
        updateRestyleLabels()
    }

    private fun modeWords(slot: ToolSlot): String = when (tools.getValue(slot).makesLines) {
        true -> " · makes editable lines"
        false -> " · makes pixels"
        null -> ""
    }

    /** Highlight the strip controls that edit the current selection; only their rings pulse. */
    fun setSelectionRestyle(on: Boolean, pulse: Boolean) {
        if (!on) {
            selectionRestyle = false
            cancelSelectionPulse()
            selectionTargets.forEach { it.isActivated = false; it.ringScale = 1f; it.ringAlpha = 1f; it.invalidate() }
            updateRestyleLabels()
            return
        }
        val wasOn = selectionRestyle
        selectionRestyle = true
        selectionTargets.forEach { it.isActivated = true; it.invalidate() }
        updateRestyleLabels()
        if (!pulse) {
            if (!wasOn) cancelSelectionPulse()
            return
        }
        if (animationsReduced()) {
            cancelSelectionPulse()
            return
        }
        startSelectionPulse()
    }

    private fun updateRestyleLabels() {
        kit.label(size, if (selectionRestyle)
            "Selected line weight — drag up or down, or tap for a slider"
        else "Size — drag up or down, or tap for a slider")
        kit.label(swatchItem, if (selectionRestyle)
            "Colour — change the selected lines’ colour"
        else "Colour — tap to pick, or drag onto the drawing to take a colour from it")
        kit.label(tools.getValue(ToolSlot.BRUSH), if (selectionRestyle)
            "Brush — change the selected lines’ brush"
        else BRUSH_LABEL + modeWords(ToolSlot.BRUSH))
        kit.label(tools.getValue(ToolSlot.SMUDGE), "Smudge — tap again for the smudge brushes, hold for this one's settings" + modeWords(ToolSlot.SMUDGE))
        kit.label(tools.getValue(ToolSlot.ERASER), "Eraser — tap again for the erasers, hold for this one's settings" + modeWords(ToolSlot.ERASER))
    }

    private fun startSelectionPulse() {
        selectionPulse?.cancel()
        selectionTargets.forEach { it.ringScale = 1f; it.ringAlpha = 1f }
        lateinit var animator: ValueAnimator
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_CYCLE_MS * PULSE_COUNT
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val phase = (a.animatedFraction * PULSE_COUNT) % 1f
                val rise = (0.5 - 0.5 * cos(phase * 2.0 * PI)).toFloat()
                val scale = 1f + 0.15f * rise
                val alpha = 1f - 0.6f * rise
                selectionTargets.forEach { it.ringScale = scale; it.ringAlpha = alpha; it.invalidate() }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (selectionPulse === animator) {
                        selectionTargets.forEach { it.ringScale = 1f; it.ringAlpha = 1f; it.invalidate() }
                        selectionPulse = null
                    }
                }
            })
        }
        selectionPulse = animator
        animator.start()
    }

    private fun cancelSelectionPulse() {
        selectionPulse?.cancel()
        selectionPulse = null
        selectionTargets.forEach { it.ringScale = 1f; it.ringAlpha = 1f }
    }

    private var lookingPulse: ValueAnimator? = null

    /**
     * DAY-13: a tap by colour is still being answered: the Select button's ring pulses, as the others do for a selection, until
     * it is. With the phone's animations off it stands there, wider than the ring of a tool that is only in the hand.
     */
    fun setLooking(on: Boolean) {
        lookingPulse?.cancel()
        lookingPulse = null
        val still = on && animationsReduced()
        select.ringScale = if (still) 1.15f else 1f
        select.ringAlpha = 1f
        select.invalidate()
        kit.label(select, if (on) "Select — looking for that colour…" else SELECT_LABEL)
        if (!on || still) return
        lookingPulse = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = PULSE_CYCLE_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { a ->
                val rise = (0.5 - 0.5 * cos(a.animatedFraction * 2.0 * PI)).toFloat()
                select.ringScale = 1f + 0.15f * rise; select.ringAlpha = 1f - 0.6f * rise
                select.invalidate()
            }
            start()
        }
    }

    private fun animationsReduced(): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) return true
        val resolver = context.contentResolver
        return android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
            android.provider.Settings.Global.getFloat(resolver, android.provider.Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
    }

    override fun onDetachedFromWindow() {
        selectionRestyle = false
        cancelSelectionPulse()
        setLooking(false)
        selectionTargets.forEach { it.isActivated = false; it.invalidate() }
        updateRestyleLabels()
        super.onDetachedFromWindow()
    }

    /** JB-5.20e: whether the Select button is offered, and whether it is the tool in the hand (the brush buttons then
     *  show unchosen through [showTools]). */
    fun showSelect(shown: Boolean, chosen: Boolean) {
        select.visibility = if (shown) VISIBLE else GONE
        select.chosen = chosen
        select.invalidate()
    }

    /** JB-2.06b: whether the paint bucket is offered, and whether it is the tool in the hand. */
    fun showFill(shown: Boolean, chosen: Boolean) {
        bucket.visibility = if (shown) VISIBLE else GONE
        bucket.chosen = chosen
        bucket.invalidate()
    }

    /** GOTO-e: whether the clone / heal button is offered, and whether it is the tool in the hand. */
    fun showClone(shown: Boolean, chosen: Boolean) {
        clone.visibility = if (shown) VISIBLE else GONE
        clone.chosen = chosen
        clone.invalidate()
    }

    /** JB-TEXT: whether the Text button is offered (only when TextLab's looks are to hand). */
    fun showText(shown: Boolean) {
        text.visibility = if (shown) VISIBLE else GONE
    }

    /**
     * Whether the opacity button is offered. A pencil, watercolour or oil brush has no opacity of its own: how strong it
     * lays comes from pressure, water and load (the Lead's step-4 check 3: never a knob that does nothing).
     */
    fun showOpacity(shown: Boolean) {
        val v = if (shown) VISIBLE else GONE
        if (opacity.visibility != v) opacity.visibility = v
    }

    /** The values the size, colour and opacity buttons show. */
    fun showValues(sizePx: Float, argb: Int, opacityValue: Float) {
        size.sizePx = sizePx
        swatchItem.argb = argb
        opacity.argb = argb
        opacity.opacity = opacityValue
        size.invalidate(); swatch.invalidate(); opacity.invalidate(); tools.getValue(ToolSlot.BRUSH).invalidate()
        recentBar.setCurrent(argb)
    }

    private enum class Kind { GRIP, TOOL, SIZE, SWATCH, OPACITY }

    /** One strip button: a 40 dp target drawing a small mark. */
    private inner class Item(val kind: Kind, val icon: JbIcon? = null) : View(context) {
        var chosen = false
            set(value) { field = value; isSelected = value; invalidate() }
        var ringScale = 1f
        var ringAlpha = 1f
        var sizePx = 12f
        var argb = 0
        var opacity = 1f
        /** A tool's brush makes editable lines (true), pixels (false), or the mark is not shown (null). */
        var makesLines: Boolean? = null
        /** On the Invisible backing the marks sit straight on the picture and read it, as the top icons do. */
        var ink: IconInk = IconInk.LIGHT
            set(value) { if (field != value) { field = value; invalidate() } }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        private val drawable = icon?.drawable(kit.p.drawerInk)
        /**
         * ART-1's art for the Smudge, Eraser and Select buttons (owner, 12-05: "update the eraser to handle your new eraser
         * art and smudge icon"; Select is his rope lasso, pick C); the [icon] path stays as the fallback.
         */
        private val art = when (icon) {
            JbIcon.SMUDGE -> JbArt.drawable(context, JbArt.category(cc.joycreator.joybrush.core.chrome.BrushShelf.Kind.SMUDGE))
            JbIcon.ERASER -> JbArt.drawable(context, JbArt.category(cc.joycreator.joybrush.core.chrome.BrushShelf.Kind.ERASERS))
            JbIcon.SELECT -> JbArt.drawable(context, JbArt.TOOL_SELECT)
            else -> null
        }

        init { isClickable = true; isFocusable = true }

        /** The marks' colour: the drawer ink, or the ground colour on the Invisible backing over a light picture. */
        private fun fg(): Int = if (kit.stripInvisible && ink == IconInk.DARK) kit.p.ground else kit.p.drawerInk
        private fun fg(alpha: Float): Int = ColorUtils.setAlphaComponent(fg(), Math.round(alpha * 255))

        override fun onDraw(c: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val bare = kit.stripInvisible
            // White marks straight on the picture wear the top icons' soft drop shadow; dark ones need none.
            drawable?.color = fg()
            if (bare && ink == IconInk.LIGHT) drawable?.shadow(kit.dp(3f), kit.dp(1f), ColorUtils.setAlphaComponent(kit.p.ground, 140))
            else drawable?.shadow(0f, 0f, 0)
            when (kind) {
                Kind.GRIP -> {
                    paint.style = Paint.Style.FILL
                    paint.color = fg(0.3f)
                    box.set(cx - kit.dp(7f), cy - kit.dp(1.5f), cx + kit.dp(7f), cy + kit.dp(1.5f))
                    c.drawRoundRect(box, kit.dp(1.5f), kit.dp(1.5f), paint)
                }
                Kind.TOOL -> {
                    val h = kit.dpi(10f)
                    if (this === tools[ToolSlot.BRUSH]) drawBrushButton(c, cx, cy, h)
                    else {
                        val l = Math.round(cx) - h
                        val t = Math.round(cy) - h
                        val art = art
                        if (art != null) {
                            // The same soft lift the path icons wear when white marks sit straight on the picture.
                            if (bare && ink == IconInk.LIGHT) {
                                art.setTint(ColorUtils.setAlphaComponent(kit.p.ground, 140))
                                val dy = kit.dpi(1f)
                                art.setBounds(l, t + dy, l + 2 * h, t + 2 * h + dy)
                                art.draw(c)
                            }
                            art.setTint(fg())
                            art.setBounds(l, t, l + 2 * h, t + 2 * h)
                            art.draw(c)
                        } else {
                            drawable?.setBounds(l, t, l + 2 * h, t + 2 * h)
                            drawable?.draw(c)
                        }
                    }
                    // Always know what you paint with (owner, 11-27): lines or pixels, small in the corner.
                    makesLines?.let { lines ->
                        val s = kit.dp(9f)
                        cc.joycreator.joybrush.android.select.BrushModeBadge.drawMark(c, paint, lines, fg(),
                            cx + kit.dp(8f), cy + kit.dp(6f), s)
                    }
                }
                Kind.SIZE -> StripMarks.size(c, kit, paint, cx, cy, sizePx, wedge = !kit.look.numberSize, ink = fg())
                Kind.SWATCH -> StripMarks.palette(c, kit, paint, cx, cy, ColorUtils.setAlphaComponent(argb, 255), ink = fg())
                Kind.OPACITY -> {
                    // A gauge, so it can never be mistaken for the colour button: a faint track, an arc of drawer ink for
                    // how opaque, and inside it the colour at that opacity over a checkerboard.
                    val r = kit.dp(11f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = kit.dp(2.5f)
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = fg(0.22f)
                    c.drawCircle(cx, cy, r, paint)
                    paint.color = fg()
                    box.set(cx - r, cy - r, cx + r, cy + r)
                    c.drawArc(box, -90f, 360f * opacity.coerceIn(0f, 1f), false, paint)
                    val inner = kit.dp(6f)
                    c.save()
                    c.clipPath(android.graphics.Path().apply { addCircle(cx, cy, inner, android.graphics.Path.Direction.CW) })
                    paint.style = Paint.Style.FILL
                    val cell = inner / 2f
                    for (i in 0 until 4) for (j in 0 until 4) {
                        paint.color = if ((i + j) % 2 == 0) kit.p.drawerInk else kit.p.inkFaint
                        c.drawRect(cx - inner + i * cell, cy - inner + j * cell, cx - inner + (i + 1) * cell, cy - inner + (j + 1) * cell, paint)
                    }
                    paint.color = ColorUtils.setAlphaComponent(argb, Math.round(opacity * 255).coerceIn(0, 255))
                    c.drawCircle(cx, cy, inner, paint)
                    c.restore()
                }
            }
            if (chosen || isActivated) drawAccentRing(c, cx, cy)
        }

        /**
         * UI-JBRAND "Brush button": the brush's category icon (ART-1) on a disc of the colour in hand. The contrast guard
         * picks white or black for the icon, and rings the disc when the colour vanishes into the strip (black on dark).
         * Until the category art arrives, the plain brush icon stands in.
         */
        private fun drawBrushButton(c: Canvas, cx: Float, cy: Float, h: Int) {
            val colour = ColorUtils.setAlphaComponent(swatchItem.argb, 255)
            val r = kit.dp(13f)
            paint.style = Paint.Style.FILL
            paint.color = colour
            c.drawCircle(cx, cy, r, paint)
            // Bare on the picture the disc is always ringed in the marks' ink: the picture behind can be anything.
            if (kit.stripInvisible || ContrastGuard.needsRing(colour, kit.stripDark() or 0xFF000000.toInt())) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = Math.max(1f, kit.dp(1f))
                paint.color = fg()
                c.drawCircle(cx, cy, r, paint)
            }
            val ink = ContrastGuard.inkOn(colour)
            val art = host.brushKind()?.let { JbArt.drawable(context, JbArt.category(it)) }
            val d = art ?: brushIcon
            if (art == null) brushIcon.color = ink else art.setTint(ink)
            val k = if (art != null) kit.dpi(9f) else h - kit.dpi(1f)
            d.setBounds(Math.round(cx) - k, Math.round(cy) - k, Math.round(cx) + k, Math.round(cy) + k)
            d.draw(c)
        }

        private fun drawAccentRing(c: Canvas, cx: Float, cy: Float) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = kit.dp(1.5f)
            paint.shader = SelectAccent.shader(kit, width.toFloat(), height.toFloat())
            paint.alpha = (ringAlpha * 255).toInt().coerceIn(0, 255)
            c.drawCircle(cx, cy, kit.dp(15f) * ringScale, paint)
            paint.shader = null
            paint.alpha = 255
            paint.style = Paint.Style.FILL
        }

        /** The size dot: 1 px → 2 dp, 256 px and up → 9 dp, on a log scale so small brushes are told apart. */
        private fun dotRadius(px: Float): Float {
            val t = (ln(px.coerceIn(1f, 256f).toDouble()) / ln(256.0)).toFloat()
            return kit.dp(2f + 7f * t)
        }
    }

    /** Drag the grip to move the strip; the strip follows the finger and [Host.stripDropped] decides where it lands. */
    private inner class GripTouch : OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; parent?.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> { translationX = e.rawX - downX; translationY = e.rawY - downY }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val cx = left + translationX + width / 2f
                    val cy = top + translationY + height / 2f
                    translationX = 0f; translationY = 0f
                    if (e.actionMasked == MotionEvent.ACTION_UP) host.stripDropped(cx, cy)
                }
            }
            return true
        }
    }

    /**
     * Size or opacity: a drag up or down changes it (up is more), a tap opens its slider. The drag is JB-2.16a's
     * [SizeOpacityDrag], so the strip and the three-finger swipe feel the same: size doubles every 160 dp.
     */
    private inner class ValueTouch(private val sizeAxis: Boolean) : OnTouchListener {
        private var downY = 0f
        private var downX = 0f
        private var drag: SizeOpacityDrag? = null
        private var was = 0f
        private val slop = ViewConfiguration.get(context).scaledTouchSlop

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; drag = null
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - downY
                    if (drag == null && hypot(e.rawX - downX, dy) > slop) {
                        drag = SizeOpacityDrag(host.sizeNow(), host.opacityNow(), host.zoom(), resources.displayMetrics.density)
                        was = if (sizeAxis) host.sizeNow() else host.opacityNow()
                    }
                    val d = drag ?: return true
                    report(d, dy, done = false)
                }
                MotionEvent.ACTION_UP -> {
                    val d = drag
                    if (d != null) report(d, e.rawY - downY, done = true)
                    else { v.performClick(); if (sizeAxis) host.sizeTapped(v) else host.opacityTapped(v) }
                    drag = null
                }
                MotionEvent.ACTION_CANCEL -> {
                    // It was a palm, or the phone took the touch: the value is as it was.
                    if (drag != null) { if (sizeAxis) host.sizeDragged(was, true) else host.opacityDragged(was, true) }
                    drag = null
                }
            }
            return true
        }

        /** Size: up → the drag's +x (bigger). Opacity: the drag's own y, where up is more. */
        private fun report(d: SizeOpacityDrag, dy: Float, done: Boolean) {
            if (sizeAxis) { d.move(-dy, 0f); host.sizeDragged(d.size, done) }
            else { d.move(0f, dy); host.opacityDragged(d.opacity, done) }
        }
    }

    /**
     * The current-brush button (owner, 12-04): tap and hold as before; drag up or down = size, live, with the size HUD;
     * sideways past [BrushButtonDrag.COLOUR_ENTER_DP] = the size snaps back and the drag is the eyedropper (lift on the
     * drawing takes the colour); back inside = the pick is dropped and it is the size scrubber again. The decisions are
     * [BrushButtonDrag]'s; this only feeds it and passes its answers on. Finger and S Pen alike.
     */
    private inner class BrushTouch : OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var drag: BrushButtonDrag? = null
        private var held = false
        private var strayed = false
        private var view: View? = null
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        // A handler of its own, not View.postDelayed: that one waits for the view to be attached.
        private val clock = android.os.Handler(android.os.Looper.getMainLooper())
        private val hold = Runnable { held = true; view?.performLongClick() }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; held = false; strayed = false; view = v
                    drag = if (host.brushDragAllowed())
                        BrushButtonDrag(host.sizeNow(), host.zoom(), resources.displayMetrics.density) else null
                    v.isPressed = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    clock.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (held) return true
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    val d = drag
                    if (d == null) {
                        if (hypot(dx, dy) > slop) { strayed = true; clock.removeCallbacks(hold); v.isPressed = false }
                        return true
                    }
                    val step = d.move(dx, dy)
                    if (d.moved) { clock.removeCallbacks(hold); v.isPressed = false }
                    if (step.sizeCancelled) host.brushSizeDragged(d.startSize, done = true)
                    if (step.colourCancelled) host.brushPickEnded(take = false)
                    when (step.mode) {
                        BrushButtonDrag.Mode.SIZE -> host.brushSizeDragged(step.sizePx, done = false)
                        BrushButtonDrag.Mode.COLOUR -> host.brushPickMoved(e.rawX, e.rawY,
                            finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER)
                        BrushButtonDrag.Mode.PENDING -> {}
                    }
                }
                MotionEvent.ACTION_UP -> {
                    clock.removeCallbacks(hold); v.isPressed = false
                    val d = drag
                    drag = null
                    if (held) return true
                    when (d?.lift() ?: if (strayed) null else BrushButtonDrag.Lift.TAP) {
                        BrushButtonDrag.Lift.TAP -> v.performClick()
                        BrushButtonDrag.Lift.KEEP_SIZE -> host.brushSizeDragged(d!!.sizePx, done = true)
                        BrushButtonDrag.Lift.TAKE_COLOUR -> host.brushPickEnded(take = true)
                        null -> {}
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    clock.removeCallbacks(hold); v.isPressed = false
                    // Taken away mid-drag (a system gesture): nothing changes, as if the finger had never moved.
                    when (drag?.mode) {
                        BrushButtonDrag.Mode.SIZE -> host.brushSizeDragged(drag!!.startSize, done = true)
                        BrushButtonDrag.Mode.COLOUR -> host.brushPickEnded(take = false)
                        else -> {}
                    }
                    drag = null
                }
            }
            return true
        }
    }

    private companion object {
        const val BRUSH_LABEL = "Brush — tap again for the brushes, hold for this brush's settings, " +
            "drag up or down for its size, drag sideways onto the drawing to pick a colour"
        const val PULSE_CYCLE_MS = 600L
        const val PULSE_COUNT = 2
        const val SELECT_LABEL = "Select — tap a line to pick it, tap again for the one under it, draw a loop, or tap again for Settings"
    }
}
