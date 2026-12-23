package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.doOnLayout

/**
 * One panel open at a time, beside the thing that opened it (JB-2.01: "panels that open next to what you tapped", on a
 * phone and a tablet alike). The panel is the shared see-through surface; a tap anywhere outside closes it and is
 * CONSUMED, so closing a panel never also leaves a dot on the drawing. Opening takes 220 ms from 95% (visual language
 * §1.10, never from 0); closing is instant.
 */
class Popovers(private val kit: ChromeKit, private val host: FrameLayout) {

    /** Which side of the anchor the panel opens on. */
    enum class Side { BESIDE, BELOW, ABOVE }

    private var catcher: View? = null
    private var card: View? = null
    private var sheet: View? = null
    private var onClosed: (() -> Unit)? = null

    /**
     * Told when a bottom sheet opens, changes height or closes (11-27): the tool strip moves up so it ends above the
     * sheet. The sheet is see-through, so a strip left behind a tall one shows through it and reads as on top.
     */
    var onSheetMoved: (() -> Unit)? = null

    /** The open bottom sheet's top edge in the host (px), or null with none open, not laid out yet, or standing beside the strip. */
    fun sheetTopPx(): Int? = sheet?.takeIf { it.isLaidOut && !sheetBesideStrip && !sheetAtTop }?.top

    /**
     * BRA-1: the open bottom sheet stands along the TOP of the screen while its Find field is typed in, so the phone's keyboard
     * covers none of what was found (a size of keyboard need not be known, which older Androids do not tell).
     */
    fun sheetToTop(on: Boolean) {
        if (sheet == null || sheetAtTop == on) return
        sheetAtTop = on
        refit?.invoke()
    }
    private var sheetAtTop = false

    /**
     * JBO-7: the width of the tool strip on the side a sheet opens from (px). With the phone sideways there is no height to
     * move the strip above a sheet, and the see-through sheet lay over its tools; there is width, so the sheet stands beside it.
     */
    var sheetStripPx: () -> Int = { 0 }
    private var sheetBesideStrip = false

    val isOpen: Boolean get() = card != null
    private var openedAt = 0L

    /**
     * The pen lands at ([x], [y]) in the window while a finger that has been down since [fingerSince] still is. If that finger
     * opened this and the pen goes elsewhere, it was the hand resting on a button: the panel goes, and the pen's line is drawn
     * instead of being spent on closing it. True: it was that, and is closed.
     */
    fun penLands(x: Float, y: Float, fingerSince: Long): Boolean {
        val c = card ?: return false
        if (openedAt < fingerSince) return false
        val at = IntArray(2); c.getLocationInWindow(at)
        if (x >= at[0] && y >= at[1] && x <= at[0] + c.width && y <= at[1] + c.height) return false
        close()
        return true
    }

    /**
     * Told after a panel or sheet opens or closes (12-10): JoyBrush holds Back while one is open, so Back on Android 13+
     * closes the panel instead of ending JoyBrush ([BackWatch]).
     */
    var onOpenChanged: (() -> Unit)? = null

    /** Puts what is open where it belongs again: the screen turned or changed size under it (JBW-4). */
    private var refit: (() -> Unit)? = null

    init {
        // The panels' soft shadow falls just outside them (UI-JBRAND "Lift"), so the host lets it show.
        host.clipChildren = false
        // JBW-3: a sheet reaches the screen's edge, past the room the host keeps for the phone's hidden bar.
        host.clipToPadding = false
        host.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) host.post { refit?.invoke() }
        }
    }

    /** Panels never open above this (px from the host's top): the top bar lives there, and a see-through panel over it muddles both. */
    var topInsetPx = 0

    /**
     * Room kept clear at the right (px): the open layer column. Panels open beside it rather than over it, since the
     * glass is see-through and the column's thumbnails would show through a panel's words (UI-JBRAND, Note 9 12-04).
     */
    var endInsetPx: () -> Int = { 0 }

    /**
     * Opens [content] beside [anchor] (on the side of it with more room when [side] is BESIDE). [widthDp] 0 means the
     * content's own width. Anything already open is closed first.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun show(content: View, anchor: View, side: Side = Side.BESIDE, widthDp: Float = 0f, onClosed: (() -> Unit)? = null) {
        close()
        this.onClosed = onClosed
        val c = View(host.context).apply {
            setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) close(); true }
        }
        host.addView(c, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        catcher = c

        val frame = FrameLayout(host.context).apply {
            val pad = kit.dpi(8f)
            setPadding(pad, pad, pad, pad)
            kit.surface(this, 14f)
            // The soft lift is the panel's own, drawn outside it (GlassPanel): an elevation shadow would show through the glass.
            elevation = 0f
            isClickable = true
        }
        frame.addView(content)
        val w = if (widthDp > 0f) kit.dpi(widthDp) else ViewGroup.LayoutParams.WRAP_CONTENT
        host.addView(frame, FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT))
        card = frame
        openedAt = android.os.SystemClock.uptimeMillis()
        frame.visibility = View.INVISIBLE
        // Placed once it has a size: a panel measured before its first layout would land at 0 × 0.
        frame.doOnLayout { place(frame, anchor, side) }
        refit = { frame.requestLayout(); frame.doOnLayout { place(frame, anchor, side) } }
        onOpenChanged?.invoke()
    }

    /**
     * Opens [content] along the bottom of the screen, full width up to [maxWidthDp] (the brush drawer on a phone).
     *
     * [modal] false leaves the rest of the screen live: no touch-catcher, so the canvas still draws while the sheet is up
     * (R9: the brush tuning sheet, where a slider is moved and a test stroke drawn, over and over). Such a sheet closes
     * itself, or when another panel opens.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showSheet(content: View, maxWidthDp: Float, alignEnd: Boolean, onClosed: (() -> Unit)? = null, modal: Boolean = true) {
        close()
        this.onClosed = onClosed
        if (modal) {
            val c = View(host.context).apply {
                setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) close(); true }
            }
            host.addView(c, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            catcher = c
        }
        // A drawer slides up from the bottom EDGE (owner, BRUSH-UI §L, 11-27): it sits on the edge with square bottom
        // corners, round only on top, and the margins and padding a floating card had go to its content.
        val frame = FrameLayout(host.context)
        frame.addView(content)
        val lp = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT)
        fitSheet(frame, lp, maxWidthDp, alignEnd)
        frame.apply {
            // A full-width drawer is square at its sides as well; a narrower one (a tablet) keeps its top corners only.
            // The soft lift is the panel's own, drawn outside it (GlassPanel): an elevation shadow would show through the glass.
            elevation = 0f
            isClickable = true
        }
        host.addView(frame, lp)
        card = frame
        openedAt = android.os.SystemClock.uptimeMillis()
        sheet = frame
        refit = { fitSheet(frame, lp, maxWidthDp, alignEnd); frame.layoutParams = lp; onSheetMoved?.invoke() }
        frame.addOnLayoutChangeListener { _, _, top, _, _, _, oldTop, _, _ -> if (top != oldTop) onSheetMoved?.invoke() }
        grow(frame, 0.5f, 1f)
        onOpenChanged?.invoke()
    }

    /** A sheet's width, side and bottom edge for the host's size now. */
    private fun fitSheet(frame: View, lp: FrameLayout.LayoutParams, maxWidthDp: Float, alignEnd: Boolean) {
        val avail = host.width - host.paddingLeft - host.paddingRight
        // JBO-14: with no room for a margin on both sides it is full width; a sheet a pixel short of the screen slid off its edge.
        val full = kit.dpi(maxWidthDp) + 2 * kit.dpi(6f) > avail
        val w = if (full) avail else kit.dpi(maxWidthDp)
        val strip = sheetStripPx()
        val beside = strip > 0 && avail - w >= strip + 2 * kit.dpi(6f)
        sheetBesideStrip = beside
        // JBW-3: its glass goes down to the screen's own edge; what is on it stays above the phone's bar.
        val under = host.paddingBottom
        frame.setPadding(kit.dpi(6f), kit.dpi(6f), kit.dpi(6f), kit.dpi(2f) + under)
        val r = kit.dp(16f)
        kit.surface(frame, if (sheetAtTop) floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r) else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f))
        lp.apply {
            width = w
            gravity = (if (sheetAtTop) android.view.Gravity.TOP else android.view.Gravity.BOTTOM) or (if (alignEnd) android.view.Gravity.END else android.view.Gravity.START)
            val side = if (full) 0 else kit.dpi(6f)
            val stripSide = if (beside) strip + kit.dpi(6f) else side
            setMargins(if (alignEnd) side else stripSide, kit.dpi(6f), if (alignEnd) stripSide else side, if (sheetAtTop) 0 else -under)
        }
    }

    fun close() {
        val had = card != null
        catcher?.let { host.removeView(it) }
        card?.let { host.removeView(it) }
        catcher = null
        card = null
        refit = null
        sheetAtTop = false
        if (sheet != null) { sheet = null; onSheetMoved?.invoke() }
        if (had) {
            val done = onClosed
            onClosed = null
            done?.invoke()
            onOpenChanged?.invoke()
        }
    }

    private fun place(frame: View, anchor: View, side: Side) {
        val a = Rect()
        anchor.getDrawingRect(a)
        try {
            host.offsetDescendantRectToMyCoords(anchor, a)
        } catch (e: IllegalArgumentException) {
            // The anchor left the screen between the tap and this layout (a list rebuilt under it). Open beside the
            // host's right edge instead: a panel in a slightly odd place beats the whole screen closing.
            a.set(host.width - host.paddingRight, host.height / 3, host.width - host.paddingRight, host.height / 3)
        }
        val gap = kit.dpi(6f)
        val minX = host.paddingLeft + gap
        val maxX = host.width - host.paddingRight - endInsetPx() - gap - frame.width
        val minY = host.paddingTop + gap + topInsetPx
        val maxY = host.height - host.paddingBottom - gap - frame.height
        var x: Int
        var y: Int
        var pivotX: Float
        var pivotY: Float
        when (side) {
            Side.BESIDE -> {
                val roomRight = host.width - a.right
                val right = roomRight >= a.left
                x = if (right) a.right + gap else a.left - gap - frame.width
                y = a.centerY() - frame.height / 2
                pivotX = if (right) 0f else 1f
                pivotY = 0.5f
            }
            Side.BELOW -> {
                x = a.centerX() - frame.width / 2
                y = a.bottom + gap
                pivotX = 0.5f; pivotY = 0f
            }
            Side.ABOVE -> {
                x = a.centerX() - frame.width / 2
                y = a.top - gap - frame.height
                pivotX = 0.5f; pivotY = 1f
            }
        }
        x = x.coerceIn(minX, maxOf(minX, maxX))
        y = y.coerceIn(minY, maxOf(minY, maxY))
        frame.x = x.toFloat()
        frame.y = y.toFloat()
        frame.visibility = View.VISIBLE
        grow(frame, pivotX, pivotY)
    }

    private fun grow(frame: View, px: Float, py: Float) {
        frame.doOnLayout {
            frame.pivotX = frame.width * px
            frame.pivotY = frame.height * py
            frame.scaleX = 0.95f; frame.scaleY = 0.95f; frame.alpha = 0f
            frame.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(OPEN_MS).start()
        }
    }

    private companion object {
        const val OPEN_MS = 220L
    }
}
