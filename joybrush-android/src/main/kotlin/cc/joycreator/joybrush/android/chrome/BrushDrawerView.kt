package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Outline
import android.graphics.RectF
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.chrome.BrushShelf
import cc.joycreator.joybrush.core.chrome.SampleStroke
import kotlin.math.roundToInt

/**
 * The brush drawer (JB-2.01): kinds down the left, and on the right a sample stroke of every brush on that shelf. Only
 * shelves that hold a brush are listed. Tapping a stroke picks the brush; the screen closes the drawer (0 ms: a brush pick
 * is a hundred-a-day act).
 *
 * Each row shows, once it has one, a picture drawn by the brush's OWN engine ([previews]; kept per brush version, so an open
 * is instant after the first). Until it arrives a row shows [sample], a stand-in laid from the brush's dabs as soft discs: it
 * knows the size, the spacing and the softness of a stamp brush and nothing else (no grain, no tuft streaks, no paper, no
 * smudge, no media), so it is a placeholder for a moment and never the answer. Only rows that are on screen ask.
 */
@SuppressLint("ViewConstructor")
class BrushDrawerView(
    private val kit: ChromeKit,
    library: List<BrushPreset>,
    startKind: BrushShelf.Kind,
    private var currentId: String?,
    private val onPick: (BrushPreset) -> Unit,
    /** Long-press on a brush: its advanced settings (owner, 2026-09-30). Null keeps the drawer tap-only. */
    private val onSettings: ((BrushPreset) -> Unit)? = null,
    /** Where each row's real picture comes from. Null keeps the stand-in only (a screen with no canvas to draw on). */
    private val previews: PreviewSource<Bitmap>? = null,
    /** Effective current mode from the shared per-brush policy; never inferred from shelf or name. */
    private val editableLines: (BrushPreset) -> Boolean = { false },
    /**
     * Select's swap list (JB-5.20e D25): the pictures draw the SELECTED lines' colour on the drawing's paper ([Swap.paper]
     * behind each picture), every brush the selection uses wears the ring, and a quiet footer says why some are missing.
     * Null keeps the ordinary drawer.
     */
    private val swap: Swap? = null,
    /** BRUSH-IMPORT: "Import…" under the shelf names. Null leaves it out. */
    private val onImport: (() -> Unit)? = null,
    /**
     * TAB-1 K10: stars and recent picks. Non-null adds the "Mine" list at the top of the kinds (starred first, then
     * the latest picks) and a star on every row. Null keeps the drawer as it was.
     */
    private val marks: BrushMarks? = null,
    /** TAB-1 K10: standing as a tall side panel, so the drawer takes the height it is given instead of 45% of the screen. */
    private val tall: Boolean = false,
) : LinearLayout(kit.context) {

    /** What the swap list draws with: the selected lines' [ink], the drawing's [paper], the brushes they [use] now. */
    class Swap(val ink: Int, val paper: Int, val use: (BrushPreset) -> Boolean, val footer: String)

    private val shelves = BrushShelf.shelves(library)
    private val all = library
    private val boxes = HashMap<String, View>()

    /** TAB-1 K10: the panel stays open after a pick, so the ring moves to the brush now in the hand. */
    fun markCurrent(id: String?) {
        currentId = id
        for ((bid, box) in boxes) paintRow(box, all.firstOrNull { it.id == bid }, bid == id)
    }

    /**
     * UI-JBRAND §K "Brush rows": a light stroke on the panel; the chosen row inverts to a light card with a dark stroke
     * (a paper picture, pencil or watercolour or oil, keeps its paper on the card). The swap list keeps its ring: its
     * rows sit on their own paper.
     */
    private fun paintRow(box: View, p: BrushPreset?, on: Boolean) {
        if (swap != null) { box.background = if (on) ring(10f) else null; return }
        val fl = box as? FrameLayout ?: return
        fl.background = if (on) android.graphics.drawable.GradientDrawable().apply { cornerRadius = kit.dp(10f); setColor(kit.p.drawerInk) } else null
        (fl.getChildAt(0) as? TextView)?.setTextColor(if (on) kit.p.ground else kit.p.drawerDim)
        // JBW-5: a smudge's picture is a whole checkerboard, not a stroke on nothing: tinted, the chosen row was a black block.
        // The stand-in shown before it is a light stroke like the others, so that one still turns dark.
        val img = fl.getChildAt(1) as? ImageView
        val solid = p != null && img?.tag == ENGINE_PICTURE && cc.joycreator.joybrush.androidkit.preview.PreviewPlan.onCheckerboard(p)
        if (p?.media == null) img?.colorFilter =
            if (on && !solid) android.graphics.PorterDuffColorFilter(kit.p.ground, android.graphics.PorterDuff.Mode.SRC_IN) else null
    }

    /** UI-JBRAND §K "Brush shelf": only the icon inverts (in a disc) when its shelf is chosen, never the word. */
    private fun markShelf(v: TextView?, on: Boolean) {
        v ?: return
        v.setTextColor(if (on) kit.p.drawerInk else kit.p.drawerDim)
        v.background = null
        (v.compoundDrawablesRelative[1] as? ShelfIcon)?.chosen = on
    }

    private fun shelfRow(t: TextView, art: String, glyph: String, variant: Int) = t.apply {
        textSize = 10.5f
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(kit.dpi(2f), kit.dpi(4f), kit.dpi(2f), kit.dpi(4f))
        kit.words(this)
        setCompoundDrawablesRelativeWithIntrinsicBounds(null, ShelfIcon(kit, art, glyph, variant), null, null)
        compoundDrawablePadding = kit.dpi(2f)
    }
    private var mineView: TextView? = null
    private var mineShowing = false
    private val kinds = LinearLayout(context).apply { orientation = VERTICAL }
    private val strokes = LinearLayout(context).apply { orientation = VERTICAL }
    private val kindViews = HashMap<BrushShelf.Kind, TextView>()
    private var shown: BrushShelf.Kind = shelves.firstOrNull { it.first == startKind }?.first ?: BrushShelf.Kind.ALL
    private val strokeScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }

    /** The look the pictures are drawn in: the drawer ink, and the eraser strip tinted with it. */
    private val previewStyle = swap?.let {
        val ink = it.ink or (0xFF shl 24)
        // mediaInk too: the watercolour line and the media brushes draw with it (the Note 9 swap list showed a white wash).
        BrushPreviewStyle(ink = ink, strip = ColorUtils.setAlphaComponent(it.ink, 0x59), mediaInk = ink)
    }
        ?: BrushPreviewStyle(ink = kit.p.drawerInk, strip = ColorUtils.setAlphaComponent(kit.p.drawerInk, 0x59))

    /** One row picture: asked for once, when it first comes near the screen. [shelf] says which showing of the shelf it belongs to. */
    private class Slot(val preset: BrushPreset, val img: ImageView, val shelf: Int) {
        var laidOut = false
        var asked = false
    }

    private val slots = ArrayList<Slot>()
    private val asks = ArrayList<PreviewCancel>()
    private var shelfShowing = 0

    init {
        orientation = HORIZONTAL
        val kindScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(kinds) }
        strokeScroll.addView(strokes)
        strokeScroll.setOnScrollChangeListener { _, _, _, _, _ -> askVisible() }
        addView(kindScroll, LayoutParams(kit.dpi(104f), LayoutParams.WRAP_CONTENT))
        addView(strokeScroll, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = kit.dpi(6f) })
        if (marks != null && swap == null) {
            mineView = shelfRow(TextView(context), JbArt.category("mine"), "\u2605", 0).apply {
                text = "Mine"
                setSingleLine()
                kit.label(this, "Your starred brushes, then the ones you used last")
                setOnClickListener { showMine() }
            }
            kinds.addView(mineView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        for ((kind, _) in shelves) {
            val t = shelfRow(TextView(context), JbArt.category(kind), nameOf(kind).take(1), kindViews.size + 1).apply {
                text = nameOf(kind)
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
                setOnClickListener { showShelf(kind) }
            }
            kit.label(t, "${nameOf(kind)} brushes")
            kinds.addView(t, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            kindViews[kind] = t
        }
        // BRUSH-IMPORT: the way in sits under the shelf names, always in view whichever shelf is open (at the end of
        // the All list it was out of reach on the tablet, behind every brush and its loading picture).
        if (onImport != null && swap == null) {
            kinds.addView(shelfRow(TextView(context), JbArt.category("import"), "+", 0).apply {
                text = "Import…"
                setTextColor(kit.p.drawerInk)
                setSingleLine()
                kit.label(this, "Import brushes: Photoshop, Procreate, Krita or MyPaint brushes from a file")
                setOnClickListener { onImport.invoke() }
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        // Tall shelves scroll rather than push the drawer off the screen.
        kindScroll.layoutParams.height = LayoutParams.WRAP_CONTENT
        // JBF-2: the phone's drawer keeps opening on the shelf of the brush in hand; Mine is one tap above it.
        if (tall && marks != null && swap == null && marks.mine().any { id -> all.any { it.id == id } }) showMine()
        else showShelf(shown)
    }

    /** Never over 45% of the screen (JBO-1: capped as it is measured, so the first layout is already right, and a turned phone counts). */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (tall) { super.onMeasure(widthMeasureSpec, heightMeasureSpec); return }
        val most = (resources.displayMetrics.heightPixels * 0.45f).roundToInt()
        val room = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) most
            else minOf(most, MeasureSpec.getSize(heightMeasureSpec))
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST))
    }

    /** TAB-1 K10: starred brushes always on top, then the latest picks. */
    private fun showMine() {
        val m = marks ?: return
        mineShowing = true
        for ((_, v) in kindViews) markShelf(v, false)
        markShelf(mineView, true)
        callOffAsks()
        shelfShowing++
        strokes.removeAllViews()
        boxes.clear()
        val byId = all.associateBy { it.id }
        val ids = m.mine().filter { it in byId }
        if (ids.isEmpty()) {
            strokes.addView(TextView(context).apply {
                text = "Star a brush to keep it here. The ones you pick show up here too, the latest first."
                textSize = 12f
                setTextColor(kit.p.drawerDim)
                setPadding(kit.dpi(8f), kit.dpi(10f), kit.dpi(8f), kit.dpi(10f))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            return
        }
        for (id in ids) {
            strokes.addView(row(byId.getValue(id)), LayoutParams(LayoutParams.MATCH_PARENT, kit.dpi(ROW_DP)).apply { bottomMargin = kit.dpi(2f) })
        }
    }

    private fun showShelf(kind: BrushShelf.Kind) {
        shown = kind
        mineShowing = false
        markShelf(mineView, false)
        for ((k, v) in kindViews) markShelf(v, k == kind)
        callOffAsks()
        shelfShowing++
        strokes.removeAllViews()
        boxes.clear()
        val list = shelves.firstOrNull { it.first == kind }?.second ?: return
        var familyHeading = false
        for (p in list) {
            if (!familyHeading && p.engine == "stamp" && p.extensions["unibrush.family"] in setOf("builtin", "user")) {
                familyHeading = true
                strokes.addView(TextView(context).apply {
                    text = "Unibrush"; textSize = 13f; setTextColor(kit.p.drawerInk)
                    setPadding(kit.dpi(8f), kit.dpi(6f), 0, kit.dpi(4f))
                    kit.label(this, "Unibrush modes")
                }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
            strokes.addView(row(p), LayoutParams(LayoutParams.MATCH_PARENT, kit.dpi(ROW_DP)).apply { bottomMargin = kit.dpi(2f) })
        }
        swap?.let { s ->
            strokes.addView(TextView(context).apply {
                text = s.footer
                textSize = 10.5f
                setTextColor(kit.p.drawerDim)
                setPadding(kit.dpi(8f), kit.dpi(6f), kit.dpi(8f), kit.dpi(4f))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    /** The pictures of the rows that are on screen (and one row beyond), asked for from the top. */
    private fun askVisible() {
        val source = previews ?: return
        val viewport = strokeScroll.height
        if (viewport <= 0) return
        val reach = kit.dpi(ROW_DP)
        val top = strokeScroll.scrollY - reach
        val bottom = strokeScroll.scrollY + viewport + reach
        for (slot in slots) {
            if (slot.asked || !slot.laidOut || slot.shelf != shelfShowing) continue
            val row = slot.img.parent as? View ?: continue
            if (row.bottom < top || row.top > bottom) continue
            slot.asked = true
            // A picture that cannot be asked for leaves its row as it is; a drawer row never closes the app.
            asks += try {
                source.request(slot.preset, slot.img.width, slot.img.height, previewStyle) { bitmap ->
                    // A shelf that has been swapped out, or a drawer that has closed, takes no picture.
                    if (slot.shelf == shelfShowing && slot.img.isAttachedToWindow) {
                        slot.img.setImageBitmap(bitmap)
                        slot.img.tag = ENGINE_PICTURE
                        if (swap == null && cc.joycreator.joybrush.androidkit.preview.PreviewPlan.onCheckerboard(slot.preset)) markCurrent(currentId)
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("JoyBrushDrawer", "no preview for ${slot.preset.name}", e); PreviewCancel { }
            }
        }
    }

    private fun callOffAsks() {
        for (ask in asks) ask.cancel()
        asks.clear()
        slots.clear()
    }

    override fun onDetachedFromWindow() {
        callOffAsks()
        super.onDetachedFromWindow()
    }

    /** One brush: its sample stroke, its name in the corner, the cyan ring if it is the one in the hand. */
    private fun row(p: BrushPreset): View {
        val box = FrameLayout(context)
        // The name is a small label above the stroke, never over it: seen on the Note 9, a name in the corner hid the
        // eraser's own stroke.
        val name = TextView(context).apply {
            text = p.name
            textSize = 10f
            setTextColor(kit.p.drawerDim)
            setSingleLine()
        }
        box.addView(name, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.START or Gravity.TOP).apply { marginStart = kit.dpi(8f); topMargin = kit.dpi(2f) })
        val img = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            // A pencil, watercolour or oil picture keeps its paper: a soft corner, so a sheet of paper reads as a swatch.
            val radius = kit.dp(6f)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
            clipToOutline = true
            // The swap list shows the line on its own paper, so a dark line reads on the dark drawer (D25).
            swap?.let { setBackgroundColor(it.paper or (0xFF shl 24)) }
        }
        box.addView(img, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT).apply {
            topMargin = kit.dpi(LABEL_DP)
        })
        boxes[p.id] = box
        paintRow(box, p, p.id == currentId || swap?.use?.invoke(p) == true)
        val makesLines = editableLines(p)
        val mode = if (makesLines) cc.joycreator.joybrush.android.select.BrushModeBadge.LINES_LABEL
            else cc.joycreator.joybrush.android.select.BrushModeBadge.PIXELS_LABEL
        kit.label(box, (if (onSettings != null) "${p.name}. Hold for its settings. " else "${p.name}. ") + mode)
        box.addView(cc.joycreator.joybrush.android.select.BrushModeBadge(kit, makesLines),
            FrameLayout.LayoutParams(kit.dpi(12f), kit.dpi(12f), Gravity.END or Gravity.BOTTOM).apply {
                marginEnd = kit.dpi(6f); bottomMargin = kit.dpi(6f)
            })
        box.setOnClickListener { marks?.noteUsed(p.id); onPick(p) }
        marks?.takeIf { swap == null }?.let { m ->
            // TAB-1 K10: the star, in the row's top corner; starred brushes stay at the top of Mine.
            val star = TextView(context).apply {
                textSize = 15f
                gravity = Gravity.CENTER
                fun paint() {
                    val on = m.isStarred(p.id)
                    text = if (on) "\u2605" else "\u2606"
                    setTextColor(if (on) kit.p.roomEnd else kit.p.drawerDim)
                }
                paint()
                kit.label(this, "Star ${p.name}: keep it at the top of Mine")
                setOnClickListener { m.toggleStar(p.id); paint(); if (mineShowing) showMine() }
            }
            box.addView(star, FrameLayout.LayoutParams(kit.dpi(32f), kit.dpi(28f), Gravity.END or Gravity.TOP))
        }
        onSettings?.let { open -> box.setOnLongClickListener { open(p); true } }
        // The stand-in needs the row's real width; it is drawn once the row is laid out, and the real picture is asked for.
        val slot = Slot(p, img, shelfShowing)
        slots += slot
        img.doOnLayout {
            if (img.width > 0 && img.height > 0 && !slot.laidOut) {
                slot.laidOut = true
                if (p.engine == "stamp" && p.extensions["unibrush.family"] in setOf("builtin", "user"))
                    img.setImageDrawable(null) // Waiting/refused modern previews never claim disc parity.
                else img.setImageBitmap(sample(p, img.width, img.height))
                askVisible()
            }
        }
        return box
    }

    /**
     * The stand-in: the dabs as soft discs, laid into a stroke layer at their flow and then the layer at the brush's opacity,
     * so a wash brush does not darken where its dabs overlap. Grain, paper, smudging and media are not drawn. Shown only until
     * the engine's own picture arrives.
     */
    private fun sample(p: BrushPreset, w: Int, h: Int): Bitmap {
        val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val lc = Canvas(layer)
        // The stand-in is soft discs only, so a picture tip (an imported Photoshop or Krita brush) is drawn as its disc
        // here: the tip pictures are not at hand in the drawer, and asking for them threw and closed the app (tablet,
        // 11-13, the owner's Photoshop set). A row that still cannot be drawn stays empty; it never takes the app down.
        val shown = p.copy(tip = p.tip.copy(sampled = null, dual = null))
        val dabs = try { SampleStroke.dabs(shown, w.toFloat(), h.toFloat(), displaySize = h * 0.55f) }
            catch (e: Exception) { android.util.Log.w("JoyBrushDrawer", "no stand-in for ${p.name}", e); emptyList() }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val soft = 1f - p.tip.hardness.base.coerceIn(0f, 1f)
        for (d in dabs) {
            val a = (d.flow.coerceIn(0f, 1f) * 255).roundToInt()
            if (a <= 0) continue
            paint.color = ColorUtils.setAlphaComponent(kit.p.drawerInk, a)
            val blur = d.radius * soft
            paint.maskFilter = if (blur >= 0.75f) BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL) else null
            lc.drawCircle(d.x, d.y, (d.radius - blur / 2f).coerceAtLeast(0.5f), paint)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val layerPaint = Paint().apply { alpha = (p.opacity.base.coerceIn(0.05f, 1f) * 255).roundToInt() }
        oc.drawBitmap(layer, 0f, 0f, layerPaint)
        layer.recycle()
        return out
    }

    private fun ring(radiusDp: Float) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = kit.dp(radiusDp)
        setColor(kit.ink(0.10f))
        setStroke(kit.dpi(1.5f), kit.p.stateSelected)
    }

    companion object {
        const val ROW_DP = 52f
        /** On a row's picture once it is the engine's own, not the stand-in. */
        private const val ENGINE_PICTURE = "engine"

        /** The name's band above the stroke. */
        const val LABEL_DP = 15f

        fun nameOf(k: BrushShelf.Kind): String = when (k) {
            BrushShelf.Kind.ALL -> "All"
            BrushShelf.Kind.UNIBRUSH -> "Unibrush"
            BrushShelf.Kind.PENCILS -> "Pencils"
            BrushShelf.Kind.INKS -> "Inks & pens"
            BrushShelf.Kind.MARKERS -> "Markers"
            BrushShelf.Kind.PAINT -> "Paint"
            BrushShelf.Kind.WATERCOLOUR -> "Watercolour"
            BrushShelf.Kind.OILS -> "Oils"
            BrushShelf.Kind.AIRBRUSH -> "Airbrush"
            BrushShelf.Kind.SMUDGE -> "Smudge"
            BrushShelf.Kind.FILL -> "Fill"
            BrushShelf.Kind.ERASERS -> "Erasers"
            BrushShelf.Kind.IMPORTED -> "Imported"
        }
    }
}
