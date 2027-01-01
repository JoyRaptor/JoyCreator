package cc.joycreator.joybrush.android.select

import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.JbIcon
import cc.joycreator.joybrush.android.chrome.Popovers
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.SelectOverlayView
import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.chrome.IconContrast
import cc.joycreator.joybrush.core.chrome.IconInk
import cc.joycreator.joybrush.core.select.PaintFloat
import cc.joycreator.joybrush.core.select.SelectRouter
import cc.joycreator.joybrush.core.select.SelectionMaskAdmission
import cc.joycreator.joybrush.core.select.SelectionState
import com.fadcam.ui.faditor.transform.HandleModel
import com.fadcam.ui.faditor.transform.TransformOverlayView

/**
 * JB-5.20e — puts the Select tool on the screen and keeps its pieces in step (spec §K, the owner's locked design):
 * - the [tool] is the canvas's [JbCanvasView.tool] for good; [selectToolInHand] says whether the strip's Select is chosen
 *   (with a brush chosen, only the S Pen button selects, R42, and the pen paints, D12);
 * - the Studio box (`TransformOverlayView`, R16) in its clean style (K5/K6), the rotate handle below (K4), no pills, no
 *   loupe (the canvas is GL), two fingers anywhere (P8 B), with [SelectRouter.boxTakes] as its touch gate;
 * - the [SelectOverlayView] for the loop, glow, crosshair, nudge ring, tip dots and marching ants;
 * - the row ABOVE the selection and the bar at the bottom, both on the paper with icon ink by brightness (K2, K3);
 * - the count scrubber beside a tap in dense lines (K11).
 *
 * The activity creates one and calls [attach]; the few lines that need are the Lead's (spec §H).
 */
class SelectController(
    private val kit: ChromeKit,
    /** The FrameLayout that holds the canvas: the box and the overlay go directly above it (so a declined contact reaches it). */
    private val root: FrameLayout,
    private val canvas: JbCanvasView,
    private val host: SelectionHost,
    private val popovers: Popovers,
    private val app: App,
) {
    /** What only the activity knows or owns. */
    interface App {
        /** The paper's colour (K3: the row and bar wear it). */
        fun paperArgb(): Int
        /** The strip's colour picker, opened for the selection; [onPicked] recolours (ONE step). */
        fun openColour(anchor: View, current: Int, onPicked: (Int) -> Unit)
        /** The line brushes only (a pixel brush cannot take a line); [onPicked] re-brushes (ONE step). */
        fun openLineBrushes(anchor: View, onPicked: (String) -> Unit)
        /** The icon a brush shows on the row's brush chip. */
        fun brushIcon(brushId: String): JbIcon
        /** ART-c: the name of ART-1's icon for this brush's kind (`ic_jb_cat_<kind>`), or null for the path icon. */
        fun brushArt(brushId: String): String? = null
        /** A copied text layer's words put down on a text layer of their own (ONE undo press), selected. False = they can't be. */
        fun placeWords(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): Boolean = false
        /** A fresh line id (Duplicate). */
        fun newLineId(): String
        /** The selection changed: whether there is one now (JB-sel2: once a photo is down, the brush comes back). */
        fun selectionIs(there: Boolean) {}
        /** Copy selected lines and their frozen brushes into the in-app session clipboard. */
        fun copySelection(selection: SelectionState.Selection)
        /**
         * Cut: copy the selected lines, then delete them as ONE undo step (owner rule: one press, one step; before
         * 11-27 it took Copy then Delete, two presses to undo). The copy itself writes no step.
         */
        fun cutSelection(selection: SelectionState.Selection) {}
        /** K8/K22: strip width, colour and brush affect selected lines; pulse their selection rings briefly on entry. */
        fun restyleRing(on: Boolean, pulse: Boolean)
        /** DAY-13: a tap by colour is still being answered: the strip's Select button shows it, nothing on the canvas does. */
        fun looking(on: Boolean) {}
        /** K18/Q2: the shelf choice, persisted by the host. */
        fun paintMakesLines(): Boolean
        fun setPaintMakesLines(on: Boolean)
        /** Enable the explanatory caption only after the host implements per-brush priority (L3). */
        fun perBrushLinesOverrideShelf(): Boolean = false
        /** Accepted resting finger across canvas/chrome while the pen owns the count; exclude rejected palms. */
        fun hasRestingThumbForCount(): Boolean
    }

    /** The owner's picks and Settings (spec §K). */
    data class Picks(
        val chipsInRow: Boolean = true,       // P3 B (false = C, the strip only)
        val crosshair: Boolean = true,        // P4 B
        val chipsReRead: Boolean = true,      // P5 A
        val plusChip: Boolean = true,         // P6 A
        val fadeRest: Float = 0.66f,          // P2 A
        val fingerSelects: Boolean = false,   // K18 (P10 B default)
        val pickLocked: Boolean = false,
        val boxSelect: Boolean = false,       // Concepts parity 12-05: Lasso | Box
    )

    private val preferences = SelectPreferences(kit.context)
    var picks = Picks(
        fingerSelects = preferences.fingerSelects,
        pickLocked = preferences.pickLocked,
        fadeRest = if (preferences.dimRest) 0.66f else 0f,
        boxSelect = preferences.boxSelect,
    )
        set(value) { field = value; applyPicks(); refresh() }

    private val toast = SelectToast(kit, root, app::paperArgb, canvas::sampleScreen)
    private val toolHost = object : SelectionHost by host {
        override fun toast(text: String, action: String?, onAction: (() -> Unit)?) = showToast(text, action, onAction)
    }
    val tool = SelectTool(toolHost, kit.dp(1f), { !canvas.fingersDraw })
    private val overlay = SelectOverlayView(kit.context, tool)
    private val box = TransformOverlayView(kit.context)
    private val boxHost = SelectBoxHost(tool, { canvas.view }, { RectF(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat()) })
    private val row = SelectRowView(kit, RowActions())
    private val bar = SelectBarView(kit, BarChips())
    private val count = SelectCountView(kit, CountChoices())
    private var countSession: SelectTool.CountSession? = null
    private var rowInk: IconInk? = null
    private var barInk: IconInk? = null
    private var countInk: IconInk? = null
    private var inkGeneration = 0L
    private var boxMoving = false
    /** DAY-13: a tap by colour on a large layer takes a while; a short one says nothing. */
    private val sayLooking = Runnable { app.looking(tool.lookingAtColour) }
    private var ringWasOn = false
    private val colourDrag = SelectColourDrag(kit.dp(1f), move = { rawX, rawY, finger ->
        val at = IntArray(2)
        canvas.getLocationOnScreen(at)
        canvas.dragEyedropMove(rawX - at[0], rawY - at[1], finger)
    }, end = canvas::dragEyedropEnd)

    /** Whether the strip's Select tool is the one in the hand. */
    var selectToolInHand: Boolean
        get() = tool.selectToolInHand
        set(value) { tool.selectToolInHand = value; refresh() }

    fun attach() {
        tool.updateView(canvas.view)
        val at = root.indexOfChild(canvas) + 1
        val match = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        root.addView(overlay, at, match)
        root.addView(box, at + 1, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.setHost(boxHost, HandleModel())
        box.setCleanStyle(true)
        box.setRotateKnobBelow(true)
        box.setBendPillVisible(false)
        box.setLoupeEnabled(false)
        box.setPinchAnywhere(true)
        box.setTouchGate { e, kind -> gate(e, kind) }
        box.visibility = View.GONE
        boxHost.onGesture = { moving ->
            inkGeneration++
            countInk = null
            boxMoving = moving
            if (moving) { row.fadeOut(); count.visibility = View.GONE }
            else { place(); readInk(); row.fadeIn() }
        }
        root.addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, kit.dpi(44f)))
        root.addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, kit.dpi(40f)))
        root.addView(count, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, kit.dpi(44f)))
        row.visibility = View.GONE; bar.visibility = View.GONE; count.visibility = View.GONE
        tool.listener = object : SelectTool.Listener {
            override fun selectionChanged() { refresh(); app.selectionIs(tool.selection != null) }
            override fun overlayChanged() { overlay.invalidate() }
            override fun lookingChanged() {
                root.removeCallbacks(sayLooking)
                if (tool.lookingAtColour) root.postDelayed(sayLooking, 330L) else app.looking(false)
            }
        }
        canvas.tool = tool
        root.viewTreeObserver.addOnGlobalLayoutListener(layoutWatch)
        applyPicks()
    }

    fun detach() {
        inkGeneration++
        root.viewTreeObserver.removeOnGlobalLayoutListener(layoutWatch)
        root.removeCallbacks(chromeWatch)
        root.removeCallbacks(sayLooking)
        app.looking(false)
        tool.end()
        toast.dispose()
        if (canvas.tool === tool) canvas.tool = null
        listOf<View>(overlay, box, row, bar, count).forEach { root.removeView(it) }
    }

    /** The paper changed: the row, bar and box ink follow. */
    fun paperChanged() { rowInk = null; barInk = null; countInk = null; refresh() }

    /**
     * A sheet is over the canvas (the brush swap list, D25): Joy Brush's sheets are see-through by design, so the row, bar
     * and count step aside while it is open (seen on the Note 9: the row's icons showed through the drawer).
     */
    fun coveredBySheet(covered: Boolean) { if (sheetOver != covered) { sheetOver = covered; refresh() } }
    private var sheetOver = false

    /** Chain from canvas.onViewMoved alongside existing chrome sampling; keep picks anchored to the drawing. */
    fun viewMoved() {
        tool.updateView(canvas.view)
        inkGeneration++
        box.refresh()
        overlay.invalidate()
        place()
        readInk()
    }

    /** The activity's SelectionHost.toast forwards notes here, including optional Undo actions. */
    fun showToast(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
        // A finger's stroke beside a brush that caught nothing was most likely meant to draw (JB-fingerhint).
        val nothing = tool.fingerLoop && (text == PaintFloat.NO_PAINT || text == SelectionMaskAdmission.NO_AREA + ".")
        if (nothing && onFingerFoundNothing?.invoke() == true) return
        val words = if (nothing) PaintFloat.NO_PAINT else text
        lastNote = words
        toast.show(words, action, onAction)
    }
    /** A finger's stroke beside a brush caught nothing; true: the screen has said what a finger does there. */
    var onFingerFoundNothing: (() -> Boolean)? = null
    /** The last thing said here, for the benches. */
    internal var lastNote: String? = null

    /** The strip's pulsing width control opens the same selection-weight slider as the floating row. */
    fun showWeightSlider(anchor: View) = RowActions().weightSlider(anchor)

    /** Cancel an unfinished preview before Undo/Redo, retaining the selected line identities. */
    fun beforeHistoryChange() {
        tool.cancel(); tool.cancelBox(); tool.cancelBend()
        // G9: Undo or Redo puts paint back where it was; a floating paint selection would then show the wrong place (D19).
        if (tool.selection is SelectionState.Pixels) { tool.end(); refresh() }
    }

    /** K18: the strip calls this when Select is tapped while it is already in the hand. */
    fun showSettings(anchor: View) {
        tool.updateView(canvas.view)
        preferences.observeLockedLines(host.visibleLines().any { it.locked })
        val settings = SelectSettingsView(kit, picks.fingerSelects, app.paintMakesLines(),
            onFingerSelects = { on ->
                preferences.fingerSelects = on
                val modes = onFingerSelects
                if (modes != null) modes(on) else picks = picks.copy(fingerSelects = on)
            },
            onPaintMakesLines = app::setPaintMakesLines,
            pickLocked = picks.pickLocked,
            dimRest = picks.fadeRest > 0f,
            canPasteLines = LineSelectionClipboard.hasLines,
            onSelectAllLines = { popovers.close(); tool.selectAllLines(); refresh() },
            onSelectAllPaint = (host as? CanvasSelectionHost)?.let { h -> {
                popovers.close()
                val unseen = canvas.unseenSentence(canvas.layers.activeId, "paint")
                if (unseen != null) h.toast(unseen)
                else h.paintBounds { r ->
                    if (r == null) h.toast("There is no paint on this layer.")
                    else { tool.selectAllPaint(r.x.toDouble(), r.y.toDouble(), (r.x + r.w).toDouble(), (r.y + r.h).toDouble()); refresh() }
                }
            } },
            onPasteLines = { popovers.close(); pasteLines() },
            onPickLocked = { on -> preferences.pickLocked = on; picks = picks.copy(pickLocked = on) },
            onDimRest = { on -> preferences.dimRest = on; picks = picks.copy(fadeRest = if (on) 0.66f else 0f); refresh() },
            showLockedOption = preferences.lockedOptionRevealed,
            perBrushLinesOverrideShelf = app.perBrushLinesOverrideShelf(),
            canPastePaint = PaintClipboard.hasPaint && host is CanvasSelectionHost,
            pictures = preferences.takeIf { host is CanvasSelectionHost },
            onPictures = { applyPicks(); refresh() },
            boxSelect = picks.boxSelect,
            onBoxSelect = { on -> preferences.boxSelect = on; picks = picks.copy(boxSelect = on) },
            onPastePaint = { popovers.close(); pastePaint() })
        showScrollableMenu(settings, anchor, Popovers.Side.BESIDE, widthDp = 260f)
    }

    private fun showScrollableMenu(content: View, anchor: View, side: Popovers.Side, widthDp: Float) {
        val scroll = SelectMenuScrollView(kit.context, content) { popovers.topInsetPx + kit.dpi(12f) }
        popovers.show(scroll, anchor, side, widthDp)
    }

    /** JB-FINGERS: Select's own "one finger" choice belongs to the finger mode the person is in; the screen sets it there. */
    var onFingerSelects: ((Boolean) -> Unit)? = null

    /** What the mode gives one finger beside a brush: select, nudge, pick with a tap, lift the crosshair with a hold. */
    fun fingers(s: cc.joycreator.joybrush.core.input.FingerSettings) {
        val drag = s.job(cc.joycreator.joybrush.core.input.FingerMove.ONE_DRAG)
        val select = cc.joycreator.joybrush.core.input.FingerJob.SELECT
        tool.fingerNudges = !s.everyFingerPaints && drag == cc.joycreator.joybrush.core.input.FingerJob.NUDGE
        tool.fingerTapSelects = !s.everyFingerPaints && s.oneTapIsFree && s.job(cc.joycreator.joybrush.core.input.FingerMove.ONE_TAP) == select
        tool.fingerHoldSelects = !s.everyFingerPaints && s.job(cc.joycreator.joybrush.core.input.FingerMove.ONE_HOLD) == select
        tool.fingerHoldTaken = s.job(cc.joycreator.joybrush.core.input.FingerMove.ONE_HOLD) == cc.joycreator.joybrush.core.input.FingerJob.LAST_TOOL
        tool.penButtonNudges = when (cc.joycreator.joybrush.core.input.PenTricksSettings.decode(s.penButtons).of(cc.joycreator.joybrush.core.input.PenSlot.SIDE_HELD)) {
            cc.joycreator.joybrush.core.input.PenTrick.NUDGE -> true
            cc.joycreator.joybrush.core.input.PenTrick.NONE -> false
            else -> null
        }
        val selects = !s.everyFingerPaints && drag == select
        if (picks.fingerSelects != selects) picks = picks.copy(fingerSelects = selects)
        if (s.everyFingerPaints && tool.selection != null) { tool.end(); refresh() }
    }

    // ── the touch gate (D12, P8 B) ──

    private fun gate(e: MotionEvent, kind: HandleModel.Kind?): Boolean {
        val pen = e.getToolType(0).let { it == MotionEvent.TOOL_TYPE_STYLUS || it == MotionEvent.TOOL_TYPE_ERASER }
        val button = pen && (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        val hit = when {
            kind == null -> SelectRouter.BoxHit.OFF
            kind == HandleModel.Kind.BODY -> if (tool.tipDots().any { kotlin.math.hypot(it[0] - e.x, it[1] - e.y) <= kit.dp(16f) }) SelectRouter.BoxHit.TIP else SelectRouter.BoxHit.BODY
            else -> SelectRouter.BoxHit.HANDLE
        }
        // A finger that nudges pushes the line itself, not the box round it.
        if (!pen && tool.fingerNudges && !tool.selectToolInHand && hit == SelectRouter.BoxHit.BODY && tool.selection is SelectionState.Lines) return false
        // DAY-5: adding to the paint selected or cutting from it, a drag inside the box draws the loop.
        if (tool.reshaping && hit == SelectRouter.BoxHit.BODY && tool.selectToolInHand) return false
        val takes = SelectRouter.boxTakes(hit, if (pen) SelectRouter.Kind.PEN else SelectRouter.Kind.FINGER, button, tool.selectToolInHand)
        // A body contact the box takes may be a TAP: the box host hands an unmoved one back to the picker (D3 cycling).
        if (takes && hit == SelectRouter.BoxHit.BODY && (pen || tool.fingerSelects)) {
            val at = IntArray(2).also { canvas.getLocationOnScreen(it) }
            boxHost.noteBodyContact(e.rawX - at[0], e.rawY - at[1], e.pointerCount == 1 && !button)
        }
        return takes
    }

    // ── keeping everything in step ──

    private fun applyPicks() {
        tool.crosshair = picks.crosshair
        tool.fingerSelects = picks.fingerSelects
        tool.shape = if (picks.boxSelect) cc.joycreator.joybrush.core.select.SelectShape.BOX else cc.joycreator.joybrush.core.select.SelectShape.LASSO
        tool.state.pickLocked = picks.pickLocked
        tool.tapPicksPictures = preferences.tapPicksPictures
        tool.tapPicksColour = preferences.tapPicksColour
    }

    private fun refresh() {
        inkGeneration++
        boxHost.settle()
        val s = tool.selection
        // GOTO-c: Distort lasts while something is selected; with nothing selected the corners are ordinary again.
        if (box.isDistort && s == null) box.setDistort(false)
        // "Dim the rest while selecting" (D17 / G7): lines and paint alike (SEL-d, 12-11; paint was never dimmed before).
        host.dimRest(if (s is SelectionState.Lines || s is SelectionState.Pixels) picks.fadeRest else 0f)
        box.visibility = if (tool.canTransform && !tool.nudging) View.VISIBLE else View.GONE
        // HOV-b: a pen or mouse over words on a text layer is told how to change them (paint gets no label inside the box,
        // so a pen about to paint in a selection is not shown one every time it pauses)
        box.setBodyHoverLabel(if (s is SelectionState.Pixels && canvas.layerText(canvas.activeLayerId) != null) TEXT_BOX_LABEL else null)
        // G12 / EVD-g: the ring's Bend slot bends lines and paint alike; grey only while nothing can move.
        box.setBendAvailable(tool.canBend, if (s is SelectionState.Pixels) "This paint can't bend" else null)
        box.refresh()
        val paper = app.paperArgb()
        row.setPaper(paper); bar.setPaper(paper); count.setPaper(paper)
        if (countInk == null) count.ink = IconContrast.inkFor(intArrayOf(paper), null)
        if (s !is SelectionState.Lines || tool.countPick == null || tool.nudging || boxMoving || sheetOver)
            count.visibility = View.GONE
        when (s) {
            is SelectionState.Lines -> {
                val recs = host.visibleLines().filter { it.address in s.ids }
                preferences.observeLockedLines(recs.any { it.locked })
                val colours = recs.map { it.record.colorArgb }.distinct().take(2)
                val icon = recs.firstOrNull()?.let { app.brushIcon(it.record.brushId) } ?: JbIcon.BRUSH
                val art = recs.firstOrNull()?.let { app.brushArt(it.record.brushId) }
                row.showLines(colours, icon, tool.weightSinceSelected, picks.chipsInRow, art)
            }
            is SelectionState.Pixels -> row.showPixels(
                canvas.strokeColor,
                canFill = tool.canFill,
                canEdit = tool.canTransform,
                canMore = true,   // "Make editable lines" is always offered for paint
                picture = if (preferences.pictureRow && tool.wholePicture && tool.canTransform && host.canAdjustColour)
                    SelectRowView.Picture(box.isDistort, if (tool.canBend) box.isBendVisible else null) else null,
            )
            null -> {}
        }
        row.visibility = if (s != null && !tool.nudging && !sheetOver && row.childCount > 0) View.VISIBLE else View.GONE
        if (row.visibility == View.VISIBLE) { row.alpha = 1f; row.isEnabled = true }
        bar.visibility = if (s != null && !sheetOver) View.VISIBLE else View.GONE
        if (s != null) bar.show(barModel(s))
        val ringOn = s is SelectionState.Lines
        if (ringOn != ringWasOn) { app.restyleRing(ringOn, pulse = ringOn); ringWasOn = ringOn }
        overlay.invalidate()
        root.post { place(); readInk() }
    }

    private fun barModel(s: SelectionState.Selection): SelectBarView.Model {
        val lines = s is SelectionState.Lines
        val reading = (s as? SelectionState.Lines)?.reading ?: (s as? SelectionState.Pixels)?.reading
        val n = when (s) { is SelectionState.Lines -> s.ids.size; is SelectionState.Pixels -> s.linesInLoop }
        return SelectBarView.Model(
            lines = lines,
            count = n,
            fromLoop = picks.chipsReRead && reading != null,
            whole = reading?.reach != cc.joycreator.joybrush.core.select.LineLasso.Reach.TOUCHING,
            allLayers = reading?.allLayers == true,
            keepWeights = tool.keepWeights,
            addArmed = tool.addArmed,
            cutArmed = tool.cutArmed,
            colourReach = if (tool.colourPicked) tool.colourReach else null,
            offerAdd = picks.plusChip,
            nudging = tool.nudging,
            ringDp = tool.nudgeRadiusDp,
        )
    }

    /**
     * K2: the row 12 dp above the box; below it (past the rotate handle) only when there is no room above. The row, the
     * bar and the count keep clear of Joy Brush's own controls (the strip, the top bar, the layer column, the round
     * button): each slides along its band to the nearest free gap.
     */
    private fun chromeNow() = SelectPlacement.chromeRects(root, setOf(canvas, overlay, box, row, bar, count), kit.dp(12f))

    /** What the pieces were last placed round. */
    private var placedRound: List<RectF> = emptyList()

    /** The layer column opened or the strip moved while something is selected: the row and the bar step out of their way. */
    private val chromeWatch = Runnable {
        if (row.isAttachedToWindow && tool.selection != null && !boxMoving && !sheetOver && chromeNow() != placedRound) { place(); readInk() }
    }
    private val layoutWatch = android.view.ViewTreeObserver.OnGlobalLayoutListener {
        if (tool.selection == null) return@OnGlobalLayoutListener
        root.removeCallbacks(chromeWatch)
        root.post(chromeWatch)
        root.postDelayed(chromeWatch, 400)   // a panel that slides in is laid out before it stands still
    }

    private fun place() {
        val chrome = chromeNow().also { placedRound = it }
        val gap = kit.dp(6f)
        val q = FloatArray(8)
        val bw = (bar.width.takeIf { it > 0 } ?: bar.measuredWidth).toFloat()
        val bh = kit.dp(40f)
        var by = root.height - kit.dp(12f) - bh
        var bx = SelectPlacement.freeX(by, by + bh, (root.width - bw) / 2f, bw, root.width.toFloat(), gap, chrome)
        if (bx == null) {
            // No gap wide enough on the bottom band: lift the bar above what fills it.
            by = (chrome.filter { it.bottom > by && it.top < by + bh }.minOfOrNull { it.top } ?: by) - gap - bh
            bx = (root.width - bw) / 2f
        }
        bar.x = bx; bar.y = by
        if (!boxHost.readQuad(q)) { placeCount(null); return }
        val top = minOf(q[1], q[3], q[5], q[7])
        val bottom = maxOf(q[1], q[3], q[5], q[7])
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4f
        val rh = kit.dp(44f)
        val above = top - kit.dp(12f) - rh
        val below = (bottom + kit.dp(46f + 10f + 12f)).coerceAtMost(by - gap - rh)
        val ys = if (above >= kit.dp(TOP_RESERVE_DP)) listOf(above, below) else listOf(below)
        val spot = SelectPlacement.rowSpot(ys, rh, row.widthFor(false).toFloat(), row.widthFor(true).toFloat(), cx, root.width.toFloat(), gap,
            chrome, kit.dp(TOP_RESERVE_DP), by - gap)
        row.short = spot?.short == true
        val rw = row.widthFor(row.short).toFloat()
        row.x = spot?.x ?: (cx - rw / 2f).coerceIn(gap, maxOf(gap, root.width - rw - gap))
        row.y = spot?.y ?: ys.first()
        placeCount(RectF(row.x, row.y, row.x + rw, row.y + rh), chrome, top, bottom)
    }

    private fun placeCount(rowRect: RectF?, chrome: List<RectF> = emptyList(), boxTop: Float = Float.NaN, boxBottom: Float = Float.NaN) {
        val pick = tool.countPick
        if (tool.selection !is SelectionState.Lines || pick == null || pick.total < 2 || tool.nudging || boxMoving || sheetOver) {
            count.visibility = View.GONE
            return
        }
        count.show(pick.index, pick.total)
        if (countInk == null) count.ink = IconContrast.inkFor(intArrayOf(app.paperArgb()), null)
        count.measure(View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(kit.dpi(44f), View.MeasureSpec.EXACTLY))
        val (px, py) = canvas.view.docToScreen(pick.at.x.toFloat(), pick.at.y.toFloat())
        val margin = kit.dp(6f)
        count.x = (px + kit.dp(18f)).coerceIn(margin, maxOf(margin, root.width - count.measuredWidth - margin))
        val minY = kit.dp(TOP_RESERVE_DP + 4f)
        // The 22dp visible pill is centred in a 44dp contact target; keep both clear of the top/footer.
        val maxY = maxOf(minY, root.height - kit.dp(58f) - count.measuredHeight)
        val aboveY = (py - kit.dp(36f + 11f)).coerceIn(minY, maxY)
        // Above-right of the tap (the page's place), unless that squeezes it between the row and the box's top edge
        // (a thin box, found by the Select bench): then below-right, beside the rotate handle.
        val pill = { y: Float -> RectF(count.x, y + kit.dp(11f), count.x + count.measuredWidth, y + kit.dp(33f)) }
        val blocks = chrome + listOfNotNull(rowRect)
        val squeezed = SelectPlacement.hits(pill(aboveY), blocks) ||
            (!boxTop.isNaN() && pill(aboveY).let { it.bottom > boxTop - kit.dp(4f) && it.top < boxTop + kit.dp(4f) })
        // Below: the visible pill starts 6 dp under the box's bottom edge (never on it), and never above the tap.
        val belowY = maxOf(py + kit.dp(3f), if (boxBottom.isNaN()) Float.NEGATIVE_INFINITY else boxBottom + kit.dp(6f - 11f))
        count.y = if (squeezed) belowY.coerceIn(minY, maxY) else aboveY
    }

    /** K3: white or black icons by the brightness behind the row and the bar (IconContrast, the top bar's sampler). */
    private fun readInk() {
        val views = listOf<View>(row, bar, count).filter { it.visibility == View.VISIBLE && it.width > 0 }
        if (views.isEmpty()) return
        val generation = inkGeneration
        val bounds = views.map { RectF(it.x, it.y, it.x + it.width, it.y + it.height) }
        val pts = FloatArray(views.size * 18)
        var k = 0
        for (v in views) for (j in -1..1) for (i in -1..1) {
            pts[k++] = v.x + v.width / 2f + i * v.width / 3f
            pts[k++] = v.y + v.height / 2f + j * v.height / 3f
        }
        canvas.sampleScreen(pts) { colours ->
            if (generation != inkGeneration || colours.size < views.size * 9) return@sampleScreen
            for ((n, v) in views.withIndex()) {
                if (v.visibility != View.VISIBLE || bounds[n] != RectF(v.x, v.y, v.x + v.width, v.y + v.height)) continue
                // The row, bar and pill wear the paper at 88%: the ink is for that backing, the drawing only tints it.
                val paper = app.paperArgb() or (0xFF shl 24)
                val samples = IntArray(9) { androidx.core.graphics.ColorUtils.blendARGB(colours[n * 9 + it], paper, 0xE0 / 255f) }
                if (v === row) { rowInk = IconContrast.inkFor(samples, rowInk); row.ink = rowInk!! }
                if (v === bar) { barInk = IconContrast.inkFor(samples, barInk); bar.ink = barInk!! }
                if (v === count) { countInk = IconContrast.inkFor(samples, countInk); count.ink = countInk!! }
            }
            box.setGuideInk(if ((rowInk ?: IconInk.LIGHT) == IconInk.DARK) 0xFF121214.toInt() else 0xFFF7F7F9.toInt())
        }
    }

    private inner class CountChoices : SelectCountView.Callbacks {
        override fun begin(pen: Boolean): SelectCountView.Model? {
            countSession?.let(tool::endCountScrub)
            countSession = tool.beginCountScrub(tool.addArmed || (pen && app.hasRestingThumbForCount()), canvas.view)
            return countSession?.pick?.let { SelectCountView.Model(it.index, it.total) }
        }
        override fun choose(index: Int): Boolean = countSession?.let { tool.scrubCount(it, index) } ?: false
        override fun end() {
            countSession?.let(tool::endCountScrub)
            countSession = null
        }
    }

    // ── the row ──

    private inner class RowActions : SelectRowView.Actions {
        override fun colourTouch(view: View, event: MotionEvent): Boolean = colourDrag.onTouch(view, event)
        override fun colour(anchor: View) {
            app.openColour(anchor, canvas.strokeColor) { argb -> tool.recolour(argb); refresh() }
        }
        override fun brush(anchor: View) { app.openLineBrushes(anchor) { id -> tool.rebrush(id); refresh() } }
        override fun weight(factor: Float, done: Boolean) { tool.reweight(factor, done); if (done) refresh() }
        override fun weightSlider(anchor: View) {
            val seek = SeekBar(kit.context).apply { max = 200; progress = 100 }
            var last = 1f
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    last = Math.pow(2.0, (p - 100) / 50.0).toFloat(); tool.reweight(last, done = false); row.showWeight(last)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) { tool.reweight(last, done = true) }
            })
            kit.label(seek, "Line weight")
            popovers.show(seek, anchor, Popovers.Side.BELOW, widthDp = 220f)
        }
        override fun nudge() { tool.nudging = true; refresh() }
        override fun duplicate() { duplicateWords { duplicatePicture { tool.duplicate { app.newLineId() }; refresh() } } }
        override fun delete() { tool.deleteSelection(); refresh() }
        override fun flip(horizontal: Boolean) { tool.flip(horizontal); refresh() }
        override fun more(anchor: View) = showMore(anchor)
        override fun fill() { tool.fill(canvas.strokeColor) }
        override fun adjust(anchor: View) = showAdjust(anchor)
        override fun distort() = switchDistort()
        override fun bend() = switchBend()
    }

    private fun switchDistort() {
        val on = box.isDistort
        box.setDistort(!on)
        refresh()
        if (!on) toast.show(if (row.ofPicture) "Drag any corner on its own. Tap Distort again when done." else "Drag any corner on its own. Turn Distort off in More when done.", null, null)
    }

    private fun switchBend() {
        val on = box.isBendVisible
        box.setBendVisible(!on)
        refresh()
        if (!on) toast.show(if (row.ofPicture) "Drag a dot to bend. Tap Bend again when done." else "Drag a dot to bend. Turn Bend off in More when done.", null, null)
    }

    private fun showMore(anchor: View) {
        val s = tool.selection ?: return
        val list = LinearLayout(kit.context).apply { orientation = LinearLayout.VERTICAL }
        fun item(icon: JbIcon?, text: String, label: String, run: () -> Unit) {
            val t = TextView(kit.context).apply {
                this.text = text
                textSize = 14f
                setPadding(kit.dpi(10f), 0, kit.dpi(10f), 0)
                gravity = android.view.Gravity.CENTER_VERTICAL
                minHeight = kit.dpi(40f)
                setTextColor(kit.p.drawerInk)
                val d = icon?.drawable(kit.p.drawerInk)
                d?.setBounds(0, 0, kit.dpi(20f), kit.dpi(20f))
                setCompoundDrawables(d, null, null, null)
                compoundDrawablePadding = if (d == null) 0 else kit.dpi(10f)
                setOnClickListener { popovers.close(); run() }
            }
            kit.label(t, label)
            list.addView(t)
        }
        if (row.ofPicture && tool.canFill) item(JbIcon.BUCKET, "Fill", "Fill the selection with the current colour") { tool.fill(canvas.strokeColor) }
        if ((row.short || row.ofPicture) && tool.canTransform) {   // no room for them on the row just now
            item(JbIcon.FLIP_H, "Flip horizontal", "Flip horizontal") { tool.flip(true); refresh() }
            item(JbIcon.FLIP_V, "Flip vertical", "Flip vertical") { tool.flip(false); refresh() }
        }
        if (s is SelectionState.Lines) item(JbIcon.CUT, "Cut", "Cut: copy the selected lines and take them away, ready to paste") { app.cutSelection(s) }
        if (s is SelectionState.Lines) item(JbIcon.PAPERCLIP, "Copy", "Copy the selected lines for pasting in this drawing or another") { app.copySelection(s) }
        if (LineSelectionClipboard.hasLines) item(JbIcon.PAPERCLIP, "Paste", "Paste the copied editable lines onto this layer") { pasteLines() }
        if (s is SelectionState.Pixels && tool.canTransform && host is CanvasSelectionHost) {
            item(JbIcon.CUT, "Cut", "Cut: copy the selected paint and take it away, ready to paste here or in another app") { copyPaint(cut = true) }
            item(JbIcon.PAPERCLIP, "Copy", "Copy the selected paint for pasting on any layer or drawing, or into another app") { copyPaint(cut = false) }
        }
        if (PaintClipboard.hasPaint && host is CanvasSelectionHost) item(JbIcon.PAPERCLIP, "Paste paint", "Paste the copied paint onto this layer") { pastePaint() }
        if (tool.canTransform) {
            val on = box.isDistort
            item(null, if (on) "Distort corners: on" else "Distort corners",
                if (on) "Back to the ordinary box: corners scale, a tap pins one"
                else "Move each corner on its own, to fit this into a space or a photo's perspective") {
                switchDistort()
            }
        }
        if (tool.canBend) {
            // The same switch as the ring round a held corner, where nobody finds it.
            val on = box.isBendVisible
            item(null, if (on) "Bend: on" else "Bend",
                if (on) "Put the bend dots away; the bend stays" else "Bend this with a net of dots") {
                switchBend()
            }
        }
        if (host.canAdjustColour) item(JbIcon.ADJUST, "Adjust colour", "Adjust colour: hue, saturation, brightness, contrast, levels and warmth" + if (s is SelectionState.Pixels) "; blur, sharpen and soft edge" else "") { showAdjust(anchor) }
        if (s is SelectionState.Pixels && tool.canTransform && host is CanvasSelectionHost && inkLook.available) {
            item(JbIcon.TEXT, kit.context.getString(cc.joycreator.joybrush.android.R.string.jb_ink_menu),
                kit.context.getString(cc.joycreator.joybrush.android.R.string.jb_ink_menu_label)) { dressPaint() }
        }
        if (s is SelectionState.Pixels) item(null, "Select the rest", "Everything on this layer but what is selected now") { tool.invertSelection(); refresh() }
        if (s is SelectionState.Pixels) item(JbIcon.BRUSH, "Make editable lines",
            "Trace the selected paint into editable lines on this layer (they replace the paint; one Undo brings it back)") { makeEditableLines(s) }
        if (s is SelectionState.Lines) {
            item(JbIcon.RASTER, "Rasterize Down", "Turn the selected lines into pixels. The picture stays the same; they stop being editable") { tool.rasterizeDown(); refresh() }
        }
        if (s is SelectionState.Lines) {
            val selected = host.visibleLines().filter { it.address in s.ids }
            val locked = selected.isNotEmpty() && selected.all { it.record.locked }
            item(JbIcon.LOCK, if (locked) "Unlock" else "Lock", if (locked) "Let these lines be selected and edited" else "Keep these lines from being selected") {
                tool.lockSelection(!locked); refresh()
            }
            item(JbIcon.WEIGHT, "Smooth", "Take the bumps out of these lines, or make them straight") { showSmooth(anchor) }
            if (tool.layersForSelection().isNotEmpty()) item(null, "Move to layer", "Put these lines on another layer") { showLayers(anchor) }
            if (selected.size > 1) item(null, "Join", "Make these lines one line, from nearest end to nearest end") { tool.joinSelection(); refresh() }
            val oneGroup = selected.map { cc.joycreator.joybrush.core.select.LineGroups.outer(it.record.groupId) }.distinct().singleOrNull() != null
            item(null, if (oneGroup) "Ungroup" else "Group", if (oneGroup) "Let these lines move separately" else "Move and select these lines together") {
                val id = if (oneGroup) null else CanvasSelectionHost.randomId("group")
                tool.groupSelection(id); refresh()
            }
            item(null, "Invert", "Select the other unlocked lines on this layer") { tool.invertSelection(); refresh() }
            item(null, "Same colour", "Also select every line on this layer in the same colour") {
                tool.selectAlike(cc.joycreator.joybrush.androidkit.select.SelectTool.Alike.COLOUR); refresh()
            }
            item(null, "Same brush", "Also select every line on this layer drawn with the same brush") {
                tool.selectAlike(cc.joycreator.joybrush.androidkit.select.SelectTool.Alike.BRUSH); refresh()
            }
        }
        if (list.childCount == 0) return
        showScrollableMenu(list, anchor, Popovers.Side.BELOW, widthDp = 220f)
    }

    /** Bumps out a little to a straight line (a loop: to an oval). It opens where it was left, so it goes back too. */
    private fun showSmooth(anchor: View) {
        val seek = SeekBar(kit.context).apply { max = 100; progress = Math.round(tool.smoothing * 100) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) tool.smooth(p / 100f, done = false) }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) { tool.smooth(s.progress / 100f, done = true) }
        })
        kit.label(seek, "Smooth: a little takes the bumps out, all the way is a straight line")
        fun end(text: String) = TextView(kit.context).apply { this.text = text; textSize = 12f; setTextColor(kit.p.drawerInk) }
        val row = LinearLayout(kit.context).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(kit.dpi(10f), kit.dpi(6f), kit.dpi(10f), kit.dpi(6f))
            addView(end("As drawn"))
            addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(end("Straight"))
        }
        popovers.show(row, anchor, Popovers.Side.BELOW, widthDp = 280f)
    }

    private fun showLayers(anchor: View) {
        val list = LinearLayout(kit.context).apply { orientation = LinearLayout.VERTICAL }
        for ((id, name) in tool.layersForSelection()) list.addView(TextView(kit.context).apply {
            text = name; textSize = 14f; setTextColor(kit.p.drawerInk); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(kit.dpi(10f), 0, kit.dpi(10f), 0); gravity = android.view.Gravity.CENTER_VERTICAL; minHeight = kit.dpi(40f)
            setOnClickListener { popovers.close(); tool.moveToLayer(id); refresh() }
            kit.label(this, "Put these lines on $name")
        })
        if (list.childCount > 0) showScrollableMenu(list, anchor, Popovers.Side.BELOW, widthDp = 220f)
    }

    private val inkLook = cc.joycreator.joybrush.android.text.InkLook(kit.context) { host.toast(it) }

    /**
     * W1-P037 ink as letters: the selected paint, as it stands, dressed in a TextLab look; the dressed picture takes its
     * place as ONE step and is then the selection (the box moves and sizes it). Nothing changes if the selection went.
     */
    private fun dressPaint() {
        val h = host as? CanvasSelectionHost ?: return
        val lift = h.activePaint ?: return
        if (lift is cc.joycreator.joybrush.androidkit.select.PaintLifts) { host.toast("A look goes on one layer. Tap the single layer in the bar first."); return }
        val selection = tool.selection
        lift.copy { paint ->
            if (paint == null) { host.toast(kit.context.getString(cc.joycreator.joybrush.android.R.string.jb_ink_no_marks)); return@copy }
            inkLook.open(paint) { dressed ->
                if (tool.selection !== selection || h.activePaint !== lift) { host.toast("The selection changed, so nothing was dressed."); return@open }
                val b = dressed.cover.bounds() ?: return@open
                val x0 = b.x.toDouble(); val y0 = b.y.toDouble(); val x1 = (b.x + b.w).toDouble(); val y1 = (b.y + b.h).toDouble()
                val loop = listOf(cc.joycreator.joybrush.core.shape.Pt(x0, y0), cc.joycreator.joybrush.core.shape.Pt(x1, y0),
                    cc.joycreator.joybrush.core.shape.Pt(x1, y1), cc.joycreator.joybrush.core.shape.Pt(x0, y1))
                val next = h.replacePaint(dressed) ?: return@open
                tool.updateView(canvas.view)
                tool.adoptPastedPaint(loop, next)
                refresh()
            }
        }
    }

    /** G9: the selected paint onto [PaintClipboard]; with [cut], then taken away (ONE step) if it is still the selection. */
    private fun copyPaint(cut: Boolean) {
        val h = host as? CanvasSelectionHost ?: return
        val copied = tool.selection
        h.copyPaint { ok ->
            if (!ok) {
                host.toast(if (cut) "That paint could not be copied, so nothing was taken away. Try a smaller selection." else "That paint could not be copied. Try a smaller selection.")
                return@copyPaint
            }
            PaintClipboard.clip?.ink?.let { b -> PaintClipboard.fromPage = PastePlace.overlap(b, page()) }
            // SEL-f: other apps can paste it too (a picture on the phone's clipboard; Joy Brush pastes its own exact copy).
            PaintClipboard.clip?.let { SystemPaintClipboard.offer(kit.context, it) }
            val gone = cut && tool.selection === copied && tool.deleteSelection()
            refresh()
            val lines = (copied as? SelectionState.Pixels)?.linesInLoop ?: 0
            val they = if (lines == 1) "The line" else "The $lines lines"
            host.toast(when {
                cut && !gone -> "Paint copied, but the selection changed, so nothing was taken away."
                cut -> if (lines == 0) "Paint cut" else "Paint cut. $they inside the loop stayed."
                else -> if (lines == 0) "Paint copied" else "Paint copied. $they inside the loop ${if (lines == 1) "wasn't" else "weren't"}: tap Lines, then Copy."
            }, "Paste") { pastePaint() }
        }
    }

    /**
     * Duplicate on a text layer picked whole: the copy is a text layer too. On the same layer the two shared one set of
     * words, and changing them took one copy away (edge hunt 12-23). [otherwise]: anything else is duplicated as before.
     */
    private fun duplicateWords(otherwise: () -> Unit) {
        val lift = (host as? CanvasSelectionHost)?.activePaint
        if (lift == null || canvas.layerText(lift.layerId) == null) { otherwise(); return }
        val picked = tool.selection
        lift.copy { clip ->
            if (tool.selection !== picked) return@copy
            val copy = clip?.takeIf { it.words != null }?.moved(nudged(1))
            if (copy == null || !app.placeWords(copy)) otherwise() else refresh()
        }
    }

    /**
     * DAY-1: a whole picture's copy on a layer of its own, above it, so the two can be moved apart, bent and stacked: ONE
     * undo step, the copy selected. [otherwise] when it is not a whole picture, that is switched off, or there is no room.
     */
    private fun duplicatePicture(otherwise: () -> Unit) {
        val h = host as? CanvasSelectionHost
        val lift = h?.activePaint
        val picked = tool.selection as? SelectionState.Pixels
        if (h == null || lift == null || picked == null || !preferences.copyOnNewLayer || !tool.wholePicture) { otherwise(); return }
        lift.copy { clip ->
            if (tool.selection !== picked || h.activePaint !== lift) return@copy
            if (clip == null) { otherwise(); return@copy }
            val name = canvas.layers[lift.layerId]?.name ?: "Picture"
            val by = nudged(1)
            var done = false
            canvas.beginUndoGroup()
            try {
                tool.end()
                if (canvas.addLayer()) {
                    canvas.renameLayer(canvas.activeLayerId, "$name copy")
                    val copy = h.pastePaint(by, clip)
                    if (copy != null) { tool.adoptPastedPaint(picked.loop.map(by::apply), copy, whole = true); done = true }
                }
            } finally { canvas.endUndoGroup("import-pictures-copy-${System.nanoTime()}") }
            refresh()
            if (!done) host.toast("There is no room for another layer, so the picture wasn't copied.")
        }
    }

    /** The row's Copy and Duplicate (WordsBench). */
    /** Benches: the selected lines drawn with [preset], as a pick in the brush list does. */
    internal fun rebrushForBench(preset: cc.joycreator.joybrush.core.brush.BrushPreset): Boolean = host.importBrush(preset)?.let(tool::rebrush) == true
    internal fun copyForBench(cut: Boolean = false) = when (val s = tool.selection) {
        is SelectionState.Lines -> if (cut) app.cutSelection(s) else app.copySelection(s)
        else -> copyPaint(cut)
    }
    internal fun duplicateForBench() = RowActions().duplicate()

    /** [step] times 16 dp right and down, on whole pixels (never less than one, however far zoomed in). */
    private fun nudged(step: Int): cc.joycreator.joybrush.core.select.Homography {
        val o = step * maxOf(1.0, Math.round(kit.dp(16f) / canvas.view.zoom).toDouble())
        return cc.joycreator.joybrush.core.select.Homography.translate(o, o)
    }

    /**
     * Where a paste goes: exactly where it was copied (cut from one layer and pasted on another, nothing shifts), or [step]
     * nudges from there when copies already stand in the way. When that is out of sight (another drawing, a page of another
     * size, the canvas moved since), the middle of what is on screen, or it seemed not to have been pasted at all.
     */
    private fun pasteMove(b: cc.joycreator.joybrush.core.doc.RectPx, step: Int, fromPage: Boolean): cc.joycreator.joybrush.core.select.Homography =
        cc.joycreator.joybrush.android.select.PastePlace.move(b, nudged(step), canvas.view, canvas.width, canvas.height, page().takeIf { fromPage })

    private fun page() = canvas.pageRect

    /** G9: the copied paint onto the active layer ([pasteMove]), ONE step; it is then the selection. A text layer's words go on their own. */
    fun pastePaint() {
        // Tapped again while the last one still looks for its place: it goes down after that one, not on top of it.
        val now = android.os.SystemClock.uptimeMillis()
        if (lookingSince != 0L && now - lookingSince < 5_000L) { pastesWaiting++; return }
        pastesWaiting = 0
        startPaste()
    }
    private var lookingSince = 0L   // 0 = not looking; a canvas that lost its graphics never answers, so only for 5 s
    private var pastesWaiting = 0

    private fun startPaste() {
        val h = host as? CanvasSelectionHost ?: return
        val copied = PaintClipboard.clip ?: return
        val box = copied.ink ?: return
        tool.updateView(canvas.view)
        val here = PaintClipboard.place(h.selectionEpoch, h.activeLayerId())
        // Words are pasted on a layer of their own, so only the layer they were copied from can already hold them.
        val ownLayer = copied.words != null
        val beside = if (ownLayer) PaintClipboard.source else here
        // Per drawing: the copies in the drawing open before this one are not in the way here.
        val spot = if (ownLayer) PaintClipboard.place(h.selectionEpoch, WORDS) else here
        val newest = PaintClipboard.landedAt(spot)
        val known = !ownLayer || beside.substringBefore('/') == h.selectionEpoch.toString()
        val from = if (known) newest ?: 0 else -1
        val moves = List((newest ?: 0) + 2) { pasteMove(box, it, PaintClipboard.fromPage) }
        val asked = android.os.SystemClock.uptimeMillis().coerceAtLeast(1L)
        lookingSince = asked
        h.pasteLook(copied, moves, from, newest != null, beside.substringAfter('/')) { look ->
            if (lookingSince != asked) return@pasteLook   // given up on, and asked again since
            lookingSince = 0L
            // another layer, drawing or copy since the question was asked: ask again about that one
            if (PaintClipboard.clip !== copied || PaintClipboard.place(h.selectionEpoch, h.activeLayerId()) != here) { startPaste(); return@pasteLook }
            // pasted words stand on layers this did not look at: always a step past the newest of them
            putDown(h, copied, if (ownLayer && newest != null) newest + 1 else look.step, moves, look, here)
            if (pastesWaiting > 0) { pastesWaiting--; startPaste() }
        }
    }

    private fun putDown(h: CanvasSelectionHost, copied: cc.joycreator.joybrush.androidkit.select.PaintClip, step: Int,
                        moves: List<cc.joycreator.joybrush.core.select.Homography>, look: cc.joycreator.joybrush.androidkit.select.PasteLook.Answer, here: String) {
        val move = moves[step]
        if (copied.words != null) {
            // Cut, then pasted with their own emptied layer still in the hand: back onto it, not onto one more layer.
            val back = look.bare && step == 0 && here == PaintClipboard.source && move.m[2] == 0.0 && move.m[5] == 0.0 &&
                canvas.layerText(h.activeLayerId()) == copied.words
            val words = if (back) null else copied.moved(move)
            if (words != null && app.placeWords(words)) { PaintClipboard.landed(PaintClipboard.place(h.selectionEpoch, WORDS), step); refresh(); return }
        }
        val layer = canvas.layers.active
        val loop = PaintClipboard.loop() ?: return
        val lift = h.pastePaint(move) ?: return
        PaintClipboard.landed(here, step)
        tool.adoptPastedPaint(loop.map(move::apply), lift)
        refresh()
        if (look.hidden != null) host.toast("Pasted. ${look.hidden}", "Undo") { canvas.undo() }
        else if (copied.words == null && canvas.layerText(layer.id) != null)
            host.toast("Pasted onto the words of \"${layer.name}\". If you change those words later, this paint goes.", "Undo") { canvas.undo() }
    }

    /**
     * BOT4-c: Joybot's picture, already in paint tiles, put down exactly where it was placed (no nudge), floating and selected
     * as a paste is, so the Select box can move or scale it; the person's own copied paint stays on the clipboard.
     * Null = it went down; otherwise why not, in words.
     */
    fun pasteOwnPaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): String? {
        if (host !is CanvasSelectionHost) return "Pasting paint isn't available on this canvas."
        val b = clip.cover.bounds() ?: return "The picture is empty."
        val loop = listOf(cc.joycreator.joybrush.core.shape.Pt(b.x.toDouble(), b.y.toDouble()), cc.joycreator.joybrush.core.shape.Pt((b.x + b.w).toDouble(), b.y.toDouble()),
            cc.joycreator.joybrush.core.shape.Pt((b.x + b.w).toDouble(), (b.y + b.h).toDouble()), cc.joycreator.joybrush.core.shape.Pt(b.x.toDouble(), (b.y + b.h).toDouble()))
        tool.updateView(canvas.view)
        var why: String? = null
        val lift = canvas.pastePaint(clip, cc.joycreator.joybrush.core.select.Homography.IDENTITY) { w -> why = w }
            ?: return why ?: "The picture couldn't be put down here."
        if (why != null) return why
        tool.adoptPastedPaint(loop, lift)
        refresh()
        return null
    }

    /**
     * JB-TEXT (W1-P037): new paint ([clip], e.g. lettering TextLab drew) onto the active layer exactly where it stands,
     * as ONE undo step; it is then the selection, so the box moves and sizes it. False = refused (already said in words).
     */
    fun placePaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): Boolean {
        val h = host as? CanvasSelectionHost ?: return false
        val b = clip.cover.bounds() ?: return false
        val x0 = b.x.toDouble(); val y0 = b.y.toDouble(); val x1 = (b.x + b.w).toDouble(); val y1 = (b.y + b.h).toDouble()
        val loop = listOf(cc.joycreator.joybrush.core.shape.Pt(x0, y0), cc.joycreator.joybrush.core.shape.Pt(x1, y0),
            cc.joycreator.joybrush.core.shape.Pt(x1, y1), cc.joycreator.joybrush.core.shape.Pt(x0, y1))
            .let { box -> clip.laid?.let { box.map(it::apply) } ?: box }
        tool.updateView(canvas.view)
        val lift = h.pastePaint(cc.joycreator.joybrush.core.select.Homography.IDENTITY, clip) ?: return false
        tool.adoptPastedPaint(loop, lift, whole = clip.words == null)
        refresh()
        return true
    }

    /** Paste records into the current editable plane, assigning fresh identities and importing their frozen brushes. */
    /** Paste from the "Lines copied" note's own button (11-27: Paste lived only in Settings and More, where nobody looked). */
    fun pasteCopiedLines() { if (LineSelectionClipboard.hasLines) pasteLines() }

    private fun pasteLines() = canvas.whenLayerFiled(::pasteLinesNow)

    private fun pasteLinesNow() {
        val destination = try {
            if (host is CanvasSelectionHost) host.prepareWithBrushStaging { preparePastedLines() }
            else preparePastedLines()
        }
        catch (_: OutOfMemoryError) { host.toast(LineSelectionClipboard.MEMORY_REFUSAL); null }
            ?: return
        // Publication is outside the preparation catch: an error after submission cannot be reported as no edit.
        if (!tool.addAndSelect(destination)) { host.toast("Those lines could not be pasted."); return }
        refresh()
        val tile = canvas.tiledRect ?: return
        // Paint goes round a tile's edge; a line is one shape in one place, so what is over the edge is simply not in the pattern.
        if (destination.any { a -> a.record.samples.any { it.x < tile.x || it.y < tile.y || it.x > tile.x + tile.w || it.y > tile.y + tile.h } })
            host.toast("This board is tiled: a line ends at the tile's edge. Move it inside, or paint over the edge.")
    }

    /**
     * Trace to lines (Concepts parity 4c): the selected paint, traced ([cc.joycreator.joybrush.core.trace.RasterTracer]),
     * added as ordinary editable lines on this layer in ONE undo step, drawn with the current brush when it can make lines.
     * Cloud job 03: the lines REPLACE the paint under the selection, erase and lines in the same ONE undo step.
     * [keepPaint] true is the first landing's "lines on top" (the paint stays), kept callable.
     */
    private fun makeEditableLines(s: SelectionState.Pixels, keepPaint: Boolean = false) =
        traceToLines(s.loop, keepPaint) { said, _ -> host.toast(said) }

    /**
     * The paint inside [loop] (document px) traced into editable lines, exactly as "Make editable lines" does for a paint
     * selection. [report] gets the sentence and whether lines were made (Joybot's trace tool reports it back, BOT 12-09).
     */
    fun traceToLines(loop: List<cc.joycreator.joybrush.core.shape.Pt>, keepPaint: Boolean, report: (String, Boolean) -> Unit) {
        val mask = cc.joycreator.joybrush.core.select.SelectionMask.polygon(loop)
        if (host.activeLinePlane() == null && host.linePlaneAt(0f, 0f) == null) {
            report("Choose a layer that can hold editable lines first.", false); return
        }
        val preset = canvas.preset
        if (preset == null || cc.joycreator.joybrush.androidkit.lines.LineAdmission.lineRefusal(preset, false, 0f, 1f, false, false) != null) {
            report("Pick a brush that can make editable lines, then try again.", false); return
        }
        host.toast("Tracing…")
        canvas.readSelectedPixels(mask) { image, ox, oy ->
            if (image == null) { report("There was no paint to trace there.", false); return@readSelectedPixels }
            Thread {
                val traced = try { cc.joycreator.joybrush.core.trace.RasterTracer.trace(image) } catch (e: Throwable) { null }
                canvas.post { addTracedLines(traced, preset, ox, oy, if (keepPaint) null else mask, report) }
            }.start()
        }
    }

    private fun addTracedLines(traced: List<cc.joycreator.joybrush.core.trace.TracedLine>?,
                               preset: cc.joycreator.joybrush.core.brush.BrushPreset, ox: Int, oy: Int,
                               replacing: cc.joycreator.joybrush.core.select.SelectionMask?, report: (String, Boolean) -> Unit) {
        if (traced.isNullOrEmpty()) { report("Nothing there could be traced into lines.", false); return }
        val plane = host.activeLinePlane() ?: host.linePlaneAt(ox.toFloat(), oy.toFloat())
            ?: run { report("Choose a layer that can hold editable lines first.", false); return }
        val brushId = host.importBrush(preset) ?: preset.id
        val existing = host.visibleLines().mapTo(HashSet()) { it.record.id }
        val ids = ArrayList<String>(traced.size)
        repeat(traced.size) {
            var id: String? = null
            repeat(64) { if (id == null) app.newLineId().takeIf { it !in existing && it !in ids }?.let { found -> id = found } }
            ids += id ?: return run { report("Those lines could not be added.", false) }
        }
        val records = cc.joycreator.joybrush.core.trace.TracedStrokes.toRecords(traced, preset.copy(id = brushId), 0L,
            { ids[it] }, cc.joycreator.joybrush.core.trace.TracedStrokes.Placement(ox.toFloat(), oy.toFloat(), 1f))
        val addressed = records.map { cc.joycreator.joybrush.core.stroke.AddressedStroke(plane.address(it.id), it) }
        val added = if (replacing == null) tool.addAndSelect(addressed) else tool.replacePaintAndSelect(addressed, replacing)
        if (!added) report("Those lines could not be added.", false)
        else { report("Made ${addressed.size} editable line${if (addressed.size == 1) "" else "s"}", true); refresh() }
    }

    private fun sameLine(a: cc.joycreator.joybrush.core.stroke.StrokeRecord, b: cc.joycreator.joybrush.core.stroke.StrokeRecord, dx: Float, dy: Float): Boolean =
        a.samples.size == b.samples.size && a.samples.indices.all { i ->
            Math.abs(a.samples[i].x - b.samples[i].x - dx) < 0.05f && Math.abs(a.samples[i].y - b.samples[i].y - dy) < 0.05f
        }

    private fun preparePastedLines(): List<cc.joycreator.joybrush.core.stroke.AddressedStroke>? {
        tool.updateView(canvas.view)
        val copied = LineSelectionClipboard.snapshot()
        if (copied.isEmpty()) return null
        val available = Runtime.getRuntime().let { it.maxMemory() - (it.totalMemory() - it.freeMemory()) }
        if (!LineSelectionClipboard.canPaste(copied, available)) { host.toast(LineSelectionClipboard.MEMORY_REFUSAL); return null }
        host.activeLinesRefusal()?.let { host.toast(it); return null }
        if (host.activeLinePlane() == null) { host.toast("Choose an editable layer before pasting lines."); return null }
        val existing = host.visibleLines().mapTo(HashSet()) { it.record.id }
        existing += copied.map { it.record.id }
        val ids = ArrayList<String>(copied.size)
        repeat(copied.size) {
            var id: String? = null
            repeat(64) { if (id == null) app.newLineId().takeIf { it !in existing && it !in ids }?.let { found -> id = found } }
            if (id == null) { host.toast("Those lines could not be pasted."); return null }
            ids += id!!
        }
        val brushIds = HashMap<cc.joycreator.joybrush.core.brush.BrushPreset, String>()
        val sourceBrushes = HashMap<String, cc.joycreator.joybrush.core.brush.BrushPreset>()
        val destinationBrushIds = ArrayList<String>(copied.size)
        val points = copied.flatMap { it.record.samples }
        val x0 = points.minOfOrNull { it.x } ?: 0f
        val x1 = points.maxOfOrNull { it.x } ?: 0f
        val y0 = points.minOfOrNull { it.y } ?: 0f
        val y1 = points.maxOfOrNull { it.y } ?: 0f
        val left = Math.floor(x0.toDouble()).toInt(); val top = Math.floor(y0.toDouble()).toInt()
        val box = cc.joycreator.joybrush.core.doc.RectPx(left, top, maxOf(1, Math.ceil(x1.toDouble()).toInt() - left), maxOf(1, Math.ceil(y1.toDouble()).toInt() - top))
        // Where they were copied, or the first nudge from there with no copy of them standing on it already.
        val first = copied.first().record
        val standing = host.visibleLines()
        var dx = 0f; var dy = 0f
        var plane: cc.joycreator.joybrush.androidkit.lines.LinePlane? = null
        for (step in 0..standing.size) {
            val tile = canvas.tiledRect
            if (tile == null) { val move = pasteMove(box, step, LineSelectionClipboard.fromPage); dx = move.m[2].toFloat(); dy = move.m[5].toFloat() }
            else {
                // The same place in the pattern, in the tile itself; only when the tile is out of sight, the middle of what shows.
                val by = nudged(step)
                val (rx, ry) = PastePlace.intoTile(box.x + box.w / 2f + by.m[2].toFloat(), box.y + box.h / 2f + by.m[5].toFloat(), tile)
                val into = box.copy(x = box.x + by.m[2].toInt() + rx.toInt(), y = box.y + by.m[5].toInt() + ry.toInt())
                val move = PastePlace.move(into, nudged(0), canvas.view, canvas.width, canvas.height, tile)
                dx = into.x - box.x + move.m[2].toFloat(); dy = into.y - box.y + move.m[5].toFloat()
            }
            val p = host.linePlaneAt((x0 + x1) / 2f + dx, (y0 + y1) / 2f + dy)
                ?: run { host.toast("Choose an editable layer before pasting lines."); return null }
            plane = p
            if (standing.none { it.address.layerId == p.layerId && it.address.celId == p.celId && sameLine(it.record, first, dx, dy) }) break
        }
        if (plane == null) return null
        for (i in copied.indices) {
            val entry = copied[i]
            val preset = try { sourceBrushes.getOrPut(entry.record.brushId) { entry.brush() } }
                catch (_: Exception) { host.toast("A copied line's brush couldn't be read."); return null }
            val brushId = brushIds.getOrPut(preset) {
                host.importBrush(preset, entry.pictures) ?: run { host.toast("That line's brush can't be brought into this drawing."); return null }
            }
            destinationBrushIds += brushId
        }
        val destination = try { LineSelectionClipboard.paste(copied, plane, ids, destinationBrushIds, dx, dy) }
        catch (e: IllegalArgumentException) {
            host.toast(if (e.message == LineSelectionClipboard.MEMORY_REFUSAL) e.message!! else "Those lines are too far from this view to paste.")
            return null
        }
        return destination
    }

    /** K17 + GOTO-b: Adjust colour, live, ONE step per slider on release ([AdjustPanel]). */
    private fun showAdjust(anchor: View) {
        val epoch = host.selectionEpoch
        var owner = tool.selection
        fun current() = host.selectionEpoch == epoch && tool.selection === owner
        val panel = AdjustPanel(kit, ::current,
            preview = { host.adjust(it, done = false) },
            commit = { adj ->
                host.adjust(adj, done = true)
                tool.reconcileLineSelection()
                owner = tool.selection
            },
            restore = { host.adjust(cc.joycreator.joybrush.core.select.ColourAdjust.NEUTRAL, done = true) },
            paint = tool.selection is SelectionState.Pixels,
        )
        val scroll = SelectMenuScrollView(kit.context, panel) { popovers.topInsetPx + kit.dpi(12f) }
        popovers.show(scroll, anchor, Popovers.Side.BELOW, widthDp = 260f, onClosed = panel::cancelPreview)
    }

    // ── the bar ──

    private inner class BarChips : SelectBarView.Chips {
        private fun reading(): SelectionState.Reading =
            (tool.selection as? SelectionState.Lines)?.reading ?: (tool.selection as? SelectionState.Pixels)?.reading ?: SelectionState.Reading()

        // K13: a line filter on paint means lines; the core falls back to Touching when none is whole.
        override fun take(lines: Boolean) { tool.reread(reading().copy(take = if (lines) SelectionState.Take.LINES else SelectionState.Take.PIXELS)) }
        override fun whole(whole: Boolean) { tool.reread(reading().copy(take = SelectionState.Take.LINES, reach = if (whole) cc.joycreator.joybrush.core.select.LineLasso.Reach.WHOLE else cc.joycreator.joybrush.core.select.LineLasso.Reach.TOUCHING)) }
        // DAY-8: with no line in the loop on any layer it is the paint of every layer, and from there back to one layer's paint.
        override fun allLayers(all: Boolean) {
            val paint = reading().allLayers && tool.selection is SelectionState.Pixels
            tool.reread(reading().copy(take = if (paint) SelectionState.Take.PIXELS else SelectionState.Take.LINES, allLayers = all))
        }
        override fun keepWeights(keep: Boolean) { tool.keepWeights = keep; refresh() }
        override fun add(on: Boolean) { tool.addArmed = on; refresh() }
        override fun colourReach(reach: Float) { tool.reachFor(reach) }
        override fun cut(on: Boolean) { tool.cutArmed = on; refresh() }
        override fun ringSize(dp: Float) { tool.nudgeRadiusDp = dp; overlay.invalidate() }
        override fun backToBox() { tool.nudging = false; refresh() }
        override fun done() { tool.end() }
    }

    private companion object {
        /** Where pasted words are counted: each lands on a layer of its own, whatever layer is in the hand. */
        const val WORDS = "words"
        /** HOV-b: what a pen or mouse over the words of a text layer is told. */
        const val TEXT_BOX_LABEL = "Words on a text layer: drag to move them; the T button changes the words"
        /** The top bar's reserve (JoyBrushActivity.TOP_RESERVE_DP): the row never sits under it. */
        const val TOP_RESERVE_DP = 54f
    }
}
