package cc.joycreator.joybrush.android.select

import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LineEditResult
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.lines.LineSnapshot
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.TipSpec
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.lines.LineCopyPayload
import cc.joycreator.joybrush.androidkit.lines.LineCopyRequest
import cc.joycreator.joybrush.androidkit.lines.LineCopyResult
import cc.joycreator.joybrush.core.stroke.AddressedStroke

/** Shared by the Select-host tests: a stand-in canvas and screen, and a few frozen lines. */
internal val planeP = LinePlane("L", null)
internal val planeQ = LinePlane("L", "cel-2")

internal fun testBrush(id: String, name: String = "Ink", engine: String = "stamp") = BrushPreset(
    id = id, name = name, engine = engine, size = Param(6f),
    tip = TipSpec(corner = 2f, hardness = Param(1f)), spacing = 0.04f, accumulate = "wash",
)

internal val frozenInk = testBrush("lb-1")

/** Obtain the same engine-issued metadata payload as production Copy; never forge an unbounded UI Boolean. */
internal fun canonicalCopyPayload(records: List<StrokeRecord>, brushes: Map<String, BrushPreset> = mapOf("lb-1" to frozenInk),
                                  pictures: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()): LineCopyPayload {
    val engine = GlPaintEngine()
    seedCanonicalLines(engine, mapOf(planeP to records), brushes, pictures)
    val snapshot = engine.lineSnapshot()
    val request = checkNotNull(LineCopyRequest.capture(snapshot, records.map { AddressedStroke(planeP.address(it.id), it) }, Long.MAX_VALUE))
    val result = engine.prepareLineCopy(request, Long.MAX_VALUE)
    check(result is LineCopyResult.Ready) { "Canonical copy fixture refused: $result" }
    return result.payload
}

internal fun seedCanonicalLines(engine: GlPaintEngine, planes: Map<LinePlane, List<StrokeRecord>>,
                                brushes: Map<String, BrushPreset> = mapOf("lb-1" to frozenInk),
                                pictures: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()) {
    planes.keys.map { it.layerId }.distinct().forEach { if (it !in engine.layerIds()) engine.addLayer(it) }
    val native = GlPaintEngine::class.java.getDeclaredField("nativeLines").also { it.isAccessible = true }.get(engine)
    native.javaClass.getDeclaredMethod("addBrushes", Map::class.java, Map::class.java).also { it.isAccessible = true }.invoke(native, brushes, pictures)
    val put = native.javaClass.getDeclaredMethod("put", LinePlane::class.java, String::class.java,
        StrokeRecord::class.java, Set::class.java).also { it.isAccessible = true }
    planes.forEach { (plane, records) -> records.forEach { put.invoke(native, plane, it.id, it, emptySet<Long>()) } }
}

/** A flat line of 20 samples, 2 px apart, from ([x0], [y]). */
internal fun lineRecord(id: String, seq: Long, x0: Float = 10f, y: Float = 10f, brushId: String = "lb-1") = StrokeRecord(
    id = id, brushId = brushId, seed = 7L, smoothing = 0f, screenPerDoc = 1f,
    samples = List(20) { i -> PenSample(x = x0 + i * 2f, y = y, timeMs = 1000.0 + 8.0 * i) }, seq = seq,
)

internal fun shifted(r: StrokeRecord, dx: Float): StrokeRecord = r.copy(samples = r.samples.map { it.copy(x = it.x + dx) })

internal class FakeCanvas : HostCanvas {
    var snapshot: LineSnapshot = LineSnapshot.EMPTY
    var active: List<LinePlane> = emptyList()
    var visible: List<LinePlane> = emptyList()
    val submitted = ArrayList<Pair<LineEdit, (LineEditResult) -> Unit>>()
    val previews = ArrayList<List<cc.joycreator.joybrush.core.stroke.AddressedStroke>>()
    /** When set, the canvas answers inside submitLineEdit, as it does for "Lift the pen". */
    var answerAtOnce: LineEditResult? = null
    var redraws = 0
    var epoch = 0
    var supportsLineLift = false
    /** The frozen pictures a picture-tip line replays with; null = not available here. */
    var tips: cc.joycreator.joybrush.core.brush.StampTipResources? = null
    /** As the canvas does: no pictures, no tips. */
    override fun lineTips(record: StrokeRecord, brush: BrushPreset, pictures: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?) = tips.takeIf { pictures != null }

    override val lineSnapshot: LineSnapshot get() = snapshot
    override val lineEditEpoch: Int get() = epoch
    override fun activeLinePlanes(): List<LinePlane> = active
    override fun visibleLinePlanes(): List<LinePlane> = visible
    var plans: Map<String, cc.joycreator.joybrush.core.doc.RegionPaintPlan> = emptyMap()
    override fun paintPlans() = plans
    override fun submitLineEdit(edit: LineEdit, done: (LineEditResult) -> Unit) {
        submitted += edit to done
        answerAtOnce?.let(done)
    }
    override fun redraw() { redraws++ }
    /** SEL-c: the paint selection the canvas was handed. */
    var clip: cc.joycreator.joybrush.core.select.SelectionMask? = null
    override fun setPaintClip(mask: cc.joycreator.joybrush.core.select.SelectionMask?) { clip = mask }
    /** SEL-d: every dim the canvas was asked for, in order. */
    val dims = ArrayList<Float>()
    override fun setDimRest(alpha: Float) { dims += alpha }
    override fun beginLineLift(ids: Set<cc.joycreator.joybrush.core.stroke.LineAddress>): Boolean = supportsLineLift
    override fun previewLineLift(records: List<cc.joycreator.joybrush.core.stroke.AddressedStroke>) { previews += records.toList() }

    /** The engine answers the [n]th edit sent. */
    fun answer(n: Int, result: LineEditResult) = submitted[n].second(result)

    /** G9: one in-memory paint layer, worked at once (no GL thread). */
    val paint = FakePaintGl()
    /** EVD-m: the layers a paint loop tries, in order (the canvas's [cc.joycreator.joybrush.core.select.PaintLayerPick]). */
    var paintLayers = listOf("L")
    /** EVD-m: the layer in the hand, and every one brought into it. */
    var activePaintLayer = "L"
    val layersSelected = ArrayList<String>()
    override fun liftPaint(mask: cc.joycreator.joybrush.core.select.SelectionMask, keepSource: Boolean,
                           picked: ((from: String, to: String) -> Unit)?, refused: (String) -> Unit) =
        cc.joycreator.joybrush.androidkit.select.PaintLift.lift(paint, paintLayers, mask, keepSource, { to ->
            val from = activePaintLayer; activePaintLayer = to; picked?.invoke(from, to)
        }, refused)
    override fun liftPaintEverywhere(mask: cc.joycreator.joybrush.core.select.SelectionMask, keepSource: Boolean, refused: (String) -> Unit) =
        cc.joycreator.joybrush.androidkit.select.PaintLifts.lift(paint, paintLayers, activePaintLayer, mask, keepSource, refused)
    override fun layerName(id: String): String? = "Layer $id"
    var layersForLines: List<String> = emptyList()
    override fun lineLayers() = layersForLines
    /** Why the layer in the hand gives no lines (locked, hidden); null = it does. */
    var linesRefusal: String? = null
    override fun activeLinesRefusal() = linesRefusal
    override fun selectLayer(id: String) { activePaintLayer = id; layersSelected += id }
    override fun pastePaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, h: cc.joycreator.joybrush.core.select.Homography,
                            refused: (String) -> Unit) = cc.joycreator.joybrush.androidkit.select.PaintLift.paste(paint, activePaintLayer, clip, h, refused)
    override fun activeLayerId(): String = activePaintLayer
    override fun pasteLook(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, moves: List<cc.joycreator.joybrush.core.select.Homography>, from: Int,
                           ours: Boolean, onLayer: String, done: (cc.joycreator.joybrush.androidkit.select.PasteLook.Answer) -> Unit) =
        cc.joycreator.joybrush.androidkit.select.PasteLook.Answer(
            cc.joycreator.joybrush.androidkit.select.PasteLook.step(clip, moves, from, ours) { paint.readTile(onLayer, it) }, null)
            .let { answer -> val held = looks; if (held != null) held += { done(answer) } else done(answer) }
    /** Not null: a paste's question is answered only when the test says so. */
    var looks: MutableList<() -> Unit>? = null
}

/** A paint layer of premultiplied tiles for the paint-lift tests; each write is one undo step. */
internal class FakePaintGl : cc.joycreator.joybrush.androidkit.select.PaintLiftGl {
    val tiles = HashMap<Long, ByteArray>()
    var steps = 0
    var lifted = false
    var transform: DoubleArray? = null
    var refuseWith: String? = null
    private var top: Any? = null
    /** Something else (a stroke, an undo) changed the drawing. */
    fun somethingElseChanged() { top = Any() }
    override fun onGl(block: () -> Unit) = block()
    /** Something the person does while the canvas is working on its answer. */
    var duringNextPost: (() -> Unit)? = null
    override fun post(block: () -> Unit) { duringNextPost?.let { duringNextPost = null; it() }; block() }
    /** EVD-m: other paint layers by id ("L" is [tiles]). */
    val layers = HashMap<String, HashMap<Long, ByteArray>>()
    private fun of(layerId: String): HashMap<Long, ByteArray> = if (layerId == "L") tiles else layers.getOrPut(layerId) { HashMap() }
    override fun readTile(layerId: String, key: Long): ByteArray? = of(layerId)[key]?.copyOf()
    override fun refusal(layerId: String, keys: Collection<Long>): String? = refuseWith
    override fun beginLift(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>,
                           items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems?) { lifted = true; transform = null }
    override fun setLiftTransform(rowMajor: DoubleArray?) { transform = rowMajor }
    override fun endLift() { lifted = false; liftedLayers.clear() }
    /** DAY-8: the layers whose paint is in the hand, bottom to top. */
    val liftedLayers = ArrayList<String>()
    override fun beginLiftToo(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>,
                              items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems?) { check(lifted); liftedLayers += layerId }
    override fun mergeNewest(count: Int) { steps -= count - 1; top = Any() }
    override fun writeMove(layerId: String, changes: Map<Long, ByteArray?>,
                           items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems?): Int {
        if (changes.isEmpty()) return 0   // the engine writes nothing and makes no step
        val tiles = of(layerId)
        for ((k, v) in changes) if (v == null) tiles.remove(k) else tiles[k] = v.copyOf()
        steps++; top = Any()
        return changes.size
    }
    override fun writeFill(layerId: String, mask: cc.joycreator.joybrush.core.select.SelectionMask, argb: Int,
                           mode: cc.joycreator.joybrush.core.fill.MaskPaintMode): Boolean {
        val units = cc.joycreator.joybrush.core.fill.MaskPaint.units(mask, argb, 1f)
        if (units.isEmpty()) return false
        for ((k, v) in units) tiles[k] = v.copyOf()
        steps++; top = Any()
        return true
    }
    override fun historyTop(): Any? = top
    override fun historyChanged() {}
    /** The words of layer L, kept in the paint's own step. */
    var text: cc.joycreator.joybrush.core.text.TextRecipe? = null
    override fun words(layerId: String) = text.takeIf { layerId == "L" }
    override fun tileKeys(layerId: String): Collection<Long> = of(layerId).keys.toList()
    override fun keepWords(layerId: String, words: cc.joycreator.joybrush.core.text.TextRecipe) { text = words; top = Any() }

    /** Paints an opaque [argb] rectangle (no undo step: the drawing as it was). */
    fun rect(x0: Int, y0: Int, w: Int, h: Int, argb: Int, layerId: String = "L") {
        val tiles = of(layerId)
        val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
        for (y in y0 until y0 + h) for (x in x0 until x0 + w) {
            val t = tiles.getOrPut(cc.joycreator.joybrush.core.paint.Tiles.key(Math.floorDiv(x, s), Math.floorDiv(y, s))) { ByteArray(s * s * 4) }
            val i = ((Math.floorMod(y, s)) * s + Math.floorMod(x, s)) * 4
            t[i] = (argb shr 16 and 255).toByte(); t[i + 1] = (argb shr 8 and 255).toByte(); t[i + 2] = (argb and 255).toByte(); t[i + 3] = (argb ushr 24).toByte()
        }
    }

    /** Alpha at a document pixel. */
    fun alphaAt(x: Int, y: Int, layerId: String = "L"): Int {
        val tiles = of(layerId)
        val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
        val t = tiles[cc.joycreator.joybrush.core.paint.Tiles.key(Math.floorDiv(x, s), Math.floorDiv(y, s))] ?: return 0
        return t[(Math.floorMod(y, s) * s + Math.floorMod(x, s)) * 4 + 3].toInt() and 255
    }
}

internal class FakeUi : HostUi {
    val notes = ArrayList<String>()
    val logs = ArrayList<String>()
    val penTaps = ArrayList<Pair<Float, Float>>()
    val refusals = ArrayList<String>()
    var overlays = 0
    /** What a test wants done when the engine refuses an edit it accepted (the screen's re-read). */
    var onRefused: (String) -> Unit = {}

    /** The last note's button, if it had one: its words and what a tap on it does. */
    var lastAction: Pair<String, () -> Unit>? = null
    override fun say(text: String, action: String?, onAction: (() -> Unit)?) {
        notes += text
        lastAction = if (action != null && onAction != null) action to onAction else null
    }
    override fun penButtonTap(x: Float, y: Float) { penTaps += x to y }
    override fun overlaysChanged() { overlays++ }
    override fun editRefused(message: String) { refusals += message; onRefused(message) }
    override fun log(note: String) { logs += note }
}

/** A host over a canvas holding lines a and b on plane P (seq 1, 2) and c on plane Q (seq 1); P is active, P and Q visible. */
internal class Rig(
    planes: Map<LinePlane, List<StrokeRecord>> = mapOf(
        planeP to listOf(lineRecord("a", 1, y = 10f), lineRecord("b", 2, y = 30f)),
        planeQ to listOf(lineRecord("c", 1, y = 50f)),
    ),
    brushes: Map<String, BrushPreset> = mapOf("lb-1" to frozenInk),
) {
    val canvas = FakeCanvas().also {
        it.snapshot = LineSnapshot(1L, planes, brushes)
        it.active = listOf(planeP)
        it.visible = listOf(planeP, planeQ)
    }
    val ui = FakeUi()
    val host = CanvasSelectionHost(canvas, ui) { "lb-new" }

    /** The engine published [planes] as its next snapshot. */
    fun publish(planes: Map<LinePlane, List<StrokeRecord>>, brushes: Map<String, BrushPreset> = canvas.snapshot.brushes) {
        canvas.snapshot = LineSnapshot(canvas.snapshot.revision + 1, planes, brushes)
    }
}
