package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Outline
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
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
    /**
     * BRA-1: the drawer's Find field was entered (true) or left (false). The phone's screen stands the sheet at the top while
     * it is true, so the keyboard covers none of what was found.
     */
    private val onFinding: (Boolean) -> Unit = {},
    /** BRA-1: open on [startKind] whatever it is (brushes just came in); false lets the tall panel open on Mine. */
    openOnStart: Boolean = false,
    /** BIM-h: a set brought in, moved to Trash (its name, its brushes); null leaves the button out. */
    private val onRemoveSet: ((String, List<BrushPreset>) -> Unit)? = null,
    /** Whether a set is the person's own to remove (one from an installed pack is the pack's). */
    private val canRemoveSet: (List<BrushPreset>) -> Boolean = { true },
) : LinearLayout(kit.context) {

    /** What the swap list draws with: the selected lines' [ink], the drawing's [paper], the brushes they [use] now. */
    class Swap(val ink: Int, val paper: Int, val use: (BrushPreset) -> Boolean, val footer: String)

    private val shelves = BrushShelf.shelves(library)
    private val byId = library.associateBy { it.id }
    private val boxes = HashMap<String, View>()

    /** TAB-1 K10: the panel stays open after a pick, so the ring moves to the brush now in the hand. */
    fun markCurrent(id: String?) {
        currentId = id
        for ((bid, box) in boxes) paintRow(box, byId[bid], bid == id)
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
    /** Every brush with its words ready, made when the Find field is first typed in. */
    private val finder by lazy { BrushFinder.Index(shelves.firstOrNull { it.first == BrushShelf.Kind.ALL }?.second.orEmpty()) }
    private var mineView: TextView? = null
    private var mineShowing = false
    private val kinds = LinearLayout(context).apply { orientation = VERTICAL }
    private val strokes = LinearLayout(context).apply { orientation = VERTICAL }
    private val kindViews = HashMap<BrushShelf.Kind, TextView>()
    private var shown: BrushShelf.Kind = shelves.firstOrNull { it.first == startKind }?.first ?: BrushShelf.Kind.ALL
    private val strokeScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
    /** BRA-1: the brought-in sets standing open on the Imported shelf (by name); null until it is first shown. */
    private var openSets: MutableSet<String>? = null

    /** The look the pictures are drawn in: the drawer ink, and the eraser strip tinted with it. */
    private val previewStyle = swap?.let {
        val ink = it.ink or (0xFF shl 24)
        // mediaInk too: the watercolour line and the media brushes draw with it (the Note 9 swap list showed a white wash).
        BrushPreviewStyle(ink = ink, strip = ColorUtils.setAlphaComponent(it.ink, 0x59), mediaInk = ink)
    }
        ?: BrushPreviewStyle(ink = kit.p.drawerInk, strip = ColorUtils.setAlphaComponent(kit.p.drawerInk, 0x59))

    /** One row picture: asked for once, when it first comes near the screen. [shelf] says which showing of the shelf it belongs to. */
    private class Slot(val preset: BrushPreset, val img: ImageView, val shelf: Int) {
        var asked = false
    }

    /**
     * A row's place in the list. A set of hundreds of brushes keeps only the rows near the screen filled: each filled row
     * holds a picture as wide as the drawer, so 500 of them would be about 160 MB (BRA-1).
     */
    private class Place(val preset: BrushPreset, val shell: FrameLayout) { var slot: Slot? = null }

    private val places = ArrayList<Place>()
    private var fillFirst = FILL_AT_ONCE
    private val slots = ArrayList<Slot>()
    private val asks = ArrayList<PreviewCancel>()
    private var shelfShowing = 0

    init {
        orientation = HORIZONTAL
        val kindScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(kinds) }
        strokeScroll.addView(strokes)
        strokeScroll.setOnScrollChangeListener { _, _, _, _, _ -> askVisible() }
        strokeScroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> post { askVisible() } }
        addView(kindScroll, LayoutParams(kit.dpi(104f), LayoutParams.WRAP_CONTENT))
        // BRA-1: Find and Import… stand still above the strokes. At the foot of the kinds Import… was out of sight.
        val right = LinearLayout(context).apply { orientation = VERTICAL }
        if (swap == null) right.addView(findRow(), LayoutParams(LayoutParams.MATCH_PARENT, kit.dpi(FIND_DP)).apply { bottomMargin = kit.dpi(4f) })
        right.addView(strokeScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(right, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = kit.dpi(6f) })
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
        // Tall shelves scroll rather than push the drawer off the screen.
        kindScroll.layoutParams.height = LayoutParams.WRAP_CONTENT
        // JBF-2: the phone's drawer keeps opening on the shelf of the brush in hand; Mine is one tap above it.
        if (tall && !openOnStart && marks != null && swap == null && marks.mine().any { it in byId }) showMine()
        else showShelf(shown)
    }

    /** Never over 45% of the screen (JBO-1: capped as it is measured, so the first layout is already right, and a turned phone counts). */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (tall) { super.onMeasure(widthMeasureSpec, heightMeasureSpec); return }
        val most = (resources.displayMetrics.heightPixels * 0.45f).roundToInt()
        val room = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) most
            else minOf(most, MeasureSpec.getSize(heightMeasureSpec))
        timed("measuring") { super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST)) }
    }

    /** The field that finds a brush by its name, its shelf or the set it came with, and Import… beside it. */
    private fun findRow(): View {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val clear = TextView(context)
        val field = EditText(context).apply {
            hint = "Find a brush"
            textSize = 13f
            setTextColor(kit.p.drawerInk)
            setHintTextColor(kit.p.drawerDim)
            kit.words(this)
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            background = GradientDrawable().apply { cornerRadius = kit.dp(10f); setColor(kit.ink(0.08f)) }
            setPadding(kit.dpi(10f), 0, kit.dpi(34f), 0)
            kit.label(this, "Find a brush by its name, its kind or the set it came with")
            setOnFocusChangeListener { _, on -> if (on) onFinding(true) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(t: Editable?) {
                    clear.visibility = if (t.isNullOrEmpty()) GONE else VISIBLE
                    findSoon(t?.toString().orEmpty())
                }
            })
            // The list is already the answer: the keyboard's own Search only puts the keyboard away.
            setOnEditorActionListener { _, action, _ -> if (action == EditorInfo.IME_ACTION_SEARCH) { hideKeys(); true } else false }
        }
        clear.apply {
            text = "\u2715"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(kit.p.drawerDim)
            visibility = GONE
            kit.label(this, "Clear: back to the shelf")
            setOnClickListener { field.setText(""); hideKeys(); field.clearFocus(); onFinding(false) }
        }
        // Nothing takes the focus (and the keyboard) but a touch on the field itself.
        row.isFocusableInTouchMode = true
        val box = FrameLayout(context)
        box.addView(field, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        box.addView(clear, FrameLayout.LayoutParams(kit.dpi(34f), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END))
        row.addView(box, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        if (onImport != null) row.addView(TextView(context).apply {
            text = "Import…"
            if (kit.tight) text = ""   // its picture alone: the finder read "F"
            textSize = 13f
            gravity = Gravity.CENTER
            setSingleLine()
            setTextColor(kit.p.drawerInk)
            kit.words(this)
            val icon = JbArt.icon(context, JbArt.category("import"), "+")
            icon.setTint(kit.p.drawerInk)
            icon.setBounds(0, 0, kit.dpi(18f), kit.dpi(18f))
            setCompoundDrawablesRelative(icon, null, null, null)
            compoundDrawablePadding = kit.dpi(4f)
            setPadding(kit.dpi(10f), 0, kit.dpi(8f), 0)
            kit.label(this, "Import brushes: Photoshop, Procreate, Krita or MyPaint brushes from a file")
            setOnClickListener { hideKeys(); onImport.invoke() }
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        return row
    }

    private fun hideKeys() {
        (context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(windowToken, 0)
    }

    private val clock = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingFind: Runnable? = null

    /**
     * BIM-h: with hundreds of brushes the list is made once the typing rests, not at every letter. A letter that finds 900
     * held the screen so long that its key counted twice (emulator, 12-24).
     */
    private fun findSoon(query: String) {
        pendingFind?.let { clock.removeCallbacks(it) }
        if (query.isBlank() || byId.size <= FIND_AT_ONCE) { showFound(query); return }
        pendingFind = Runnable { timed("find") { showFound(query) } }.also { clock.postDelayed(it, FIND_AFTER_MS) }
    }

    /** What the field finds, best first; an empty field gives the shelf back. */
    private fun showFound(query: String) {
        if (query.isBlank()) { if (mineShowing) showMine() else showShelf(shown); return }
        val found = finder.find(query)
        startList(found.size)
        if (found.isEmpty()) quiet("No brush called \u201C${query.trim()}\u201D. A kind works too, like pencil, or the name of a set you brought in.")
        else for (p in found) addRow(p)
    }

    /** Clears the list for another one, of [size] rows: a long one is filled a screen at first, the rest as it is seen. */
    private fun startList(size: Int = 0) {
        pendingFind?.let { clock.removeCallbacks(it) }
        pendingFind = null
        fillFirst = if (size > FILL_AT_ONCE) FILL_OF_LONG else FILL_AT_ONCE
        callOffAsks()
        shelfShowing++
        strokes.removeAllViews()
        boxes.clear()
        places.clear()
        strokeScroll.scrollTo(0, 0)
    }

    private fun quiet(words: String) {
        strokes.addView(TextView(context).apply {
            text = words
            textSize = 12f
            setTextColor(kit.p.drawerDim)
            setPadding(kit.dpi(8f), kit.dpi(10f), kit.dpi(8f), kit.dpi(10f))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** One brush's place in the list; the first ones are filled at once, the rest of a long list as it is scrolled to. */
    private fun addRow(p: BrushPreset) {
        val place = Place(p, FrameLayout(context))
        places += place
        strokes.addView(place.shell, LayoutParams(LayoutParams.MATCH_PARENT, kit.dpi(ROW_DP)).apply { bottomMargin = kit.dpi(2f) })
        if (places.size <= fillFirst) fill(place)
    }

    private fun fill(place: Place) {
        if (place.slot != null) return
        place.shell.addView(row(place), FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun empty(place: Place) {
        val slot = place.slot ?: return
        place.slot = null
        slots -= slot
        boxes -= place.preset.id
        place.shell.removeAllViews()
    }

    /** TAB-1 K10: starred brushes always on top, then the latest picks. */
    private fun showMine() {
        val m = marks ?: return
        mineShowing = true
        for ((_, v) in kindViews) markShelf(v, false)
        markShelf(mineView, true)
        startList()
        val ids = m.mine().filter { it in byId }
        if (ids.isEmpty()) quiet("Star a brush to keep it here. The ones you pick show up here too, the latest first.")
        for (id in ids) addRow(byId.getValue(id))
    }

    private fun showShelf(kind: BrushShelf.Kind) {
        shown = kind
        mineShowing = false
        markShelf(mineView, false)
        for ((k, v) in kindViews) markShelf(v, k == kind)
        val list = shelves.firstOrNull { it.first == kind }?.second
        startList(list?.size ?: 0)
        if (list == null) return
        if (kind == BrushShelf.Kind.IMPORTED && swap == null) { showSets(list); return }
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
            addRow(p)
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

    /**
     * BRA-1: brushes brought in stand under the name of the set they came with, in the set's own order, the newest set
     * first. A tap on the name folds it; the newest and the one holding the brush in hand start open.
     */
    private fun showSets(list: List<BrushPreset>) {
        val sets = BrushFinder.sets(list)
        if (sets.size == 1 && sets[0].name.isEmpty()) { for (p in list) addRow(p); return }
        val open = openSets ?: mutableSetOf<String>().also { o ->
            o += sets.first().name
            sets.firstOrNull { s -> s.brushes.any { it.id == currentId } }?.let { o += it.name }
            openSets = o
        }
        for (set in sets) {
            val isOpen = set.name in open
            val name = set.name.ifEmpty { "Other brushes" }
            val heading = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            strokes.addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, kit.dpi(36f)))
            heading.addView(TextView(context).apply {
                text = "${if (isOpen) "\u25BE" else "\u25B8"}  $name  (${set.brushes.size})"
                textSize = 13f
                gravity = Gravity.CENTER_VERTICAL
                setSingleLine(); ellipsize = TextUtils.TruncateAt.MIDDLE
                setTextColor(kit.p.drawerInk)
                kit.words(this)
                setPadding(kit.dpi(8f), 0, kit.dpi(12f), 0)
                kit.label(this, "$name, ${set.brushes.size} ${if (set.brushes.size == 1) "brush" else "brushes"}. Tap to ${if (isOpen) "fold" else "open"} the set")
                setOnClickListener {
                    if (!open.remove(set.name)) open += set.name
                    val at = strokeScroll.scrollY
                    showShelf(BrushShelf.Kind.IMPORTED)
                    strokeScroll.post { strokeScroll.scrollTo(0, at) }
                }
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            // Only on a set standing open, so what goes is in sight; it goes to Trash and one tap brings it back.
            if (isOpen && set.name.isNotEmpty() && onRemoveSet != null && canRemoveSet(set.brushes)) heading.addView(ImageView(context).apply {
                val icon = JbArt.icon(context, "av_ic_trash", "\u2715").mutate()
                icon.setTint(kit.p.drawerDim)
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(kit.dpi(15f), kit.dpi(9f), kit.dpi(15f), kit.dpi(9f))
                kit.label(this, "Remove $name: its ${if (set.brushes.size == 1) "brush goes" else "${set.brushes.size} brushes go"} to Trash")
                setOnClickListener { isEnabled = false; alpha = 0.4f; onRemoveSet.invoke(set.name, set.brushes) }
            }, LayoutParams(kit.dpi(48f), LayoutParams.MATCH_PARENT))
            if (isOpen) for (p in set.brushes) addRow(p)
        }
    }

    /** The pictures of the rows that are on screen (and one row beyond), asked for from the top. */
    private fun askVisible() = timed("rows") { askForVisible() }

    /** Says in the log when a step of the drawer held the screen for long, with how many brushes. */
    private inline fun timed(what: String, step: () -> Unit) {
        val t = android.os.SystemClock.uptimeMillis()
        step()
        val ms = android.os.SystemClock.uptimeMillis() - t
        if (ms >= HELD_MS) android.util.Log.i("JoyBrushDrawer", "$what held the screen $ms ms, ${places.size} of ${byId.size} brushes")
    }

    private fun askForVisible() {
        val viewport = strokeScroll.height
        if (viewport <= 0) return
        val reach = kit.dpi(ROW_DP)
        // A long list keeps the rows of the screen, one screen above and one below; the rest are empty places.
        if (places.size > FILL_AT_ONCE) {
            val from = strokeScroll.scrollY - viewport
            val to = strokeScroll.scrollY + 2 * viewport
            for (place in places) {
                val v = place.shell
                if (v.height == 0) continue
                if (v.bottom >= from && v.top <= to) fill(place) else empty(place)
            }
        }
        val source = previews
        val top = strokeScroll.scrollY - reach
        val bottom = strokeScroll.scrollY + viewport + reach
        for (slot in slots) {
            if (slot.asked || slot.shelf != shelfShowing || slot.img.width <= 0 || slot.img.height <= 0) continue
            val row = (slot.img.parent as? View)?.parent as? View ?: continue
            if (row.bottom < top || row.top > bottom) continue
            slot.asked = true
            val p = slot.preset
            if (p.engine == "stamp" && p.extensions["unibrush.family"] in setOf("builtin", "user"))
                slot.img.setImageDrawable(null) // Waiting/refused modern previews never claim disc parity.
            else standInSoon(slot)
            if (source == null) continue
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

    private val standIns = ArrayDeque<Slot>()
    private val drawStandIn = object : Runnable {
        override fun run() {
            while (standIns.isNotEmpty()) {
                val slot = standIns.removeFirst()
                // Its own picture is there already, or its row is gone: nothing to stand in for.
                if (slot.shelf != shelfShowing || slot.img.tag == ENGINE_PICTURE || slot.img.width <= 0) continue
                slot.img.setImageBitmap(sample(slot.preset, slot.img.width, slot.img.height))
                break
            }
            if (standIns.isNotEmpty()) postOnAnimation(this)
        }
    }

    /**
     * BIM-h: one stand-in a frame. A screen of them at once, soft dab by soft dab, held the drawer still each time a list
     * was shown, long enough for a typed letter to count twice (emulator, 12-24).
     */
    private fun standInSoon(slot: Slot) {
        standIns += slot
        if (standIns.size == 1) postOnAnimation(drawStandIn)
    }

    private fun callOffAsks() {
        standIns.clear()
        removeCallbacks(drawStandIn)
        for (ask in asks) ask.cancel()
        asks.clear()
        slots.clear()
    }

    override fun onDetachedFromWindow() {
        pendingFind?.let { clock.removeCallbacks(it) }
        callOffAsks()
        super.onDetachedFromWindow()
    }

    /** One brush: its sample stroke, its name in the corner, the cyan ring if it is the one in the hand. */
    private fun row(place: Place): View {
        val p = place.preset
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
            star.setPadding(kit.dpi(16f), 0, 0, kit.dpi(20f))   // 48 dp to touch, the star where it was (ACC-1d)
            box.addView(star, FrameLayout.LayoutParams(kit.dpi(48f), kit.dpi(48f), Gravity.END or Gravity.TOP))
        }
        // A hold takes the brush in hand as a tap does, so it counts as used too.
        onSettings?.let { open -> box.setOnLongClickListener { marks?.noteUsed(p.id); open(p); true } }
        // The stand-in needs the row's real width, so it and the real picture wait for the layout (askVisible).
        val slot = Slot(p, img, shelfShowing)
        place.slot = slot
        slots += slot
        img.doOnLayout { askVisible() }
        return box
    }

    /**
     * The stand-in: the dabs as soft discs, laid into a stroke layer at their flow and then the layer at the brush's opacity,
     * so a wash brush does not darken where its dabs overlap. Grain, paper, smudging and media are not drawn. Shown only until
     * the engine's own picture arrives.
     */
    private fun sample(p: BrushPreset, fullW: Int, fullH: Int): Bitmap {
        // A third of the size, stretched by the row: it is a soft picture for a moment, and a blur costs by its area.
        val w = maxOf(1, fullW / STAND_IN)
        val h = maxOf(1, fullH / STAND_IN)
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

        private const val STAND_IN = 3
        /** The Find and Import… row above the strokes. */
        const val FIND_DP = 36f
        /** A list no longer than this is filled whole; a longer one only near the screen. */
        const val FILL_AT_ONCE = 60
        /** Of a longer one, so many before it is laid out: about a screen. */
        private const val FILL_OF_LONG = 12
        /** With no more brushes than this the list follows every letter; with more, a rest in the typing. */
        private const val FIND_AT_ONCE = 200
        private const val FIND_AFTER_MS = 220L
        private const val HELD_MS = 100L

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
