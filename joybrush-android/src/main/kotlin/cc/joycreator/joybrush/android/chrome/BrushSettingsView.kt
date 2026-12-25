package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_WATERCOLOUR
import cc.joycreator.joybrush.core.chrome.BrushKnobs
import cc.joycreator.joybrush.core.chrome.BrushTuning

/**
 * A brush's advanced settings (owner, 2026-09-30): opened by holding a brush in the drawer, or from the ⋯ menu. A live
 * [preview] on top — the brush's own strokes, redrawn as a slider moves — and one slider per thing the brush can do
 * ([BrushKnobs]). The sheet does NOT catch the canvas, so a test stroke on the drawing is always one move away.
 *
 * [base] is the brush as it ships; [start] the saved slider positions. [onChange] hears every move with the whole set of
 * positions (`done` when the finger lifts), [onReset] forgets them, [onTest] draws the test sheet on the drawing, [onDone]
 * closes the sheet. The sliders look like the rest of the chrome's (JoyBrushActivity.tintSlider), and every control
 * carries its hover label.
 */
@SuppressLint("ViewConstructor")
class BrushSettingsView(
    private val kit: ChromeKit,
    private val base: BrushPreset,
    start: Map<String, Float>,
    preview: View,
    private val onChange: (positions: Map<String, Float>, done: Boolean) -> Unit,
    private val onReset: () -> Unit,
    private val onTest: () -> Unit,
    private val onDone: () -> Unit,
    /** Wipes what the person drew on the preview (null: no Clear button). */
    private val onClear: (() -> Unit)? = null,
    /** Null means this engine always makes pixels and must not offer a switch. */
    editableLines: Boolean? = null,
    private val onEditableLinesChanged: (Boolean) -> Unit = {},
    /** BRUSH-UI section K.3: draws a slider's end picture (null: words only). */
    endPicture: ((BrushPreset, Int, Int, cc.joycreator.joybrush.core.brush.TestStroke.Part, Float?, (android.graphics.Bitmap) -> Unit) -> (() -> Unit))? = null,
    /** W1-P034/P035: the media tick boxes kept with the positions but not in the brush file (MediaChoices). */
    private val mediaChoices: List<MediaChoices.Choice> = emptyList(),
    /** PRV-a: a picture this brush is made of, by its path (null: the sheet shows none). */
    brushPicture: ((String) -> ByteArray?)? = null,
) : LinearLayout(kit.context) {
    private val mediaBoxes = ArrayList<Pair<MediaChoices.Choice, android.widget.CheckBox>>()
    private val endPictures = endPicture?.let { SliderEndPictures(it) }
    /** Each slider's two end pictures, redrawn when the settings settle. */
    private val endViews = ArrayList<Triple<BrushKnobs.Knob, android.widget.ImageView, android.widget.ImageView>>()

    private var positions = start
    private val rows = ArrayList<Triple<BrushKnobs.Knob, SeekBar, TextView>>()
    /** The slider under the finger's Peek, while one is held. */
    private var peek: Peek? = null
    private val checks = ArrayList<Pair<BrushKnobs.Knob, android.widget.CheckBox>>()
    /** True while Reset sets the controls, so it is not heard as the owner ticking them. */
    private var refreshing = false
    private val penDot = PenReadingView(kit)
    private val pressureCurve = CurveEditorView(kit, "Pressure", BrushKnobs.curveHandles(tuned(), "pressure")) { h, done -> curveMoved("pressure", h, done) }
    private val tiltCurve = CurveEditorView(kit, "Tilt", BrushKnobs.curveHandles(tuned(), "tilt")) { h, done -> curveMoved("tilt", h, done) }
    /** BRUSH-UI section K.4: the mark it leaves seen from above, upright to laid over; stacked under the tilt curve. */
    private val footprint = FootprintView(kit)
    /** BRUSH-UI section K: each group's first row, for the top bar's round buttons to jump to. */
    private val groupStarts = LinkedHashMap<cc.joycreator.joybrush.core.chrome.BrushKnobGroups.Group, View>()
    private lateinit var header: BrushEditorHeader
    private lateinit var scroll: ScrollView
    private val stage = preview
    /** The most the settings' list may take, for the screen as it is now. */
    private var listMaxPx = 0

    /**
     * JBW-2: with the phone sideways the test pad left the settings a sliver (74 of 344 dp). A short screen gets the pad
     * Unibrush's settings already use there, and the list has the rest. Read at every measure, so a turn follows.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Preview + sliders take at most ~55% of a short screen, so the drawing above stays free for test strokes; on a
        // taller one the cap stops at what the Note 9 had (dp as drawn: a 20:9 phone must not stretch the sheet).
        val sheet = minOf((resources.displayMetrics.heightPixels * 0.55f).toInt(), kit.dpi(MAX_SHEET_DP))
        val pad = if (sheet < kit.dpi(SHORT_SHEET_DP)) SHORT_PREVIEW_DP else PREVIEW_DP
        stage.layoutParams?.height = kit.dpi(pad)
        listMaxPx = sheet - kit.dpi(pad + 48f)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /**
     * What the pen reads now, from the drawing or the preview: the pen dot, and the markers on the two curves. [tilt] in
     * radians from upright, [orientation] as Android's AXIS_ORIENTATION.
     */
    fun showReading(pressure: Float, tilt: Float, orientation: Float) {
        penDot.show(pressure, tilt, orientation)
        // §L 3: while the pen presses, both curves fill to where it reads; on lift a grey marker keeps the last stroke's end.
        pressureCurve.showReading(if (pressure > 0f) pressure else Float.NaN, pressure > 0f)
        tiltCurve.showReading(BrushKnobs.tiltCurveInput(tuned(), tilt), pressure > 0f)
        footprint.showTilt(tilt)
    }

    private fun curveMoved(curve: String, handles: List<Float>, done: Boolean) {
        val keys = BrushKnobs.curveKeys(curve)
        positions = positions + keys.zip(handles)
        if (base.engine == ENGINE_WATERCOLOUR) {
            // Watercolor's lookup table requires ordered x handles. Show the clamped
            // handle position as it is applied, including while a handle is dragged.
            val actual = BrushKnobs.curveHandles(tuned(), curve)
            positions = positions + keys.zip(actual)
            (if (curve == "pressure") pressureCurve else tiltCurve).setHandles(actual)
        }
        onChange(positions, done)
    }

    /** The brush as the sliders have it now. */
    private fun tuned(): BrushPreset = BrushTuning.apply(base, mapOf(base.id to positions))

    init {
        orientation = VERTICAL

        // BRUSH-UI section K.1: Studio's drawer header. Name, the setting groups as round buttons, Done and cancel.
        val sliderKnobs = BrushKnobs.forBrush(base).filter { it.slider || it.toggle }
        val groups = sliderKnobs.map { cc.joycreator.joybrush.core.chrome.BrushKnobGroups.groupOf(it.key) }.distinct().sortedBy { it.ordinal }
        header = BrushEditorHeader(kit, base.name, groups,
            onGroup = { g -> groupStarts[g]?.let { v -> scroll.smoothScrollTo(0, v.top) } },
            onDone = { onDone() })
        addView(header, LayoutParams(MATCH, WRAP).apply { setMargins(kit.dpi(2f), 0, 0, kit.dpi(2f)) })

        kit.label(preview, "Live preview of ${base.name}: a swoosh, then pressure, tilt, speed and turn one at a time, redrawn as " +
            "you move a slider. Draw on it too: your strokes are redrawn with every change")
        addView(preview, LayoutParams(MATCH, kit.dpi(PREVIEW_DP)).apply { setMargins(kit.dpi(4f), 0, kit.dpi(4f), kit.dpi(2f)) })
        // The stage's own actions, small, under it: nothing from the old title row is lost.
        val stageActions = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.END }
        stageActions.addView(button("Reset", "Put every slider back to how this brush ships") {
            positions = emptyMap()
            onReset()
            refresh()
        })
        onClear?.let { clear -> stageActions.addView(button("Clear", "Wipe what you drew on the preview; the sample strokes stay") { clear() }) }
        stageActions.addView(button("Test", "Draw a sheet of test strokes on the drawing with this brush. One undo removes them") { onTest() })
        addView(stageActions, LayoutParams(MATCH, WRAP))

        val list = LinearLayout(context).apply { orientation = VERTICAL }
        BroughtInLine.of(kit, base)?.let { list.addView(it, LayoutParams(MATCH, WRAP)) }
        brushPicture?.let { BrushPicturesLine.of(kit, base, it) }?.let { list.addView(it, LayoutParams(MATCH, WRAP)) }
        if (editableLines == null) {
            list.addView(text(cc.joycreator.joybrush.android.select.BrushModeBadge.PIXELS_LABEL, 12f).apply {
                setPadding(kit.dpi(6f), kit.dpi(8f), kit.dpi(6f), kit.dpi(8f))
            }, LayoutParams(MATCH, WRAP))
        } else {
            list.addView(cc.joycreator.joybrush.android.select.SelectPillSwitch(kit).apply {
                text = "Editable lines"
                textSize = 13f
                setTextColor(kit.p.drawerInk)
                minHeight = kit.dpi(ChromeKit.TOUCH_DP)
                setPadding(kit.dpi(6f), 0, kit.dpi(6f), 0)
                isChecked = editableLines
                kit.label(this, "Editable lines")
                setOnCheckedChangeListener { _, on -> onEditableLinesChanged(on) }
            }, LayoutParams(MATCH, WRAP))
        }
        for (choice in mediaChoices) list.addView(mediaRow(choice), LayoutParams(MATCH, WRAP))
        // How the brush hears the pen, the row every brush editor shares (owner's mockup, BRUSH-UI §L 4-6): the pen
        // monitor, the footprints at 0 / 35 / 70 degrees, then the Pressure and Tilt curves.
        val hearing = PenHearingRow(kit, penDot, footprint, pressureCurve, tiltCurve)
        list.addView(hearing, LayoutParams(MATCH, WRAP).apply { setMargins(kit.dpi(4f), 0, kit.dpi(4f), kit.dpi(6f)) })
        // Grouped, in the top bar's order; each group opens with its name, and its first row is where its button jumps.
        for (g in groups) {
            val title = text(g.label.uppercase(), 10.5f).apply {
                setTextColor(kit.p.drawerDim); letterSpacing = .08f
                setPadding(kit.dpi(6f), kit.dpi(10f), kit.dpi(6f), kit.dpi(2f))
            }
            list.addView(title, LayoutParams(MATCH, WRAP))
            groupStarts[g] = title
            for (knob in sliderKnobs.filter { cc.joycreator.joybrush.core.chrome.BrushKnobGroups.groupOf(it.key) == g }) {
                if (knob.toggle) list.addView(checkRow(knob)) else list.addView(row(knob))
            }
        }
        scroll = ScrollView(context).apply { addView(list, ViewGroup.LayoutParams(MATCH, WRAP)) }
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            header.active = groupStarts.entries.lastOrNull { it.value.top <= y + kit.dpi(12f) }?.key ?: groups.firstOrNull()
        }
        addView(object : LinearLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(listMaxPx.coerceAtLeast(1), MeasureSpec.AT_MOST))
            }
        }.apply { addView(scroll, LayoutParams(MATCH, WRAP)) }, LayoutParams(MATCH, WRAP))
        footprint.show(tuned())
    }

    /** The two end pictures of [knob]'s slider, for the brush as it is now with only that setting moved. */
    private fun askEnds(knob: BrushKnobs.Knob, low: android.widget.ImageView, high: android.widget.ImageView) {
        val q = endPictures ?: return
        val now = tuned()
        try {
            // Softness, shape and size show one dab; everything else the S-turns (core/chrome/BrushKnobGroups).
            val part = if (cc.joycreator.joybrush.core.chrome.BrushKnobGroups.endsOf(knob.key).picture ==
                cc.joycreator.joybrush.core.chrome.BrushKnobGroups.EndPicture.DAB) cc.joycreator.joybrush.core.brush.TestStroke.Part.DAB else cc.joycreator.joybrush.core.brush.TestStroke.Part.SWOOSH
            val lo = knob.set(now, 0f); val hi = knob.set(now, 1f)
            // A dab setting that changes the size (Size itself) draws both ends at the larger end's scale, so they differ.
            val scale = if (part == cc.joycreator.joybrush.core.brush.TestStroke.Part.DAB && lo.size.base != hi.size.base)
                maxOf(lo.size.base, hi.size.base).takeIf { it > 0f && it.isFinite() } else null
            q.ask(low, lo, part, scale)
            q.ask(high, hi, part, scale)
        } catch (e: Exception) {
            android.util.Log.w("JoyBrushEnds", "no end pictures for ${knob.key}", e)
        }
    }

    /** After a setting settles, every slider's ends follow (they depend on the other settings). */
    private fun refreshEnds() { for ((k, a, b) in endViews) askEnds(k, a, b) }

    override fun onDetachedFromWindow() { endPictures?.close(); super.onDetachedFromWindow() }

    private fun refresh() {
        val p = tuned()
        footprint.show(p)
        refreshing = true
        for ((knob, box) in checks) box.isChecked = knob.get(p) >= 0.5f
        for ((choice, box) in mediaBoxes) box.isChecked = MediaChoices.isOn(positions, choice)
        refreshing = false
        pressureCurve.setHandles(BrushKnobs.curveHandles(p, "pressure"))
        tiltCurve.setHandles(BrushKnobs.curveHandles(p, "tilt"))
        for ((knob, seek, value) in rows) {
            seek.progress = Math.round(knob.get(p) * STEPS)
            value.text = knob.show(p)
        }
    }

    private fun row(knob: BrushKnobs.Knob): LinearLayout {
        val box = LinearLayout(context).apply { orientation = VERTICAL }
        val head = LinearLayout(context).apply { orientation = HORIZONTAL }
        val now = tuned()
        val name = text(knob.label, 13f)
        val value = text(knob.show(now), 12f).apply { typeface = JbType.mono(context) }
        kit.label(name, knob.hint)
        head.addView(name, LayoutParams(0, WRAP, 1f))
        head.addView(value, LayoutParams(WRAP, WRAP))
        val seek = SeekBar(context).apply {
            tint(this)
            max = STEPS
            progress = Math.round(knob.get(now) * STEPS)
            kit.label(this, "${knob.label}: ${knob.hint}")
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    positions = positions + (knob.key to progress / STEPS.toFloat())
                    value.text = knob.show(tuned())
                    onChange(positions, false)
                }

                // UI-JBRAND Peek: the sheet fades to this one slider while the finger is on it.
                override fun onStartTrackingTouch(bar: SeekBar) { peek?.end(); peek = Peek.begin(box) }

                override fun onStopTrackingTouch(bar: SeekBar) { peek?.end(); peek = null; onChange(positions, true); refreshEnds() }
            })
        }
        rows.add(Triple(knob, seek, value))
        box.addView(head, LayoutParams(MATCH, WRAP).apply { setMargins(kit.dpi(6f), kit.dpi(2f), kit.dpi(6f), 0) })
        // BRUSH-UI section K.3: what each end does, in words, always (the end pictures join them once the preview can
        // draw a short piece of the test stroke).
        val ends = cc.joycreator.joybrush.core.chrome.BrushKnobGroups.endsOf(knob.key)
        val track = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // Each end: its picture (when the host can draw one) over its word.
        fun end(word: String, alignEnd: Boolean): Pair<LinearLayout, android.widget.ImageView?> {
            val col = LinearLayout(context).apply { orientation = VERTICAL; gravity = if (alignEnd) Gravity.END else Gravity.START }
            val pic = if (endPictures != null) android.widget.ImageView(context).apply {
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            } else null
            pic?.let { col.addView(it, LayoutParams(kit.dpi(46f), kit.dpi(22f))) }
            col.addView(text(word, 10.5f).apply {
                setTextColor(kit.p.drawerDim); gravity = if (alignEnd) Gravity.END else Gravity.START
                minWidth = kit.dpi(44f); maxWidth = kit.dpi(64f)
            }, LayoutParams(WRAP, WRAP))
            kit.label(col, "${knob.label} at its ${if (alignEnd) "highest" else "lowest"}: $word")
            return col to pic
        }
        val (lowCol, lowPic) = end(ends.low, false)
        val (highCol, highPic) = end(ends.high, true)
        track.addView(lowCol, LayoutParams(WRAP, WRAP).apply { marginStart = kit.dpi(6f) })
        track.addView(seek, LayoutParams(0, kit.dpi(34f), 1f))
        track.addView(highCol, LayoutParams(WRAP, WRAP).apply { marginEnd = kit.dpi(6f) })
        box.addView(track, LayoutParams(MATCH, WRAP))
        if (lowPic != null && highPic != null) {
            endViews += Triple(knob, lowPic, highPic)
            lowPic.post { askEnds(knob, lowPic, highPic) }
        }
        return box
    }

    /** An on/off setting as a checkbox, in the chrome's ink. */
    private fun checkRow(knob: BrushKnobs.Knob): android.widget.CheckBox = android.widget.CheckBox(context).apply {
        textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START   // right to left, an English name stood beside the next box
        text = knob.label
        textSize = 13f
        setTextColor(kit.p.drawerInk)
        buttonTintList = ColorStateList.valueOf(kit.p.drawerInk)
        isChecked = knob.get(tuned()) >= 0.5f
        minHeight = kit.dpi(ChromeKit.TOUCH_DP)
        kit.label(this, knob.hint)
        setOnCheckedChangeListener { _, on ->
            if (refreshing) return@setOnCheckedChangeListener
            positions = positions + (knob.key to if (on) 1f else 0f)
            onChange(positions, true)
        }
        checks.add(knob to this)
    }

    /** A media choice's tick box: kept in the positions under its own key, so Reset returns it to its default. */
    private fun mediaRow(choice: MediaChoices.Choice): android.widget.CheckBox = android.widget.CheckBox(context).apply {
        textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START   // right to left, an English name stood beside the next box
        text = choice.label
        textSize = 13f
        setTextColor(kit.p.drawerInk)
        buttonTintList = ColorStateList.valueOf(kit.p.drawerInk)
        isChecked = MediaChoices.isOn(positions, choice)
        minHeight = kit.dpi(ChromeKit.TOUCH_DP)
        setPadding(kit.dpi(6f), 0, kit.dpi(6f), 0)
        kit.label(this, choice.hint)
        setOnCheckedChangeListener { _, on ->
            if (refreshing) return@setOnCheckedChangeListener
            positions = positions + (choice.key to if (on) 1f else 0f)
            onChange(positions, true)
        }
        mediaBoxes.add(choice to this)
    }

    private fun text(s: String, sp: Float): TextView = TextView(context).apply {
        text = s
        textSize = sp
        setTextColor(kit.p.drawerInk)
    }

    private fun button(s: String, label: String, action: () -> Unit): TextView = StageButton.make(kit, s, label, action)

    /** The chrome's slider: the chosen fill (UI-JBRAND), never the platform's accent. */
    private fun tint(s: SeekBar) = JbSlider.style(s, kit)

    companion object {
        /** The live preview's height, dp. */
        const val PREVIEW_DP = 180f
        /** The preview's height on a short screen, and the sheet height that counts as short (as Unibrush's settings). */
        const val SHORT_PREVIEW_DP = 96f
        const val SHORT_SHEET_DP = 400f
        /** The most the preview and sliders take: 55% of the Note 9's 846 dp. Taller screens get no more. */
        const val MAX_SHEET_DP = 465f
        private const val STEPS = 100
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
