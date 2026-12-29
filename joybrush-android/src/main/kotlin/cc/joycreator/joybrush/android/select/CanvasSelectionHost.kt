package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.core.select.ColourAdjust as SelectionColourAdjust
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LineEditResult
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.lines.LineSnapshot
import cc.joycreator.joybrush.androidkit.select.LiftedLines
import cc.joycreator.joybrush.androidkit.select.LiftedPixels
import cc.joycreator.joybrush.androidkit.select.SelectionHost
import cc.joycreator.joybrush.core.brush.BrushAssetPaths
import cc.joycreator.joybrush.core.brush.BrushException
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.FrozenBrushRegistry
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.doc.RegionPaintPlan
import cc.joycreator.joybrush.core.brush.StampTipResources
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.InkEditSession
import cc.joycreator.joybrush.core.vector.InkLine
import cc.joycreator.joybrush.core.vector.InkReplay

/**
 * The few canvas calls the Select host makes, so a test can stand in for the GL canvas. Everything here is the UI thread.
 * [JbHostCanvas] is the real one.
 */
interface HostCanvas {
    /** The engine's lines as of its last change. A new object whenever they changed. */
    val lineSnapshot: LineSnapshot
    fun activeLinePlanes(): List<LinePlane>
    fun linePlaneAt(docX: Float, docY: Float): LinePlane? = activeLinePlanes().firstOrNull()
    fun visibleLinePlanes(): List<LinePlane>
    /** FRM-out: which part of the page each layer's cels show now; empty = one cel shows everywhere. */
    fun paintPlans(): Map<String, RegionPaintPlan> = emptyMap()
    /** Runs [edit] as ONE undo step on the GL thread; [done] comes back on the UI thread (it may also come back at once). */
    fun submitLineEdit(edit: LineEdit, done: (LineEditResult) -> Unit)
    fun redraw()
    /** Live drag preview (v1.1): lift, move through a homography, re-draw, put back. Defaults = no preview. */
    fun beginLineLift(ids: Set<LineAddress>): Boolean = false
    fun setLineLiftTransform(rowMajor: DoubleArray?) {}
    fun previewLineLift(records: List<AddressedStroke>) {}
    fun endLineLift() {}
    /** Moves when another drawing is opened: edits still in flight were about the old one (v1.2 H10). */
    val lineEditEpoch: Int get() = 0
    /**
     * Unibrush U7: a picture or dual-tip line's tips, from the drawing's own frozen pictures (its stroke's seed bakes the
     * dual mask). [pictures]: the brush's own, from the drawing or on their way into it with a paste or a re-brush.
     * Null = not available here: such a line is then not a line to Select, as before.
     */
    fun lineTips(record: StrokeRecord, brush: BrushPreset, pictures: FrozenBrushPngs?): StampTipResources? = null
    /** The pictures a library brush draws from (re-brushing a line to it freezes them into the drawing). */
    fun brushPngs(preset: BrushPreset): FrozenBrushPngs? = null
    /**
     * G9: the active layer's paint under [mask] lifted for the box (kept in place when [keepSource]); [refused] hears why
     * in words when it can't be (then or later). Null = this canvas can't lift paint at all, or said why already.
     */
    fun liftPaint(mask: SelectionMask, keepSource: Boolean, picked: ((from: String, to: String) -> Unit)?,
                  refused: (String) -> Unit): cc.joycreator.joybrush.androidkit.select.PaintLift? = null
    /** DAY-8: the paint of every layer that can be seen and is not locked, in one hand. */
    fun liftPaintEverywhere(mask: SelectionMask, keepSource: Boolean, refused: (String) -> Unit): cc.joycreator.joybrush.androidkit.select.HeldPaint? = null
    /** Why the active layer's lines can't be selected (locked, hidden), in words; null = they can. */
    fun activeLinesRefusal(): String? = null
    /** EVD-m: a layer's name as the Layers column shows it (null: no such layer). */
    fun layerName(id: String): String? = null
    /** The layers a line can be put on by name (shown, unlocked, not words), top first. */
    fun lineLayers(): List<String> = emptyList()
    /** EVD-m: [id] into the hand (the screen ends a selection then, as any layer switch does). */
    fun selectLayer(id: String) {}
    /** EVD-c: the active layer's painted tiles as one rectangle (document px), on the UI thread; null = no paint. */
    fun activePaintBounds(done: (cc.joycreator.joybrush.core.doc.RectPx?) -> Unit) = done(null)
    /** DAY-1: the picture seen at a point, its layer into the hand, and the page's size. */
    fun paintAt(docX: Float, docY: Float, done: (cc.joycreator.joybrush.core.select.PaintHit?) -> Unit) = done(null)
    fun pickPaintLayer(id: String) {}
    fun page(): Pair<Int, Int> = 0 to 0
    fun paintLike(docX: Float, docY: Float, reach: Float, done: (List<cc.joycreator.joybrush.core.shape.Pt>?, String?) -> Unit) = done(null, null)
    fun pageBox(): cc.joycreator.joybrush.core.doc.RectPx? = null
    /** G9: [clip] pasted onto the active layer through [h], ONE step, floating there. */
    fun pastePaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, h: Homography,
                   refused: (String) -> Unit): cc.joycreator.joybrush.androidkit.select.PaintLift? = null
    /** The layer in the hand. */
    fun activeLayerId(): String = ""
    /** Which of [moves] a paste of [clip] should use, looking at [onLayer], and what would hide it there; [done] on the UI thread. */
    fun pasteLook(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, moves: List<Homography>, from: Int, ours: Boolean, onLayer: String,
                  done: (cc.joycreator.joybrush.androidkit.select.PasteLook.Answer) -> Unit) = done(cc.joycreator.joybrush.androidkit.select.PasteLook.Answer(0, null))
    /** SEL-c (H4): the paint selection a brush stroke landing inside it paints inside; null = none. */
    fun setPaintClip(mask: SelectionMask?) {}
    /** SEL-d (G7): how far everything outside the selection fades toward the paper on screen; 0 = off. */
    fun setDimRest(alpha: Float) {}
}

class JbHostCanvas(private val canvas: JbCanvasView) : HostCanvas {
    override val lineSnapshot: LineSnapshot get() = canvas.lineSnapshot
    override val lineEditEpoch: Int get() = canvas.lineEditEpoch

    // Not memoised here on purpose: the canvas owns what "the current planes" are (frames, layers, visibility), and a copy
    // kept on this side would go stale the day it changes how it works them out.
    override fun activeLinePlanes(): List<LinePlane> = canvas.activeLinePlanes()
    override fun activeLinesRefusal(): String? = canvas.activeLinesRefusal()
    override fun setPaintClip(mask: SelectionMask?) { canvas.paintClip = mask }
    override fun setDimRest(alpha: Float) = canvas.setDimRest(alpha)
    override fun linePlaneAt(docX: Float, docY: Float): LinePlane? {
        if (!docX.isFinite() || !docY.isFinite()) return null
        val allowed = activeLinePlanes()
        val doc = canvas.boardDocument ?: return allowed.firstOrNull()
        val plan = try { RegionDocumentOps.paintPlans(doc, emptyMap())[canvas.activeLayerId] }
            catch (_: IllegalArgumentException) { return null }
        return pastePlaneAt(plan ?: return null, allowed, docX, docY)
    }
    override fun visibleLinePlanes(): List<LinePlane> = canvas.visibleLinePlanes()
    override fun paintPlans(): Map<String, RegionPaintPlan> {
        val doc = canvas.boardDocument ?: return emptyMap()
        return try { RegionDocumentOps.paintPlans(doc, emptyMap()) } catch (_: Exception) { emptyMap() }
    }
    override fun submitLineEdit(edit: LineEdit, done: (LineEditResult) -> Unit) = canvas.submitLineEdit(edit, done)
    override fun redraw() = canvas.invalidate()
    override fun beginLineLift(ids: Set<LineAddress>): Boolean = canvas.beginLineLift(ids)
    override fun setLineLiftTransform(rowMajor: DoubleArray?) = canvas.setLineLiftTransform(rowMajor)
    override fun previewLineLift(records: List<AddressedStroke>) = canvas.previewLineLift(records)
    override fun endLineLift() = canvas.endLineLift()

    /** One tip resolver per brush: it keeps that brush's decoded pictures and bakes each stroke's dual mask (UI thread). */
    private val tipResolvers = HashMap<String, cc.joycreator.joybrush.androidkit.gl.StampTipResolver>()
    override fun lineTips(record: StrokeRecord, brush: BrushPreset, pictures: FrozenBrushPngs?): StampTipResources =
        tipResolvers.getOrPut(brush.id) { cc.joycreator.joybrush.androidkit.gl.StampTipResolver() }
            .resolve(brush, pictures, record.seed)
    override fun brushPngs(preset: BrushPreset): FrozenBrushPngs? = canvas.brushPngs?.invoke(preset)
    override fun liftPaintEverywhere(mask: SelectionMask, keepSource: Boolean, refused: (String) -> Unit) =
        canvas.liftPaintEverywhere(mask, keepSource, refused)
    override fun liftPaint(mask: SelectionMask, keepSource: Boolean, picked: ((from: String, to: String) -> Unit)?,
                           refused: (String) -> Unit) = canvas.liftPaint(mask, keepSource, picked, refused)
    override fun layerName(id: String): String? = canvas.layers[id]?.name
    override fun lineLayers(): List<String> = canvas.layers.let { s -> s.layers.filter { it.text == null && !it.locked && s.shows(it.id) }.map { it.id }.asReversed() }
    override fun selectLayer(id: String) = canvas.selectLayer(id)
    override fun activePaintBounds(done: (cc.joycreator.joybrush.core.doc.RectPx?) -> Unit) = canvas.activePaintBounds(done)
    override fun pastePaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, h: Homography, refused: (String) -> Unit) =
        canvas.pastePaint(clip, h, refused)
    override fun paintAt(docX: Float, docY: Float, done: (cc.joycreator.joybrush.core.select.PaintHit?) -> Unit) = canvas.paintAt(docX, docY, done)
    override fun pickPaintLayer(id: String) = canvas.pickPaintLayer(id)
    override fun paintLike(docX: Float, docY: Float, reach: Float, done: (List<cc.joycreator.joybrush.core.shape.Pt>?, String?) -> Unit) =
        canvas.paintLike(docX, docY, reach, done)
    override fun page(): Pair<Int, Int> = canvas.pageWidth to canvas.pageHeight
    override fun pageBox() = canvas.pageRect.takeIf { it.w > 0 && it.h > 0 }
    override fun activeLayerId(): String = canvas.activeLayerId
    override fun pasteLook(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, moves: List<Homography>, from: Int, ours: Boolean, onLayer: String,
                           done: (cc.joycreator.joybrush.androidkit.select.PasteLook.Answer) -> Unit) = canvas.pasteLook(clip, moves, from, ours, onLayer, done)
}

/** Resolve against the canvas's allowed planes as well as the region plan, so a stale/locked cel is never a target. */
internal fun pastePlaneAt(plan: RegionPaintPlan, allowed: List<LinePlane>, x: Float, y: Float): LinePlane? {
    if (!x.isFinite() || !y.isFinite()) return null
    val cel = plan.planeAt(kotlin.math.floor(x.toDouble()).toLong(), kotlin.math.floor(y.toDouble()).toLong()).celId
    return allowed.firstOrNull { it.celId == cel }
}

/** What the host needs of the screen around it. */
interface HostUi {
    /** A note, with an optional one-shot action ("Undo"). */
    fun say(text: String, action: String? = null, onAction: (() -> Unit)? = null)
    /** The S Pen button was tapped at a screen point: R42's tap action (the eyedropper by default). */
    fun penButtonTap(x: Float, y: Float)
    /** The Select overlays (box, glow, ants) redraw. */
    fun overlaysChanged()
    /**
     * An edit the host accepted did not happen. The host has already said why in words ([message]); the Select tool is
     * still showing the move, so the screen re-reads it (see [SelectionSync.afterRefusedEdit]).
     */
    fun editRefused(message: String)
    fun log(note: String)
}

/**
 * JB-5.20e / NATIVE_LINES_V1 — the Select tool's host, backed by the canvas's editable lines.
 *
 * READING. [activeLines] and [visibleLines] are the canvas's [LineSnapshot] turned into [SelectionHost.Line]s: the record,
 * and the picker's view of its geometry, which is `InkEditSession.lines` run on that one record with the drawing's frozen
 * brush (the same replay the picker has always used; not copied). A record the replay refuses is skipped and logged once.
 * Both lists are memoised on (snapshot, edits in flight, planes) and each geometry on (record value, brush), so the tool's
 * per-hover and per-touch calls are cheap.
 *
 * WRITING. [SelectionHost] answers synchronously and the engine edits on the GL thread, so an edit is checked here first
 * (every address, every brush, every line must replay), submitted, and then SHOWN AT ONCE: until the engine's answer
 * arrives the lists carry the edit on top of the snapshot. The Select tool re-reads the lines right after each edit (to
 * fit its box round a bent line, to select a duplicate), so without this it would read the old geometry and a second
 * move would start from the line as it was before the first. When the answer comes the edit drops off, and the snapshot
 * already holds it. If the engine refused, [HostUi.editRefused] hears the reason and the screen puts the box back.
 *
 * LIVE DRAG (v1.1): [liftLines] lifts the lines out of their plane's tiles and the engine draws them through the box's
 * homography until [LiftedLines.commit] (one undo step, then lifted again at identity) or [LiftedLines.release].
 *
 * PAINT (G9, 12-05): [liftPixels] lifts the active layer's paint through the canvas ([HostCanvas.liftPaint]); the box
 * moves it, Duplicate copies it, Delete and Fill change it, each ONE undo step. Copy and Paste go through [PaintClipboard].
 * Dimming goes to the canvas (SEL-d: the rest fades toward the paper on screen); [paintClip] goes to the canvas, which keeps a brush stroke landing inside it inside it
 * (SEL-c). Line colour adjustment previews
 * through the active lift and commits one replacement edit on release.
 */
class CanvasSelectionHost(
    private val canvas: HostCanvas,
    private val ui: HostUi,
    private val newBrushId: () -> String = { randomId("lb") },
) : SelectionHost {
    override val selectionEpoch: Int get() = canvas.lineEditEpoch

    // ── reading ──

    override fun activeLines(): List<SelectionHost.Line> { dropPendingIfReloaded(); return active.get(canvas.activeLinePlanes()) }

    override fun visibleLines(): List<SelectionHost.Line> { dropPendingIfReloaded(); return visible.get(canvas.visibleLinePlanes()) }

    private inner class Memo {
        private var snapshot: LineSnapshot? = null
        private var version = -1
        private var planes: List<LinePlane> = emptyList()
        private var lines: List<SelectionHost.Line> = emptyList()
        var keys: Set<GeometryKey> = emptySet()
            private set

        fun get(wanted: List<LinePlane>): List<SelectionHost.Line> {
            val now = canvas.lineSnapshot
            if (now === snapshot && version == editsVersion && wanted == planes) return lines
            val out = ArrayList<SelectionHost.Line>()
            val used = HashSet<GeometryKey>()
            for (plane in wanted.distinct()) for (record in effective(plane)) {
                val key = GeometryKey(record, brushFor(record.brushId))
                used += key   // a refusal is kept too, so it is neither replayed nor logged again
                val ink = geometryFor(key) ?: continue
                out += SelectionHost.Line(plane.address(record.id), ink, record, record.locked, record.groupId)
            }
            snapshot = now; version = editsVersion; planes = wanted.toList(); lines = out; keys = used
            prune()
            return out
        }
    }

    private val active = Memo()
    private val visible = Memo()

    /**
     * A record and the brush it replays with: what a line's geometry is a function of. Its colour, its place in time, its
     * lock and its group are not: changing those on a page of lines must not work out every shape again. The hash reads no
     * samples (a line has hundreds); two versions of one line are told apart by [equals].
     */
    private class GeometryKey(val record: StrokeRecord, val brush: BrushPreset?) {
        private val shape = record.copy(colorArgb = 0, secondaryColorArgb = null, seq = 0L, locked = false, groupId = null)
        override fun equals(other: Any?): Boolean = other is GeometryKey && other.shape == shape && other.brush == brush
        override fun hashCode(): Int = 31 * record.id.hashCode() + record.samples.size
    }

    /** The replayed line, or null when the replay refuses (cached, so a refusal is logged once). */
    private class Geometry(val line: InkLine?)

    private val geometry = HashMap<GeometryKey, Geometry>()
    private var activeLift: HostLift? = null
    private var colourBase: List<AddressedStroke>? = null

    private fun geometryFor(key: GeometryKey): InkLine? =
        (geometry[key] ?: Geometry(replay(key.record, key.brush)).also { geometry[key] = it }).line

    private fun prune() {
        val keep = active.keys + visible.keys
        geometry.keys.retainAll(keep)
    }

    /** `InkEditSession.lines` on this one record: the picker's own geometry. Null = it is not a line (logged). */
    private fun replay(record: StrokeRecord, brush: BrushPreset?): InkLine? {
        // A picture or dual-tip line replays with its own frozen pictures, exactly as the engine redraws it (Unibrush U7).
        val tips = if (brush != null && BrushAssetPaths.required(brush).isNotEmpty()) try { canvas.lineTips(record, brush, canvas.lineSnapshot.brushAssets[record.brushId] ?: stagedAssets[record.brushId]) }
            catch (e: Exception) { ui.log("Select skips line ${record.id}: ${e.message}"); return null } else null
        val refusal = InkReplay.refusal(record, brush, tips?.sampled, tips?.dual)
        if (refusal != null) {
            ui.log("Select skips line ${record.id}: $refusal")
            return null
        }
        return try {
            // DRG-c: a fill line draws no dabs; it is picked by its shape (a tap inside it selects it).
            if (brush?.engine == cc.joycreator.joybrush.core.brush.ENGINE_FILL)
                return cc.joycreator.joybrush.core.vector.FillInkLine.of(record)
                    ?: run { ui.log("Select skips line ${record.id}: its fill has no shape"); null }
            InkEditSession(listOf(record), record.id).lines({ tips?.sampled }, { tips?.dual }) { brush }.singleOrNull()
                ?: run { ui.log("Select skips line ${record.id}: it draws no dabs"); null }
        } catch (e: Exception) {
            ui.log("Select skips line ${record.id}: ${e.message}")
            null
        }
    }

    // ── what is there now: the snapshot with the edits still in flight on top ──

    private class Pending(val edit: LineEdit, val epoch: Int)

    private val pending = ArrayList<Pending>()
    private var editsVersion = 0

    private fun planeOf(a: LineAddress) = LinePlane(a.layerId, a.celId)

    override fun activeLinesRefusal(): String? = canvas.activeLinesRefusal()
    override fun activeLinePlane(): LinePlane? = canvas.activeLinePlanes().firstOrNull()
    override fun linePlaneAt(docX: Float, docY: Float): LinePlane? = canvas.linePlaneAt(docX, docY)

    /** The drawing the in-flight edits were made against; a new one (an open) drops them (v1.2 H10). */
    private var pendingEpoch = canvas.lineEditEpoch

    private fun dropPendingIfReloaded() {
        if (pendingEpoch == canvas.lineEditEpoch) return
        pendingEpoch = canvas.lineEditEpoch
        homes.clear()
        if (pending.isNotEmpty()) { pending.clear(); editsVersion++ }
    }

    private fun effective(plane: LinePlane): List<StrokeRecord> {
        dropPendingIfReloaded()
        val base = canvas.lineSnapshot.lines(plane)
        if (pending.isEmpty()) return base
        val list = base.toMutableList()
        for (p in pending) when (val edit = p.edit) {
            is LineEdit.Replace -> {
                val after = edit.after.filter { planeOf(it.address) == plane }.associateBy { it.address.recordId }
                if (after.isNotEmpty()) for (i in list.indices) after[list[i].id]?.let { list[i] = it.record.copy(seq = list[i].seq) }
                if (edit.left.isNotEmpty()) list.removeAll { plane.address(it.id) in edit.left }
                list.putOnTop(edit.arrived, plane)
            }
            is LineEdit.Add -> list.putOnTop(edit.records, plane)
            // A baked line leaves the lines (it stays as pixels), exactly like a delete as far as Select can see.
            is LineEdit.Split -> {
                for (a in edit.after) if (planeOf(a.address) == plane) {
                    val i = list.indexOfFirst { it.id == a.address.recordId }
                    if (i >= 0) list[i] = a.record.copy(seq = list[i].seq)
                }
                val gone = edit.removed.filter { planeOf(it) == plane }.map { it.recordId }.toSet()
                if (gone.isNotEmpty()) list.removeAll { it.id in gone }
                // Cut lines: the engine's own plan, so the pieces carry the names and order the engine gives them (the
                // pixel slabs it also moves are not lines, so Select's order is the same without them).
                val cuts = edit.cuts.filter { planeOf(it.address) == plane }
                if (cuts.isNotEmpty() && cuts.all { c -> list.any { it.id == c.address.recordId } }) {
                    val plan = cc.joycreator.joybrush.androidkit.lines.LineCutPlan.plan(list, emptyList(), cuts)
                    for (i in list.indices) {
                        val moved = plan.moves[list[i].seq]
                        list[i] = plan.first[list[i].id]?.copy(seq = moved ?: list[i].seq) ?: if (moved != null) list[i].copy(seq = moved) else list[i]
                    }
                    list += plan.extra
                    list.sortBy { it.seq }
                }
            }
            is LineEdit.Delete, is LineEdit.Bake -> {
                val ids = if (edit is LineEdit.Delete) edit.ids else (edit as LineEdit.Bake).ids
                val gone = ids.filter { planeOf(it) == plane }.map { it.recordId }.toSet()
                if (gone.isNotEmpty()) list.removeAll { it.id in gone }
            }
        }
        return list
    }

    /** The engine puts a new line on top: one past the highest seq in its plane. */
    private fun MutableList<StrokeRecord>.putOnTop(records: List<AddressedStroke>, plane: LinePlane) {
        if (records.none { planeOf(it.address) == plane }) return
        val taken = mapTo(HashSet()) { it.id }
        var top = maxOfOrNull { it.seq } ?: 0L
        for (a in records) if (planeOf(a.address) == plane && taken.add(a.address.recordId)) this += a.record.copy(seq = ++top)
    }

    // ── FRM-out: a line lives on every side of a frame's edge where it shows ──

    /** Each line that ever changed sides: all the addresses it has had. Undo brings an earlier one back. */
    private val homes = HashMap<LineAddress, Set<LineAddress>>()

    override fun whereNow(ids: Set<LineAddress>): Set<LineAddress> {
        dropPendingIfReloaded()
        if (homes.isEmpty() || ids.none { it in homes }) return ids
        val now = visibleLines().associate { it.address to it.record }
        val out = LinkedHashSet<LineAddress>()
        for (id in ids) {
            val here = now[id]
            val others = homes[id].orEmpty().filter { it != id && it in now }
            if (here != null || others.isEmpty()) out += id
            // Its other half; or, when it is gone from here, wherever it went.
            out += if (here == null) others else others.filter { o -> here.groupId != null && now[o]?.copy(id = here.id, seq = here.seq) == here }
        }
        return out
    }

    private fun remember(moved: Map<LineAddress, List<LineAddress>>) {
        for ((from, to) in moved) {
            if (to == listOf(from)) continue
            val all = LinkedHashSet<LineAddress>()
            for (a in to + from) all += homes[a] ?: setOf(a)
            for (a in all) homes[a] = all
        }
    }

    /** [records] on the sides that show them; null = this drawing has no frames, or none of them changes sides. */
    private fun settled(records: List<AddressedStroke>, asNew: Boolean): cc.joycreator.joybrush.core.select.LineHomes.Settled? {
        val plans = canvas.paintPlans()
        if (records.none { plans[it.address.layerId]?.frames.orEmpty().isNotEmpty() }) return null
        val allowed = (canvas.activeLinePlanes() + canvas.visibleLinePlanes()).toSet()
        val before = if (asNew) emptyMap() else find(records.map { it.address })
        val handed = records.mapTo(HashSet()) { it.address }
        // Every group with a line that is not handed in, read once.
        val others by lazy { allowed.flatMapTo(HashSet<String>()) { p -> effective(p).mapNotNull { r -> r.groupId.takeIf { p.address(r.id) !in handed } } } }
        val s = cc.joycreator.joybrush.core.select.LineHomes.settle(records, asNew = asNew,
            cels = cels@{ a ->
                val plan = plans[a.address.layerId]?.takeIf { it.frames.isNotEmpty() } ?: return@cels null
                // A new colour or lock leaves a line where it is, on whichever side.
                if (before[a.address]?.let { sameShape(it, a.record) } == true) return@cels null
                val ink = geometryFor(GeometryKey(a.record, brushFor(a.record.brushId))) ?: return@cels null
                cc.joycreator.joybrush.core.select.LineHomes.celsOf(ink, plan).filter { LinePlane(a.address.layerId, it) in allowed }
            },
            there = { layer, cel -> effective(LinePlane(layer, cel)).mapTo(HashSet()) { it.id } },
            companions = { it in others },
            newId = ::newLineId)
        return s.takeIf { it.left.isNotEmpty() || it.arrived.isNotEmpty() }
    }

    private fun sameShape(a: StrokeRecord, b: StrokeRecord) = a.brushId == b.brushId && a.widthScale == b.widthScale &&
        a.washFrame == b.washFrame && a.laneFrame == b.laneFrame && a.samples == b.samples

    /**
     * The lines at [addresses] as they are now; one that is gone is not in the answer. Each plane is read ONCE: reading it
     * per line made a page of a thousand lines stand still for seconds on its second move.
     */
    private fun find(addresses: Collection<LineAddress>): Map<LineAddress, StrokeRecord> {
        val out = HashMap<LineAddress, StrokeRecord>()
        for ((plane, wanted) in addresses.groupBy { planeOf(it) }) {
            val now = effective(plane).associateBy { it.id }
            for (a in wanted) now[a.recordId]?.let { out[a] = it }
        }
        return out
    }

    private fun allHere(addresses: Collection<LineAddress>): Boolean = find(addresses).let { now -> addresses.all { it in now } }

    private fun brushFor(id: String): BrushPreset? = canvas.lineSnapshot.brush(id) ?: staged[id]

    override fun brushPreset(brushId: String): BrushPreset? = brushFor(brushId)

    override fun importBrush(preset: BrushPreset): String? = bringIn(preset, null)

    override fun importBrush(preset: BrushPreset, pictures: FrozenBrushPngs): String? = bringIn(preset, pictures)

    private fun bringIn(preset: BrushPreset, pictures: FrozenBrushPngs?): String? = try {
        freezeBrush(preset, pictures)
    } catch (e: Exception) {
        ui.say("That line's brush can't be brought into this drawing.")
        null
    }

    // ── brushes a re-brush introduces ──

    /** Frozen copies made for a re-brush that the engine's snapshot does not hold yet, by id. */
    private val staged = LinkedHashMap<String, BrushPreset>()
    /** The staged copies' pictures (brushes that draw from pictures), riding with the same edit. */
    private val stagedAssets = LinkedHashMap<String, FrozenBrushPngs>()

    /** Paste preparation is local. A failed preparation must not retain its imported definitions. */
    internal fun <T> prepareWithBrushStaging(build: () -> T?): T? {
        val before = staged.keys.toHashSet()
        var ready = false
        try {
            return build().also { ready = it != null }
        } finally {
            if (!ready) { staged.keys.retainAll(before); stagedAssets.keys.retainAll(before) }
        }
    }

    /**
     * Freezes the library brush [preset] into the drawing (an identical copy already there is reused) and returns the id a
     * record names it by. The copy rides along on whichever edit first uses it. Throws `BrushException` for a brush that
     * cannot be frozen. [pictures]: what it stamps, when it comes from another drawing and not from the library.
     */
    fun freezeBrush(preset: BrushPreset, pictures: FrozenBrushPngs? = null): String {
        pruneStaged()
        val known = canvas.lineSnapshot.brushes + staged
        // A brush that draws from pictures freezes them too, so its lines save, reopen and redraw (Unibrush U7). Any brush is
        // checked beside the drawing's own and THEIR pictures: without those a drawing with one picture brush took no other.
        val pngs = if (BrushAssetPaths.required(preset).isEmpty()) FrozenBrushPngs.empty()
            else pictures ?: canvas.brushPngs(preset) ?: throw BrushException("${preset.name}'s pictures are not available here")
        val result = FrozenBrushRegistry.freezeWithAssets(known, canvas.lineSnapshot.brushAssets + stagedAssets, preset, pngs, newBrushId)
        val added = result.newEntries
        for ((id, p) in added) staged[id] = p
        for ((id, a) in result.assets) if (id in added) stagedAssets[id] = a
        return result.id
    }

    /** The brush a record names, for the row's brush icon. */
    fun brushOf(brushId: String): BrushPreset? = brushFor(brushId)

    private fun pruneStaged() {
        staged.keys.removeAll(canvas.lineSnapshot.brushes.keys)
        stagedAssets.keys.removeAll(canvas.lineSnapshot.brushAssets.keys)
    }

    /** The staged copies these records name that the snapshot lacks: they travel with the edit. */
    private fun brushesFor(records: List<StrokeRecord>): Map<String, BrushPreset> {
        val held = canvas.lineSnapshot.brushes
        val out = LinkedHashMap<String, BrushPreset>()
        for (r in records) if (r.brushId !in held) staged[r.brushId]?.let { out[r.brushId] = it }
        return out
    }

    /** The staged pictures these records' brushes need that the snapshot lacks. */
    private fun assetsFor(records: List<StrokeRecord>): Map<String, FrozenBrushPngs> {
        val held = canvas.lineSnapshot.brushAssets
        val out = LinkedHashMap<String, FrozenBrushPngs>()
        for (r in records) if (r.brushId !in held) stagedAssets[r.brushId]?.let { out[r.brushId] = it }
        return out
    }

    // ── writing ──

    /** A fresh line name (Duplicate). */
    fun newLineId(): String = randomId("ln")

    override fun replaceLines(after: List<AddressedStroke>): Boolean {
        if (after.isEmpty()) return false
        if (after.map { it.address }.toSet().size != after.size) return refuse("Those lines can't be changed together.")
        if (!allHere(after.map { it.address })) return refuse(GONE)
        checkDrawable(after)?.let { return refuse(it) }
        val s = settled(after, asNew = false)
        val ok = submit(LineEdit.Replace(s?.stay ?: after, brushesFor(after.map { it.record }), assetsFor(after.map { it.record }),
            s?.left.orEmpty(), s?.arrived.orEmpty()))
        if (ok && s != null) remember(s.homes)
        return ok
    }

    override fun addLines(records: List<AddressedStroke>): Boolean = addLines(records, null)

    override fun addLinesReplacingPaint(records: List<AddressedStroke>, erase: cc.joycreator.joybrush.core.select.SelectionMask): Boolean =
        addLines(records, erase)

    private fun addLines(records: List<AddressedStroke>, erase: cc.joycreator.joybrush.core.select.SelectionMask?): Boolean {
        if (records.isEmpty()) return false
        if (records.map { it.address }.toSet().size != records.size) return refuse("Those lines can't be added together.")
        val planes = canvas.activeLinePlanes() + canvas.visibleLinePlanes()
        if (records.map { planeOf(it.address) }.distinct().any { it !in planes }) return refuse("That layer can't take lines right now.")
        if (find(records.map { it.address }).isNotEmpty()) return refuse("A line with that name is already there.")
        checkDrawable(records)?.let { return refuse(it) }
        // A copy put beside a line at a frame's edge is seen too.
        val s = settled(records, asNew = true)
        val ok = submit(LineEdit.Add(if (s == null) records else s.stay + s.arrived, brushesFor(records.map { it.record }),
            assetsFor(records.map { it.record }), erase))
        if (ok && s != null) remember(s.homes)
        return ok
    }

    override fun eraseParts(shortened: List<AddressedStroke>, removed: Set<LineAddress>,
                            cuts: List<cc.joycreator.joybrush.androidkit.lines.LineCutPlan.Cut>): Boolean {
        if (shortened.isEmpty() && removed.isEmpty() && cuts.isEmpty()) return false
        val all = shortened.map { it.address } + removed + cuts.map { it.address }
        if (all.toSet().size != all.size) return refuse("Those lines can't be changed together.")
        if (!allHere(all)) return refuse(GONE)
        if (cuts.any { it.pieces.size < 2 || it.pieces[0].id != it.address.recordId }) return refuse("Those lines can't be changed together.")
        checkDrawable(shortened + cuts.flatMap { c -> c.pieces.map { AddressedStroke(c.address.copy(recordId = it.id), it) } })?.let { return refuse(it) }
        return submit(LineEdit.Split(shortened, removed.toSet(), cuts))
    }

    /** One cel that shows everywhere: an animation's layer would need to be told which frame. */
    private fun wholePlane(layerId: String): LinePlane? =
        if (canvas.paintPlans()[layerId]?.frames.orEmpty().isNotEmpty()) null
        else canvas.visibleLinePlanes().filter { it.layerId == layerId }.singleOrNull()

    override fun layersForLines(): List<Pair<String, String>> =
        canvas.lineLayers().filter { wholePlane(it) != null }.map { it to (canvas.layerName(it) ?: it) }

    override fun moveLines(ids: Set<LineAddress>, layerId: String): Set<LineAddress>? {
        val plane = wholePlane(layerId)?.takeIf { layerId in canvas.lineLayers() } ?: run { refuse("That layer can't take lines right now."); return null }
        // Drawing order over all the layers they come from, bottom to top.
        val from = visibleLines().filter { it.address in ids && it.layerId != layerId }
        if (from.isEmpty()) return null
        if (ids.any { a -> a.layerId != layerId && from.none { it.address == a } }) { refuse(GONE); return null }
        if (from.any { it.locked }) { refuse("Unlock the lines first."); return null }
        val taken = effective(plane).mapTo(HashSet()) { it.id }
        val moved = LinkedHashMap<LineAddress, List<LineAddress>>()
        val arrived = from.map { l ->
            var id = l.id
            while (!taken.add(id)) id = newLineId()
            val to = plane.address(id)
            moved[l.address] = listOf(to)
            AddressedStroke(to, l.record.copy(id = id))
        }
        checkDrawable(arrived)?.let { refuse(it); return null }
        val records = arrived.map { it.record }
        if (!submit(LineEdit.Replace(emptyList(), brushesFor(records), assetsFor(records), moved.keys.toSet(), arrived))) return null
        remember(moved)
        canvas.selectLayer(layerId)
        return ids.filterTo(LinkedHashSet()) { it.layerId == layerId } + arrived.map { it.address }
    }

    override fun deleteLines(ids: Set<LineAddress>): Boolean {
        if (ids.isEmpty()) return false
        if (!allHere(ids)) return refuse(GONE)
        return submit(LineEdit.Delete(ids.toSet()))
    }

    /** A sentence when one of [records] would not draw (no brush, or a replay that refuses); null = all do. */
    private fun checkDrawable(records: List<AddressedStroke>): String? {
        for (a in records) {
            val record = a.record
            if (record.capturedPhysicalSource != null) return "Lines placed from a capture can't be edited yet."
            val brush = brushFor(record.brushId) ?: return "This line's brush is missing from the drawing."
            if (geometryFor(GeometryKey(record, brush)) == null) return "That change would leave a line its brush can't draw."
        }
        return null
    }

    private fun refuse(why: String): Boolean {
        ui.say(why)
        return false
    }

    /** Sends [edit] and shows it at once. False only when the canvas answered before returning, with no. */
    private fun submit(edit: LineEdit): Boolean {
        dropPendingIfReloaded()
        val entry = Pending(edit, canvas.lineEditEpoch)
        pending += entry
        editsVersion++
        var returned = false
        var early: LineEditResult? = null
        canvas.submitLineEdit(edit) { result ->
            if (returned) {
                answered(entry, result)
            } else {
                early = result
            }
        }
        returned = true
        val result = early ?: return true
        if (entry.epoch != canvas.lineEditEpoch) { dropPendingIfReloaded(); return false }
        pending.remove(entry)
        editsVersion++
        if (result.ok) return true
        return refuse(result.message ?: DID_NOT_HAPPEN)
    }

    /** The engine's answer, on the UI thread: the edit drops off the lists (the snapshot holds it now, if it happened). */
    private fun answered(entry: Pending, result: LineEditResult) {
        dropPendingIfReloaded()
        if (entry.epoch != canvas.lineEditEpoch) return
        pending.remove(entry)
        editsVersion++
        pruneStaged()
        if (!result.ok) {
            val why = result.message ?: DID_NOT_HAPPEN
            ui.say(why)
            ui.editRefused(why)
        }
        canvas.redraw()
        ui.overlaysChanged()
    }

    /** True while an edit is on its way to the engine. */
    val editing: Boolean get() { dropPendingIfReloaded(); return pending.isNotEmpty() }

    // ── live drag (v1.1) ──

    override fun liftLines(ids: Set<LineAddress>): LiftedLines? {
        if (ids.isEmpty() || !allHere(ids)) return null
        if (!canvas.beginLineLift(ids)) return null
        return HostLift(ids.toSet()).also { activeLift = it; colourBase = null }
    }

    private inner class HostLift(var ids: Set<LineAddress>) : LiftedLines {
        private var live = true
        private var released = false
        override fun setTransform(h: Homography) { if (live) canvas.setLineLiftTransform(h.m) }
        override fun preview(records: List<AddressedStroke>) {
            if (!live) return
            if (records.any { it.address !in ids }) { ui.say("Only the chosen lines can be previewed."); return }
            canvas.previewLineLift(records)
        }
        override fun commit(after: List<AddressedStroke>): Boolean {
            if (released) return false
            // Put the lines back, apply the edit as ONE step, then lift the result at identity (all queued in order on GL).
            // A lift that could not be taken again only costs the live preview: the next change still goes in, and tries again.
            if (live) canvas.endLineLift()
            val ok = replaceLines(after)
            ids = whereNow(after.map { it.address }.toSet())
            live = canvas.beginLineLift(ids)
            if (live) activeLift = this else if (activeLift === this) activeLift = null
            return ok
        }
        override fun release() {
            if (released) return
            released = true
            if (live) canvas.endLineLift()
            live = false
            if (activeLift === this) activeLift = null
            colourBase = null
        }
    }

    override fun bakeLines(ids: Set<LineAddress>): Boolean {
        if (ids.isEmpty()) return false
        if (!allHere(ids)) return refuse(GONE)
        return submit(LineEdit.Bake(ids.toSet()))
    }

    override fun paintAt(docX: Float, docY: Float, done: (cc.joycreator.joybrush.core.select.PaintHit?) -> Unit) = canvas.paintAt(docX, docY, done)

    override fun pageBox() = canvas.pageBox()
    override fun paintLike(docX: Float, docY: Float, reach: Float, done: (List<cc.joycreator.joybrush.core.shape.Pt>?, String?) -> Unit) =
        canvas.paintLike(docX, docY, reach, done)

    override fun takePaint(hit: cc.joycreator.joybrush.core.select.PaintHit): Boolean {
        val from = canvas.activeLayerId()
        if (hit.layerId == from) return true
        canvas.pickPaintLayer(hit.layerId)
        if (canvas.activeLayerId() != hit.layerId) return false
        paintLayerPicked(from, hit.layerId)
        return true
    }

    override fun isBackdrop(hit: cc.joycreator.joybrush.core.select.PaintHit): Boolean = hit.layerId == canvas.activeLayerId() ||
        canvas.page().let { (w, h) -> cc.joycreator.joybrush.core.select.PaintExtent.coversPage(hit.box, w, h) }

    /** The paint lifted now (Copy reads it). */
    var activePaint: cc.joycreator.joybrush.androidkit.select.HeldPaint? = null
        private set

    override fun liftPixels(mask: SelectionMask, keepSource: Boolean): LiftedPixels? =
        take { no -> canvas.liftPaint(mask, keepSource, ::paintLayerPicked, no) }

    override fun liftPixelsEverywhere(mask: SelectionMask, keepSource: Boolean): LiftedPixels? =
        take { no -> canvas.liftPaintEverywhere(mask, keepSource, no) }

    private fun take(ask: ((String) -> Unit) -> cc.joycreator.joybrush.androidkit.select.HeldPaint?): LiftedPixels? {
        var said = false
        lifting = true
        val lift = try { ask { why -> paintRefused(why); said = true } } finally { lifting = false }
        if (lift == null || said) { if (!said) ui.say(PAINT_CANT); activePaint = null; return null }
        activePaint = lift
        return lift
    }
    private var lifting = false

    /**
     * EVD-m: the loop found its paint on another layer, which is now in the hand. Said with the layer's name, and one tap
     * goes back to the layer that was in the hand (that ends the selection, as choosing any layer does).
     */
    private fun paintLayerPicked(from: String, to: String) {
        val toName = canvas.layerName(to) ?: return
        val fromName = canvas.layerName(from) ?: return
        ui.say(PaintLayerWords.picked(toName), PaintLayerWords.back(fromName)) { canvas.selectLayer(from) }
    }

    /**
     * The paint could not be lifted or changed after all: say why and, when it comes later (the GL thread's answer), let the
     * screen drop the selection. An answer inside [liftPixels] itself is that call's null instead (no re-entry into the tool).
     */
    private fun paintRefused(why: String) {
        activePaint = null
        // For the phone benches (SelectPaintBench): the words a person saw, in the log. Plain JVM tests have no Log.
        try { android.util.Log.i("JoyBrushSelect", "paint refused: $why") } catch (_: RuntimeException) {}
        ui.say(why)
        if (!lifting) ui.editRefused(why)
    }

    /** W1-P037 Text look…: [clip] in the lifted paint's place as ONE step; the new lift (now the active one), or null. */
    fun replacePaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): cc.joycreator.joybrush.androidkit.select.HeldPaint? =
        activePaint?.replaceWith(clip)?.also { activePaint = it }

    /** G9 Copy: the lifted paint, as it is now, onto [PaintClipboard]; [done] = it was copied. */
    fun copyPaint(done: (Boolean) -> Unit) {
        val lift = activePaint ?: run { done(false); return }
        lift.copy { clip ->
            if (clip == null) { done(false); return@copy }
            PaintClipboard.put(clip, PaintClipboard.place(canvas.lineEditEpoch, lift.layerId))
            done(true)
        }
    }

    /**
     * G9 Paste: the copied paint onto the active layer, at its own place moved by [h] (ONE step); null = refused.
     * [from] is the clipboard's paint unless a caller brings its own (JB-TEXT: lettering from TextLab).
     */
    fun pastePaint(h: Homography, from: cc.joycreator.joybrush.androidkit.select.PaintClip? = PaintClipboard.clip):
        cc.joycreator.joybrush.androidkit.select.PaintLift? {
        val clip = from ?: return null
        var said = false
        val lift = canvas.pastePaint(clip, h) { why -> paintRefused(why); said = true }
        if (lift == null || said) { if (!said) ui.say(PAINT_CANT); return null }
        activePaint = lift
        return lift
    }

    fun activeLayerId(): String = canvas.activeLayerId()
    fun pasteLook(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, moves: List<Homography>, from: Int, ours: Boolean, onLayer: String,
                  done: (cc.joycreator.joybrush.androidkit.select.PasteLook.Answer) -> Unit) = canvas.pasteLook(clip, moves, from, ours, onLayer, done)

    /** SEL-c (H4): the paint selection; the canvas keeps a brush stroke that lands inside it inside it. */
    override var paintClip: SelectionMask? = null
        set(value) { field = value; canvas.setPaintClip(value) }

    /** SEL-d (G7): the canvas fades the rest toward the paper; a paint selection keeps [paintClip], lines draw on top. */
    override fun dimRest(alpha: Float) { if (alpha != dimmed) { dimmed = alpha; canvas.setDimRest(alpha) } }
    private var dimmed = 0f

    /** EVD-c: the active layer's painted tiles as one rectangle (document px), on the UI thread; null = no paint. */
    fun paintBounds(done: (cc.joycreator.joybrush.core.doc.RectPx?) -> Unit) = canvas.activePaintBounds(done)

    override val canAdjustColour: Boolean get() = activeLift != null || activePaint != null

    override fun adjustColour(hueDeg: Float, saturation: Float, brightness: Float, done: Boolean) =
        adjust(SelectionColourAdjust(hueDeg, saturation, brightness), done)

    override fun adjust(adj: SelectionColourAdjust, done: Boolean) {
        // EVD-c / GOTO-b: paint (a picture, a whole layer's paint) shifts as lines do: live on the GPU, ONE step on release.
        activePaint?.let { paint ->
            val neutral = adj.isNeutral
            if (!done) paint.previewAdjust(adj, on = !neutral)
            else { paint.previewAdjust(SelectionColourAdjust.NEUTRAL, on = false); if (!neutral) paint.adjust(adj) }
            canvas.redraw()
            return
        }
        val lift = activeLift ?: return
        val before = colourBase ?: find(lift.ids).let { now -> lift.ids.mapNotNull { a -> now[a]?.let { AddressedStroke(a, it) } } }.also { colourBase = it }
        if (before.isEmpty()) { colourBase = null; return }
        val after = before.map { entry ->
            entry.copy(record = entry.record.copy(colorArgb = adj.argb(entry.record.colorArgb)))
        }
        lift.preview(after)
        canvas.redraw()
        if (done) {
            colourBase = null
            if (after != before) lift.commit(after) else lift.preview(before)
        }
    }


    override fun penButtonTap(screenX: Float, screenY: Float) = ui.penButtonTap(screenX, screenY)

    override fun toast(text: String, action: String?, onAction: (() -> Unit)?) = ui.say(text, action, onAction)

    override fun invalidate() {
        canvas.redraw()
        ui.overlaysChanged()
    }

    companion object {
        const val GONE = "Those lines changed. Tap again to choose."
        const val DID_NOT_HAPPEN = "Those lines could not be changed."
        const val PAINT_CANT = "That paint can't be moved here."

        fun randomId(prefix: String): String =
            prefix + "-" + java.lang.Long.toHexString(java.util.UUID.randomUUID().mostSignificantBits and 0xFFFFFFFFFFFFL)
    }
}

/** EVD-m: what a person reads when a paint loop picks another layer, and its way back. */
internal object PaintLayerWords {
    fun picked(layer: String) = "Picked the paint on \u201c$layer\u201d. That layer is in your hand now."
    fun back(layer: String) = "Back to \u201c$layer\u201d"
}
