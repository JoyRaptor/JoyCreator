package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import android.opengl.EGL14
import android.os.SystemClock
import cc.joycreator.joybrush.core.brush.WatercolourSpec
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.VERSION_CONTACT
import cc.joycreator.joybrush.core.brush.ENGINE_WATERCOLOUR
import cc.joycreator.joybrush.core.brush.watercolourRuntime
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.stroke.CaptureDomain
import cc.joycreator.joybrush.core.stroke.CapturedPaintDomains
import cc.joycreator.joybrush.core.stroke.CapturedPhysicalSource
import cc.joycreator.joybrush.core.vector.InkReplay
import cc.joycreator.joybrush.core.vector.RecordedCel
import cc.joycreator.joybrush.core.vector.RecordedEdits
import cc.joycreator.joybrush.core.vector.CelComposer
import cc.joycreator.joybrush.core.stroke.LineAddress
import cc.joycreator.joybrush.androidkit.gl.lines.RecordedScene
import cc.joycreator.joybrush.androidkit.gl.lines.BoardItemFlatten
import cc.joycreator.joybrush.androidkit.gl.lines.LineBake
import cc.joycreator.joybrush.androidkit.gl.lines.LineCutMoves
import cc.joycreator.joybrush.androidkit.gl.lines.LineCommit
import cc.joycreator.joybrush.androidkit.gl.lines.LineEditBudget
import cc.joycreator.joybrush.androidkit.gl.lines.LineTileClip
import cc.joycreator.joybrush.androidkit.gl.lines.FillLine
import cc.joycreator.joybrush.androidkit.gl.lines.LineItems
import cc.joycreator.joybrush.androidkit.gl.lines.PaintItemsMove
import cc.joycreator.joybrush.androidkit.gl.lines.PreparedLinePlaneCopy
import cc.joycreator.joybrush.androidkit.layers.MergeDownPlan
import cc.joycreator.joybrush.androidkit.gl.lines.NativeLines
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.lines.LineSnapshot
import cc.joycreator.joybrush.androidkit.lines.LineCopyBudget
import cc.joycreator.joybrush.androidkit.lines.LineCopyItem
import cc.joycreator.joybrush.androidkit.lines.LineCopyPayload
import cc.joycreator.joybrush.androidkit.lines.LineCopyProof
import cc.joycreator.joybrush.androidkit.lines.LineCopyRequest
import cc.joycreator.joybrush.androidkit.lines.LineCopyResult
import cc.joycreator.joybrush.androidkit.gl.lines.NativeBaseTransferProof
import cc.joycreator.joybrush.androidkit.gl.lines.PromotedBaseProjection
import cc.joycreator.joybrush.androidkit.gl.watercolour.WatercolourPass
import cc.joycreator.joybrush.androidkit.gl.watercolour.GlWatercolourLineRenderer
import cc.joycreator.joybrush.androidkit.gl.media.GlUniformSink
import cc.joycreator.joybrush.androidkit.gl.media.MediaLineSlabs
import cc.joycreator.joybrush.androidkit.gl.media.mediaTrace
import cc.joycreator.joybrush.androidkit.io.PaperResources
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.ColdRecordedLoadPlan
import cc.joycreator.joybrush.androidkit.io.RecordedSnapshot
import cc.joycreator.joybrush.core.doc.*
import cc.joycreator.joybrush.core.fill.MaskPaint
import cc.joycreator.joybrush.core.paper.PaperState
import cc.joycreator.joybrush.core.paper.ResolvedPaper
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.brush.SmudgeCarried
import cc.joycreator.joybrush.core.brush.SmudgeStroke
import cc.joycreator.joybrush.core.brush.TileReader
import cc.joycreator.joybrush.core.brush.PeriodicTiles
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.grain.GrainMath
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import cc.joycreator.joybrush.core.paint.Thumbnails
import cc.joycreator.joybrush.core.render.LayerMask
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.DabTravel
import cc.joycreator.joybrush.core.brush.PaperResponse
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.paint.TipShape
import cc.joycreator.joybrush.core.paint.TuftMath
import cc.joycreator.joybrush.core.paint.TuftShading
import cc.joycreator.joybrush.core.paint.TuftStamp
import cc.joycreator.joybrush.core.paint.UndoLog
import cc.joycreator.joybrush.core.media.HalfFloat
import cc.joycreator.joybrush.core.media.MediaRoom
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.media.WetSheetMath
import cc.joycreator.joybrush.core.layers.LayerBudget
import cc.joycreator.joybrush.core.sprite.SpriteGridMath
import cc.joycreator.joybrush.core.render.MAX_REGION_PX
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.IdentityHashMap
import java.util.UUID

/** Layer thumbnails are drawn this many times bigger, then box-averaged down (JB-2.04). */
private const val THUMB_SUPERSAMPLE = 4
/** ATL-g C3: the wet sheet's ground averages a cell's footprint (jb_tile.frag JB_BOX) when a cell is wider than this many document px. */
private const val GROUND_BOX_FROM = 1.25f

/** Internal engine adoption evidence; not a View, Working or recovery installation receipt. */
internal data class ColdRecordedLoadReceipt(
    val nativeTiles: Int, val maskTiles: Int, val mediaTiles: Int,
    val sourceSlabs: Int, val savedLooks: Int, val recordedPlanes: Int,
    val unresolvedLinePlanes: Int,
    val linePreparationCalls: Long = 0L, val compositionCalls: Long = 0L,
)

/** Immutable, bounded scene identity for asynchronous Sprite pictures. No graphics state is captured. */
internal class SpritePreviewRequest(
    private val document: JbDocument,
    boardId: String,
    cells: List<Int>,
    val width: Int,
    val height: Int,
    private val revision: Long,
) {
    val board = document.boards.firstOrNull { it.id == boardId }
        ?: throw IllegalArgumentException("No such Sprite board")
    val bounds: Map<Int, RectPx>
    init {
        require(board.kind == BoardKind.SPRITE) { "Cell previews require a Sprite board" }
        require(cells.size <= 16) { "Request only the visible Sprite cells" }
        require(width in 1..256 && height in 1..256) { "Sprite preview dimensions are out of range" }
        bounds = cells.distinct().associateWith { SpriteGridMath.cellRect(board, it) }
    }
    // Includes neighboring animation cursors/ownership, not only the Sprite rectangle.
    fun matches(current: JbDocument?, currentRevision: Long): Boolean =
        document == current && revision == currentRevision
}

internal data class TranslatedTileSlice(
    val sourceKey: Long, val destinationKey: Long,
    val source: RegionTileRect, val destination: RegionTileRect,
)

/** Subdivide at BOTH grids; a translated cell need not have the same tile-local origin. */
internal object RegionTransferTiles {
    fun slices(source: RectPx, destination: RectPx): Sequence<TranslatedTileSlice> = sequence {
        checkRects(source, destination)
        var y = 0
        while (y < source.h) {
            val sy = source.y + y; val dy = destination.y + y
            val sourceY = Math.floorMod(sy, Tiles.SIZE); val destinationY = Math.floorMod(dy, Tiles.SIZE)
            val height = minOf(source.h - y, Tiles.SIZE - sourceY, Tiles.SIZE - destinationY)
            var x = 0
            while (x < source.w) {
                val sx = source.x + x; val dx = destination.x + x
                val sourceX = Math.floorMod(sx, Tiles.SIZE); val destinationX = Math.floorMod(dx, Tiles.SIZE)
                val width = minOf(source.w - x, Tiles.SIZE - sourceX, Tiles.SIZE - destinationX)
                yield(TranslatedTileSlice(
                    Tiles.key(Math.floorDiv(sx, Tiles.SIZE), Math.floorDiv(sy, Tiles.SIZE)),
                    Tiles.key(Math.floorDiv(dx, Tiles.SIZE), Math.floorDiv(dy, Tiles.SIZE)),
                    RegionTileRect(sourceX, sourceY, width, height),
                    RegionTileRect(destinationX, destinationY, width, height),
                ))
                x += width
            }
            y += height
        }
    }

    /** Visit only rectangles containing existing or staged tiles, never every empty grid cell.
     * Overlapping source/destination candidates can repeat a slice: each reads the same original
     * source and replaces the same pixels, so repetitions do not blend or change the result. */
    fun sparseSlices(source: RectPx, destination: RectPx, sourceKeys: Sequence<Long>, destinationKeys: Sequence<Long>): Sequence<TranslatedTileSlice> = sequence {
        checkRects(source, destination)
        fun translated(rect: RectPx, from: RectPx, to: RectPx) = RectPx(
            (rect.x.toLong() - from.x + to.x).toInt(), (rect.y.toLong() - from.y + to.y).toInt(), rect.w, rect.h)
        for (key in sourceKeys) {
            val rect = intersectTile(source, key) ?: continue
            yieldAll(slices(rect, translated(rect, source, destination)))
        }
        for (key in destinationKeys) {
            val rect = intersectTile(destination, key) ?: continue
            yieldAll(slices(translated(rect, destination, source), rect))
        }
    }

    private fun intersectTile(rect: RectPx, key: Long): RectPx? {
        val ox = Tiles.tx(key).toLong() * Tiles.SIZE; val oy = Tiles.ty(key).toLong() * Tiles.SIZE
        val x = maxOf(rect.x.toLong(), ox); val y = maxOf(rect.y.toLong(), oy)
        val right = minOf(rect.x.toLong() + rect.w, ox + Tiles.SIZE)
        val bottom = minOf(rect.y.toLong() + rect.h, oy + Tiles.SIZE)
        return if (right <= x || bottom <= y) null else RectPx(x.toInt(), y.toInt(), (right - x).toInt(), (bottom - y).toInt())
    }

    private fun checkRects(source: RectPx, destination: RectPx) {
        require(source.w > 0 && source.h > 0 && source.w == destination.w && source.h == destination.h) {
            "Transferred rectangles must have the same positive size"
        }
        for (r in listOf(source, destination)) {
            require(r.x.toLong() + r.w <= Int.MAX_VALUE && r.y.toLong() + r.h <= Int.MAX_VALUE) {
                "Transferred pixels are outside addressable canvas coordinates"
            }
        }
    }
}

/** A layer id with this on the end names its MASK's tile store (JB-2.23): strokes, tiles, undo and thumbnails all take it. */
const val MASK_SUFFIX = "#mask"

/** Said when a merged shade could not stay a live multiply or screen above the lines under it. */
internal const val BAKED_SHADE = "The picture is as it was. If you move a line under the merged part, its shade stays where it is."

fun maskStoreId(layerId: String): String = layerId + MASK_SUFFIX

/** Refusal of a media write past [GlPaintEngine.mediaBudgetBytes]: [message] is the sentence to show. */
class MediaRoomException(message: String) : RuntimeException(message)

/**
 * The graphics driver had no memory for a texture (its storage failed, or it came back unusable). Never the artist's to read:
 * the canvas ends the stroke keeping what it painted, frees what it can, and works in a smaller atlas afterwards
 * ([cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas.graphicsFull]).
 */
class GraphicsMemoryException(message: String) : IllegalStateException(message)

/** What [GlPaintEngine.writableMediaTiles] calls a layer's RGBA8 look, which keeps the layer's own id. */
const val MEDIA_LOOK = "look"

/** A payload's agreed look where the tile has no look at all (GL never names a texture 0). */
private const val NO_LOOK = 0

/**
 * Most tile dabs a live stroke pass queues before it flushes them to the GPU (DRG-e GPU load, GlPaintEngine.drawDabBuckets).
 * On the Note 9 passes of 1,106 and 1,824 tile dabs of a 300 px soft airbrush went through; one of 13,646 was followed by a
 * failed GPU submit. 1,024 keeps a pass under the size seen to work; a fast pen pass of a normal brush stays one submit.
 */
private const val SUBMIT_TILE_DABS = 1024

/**
 * The two rates of a smudge stroke (JB-1.06): how fast the ONE carried colour takes on the canvas ([pickup]) and the brush's
 * own colour ([load]), both 0..1. How hard a dab presses is the dab's own flow. See `core/brush/Smudge.kt` for the rule.
 */
class SmudgeParams(val pickup: Float, val load: Float, val texturePickup: Float = 0f, val paint: Boolean = false)

/**
 * The GPU painting engine (JB-0.07). GL THREAD ONLY — every method must be called on the thread that
 * owns the GL context (e.g. via GLSurfaceView.queueEvent).
 *
 * - Layers are sparse maps of 256×256 RGBA8 **premultiplied** tiles (textures). The canvas has no edge.
 * - A stroke paints into a sparse set of single-channel stroke-buffer tiles (R16F where the GPU can
 *   render to it — every OpenGL ES 3.2 device, including the Note 9 — else R8). Dabs are instanced
 *   quads blended with fixed-function (ONE, ONE_MINUS_SRC_ALPHA): no read-back, batched per tile.
 * - Commit is COPY-ON-WRITE: each touched tile is rendered into a NEW texture; the old texture
 *   becomes the undo snapshot ([UndoLog]) — undo costs no copying.
 * - While a stroke is in progress the screen shows it through the same commit maths (preview), so
 *   what you see while drawing is exactly what lands on pen-up.
 *
 * The maths is identical to the CPU reference `RefCanvas` in the core, and the shaders are the shared
 * files in joybrush/shaders.
 */
class GlPaintEngine(
    private val shaders: ShaderLibrary = ShaderLibrary(),
    undoBudgetBytes: Long = 192L shl 20,
    private val grains: GrainTextures = GrainTextures(),
) {
    private val size = Tiles.SIZE
    private val boardSnapshotAllowanceBytes = undoBudgetBytes.coerceAtLeast(0L)
    // GL-thread only. Reuse staging storage while a large snapshot fills its output arrays.
    private val tileReadback by lazy { ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder()) }
    // The same for a paint store tile ([readMediaTile], [writeMediaTile]): its full floats in native memory and as an array.
    // Made new for every tile, a save of 31 oil tiles left 124 MB of garbage behind it (2026-11-13). GL thread only.
    private val mediaStaging by lazy { ByteBuffer.allocateDirect(size * size * 4 * 4).order(ByteOrder.nativeOrder()) }
    private val mediaFloats by lazy { FloatArray(size * size * 4) }
    /** Bench only: false makes both new for every tile, as before, so the bytes of the two ways can be compared. */
    var reuseMediaStaging = true

    private lateinit var dabProg: GlProgram
    private lateinit var commitProg: GlProgram
    private var recordedComposeProg: GlProgram? = null
    private lateinit var tileProg: GlProgram
    private lateinit var smudgeProg: GlProgram
    private lateinit var tuftProg: GlProgram
    /** Compiled the first time a blended stack is drawn, not at [init]: see [drawComposited]. */
    private var compositeProg: GlProgram? = null
    /** Merging a blend mode without changing the picture; made on the first such merge. */
    private var mergeProg: GlProgram? = null

    /**
     * Why the composite shader could not be built on this GPU, or null. While it is set, [draw] takes the
     * fixed-function path for every stack (layers then all composite as NORMAL) rather than the engine failing
     * to start; the diagnostics panel's Blend check reports it in words.
     */
    var compositeError: String? = null
        private set

    private var dabVao = 0
    private var tileVao = 0
    private var smudgeVao = 0
    private var tuftVao = 0
    private var quadVbo = 0
    private var unitVbo = 0
    private var instanceVbo = 0
    private var fbo = 0

    private val answerDot = java.nio.ByteBuffer.allocateDirect(4)
    private val graphicsAnswer = GraphicsAnswer { red ->
        val tex = IntArray(1); GLES30.glGenTextures(1, tex, 0)
        if (tex[0] == 0) 0 else {
            val bound = IntArray(1); GLES30.glGetIntegerv(GLES30.GL_TEXTURE_BINDING_2D, bound, 0)
            val scissor = GLES30.glIsEnabled(GLES30.GL_SCISSOR_TEST)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo); attach(tex[0])
            if (scissor) GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glColorMask(true, true, true, true)
            GLES30.glClearColor(red / 255f, 0f, 0f, 1f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            answerDot.clear(); answerDot.putInt(0, 0)
            GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, answerDot)
            val read = if (GLES30.glIsTexture(tex[0])) answerDot.get(0).toInt() and 0xff else 0
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            if (scissor) GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, bound[0])
            GLES30.glDeleteTextures(1, tex, 0)
            read
        }
    }

    /** GL thread: false once the context has gone silent ([GraphicsAnswer]); nothing read from it then is the drawing. */
    fun graphicsAnswers(): Boolean = graphicsAnswer.answers()
    private var readFbo = 0
    private var copyFbo = 0
    private var clearTex = 0

    /** 1x1 opaque white: a mask tile that was never painted (full coverage), and "no mask" in the composite shader. */
    private var whiteTex = 0

    // GL-thread owner; the UI keeps its own independent CPU resolver.
    private val stampTipResolver = StampTipResolver()
    private val sampledMasks = SampledMaskTextures(AndroidSampleMaskGl(), { physicalContextEpoch })
    private var sampledBinding: SampledAtlasBinding? = null
    private val dualMasks = DualMaskTextures(AndroidSampleMaskGl(), { physicalContextEpoch })
    private var dualBinding: DualMaskBinding? = null

    private fun resolveRecordedTips(preset: BrushPreset,
        pngs: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?, seed: Long) =
        stampTipResolver.resolve(preset, pngs, seed)

    /** A line brush's tip pictures: the recorded scene's while one is bound, else the live lines' own (Unibrush U5). */
    private fun publishedBrushPngs(id: String): cc.joycreator.joybrush.core.brush.FrozenBrushPngs? =
        (publishedPaint?.recorded ?: recordedScene?.snapshotState())?.brushAssets?.get(id) ?: nativeLines.asset(id)

    private fun endStampTipMasks() {
        val atlas = sampledBinding
        val dual = dualBinding
        sampledBinding = null; dualBinding = null
        // Drop live decoded sources and the seed-specific bake before retiring their GL names.
        if (look.sampledSet != null || look.tip.sampled != null || look.tip.dual != null || look.dualBinding != null) {
            val previous = look
            look = StampPass.StrokeLook(previous.tip.copy(sampled = null, dual = null), previous.grain,
                previous.tipGrainTex, previous.paperGrainTex, previous.surface, previous.paperScale,
                previous.paperResponse, previous.paperInfluence, previous.tilePaperRect,
                previous.fluidTexture, previous.baseColor)
        }
        var failure: Throwable? = null
        fun cleanup(action: () -> kotlin.Unit) {
            try { action() } catch (error: Throwable) {
                val first = failure
                if (first == null) failure = error else if (first !== error) first.addSuppressed(error)
            }
        }
        if (atlas != null) cleanup { sampledMasks.end(atlas) }
        if (dual != null) cleanup { dualMasks.end(dual) }
        failure?.let { throw it }
    }

    /** Conservative stamp resources; mutable tile bytes remain a separate budget family. */
    internal fun heldSampledResourceBytes(): Pair<Long, Long> =
        (stampTipResolver.heldMaskBytes() + (look.sampledSet?.let { set ->
            (0 until set.size).sumOf { set.mask(it).width.toLong() * set.mask(it).height }
        } ?: 0L) + (look.tip.dual?.let { it.width.toLong() * it.height } ?: 0L)) to
        ((sampledBinding?.let { it.width.toLong() * it.height } ?: 0L) +
            // Include a failed-retirement name after end/cancel too. Charging the placeholder
            // at a full mask is conservative and keeps this owner inventory authoritative.
            dualMasks.heldTextureHandles().size.toLong() * DualMaskTextures.SIDE * DualMaskTextures.SIDE)

    private val paperBackground = PaperBackground(shaders)
    /** DOC-1h: document boards' pages, drawn on the paper under every layer (BoardUnderlays). */
    internal val boardUnderlays = BoardUnderlays()
    private var resolvedPaper: ResolvedPaper? = null
    private var loadedPaper: PaperResources.Loaded? = null
    private var lookTexture: Int? = null
    private var surfaceTexture: Int? = null
    /** The paper's FLUID map (2026-10-06), for wet and impasto engines; bound on unit 2 for brush programs. */
    private var fluidTexture: Int? = null
    val paperWarnings: List<String> get() = loadedPaper?.warnings ?: emptyList()

    private var localDocumentPaper: Paper = Paper()
    @set:JvmName("assignDocumentPaper")
    var documentPaper: Paper
        get() = publishedPaint?.paper ?: localDocumentPaper
        private set(value) { localDocumentPaper = value }

    fun setDocumentPaper(value: Paper) {
        requireLocalPaint()
        documentPaper = value
        setPaper(PaperState.resolve(value, PaperResources.catalogue))
    }

    /** Same undo stream as paint; no tiles or texture ownership involved. */
    fun recordPaperChange(before: Paper, after: Paper) {
        requireLocalPaint()
        checkStrokeEnded("Finish the stroke before closing a paper edit")
        if (before != after) undo.push(UndoLog.Step(emptyList(), paperBefore=before, paperAfter=after))
    }

    /** GL thread: switching paper invalidates only the background, never painted tiles. */
    fun setPaper(p: ResolvedPaper) {
        setPaperWith(p) { requested, previous, loaded -> PaperResources.update(requested, previous, loaded) }
    }

    /** Same adoption/collection path with only CPU decoding supplied separately for host tests. */
    internal fun setPaperWith(p: ResolvedPaper,
        load: (ResolvedPaper, ResolvedPaper?, PaperResources.Loaded?) -> PaperResources.Loaded) {
        requireLocalPaint()
        if (resolvedPaper == p && loadedPaper != null) { collectPaperTextures(); return }
        loadedPaper = load(p, resolvedPaper, loadedPaper)
        resolvedPaper = p
        val effective = loadedPaper!!.paper
        lookTexture = effective.look?.file?.let { grains.textureFor(it, "paper") }
        surfaceTexture = effective.surface?.file?.let { grains.textureFor(it, "paper") }
        fluidTexture = effective.surface?.fluid?.let { grains.textureFor(it, "paper") }
        mediaPaperFor = null; mediaPaperGl = null
        paperBackground.invalidate()
        collectPaperTextures()
    }

    private val paperTextureBorrowers = java.util.IdentityHashMap<Any, () -> Set<Int>>()

    /** A MediaCanvas stays registered across release/recreation; its empty engine borrows nothing. */
    internal fun registerPaperTextureBorrower(owner: Any, borrowed: () -> Set<Int>) {
        paperTextureBorrowers[owner] = borrowed
    }

    private fun strokePaperHandles(value: StampPass.StrokeLook): Set<Int> =
        listOfNotNull(value.tipGrainTex, value.paperGrainTex, value.fluidTexture).filter { it != 0 }.toSet()

    /** Dedicated borrowed inventory: including grains.heldTextureHandles here would defeat eviction. */
    internal fun borrowedPaperTextureHandles(): Set<Int> = buildSet {
        addAll(listOfNotNull(lookTexture, surfaceTexture, fluidTexture))
        addAll(strokePaperHandles(look)); add(tuftPaperTex)
        mediaPaperGl?.let { addAll(it.borrowedTextureHandles()) }
        addAll(wcPass?.borrowedPaperTextureHandles().orEmpty())
        addAll(wcLineRenderer?.borrowedPaperTextureHandles().orEmpty())
        paperTextureBorrowers.values.toList().forEach { addAll(it()) }
        remove(0)
    }

    internal fun collectPaperTextures(additionalBorrowers: Set<Int> = emptySet()): Int = if (forgettingGraphicsContext) 0
        else grains.collectUnusedPaperTextures { borrowedPaperTextureHandles() + additionalBorrowers }

    internal fun paperTextureCacheSnapshot(): PaperTextureCacheSnapshot = grains.paperCacheSnapshot()

    /** The scope closes only after its caller has restored rollback state. Old-context tokens
     * neither protect nor collect names belonging to the replacement physical epoch. */
    internal fun <T> withPinnedPaperTextures(handles: Collection<Int>, retainAtClose: Set<Int> = emptySet(), action: () -> T): T {
        val physical = physicalContextEpoch
        val finalBorrowers = retainAtClose.toSet()
        val pin = grains.pinPaperTextures(handles + finalBorrowers)
        try { return action() } finally {
            pin.close()
            if (physicalContextEpoch == physical && !forgettingGraphicsContext) collectPaperTextures(finalBorrowers)
        }
    }

    private var mediaPaperFor: PaperResources.Loaded? = null
    @Volatile private var mediaPaperGl: cc.joycreator.joybrush.androidkit.gl.media.MediaPaperGl? = null
    /** The paper as the last media stroke read it, for a held shape's quick line; null before the first. Any thread. */
    val mediaPaperStats: cc.joycreator.joybrush.core.media.MediaPaper? get() = mediaPaperGl?.stats

    /**
     * The document paper as the media passes read it (M5.4): the same surface and fluid maps the brushes bind, plus the
     * media statistics (height histogram, tooth, compliance, fluid numbers) from the catalogue. Remade when the paper
     * changes. A smooth paper (no surface) is a flat sheet with a hair of tooth. GL thread.
     */
    fun mediaPaper(): cc.joycreator.joybrush.androidkit.gl.media.MediaPaperGl {
        val loaded = loadedPaper
        mediaPaperGl?.let { if (mediaPaperFor === loaded) return it }
        val p = loaded?.paper
        val surface = p?.surface
        val scale = p?.scale ?: 1f
        val heights = loaded?.surface?.rgba?.let { rgba -> ByteArray(rgba.size / 4) { rgba[it * 4 + 2] } }
        val hist = heights?.let { cc.joycreator.joybrush.core.media.MediaPaper.histogramOf(it) } ?: DoubleArray(256).also { it[255] = 1.0 }
        val stats = cc.joycreator.joybrush.core.media.MediaPaper(hist,
            toothMm = (surface?.toothDepthMm ?: 0.01f).toDouble(), compliance = (surface?.compliance ?: 0.3f).toDouble(),
            sizing = (surface?.sizing ?: 0.5f).toDouble(), absorbency = (surface?.absorbency ?: 0.5f).toDouble(),
            capacity = (surface?.capacity ?: 0.5f).toDouble(), wickSpeed = (surface?.wickSpeed ?: 0.4f).toDouble(),
            heightMeanOverride = surface?.heightMean?.toDouble(),
            // Only a paper that ships a fluid map has a direction to follow (the others read as "no direction").
            anisotropy = if (fluidTexture != null) (surface?.anisotropy ?: 0f).toDouble() else 0.0)
        val fluid = fluidTexture
        val made = cc.joycreator.joybrush.androidkit.gl.media.MediaPaperGl(stats,
            surface = cc.joycreator.joybrush.androidkit.gl.media.Tex(surfaceTexture ?: grains.placeholder),
            texelPx = (surface?.texelPx ?: GrainMath.SURFACE_TEXEL_PX) * scale,
            size = surface?.size?.toFloat() ?: GrainMath.SURFACE_SIZE,
            hexTexels = surface?.hexTexels ?: GrainMath.SURFACE_HEX_TEXELS,
            slopeRange = surface?.slopeRange ?: GrainMath.SURFACE_SLOPE_RANGE,
            rotatable = surface?.rotatable ?: GrainMath.SURFACE_ROTATABLE,
            fluid = cc.joycreator.joybrush.androidkit.gl.media.Tex(fluid ?: grains.placeholder),
            fluidTexelPx = if (fluid != null && surface?.fluid != null) surface.fluidTexelPx * scale else 0f,
            fluidSize = surface?.fluid?.let { grains.sizeFor(it, "paper").toFloat() } ?: 1f,
            fluidHexTexels = surface?.fluidHexTexels ?: 150f)
        mediaPaperFor = loaded
        mediaPaperGl = made
        return made
    }

    /** The paper's colour (opaque ARGB): what a media layer's look is lit against and then removed from. */
    val paperArgb: Int get() = loadedPaper?.paper?.baseArgb ?: 0xFFFFFFFF.toInt()

    fun renderPaper(rect: RectPx): ByteArray = (loadedPaper ?: PaperResources.load(
        ResolvedPaper(null,null,0xFFFFFFFF.toInt(),1f,1f,1f,false))).render(rect)

    private fun drawPaper(w: Int, h: Int, m: FloatArray, fallback: Int, target: Int) {
        if(boardArtOnly || seeThrough) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,target)
            GLES30.glClearColor(0f,0f,0f,0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            return
        }
        val p = loadedPaper?.paper ?: ResolvedPaper(null,null,fallback,1f,1f,1f,false)
        val lookSize = p.look?.file?.let { grains.sizeFor(it,"paper") } ?: 1
        paperBackground.draw(w,h,m,p,lookTexture,surfaceTexture,lookSize,grains.placeholder,tileVao,target)
        boardUnderlays.draw(m,tileVao,target)
    }

    /** The offscreen stack the composite path builds (JB-2.20b); made on first use, dropped on a context loss. */
    internal val compositor = LayerCompositor()
    private val boardCompositor = LayerCompositor()

    private var strokeInternal = GLES30.GL_R8
    private var strokeType = GLES30.GL_UNSIGNED_BYTE

    /** What a smudge stroke's RGBA buffer is made of: half float where the GPU can render to it, else 8 bits. */
    private var smudgeInternal = GLES30.GL_RGBA8
    private var smudgeType = GLES30.GL_UNSIGNED_BYTE

    /** True once [init] has run on the current context. */
    var ready = false
        private set

    /**
     * True when the last [init] found GPU-side state left over from an earlier context — so the
     * pixels are gone and this engine emptied itself instead of carrying the dead texture names
     * into the new context as if they were somebody's drawing (review JB-0.07 F1).
     *
     * A caller that can tell the person ("the drawing was lost, it will have to be opened again")
     * reads this. This class shows nothing on screen: what it guarantees is only that what IS shown
     * is real.
     */
    var lostContent = false
        private set

    /** Which stroke-buffer precision this GPU got (for the diagnostics overlay). */
    val strokeBufferIsHalfFloat: Boolean get() = strokeInternal == GLES30.GL_R16F

    private class Layer(val id: String, val isMask: Boolean = false,
                        val tiles: HashMap<Long, Int> = HashMap(),
                        val ownershipIdentity: Any = Any()) {
        val cels = LinkedHashMap<String, HashMap<Long, Int>>()
        var sharedCel: String? = null
        var plan: RegionPaintPlan? = null
        val projected = HashMap<Long, Int>()
        val moveProjected = HashMap<Pair<String?,Long>, Int>()
        var visibleProjection: Map<Long,Int>? = null
        /**
         * The media payload by store name ([MediaStores.PAYLOAD]): float state and ground, only on tiles a media stroke
         * touched (R51); [tiles] is the look. Address it through [payload], the one place a cel (and later a slab) goes.
         */
        val floats = HashMap<String, HashMap<Long, Int>>()
        /**
         * JB-2.40 slice 3: the payload of each FRAME cel (an animation board's own plane), cel id → store → tile. [floats]
         * stays the shared plane's (the cel [tiles] is), so a layer without frames behaves exactly as before.
         */
        val celFloats = HashMap<String, HashMap<String, HashMap<Long, Int>>>()
        /** Every plane's payload: null = the shared plane ([floats]), else a frame cel id. */
        fun planes(): List<Pair<String?, HashMap<String, HashMap<Long, Int>>>> = listOf<Pair<String?, HashMap<String, HashMap<Long, Int>>>>(null to floats) + celFloats.map { it.key to it.value }
        fun ownedTextures(): Set<Int> = (tiles.values + cels.values.flatMap { it.values } + projected.values + moveProjected.values +
            planes().flatMap { (_, p) -> p.values.flatMap { it.values } }).toSet()
        /** JB-2.23: this layer's mask, a second tile store whose missing tiles are WHITE (full coverage). */
        var mask: Layer? = null
        /** JB-maskselect, of a mask: its missing tiles are BLACK (no coverage) instead ([LayerState.maskHides]). */
        var hides = false
        /** What a new tile of this store starts from: white on a mask that shows where it has none, else empty. */
        val startsWhite: Boolean get() = isMask && !hides
        var clip = false
        var locked = false
        /** GOTO-d: the words this layer's paint was drawn from (null = plain paint). */
        var text: cc.joycreator.joybrush.core.text.TextRecipe? = null
        var name = id
        var opacity = 1f
        var visible = true
        var blend = BlendMode.NORMAL
    }

    /** The active layer an undo or redo last put the stack back to, for a view whose own active layer it removed. */
    private var activeHint: String? = null

    /** The small target thumbnails are rendered into, made on first use (JB-2.04). 0 = none on this context. */
    private var thumbTex = 0
    private var thumbW = 0
    private var thumbH = 0
    /** Reused across a strip batch: do not allocate sixteen supersampled direct buffers. */
    private var boardThumbReadback: ByteBuffer? = null

    private var localLayers = LinkedHashMap<String, Layer>()   // bottom → top
    private val layers: LinkedHashMap<String, Layer> get() = publishedPaint?.nativeLayers ?: localLayers
    private var localGraphicsEpoch = 0L
    private val graphicsEpoch: Long get() = publishedPaint?.graphicsEpoch ?: localGraphicsEpoch
    private var physicalContextEpoch = 0L
    /** Returned renderer outputs stay visible to accounting before Scene publication/adoption. */
    private val recordedWorkingTiles = RecordedWorkingTileLedger(physicalContextEpoch)
    private var recordedWorkingTileBudgetBytes: Long? = null
    /** Caller-owned endpoints held privately by the one currently staging joint publication. */
    private var recordedPendingTileBytes: Map<Int, Long> = emptyMap()
    private var forgettingGraphicsContext = false
    private var resettingJointPaint = false
    private var preparingPlainPromotion = false

    /** Persistent maps change only by replacement while bound; projection caches remain disposable. */
    private class PublishedPaintState(
        val nativeLayers: LinkedHashMap<String, Layer>,
        val agreements: HashMap<Triple<String, String?, Long>, Int>,
        val document: JbDocument?,
        val paper: Paper,
        override val recorded: RecordedScene.State<Int>,
        override val cursor: UndoLog.Cursor<Int>,
        override val graphicsEpoch: Long,
        override val protectedTextures: Set<Int>,
        val coordinator: RecordedScene<Int>,
        override val promotedBases: Set<Pair<String, String?>> = emptySet(),
        override val legacyBaseSteps: Set<UndoLog.Step<Int>> = emptySet(),
        val baseTransferProof: NativeBaseTransferProof? = null,
    ) : RecordedScene.PromotedPublication<Int> {
        override val baseTransferIdentity: Any? get() = baseTransferProof
        override val promotedSharedCels: Map<String, String> = promotedBases.mapNotNull { (id, cel) ->
            if (cel == null) nativeLayers.getValue(id).sharedCel?.let { id to it } else null
        }.toMap()
    }

    private var publishedPaint: PublishedPaintState? = null
    internal val hasJointPaintPublication: Boolean get() = publishedPaint != null

    private fun requireLocalPaint() {
        check(publishedPaint == null && !resettingJointPaint && !preparingPlainPromotion) {
            "This writer needs the joint recorded artwork publisher"
        }
    }
    private var localRecordedScene: RecordedScene<Int>? = null
    private var recordedScene: RecordedScene<Int>?
        get() = publishedPaint?.coordinator ?: localRecordedScene
        private set(value) {
            localRecordedScene = value
            if (value == null) recordedWorkingTileBudgetBytes = null
        }
    /** GL-thread diagnostic attempt counts; used to prove cold acceptance does no source rendering. */
    internal var recordedLinePreparationCalls = 0L
        private set
    internal var recordedCompositionCalls = 0L
        private set
    private val freeLayerTex = ArrayDeque<Int>()
    private val freeStrokeTex = ArrayDeque<Int>()
    private val freeSmudgeTex = ArrayDeque<Int>()
    private val freeFloatTex = ArrayDeque<Int>()
    /** Every RGBA16F media tile name this context made: how undo sizes a texture and which pool it goes back to. */
    private val floatNames = HashSet<Int>()

    val undo = UndoLog<Int>(undoBudgetBytes, sizeOf = { size.toLong() * size * (if (it in floatNames) MediaStores.BYTES_PER_TEXEL else 4) }, release = ::recycleLayerTex)

    // Active stroke.
    private var strokeLayer: Layer? = null
    private var strokePlan: RegionPaintPlan? = null
    /** A completed begin, rather than equal brush/owner values, identifies one live contact. */
    private var liveStrokeIdentity: Any? = null
    private var liveSourceAdmissionTaken = false
    private var localBoardDocument: JbDocument? = null
    @set:JvmName("assignBoardDocument")
    var boardDocument: JbDocument?
        get() {
            val root = publishedPaint
            return if (root == null) localBoardDocument else root.document
        }
        private set(value) { localBoardDocument = value }
    private var framePreviews: Map<String, String> = emptyMap()
    private var clipMovePreview: Pair<String,RectPx>? = null
    private val boardPreview = GlBoardPreview()
    private var boardArtOnly = false
    /** FLD-f: no paper on the screen at all, so what is under the window shows between the paint ([JbCanvasView.seeThrough]). */
    @Volatile var seeThrough = false
    private var boardCropRendering = false
    private var ghostBoardId: String? = null
    var tileBoardId: String? = null
        private set
    private var strokeTileRect: RectPx? = null
    private var onionBoardId: String? = null

    /**
     * The tile rectangle the owner is dragging, shown instead of the board's saved one while the drag lasts
     * (2026-10-11: resize an armed tile live to find the repeat in finished art). Display only: the document,
     * strokes and undo never see it. Set and cleared on the GL thread; null whenever no drag is in flight.
     */
    private var tilePreviewRect: RectPx? = null

    fun setTileBoard(id: String?) {
        requireLocalPaint()
        checkStrokeEnded("Finish the stroke before switching tiling")
        tilePreviewRect=null
        if(id != null) {
            val board=TilePainting.board(requireNotNull(boardDocument),id)
            boardPreview.prepare(board.rect.w,board.rect.h)
        }
        tileBoardId=id
    }
    /**
     * Shows [rect] as the repeating tile of [id] until cleared with null. A rectangle the phone could not
     * preview or paint into is ignored, so a stray proposal can never make [drawDisplay] throw and switch
     * tiling off; the previous preview simply stays. Ignored for a board that is not the armed tile.
     */
    fun setTilePreviewRect(id: String,rect: RectPx?) {
        paintWaitingTileStroke()
        requireLocalPaint()
        if(rect == null || id != tileBoardId || strokeInProgress) { tilePreviewRect=null; return }
        val max=boardPreview.maxSide()
        if(TileLimits.fits(rect) && rect.w <= max && rect.h <= max) tilePreviewRect=rect
    }
    fun setOnionBoard(id: String?) {
        paintWaitingTileStroke()
        requireLocalPaint()
        if(id != null) require(boardDocument?.boards?.any { it.id == id && it.kind == BoardKind.ANIMATION } == true)
        onionBoardId=id
    }
    /** GL-thread snapshot. Playback has no saved cursor and contributes no history step. */
    val previewFrames: Map<String, String> get() = framePreviews.toMap()
    private val strokeTiles = HashMap<Long, Int>()
    private val stampColors = StampColorTargets(size)
    /** A tile-board stroke's dabs and tuft stamps waiting for this frame's one paint pass (TileStrokeBatch). */
    private val tileDabs = TileStrokeBatch<Dab>()
    private val tileTufts = TileStrokeBatch<TuftStamp>()
    /** DRG-e GPU fault: debug-bench breadcrumbs (flush + GL error + a log line) at stroke passes and line-edit batches. */
    internal val tileCheckpoints = TileCheckpoints()
    private var strokePass = 0
    private var colR = 0f; private var colG = 0f; private var colB = 0f
    private var opacity = 1f
    private var accumulate = Accumulate.WASH
    private var blend = StrokeBlend.NORMAL
    /** The stamp draw shared with line rendering (VECTOR_RENDER_DESIGN §8, H1). */
    private val stamp = StampPass(object : StampPass.GrainSource {
        override val placeholder: Int get() = grains.placeholder
        override fun textureFor(asset: String): Int? = grains.textureFor(asset)
        override fun paperSize(asset: String): Int = grains.sizeFor(asset, "paper")
    })
    /** The active stroke's look, frozen at pen-down: tip, resolved grain, paper. The defaults are the old fields' own. */
    private var look = StampPass.StrokeLook(TipShape(), GrainMath.StrokeGrain(GrainMath.GrainUniforms.OFF, GrainMath.GrainUniforms.OFF),
        0, 0, null, 1f, PaperResponse(), 0f, null, null)

    private val strokeTravel = DabTravel()
    private var smudgeInstanceData: FloatBuffer = newFloats(21 * 256)
    private var tuftInstanceData: FloatBuffer = newFloats(TuftStamp.FLOATS * 256)

    /** Set while a tuft stroke is in progress (R9): its whole-stroke shader numbers, and the page's tooth picture. */
    private var tuft: TuftShading? = null
    private var tuftPaperTex = 0

    /** Set while a smudge stroke is in progress: the ONE carried colour, and the layer as it was at pen-down. */
    private var smudge: SmudgeStroke? = null
    /** DRG-d: the path of a smudge stroke over a layer holding editable lines (the lines it touches drop a section at pen-up). */
    private var smudgeTrail: cc.joycreator.joybrush.androidkit.lines.SmudgeTrail? = null
    /** EVD-h: set while a liquify stroke is in progress (the stroke tiles are the pen-down layer read through its warp). */
    private var liquify: LiquifyParams? = null
    private var liquifyPass: LiquifyPass? = null
    /** True when this GPU can keep a liquify field (half-float render targets). */
    val canLiquify: Boolean get() = smudgeInternal == GLES30.GL_RGBA16F
    private var smudgeTexturePickup = 0f
    /** Tile board only: the pen-down layer tiles a smudge has read back, shared by its colours and its periodic pickup cells. */
    private val strokeReads = HashMap<Long, ByteArray?>()
    /** Tile board only: pickup cells holding the REPEATED picture where a cell is not wholly on the board (0 = empty). */
    private val periodicPickup = HashMap<Long, Int>()
    private var smudgePaint = false

    /** True while the stroke buffer holds RGBA carried paint (a smudge) instead of a single coverage channel. */
    private var strokeIsRgba = false
    private var wcPass: WatercolourPass? = null
    // One selected line only; other lines replayed to compose its background cannot evict it.
    private var wcLineRenderer: GlWatercolourLineRenderer? = null
    private var wcLineSelection: Pair<String, String>? = null
    private var wcLineReplay: InkReplay.Replayed? = null
    internal var watercolourLineDepositionCalls = 0L
        private set
    internal var watercolourLineFinishOnlyCalls = 0L
        private set
    private val wcLineCacheTiles = 32
    private fun wcLineCacheReservation(): Long = if (wcLineSelection == null) 0L
        else (wcLineCacheTiles + 1L) * size * size * 8L
    private var wcSpec: WatercolourSpec? = null
    private var wcPrepared = false
    private var wcFading = false
    private var wcFadeStart = 0L
    val watercolourAnimating: Boolean get() = wcFading

    // ── lifecycle ────────────────────────────────────────────────────────────

    /**
     * Creates GL objects. Call once per GL context — and again after a context loss, which is why
     * the first thing it does is forget what the last context held (see [initWith]).
     */
    fun init() = initWith(::createGlObjects)

    /**
     * [init], with the GL calls behind a parameter so the bookkeeping can be tested where there is
     * no context. `create` runs AFTER the loss is absorbed, never before: an object made on the new
     * context must never meet a name the old one minted.
     */
    internal fun initWith(create: () -> Unit) {
        // A failed re-init must not leave a previous context's readiness receipt behind.
        ready = false
        physicalContextEpoch = Math.addExact(physicalContextEpoch, 1L)
        localGraphicsEpoch = Math.addExact(localGraphicsEpoch, 1L)
        lostContent = forgetEverythingFromTheLastContext()
        create()
        ready = true
    }

    private fun createGlObjects() {
        val epoch = physicalContextEpoch
        // Held as Any: a lambda capturing an EGLContext gets a synthetic method typed with it, which breaks reflection
        // over this class on the JVM (no android.jar there). equals() compares the handle either way.
        val context: Any = EGL14.eglGetCurrentContext()
        val scratch = IntArray(1)
        val current = { physicalContextEpoch == epoch && !forgettingGraphicsContext &&
            context != EGL14.EGL_NO_CONTEXT && EGL14.eglGetCurrentContext() == context }
        val owned = GlInitOwnership(current, { kind, name ->
            scratch[0] = name
            when (kind) {
                GlInitOwnership.Kind.PROGRAM -> GLES30.glDeleteProgram(name)
                GlInitOwnership.Kind.SHADER -> GLES30.glDeleteShader(name)
                GlInitOwnership.Kind.BUFFER -> GLES30.glDeleteBuffers(1, scratch, 0)
                GlInitOwnership.Kind.VERTEX_ARRAY -> GLES30.glDeleteVertexArrays(1, scratch, 0)
                GlInitOwnership.Kind.FRAMEBUFFER -> GLES30.glDeleteFramebuffers(1, scratch, 0)
                GlInitOwnership.Kind.TEXTURE -> GLES30.glDeleteTextures(1, scratch, 0)
            }
        }, programs = 5, buffers = 3, vertexArrays = 4, framebuffers = 3, textures = 3)
        // The name is written into its rollback slot BEFORE storage/CPU buffers can fail.
        fun initialTexture(slot: Int): Int {
            GLES30.glGenTextures(1, owned.textureNames, slot)
            val name = owned.textureNames[slot]
            check(name != 0) { "Could not allocate initial texture" }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, name)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            val zero = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
            GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 1, 1,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, zero)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            return name
        }
        try {
        check(current()) { "Engine initialization needs its current context" }
        val version = GLES30.glGetString(GLES30.GL_VERSION) ?: ""
        val ext = GLES30.glGetString(GLES30.GL_EXTENSIONS) ?: ""
        val halfFloatRenderable = version.contains("OpenGL ES 3.2") ||
            ext.contains("GL_EXT_color_buffer_half_float") || ext.contains("GL_EXT_color_buffer_float")
        if (halfFloatRenderable) {
            strokeInternal = GLES30.GL_R16F; strokeType = GLES30.GL_HALF_FLOAT
            smudgeInternal = GLES30.GL_RGBA16F; smudgeType = GLES30.GL_HALF_FLOAT
        }

        dabProg = GlProgram(shaders.source("jb_dab.vert"), shaders.source("jb_dab.frag"), "dab")
        owned.programNames[0] = dabProg.id
        commitProg = GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_commit.frag"), "commit")
        owned.programNames[1] = commitProg.id
        tileProg = GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_tile.frag"), "tile")
        owned.programNames[2] = tileProg.id
        smudgeProg = GlProgram(shaders.source("jb_dab.vert"), shaders.source("jb_smudge_dab.frag"), "smudge")
        owned.programNames[3] = smudgeProg.id
        tuftProg = GlProgram(shaders.source("jb_tuft.vert"), shaders.source("jb_tuft.frag"), "tuft")
        owned.programNames[4] = tuftProg.id

        val ids = owned.bufferNames
        GLES30.glGenBuffers(3, ids, 0)
        check(ids.all { it != 0 }) { "Could not allocate initial buffers" }
        quadVbo = ids[0]; unitVbo = ids[1]; instanceVbo = ids[2]
        upload(quadVbo, floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        upload(unitVbo, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))

        val vaos = owned.vertexArrayNames
        GLES30.glGenVertexArrays(4, vaos, 0)
        check(vaos.all { it != 0 }) { "Could not allocate initial vertex arrays" }
        dabVao = vaos[0]; tileVao = vaos[1]; smudgeVao = vaos[2]; tuftVao = vaos[3]

        GLES30.glBindVertexArray(dabVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, 68, 0)
        GLES30.glVertexAttribDivisor(1, 1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 68, 16)
        GLES30.glVertexAttribDivisor(2, 1)

        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, 68, 24)
        GLES30.glVertexAttribDivisor(4, 1)
        enableContactAttributes(68, 32)

        // The smudge dab: the same quad and the same instance buffer, but 10 floats per dab (the stamp's 6 plus the carried colour).
        GLES30.glBindVertexArray(smudgeVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, 84, 0)
        GLES30.glVertexAttribDivisor(1, 1)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 84, 16)
        GLES30.glVertexAttribDivisor(2, 1)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 84, 24)
        GLES30.glVertexAttribDivisor(3, 1)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, 84, 40)
        GLES30.glVertexAttribDivisor(4, 1)
        enableContactAttributes(84, 48)

        // The tuft footprint (R9): the same quad and instance buffer, four vec4s per footprint (TuftStamp.FLOATS).
        GLES30.glBindVertexArray(tuftVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo)
        for (i in 0 until 4) {
            GLES30.glEnableVertexAttribArray(1 + i)
            GLES30.glVertexAttribPointer(1 + i, 4, GLES30.GL_FLOAT, false, TuftStamp.FLOATS * 4, i * 16)
            GLES30.glVertexAttribDivisor(1 + i, 1)
        }

        GLES30.glBindVertexArray(tileVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, unitVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        val f = owned.framebufferNames
        GLES30.glGenFramebuffers(3, f, 0)
        check(f.all { it != 0 }) { "Could not allocate initial framebuffers" }
        fbo = f[0]; readFbo = f[1]; copyFbo = f[2]

        clearTex = initialTexture(0)
        whiteTex = initialTexture(1)
        val white = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        white.put(byteArrayOf(-1, -1, -1, -1)).rewind()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, whiteTex)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, white)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        sampledMasks.create()
        dualMasks.create()
        try { grains.create() } finally { owned.textureNames[2] = grains.placeholder }
        check(current()) { "Engine context changed during initialization" }
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Engine GL initialization failed" }
        } catch (failure: Throwable) {
            // Only this attempt's preallocated ledgers can delete, gated at every name.
            owned.rollback(failure)
            runCatching { sampledMasks.release() }.exceptionOrNull()?.let(failure::addSuppressed)
            runCatching { dualMasks.release() }.exceptionOrNull()?.let(failure::addSuppressed)
            if (physicalContextEpoch == epoch) {
                grains.forget()
                quadVbo = 0; unitVbo = 0; instanceVbo = 0
                dabVao = 0; tileVao = 0; smudgeVao = 0; tuftVao = 0
                fbo = 0; readFbo = 0; copyFbo = 0; clearTex = 0; whiteTex = 0
            }
            throw failure
        }
    }

    /**
     * Drops every texture name this engine holds, and says whether there was anything to drop. This
     * is [initWith]'s first statement and has to stay it: a texture name only means anything on the
     * context that minted it, and after a loss the old names are free-list numbers the driver will
     * hand to something else — or, once [initWith] has run, names that now belong to the clear tex.
     * That is how a layer's dead texture came to be presented as somebody's painting (JB-0.07 F1).
     *
     * So a loss is not repaired: the pixels cannot come back, and the honest recovery is an EMPTY
     * document, reported through [lostContent], rather than a blank canvas wearing somebody's undo
     * history. Nothing is recycled on this path — a recycled name would be handed straight back out
     * by [newLayerTile] — and the pools are cleared AFTER the stroke and the undo log have released
     * into them, so both end up empty whatever order those releases happen in.
     *
     * The releases themselves delete nothing: the names were minted by the dead context, and this
     * runs before the new context's first `glGen*`, so a pool trimmed here can only be deleting
     * something that does not exist.
     */
    private fun forgetEverythingFromTheLastContext(): Boolean {
        // initWith advanced the physical epoch before any replacement-context allocation.
        recordedWorkingTiles.reset(physicalContextEpoch)
        recordedWorkingTileBudgetBytes = null
        recordedPendingTileBytes = emptyMap()
        // [heldTextureNames] rather than the maps one by one, so "there was something to lose" and
        // "a name is still being held" can never mean different things. `ready` is deliberately NOT
        // in the question: init is also how a second init on a live context is recovered from, and
        // what the caller needs to be told is that the DRAWING did not survive — not that init ran
        // twice. An engine with nothing in it has nothing to announce.
        val had = heldTextureNames() > 0 || undo.canUndo || undo.canRedo || recordedScene?.hasContent == true ||
            lift?.let { it.originals.values.any { texture -> texture != null } || it.lifted.isNotEmpty() } == true
        val alreadyForgetting = forgettingGraphicsContext
        forgettingGraphicsContext = true
        try {
        // Preview names belong to the dead context too. Do NOT endLift here: it would restore
        // old originals into current stores and recycle/delete names the new context can reuse.
        lift = null; liftMatrix = null; liftProg = null; liftMesh = null; liftMeshProg = null; liftHsb = null; liftHsbProg = null; liftMeshVao = 0; liftMeshVbo = 0; liftMeshIbo = 0; overlayProg = null; overlayGrainProg = null; overlayGrainBroken = false
        overlayClipProg = null; overlayGrainClipProg = null; overlayClipTextures.clear(); overlayClipMask = null; mediaClip = null
        outlineProg = null
        dimProg = null; dimKeepTex = 0; dimKeepRect = null; dimKeepStep = 1   // SEL-d: names of the dead context, never deleted
        resetJointPaint(RecordedScene.ResetMode.CONTEXT_LOST)
        recordedScene?.forget(); recordedScene = null
        wcPass?.forget(); wcPass = null; wcSpec = null; wcFading = false; wcPrepared = false
        liquifyPass?.release(alive = false); liquifyPass = null; liquify = null   // EVD-h: names of the dead context
        wcLineRenderer?.forget(); wcLineRenderer = null; wcLineSelection = null; wcLineReplay = null
        // The stroke goes with its buffer, and the layers with their tiles: the stroke was never in
        // a layer, so nothing is released twice and nothing is left pointing at a dead name.
        // Dead stroke names are abandoned, not returned to a pool that can trim/delete them.
        strokeTiles.clear()
        sampledBinding = null; dualBinding = null
        sampledMasks.forget()
        dualMasks.forget()
        stampTipResolver.clear()
        stampColors.abandonContext() // dead names never meet replacement-context deletes
        cancelStroke()
        layers.clear()
        boardDocument = null
        clipMovePreview = null
        framePreviews = emptyMap()
        tweenPreviews.clear()
        tileBoardId=null; tilePreviewRect=null; onionBoardId=null; strokeTileRect=null
        undo.clear()
        nativeLines.clear()   // its base names died with the context
        freeLayerTex.clear()
        freeStrokeTex.clear()
        freeSmudgeTex.clear()
        freeFloatTex.clear(); floatNames.clear(); mediaStroke = null; mediaStrokeHeld.clear()
        // The grain pictures are not the person's drawing, so they do not count as "had" -- but their
        // names are just as dead, and a brush is reloaded from its file on the next stroke.
        grains.forget()
        compositor.forget()
        boardCompositor.forget()
        paperBackground.forget()
        boardUnderlays.forget()
        boardPreview.forget()
        loadedPaper = null; lookTexture = null; surfaceTexture = null; fluidTexture = null
        mediaPaperFor = null; mediaPaperGl = null
        mergeProg = null
        compositeProg = null      // a name from the dead context; the new one compiles on first use
        recordedComposeProg = null
        unmixProg = null
        thumbTex = 0; thumbW = 0; thumbH = 0
        compositeError = null
        return had
        } finally { forgettingGraphicsContext = alreadyForgetting }
    }

    /**
     * How many texture names this engine is holding right now — every layer tile, every stroke-buffer
     * tile and both free pools. It exists so a test can prove a context loss leaves NONE of them
     * behind; it is not a count of GL objects, because the programs, buffers, framebuffer and
     * [clearTex] are the driver's business and [initWith] makes new ones rather than reusing old.
     */
    internal fun heldTextureNames(): Int =
        layers.values.sumOf { it.ownedTextures().size + (it.mask?.ownedTextures()?.size ?: 0) } + strokeTiles.size + stampColors.size + freeLayerTex.size + freeStrokeTex.size + freeSmudgeTex.size + freeFloatTex.size +
            compositor.heldNames() + boardCompositor.heldNames() + (recordedScene?.heldCacheTextures()?.size ?: 0) +
            tweenPreviews.heldTextures

    /** Frees every GL object this engine owns. */
    fun release() {
        check(!resettingJointPaint) { "Finish joint retirement before releasing the drawing" }
        if (!ready) { recordedWorkingTiles.reset(physicalContextEpoch); return }
        resetJointPaint(RecordedScene.ResetMode.SAME_CONTEXT)
        releaseRecordedScene()
        tweenPreviews.clear()
        undo.clear()
        cancelStroke()
        val all = ArrayList<Int>()
        layers.values.forEach { all.addAll(it.ownedTextures()); it.mask?.let { m -> all.addAll(m.ownedTextures()) } }
        all.addAll(nativeLines.textures()); nativeLines.clear()
        all.addAll(freeLayerTex); all.addAll(freeStrokeTex); all.addAll(freeSmudgeTex); all.addAll(freeFloatTex); all.add(clearTex); all.add(whiteTex)
        if (thumbTex != 0) all.add(thumbTex)
        thumbTex = 0; thumbW = 0; thumbH = 0
        GLES30.glDeleteTextures(all.size, all.toIntArray(), 0)
        all.forEach { if (it != 0) recordedWorkingTiles.forget(physicalContextEpoch, it) }
        layers.clear(); freeLayerTex.clear(); freeStrokeTex.clear(); freeSmudgeTex.clear(); freeFloatTex.clear(); floatNames.clear()
        mediaStroke = null; mediaStrokeHeld.clear(); releaseOverlayClip(); mediaClip = null
        GLES30.glDeleteBuffers(3, intArrayOf(quadVbo, unitVbo, instanceVbo), 0)
        GLES30.glDeleteVertexArrays(4, intArrayOf(dabVao, tileVao, smudgeVao, tuftVao), 0)
        GLES30.glDeleteFramebuffers(3, intArrayOf(fbo, readFbo, copyFbo), 0)
        if (tileHasherEpoch == physicalContextEpoch) tileHasher?.release()
        tileHasher = null
        wcPass?.release(); wcPass = null
        wcLineRenderer?.release(); wcLineRenderer = null; wcLineSelection = null; wcLineReplay = null
        var tipRetirementFailure: Throwable? = null
        try { sampledMasks.release() } catch (error: Throwable) { tipRetirementFailure = error }
        try { dualMasks.release() } catch (error: Throwable) {
            val first = tipRetirementFailure
            if (first == null) tipRetirementFailure = error else if (first !== error) first.addSuppressed(error)
        }
        stampTipResolver.clear()
        tipRetirementFailure?.let { throw it }
        grains.release()
        compositor.release()
        boardCompositor.release()
        paperBackground.release()
        boardUnderlays.release()
        dabProg.release(); commitProg.release(); tileProg.release(); smudgeProg.release(); tuftProg.release()
        liquifyPass?.release(); liquifyPass = null
        boardPreview.release()
        compositeProg?.release(); compositeProg = null
        outlineProg?.release(); outlineProg = null
        mergeProg?.release(); mergeProg = null
        recordedComposeProg?.release(); recordedComposeProg = null
        unmixProg?.release(); unmixProg = null
        recordedWorkingTiles.reset(physicalContextEpoch)
        ready = false
    }

    // ── layers ───────────────────────────────────────────────────────────────

    /** Adds an empty layer on top (no-op if it exists). */
    fun addLayer(id: String) {
        paintWaitingTileStroke()
        requireLocalPaint()
        layers.getOrPut(id) { Layer(id) } }

    /** The tile store [id] names: a layer, or with [MASK_SUFFIX] its mask (JB-2.23). Null if it does not exist. */
    private fun storeOf(id: String): Layer? =
        if (id.endsWith(MASK_SUFFIX)) layers[id.removeSuffix(MASK_SUFFIX)]?.mask else layers[id]

    /** [storeOf], creating what is missing: loading and undo put tiles back into stores that may not exist yet. */
    private fun storeOrCreate(id: String): Layer {
        if (!id.endsWith(MASK_SUFFIX)) return layers.getOrPut(id) { Layer(id) }
        val owner = layers.getOrPut(id.removeSuffix(MASK_SUFFIX)) { Layer(id.removeSuffix(MASK_SUFFIX)) }
        return owner.mask ?: Layer(id, isMask = true).also { owner.mask = it }
    }

    /** What a tile the store does not have looks like: transparent for a layer, WHITE for a mask. */
    private fun emptyTexOf(store: Layer): Int = if (store.startsWhite) whiteTex else clearTex

    /** [layer]'s mask at [key] for a pass that reads its R: its tile, what stands for a tile it has not, or null (no mask). */
    private fun maskTexAt(layer: Layer?, key: Long): Int? = layer?.mask?.let { it.tiles[key] ?: emptyTexOf(it) }

    fun setLayerOpacity(id: String, opacity: Float) {
        paintWaitingTileStroke()
        requireLocalPaint()
        layers[id]?.opacity = opacity.coerceIn(0f, 1f) }
    fun setLayerName(id: String, name: String) {
        requireLocalPaint()
        layers[id]?.name = name }
    fun layerName(id: String): String = layers[id]?.name ?: id

    // ── the layer stack (JB-2.04) ────────────────────────────────────────────
    //
    // The screen works out the new stack (core's LayerStack, pure and tested); the engine applies it and records ONE
    // undo step. Every structural change goes through here, so undo can never meet a layer it does not know.

    /**
     * The stack as it is now, bottom to top. [preferredActive] is the view's own brush layer; if it is gone (an undo took
     * it away), the layer the last undo or redo named, else the top one.
     */
    fun stack(preferredActive: String?): LayerStack {
        val list = layers.values.map { LayerState(it.id, it.name, it.opacity, it.visible, it.blend, it.mask != null, it.clip, it.locked, it.text, it.mask?.hides == true) }
        val ids = list.map { it.id }
        val hint = activeHint
        val active = when {
            preferredActive != null && preferredActive in ids -> preferredActive
            hint != null && hint in ids -> hint
            else -> ids.last()
        }
        return LayerStack(list, active)
    }

    /**
     * Makes the engine's layers exactly [target]: order, names, opacity, blend, visibility; creates the ones it lacks and
     * removes the ones it does not list. A layer is only ever removed EMPTY (its tiles belong to an undo step by the time
     * a stack drops it); one that still has tiles is kept on top rather than have its textures freed under the undo
     * log's feet, a visible mistake instead of a crash.
     */
    private fun applyStack(target: LayerStack) {
        val next = LinkedHashMap<String, Layer>()
        for (s in target.layers) {
            val l = layers[s.id] ?: Layer(s.id)
            l.name = s.name; l.opacity = s.opacity; l.visible = s.visible; l.blend = s.blend; l.clip = s.clip; l.locked = s.locked; l.text = s.text
            // A mask appears empty (all white); it only goes when it is empty too, for the same reason a layer does.
            if (s.hasMask && l.mask == null) l.mask = Layer(maskStoreId(s.id), isMask = true)
            l.mask?.hides = s.maskHides
            if (!s.hasMask && l.mask?.tiles?.isEmpty() == true) l.mask = null
            next[s.id] = l
        }
        for ((id, l) in layers) if (id !in next && l.ownedTextures().isNotEmpty()) next[id] = l
        layers.clear()
        layers.putAll(next)
    }

    /** Stack metadata is part of the same history step as its physical cel edits. */
    private fun documentForStack(doc: JbDocument, target: LayerStack,
                                 replacements: Map<String, cc.joycreator.joybrush.core.doc.Layer> = emptyMap()): JbDocument {
        val old = doc.layers.associateBy { it.id }
        val next = target.layers.map { state ->
            val existing = replacements[state.id] ?: old[state.id]
            val base = existing ?: run {
                val shared = UUID.randomUUID().toString()
                val cels = arrayListOf(Cel(shared))
                val regions = doc.boards.filter { it.kind == BoardKind.ANIMATION }.map { board ->
                    val mappings = board.frames.associate { it.id to UUID.randomUUID().toString() }
                    cels.addAll(mappings.values.map { Cel(it) })
                    RegionFrames(board.id, mappings)
                }
                cc.joycreator.joybrush.core.doc.Layer(state.id, state.name, LayerKind.PAINT, locked = state.locked,
                    cels = cels, sharedCelId = shared, regions = regions)
            }
            base.copy(name = state.name, opacity = state.opacity, visible = state.visible,
                blend = state.blend, clip = state.clip, locked = state.locked, text = state.text,
                mask = if (state.hasMask) base.mask ?: Cel(UUID.randomUUID().toString()) else null, maskHides = state.hasMask && state.maskHides)
        }
        return doc.copy(version = DocOps.versionForWords(doc.version, next), layers = next, activeLayerId = target.activeId).also {
            require(DocOps.validate(it).isEmpty()) { "Invalid board layer stack" }
        }
    }

    /**
     * [known] -> [wanted] made on the stack as it is NOW ([LayerStack.replay]). The screen's stack can be one Undo, delete or
     * merge behind when a finger is quick: written over the engine's as it was, that left the drawing's list and the
     * layers unlike each other, and every save after it failed ("Layer metadata is missing", edge hunt 12-22).
     */
    private fun onThisStack(known: LayerStack, wanted: LayerStack): Pair<LayerStack, LayerStack>? =
        if (layers.isEmpty()) known to wanted else stack(known.activeId).replay(known, wanted)

    /** A change to the stack alone (add, move, rename, opacity, blend) as ONE undo step. */
    fun pushStackStep(known: LayerStack, wanted: LayerStack) {
        requireLocalPaint()
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        val (before, after) = onThisStack(known, wanted) ?: return
        val oldDoc = boardDocument
        val next = oldDoc?.let { documentForStack(it, after) }
        applyStack(after)
        next?.let(::setBoardDocument)
        undo.push(UndoLog.Step(emptyList(), before, after, documentBefore = oldDoc, documentAfter = next))
    }

    /**
     * A text layer's words, when they can follow its paint through a move ([keepWords]); null on any other layer, and on
     * one with editable lines (its moves keep their own account of the newest step).
     */
    internal fun wordsThatFollow(layerId: String): cc.joycreator.joybrush.core.text.TextRecipe? =
        layers[layerId]?.text?.takeUnless { nativeLines.hasItemsOnLayer(layerId) }

    /** [layerId]'s words as they stand after the paint write just made, in that write's own undo step. */
    internal fun keepWords(layerId: String, words: cc.joycreator.joybrush.core.text.TextRecipe) {
        val now = stack(layerId)
        val made = undo.undoDepth
        pushStackStep(now, now.withText(layerId, words))
        if (undo.undoDepth > made) undo.mergeNewest(2)
    }

    /** The stack made [target] with NO undo step: loading a drawing. */
    fun setStack(target: LayerStack) {
        paintWaitingTileStroke()
        requireLocalPaint()
        applyStack(target)
        activeHint = target.activeId
    }

    /** Deletes [id] (as [after] says) as ONE undo step: its tiles go into the step, so undo brings the pixels back. */
    fun deleteLayerStep(id: String, known: LayerStack, wanted: LayerStack) {
        requireLocalPaint()
        val (before, after) = onThisStack(known, wanted) ?: return
        settleLift()   // a lifted line's tiles are put back before they move into this step
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        beforeLayerWrite?.invoke(id)
        val layer = layers[id] ?: return
        val oldDoc=boardDocument
        val changes=ArrayList<UndoLog.TileChange<Int>>()
        if(layer.sharedCel==null)layer.tiles.forEach{(k,t)->changes.add(UndoLog.TileChange(id,k,t,null))}
        else layer.cels.forEach{(cel,store)->store.forEach{(k,t)->changes.add(UndoLog.TileChange(id,k,t,null,cel))}}
        layer.tiles.clear();layer.cels.values.forEach{it.clear()};invalidateProjection(layer)
        // A media layer's float state goes with its look, every plane, into the same step.
        for ((plane, p) in layer.planes()) p.forEach { (store, tiles) -> tiles.forEach { (k, t) -> changes.add(UndoLog.TileChange(MediaStores.id(id, store), k, t, null, plane)) } }
        layer.floats.clear(); layer.celFloats.clear()
        forgetAgreements(id)
        // The mask goes with its layer, into the same step, so one undo brings both back.
        layer.mask?.let { m ->
            m.tiles.forEach { (k, tex) -> changes.add(UndoLog.TileChange(m.id, k, tex, null)) }
            m.tiles.clear()
        }
        // Its editable lines, bases and slabs go too, in the same step (v1.2 H4): a deleted layer never leaves a dead plane
        // behind for a save to write, and one undo brings them back with the pixels.
        var items = LineItems.Changes.NONE
        for (plane in nativeLines.itemPlanes().filter { it.layerId == id }) items += LineItems.removal(nativeLines, plane, id, engineCel(layer, plane))
        applyItemChanges(items.slabs, items.lines, forward = true)
        applyStack(after)
        val next=oldDoc?.copy(layers=oldDoc.layers.filterNot{it.id==id},activeLayerId=after.activeId)
        next?.let(::setBoardDocument)
        undo.push(UndoLog.Step(changes,before,after,documentBefore=oldDoc,documentAfter=next, lines = items.lines, slabs = items.slabs))
    }

    /**
     * JB-maskselect: gives [id] a mask (as [wanted] says: one that hides where it has no tile) that shows what lies [inside],
     * as ONE undo step. When the phone has no room for its tiles it throws, and nothing has changed.
     */
    fun addMaskStep(id: String, known: LayerStack, wanted: LayerStack, inside: cc.joycreator.joybrush.core.select.SelectionMask) {
        requireLocalPaint()
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        if (id !in layers) return   // it went meanwhile
        val (before, after) = onThisStack(known, wanted) ?: return
        if (after[id]?.maskHides != true || before[id]?.hasMask == true) return
        val oldDoc = boardDocument
        val next = oldDoc?.let { documentForStack(it, after) }
        val made = LinkedHashMap<Long, Int>()
        try {
            val rgba = ByteArray(size * size * 4)
            for (key in inside.tileKeys) {
                val cover = inside.tile(key) ?: continue
                if (cover.all { it.toInt() == 0 }) continue
                for (i in cover.indices) {
                    val at = i * 4
                    rgba[at] = cover[i]; rgba[at + 1] = cover[i]; rgba[at + 2] = cover[i]; rgba[at + 3] = -1
                }
                uploadOpened(newLayerTile().also { made[key] = it }, rgba)
            }
        } catch (e: Throwable) { made.values.forEach(::recycleLayerTex); throw e }
        applyStack(after)
        val m = checkNotNull(layers.getValue(id).mask)
        m.tiles.putAll(made)
        next?.let(::setBoardDocument)
        undo.push(UndoLog.Step(made.map { (k, tex) -> UndoLog.TileChange<Int>(m.id, k, null, tex) }, before, after,
            documentBefore = oldDoc, documentAfter = next))
    }

    /** Deletes [id]'s mask (as [after] says) as ONE undo step: its tiles go into the step. */
    fun deleteMaskStep(id: String, known: LayerStack, wanted: LayerStack) {
        requireLocalPaint()
        val (before, after) = onThisStack(known, wanted) ?: return
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        val m = layers[id]?.mask ?: return
        val oldDoc = boardDocument
        val next = oldDoc?.let { documentForStack(it, after) }
        val changes = m.tiles.map { (k, tex) -> UndoLog.TileChange<Int>(m.id, k, tex, null) }
        m.tiles.clear()
        applyStack(after)
        next?.let(::setBoardDocument)
        undo.push(UndoLog.Step(changes, before, after, documentBefore = oldDoc, documentAfter = next))
    }

    /** Copies [sourceId]'s pixels into the new layer [newId] that [after] adds, as ONE undo step. Copied on the GPU, tile by tile. */
    fun duplicateLayerStep(sourceId: String, newId: String, known: LayerStack, wanted: LayerStack) {
        requireLocalPaint()
        if (sourceId !in layers) return   // it went meanwhile: nothing to copy
        val (before, after) = onThisStack(known, wanted) ?: return
        settleLift()   // copy the tiles as they are, not with a line lifted out
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        beforeLayerWrite?.invoke(sourceId)
        val src = layers[sourceId] ?: return
        require(newId !in layers && after.layers.any { it.id == newId })
        val oldDoc = boardDocument
        val sourceMeta = oldDoc?.layers?.first { it.id == sourceId }
        val clone = sourceMeta?.let { LayerContentClone.plan(it, newId,
            after.layers.first { it.id == newId }.name) { UUID.randomUUID().toString() } }
        val next = oldDoc?.let { documentForStack(it, after, mapOf(newId to clone!!.layer)) }
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        var published = false
        var items = LineItems.Changes.NONE
        val itemCopies = ArrayList<Int>()
        val copiedFootprints = ArrayList<Triple<String?, String, Set<Long>>>()   // (copy's cel, line id, its footprint)
        fun copyStore(store: Map<Long, Int>, target: String, cel: String?) {
            for ((key, tex) in store) {
                val copy = newLayerTile()
                changes.add(UndoLog.TileChange(target, key, null, copy, cel))
                initializeTile(copy, tex, false)
            }
        }
        try {
            if (clone == null) copyStore(src.tiles, newId, null)
            else for (copy in clone.copies) {
                if (copy.fromCelId == sourceMeta!!.mask?.id) {
                    copyStore(src.mask?.tiles.orEmpty(), maskStoreId(newId), null)
                } else copyStore(src.cels[copy.fromCelId].orEmpty(), newId, copy.toCelId)
            }
            if (clone == null) src.mask?.let { copyStore(it.tiles, maskStoreId(newId), null) }
            // Each plane's payload follows its cel to the copy's cel (the shared plane stays the shared plane).
            val celMap = clone?.copies?.associate { it.fromCelId to it.toCelId }.orEmpty()
            for ((plane, p) in src.planes()) {
                val toPlane = if (plane == null) null else celMap[plane] ?: continue
                for ((store, tiles) in p) for ((key, tex) in tiles) {
                    val copy = newPayloadTile(store)
                    changes.add(UndoLog.TileChange(MediaStores.id(newId, store), key, null, copy, toPlane))
                    initializeTile(copy, tex, false)
                }
            }
            // Its editable lines, bases and slabs follow each plane to the copy's plane, with texture COPIES (v1.2 H4).
            for (plane in nativeLines.itemPlanes().filter { it.layerId == sourceId }) {
                val toCel = if (clone == null) null else celMap[plane.celId] ?: continue
                items += LineItems.copyOf(nativeLines, plane, newId, toCel) { copyOfTile(it).also(itemCopies::add) }
                // Each copy keeps every tile its original is known to draw on, GPU-widened ones too (review of v1.2).
                for (r in nativeLines.lines(plane)) copiedFootprints += Triple(toCel, r.id, nativeLines.footprint(plane, r.id))
            }
            // Publish only after every GPU copy succeeds; failures leave the original stack intact.
            applyStack(after)
            published = true
            changes.forEach { put(it.layerId, it.key, it.after, it.celId) }
            applyItemChanges(items.slabs, items.lines, forward = true,
                footprints = copiedFootprints.associate { (cel, id, fp) -> (changePlane(newId, cel) to id) to fp })
            // The copy's payload agrees with the copy's look, as the source's did.
            for (c in changes) if (MediaStores.isMediaStore(c.layerId)) agree(newId, c.key, c.celId)
            next?.let(::setBoardDocument)
            undo.push(UndoLog.Step(changes, before, after, documentBefore = oldDoc, documentAfter = next, lines = items.lines, slabs = items.slabs))
        } catch (e: Throwable) {
            if (published) {
                applyItemChanges(items.slabs, items.lines, forward = false)
                changes.forEach { put(it.layerId, it.key, null, it.celId) }
                applyStack(before)
                oldDoc?.let(::setBoardDocument)
            }
            changes.forEach { it.after?.let(::recycleLayerTex) }
            itemCopies.forEach(::recycleLayerTex)
            throw e
        } finally {
            // An empty clone changes metadata only; no graphics state was touched.
            if (changes.isNotEmpty()) {
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            }
        }
    }

    /**
     * Merge Down (LAYER_OPS L2/L3): [upperId] into the layer right under it, [lowerId], as ONE undo step, the way
     * [MergeDownPlan] decided ([way], [sheetOp], [flattenLower]); [after] is the stack without the upper layer. The merged
     * pixels come from the screen's own compositor (the upper layer's blend, opacity, mask and clip over the lower), so
     * they are exactly what was shown. Items: [MergeDownPlan.Way.MOVE_ITEMS] puts the upper layer's base as a pixel sheet
     * on top of the lower's items, then its own lines and slabs above it in their order (all still editable);
     * [MergeDownPlan.Way.PRESS] adds the upper layer as ONE sheet (with [sheetOp]) where the lower's items cross;
     * [MergeDownPlan.Way.PIXELS] keeps no upper items (and, with [flattenLower], none of the lower's either).
     * Layers with animation frames or realistic paint are refused by the plan before this is called.
     */
    /**
     * Why merging [upperId] into [lowerId] cannot keep the picture as it is, or null when it can (nearly always: the merged
     * paint is worked out against everything beneath it). The canvas asks before it goes on. GL thread.
     */
    fun mergeWouldChange(upperId: String, lowerId: String, frameBoardId: String? = null): String? {
        val order = layers.values.toList()
        val u = layers[upperId] ?: return null; val l = layers[lowerId] ?: return null
        val shows = visibleTiles(u).keys
        if (shows.isEmpty() || u.blend == BlendMode.NORMAL) return null
        if (u.blend == BlendMode.ERASE_BELOW) return "\"${u.name}\" cuts through every layer under it and the paper. Merged, it can only cut \"${l.name}\", and what is beneath would show through."
        // The blend is worked out once, against the frame on screen; a layer beneath that animates would change under it.
        val moving = order.take(order.indexOf(l)).firstOrNull { b ->
            b.visible && b.plan?.frames?.any { it.boardId != frameBoardId } == true && visibleTiles(b).keys.any { it in shows }
        } ?: return null
        return "\"${moving.name}\" animates under these layers. Merged, the ${u.blend.name.lowercase().replace('_', ' ')} blend keeps the colours of the frame you see now on every frame."
    }

    /** The same for flattening [merged]: only a layer that cuts through the paper can't be kept. */
    fun flattenWouldChange(merged: List<String>): String? {
        val cut = merged.mapNotNull { layers[it] }.firstOrNull { it.visible && it.blend == BlendMode.ERASE_BELOW && visibleTiles(it).isNotEmpty() } ?: return null
        return "\"${cut.name}\" cuts through every layer under it and the paper. Flattened, the paper shows through the cut."
    }

    /** [MergeDownPlan.Side] for [state], filled with what only the engine knows (items, frames, realistic paint). GL thread. */
    fun mergeSide(state: cc.joycreator.joybrush.core.layers.LayerState, frameBoardId: String? = null): MergeDownPlan.Side {
        val layer = layers[state.id]
        val planes = nativeLines.itemPlanes().filter { it.layerId == state.id }
        val allNormal = planes.all { p ->
            nativeLines.lines(p).all { r -> nativeLines.brush(r.brushId)?.blend == "normal" } &&
                nativeLines.slabSeqs(p).all { seq -> nativeLines.slab(p, seq)?.op == "normal" }
        }
        val docLayer = boardDocument?.layers?.firstOrNull { it.id == state.id }
        return MergeDownPlan.Side(state.name, state.blend, state.opacity, state.hasMask, state.clip, state.locked, state.visible,
            hasItems = planes.isNotEmpty(), itemsAllNormal = allNormal,
            hasFrames = layer?.plan?.frames?.isNotEmpty() == true || docLayer?.regions?.isNotEmpty() == true,
            clipsAbove = layers.values.toList().let { all -> all.getOrNull(all.indexOfFirst { it.id == state.id } + 1)?.clip == true },
            hasMedia = hasMediaState(state.id),
            animatesHere = frameBoardId?.let { b -> layer?.plan?.frames?.any { it.boardId == b } == true })
    }

    fun mergeDownStep(upperId: String, lowerId: String, way: MergeDownPlan.Way, sheetOp: String, flattenLower: Boolean,
                      before: LayerStack, after: LayerStack, frameBoardId: String? = null): String? {
        val depth = undo.undoDepth
        val said = mergeDownPaint(upperId, lowerId, way, sheetOp, flattenLower, before, after, frameBoardId)
        // A frame merged into a text layer: its words go in the same Undo step, or the next word edit erases the paint.
        if (frameBoardId != null && undo.undoDepth > depth && layers[lowerId]?.text != null) {
            val now = stack(lowerId)
            val made = undo.undoDepth
            pushStackStep(now, now.withText(lowerId, null))
            if (undo.undoDepth > made) undo.mergeNewest(2)
        }
        return said
    }

    private fun mergeDownPaint(upperId: String, lowerId: String, way: MergeDownPlan.Way, sheetOp: String, flattenLower: Boolean,
                               before: LayerStack, after: LayerStack, frameBoardId: String?): String? {
        requireLocalPaint()
        settleLift()
        settleWatercolourFade()
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        val u = layers[upperId] ?: return null
        val l = layers[lowerId] ?: return null
        require(!u.isMask && !l.isMask) { "Masks are merged with their layer" }
        // On an animation frame only that frame's cels merge (owner, 2026-10-18); the upper layer stays with its other frames.
        val frameMode = frameBoardId != null
        if (!frameMode) require(u.plan?.frames.isNullOrEmpty() && l.plan?.frames.isNullOrEmpty()) { "Pick the animation board to merge the frame you're on." }
        val uCel = if (frameMode) u.plan?.roots?.firstOrNull { it.boardId == frameBoardId }?.celId ?: error("No frame of that layer here") else u.sharedCel
        val lCel = if (frameMode) l.plan?.roots?.firstOrNull { it.boardId == frameBoardId }?.celId ?: error("No frame of that layer here") else l.sharedCel
        if(frameMode) {
            val metadata=boardDocument!!
            val complex=metadata.layers.filter { it.id == upperId || it.id == lowerId }.any { meta ->
                val root=if(meta.id==upperId) uCel!! else lCel!!
                val region=meta.regions.first { it.boardId==frameBoardId }
                val current=metadata.boards.first { it.id==frameBoardId }.currentFrameId
                val others=CelParts.reachable(meta,region.frameCel.filterKeys { it!=current }.values)
                meta.cels.first { it.id==root }.parts.isNotEmpty() || CelParts.reachable(meta,listOf(root)).any { it in others }
            }
            if(complex) { mergeComponentFrame(u,l,frameBoardId!!,sheetOp,flattenLower); return null }
        }
        val uPlane = linePlane(u, uCel); val lPlane = linePlane(l, lCel)
        val uTiles = planeTiles(u, uCel); val lTiles = planeTiles(l, lCel)
        val oldDoc = boardDocument
        val made = ArrayList<Int>()
        fun keep(t: Int): Int = t.also(made::add)
        var items = LineItems.Changes.NONE
        val footprints = HashMap<Pair<LinePlane, String>, Set<Long>>()
        val tileChanges = ArrayList<UndoLog.TileChange<Int>>()
        var itemsApplied = false
        var baked = false
        try {
            val lItemCel = engineCel(l, lPlane)
            val lCrossed = nativeLines.crossedKeys(lPlane)
            val uCrossed = nativeLines.crossedKeys(uPlane)
            val s0 = nativeLines.nextSeq(lPlane)
            when (way) {
                MergeDownPlan.Way.MOVE_ITEMS -> {
                    // The upper layer's base as one sheet at s0 wherever a tile will be crossed, then its items above it.
                    val sheetKeys = (uCrossed + lCrossed).filter { it in uTiles }
                    val slabs = ArrayList<UndoLog.SlabChange<Int>>()
                    val lines = ArrayList<UndoLog.LineChange>()
                    for (k in (sheetKeys + uCrossed).toSet()) if (k !in lCrossed) lTiles[k]?.let { t ->
                        slabs += UndoLog.SlabChange(l.id, lItemCel, k, 0L, null, UndoLog.SlabValue(keep(copyOfTile(t)), "normal"))
                    }
                    for (k in sheetKeys) {
                        val src = if (k in uCrossed) nativeLines.base(uPlane, k) else uTiles[k]
                        src?.let { slabs += UndoLog.SlabChange(l.id, lItemCel, k, s0, null, UndoLog.SlabValue(keep(copyOfTile(it)), "normal")) }
                    }
                    var next = s0 + 1
                    val uLines = nativeLines.lines(uPlane).associateBy { it.seq }
                    for (seq in (uLines.keys + nativeLines.slabSeqs(uPlane)).toSortedSet()) {
                        val r = uLines[seq]
                        if (r != null) {
                            var id = r.id
                            while (nativeLines.record(lPlane, id) != null) id = r.id + "-m" + (1..99999).random()
                            val moved = r.copy(id = id, seq = next)
                            lines += UndoLog.LineChange(l.id, lItemCel, id, null, CelComposer.Line(next, moved))
                            footprints[lPlane to id] = nativeLines.footprint(uPlane, r.id)
                        } else nativeLines.slab(uPlane, seq)?.let { slab ->
                            for ((k, t) in slab.tiles) slabs += UndoLog.SlabChange(l.id, lItemCel, k, next, null, UndoLog.SlabValue(keep(copyOfTile(t)), slab.op))
                        }
                        next++
                    }
                    items += LineItems.Changes(slabs, lines)
                }
                MergeDownPlan.Way.PRESS -> {
                    // The upper layer as ONE sheet, its settings applied, where the lower's items cross; elsewhere pixels.
                    val slabs = ArrayList<UndoLog.SlabChange<Int>>()
                    val live = sheetKeepsLook(u, l, lCrossed.filter { it in uTiles }, { uTiles[it] }, { lTiles[it] })
                    baked = !live
                    for (k in lCrossed) {
                        val src = uTiles[k] ?: continue
                        val sheet = keep(if (live) compositeTile(u, k, src, clearTex, lTiles[k], BlendMode.NORMAL) else mergedTile(u, l, k, src, lTiles[k], null))
                        slabs += UndoLog.SlabChange(l.id, lItemCel, k, s0, null, UndoLog.SlabValue(sheet, if (live) sheetOp else "normal"))
                    }
                    items += LineItems.Changes(slabs, emptyList())
                }
                MergeDownPlan.Way.PIXELS ->
                    if (flattenLower) items += LineItems.removal(nativeLines, lPlane, l.id, lItemCel)
            }
            // The upper layer's own items leave with it (the moved ones above are copies).
            items += LineItems.removal(nativeLines, uPlane, u.id, engineCel(u, uPlane))
            // The merged pixels: what the screen showed, through the compositor.
            for ((k, src) in uTiles) {
                val merged = keep(mergedTile(u, l, k, src, lTiles[k], lTiles[k]))
                tileChanges += UndoLog.TileChange(l.id, k, lTiles[k], merged, lCel)
            }
            applyItemChanges(items.slabs, items.lines, forward = true, footprints = footprints)
            itemsApplied = true
        } catch (e: Throwable) {
            if (itemsApplied) applyItemChanges(items.slabs, items.lines, forward = false)
            made.forEach(::recycleLayerTex)
            throw e
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        // From here nothing can fail: install, take the upper layer out (its tiles and mask go into the step), publish.
        for (c in tileChanges) put(c.layerId, c.key, c.after, c.celId)
        invalidateProjection(l)
        // LAYER_OPS §2.3 (lead's call): realistic paint. The lower layer's pencil/watercolour/oil state stays live wherever
        // the upper layer added nothing; where it did, that state settles into the finished pixels (they are the merged
        // picture). The upper layer's own state ends as its pixels. All of it goes into the step, so undo brings it back.
        val uMedia = planeOf(u, uCel); val lMedia = planeOf(l, lCel)
        fun mediaStores(layer: Layer, plane: String?) = if (plane == null) layer.floats else layer.celFloats[plane]
        var dried = false
        mediaStores(l, lMedia)?.forEach { (store, tiles) ->
            for (k in uTiles.keys) tiles.remove(k)?.let { t ->
                tileChanges += UndoLog.TileChange(MediaStores.id(l.id, store), k, t, null, lMedia)
                agreedLook.remove(Triple(l.id, lMedia, k))
                dried = true
            }
        }
        var finished = false
        val upperPlanes = if (frameMode) listOf(uMedia) else u.planes().map { it.first }
        for (plane in upperPlanes) mediaStores(u, plane)?.forEach { (store, tiles) ->
            tiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(MediaStores.id(u.id, store), k, t, null, plane); finished = true }
            tiles.clear()
        }
        if (!frameMode) { u.floats.clear(); u.celFloats.clear() }
        val said = listOfNotNull(
            if (baked) BAKED_SHADE else null,
            if (finished) "\"${before[upperId]?.name ?: "The upper layer"}\"'s pencil, watercolour or oil is finished paint now." else null,
            if (dried) "Where it covered pencil, watercolour or oil on \"${before[lowerId]?.name ?: "the layer under it"}\", that paint is dry now; the rest stays live." else null,
        ).joinToString(" ").ifEmpty { null }
        if (frameMode) {
            // Only this frame's drawing of the upper layer moved down: that cel empties; the layer and its other frames stay.
            uTiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(u.id, k, t, null, uCel) }
            uTiles.clear(); invalidateProjection(u)
            undo.push(UndoLog.Step(tileChanges, lines = items.lines, slabs = items.slabs))
            return said
        }
        u.tiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(u.id, k, t, null, uCel) }
        u.mask?.let { m -> m.tiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(m.id, k, t, null) }; m.tiles.clear() }
        u.tiles.clear(); u.cels.values.forEach { it.clear() }; invalidateProjection(u)
        forgetAgreements(u.id)
        applyStack(after)
        val next = oldDoc?.copy(layers = oldDoc.layers.filterNot { it.id == upperId }, activeLayerId = after.activeId)
        next?.let(::setBoardDocument)
        undo.push(UndoLog.Step(tileChanges, before, after, documentBefore = oldDoc, documentAfter = next,
            lines = items.lines, slabs = items.slabs))
        return said
    }

    /** The paper's colour in the picture last drawn: what a blend mode met where nothing was painted. */
    private var shownPaperArgb = 0xFFFFFFFF.toInt()

    /**
     * The picture at [key] under layer number [until] of [order]: the paper and every shown layer below it, as the display
     * composites them, in a tile the caller owns. Transparent paper counts as nothing at all, as it does in an export (the
     * checks on screen are not paint).
     */
    private fun pictureUnder(order: List<Layer>, until: Int, key: Long): Int {
        var out = paperTile(key)
        try {
            for (i in 0 until until) {
                val b = order[i]
                if (!b.visible || b.isMask) continue
                val src = visibleTiles(b)[key] ?: continue
                val base = LayerMask.clipBase(i) { order[it].clip }?.let { order[it] }
                if (base != null && !base.visible) continue
                val baseTex = if (base != null) visibleTiles(base)[key] ?: continue else null
                val next = compositeTile(b, key, src, out, baseTex, b.blend, maskTexAt(base, key))
                recycleLayerTex(out); out = next
            }
            return out
        } catch (e: Throwable) { recycleLayerTex(out); throw e }
    }

    /** The paper at [key], as the screen draws it at full size, in a tile the caller owns. */
    private fun paperTile(key: Long): Int {
        val out = newLayerTile(); var turned = 0
        try {
            initializeTile(out, null, false)
            if ((loadedPaper?.paper?.screenTransparent) == true) return out
            turned = newLayerTile()
            // Drawn the screen's way up (the paper is lit from one side), then turned to a tile's own rows.
            val x = (Tiles.tx(key) * size).toFloat(); val y = (Tiles.ty(key) * size).toFloat()
            val m = floatArrayOf(2f / size, 0f, 0f, 0f, -2f / size, 0f, -1f - 2f * x / size, 1f + 2f * y / size, 1f)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST); GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo); attach(turned)
            GLES30.glViewport(0, 0, size, size)
            drawPaper(size, size, m, shownPaperArgb, fbo)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbo)
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, copyFbo)
            GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, out, 0)
            GLES30.glBlitFramebuffer(0, 0, size, size, 0, size, size, 0, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Reading the paper under the layers failed on the graphics card" }
            return out
        } catch (e: Throwable) { recycleLayerTex(out); throw e } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            if (turned != 0) recycleLayerTex(turned)
        }
    }

    /**
     * [u]'s tile [src] merged into [into] (a tile of [l], null for none) so the picture stays what it was, in a NEW tile the
     * caller owns. [lTile] is [l]'s whole tile there: what the blend sees, with everything beneath it, and the clip's shape.
     * [into] null gives [u]'s own paint with its blend already worked out: a plain sheet that looks the same on top of [l].
     */
    private fun mergedTile(u: Layer, l: Layer, key: Long, src: Int, lTile: Int?, into: Int?): Int {
        if (u.blend == BlendMode.NORMAL || u.blend == BlendMode.ERASE_BELOW) return compositeTile(u, key, src, into ?: clearTex, lTile, u.blend)
        val order = layers.values.toList()
        var seen = pictureUnder(order, order.indexOf(l), key)
        try {
            if (lTile != null) { val with = compositeTile(l, key, lTile, seen, null, BlendMode.NORMAL); recycleLayerTex(seen); seen = with }
            return mergeTile(u, key, src, seen, into ?: clearTex, lTile, null)
        } finally { recycleLayerTex(seen) }
    }

    /**
     * Would [u] kept as a multiply or screen sheet above [l]'s lines look like the picture does now? It meets [l] alone there,
     * so on white paper a multiply does, and over a colour it does not. A tile more than rounding apart says no.
     */
    private fun sheetKeepsLook(u: Layer, l: Layer, keys: Collection<Long>, uTile: (Long) -> Int?, lTile: (Long) -> Int?): Boolean {
        if (u.blend == BlendMode.NORMAL) return true
        for (k in keys) {
            val src = uTile(k) ?: continue
            val exact = mergedTile(u, l, k, src, lTile(k), lTile(k))
            try {
                val sheet = compositeTile(u, k, src, lTile(k) ?: clearTex, lTile(k), u.blend)
                try {
                    val a = readTexture(exact); val b = readTexture(sheet)
                    for (i in a.indices) if (kotlin.math.abs((a[i].toInt() and 255) - (b[i].toInt() and 255)) > 2) return false
                } finally { recycleLayerTex(sheet) }
            } finally { recycleLayerTex(exact) }
        }
        return true
    }

    /** Merge the selected linked drawing through its physical ownership fragments, keeping lower lines as sheets. */
    private fun mergeComponentFrame(u: Layer, l: Layer, boardId: String, sheetOp: String, flattenLower: Boolean) {
        val original=boardDocument ?: error("No drawing")
        val lowerCopy=AnimationBoardOps.isolateFrame(original,boardId,l.id,false) { UUID.randomUUID().toString() }
        val upperEmpty=AnimationBoardOps.isolateFrame(lowerCopy.doc,boardId,u.id,true) { UUID.randomUUID().toString() }
        val next=upperEmpty.doc
        val cloneSources=lowerCopy.copies.associate { it.toCelId to it.fromCelId }
        val drops=lowerCopy.drops+upperEmpty.drops
        val uPlan=u.plan ?: error("No upper frame")
        val lPlan=RegionDocumentOps.paintPlan(next,l.id)
        val hadUpperLines=uPlan.frames.filter { it.boardId==boardId }.any { nativeLines.lines(linePlane(u,it.celId)).isNotEmpty() }
        val copiedFootprints=HashMap<Pair<LinePlane,String>,Set<Long>>()
        val scratch=ArrayList<Int>(); val made=ArrayList<Int>()
        val pending=LinkedHashMap<Triple<String,String,Long>,UndoLog.TileChange<Int>>()
        val sheets=LinkedHashMap<Pair<String,Long>,Int>()
        var items=LineItems.Changes.NONE
        var itemsApplied=false; var published=false
        var graphicsTouched=false
        fun admitTile() {
            if((made.size.toLong()+scratch.size+1)*size*size*4>boardSnapshotAllowanceBytes) error("This frame needs more merge memory")
            graphicsTouched=true
        }
        fun mutableTile(owner: Layer, cel: String, key: Long): Int {
            val address=Triple(owner.id,cel,key)
            return pending[address]?.after ?: run {
                admitTile()
                val old=owner.cels[cel]?.get(key); val source=old ?: if(owner.id==l.id) cloneSources[cel]?.let { owner.cels[it]?.get(key) } else null; val target=newLayerTile()
                try { initializeTile(target,source,false) } catch(e:Throwable) { recycleLayerTex(target); throw e }
                made += target; pending[address]=UndoLog.TileChange(owner.id,key,old,target,cel); target
            }
        }
        fun clipped(source: Int, rects: List<RegionTileRect>): Int {
            admitTile()
            val target=newLayerTile()
            try { initializeTile(target,null,false); rects.forEach { copyTextureRect(source,target,it) } }
            catch(e:Throwable) { recycleLayerTex(target); throw e }
            scratch += target; return target
        }
        try {
            val upper=projectedTiles(u); val lower=projectedTiles(l)
            // Lines on the lower layer stay lines under a sheet of the upper one: a multiply or screen sheet where that looks right.
            val crossedHere=if(flattenLower) emptySet<Long>() else lowerCopy.copies.flatMap { nativeLines.crossedKeys(linePlane(l,it.fromCelId)) }.toSet()
            val live=sheetKeepsLook(u,l,upper.keys.filter { it in crossedHere },{ upper[it] },{ lower[it] })
            for(copy in lowerCopy.copies) {
                for(key in l.cels[copy.fromCelId].orEmpty().keys) mutableTile(l,copy.toCelId,key)
                if(!flattenLower) {
                    val from=linePlane(l,copy.fromCelId); val to=linePlane(l,copy.toCelId)
                    items += LineItems.copyOf(nativeLines,from,l.id,copy.toCelId) { tex -> admitTile(); copyOfTile(tex).also(made::add) }
                    for(record in nativeLines.lines(from)) copiedFootprints[to to record.id]=nativeLines.footprint(from,record.id)
                }
            }
            for((key,tex) in upper) {
                val own=uPlan.tileSlices(key).filter { it.plane.boardId==boardId }.map { it.rect }
                if(own.isEmpty()) continue
                val source=clipped(tex,own)
                admitTile()
                val result=mergedTile(u,l,key,source,lower[key],lower[key]).also { scratch += it }
                val slices=lPlan.tileSlices(key).filter { it.plane.boardId==boardId }
                val appearance=if(!flattenLower && slices.any { key in nativeLines.crossedKeys(linePlane(l,cloneSources.getValue(it.plane.celId))) })
                    run { admitTile(); (if(live) compositeTile(u,key,source,clearTex,lower[key],BlendMode.NORMAL) else mergedTile(u,l,key,source,lower[key],null)).also { scratch += it } } else null
                for(slice in slices) {
                    val cel=slice.plane.celId; val target=mutableTile(l,cel,key)
                    copyTextureRect(result,target,slice.rect)
                    if(appearance != null && key in nativeLines.crossedKeys(linePlane(l,cloneSources.getValue(cel)))) {
                        val sheet=sheets.getOrPut(cel to key) {
                            admitTile()
                            val t=newLayerTile(); try { initializeTile(t,null,false) } catch(e:Throwable) { recycleLayerTex(t); throw e }
                            made += t; t
                        }
                        copyTextureRect(appearance,sheet,slice.rect)
                    }
                }
            }
            for((at,tex) in sheets) {
                val seq=nativeLines.nextSeq(linePlane(l,cloneSources.getValue(at.first)))
                items += LineItems.Changes(listOf(UndoLog.SlabChange(l.id,at.first,at.second,seq,null,UndoLog.SlabValue(tex,if(live) sheetOp else "normal"))),emptyList())
            }
            // The upper current frame is now an empty detached cel; reclaim only graph pieces no other frame uses.
            for(drop in drops) {
                val owner=layers.getValue(drop.layerId)
                for((key,tex) in owner.cels[drop.celId].orEmpty())
                    pending[Triple(owner.id,drop.celId,key)]=UndoLog.TileChange(owner.id,key,tex,null,drop.celId)
                items += LineItems.removal(nativeLines,linePlane(owner,drop.celId),owner.id,drop.celId)
            }
            val step=UndoLog.Step(pending.values.toList(),documentBefore=original,documentAfter=next,lines=items.lines,slabs=items.slabs)
            applyItemChanges(items.slabs,items.lines,true,footprints=copiedFootprints); itemsApplied=true
            published=true; pending.values.forEach { put(it.layerId,it.key,it.after,it.celId) }
            invalidateProjection(u); invalidateProjection(l); setBoardDocument(next); undo.push(step)
            if(!live && sheets.isNotEmpty()) onLineNotice?.invoke(BAKED_SHADE)
            if(hadUpperLines) onLineNotice?.invoke("Lines on ${u.name} became paint while merging linked drawings; ${l.name} keeps its lines.")
        } catch(e:Throwable) {
            if(published) { pending.values.forEach { put(it.layerId,it.key,it.before,it.celId) }; setBoardDocument(original) }
            if(itemsApplied) applyItemChanges(items.slabs,items.lines,false)
            made.forEach(::recycleLayerTex); invalidateProjection(u); invalidateProjection(l); throw e
        } finally {
            scratch.forEach(::recycleLayerTex)
            if(graphicsTouched) { GLES30.glDisable(GLES30.GL_SCISSOR_TEST); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0) }
        }
    }

    /**
     * Flatten (LAYER_OPS L6): every layer in [merged] (the visible ones, bottom to top) frozen into [targetId] as plain
     * pixels, and the layers in [discarded] (hidden ones the person chose to drop) taken out, as ONE undo step; [after] is
     * the stack once done ([FlattenPlan]). Each tile is composited exactly as the screen does it (blend, opacity, mask, clip,
     * a hidden clip base hiding its clipped layers) over transparency, so the picture is unchanged. Lines, slabs and
     * pencil/watercolour/oil state of every merged layer are baked: they go into the step, and their memory is freed.
     */
    /**
     * Freeze layer (LAYER_OPS §3): [id]'s editable lines, pixel slabs and pencil/watercolour/oil state become plain pixels,
     * ONE undo step. Its tiles already are the picture, so nothing is drawn: the items and the float stores go into the
     * step and their memory is freed. Every plane (frames too). Its blend, opacity and mask stay as they are.
     * Returns false when there was nothing to freeze.
     */
    fun freezeLayerStep(id: String): Boolean {
        requireLocalPaint()
        settleLift()
        settleWatercolourFade()
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        val layer = layers[id] ?: return false
        var items = LineItems.Changes.NONE
        for (plane in nativeLines.itemPlanes().filter { it.layerId == id }) items += LineItems.removal(nativeLines, plane, id, engineCel(layer, plane))
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        for ((plane, p) in layer.planes()) p.forEach { (store, tiles) -> tiles.forEach { (k, t) -> changes += UndoLog.TileChange(MediaStores.id(id, store), k, t, null, plane) } }
        if (changes.isEmpty() && items.lines.isEmpty() && items.slabs.isEmpty()) return false
        applyItemChanges(items.slabs, items.lines, forward = true)
        layer.floats.clear(); layer.celFloats.clear()
        forgetAgreements(id)
        undo.push(UndoLog.Step(changes, lines = items.lines, slabs = items.slabs))
        return true
    }

    fun flattenStep(targetId: String, merged: List<String>, discarded: List<String>, before: LayerStack, after: LayerStack): String? {
        if (boardDocument?.layers?.any { it.id in (merged+discarded) && it.regions.isNotEmpty() } == true)
            return flattenAnimationStep(targetId, merged, discarded, before, after)
        requireLocalPaint()
        settleLift()
        settleWatercolourFade()
        checkStrokeEnded("a layer change during a stroke would be undone out of order")
        val target = layers[targetId] ?: return null
        val order = layers.values.toList()
        val inMerge = merged.toSet()
        require(order.filter { it.id in inMerge }.all { it.plan?.frames.isNullOrEmpty() }) { "Flattening layers that have animation frames is coming next." }
        val oldDoc = boardDocument
        val made = ArrayList<Int>()
        val tileChanges = ArrayList<UndoLog.TileChange<Int>>()
        var items = LineItems.Changes.NONE
        var itemsApplied = false
        val tCel = target.sharedCel
        fun tilesOf(l: Layer) = planeTiles(l, l.sharedCel)
        try {
            val keys = LinkedHashSet<Long>()
            for (l in order) if (l.id in inMerge) keys += tilesOf(l).keys
            val blends = order.any { it.id in inMerge && it.visible && it.blend != BlendMode.NORMAL }
            for (key in keys) {
                var out: Int? = null
                // The picture as it builds up, paper first: what a blend mode takes its colour from (the result has no paper in it).
                var seen: Int? = if (blends) paperTile(key) else null
                try {
                for ((index, l) in order.withIndex()) {
                    if (l.id !in inMerge || !l.visible || l.isMask) continue
                    val src = tilesOf(l)[key] ?: continue
                    // Clipping by core's LayerMask rules, as the display does; a hidden base hides what is clipped to it.
                    val base = LayerMask.clipBase(index) { order[it].clip }?.let { order[it] }
                    if (base != null && !base.visible) continue
                    val baseTex: Int? = if (base != null) (tilesOf(base)[key] ?: continue) else null
                    val next = stackedTile(l, key, src, seen, out, baseTex, maskTexAt(base, key))
                    out?.let(::recycleLayerTex)
                    out = next
                    seen?.let { s -> seen = compositeTile(l, key, src, s, baseTex, l.blend, maskTexAt(base, key)); recycleLayerTex(s) }
                }
                } catch (e: Throwable) { out?.let(::recycleLayerTex); throw e } finally { seen?.let(::recycleLayerTex) }
                out?.let { made += it }
                val beforeTex = tilesOf(target)[key]
                if (out != null || beforeTex != null) tileChanges += UndoLog.TileChange(target.id, key, beforeTex, out, tCel)
            }
            for (id in merged + discarded) for (plane in nativeLines.itemPlanes().filter { it.layerId == id }) {
                val l = layers[id] ?: continue
                items += LineItems.removal(nativeLines, plane, id, engineCel(l, plane))
            }
            applyItemChanges(items.slabs, items.lines, forward = true)
            itemsApplied = true
        } catch (e: Throwable) {
            if (itemsApplied) applyItemChanges(items.slabs, items.lines, forward = false)
            made.forEach(::recycleLayerTex)
            throw e
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        // From here nothing can fail. The target's new pixels; everything else of the merged and discarded layers into the step.
        for (c in tileChanges) put(c.layerId, c.key, c.after, c.celId)
        invalidateProjection(target)
        for (id in merged + discarded) {
            val l = layers[id] ?: continue
            if (id != targetId) {
                l.tiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(id, k, t, null, l.sharedCel) }
                l.tiles.clear(); l.cels.values.forEach { it.clear() }; invalidateProjection(l)
            }
            l.mask?.let { m -> m.tiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(m.id, k, t, null) }; m.tiles.clear() }
            for ((plane, p) in l.planes()) p.forEach { (store, tiles) -> tiles.forEach { (k, t) -> tileChanges += UndoLog.TileChange(MediaStores.id(id, store), k, t, null, plane) } }
            l.floats.clear(); l.celFloats.clear()
            forgetAgreements(id)
        }
        applyStack(after)
        val next = oldDoc?.let { documentForStack(it, after) }
        next?.let(::setBoardDocument)
        undo.push(UndoLog.Step(tileChanges, before, after, documentBefore = oldDoc, documentAfter = next,
            lines = items.lines, slabs = items.slabs))
            return null
    }

    /** C6: sample the original clips into a prepared result, then publish ONE document/history step.
     * No intermediate Combine is published, so any allocation or render failure leaves the old drawing intact. */
    private fun flattenAnimationStep(targetId: String, merged: List<String>, discarded: List<String>, before: LayerStack, after: LayerStack): String? {
        requireLocalPaint(); settleLift(); settleWatercolourFade(); checkStrokeEnded("Lift the pen before flattening")
        val original=boardDocument ?: error("No drawing is attached")
        require(framePreviews.isEmpty()) { "Stop playback before flattening" }
        val plan=AnimationFlattenPlan.build(original,merged.toSet()) { UUID.randomUUID().toString() }
        val targetMeta=plan.doc.layers.first { it.id == targetId }
        val fresh={ UUID.randomUUID().toString() }
        val shared=targetMeta.sharedCelId ?: targetMeta.cels.single().id
        val cels=arrayListOf(Cel(shared))
        val regions=plan.doc.boards.filter { it.kind == BoardKind.ANIMATION }.map { b ->
            val animates=plan.doc.layers.any { l -> l.id in merged && l.regions.any { it.boardId == b.id && !it.held } }
            val tuples=HashMap<List<String?>,String>()
            val mapping=b.frames.associate { f ->
                val tuple=plan.doc.layers.filter { it.id in merged }.map { l ->
                    l.regions.firstOrNull { it.boardId == b.id && !it.held }?.frameCel?.get(f.id) ?: l.sharedCelId
                }
                f.id to tuples.getOrPut(tuple) { fresh().also { cels += Cel(it) } }
            }
            RegionFrames(b.id,mapping,held=!animates)
        }
        val replacement=targetMeta.copy(cels=cels,sharedCelId=shared,regions=regions,mask=null,maskHides=false)
        val next=documentForStack(plan.doc,after,mapOf(targetId to replacement))
        val targetPlan=RegionDocumentOps.paintPlan(next,targetId)
        val order=layers.values.toList()
        val regroupedKept=plan.doc.layers.filter { l -> l.id !in merged && l.id !in discarded && l.regions != original.layers.first { it.id == l.id }.regions }.map { it.id }.toSet()
        val remainingBoards=plan.doc.boards.map { it.id }.toSet()
        // A still kept layer only receives held-region metadata. Its shared drawing and editable
        // items do not participate in Flatten and must remain exactly as they were.
        val recomposedHidden=regroupedKept.filter { id -> original.layers.first { it.id==id }.regions.any { !it.held && it.boardId !in remainingBoards } }.toSet()
        val affected=(merged+discarded).toSet()+regroupedKept
        val hiddenTouched=regroupedKept.associateWith { id ->
            val old=original.layers.first { it.id == id }; val replacement=next.layers.first { it.id==id }
            val removedRoots=old.regions.filter { it.boardId !in remainingBoards }.flatMap { it.frameCel.values }
            val retained=CelParts.reachable(replacement,replacement.regions.flatMap { it.frameCel.values }+listOfNotNull(replacement.sharedCelId))
            val retired=CelParts.reachable(old,removedRoots)-retained
            retired+if(id in recomposedHidden) listOfNotNull(old.sharedCelId) else emptyList()
        }
        val frozenKeptNames=recomposedHidden.mapNotNull { id ->
            val layer=layers.getValue(id)
            val freezes=nativeLines.itemPlanes().any { plane -> plane.layerId==id && engineCel(layer,plane) in hiddenTouched.getValue(id) &&
                (nativeLines.lines(plane).isNotEmpty() || nativeLines.slabSeqs(plane).isNotEmpty()) }
            layer.name.takeIf { freezes }
        }
        val oldPreview=framePreviews
        val made=ArrayList<Int>()
        val staged=LinkedHashMap<Triple<String,String,Long>,Int>()
        var items=LineItems.Changes.NONE
        var published=false
        var itemsApplied=false
        var graphicsTouched=false
        val changes=LinkedHashMap<Triple<String,String?,Long>,UndoLog.TileChange<Int>>()
        fun remember(c: UndoLog.TileChange<Int>) { changes[Triple(c.layerId,c.celId,c.key)]=c }
        val blends=order.any { it.id in merged && it.visible && it.blend != BlendMode.NORMAL }
        fun collect(planes: Map<String,Map<Long,Int>>, cel: String, crop: RectPx?) {
            val keys=LinkedHashSet<Long>(); merged.forEach { keys += planes[it].orEmpty().keys }
            for(key in keys) {
                val slices=if(crop == null) targetPlan.tileSlices(key).filter { it.plane == targetPlan.shared }.map { it.rect }
                    else RegionTransferTiles.sparseSlices(crop,crop,sequenceOf(key),emptySequence()).filter { it.destinationKey == key }.map { it.destination }.toList()
                if(slices.isEmpty()) continue
                if((made.size.toLong()+2)*size*size*4 > boardSnapshotAllowanceBytes) throw IllegalArgumentException("Flatten needs more memory; shorten the clips or flatten fewer layers")
                graphicsTouched=true
                var out: Int?=null
                var seen: Int?=if(blends) paperTile(key) else null
                try {
                    for((index,l) in order.withIndex()) {
                        if(l.id !in merged || !l.visible || l.isMask) continue
                        val src=planes[l.id]?.get(key) ?: continue
                        val base=LayerMask.clipBase(index) { order[it].clip }?.let { order[it] }
                        if(base != null && !base.visible) continue
                        val baseTex=if(base != null) planes[base.id]?.get(key) ?: continue else null
                        val painted=stackedTile(l,key,src,seen,out,baseTex,maskTexAt(base, key))
                        out?.let(::recycleLayerTex); out=painted
                        seen?.let { s -> seen=compositeTile(l,key,src,s,baseTex,l.blend,maskTexAt(base, key)); recycleLayerTex(s) }
                    }
                    val source=out ?: continue
                    val bounded=newLayerTile()
                    try { initializeTile(bounded,null,false); slices.forEach { copyTextureRect(source,bounded,it) } }
                    catch(e:Throwable) { recycleLayerTex(bounded); throw e }
                    made += bounded; staged[Triple(targetId,cel,key)]=bounded
                } finally { out?.let(::recycleLayerTex); seen?.let(::recycleLayerTex) }
            }
        }
        fun retainRaw(l: Layer, cel: String, source: Map<Long,Int>, outputPlan: RegionPaintPlan, crop: RectPx?) {
            for((key,tex) in source) {
                val address=Triple(l.id,cel,key)
                if(address in staged) continue // linked drawings are prepared once
                val slices=if(crop == null) outputPlan.tileSlices(key).filter { it.plane == outputPlan.shared }.map { it.rect }
                    else RegionTransferTiles.sparseSlices(crop,crop,sequenceOf(key),emptySequence()).map { it.destination }.toList()
                if(slices.isEmpty()) continue
                if((made.size.toLong()+1)*size*size*4>boardSnapshotAllowanceBytes) throw IllegalArgumentException("Flatten needs more memory; shorten the clips first")
                graphicsTouched=true
                val bounded=newLayerTile()
                try { initializeTile(bounded,null,false); slices.forEach { copyTextureRect(tex,bounded,it) } }
                catch(e:Throwable) { recycleLayerTex(bounded); throw e }
                made += bounded; staged[address]=bounded
            }
        }
        try {
            collect(order.associate { it.id to physicalDisplayTiles(it,null) },shared,null)
            for(b in plan.doc.boards.filter { it.kind == BoardKind.ANIMATION }) {
                val region=regions.first { it.boardId == b.id }
                if(region.held) continue
                val rendered=HashSet<String>()
                for(frame in b.frames) {
                    if(!rendered.add(region.frameCel.getValue(frame.id))) continue
                    setFramePreviews(plan.samples.getValue(b.id to frame.id))
                    collect(order.associate { it.id to projectedTiles(it) },region.frameCel.getValue(frame.id),b.rect)
                }
            }
            for(id in recomposedHidden) {
                val meta=next.layers.first { it.id == id }; val l=layers.getValue(id)
                val outputPlan=RegionDocumentOps.paintPlan(next,id)
                retainRaw(l,requireNotNull(meta.sharedCelId),physicalDisplayTiles(l,null),outputPlan,null)
                for(region in meta.regions.filter { !it.held && original.boards.none { b -> b.id == it.boardId } }) {
                    val b=next.boards.first { it.id == region.boardId }
                    for(f in b.frames) {
                        setFramePreviews(plan.samples.getValue(b.id to f.id))
                        retainRaw(l,region.frameCel.getValue(f.id),projectedTiles(l),outputPlan,b.rect)
                    }
                }
            }
            setFramePreviews(oldPreview)
            // Snapshot all original planes, masks and live media before replacing any store.
            for(l in order.filter { it.id in affected }) {
                val stores=if(l.sharedCel == null) mapOf<String?,Map<Long,Int>>(null to l.tiles) else l.cels
                for((cel,tiles) in stores) if(l.id !in regroupedKept || cel in hiddenTouched.getValue(l.id)) for((k,t) in tiles) remember(UndoLog.TileChange(l.id,k,t,null,cel))
                if(l.id !in regroupedKept) l.mask?.let { m -> for((k,t) in m.tiles) remember(UndoLog.TileChange(m.id,k,t,null)) }
                for((cel,payload) in l.planes()) if(l.id !in regroupedKept || (cel ?: l.sharedCel) in hiddenTouched.getValue(l.id)) for((store,tiles) in payload) for((k,t) in tiles)
                    remember(UndoLog.TileChange(MediaStores.id(l.id,store),k,t,null,cel))
                for(plane in nativeLines.itemPlanes().filter { it.layerId == l.id && (l.id !in regroupedKept || engineCel(l,it) in hiddenTouched.getValue(l.id)) })
                    items += LineItems.removal(nativeLines,plane,l.id,engineCel(l,plane))
            }
            for((at,t) in staged) remember(UndoLog.TileChange(at.first,at.third,layers.getValue(at.first).cels[at.second]?.get(at.third),t,at.second))
            val step=UndoLog.Step(changes.values.toList(),before,after,documentBefore=original,documentAfter=next,lines=items.lines,slabs=items.slabs)
            applyItemChanges(items.slabs,items.lines,forward=true); itemsApplied=true
            published=true
            changes.values.forEach { put(it.layerId,it.key,it.after,it.celId) }
            order.forEach(::invalidateProjection)
            applyStack(after); setBoardDocument(next)
            undo.push(step)
        } catch(e:Throwable) {
            if(published) {
                changes.values.forEach { put(it.layerId,it.key,it.before,it.celId) }
                applyStack(before); setBoardDocument(original)
            }
            if(itemsApplied) applyItemChanges(items.slabs,items.lines,forward=false)
            made.forEach(::recycleLayerTex)
            throw e
        } finally { setFramePreviews(oldPreview); if(graphicsTouched) GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0) }
        val notices=ArrayList<String>()
        if(plan.combinedNames.isNotEmpty()) notices += "Combined ${plan.combinedNames.joinToString()} before flattening; Undo brings the clips and layers back."
        if(frozenKeptNames.isNotEmpty()) notices += "Lines and sheets on kept layers ${frozenKeptNames.joinToString()} became pixels while combining their clips; Undo restores them."
        return notices.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    /** One more layer of a flatten: [u] on [out], its blend mode seeing [seen] (the picture so far, paper and all; null = no blend modes). */
    private fun stackedTile(u: Layer, key: Long, src: Int, seen: Int?, out: Int?, clipBase: Int?, clipMask: Int?): Int =
        if (seen == null || u.blend == BlendMode.NORMAL || u.blend == BlendMode.ERASE_BELOW) compositeTile(u, key, src, out ?: clearTex, clipBase, u.blend, clipMask)
        else mergeTile(u, key, src, seen, out ?: clearTex, clipBase, clipMask)

    /** jb_merge.frag: [u]'s tile on [into], its blend mode looking at [seen]; a NEW tile the caller owns. See the shader for why it is exact. */
    private fun mergeTile(u: Layer, key: Long, src: Int, seen: Int, into: Int, clipBase: Int?, clipMask: Int?): Int {
        if (u.clip && clipBase == null) return if (into == clearTex) newLayerTile().also { initializeTile(it, null, false) } else copyOfTile(into)
        val prog = mergeProg ?: GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_merge.frag"), "merge").also { mergeProg = it }
        val out = newLayerTile()
        try {
            initializeTile(out, null, false)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo); attach(out)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST); GLES30.glDisable(GLES30.GL_BLEND)
            prog.use()
            val ox = (Tiles.tx(key) * size).toFloat(); val oy = (Tiles.ty(key) * size).toFloat()
            GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
            GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
            GLES30.glUniform2f(prog.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniform1f(prog.loc("u_layerOpacity"), u.opacity)
            GLES30.glUniform1f(prog.loc("u_mode"), BlendCodes.codeOf(u.blend))
            GLES30.glUniform1f(prog.loc("u_clipped"), if (u.clip) 1f else 0f)
            GLES30.glBindVertexArray(tileVao)
            val inputs = listOf("u_layer" to src, "u_seen" to seen, "u_mask" to (maskTexAt(u, key) ?: whiteTex),
                "u_clipBase" to (clipBase ?: whiteTex), "u_clipMask" to (clipMask ?: whiteTex), "u_into" to into)
            for (i in inputs.indices.reversed()) {
                GLES30.glUniform1i(prog.loc(inputs[i].first), i)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + i); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, inputs[i].second)
            }
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glBindVertexArray(0)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Merging the layers failed on the graphics card" }
        } catch (e: Throwable) {
            recycleLayerTex(out)
            throw e
        }
        return out
    }

    /**
     * Layer [u]'s tile [src] at [key] composited over [backdrop] (a tile texture) with [mode], u's opacity and mask, and its
     * clip against [clipBase] (the lower layer's tile; a clipped layer shows nothing where that has no tile), into a NEW
     * tile the caller owns. The display compositor's own program at tile size: the result is what the screen shows.
     */
    private fun compositeTile(u: Layer, key: Long, src: Int, backdrop: Int, clipBase: Int?, mode: BlendMode, clipMask: Int? = null): Int {
        if (u.clip && clipBase == null) return if (backdrop == clearTex) newLayerTile().also { initializeTile(it, null, false) } else copyOfTile(backdrop)
        val prog = compositeProg ?: GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_composite.frag"), "composite").also { compositeProg = it }
        val out = newLayerTile()
        try {
            initializeTile(out, null, false)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            attach(out)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glDisable(GLES30.GL_BLEND)
            prog.use()
            val ox = (Tiles.tx(key) * size).toFloat(); val oy = (Tiles.ty(key) * size).toFloat()
            GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
            GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
            GLES30.glUniform2f(prog.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniform1f(prog.loc("u_layerOpacity"), u.opacity)
            GLES30.glUniform1f(prog.loc("u_maskFaint"), 0f)
            GLES30.glUniform1f(prog.loc("u_mode"), BlendCodes.codeOf(mode))
            GLES30.glUniform1i(prog.loc("u_layer"), 0)
            GLES30.glUniform1i(prog.loc("u_backdrop"), 1)
            GLES30.glUniform1i(prog.loc("u_mask"), 2)
            GLES30.glUniform1i(prog.loc("u_clipBase"), 3)
            GLES30.glUniform1i(prog.loc("u_clipMask"), 4)
            GLES30.glUniform1f(prog.loc("u_clipped"), if (u.clip) 1f else 0f)
            GLES30.glBindVertexArray(tileVao)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, backdrop)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTexAt(u, key) ?: whiteTex)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE3); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, clipBase ?: whiteTex)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE4); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, clipMask ?: whiteTex)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glBindVertexArray(0)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Merging the layers failed on the graphics card" }
        } catch (e: Throwable) {
            recycleLayerTex(out)
            throw e
        }
        return out
    }

    /**
     * One layer, alone, as a small picture of the page [pageW] x [pageH] (document px from 0,0): [outW] x [outH] ARGB,
     * NOT premultiplied (what Bitmap.createBitmap(int[]) takes), transparent where the layer is empty. Rendered at
     * [THUMB_SUPERSAMPLE] times the size and box-averaged, because a 1 px pencil line minified 30 times without it
     * sparkles or vanishes. Null for a layer that does not exist.
     */
    fun renderThumbnail(id: String, pageW: Int, pageH: Int, outW: Int, outH: Int): IntArray? =
        renderThumbnail(id, RectPx(0, 0, pageW, pageH), outW, outH)

    /** The same small preview, bounded to a selected board, including negative document coordinates. */
    fun renderThumbnail(id: String, bounds: RectPx, outW: Int, outH: Int): IntArray? {
        paintWaitingTileStroke()
        val layer = storeOf(id) ?: return null
        val pageW = bounds.w
        val pageH = bounds.h
        if (outW <= 0 || outH <= 0 || pageW <= 0 || pageH <= 0) return null
        val w = outW * THUMB_SUPERSAMPLE
        val h = outH * THUMB_SUPERSAMPLE
        thumbTexOfSize(w, h)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        attach(thumbTex)
        GLES30.glViewport(0, 0, w, h)
        // A mask's unpainted tiles are white (it shows everything there), so its picture starts white; or black, when it hides there.
        val bg = if (layer.startsWhite) 1f else 0f
        GLES30.glClearColor(bg, bg, bg, if (layer.isMask) 1f else 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        tileProg.use()
        GLES30.glUniform1f(tileProg.loc("u_tileSize"), size.toFloat())
        // The page onto the whole target, its TOP row at row 0 of the readback (the tiles' own convention).
        val m = floatArrayOf(2f / pageW, 0f, 0f, 0f, 2f / pageH, 0f,
            -1f - 2f * bounds.x / pageW, -1f - 2f * bounds.y / pageH, 1f)
        GLES30.glUniformMatrix3fv(tileProg.loc("u_docToClip"), 1, false, m, 0)
        GLES30.glUniform1f(tileProg.loc("u_layerOpacity"), 1f)
        GLES30.glUniform1i(tileProg.loc("u_layer"), 0)
        GLES30.glBindVertexArray(tileVao)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        for ((key, tex) in visibleTiles(layer)) {
            GLES30.glUniform2f(tileProg.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES30.glBindVertexArray(0)
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        val px = ByteArray(w * h * 4)
        buf.rewind(); buf.get(px)
        return Thumbnails.downsample(px, w, h, THUMB_SUPERSAMPLE)
    }

    /**
     * The thumbnail target at [w] x [h]. The old name is let go BEFORE the new one is made: if the new storage is refused
     * (newTexture throws), [thumbTex] must not still name the deleted texture, or the next glGen hands it out while
     * protectedRecordedTextureHandles still claims it (DRG-e stale owner, ThumbnailTextureOwnershipTest).
     */
    private fun thumbTexOfSize(w: Int, h: Int) {
        if (thumbTex != 0 && thumbW == w && thumbH == h) return
        if (thumbTex != 0) GLES30.glDeleteTextures(1, intArrayOf(thumbTex), 0)
        thumbTex = 0; thumbW = 0; thumbH = 0
        thumbTex = newTexture(w, h, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
        thumbW = w; thumbH = h
    }

    /** A bounded, fully composited strip picture. The document cursor and history stay untouched. */
    fun renderBoardThumbnail(boardId: String, frameId: String, outW: Int, outH: Int, paperArgb: Int): IntArray {
        checkStrokeEnded("Frame thumbnails cannot replace a live stroke's display plan")
        require(outW in 1..512 && outH in 1..512) { "Frame preview dimensions are out of range" }
        val doc = boardDocument ?: error("No board document is attached")
        val board = doc.boards.firstOrNull { it.id == boardId } ?: error("No such board")
        val restore = framePreviews
        // The core validates frame identity, even if every layer is held.
        val requested = restore + (boardId to frameId)
        RegionDocumentOps.paintPlans(doc, requested)
        return renderCompositedThumbnail(board.rect, outW, outH, paperArgb, requested)
    }

    /** Sprite cells contain the current saved scene, including held paint and nearby animation ownership. */
    fun renderSpriteCellThumbnail(boardId: String, cell: Int, outW: Int, outH: Int, paperArgb: Int): IntArray {
        checkStrokeEnded("Cell thumbnails cannot replace a live stroke's display plan")
        require(outW in 1..256 && outH in 1..256) { "Sprite preview dimensions are out of range" }
        val doc = boardDocument ?: error("No board document is attached")
        val board = doc.boards.firstOrNull { it.id == boardId } ?: error("No such board")
        require(board.kind == BoardKind.SPRITE) { "Cell previews require a Sprite board" }
        val rect = SpriteGridMath.cellRect(board, cell)
        // Playback is transient. Cell caches must use saved neighboring frame cursors.
        RegionDocumentOps.paintPlans(doc, emptyMap())
        return renderCompositedThumbnail(rect, outW, outH, paperArgb, emptyMap())
    }

    private fun renderCompositedThumbnail(rect: RectPx, outW: Int, outH: Int, paperArgb: Int,
                                         requested: Map<String, String>): IntArray {
        val restore = framePreviews
        val w = outW * THUMB_SUPERSAMPLE
        val h = outH * THUMB_SUPERSAMPLE
        val bindings = IntArray(2)
        val viewport = IntArray(4)
        GLES30.glGetIntegerv(GLES30.GL_DRAW_FRAMEBUFFER_BINDING, bindings, 0)
        GLES30.glGetIntegerv(GLES30.GL_READ_FRAMEBUFFER_BINDING, bindings, 1)
        GLES30.glGetIntegerv(GLES30.GL_VIEWPORT, viewport, 0)
        val scissor = GLES30.glIsEnabled(GLES30.GL_SCISSOR_TEST)
        try {
            setFramePreviews(requested)
            thumbTexOfSize(w, h)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            attach(thumbTex)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            val matrix = floatArrayOf(2f / rect.w, 0f, 0f, 0f, 2f / rect.h, 0f,
                -1f - 2f * rect.x / rect.w, -1f - 2f * rect.y / rect.h, 1f)
            draw(w, h, matrix, paperArgb, fbo)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            val bytes = w * h * 4
            val buf = boardThumbReadback?.takeIf { it.capacity() >= bytes }
                ?: ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()).also { boardThumbReadback = it }
            buf.clear()
            GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Board preview readback failed" }
            val pixels = ByteArray(bytes)
            buf.rewind(); buf.get(pixels)
            return Thumbnails.downsample(pixels, w, h, THUMB_SUPERSAMPLE)
        } finally {
            setFramePreviews(restore)
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, bindings[0])
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, bindings[1])
            GLES30.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
            if (scissor) GLES30.glEnable(GLES30.GL_SCISSOR_TEST) else GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        }
    }
    fun setLayerVisible(id: String, visible: Boolean) {
        paintWaitingTileStroke()
        requireLocalPaint()
        layers[id]?.visible = visible }

    /**
     * How a layer composites over the ones beneath it (JB-2.20b). All 27 [BlendMode]s are supported;
     * a stack in which every visible layer is NORMAL stays on the fixed-function path, and one
     * non-NORMAL layer sends the whole stack down [drawComposited].
     */
    fun setLayerBlend(id: String, mode: BlendMode) {
        paintWaitingTileStroke()
        requireLocalPaint()
        layers[id]?.blend = mode }
    fun layerBlend(id: String): BlendMode = layers[id]?.blend ?: BlendMode.NORMAL
    fun tileCount(id: String): Int = layers[id]?.let { physicalDisplayTiles(it, null).size } ?: 0

    /**
     * The cels [layer] shows now: its own plane and each animation board's current frame (null: it has no frames, all of
     * it shows). Clear empties these; the frames nobody is looking at keep their paint, with lines or without.
     */
    private fun shownCels(layer: Layer): Set<String>? = layer.plan?.takeIf { it.frames.isNotEmpty() }?.let { p -> p.physicalCelIds + p.roots.map { it.celId } }

    /**
     * Clear drawing: what shows on every layer of [ids], ONE undo step. Masks, locked layers and other frames are the
     * caller's to leave out or keep.
     */
    fun clearLayers(ids: List<String>) {
        paintWaitingTileStroke()
        requireLocalPaint()
        beforeLayerWrite?.invoke(null)
        var steps = 0
        for (id in ids) {
            val last = undo.peekUndo()
            clearLayer(id)
            if (undo.peekUndo() !== last) steps++
        }
        if (steps > 1) undo.mergeNewest(steps)
    }

    /** Empties a layer as one undoable step. */
    fun clearLayer(id: String) {
        paintWaitingTileStroke()
        requireLocalPaint()
        settleLift()
        // A wash still wet goes into the layer first, so it is cleared (and undone) with the rest: printed later it came
        // back into the empty layer, or only the tiles that had held paint before it were cleared (edge hunt 12-22).
        beforeLayerWrite?.invoke(id)
        val layer = storeOf(id) ?: return
        val shown = shownCels(layer)
        if (!layer.isMask && nativeLines.itemPlanes().any { it.layerId == id && (shown == null || it.celId in shown) }) { clearLayerWithLines(layer, shown); return }
        if (layer.planes().all { (_, p) -> p.values.all { it.isEmpty() } }) { replaceTiles(id,visibleTiles(layer).keys.associateWith{null}); return }
        // A layer with media: its payload is emptied in the same step as its look, or the next look render brings it back.
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        for ((plane, p) in layer.planes()) if (shown == null || plane == null || plane in shown) p.forEach { (store, tiles) ->
            tiles.forEach { (k, t) -> changes.add(UndoLog.TileChange(MediaStores.id(id, store), k, t, null, plane)) }
        }
        layer.floats.clear()
        if (shown == null) layer.celFloats.clear() else layer.celFloats.keys.removeAll(shown)
        forgetAgreements(id)
        undo.push(UndoLog.Step(changes))
        if (replaceTiles(id, visibleTiles(layer).keys.associateWith { null }) > 0) undo.mergeNewest(2)
        reportMediaRestored(changes)
    }

    // ── tile I/O (save, open, export — JB-0.08) ─────────────────────────────

    /**
     * True between [beginStroke] and [endStroke]/[cancelStroke]. The stroke in flight lives only in
     * the stroke buffer, not in any tile, so a snapshot taken now would silently leave it out:
     * autosave checks this and waits for the stroke to end instead (JB-0.08b).
     */
    val strokeInProgress: Boolean get() = strokeLayer != null

    /** Layer ids, bottom → top. */
    fun layerIds(): List<String> = layers.keys.toList()

    /** JBO-10: whether the layer holds any paint tile, without settling anything (safe as a stroke begins). */
    fun hasTiles(layerId: String): Boolean = storeOf(layerId)?.let { l ->
        l.tiles.isNotEmpty() || publishedPaint?.recorded?.planes?.keys?.any { it.first == l.id } == true } == true

    /**
     * What is on the page, in a word for the log, or null when there is nothing at all: one layer, never painted on or
     * painted and undone, no mask, words, lines or boards, and no stroke under way. Paint rubbed out again is still paint
     * here: a wrong "blank" is the answer to avoid.
     */
    fun whatIsOnThePage(): String? {
        val planes = layers.values.flatMap { it.planes() }
        return when {
            strokeInProgress || mediaStrokeInProgress || watercolourAnimating -> "a stroke"
            layers.size > 1 -> "layers"
            // The page itself is a canvas board from the first save on.
            boardDocument?.boards.orEmpty().let { b -> b.size > 1 || b.any { it.kind != BoardKind.CANVAS } } -> "boards"
            recordedScene?.hasContent == true || nativeLines.itemPlanes().isNotEmpty() -> "lines"
            layers.values.any { it.mask != null } -> "a mask"
            layers.values.any { it.text != null } -> "words"
            // Paint in Select's hand (just pasted, or being moved) is out of its layer's tiles until it is let go.
            lift?.lifted?.isNotEmpty() == true -> "paint"
            layers.values.any { l -> l.tiles.isNotEmpty() || l.cels.values.any { it.isNotEmpty() } } -> "paint"
            planes.any { (_, p) -> p.values.any { it.isNotEmpty() } } -> "wet paint"
            else -> null
        }
    }

    /** Keys of every tile a layer has (sparse). */
    fun tileKeys(layerId: String): List<Long> {
        settleWatercolourFade()
        settleLift()
        val layer = storeOf(layerId) ?: return emptyList()
        return if (publishedPaint?.recorded?.planes?.keys?.any { it.first == layer.id } == true)
            visibleTiles(layer).keys.toList() else layer.tiles.keys.toList()
    }

    /**
     * Every tile of [layerId] the screen draws: the shared plane's and, on a layer with animation frames, the tiles of the
     * frames that show ([tileKeys] lists the shared plane's alone there). What [readTile] can read. Bench only so far.
     */
    fun visibleTileKeys(layerId: String): List<Long> {
        settleWatercolourFade()
        settleLift()
        val layer = storeOf(layerId) ?: return emptyList()
        return visibleTiles(layer).keys.toList()
    }

    /**
     * A tile's pixels: 256×256 premultiplied RGBA8, 262,144 bytes, row 0 = the tile's TOP document
     * row (no flip needed). Null if the tile does not exist.
     */
    fun readTile(layerId: String, key: Long): ByteArray? {
        paintWaitingTileStroke()
        settleWatercolourFade()
        settleLift()
        val store=storeOf(layerId) ?: return null
        val tex = visibleTiles(store)[key] ?: return null
        return readTexture(tex)
    }

    /** One RGBA8 tile texture read back (premultiplied, [size]² · 4 bytes). */
    private fun readTexture(tex: Int): ByteArray {
        val buf = tileReadback
        buf.clear()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        attach(tex)
        try {
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                "tile framebuffer is unavailable"
            }
            GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            val error = GLES30.glGetError()
            check(error == GLES30.GL_NO_ERROR) { "tile readback failed (GL $error)" }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        val out = ByteArray(size * size * 4)
        buf.rewind()
        buf.get(out)
        return out
    }

    /**
     * One pixel of a layer at a DOCUMENT point, as 4 premultiplied RGBA8 bytes, or null where the layer has no tile (JB-2.03a: the
     * eyedropper reads one pixel per move, not a whole 256 KB tile).
     */
    fun readPixel(layerId: String, docX: Int, docY: Int): ByteArray? {
        paintWaitingTileStroke()
        val tx = Math.floorDiv(docX, size)
        val ty = Math.floorDiv(docY, size)
        val store=storeOf(layerId) ?: return null
        val tex = visibleTiles(store)[Tiles.key(tx,ty)] ?: return null
        val buf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        attach(tex)
        GLES30.glReadPixels(docX - tx * size, docY - ty * size, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        val out = ByteArray(4)
        buf.rewind()
        buf.get(out)
        return out
    }

    /**
     * Sets a tile's pixels (same layout as [readTile]). For loading a document: NOT undoable, and it
     * clears nothing else. Creates the layer and the tile if needed.
     */
    fun writeTile(layerId: String, key: Long, rgba: ByteArray) {
        paintWaitingTileStroke()
        requireLocalPaint()
        require(rgba.size == size * size * 4) { "tile must be ${size * size * 4} bytes, got ${rgba.size}" }
        val layer = storeOrCreate(layerId)
        uploadOpened(layer.tiles.getOrPut(key) { newLayerTile() }, rgba)
    }

    /**
     * A tile of a drawing being opened. A driver often only promises a texture's storage and finds none when the pixels
     * arrive: that upload is refused here, or the tile would open as a hole.
     */
    private fun uploadOpened(tex: Int, rgba: ByteArray) = refusingShortUpload { uploadTile(tex, rgba) }

    private inline fun refusingShortUpload(upload: () -> Unit) {
        for (i in 0 until 8) if (GLES30.glGetError() == GLES30.GL_NO_ERROR) break   // an earlier pass's, not this upload's
        upload()
        if (GLES30.glGetError() == GLES30.GL_OUT_OF_MEMORY) throw GraphicsMemoryException("The phone has no graphics memory for this drawing")
    }

    /**
     * Replaces some of a layer's tiles as ONE undoable step — for everything that edits pixels
     * without a brush: fill, lasso fill, moving a selection (JB-2.06b, 2.07b, 2.05). A null value
     * deletes that tile. Same layout as [readTile]. Copy-on-write like [endStroke]: the old texture
     * becomes the undo snapshot, so nothing is copied. Returns how many tiles changed.
     *
     * [wrappedBoardId]: the armed Tile board this replacement painted (the fill pen), marked tiled in the same undo step.
     *
     * [fill]: the fill pen's shape and paint. On a plane that holds editable lines or pixel slabs the fill is kept as a
     * pixel slab in time order (its mask coverage x colour x opacity, with the mode's operator) beside the composited
     * tiles. Any OTHER write on a tile some item crosses is refused here, before anything changes: it would break
     * "tile = base + items" (editable lines v1.2).
     */
    fun replaceTiles(layerId: String, tiles: Map<Long, ByteArray?>, wrappedBoardId: String? = null, fill: FillRequest? = null): Int {
        requireLocalPaint()
        settleLift()
        checkStrokeEnded("replaceTiles during a stroke would be undone out of order")
        beforeLayerWrite?.invoke(layerId)
        val layer = storeOf(layerId) ?: error("no layer $layerId")
        for (rgba in tiles.values) {
            require(rgba == null || rgba.size == size * size * 4) { "tile must be ${size * size * 4} bytes" }
        }
        // The planes that hold items and that this write reaches.
        val itemPlanes = LinkedHashSet<LinePlane>()
        if (!layer.isMask && nativeLines.hasItemsOnLayer(layer.id)) {
            for (key in tiles.keys) {
                val slices = layer.plan?.tileSlices(key) ?: listOf(RegionTileSlice(RegionPlane(""), RegionTileRect(0, 0, size, size)))
                for (celId in slices.map { it.plane.celId }.toSet()) {
                    val plane = linePlane(layer, layer.sharedCel?.let { celId })
                    if (!nativeLines.hasItems(plane)) continue
                    check(fill != null || !nativeLines.isCrossed(plane, key)) {
                        "Those pixels belong to editable lines, so they can't be replaced like this yet"
                    }
                    itemPlanes += plane
                }
            }
        }
        val changes=ArrayList<UndoLog.TileChange<Int>>()
        val slabs=ArrayList<UndoLog.SlabChange<Int>>()
        // DRG-c: a fill handed a pending line (setPendingLines) is kept as that line, or lines (one per symmetry copy, one
        // group), in this same step. Without one, or when the line is refused, it is pixels (a slab on a plane with items).
        if (fill == null) pendingLine = null
        var items = PendingItems.NONE
        try {
            for((key,rgba) in tiles) {
                val source=rgba?.let{uploadTile(newLayerTile(),it)}
                try {
                    val slices=layer.plan?.tileSlices(key) ?: listOf(RegionTileSlice(RegionPlane(""),RegionTileRect(0,0,size,size)))
                    for((plane,owned) in slices.groupBy{it.plane.celId}) {
                        val cel=layer.sharedCel?.let{plane}
                        val before=planeTiles(layer,cel)[key]
                        if(before==null && rgba==null)continue
                        val full=owned.size==1 && owned[0].rect==RegionTileRect(0,0,size,size)
                        if(rgba==null && full) {changes.add(UndoLog.TileChange(layer.id,key,before,null,cel));continue}
                        val after=newLayerTile()
                        changes.add(UndoLog.TileChange(layer.id,key,before,after,cel))
                        initializeTile(after,before,layer.startsWhite)
                        for(slice in owned) {
                            if(source!=null)copyTextureRect(source,after,slice.rect)else {
                                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,copyFbo);attach(after)
                                GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                                val r=slice.rect;GLES30.glScissor(r.x,r.y,r.w,r.h)
                                val bg=if(layer.startsWhite)1f else 0f;GLES30.glClearColor(bg,bg,bg,bg);GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                            }
                        }
                    }
                }finally{source?.let(::recycleLayerTex)}
            }
            if (fill != null) items = commitPendingLine(layer, changes, fill = true)
            if (fill != null && itemPlanes.isNotEmpty() && items.lines.isEmpty()) slabs += fillSlabs(layer, itemPlanes, changes, fill)
        }catch(e:Throwable){
            changes.forEach{it.after?.let(::recycleLayerTex)}
            items.slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        finally{GLES30.glDisable(GLES30.GL_SCISSOR_TEST);GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0)}
        // The fill's slabs go in first (all or nothing), then the tiles, which cannot fail (H5).
        if (slabs.isNotEmpty()) try { applyItemChanges(slabs, emptyList(), forward = true) } catch (e: Throwable) {
            changes.forEach { it.after?.let(::recycleLayerTex) }
            slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            items.slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        // The fill's lines likewise go in before its tiles, as a stroke's do ([endStroke]).
        try { installPendingItems(items) } catch (e: Throwable) {
            changes.forEach { it.after?.let(::recycleLayerTex) }
            items.slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        changes.forEach{put(it.layerId,it.key,it.after,it.celId)}
        if(changes.isNotEmpty()) {
            val beforeDoc=boardDocument
            val afterDoc=if(wrappedBoardId != null && beforeDoc != null) BoardDocumentOps.markWrappedStroke(beforeDoc,wrappedBoardId) else beforeDoc
            if(afterDoc != beforeDoc && afterDoc != null) setBoardDocument(afterDoc)
            undo.push(UndoLog.Step(changes + settlePlainWrites(changes),documentBefore=beforeDoc?.takeIf { it != afterDoc },documentAfter=afterDoc?.takeIf { it != beforeDoc },
                lines = items.lines, slabs = slabs + items.slabs))
        }
        return changes.size
    }

    /**
     * The slab changes for a fill on planes that hold items: per plane one slab at its next seq with a tile for every tile
     * the fill changed there (the mask's own pixels, uploaded), and the base of any tile no item had crossed yet. Nothing
     * is applied to NativeLines here; the textures made are owned by the returned changes.
     */
    private fun fillSlabs(layer: Layer, planes: Set<LinePlane>, changes: List<UndoLog.TileChange<Int>>, fill: FillRequest): List<UndoLog.SlabChange<Int>> {
        val units = MaskPaint.units(fill.mask, fill.argb, fill.opacity, fill.shade)
        val out = ArrayList<UndoLog.SlabChange<Int>>()
        try {
            for (plane in planes) {
                val seq = nativeLines.nextSeq(plane)
                for (c in changes) {
                    if (linePlane(layer, c.celId) != plane) continue
                    val bytes = units[c.key] ?: continue
                    if (!nativeLines.isCrossed(plane, c.key)) {
                        c.before?.let(::copyOfTile)?.let { copy ->
                            out += UndoLog.SlabChange(layer.id, c.celId, c.key, 0L, null, UndoLog.SlabValue(copy, "normal"))
                        }
                    }
                    out += slabTile(layer, c.celId, plane, c.key, uploadTile(newLayerTile(), bytes), fill.operator, seq)
                }
            }
        } catch (e: Throwable) {
            out.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        return out
    }

    private fun uploadTile(tex: Int, rgba: ByteArray): Int {
        val buf = ByteBuffer.allocateDirect(rgba.size).order(ByteOrder.nativeOrder())
        buf.put(rgba).rewind()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex
    }

    /** Empties the whole document (all layers, all undo). For "open another document". */
    /**
     * Counts drawings: moves on each time [resetDocument] empties the engine for another one. The realistic-paint window
     * and media atlas note it when they place and refuse to write back once it has moved, so one drawing's live paint can
     * never land in the next (audit 2026-10-18 backstop; the canvas already lets that state go before a reset).
     */
    var documentGeneration: Long = 0L
        private set

    fun resetDocument() {
        paintWaitingTileStroke()
        settleLift()
        check(!resettingJointPaint) { "Finish joint retirement before resetting the drawing" }
        documentGeneration += 1
        resetJointPaint(RecordedScene.ResetMode.SAME_CONTEXT)
        cancelStroke()
        releaseRecordedScene()
        mediaStroke = null; mediaStrokeHeld.clear(); agreedLook.clear()
        undo.clear()
        nativeLines.textures().forEach(::recycleLayerTex); nativeLines.clear()
        layers.values.forEach { l -> l.ownedTextures().forEach(::recycleLayerTex); l.mask?.ownedTextures()?.forEach(::recycleLayerTex) }
        layers.clear()
        boardDocument = null
        tilePreviewRect = null
        clipMovePreview = null
        framePreviews = emptyMap()
        tweenPreviews.clear()
    }

    fun layerOpacity(id: String): Float = layers[id]?.opacity ?: 1f
    fun layerVisible(id: String): Boolean = layers[id]?.visible ?: true

    /** Metadata is renderer-independent. This backend implements PAINT planes; vectors use the same board model. */
    fun setBoardDocument(doc: JbDocument) {
        requireLocalPaint()
        settleLift()
        checkStrokeEnded("A board cannot change during a stroke")
        if(clipMovePreview != null) { clipMovePreview=null; layers.values.forEach(::invalidateProjection) }
        val errors=DocOps.validate(doc); require(errors.isEmpty()) { errors.joinToString("; ") }
        require(doc.layers.all { it.kind.hasPixels && it.animatedIn==null }) { "This renderer paints raster layers" }
        val previews = framePreviews.filter { (boardId, frameId) ->
            doc.boards.any { it.id == boardId && it.kind == BoardKind.ANIMATION && (frameId == RegionDocumentOps.BLANK_PREVIEW || it.frames.any { f -> f.id == frameId }) }
        }
        // Validate all plans before changing any live layer.
        val plans = RegionDocumentOps.paintPlans(doc, previews)
        for (meta in doc.layers) {
            val layer=layers[meta.id] ?: error("No live layer ${meta.id}")
            val shared=meta.sharedCelId ?: meta.cels.single().id
            if (layer.sharedCel==null) {
                layer.sharedCel=shared; layer.cels[shared]?.let { layer.tiles.putAll(it) }; layer.cels[shared]=layer.tiles
                nativeLines.rename(LinePlane(layer.id, null), LinePlane(layer.id, shared))
            }
            check(layer.sharedCel==shared) { "Shared paint identity cannot silently change" }
            meta.cels.forEach { layer.cels.getOrPut(it.id) { HashMap() } }
            val plan=plans.getValue(meta.id)
            if(layer.plan?.frames!=plan.frames)invalidateProjection(layer)
            layer.plan=plan
        }
        boardDocument=doc
        framePreviews=previews
        if(doc.boards.none { it.id == tileBoardId && it.kind == BoardKind.CANVAS }) { tileBoardId=null; tilePreviewRect=null }
        if(doc.boards.none { it.id == onionBoardId && it.kind == BoardKind.ANIMATION }) onionBoardId=null
    }

    /** C8: display-only translated cels while dragging. Physical stores, saved geometry and Undo stay unchanged. */
    fun setClipMovePreview(boardId: String?, destination: RectPx?) {
        checkStrokeEnded("Lift the pen before moving a clip")
        val doc=boardDocument ?: return
        val requested=if(boardId != null && destination != null) boardId to destination else null
        if(requested == clipMovePreview) return
        val preview=if(requested == null) doc else AnimationBoardOps.previewMove(doc,requested.first,requested.second.x,requested.second.y)
        val plans=RegionDocumentOps.paintPlans(preview,emptyMap())
        for((id,plan) in plans) { val l=layers.getValue(id); invalidateProjection(l); l.plan=plan }
        clipMovePreview=requested
    }

    /** Switch display planes only. Paint always begins on the document's saved frame. */
    fun setFramePreviews(frames: Map<String, String>) {
        requireLocalPaint()
        checkStrokeEnded("Playback cannot change during a stroke")
        val doc = boardDocument
        if (doc == null) { require(frames.isEmpty()) { "No board document is attached" }; return }
        if(clipMovePreview != null) setClipMovePreview(null,null)
        val requested = frames.toMap()
        if (requested.isEmpty()) clearTweenPreviews()
        if (requested == framePreviews) return
        val timer = phaseTimer; val began = if (timer != null) System.nanoTime() else 0L
        try { applyFramePreviews(doc, requested) } finally { if (timer != null) timer("setFramePreviews", (System.nanoTime() - began) / 1e6) }
    }
    private fun applyFramePreviews(doc: JbDocument, requested: Map<String, String>) {
        val plans = RegionDocumentOps.paintPlans(doc, requested)
        for ((id, plan) in plans) {
            val layer = layers.getValue(id)
            if (layer.plan?.frames != plan.frames) invalidateProjection(layer)
            layer.plan = plan
        }
        framePreviews = requested
    }

    /** Execute bounded physical copies/drops, then publish metadata and all pixels as ONE history step. */
    /**
     * One board edit as ONE undo step. Returns a sentence when editable lines had to become pixels for it (v1.2 H4: the
     * edit rewrites pixels under their items, so the affected planes are flattened in the same step), else null.
     */
    fun applyBoardChange(change: RegionChange): String? {
        requireLocalPaint()
        checkStrokeEnded("Check failed.")
        // A new name, a lock or a frame's timing moves no pixel and no frame: the wash on the wet sheet stays wet
        // (Codex audit R2-JB-02, 2026-11-15: every board edit dried and printed it).
        if (BoardChangePaint.writes(change, layers.mapValues { it.value.plan?.frames }, framePreviews)) beforeLayerWrite?.invoke(null)
        if(clipMovePreview != null) setClipMovePreview(null,null)
        val before=boardDocument ?: error("No board document is attached")
        // A runtime marker is untrusted input. Validate against the actual engine
        // document before preparing the board transaction's textures/items/history.
        val duplicateCopies = cc.joycreator.joybrush.core.doc.FrameDuplicatePlan.validate(before, change)
        if (duplicateCopies != null) check(lift == null) {
            "Finish moving the selection before duplicating this frame"
        }
        val errors=DocOps.validate(change.doc); require(errors.isEmpty()){errors.joinToString("; ")}
        require(change.doc.layers.map{it.id}==before.layers.map{it.id}) { "Board edits cannot replace the layer stack" }
        require(change.doc.layers.all { it.kind.hasPixels && it.animatedIn == null }) {
            "This renderer paints raster layers"
        }
        val editableCopies = duplicateCopies.orEmpty().mapNotNull { copy ->
            // The joint/captured publisher needs its own transaction adapter. A
            // NativeLines snapshot must never stand in for that authoritative source.
            check(recordedScene == null) { "Duplicating recorded artwork needs the joint board publisher" }
            val source = LinePlane(copy.layerId, copy.fromCelId)
            if (!nativeLines.hasItems(source) && nativeLines.bases(source).isEmpty()) return@mapNotNull null
            for (record in nativeLines.lines(source)) {
                require(record.capturedPhysicalSource == null) { "Duplicating captured line sources is not available yet" }
                val brush = checkNotNull(nativeLines.brush(record.brushId)) { "Missing frozen frame brush" }
                require(brush.id == record.brushId && BrushValidate.validate(brush).isEmpty()) {
                    "Invalid frozen frame brush"
                }
            }
            PreparedLinePlaneCopy.capture(nativeLines, source, LinePlane(copy.layerId, copy.toCelId))
        }
        val copiedFootprints = editableCopies.flatMap { it.footprints.entries }.associate { it.toPair() }
        // Editable lines (v1.2 H4): planes whose pixels this edit rewrites, or whose region moves, lose their items in
        // this same step; their tiles stay, so the lines become those pixels. Nothing is applied until the edit publishes.
        val flatten = BoardItemFlatten.plan(nativeLines.itemPlanes(), change, before) { nativeLines.crossedKeys(it) }
        var items = LineItems.Changes.NONE
        for (p in flatten.all) layers[p.layerId]?.let { items += LineItems.removal(nativeLines, p, p.layerId, engineCel(it, p)) }
        var itemsApplied = false
        // GPU-to-GPU copies hold original + staged textures, not an image-sized CPU buffer.
        val memory = BoardTransactionMemory<Pair<String, Pair<String?, Long>>>(
            boardSnapshotAllowanceBytes, size.toLong() * size * 4, change.copies.isNotEmpty(),
            BoardTransactionMemory.operation(before, change))
        for (copy in editableCopies) memory.reserveItemCopies(copy.borrowedSourceTextures)
        val planned = HashSet<Pair<String, Pair<String?, Long>>>()
        fun stagedKeys(id: String, cel: String?) = planned.asSequence().filter {
            it.first == id && it.second.first == cel
        }.map { it.second.second }.toList() // bounded by the texture allowance; snapshot before adding keys.
        fun preflight(layer: Layer, source: Map<Long, Int>, destination: Map<Long, Int>, sourceCel: String?, cel: String?,
                      sourceRect: RectPx, destinationRect: RectPx, stagedSource: Boolean = false) {
            val sourcePending = if (stagedSource) stagedKeys(layer.id, sourceCel) else emptyList()
            val destinationPending = stagedKeys(layer.id, cel)
            for (slice in RegionTransferTiles.sparseSlices(sourceRect, destinationRect,
                source.keys.asSequence() + sourcePending.asSequence(), destination.keys.asSequence() + destinationPending.asSequence())) {
                val address = layer.id to (cel to slice.destinationKey)
                if (source[slice.sourceKey] != null || destination[slice.destinationKey] != null || address in planned ||
                    (stagedSource && (layer.id to (sourceCel to slice.sourceKey)) in planned)) {
                    memory.observe(address, destination[slice.destinationKey], true)
                    planned.add(address)
                }
            }
        }
        fun destinationAllowed(id: String, cel: String) {
            require(change.doc.layers.first { it.id == id }.cels.any { it.id == cel }) { "No destination cel $cel" }
        }
        // Same order as execution; later copies can read a clear/copy already staged by this edit.
        for (clear in change.clears) {
            val layer = layers[clear.layerId] ?: error("No layer ${clear.layerId}")
            val store = layer.cels[clear.celId] ?: error("No cel ${clear.celId}")
            preflight(layer, emptyMap(), store, null, clear.celId, clear.rect, clear.rect)
        }
        for (clear in change.maskClears) {
            val mask = layers[clear.layerId]?.mask ?: error("No mask on layer ${clear.layerId}")
            preflight(mask, emptyMap(), mask.tiles, null, null, clear.rect, clear.rect)
        }
        for (copy in change.copies) {
            val layer = layers[copy.layerId] ?: error("No layer ${copy.layerId}")
            val source = layer.cels[copy.fromCelId] ?: error("No source cel ${copy.fromCelId}")
            destinationAllowed(copy.layerId, copy.toCelId)
            if (duplicateCopies != null) for (slice in RegionTransferTiles.sparseSlices(
                    copy.rect, copy.rect, source.keys.asSequence(), emptySequence())) {
                source[slice.sourceKey]?.let { texture ->
                    memory.observe(copy.layerId to (copy.fromCelId to slice.sourceKey), texture, false)
                }
            }
            preflight(layer, source, layer.cels[copy.toCelId].orEmpty(), copy.fromCelId, copy.toCelId,
                copy.rect, copy.rect, stagedSource = true)
        }
        for (transfer in change.transfers) {
            val layer = layers[transfer.layerId] ?: error("No layer ${transfer.layerId}")
            val source = layer.cels[transfer.fromCelId] ?: error("No source cel ${transfer.fromCelId}")
            destinationAllowed(transfer.layerId, transfer.toCelId)
            preflight(layer, source, layer.cels[transfer.toCelId].orEmpty(), transfer.fromCelId, transfer.toCelId,
                transfer.sourceRect, transfer.destinationRect)
        }
        for (transfer in change.maskTransfers) {
            val mask = layers[transfer.layerId]?.mask ?: error("No mask on layer ${transfer.layerId}")
            preflight(mask, mask.tiles, mask.tiles, null, null, transfer.sourceRect, transfer.destinationRect)
        }
        for (drop in change.drops) {
            val layer = layers[drop.layerId] ?: error("No layer ${drop.layerId}")
            val store = layer.cels[drop.celId] ?: error("No cel ${drop.celId}")
            for (key in store.keys.asSequence() + stagedKeys(layer.id, drop.celId).asSequence())
                memory.observe(layer.id to (drop.celId to key), store[key], false)
        }
        val pending=LinkedHashMap<Pair<String,Pair<String?,Long>>,UndoLog.TileChange<Int>>()
        val itemTextures = ArrayList<Int>(editableCopies.sumOf { it.textureCount })
        // R2-JB-03: the realistic-paint state a duplicated frame takes with it (made before anything is published).
        val payloadCopies = ArrayList<UndoLog.TileChange<Int>>()
        var payloadPut = false
        // R2-JB-03, second half: the paint state moved pixels take with them (see movePayload below).
        val payloadStaged = LinkedHashMap<Triple<String, String?, Long>, HashMap<String, Int>>()
        val payloadMade = ArrayList<Int>()
        val payloadMoved = ArrayList<UndoLog.TileChange<Int>>()
        fun trackItemTexture(made: Int): Int {
            try { itemTextures.add(made) } catch (e: Throwable) { recycleLayerTex(made); throw e }
            return made
        }
        var published=false
        var graphicsTouched=false
        fun checkRoom(address: Pair<String, Pair<String?, Long>>, original: Int?) {
            memory.observe(address, original, true)
        }
        fun pendingKeys(id: String, cel: String?) = pending.keys.asSequence().filter {
            it.first == id && it.second.first == cel
        }.map { it.second.second }.toList()
        fun stage(layer: Layer,cel: String,key: Long,source: Int?,rect: RegionTileRect) {
            val address=layer.id to (cel to key)
            val old=pending[address]
            val original=old?.before ?: layer.cels[cel]?.get(key)
            checkRoom(address, original)
            graphicsTouched=true
            val made=newLayerTile()
            try {
                initializeTile(made,old?.after ?: original,false)
                if(source==null) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,copyFbo); attach(made)
                    GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(rect.x,rect.y,rect.w,rect.h)
                    GLES30.glClearColor(0f,0f,0f,0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                } else copyTextureRect(source,made,rect)
                old?.after?.let(::recycleLayerTex)
                pending[address]=UndoLog.TileChange(layer.id,key,original,made,cel)
            } catch(e:Throwable){recycleLayerTex(made); throw e}
        }
        // R2-JB-03, second half: pixels a board edit MOVES (a cell moved or swapped, a board dragged) take their
        // realistic-paint state with them, shifted inside the tiles exactly as the pixels are. Per destination tile a
        // whole new set of stores is staged (copies of what the tile holds, or nothing), the moved rectangle is copied
        // into every store, and the sets go in after the settle, in the same undo step. A tile with no paint state has
        // its look as its ground, so: a set made for a tile that had none starts with that tile's look as its ground,
        // and pixels with no paint state that land on a tile with one bring their look as the ground there and clear
        // the paint under them. Sources are the live stores, as for the pixels (reciprocal moves read the same state).
        fun livePayload(layer: Layer, cel: String?, key: Long): Map<String, Int> {
            // The stores are kept by plane: the layer's own for its shared cel, a frame cel's under its id.
            val plane = planeOf(layer, cel)
            val out = HashMap<String, Int>()
            for ((store, tiles) in (if (plane == null) layer.floats else layer.celFloats[plane]).orEmpty()) tiles[key]?.let { out[store] = it }
            return out
        }
        fun clearPayloadRect(target: Int, rect: RegionTileRect) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(target)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(rect.x, rect.y, rect.w, rect.h)
            GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Board payload clear failed" }
        }
        fun madePayload(store: String, from: Int?): Int {
            graphicsTouched = true
            val made = newPayloadTile(store)
            payloadMade += made
            initializeTile(made, from, false)
            return made
        }
        fun stagedPayload(layer: Layer, cel: String?, key: Long): HashMap<String, Int> =
            payloadStaged.getOrPut(Triple(layer.id, cel, key)) {
                val set = HashMap<String, Int>()
                for ((store, tex) in livePayload(layer, cel, key)) set[store] = madePayload(store, tex)
                // No ground of its own: the look it has before this edit is its ground.
                if (MediaStores.GROUND !in set) set[MediaStores.GROUND] = madePayload(MediaStores.GROUND, planeTiles(layer, cel)[key])
                set
            }
        fun hasPayloadAt(layer: Layer, cel: String?, key: Long) =
            Triple(layer.id, cel, key) in payloadStaged || livePayload(layer, cel, key).isNotEmpty()
        /** [sourceLook]: the source tile's look, which is its ground when it has no paint state. */
        fun movePayload(layer: Layer, fromCel: String?, toCel: String?, slice: TranslatedTileSlice, sourceLook: Int?) {
            if (layer.isMask) return
            val src = livePayload(layer, fromCel, slice.sourceKey)
            if (src.isEmpty() && !hasPayloadAt(layer, toCel, slice.destinationKey)) return
            val set = stagedPayload(layer, toCel, slice.destinationKey)
            for (store in (src.keys + set.keys).toList()) {
                val target = set.getOrPut(store) { madePayload(store, null) }
                val from = src[store] ?: if (store == MediaStores.GROUND) sourceLook else null
                if (from != null) copyTextureRectTranslated(from, target, slice.source, slice.destination)
                else clearPayloadRect(target, slice.destination)
            }
        }
        fun clearPayload(layer: Layer, cel: String?, key: Long, rect: RegionTileRect) {
            if (layer.isMask || !hasPayloadAt(layer, cel, key)) return
            for (target in stagedPayload(layer, cel, key).values) clearPayloadRect(target, rect)
        }
        fun stageTranslated(layer: Layer, cel: String?, slice: TranslatedTileSlice, source: Int?) {
            val key = slice.destinationKey
            val address = layer.id to (cel to key)
            val original = planeTiles(layer, cel)[key]
            // Two absent planes are already equal; do not manufacture empty tiles across a sparse cell.
            if (source == null && original == null && address !in pending) return
            val old = pending[address]
            val target = old?.after ?: run {
                checkRoom(address, original)
                graphicsTouched=true
                val made = newLayerTile()
                try { initializeTile(made, original, layer.startsWhite) }
                catch (e: Throwable) { recycleLayerTex(made); throw e }
                pending[address] = UndoLog.TileChange(layer.id, key, old?.before ?: original, made, cel)
                made
            }
            if (source != null) copyTextureRectTranslated(source, target, slice.source, slice.destination)
            else {
                val rect = slice.destination
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(target)
                GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(rect.x, rect.y, rect.w, rect.h)
                val bg = if (layer.startsWhite) 1f else 0f
                GLES30.glClearColor(bg, bg, bg, bg); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Board tile replacement failed" }
            }
        }
        try {
            for (copy in editableCopies) {
                val rect = checkNotNull(duplicateCopies).single {
                    it.layerId == copy.source.layerId && it.toCelId == copy.destination.celId
                }.rect
                items += copy.materializeWithClippedBases(
                    copyTexture = { source -> trackItemTexture(copyOfTile(source)) },
                    copyBase = { key, source ->
                        // Bases are unconditional source pixels, unlike masked
                        // lines/slabs. Clear the entire independent tile, then
                        // copy only the board-owned intersection. Outside-board
                        // keys remain transparent without trimming raw recipes.
                        val made = allocateInitializedTexture(::newLayerTile, { target ->
                            initializeTile(target, null, false)
                            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) ==
                                GLES30.GL_FRAMEBUFFER_COMPLETE) { "Frame base clear framebuffer is incomplete" }
                            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Frame base clear failed" }
                            for (slice in RegionTransferTiles.sparseSlices(rect, rect,
                                    sequenceOf(key), emptySequence())) {
                                copyTextureRect(source, target, slice.source)
                            }
                        }, ::recycleLayerTex)
                        trackItemTexture(made)
                    },
                )
            }
            for (clear in change.clears) {
                val layer = layers.getValue(clear.layerId)
                for (slice in RegionTransferTiles.sparseSlices(clear.rect, clear.rect, emptySequence(),
                    layer.cels.getValue(clear.celId).keys.asSequence() + pendingKeys(layer.id, clear.celId).asSequence())) {
                    clearPayload(layer, clear.celId, slice.destinationKey, slice.destination)
                    stageTranslated(layer, clear.celId, slice, null)
                }
            }
            for (clear in change.maskClears) {
                val mask = requireNotNull(layers.getValue(clear.layerId).mask)
                for (slice in RegionTransferTiles.sparseSlices(clear.rect, clear.rect, emptySequence(),
                    mask.tiles.keys.asSequence() + pendingKeys(mask.id, null).asSequence())) stageTranslated(mask, null, slice, null)
            }
            for(copy in change.copies) {
                val layer=layers[copy.layerId] ?: error("No layer ${copy.layerId}")
                val source=layer.cels[copy.fromCelId] ?: error("No source cel ${copy.fromCelId}")
                val destination=layer.cels.getOrPut(copy.toCelId){HashMap()}
                // Include destination keys: copying blank source must clear existing owned pixels too.
                for (slice in RegionTransferTiles.sparseSlices(copy.rect, copy.rect,
                    source.keys.asSequence() + pendingKeys(copy.layerId, copy.fromCelId).asSequence(),
                    destination.keys.asSequence() + pendingKeys(copy.layerId, copy.toCelId).asSequence())) {
                    val key = slice.destinationKey
                    val sourceAddress=copy.layerId to (copy.fromCelId to key)
                    val texture=if(sourceAddress in pending)pending.getValue(sourceAddress).after else source[key]
                    stage(layer,copy.toCelId,key,texture,slice.destination)
                }
            }
            for (transfer in change.transfers) {
                val layer = layers.getValue(transfer.layerId)
                // Live stores stay immutable until every reciprocal transfer is staged.
                val source = layer.cels.getValue(transfer.fromCelId)
                for (slice in RegionTransferTiles.sparseSlices(transfer.sourceRect, transfer.destinationRect,
                    source.keys.asSequence(), layer.cels[transfer.toCelId].orEmpty().keys.asSequence() +
                        pendingKeys(layer.id, transfer.toCelId).asSequence())) {
                    movePayload(layer, transfer.fromCelId, transfer.toCelId, slice, source[slice.sourceKey])
                    stageTranslated(layer, transfer.toCelId, slice, source[slice.sourceKey])
                }
            }
            for (transfer in change.maskTransfers) {
                val mask = requireNotNull(layers.getValue(transfer.layerId).mask)
                for (slice in RegionTransferTiles.sparseSlices(transfer.sourceRect, transfer.destinationRect,
                    mask.tiles.keys.asSequence(), mask.tiles.keys.asSequence() + pendingKeys(mask.id, null).asSequence())) {
                    stageTranslated(mask, null, slice, mask.tiles[slice.sourceKey])
                }
            }
            for(drop in change.drops) {
                val layer=layers[drop.layerId] ?: error("No layer ${drop.layerId}")
                val keys = layer.cels[drop.celId].orEmpty().keys.asSequence() + pendingKeys(drop.layerId, drop.celId).asSequence()
                for(key in keys.distinct()) {
                    val tex=layer.cels[drop.celId]?.get(key)
                    val address=layer.id to (drop.celId to key)
                    val old=pending[address]; old?.after?.let(::recycleLayerTex)
                    pending[address]=UndoLog.TileChange(layer.id,key,old?.before ?: tex,null,drop.celId)
                }
            }
            // A duplicated frame's paint stays paint (R2-JB-03): every payload tile of the source frame under the board gets
            // a copy for the new frame, as a duplicated layer's does. Whole tiles: a frame's plane owns only the board's
            // pixels, so what lies outside the board in its payload tiles is never drawn. Cell moves (transfers) still
            // settle: their payload would have to be shifted inside tiles, which is not built.
            for (copy in duplicateCopies.orEmpty()) {
                val layer = layers[copy.layerId] ?: continue
                val r = copy.rect
                for ((store, tiles) in layer.celFloats[copy.fromCelId].orEmpty()) for ((key, tex) in tiles) {
                    val x0 = Tiles.tx(key) * size; val y0 = Tiles.ty(key) * size
                    if (x0 >= r.x + r.w || x0 + size <= r.x || y0 >= r.y + r.h || y0 + size <= r.y) continue
                    val made = newPayloadTile(store)
                    payloadCopies += UndoLog.TileChange(MediaStores.id(copy.layerId, store), key, null, made, copy.toCelId)
                    initializeTile(made, tex, false)
                    graphicsTouched = true
                }
            }
            published=true
            pending.values.forEach { c->put(c.layerId,c.key,c.after,c.celId) }
            setBoardDocument(change.doc)
            applyItemChanges(items.slabs, items.lines, forward = true, footprints = copiedFootprints); itemsApplied = true
            // JB-2.40 slice 3a: payloads are per plane now, so a layer gaining frames keeps them; only tiles whose pixels a
            // board edit moved lose theirs (settled: the look stays, it just can't be re-wetted until slice 3b carries it).
            // Slice 3b for a duplicated frame (R2-JB-03): its copies go in after the settle, in the same step.
            val settled = if (pending.isNotEmpty()) settlePlainWrites(pending.values) else emptyList()
            payloadPut = true
            payloadCopies.forEach { c -> put(c.layerId, c.key, c.after, c.celId) }
            payloadCopies.forEach { c -> MediaStores.parse(c.layerId)?.let { (owner, _) -> agree(owner, c.key, c.celId) } }
            // The moved paint state: each staged store takes its tile's place. What the settle just dropped from that
            // place is its `before`, so the step holds ONE change per store tile and undo puts the old paint back.
            val dropped = HashMap<Triple<String, String?, Long>, UndoLog.TileChange<Int>>()
            for (c in settled) dropped[Triple(c.layerId, c.celId, c.key)] = c
            for ((at, set) in payloadStaged) {
                val owner = layers[at.first] ?: continue
                val plane = planeOf(owner, at.second)   // as the settle's changes and the agreements name it
                for ((store, tex) in set) {
                    val id = MediaStores.id(at.first, store)
                    val was = dropped.remove(Triple(id, plane, at.third))?.before ?: livePayload(owner, at.second, at.third)[store]
                    payloadMoved += UndoLog.TileChange(id, at.third, was, tex, plane)
                }
            }
            payloadMoved.forEach { c -> put(c.layerId, c.key, c.after, c.celId) }
            if (payloadStaged.isNotEmpty()) mediaClock++
            for (at in payloadStaged.keys) layers[at.first]?.let { owner ->
                val plane = planeOf(owner, at.second)
                agree(at.first, at.third, plane)
                // Stamped like any written tile: the paint room takes an unstamped tile as the oldest and flattens it first.
                mediaWritten[Triple(at.first, plane, at.third)] = mediaClock
            }
            // Whoever holds a copy of these tiles (the media window, the atlas) reloads them, as after an undo: it must
            // not write its old copy back over the moved paint.
            if (payloadMoved.isNotEmpty() || payloadCopies.isNotEmpty()) reportMediaRestored(payloadMoved + payloadCopies)
            val settledKept = settled.filter { Triple(it.layerId, it.celId, it.key) in dropped }
            if(before!=change.doc || pending.isNotEmpty() || items.lines.isNotEmpty() || items.slabs.isNotEmpty())
                undo.push(UndoLog.Step(pending.values.toList() + settledKept + payloadMoved + payloadCopies,
                    documentBefore=before,documentAfter=change.doc, lines = items.lines, slabs = items.slabs))
        } catch(e:Throwable) {
            // Restore every published address before releasing prepared textures.
            if(itemsApplied) applyItemChanges(items.slabs, items.lines, forward = false)
            if(payloadPut) payloadCopies.forEach { c -> put(c.layerId, c.key, null, c.celId) }
            payloadMoved.forEach { c -> put(c.layerId, c.key, c.before, c.celId) }
            if(published) { pending.values.forEach{c->put(c.layerId,c.key,c.before,c.celId)}; setBoardDocument(before) }
            pending.values.forEach { c->c.after?.let(::recycleLayerTex) }
            payloadCopies.forEach { c -> c.after?.let(::recycleLayerTex) }
            payloadMade.forEach(::recycleLayerTex)
            itemTextures.forEach(::recycleLayerTex)
            throw e
        } finally { if(graphicsTouched) { GLES30.glDisable(GLES30.GL_SCISSOR_TEST); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0) } }
        // Only lines that stay as pixels are said; a dropped frame's lines went with the frame the person deleted.
        return BoardItemFlatten.sentence(flatten.flattened.mapNotNull { p -> before.layers.firstOrNull { it.id == p.layerId }?.name })
    }

    fun celTileKeys(layerId: String,celId: String): List<Long> {
        settleWatercolourFade()
        settleLift()
        val layer = layers[layerId] ?: return emptyList()
        return physicalDisplayTiles(layer, planeOf(layer, celId)).keys.toList()
    }
    fun writeCelTile(layerId: String,celId: String,key: Long,rgba: ByteArray) {
        paintWaitingTileStroke()
        requireLocalPaint()
        require(rgba.size==size*size*4)
        val layer=layers[layerId] ?: error("No live layer $layerId")
        val store=layer.cels[celId] ?: error("No live cel $celId")
        uploadOpened(store.getOrPut(key){newLayerTile()},rgba); invalidateProjection(layer)
    }
    fun readCelTile(layerId: String,celId: String,key: Long): ByteArray? {
        paintWaitingTileStroke()
        settleWatercolourFade()
        settleLift()
        val layer = layers[layerId] ?: return null
        return readTextureTile(physicalDisplayTiles(layer, planeOf(layer, celId))[key])
    }

    /**
     * One tile a save may read: a cel's picture tile ([readCelTile]), a tile of a store by its id (a mask: [readTile]),
     * or a paint store tile ([readMediaTile]).
     */
    class TileAsk private constructor(internal val layerId: String, internal val celId: String?, internal val key: Long,
                                      internal val store: String?, internal val plane: String?, internal val kind: Int) {
        companion object {
            fun cel(layerId: String, celId: String, key: Long) = TileAsk(layerId, celId, key, null, null, 0)
            fun store(storeId: String, key: Long) = TileAsk(storeId, null, key, null, null, 1)
            fun media(layerId: String, store: String, key: Long, plane: String?) = TileAsk(layerId, null, key, store, plane, 2)
        }
    }

    private var tileHasher: TileHasher? = null
    private var tileHasherEpoch = -1L

    /**
     * A fingerprint of each asked tile's content, computed on the graphics chip without reading the tile back
     * ([TileHasher], [cc.joycreator.joybrush.core.paint.TileFingerprint]): a tile whose fingerprint is the one it had when
     * it was last read holds the same bytes, and a save need not read it again. An entry is null for a tile that does not
     * exist. Null altogether when this phone's driver cannot do it: the caller reads every tile.
     */
    fun tilePrints(asks: List<TileAsk>): Array<cc.joycreator.joybrush.core.paint.TileFingerprint.Print?>? {
        if (asks.isEmpty()) return emptyArray()
        paintWaitingTileStroke()
        settleWatercolourFade()
        settleLift()
        val found = IntArray(asks.size)
        val bytes = BooleanArray(asks.size)
        for ((i, a) in asks.withIndex()) {
            val tex: Int? = textureOf(a)
            found[i] = tex ?: 0
            bytes[i] = a.kind != 2 || a.store == MediaStores.GROUND
        }
        val present = found.indices.filter { found[it] != 0 }
        if (tileHasherEpoch != physicalContextEpoch) { tileHasher = null; tileHasherEpoch = physicalContextEpoch }   // names of a dead context are forgotten
        val hasher = tileHasher ?: TileHasher(size).also { tileHasher = it }
        val prints = hasher.prints(IntArray(present.size) { found[present[it]] }, BooleanArray(present.size) { bytes[present[it]] }) ?: return null
        val out = arrayOfNulls<cc.joycreator.joybrush.core.paint.TileFingerprint.Print>(asks.size)
        for ((n, i) in present.withIndex()) out[i] = prints[n]
        return out
    }

    /** The texture that holds [a] now, or null when there is no such tile. GL thread. */
    private fun textureOf(a: TileAsk): Int? = when (a.kind) {
        0 -> layers[a.layerId]?.let { physicalDisplayTiles(it, planeOf(it, a.celId))[a.key] }
        1 -> storeOf(a.layerId)?.let { visibleTiles(it)[a.key] }
        else -> mediaTile(a.layerId, a.store!!, a.key, a.plane)
    }

    // ── JBX-36 S2: a save's tiles frozen on the graphics chip, then read back a batch at a time ──
    //
    // The one change here is a COPY: nothing the drawing holds is written. A save copies every tile it must read into a
    // pooled texture of the same format in the one GL task it already takes, and the drawing is then free to change while
    // the copies are read back over the next frames and written to the file. Each copy goes back to the pool once read.

    private var freezeFbo = 0
    private var freezeFboEpoch = -1L

    /**
     * Copies of tiles taken for one save ([freezeTiles]). GL thread only. [take] reads one copy back (the bytes
     * [readCelTile], [readTile] or [readMediaTile] would have given at the freeze) and lets it go; [dropAll] lets the
     * rest go. After the graphics restart nothing can be read: [take] throws and [dropAll] forgets.
     */
    inner class FrozenTiles internal constructor(private val texs: IntArray, private val halves: BooleanArray, private val epoch: Long) {
        val count: Int get() = texs.size

        fun take(i: Int): ByteArray {
            check(epoch == physicalContextEpoch) { "the graphics restarted while the drawing was being saved" }
            val tex = texs[i]
            check(tex != 0) { "that tile of the save was already read" }
            texs[i] = 0
            try {
                return if (halves[i]) readStoreTexture(tex) else (readTextureTile(tex) ?: error("a tile of the save could not be read"))
            } finally { recycleLayerTex(tex) }
        }

        fun dropAll() {
            if (epoch != physicalContextEpoch) { texs.fill(0); return }
            for (i in texs.indices) if (texs[i] != 0) { recycleLayerTex(texs[i]); texs[i] = 0 }
        }
    }

    /**
     * Copies each asked tile, on the graphics chip, for a save that reads them back later ([FrozenTiles]). Null when a
     * tile is gone or a copy cannot be made (no graphics memory for it): nothing is held, and the caller reads the old way.
     */
    fun freezeTiles(asks: List<TileAsk>): FrozenTiles? {
        paintWaitingTileStroke()
        settleWatercolourFade()
        settleLift()
        if (freezeFboEpoch != physicalContextEpoch) { freezeFbo = 0; freezeFboEpoch = physicalContextEpoch }
        if (freezeFbo == 0) { val f = IntArray(1); GLES30.glGenFramebuffers(1, f, 0); freezeFbo = f[0] }
        val out = IntArray(asks.size)
        val halves = BooleanArray(asks.size)
        try {
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* an older error is not this copy's */ }
            for ((i, a) in asks.withIndex()) {
                val src = textureOf(a) ?: throw IllegalStateException("a tile to save is gone")
                val half = a.kind == 2 && a.store != MediaStores.GROUND
                val dst = if (half) newFloatTile() else newLayerTile()
                out[i] = dst
                halves[i] = half
                GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, fbo)
                GLES30.glFramebufferTexture2D(GLES30.GL_READ_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, src, 0)
                GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, freezeFbo)
                GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, dst, 0)
                GLES30.glBlitFramebuffer(0, 0, size, size, 0, 0, size, size, GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST)
                val error = GLES30.glGetError()
                check(error == GLES30.GL_NO_ERROR) { "a tile could not be copied for the save (GL $error)" }
            }
        } catch (e: Exception) {
            for (t in out) if (t != 0) recycleLayerTex(t)
            android.util.Log.w("JoyBrushSave", "tiles could not be frozen for a streamed save; read the old way: ${e.message}")
            return null
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, freezeFbo)
            GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, 0, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        return FrozenTiles(out, halves, physicalContextEpoch)
    }

    /** Live source lease probe only: one leased texture read back as RGBA8 bytes (as [readTile]). */
    internal fun readLiveSourceTile(tex: Int): ByteArray? = readTextureTile(tex)
    /** Live source lease probe only: the history position, compared by identity (a publication would move it). */
    internal fun liveSourceHistoryCursor(): Any? = undo.snapshotCursor()

    private fun readTextureTile(tex: Int?): ByteArray? {
        if(tex==null)return null
        val buf=tileReadback; buf.clear()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo); attach(tex)
        try {
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)==GLES30.GL_FRAMEBUFFER_COMPLETE)
            GLES30.glReadPixels(0,0,size,size,GLES30.GL_RGBA,GLES30.GL_UNSIGNED_BYTE,buf)
            check(GLES30.glGetError()==GLES30.GL_NO_ERROR)
        } finally { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0) }
        return ByteArray(size*size*4).also { buf.rewind(); buf.get(it) }
    }

    /**
     * Tiles whose memory the graphics driver no longer holds: they draw black and cannot be read, and one of them used to
     * stop every save of the drawing. Each gets fresh blank memory under its own name, so the rest of the drawing saves.
     * What the tile held is gone. Run before a save reads the tiles; returns how many were lost.
     *
     * Two ways to be lost (JBX-35): the name still stands but has no memory (the framebuffer is incomplete), or the NAME
     * itself is gone, deleted from under the tile. For a gone name the driver refuses the attach and leaves the tile checked
     * before it on the framebuffer, so completeness alone called every such tile healthy after the first: the name and the
     * attach are asked too. What this cannot see: a name deleted and then given to another texture. That name is alive and
     * holds another owner's pixels; only never deleting twice prevents it ([MediaLayerEngine.release]).
     */
    fun repairLostTiles(): Int {
        var lost = 0
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* an older error is not this tile's */ }
        for (layer in layers.values) {
            var repaired = false
            for (tex in (layer.tiles.values + layer.cels.values.flatMap { it.values }).distinct()) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                val named = GLES30.glIsTexture(tex)
                attach(tex)
                val attachError = GLES30.glGetError()
                val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
                if (named && attachError == GLES30.GL_NO_ERROR && status == GLES30.GL_FRAMEBUFFER_COMPLETE) continue
                cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("layer ${layer.id}: tile texture $tex lost (framebuffer status $status, is texture $named, attach error $attachError)")
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, size, size, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
                attach(tex)
                GLES30.glClearColor(0f, 0f, 0f, 0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                lost++
                repaired = true
            }
            if (repaired) invalidateProjection(layer)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return lost
    }

    /** Debug probe only: takes a tile's memory away, as the driver did to the owner's four tiles on 2026-10-31. */
    internal fun loseTileForProbe(layerId: String, key: Long) {
        val tex = requireNotNull(layers[layerId]?.tiles?.get(key)) { "No tile to lose" }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 0, 0, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
    }

    private fun planeTiles(layer: Layer,celId: String?): HashMap<Long,Int> =
        if(celId==null)layer.tiles else layer.cels.getOrPut(celId){HashMap()}
    private fun invalidateProjection(layer: Layer) {
        layer.projected.values.forEach(::recycleLayerTex); layer.projected.clear();
        layer.moveProjected.values.forEach(::recycleLayerTex); layer.moveProjected.clear(); layer.visibleProjection=null
    }
    /** Display borrows source bases or actual line looks; it never adopts a look as pixel truth. */
    private fun physicalDisplayTiles(layer: Layer, cel: String?): Map<Long, Int> {
        val root = publishedPaint
        val at = layer.id to cel
        val physical = root?.recorded?.planes?.get(at)
            ?: return if (cel == null) layer.tiles else layer.cels[cel].orEmpty()
        val lineKeys = root.recorded.savedKeys[at].orEmpty()
        return (physical.slabs.keys + lineKeys).associateWith { key ->
            checkNotNull(PromotedBaseProjection.displayTile(physical, lineKeys,
                root.recorded.looks[at]?.get(key), key))
        }
    }
    private fun validateRecordedPhysicalDisplay(state: RecordedScene.State<Int>) {
        for ((at, cel) in state.planes) {
            val keys = state.savedKeys[at].orEmpty()
            require(keys.all { state.looks[at]?.get(it) != null }) { "Recorded display is missing a line-crossed saved look" }
            require(cel.slabs.all { (key, stack) -> key in keys || state.looks[at]?.get(key) != null ||
                (stack.size == 1 && stack.single().seq == 0L && stack.single().value.op == "normal") }) {
                "Ordered plain slabs need their separate display cache before publication"
            }
        }
    }
    private fun visibleTiles(layer: Layer): Map<Long,Int> {
        if (layer.plan?.frames.isNullOrEmpty()) return physicalDisplayTiles(layer, null)
        layer.visibleProjection?.let { return it }
        val bindings=IntArray(2)
        GLES30.glGetIntegerv(GLES30.GL_DRAW_FRAMEBUFFER_BINDING,bindings,0)
        GLES30.glGetIntegerv(GLES30.GL_READ_FRAMEBUFFER_BINDING,bindings,1)
        val scissor=GLES30.glIsEnabled(GLES30.GL_SCISSOR_TEST)
        try { return projectedTiles(layer) } finally {
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER,bindings[0])
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER,bindings[1])
            if(scissor)GLES30.glEnable(GLES30.GL_SCISSOR_TEST) else GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        }
    }
    /** Debug bench only: named per-frame timing sections (the canvas wires it to FrameStats.phase). */
    var phaseTimer: ((String, Double) -> Unit)? = null

    private fun projectedTiles(layer: Layer): Map<Long,Int> {
        val plan=layer.plan ?: return physicalDisplayTiles(layer, null)
        if(plan.frames.isEmpty())return physicalDisplayTiles(layer, null)
        layer.visibleProjection?.let{return it}
        val timer=phaseTimer; val began=if(timer != null) System.nanoTime() else 0L
        try { return buildProjection(layer,plan) } finally { if(timer != null) timer("project:"+layer.id,(System.nanoTime()-began)/1e6) }
    }
    private fun buildProjection(layer: Layer,plan: RegionPaintPlan): Map<Long,Int> {
        val keys=LinkedHashSet<Long>()
        val physical = (listOf<String?>(null) + plan.frames.map { planeOf(layer, it.celId) })
            .distinct().associateWith { cel ->
                val source=tweenPreviews.display(layer.id,cel,physicalDisplayTiles(layer,cel))
                val move=clipMovePreview
                val frame=plan.frames.firstOrNull { it.boardId == move?.first && planeOf(layer,it.celId) == cel }
                if(move == null || frame == null) source else {
                    val old=boardDocument!!.boards.first { it.id == move.first }.rect
                    try {
                        for(slice in RegionTransferTiles.sparseSlices(old,move.second,source.keys.asSequence(),emptySequence())) {
                            val tex=source[slice.sourceKey] ?: continue
                            if((layer.moveProjected.size.toLong()+1)*size*size*4>boardSnapshotAllowanceBytes) error("This clip needs more preview memory")
                            val target=layer.moveProjected.getOrPut(cel to slice.destinationKey) {
                                val made=newLayerTile()
                                try { initializeTile(made,null,false); made } catch(e:Throwable) { recycleLayerTex(made); throw e }
                            }
                            copyTextureRectTranslated(tex,target,slice.source,slice.destination)
                        }
                        layer.moveProjected.filterKeys { it.first==cel }.mapKeys { it.key.second }
                    } catch(e:Throwable) { invalidateProjection(layer); throw e }
                }
            }
        keys.addAll(physical[null].orEmpty().keys)
        plan.frames.forEach { keys.addAll(physical[planeOf(layer, it.celId)].orEmpty().keys) }
        val result=LinkedHashMap<Long,Int>()
        for(key in keys) {
            val slices=plan.tileSlices(key)
            if(slices.size==1) { if (slices[0].plane.blank) continue; physical[planeOf(layer,slices[0].plane.celId)]?.get(key)?.let{result[key]=it}; continue }
            val sources=slices.filterNot { it.plane.blank }.mapNotNull { slice -> physical[planeOf(layer,slice.plane.celId)]?.get(key)?.let{slice.rect to it} }
            if(sources.isEmpty())continue
            val tex=layer.projected.getOrPut(key) {
                val made=newLayerTile()
                try { initializeTile(made,null,false); sources.forEach { (rect,source)->copyTextureRect(source,made,rect) }; made }
                catch(e:Throwable) { recycleLayerTex(made); throw e }
            }
            result[key]=tex
        }
        layer.visibleProjection=result
        return result
    }
    private fun initializeTile(target: Int,source: Int?,white: Boolean) {
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,copyFbo); attach(target)
        // Every caller owns [target] and lets it go when this throws (a tile with no memory behind it never joins a layer).
        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("new tile texture $target cannot be drawn into: GL error ${GLES30.glGetError()}")
            // Gone for good, whatever the caller does with the name next: it must not go back into a pool.
            deadTextures.add(target); floatNames.remove(target)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glDeleteTextures(1, intArrayOf(target), 0)
            throw GraphicsMemoryException("The phone has no graphics memory for this stroke (new tile unusable)")
        }
        val bg=if(white)1f else 0f; GLES30.glClearColor(bg,bg,bg,bg); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        if(source!=null)copyTextureRect(source,target,RegionTileRect(0,0,size,size))
    }
    private fun copyTextureRect(source: Int,target: Int,r: RegionTileRect) {
        copyTextureRectTranslated(source, target, r, r)
    }
    private fun copyTextureRectTranslated(source: Int, target: Int, from: RegionTileRect, to: RegionTileRect) {
        require(from.w == to.w && from.h == to.h)
        // An error an earlier pass left is not this copy's: it would fail the copy, and a stroke with it.
        val earlier = GLES30.glGetError()
        if (earlier != GLES30.GL_NO_ERROR) cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("GL error $earlier, left by an earlier pass, reached a tile copy")
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER,readFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_READ_FRAMEBUFFER,GLES30.GL_COLOR_ATTACHMENT0,GLES30.GL_TEXTURE_2D,source,0)
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER,copyFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER,GLES30.GL_COLOR_ATTACHMENT0,GLES30.GL_TEXTURE_2D,target,0)
        GLES30.glBlitFramebuffer(from.x,from.y,from.right,from.bottom,to.x,to.y,to.right,to.bottom,GLES30.GL_COLOR_BUFFER_BIT,GLES30.GL_NEAREST)
        val error = GLES30.glGetError()
        check(error==GLES30.GL_NO_ERROR) {
            "Board tile copy failed (GL error $error, source $source status ${GLES30.glCheckFramebufferStatus(GLES30.GL_READ_FRAMEBUFFER)}, " +
                "target $target status ${GLES30.glCheckFramebufferStatus(GLES30.GL_DRAW_FRAMEBUFFER)})"
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo)
    }

    // ── editable lines v1 (tasks/joybrush/specs/NATIVE_LINES_V1_20261016.md; v1.2 adds slabs) ──

    /** The planes' items (lines, pixel slabs) and bases beside the ordinary tiles; the tiles stay the pixel truth. */
    internal val nativeLines = NativeLines()

    // ── TWEEN-LIVE: in-betweens while a clip plays (display only; tasks/jobs/TWEEN-LIVE_play_and_export_tweens.md) ──

    /** True only inside a tween render: the replay may then run while frame previews are showing. */
    private var tweenReplay = false
    private val tweenPreviews = cc.joycreator.joybrush.androidkit.gl.lines.TweenPreviews(nativeLines, cc.joycreator.joybrush.androidkit.gl.lines.TweenPreviews.BUDGET_BYTES,
        size.toLong() * size * 4, object : cc.joycreator.joybrush.androidkit.gl.lines.TweenPreviews.Gpu<RecordedLineUnit> {
            override fun sharedCel(layerId: String): String? = layers[layerId]?.sharedCel
            override fun render(layerId: String, record: StrokeRecord): RecordedLineUnit {
                val brush = checkNotNull(nativeLines.brush(record.brushId)) { "This line's brush is missing from the drawing" }
                tweenReplay = true
                try { return prepareRecordedLine(layerId, record, brush) } finally { tweenReplay = false }
            }
            override fun tilesOf(unit: RecordedLineUnit): Set<Long> = unit.tiles.keys
            override fun discard(unit: RecordedLineUnit) = discardRecordedLine(unit)
            override fun compose(layerId: String, plane: LinePlane, tile: cc.joycreator.joybrush.androidkit.gl.lines.TweenOverlayPlan.Tile,
                                 unitOf: (StrokeRecord) -> RecordedLineUnit?): Int? {
                val layer = layers.getValue(layerId)
                val cel = engineCel(layer, plane)
                // A tile no item crossed before is its own base: borrowed, as the composer borrows every source.
                val base = if (tile.baseIsTile) (if (cel == null) layer.tiles else layer.cels[cel])?.get(tile.key) else tile.base
                return composeRecordedTile(tileItems(layer, plane, tile.key, base, tile.lines, unitOf = unitOf))
            }
            override fun release(texture: Int) = recycleLayerTex(texture)
        })

    /**
     * Show these boards' in-betweens (board id to sample; empty: none). GL thread, after [setFramePreviews] has put each
     * board on its sample's source frame. Returns sentences for boards whose tween cannot be drawn (said once each; those
     * boards play their plain frames). Never touches lines, cels, the saved frame or undo.
     */
    fun setTweenPreviews(samples: Map<String, cc.joycreator.joybrush.core.anim.TweenFrameSample>): List<String> {
        requireLocalPaint()
        checkStrokeEnded("Playback cannot change during a stroke")
        val doc = boardDocument
        if (samples.isEmpty() || doc == null || recordedScene != null) {
            // A plain frame between tweening holds hides the in-between but keeps the rendered ones for the next loop;
            // Stop ([setFramePreviews] with nothing) frees them.
            for (id in tweenPreviews.hide()) layers[id]?.let(::invalidateProjection)
            return emptyList()
        }
        require(samples.all { (board, s) -> framePreviews[board] == s.frameId }) { "Show the tween's frame before its in-between" }
        val (changed, said) = tweenPreviews.show(doc, samples)
        for (id in changed) layers[id]?.let(::invalidateProjection)
        return said
    }
    /**
     * Export (TWEEN-LIVE piece 4): the tiles one in-between redraws, read back in the saved tile format (premultiplied
     * RGBA8; null = empty there), keyed (layer, cel, tile). [frames] is the clip as the export saw it: if the live clip
     * has changed since, the export stops rather than mixing two versions. The screen is not touched.
     */
    fun tweenExportTiles(boardId: String, frames: List<cc.joycreator.joybrush.core.doc.Frame>,
                         sample: cc.joycreator.joybrush.core.anim.TweenFrameSample): Map<Triple<String, String, Long>, ByteArray?> {
        requireLocalPaint()
        checkStrokeEnded("Finish the stroke before exporting the tween")
        val doc = checkNotNull(boardDocument) { "The boards are not ready" }
        check(recordedScene == null) { "This drawing's tweens cannot be exported yet" }
        val live = doc.boards.firstOrNull { it.id == boardId }?.frames
        check(live == frames) { "The clip changed while it was exporting; export it again" }
        return tweenPreviews.renderOnce(doc, boardId, sample) { tiles ->
            val out = LinkedHashMap<Triple<String, String, Long>, ByteArray?>()
            for ((at, keys) in tiles) for ((key, tex) in keys) out[Triple(at.first, at.second, key)] = readTextureTile(tex)
            out
        }
    }
    /** Probe only: in-between textures kept now (the shown one and the cache). */
    internal val tweenHeldTextures: Int get() = tweenPreviews.heldTextures
    internal val tweenRenders: Int get() = tweenPreviews.renders
    internal val tweenLastReset: String get() = tweenPreviews.lastReset
    /** Probe only: the tile the screen shows for this cel now, in-between included (what [buildProjection] reads). */
    internal fun readShownTile(layerId: String, celId: String, key: Long): ByteArray? {
        val layer = layers[layerId] ?: return null
        val cel = planeOf(layer, celId)
        return readTextureTile(tweenPreviews.display(layer.id, cel, physicalDisplayTiles(layer, cel))[key])
    }
    private fun clearTweenPreviews() {
        for (id in tweenPreviews.clear()) layers[id]?.let(::invalidateProjection)
    }

    /**
     * A live stroke's records, handed over before [endStroke]; consumed by the commit that makes its step.
     *
     * ONE record for an ordinary stroke, and ONE PER LANE for a symmetry stroke: the copies of the
     * stroke are lines of their own, and they share ONE group so Select takes the whole set.
     */
    private class PendingLine(val records: List<StrokeRecord>, val brushes: Map<String, BrushPreset>,
        val assets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs>)
    private var pendingLine: PendingLine? = null

    /**
     * The stroke being painted becomes editable lines when it commits (each record's seq is assigned then).
     *
     * The list is the whole set of the stroke's lines: an ordinary stroke hands over one record, and a
     * symmetry stroke hands over one per lane. They all land in the SAME step, and they all share ONE
     * group, so one undo takes them all back and Select takes them all together.
     */
    fun setPendingLines(records: List<StrokeRecord>, newBrushes: Map<String, BrushPreset> = emptyMap(),
        newAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()) {
        pendingLine = null
        if (records.isEmpty()) return
        val brushes = newBrushes.toMap()
        val assets = newAssets.toMap()
        // Admit the bounded candidate itself. Complete document closure/budget is checked by
        // the joint scene before its atomic publication; this never edits a published map.
        cc.joycreator.joybrush.androidkit.io.FrozenBrushAssets.prepare(brushes, assets, retainEntries = false)
        pendingLine = PendingLine(records, brushes, assets)
    }

    /** ONE line: the ordinary stroke. The list form is the same call with one entry. */
    fun setPendingLine(record: StrokeRecord?, newBrushes: Map<String, BrushPreset> = emptyMap(),
        newAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()) {
        setPendingLines(listOfNotNull(record), newBrushes, newAssets)
    }

    private var lastRecordedSnapshot: java.lang.ref.WeakReference<RecordedScene.State<Int>>? = null
    private var recordedSnapshotRevision = 0L
    private var recordedBrushRevision = 0L

    fun lineSnapshot(): LineSnapshot {
        val current = (publishedPaint?.recorded ?: recordedScene?.snapshotState())
        if (current == null) {
            lastRecordedSnapshot = null
            return nativeLines.snapshot(documentGeneration)
        }
        val previous = lastRecordedSnapshot?.get()
        if (current !== previous) {
            recordedSnapshotRevision = Math.incrementExact(recordedSnapshotRevision)
            if (previous == null || previous.brushes != current.brushes || previous.brushAssets != current.brushAssets)
                recordedBrushRevision = Math.incrementExact(recordedBrushRevision)
            lastRecordedSnapshot = java.lang.ref.WeakReference(current)
        }
        return LineSnapshot(recordedSnapshotRevision,
            current.planes.mapKeys { (at, _) -> LinePlane(at.first, at.second) }.mapValues { it.value.records },
            current.brushes.mapValues { cc.joycreator.joybrush.core.brush.BrushJson.decodeChecked(it.value) },
            current.planes.filterValues { it.records.isNotEmpty() || it.slabs.isNotEmpty() }.keys
                .mapTo(LinkedHashSet()) { LinePlane(it.first, it.second) },
            recordedBrushRevision, current.planes.values.sumOf { it.slabs.values.sumOf { stack -> stack.size } },
            sourceDocumentGeneration = documentGeneration, brushAssets = current.brushAssets)
    }

    /** GL-thread metadata-only admission. No dabs, GL calls, document edits, or history are produced. */
    fun prepareLineCopy(request: LineCopyRequest, availableHeapBytes: Long): LineCopyResult {
        fun refused(words: String) = LineCopyResult.Refused(words)
        val snapshot = nativeLines.snapshot()
        if (request.documentGeneration != documentGeneration || request.revision != snapshot.revision ||
            request.brushRevision != snapshot.brushRevision)
            return refused("Those lines changed. Tap Copy again.")
        if (strokeInProgress || wcFading || mediaStrokeInProgress || framePreviews.isNotEmpty())
            return refused("Finish the stroke and stop playback before copying lines.")
        val byLayer = request.expected.groupBy { it.address.layerId }.toMutableMap()
        val ordered = ArrayList<cc.joycreator.joybrush.core.stroke.AddressedStroke>(request.expected.size)
        val owners = LinkedHashSet<LinePlane>()
        var verified = 0
        // Layer order is canonical here. A seq is local to one physical plane, never a cross-layer z index.
        for (layer in layers.values) {
            val selected = byLayer.remove(layer.id) ?: continue
            if (layer.isMask || !layer.visible) return refused("Those lines aren't visible on a paint layer now.")
            val plan = layer.plan
            // A stroke over a frame's edge is kept twice, inside and outside, in one group ([LineCommit]): copied once.
            val framed = plan != null && plan.frames.isNotEmpty()
            val taken = HashSet<StrokeRecord>()
            for (wanted in selected.sortedBy { it.record.seq }) {
                val plane = LinePlane(wanted.address.layerId, wanted.address.celId)
                if (plan == null) {
                    if (layer.sharedCel != null || layer.cels.isNotEmpty() || plane.celId != null)
                        return refused("That line's source plane can't be verified for Copy yet.")
                } else if (layer.sharedCel != plan.shared.celId || layer.cels[plan.shared.celId] !== layer.tiles ||
                    plane.celId != plan.shared.celId && plan.frames.none { it.celId == plane.celId }) {
                    return refused("That line's source plane can't be verified for Copy yet.")
                }
                val record = nativeLines.record(plane, wanted.address.recordId)
                    ?: return refused("Those lines changed. Tap Copy again.")
                if (record != wanted.record) return refused("Those lines changed. Tap Copy again.")
                if (record.capturedPhysicalSource != null)
                    return refused("Copying this line's captured source isn't available yet.")
                verified++
                if (framed && record.groupId != null && !taken.add(record.copy(id = "", seq = 0L))) continue
                ordered += cc.joycreator.joybrush.core.stroke.AddressedStroke(wanted.address, record)
                owners += plane
            }
        }
        if (byLayer.isNotEmpty() || verified != request.expected.size)
            return refused("Those lines changed. Tap Copy again.")
        val bytes = LineCopyBudget.estimate(ordered, snapshot.brushes, snapshot.brushAssets)
            ?: return refused("Copy fewer lines at once.")
        if (!LineCopyBudget.heapAdmits(bytes, availableHeapBytes)) return refused("Copy fewer lines at once.")
        return try {
            val frozen = LinkedHashMap<String, String>()
            val decodeBudgets = HashMap<String, Long>()
            for (record in ordered.map { it.record }) if (record.brushId !in frozen) {
                val preset = snapshot.brush(record.brushId) ?: return refused("A copied line's brush is missing.")
                val json = cc.joycreator.joybrush.core.brush.BrushJson.encode(preset)
                if (json.encodeToByteArray().size > LineCopyBudget.MAX_BRUSH_BYTES)
                    return refused("That brush is too large to copy.")
                cc.joycreator.joybrush.core.brush.BrushJson.decodeChecked(json)
                decodeBudgets[record.brushId] = LineCopyBudget.brushBytes(preset, snapshot.brushAssets[record.brushId])
                    ?: return refused("That brush is too large to copy.")
                frozen[record.brushId] = json
            }
            val proof = LineCopyProof(documentGeneration, snapshot.revision, owners)
            val expectedCounts = request.expected.associate { it.address to it.record.samples.size }
            val copied = ordered.map {
                LineCopyItem.freeze(it.address, it.record, expectedCounts.getValue(it.address),
                    frozen.getValue(it.record.brushId), decodeBudgets.getValue(it.record.brushId), proof,
                    snapshot.brushAssets[it.record.brushId] ?: cc.joycreator.joybrush.core.brush.FrozenBrushPngs.empty())
                    ?: return refused("Those lines changed. Tap Copy again.")
            }
            LineCopyResult.Ready(LineCopyPayload(proof, copied, bytes))
        } catch (_: OutOfMemoryError) {
            refused("Copy fewer lines at once.")
        } catch (_: Exception) {
            refused("Those lines couldn't be frozen for Copy.")
        }
    }

    /** A layer's plane in line terms: the engine's celId, with the shared plane under its document cel id once known. */
    private fun linePlane(layer: Layer, celId: String?): LinePlane = LinePlane(layer.id, celId ?: layer.sharedCel)

    /** The plane a recorded change names (the layer may not exist yet while an undo is putting it back). */
    private fun changePlane(layerId: String, celId: String?): LinePlane = LinePlane(layerId, celId ?: layers[layerId]?.sharedCel)

    /** The engine's own celId for a line plane (null = the layer's tiles while it has no document cel yet). */
    private fun engineCel(layer: Layer, plane: LinePlane): String? = if (layer.sharedCel == null) null else plane.celId

    /** Where a plane owns pixels inside [key]; null = the whole tile (no regions). */
    private fun lineClips(layer: Layer, plane: LinePlane, key: Long): List<RegionTileRect>? {
        val plan = clipPlan(layer, plane) ?: return null
        return plan.tileSlices(key).filter { it.plane.celId == plane.celId }.map { it.rect }
    }

    /**
     * The region plan [plane] owns its pixels by. The layer's own plan holds only each board's CURRENT frame, so a frame
     * cel that is not showing would own nothing there and its items would compose to nothing (review of v1.2, critical:
     * a slabs-only frame opened blank). For such a cel this is the plan with ITS frame as the board's current one.
     */
    private fun clipPlan(layer: Layer, plane: LinePlane): RegionPaintPlan? {
        val plan = layer.plan ?: return null
        val cel = plane.celId ?: return plan
        if (plan.coversCel(cel)) return plan
        val doc = boardDocument ?: return plan
        if (clipPlanDoc !== doc || clipPlanBase !== plan) { clipPlans.clear(); clipPlanDoc = doc; clipPlanBase = plan }
        return clipPlans.getOrPut(layer.id to cel) {
            val region = doc.layers.firstOrNull { it.id == layer.id }?.regions?.firstOrNull { cel in it.frameCel.values }
            val frameId = region?.frameCel?.entries?.firstOrNull { it.value == cel }?.key
            if (region == null || frameId == null) plan
            else try { RegionDocumentOps.paintPlans(doc, mapOf(region.boardId to frameId))[layer.id] ?: plan } catch (e: Exception) { plan }
        }
    }
    private val clipPlans = HashMap<Pair<String, String>, RegionPaintPlan>()
    private var clipPlanDoc: JbDocument? = null
    private var clipPlanBase: RegionPaintPlan? = null

    private fun copyOfTile(source: Int): Int {
        return allocateInitializedTexture(
            allocate = { newLayerTile() },
            initialize = { initializeTile(it, source, false) },
            release = { recycleLayerTex(it) },
        )
    }

    /**
     * One tile's items in time order, ready for [composeRecordedTile]: the [base] (seq 0), the given [lines] (each as its
     * rendered unit on this tile) and every slab the plane has on the tile, all clipped to the plane's own regions.
     */
    private fun tileItems(layer: Layer, plane: LinePlane, key: Long, base: Int?, lines: List<StrokeRecord>,
                          withSlabs: Boolean = true, unitOf: (StrokeRecord) -> RecordedLineUnit?): List<OrderedRecordedUnit> {
        val items = ArrayList<OrderedRecordedUnit>()
        base?.let { items += OrderedRecordedUnit(0L, it, "normal") }
        val clips = lineClips(layer, plane, key)
        for (r in lines) {
            val unit = unitOf(r) ?: continue
            val tex = unit.tiles[key] ?: continue
            items += OrderedRecordedUnit(r.seq, tex, unit.op, clips, unit.areas[key])
        }
        if (withSlabs) for (s in nativeLines.slabsAt(plane, key)) items += OrderedRecordedUnit(s.seq, s.texture, s.op, clips)
        items.sortBy { it.seq }
        return items
    }

    /** Bench (`jb_lift_old`): a line is checked at the lift by laying all its dabs once more, as until 2026-12-25 (L6-c). */
    @Volatile var benchWholeLiftCheck = false

    /**
     * [endStroke]'s part for the items of a plane (NATIVE_LINES v1 / v1.2). A stroke that is a LINE becomes one record per
     * plane it wrote (each keeps the whole raw recipe; the plane's region clips it), seq on top, plus the bases of tiles it
     * is first to cross. Any other stroke on a plane that already holds items becomes a pixel SLAB at the plane's next seq
     * (its own contribution, rendered onto cleared tiles, with the stroke's operator), so the pixels keep obeying the
     * lines under and over it. Returns the step's slab and line changes; the bookkeeping is updated here, in the same GL
     * turn as the tiles.
     *
     * A stroke with N lanes makes N lines here: one per lane, each with its own id and its own place in the plane's time
     * order, and all of them in ONE group. The bases of the tiles they cross are kept ONCE for the plane, not once per
     * line: a tile has one base however many lines cross it.
     */
    private fun commitPendingLine(layer: Layer, written: List<UndoLog.TileChange<Int>>, fill: Boolean = false): PendingItems {
        var line = pendingLine
        pendingLine = null
        if (layer.isMask || written.isEmpty()) return PendingItems.NONE
        // SEL-c: a line record is redrawn whole later, so a stroke kept inside a selection stays paint (said once).
        if (line != null && strokeClip != null) { onLineNotice?.invoke(CLIPPED_AS_PAINT); line = null }
        // H12: a line is kept only if it can be redrawn later; otherwise it stays pixels (a slab where the plane holds
        // items), said once, rather than becoming a line that would come back wrong or not at all.
        if (line != null) mediaTrace("JB.paint.commit.check") { lineReplayRefusal(line!!.records, line!!.brushes, line!!.assets) }?.let {
            android.util.Log.i("JoyBrushLines", "kept as pixels: $it")
            lastLineRefusal = it
            onLineNotice?.invoke(KEPT_AS_PIXELS)
            line = null
        }
        if (line != null) lineAssetRefusal(line)?.let {
            android.util.Log.i("JoyBrushLines", "kept as pixels: $it")
            lastLineRefusal = it
            onLineNotice?.invoke(KEPT_AS_PIXELS)
            line = null
        }
        // H11: a stroke split across planes (it crossed a frame's edge) is ONE line to Select: the copies share a group.
        // The copies of a symmetry stroke share ONE group as well, so Select takes the whole set of them.
        val group = line?.let { l -> LineCommit.groupFor(l.records, written.map { it.celId }.distinct().size) }
        // Phase 1 (H5): make every copy, unit and record WITHOUT touching NativeLines. On a throw the fresh textures are
        // recycled and nothing has changed; [installPendingItems] applies the result after the tiles are in.
        val slabs = ArrayList<UndoLog.SlabChange<Int>>()
        val lines = ArrayList<UndoLog.LineChange>()
        val footprints = HashMap<Pair<LinePlane, String>, Set<Long>>()
        try {
            for ((celId, planeWrites) in written.groupBy { it.celId }) {
                val plane = linePlane(layer, celId)
                val before = planeWrites.associate { it.key to it.before }
                if (line == null) {
                    // A fill that stayed pixels keeps its own slabs ([fillSlabs], in replaceTiles); it has no stroke tiles.
                    if (fill || !nativeLines.hasItems(plane)) continue
                    // Not a line, on a plane that holds items: the stroke's own pixels, kept in order (H2).
                    val seq = nativeLines.nextSeq(plane)
                    val op = strokeSlabOp()
                    for (c in planeWrites) {
                        if (!nativeLines.isCrossed(plane, c.key)) {
                            // nothing under it: the base is transparent
                            c.before?.let(::copyOfTile)?.let { copy ->
                                slabs += UndoLog.SlabChange(layer.id, celId, c.key, 0L, null, UndoLog.SlabValue(copy, "normal"))
                            }
                        }
                        val unit = renderStrokeUnit(strokeTiles.getValue(c.key), c.key, under = c.before)
                        slabs += slabTile(layer, celId, plane, c.key, unit, op, seq)
                    }
                    continue
                }
                // The stroke's lines: one per record, each with its own id and its own seq, all in ONE group.
                val made = mediaTrace("JB.paint.commit.plan") { LineCommit.plan(nativeLines, line.brushes, line.records, plane, celId, group, planeWrites.map { it.key }) }
                // The base of every tile the set crosses: ONCE for the plane, however many lines cross it.
                for (key in made.flatMap { it.footprint }.distinct()) {
                    if (nativeLines.isCrossed(plane, key)) continue   // its base is already kept
                    val source = if (key in before) before[key] else planeTiles(layer, celId)[key]
                    val copy = source?.let(::copyOfTile) ?: continue   // nothing under it: the base is transparent
                    slabs += UndoLog.SlabChange(layer.id, celId, key, 0L, null, UndoLog.SlabValue(copy, "normal"))
                }
                for (m in made) {
                    lines += m.change
                    footprints[plane to m.change.id] = m.footprint
                }
            }
        } catch (e: Throwable) {
            slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        return PendingItems(slabs, lines, footprints, line?.brushes.orEmpty(), line?.assets.orEmpty())
    }

    /**
     * Why a line whose brush draws from pictures cannot be kept as a line, null = it can: the drawing must hold, with this
     * line, every picture each of its brushes needs, the same bytes under an id it knows, inside the saved-drawing budget
     * (FrozenBrushAssets, what a save writes). Checked before anything changes, so a line that would make the drawing
     * unsaveable, or unopenable, stays pixels instead.
     */
    private fun lineAssetRefusal(line: PendingLine): String? {
        val brushes = nativeLines.brushes() + line.brushes
        val assets = nativeLines.assets()
        for ((id, pngs) in line.assets) {
            if (id !in brushes) return "its brush pictures name no brush"
            val known = assets[id]
            if (known != null && !known.sameBytes(pngs)) return "its brush pictures differ from the ones this drawing keeps"
        }
        val all = line.assets + assets
        val preset = brushes[line.records.first().brushId] ?: return null
        if (cc.joycreator.joybrush.core.brush.BrushAssetPaths.required(preset).isNotEmpty() && line.records.first().brushId !in all)
            return "its brush pictures are missing"
        if (line.assets.isEmpty()) return null
        return try {
            cc.joycreator.joybrush.androidkit.io.FrozenBrushAssets.prepare(brushes.filterKeys { it in all }, all, retainEntries = false)
            null
        } catch (e: Exception) { e.message ?: "its brush pictures do not fit the drawing" }
    }

    /** Why the last stroke meant as a line stayed pixels; a diagnostic, the person hears [KEPT_AS_PIXELS]. */
    @Volatile var lastLineRefusal: String? = null
        private set

    /** Said (on the GL thread) when a stroke meant as a line is kept as pixels instead; the canvas shows it. */
    var onLineNotice: ((String) -> Unit)? = null

    /**
     * H12: why the just-drawn lines [records] could not be redrawn later, null = they can: the CPU replay must succeed and the
     * GPU's own preconditions for a line ([prepareRecordedLine]) must hold. Pure checks, nothing is rendered.
     *
     * The SET is refused as a whole: the copies of a stroke are one thing to the person, so they are one thing here too -
     * half of them editable and half of them pixels would be worse than none of them.
     *
     * The record-level refusals are asked of every record (they are cheap), but the REPLAY is done once, on the first
     * record: the copies are affine images of one another - the same samples, the same brush, the same number of dabs -
     * so the first one's replay decides the set's, and a stroke of thirty lanes is not replayed thirty times over.
     */
    private fun lineReplayRefusal(records: List<StrokeRecord>, brushes: Map<String, BrushPreset>,
                                  assets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs>): String? {
        if (records.isEmpty()) return null
        val record = records.first()
        val preset = brushes[record.brushId] ?: nativeLines.brush(record.brushId)
        val pngs = assets[record.brushId] ?: nativeLines.asset(record.brushId)
        val p = preset ?: return InkReplay.refusal(record, null)
        if (BrushValidate.validate(p).isNotEmpty()) return "its frozen brush is not valid"
        // DRG-c: a fill line is its shape redrawn from the record (no dabs, no paper); FillLine says what it needs.
        if (FillLine.isFill(p)) return FillLine.refusal(records, p)
        if (p.engine != "stamp" && p.engine != ENGINE_WATERCOLOUR) return "the ${p.engine} engine is not replayed"
        if (p.engine == "stamp" && p.tip.source != "procedural" && p.tip.sampled == null) return "picture tips are not replayed"
        // Unibrush U5: a picture or dual tip replays from the line's own frozen pictures (exactly as prepareRecordedLine will).
        val tips = try { resolveRecordedTips(p, pngs, record.seed) } catch (e: Exception) { return e.message ?: "its brush pictures cannot be read" }
        p.tip.sampled?.let { if (tips.sampled?.matches(it) != true) return "its brush pictures are incomplete" }
        p.tip.dual?.let { if (tips.dual?.matches(it, record.seed) != true) return "its dual tip does not match its pictures" }
        // The copies share a brush and pictures, but a dual mask is seeded per record: each is asked with its own.
        for (r in records) {
            val rTips = if (r.seed == record.seed) tips else try { resolveRecordedTips(p, pngs, r.seed) }
                catch (e: Exception) { return e.message ?: "its brush pictures cannot be read" }
            InkReplay.refusal(r, brushes[r.brushId] ?: nativeLines.brush(r.brushId), rTips.sampled, rTips.dual)?.let { return it }
        }
        // Unibrush U6: tapers and dashes replay (InkReplay shapes them); a screen-width wire is drawn by its renderer.
        if (cc.joycreator.joybrush.core.vector.LineStyle.of(p.line).isWire) return "a screen-width wire is not replayed"
        if (p.blend !in NativeLines.OPERATORS) return "the ${p.blend} operator is not composed"
        if (p.blend == "behind") return "a stroke paints behind as plain paint, so a behind line would redraw differently"
        if (paperWarnings.isNotEmpty()) return "the paper's resources are missing"
        // L6-c: only an older grain brush needs the dabs themselves (below). Laying a whole stroke's dabs at every pen lift,
        // to throw them away, was much of the lift's slow frame.
        val needsDabs = p.version < VERSION_CONTACT && (p.tipTexture.enabled || p.paperGrain.enabled || !p.paper.isDefault)
        if (!needsDabs && !benchWholeLiftCheck) return InkReplay.replayRefusal(record, p, tips.sampled, tips.dual)
        val replay = try { InkReplay.replay(record, p, tips.sampled, tips.dual) } catch (e: Exception) { return e.message ?: "the replay refused" }
        if (p.version < VERSION_CONTACT &&
            (replay.strokeGrain.tip.enabled || replay.strokeGrain.paper.enabled || !replay.strokeGrain.paperResponse.isDefault)) {
            val first = replay.dabs.firstOrNull()
            if (first != null && !replay.dabs.all { dab ->
                    GrainMath.tiltAmount(dab.tilt) == GrainMath.tiltAmount(first.tilt) &&
                        GrainMath.leanX(dab.azimuth) == GrainMath.leanX(first.azimuth) &&
                        GrainMath.leanY(dab.azimuth) == GrainMath.leanY(first.azimuth)
                }) return "an older grain brush's changing tilt"
        }
        return null
    }

    /** What a stroke adds to the items of its planes, made but not yet applied ([commitPendingLine] phase 1). */
    private class PendingItems(val slabs: List<UndoLog.SlabChange<Int>>, val lines: List<UndoLog.LineChange>,
                               val footprints: Map<Pair<LinePlane, String>, Set<Long>>, val brushes: Map<String, BrushPreset>,
                               val assets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()) {
        companion object { val NONE = PendingItems(emptyList(), emptyList(), emptyMap(), emptyMap()) }
    }

    /**
     * Phase 2 (H5): the stroke's tiles are installed; its items go in exactly as a redo puts them (all or nothing), each new
     * line with the tiles it is known to cover.
     */
    private fun installPendingItems(items: PendingItems) {
        if (items.slabs.isEmpty() && items.lines.isEmpty()) return
        nativeLines.addBrushes(items.brushes, items.assets)
        applyItemChanges(items.slabs, items.lines, forward = true, footprints = items.footprints)
    }

    /**
     * One tile of a stroke or a fill kept as a slab ([unit], owned by the result). When the tile's TOP item is a slab with
     * the same plain operator (normal on normal, erase on erase: both stack as "over"), the unit is merged into it and that
     * slab's tile changes, the old texture going into the step like an ordinary tile's, so undo puts it back. Otherwise it
     * is a new slab at [seq]. This keeps a layer's slab memory to about one texture per tile per run of plain strokes
     * between lines (review of v1.2: slabs grew without limit). Nothing is applied to NativeLines here.
     */
    private fun slabTile(layer: Layer, celId: String?, plane: LinePlane, key: Long, unit: Int, op: String, seq: Long): UndoLog.SlabChange<Int> {
        if (op == "normal" || op == "erase") {
            val topSeq = nativeLines.seqsAt(plane, key).maxOrNull()
            val top = topSeq?.let { t -> nativeLines.slabsAt(plane, key).firstOrNull { it.seq == t } }
            if (topSeq != null && top != null && top.op == op) {
                val merged = try { overTile(top.texture, unit, key) } finally { recycleLayerTex(unit) }
                return UndoLog.SlabChange(layer.id, celId, key, topSeq, UndoLog.SlabValue(top.texture, op), UndoLog.SlabValue(merged, op))
            }
        }
        return UndoLog.SlabChange(layer.id, celId, key, seq, null, UndoLog.SlabValue(unit, op))
    }

    /**
     * [over] composited over [under] (premultiplied "over"), as a new tile the caller owns. Through the commit program's
     * RGBA branch, so it also runs inside [endStroke], where [composeRecordedTile] may not.
     */
    private fun overTile(under: Int, over: Int, key: Long): Int {
        val out = newLayerTile()
        try {
            initializeTile(out, null, false)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            attach(out)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glDisable(GLES30.GL_BLEND)
            commitProg.use()
            GLES30.glUniform1i(commitProg.loc("u_rgbaStroke"), 1)
            GLES30.glUniform1f(commitProg.loc("u_tileSize"), size.toFloat())
            GLES30.glUniform1i(commitProg.loc("u_layer"), 0)
            GLES30.glUniform1i(commitProg.loc("u_stroke"), 1)
            GLES30.glUniform3f(commitProg.loc("u_color"), 0f, 0f, 0f)
            GLES30.glUniform1f(commitProg.loc("u_strokeScale"), 1f)
            GLES30.glUniform1i(commitProg.loc("u_erase"), 0)
            GLES30.glUniform1i(commitProg.loc("u_blend"), 0)
            GLES30.glUniform1i(commitProg.loc("u_smudge"), 0)
            GLES30.glUniform1f(commitProg.loc("u_layerOpacity"), 1f)
            val ox = (Tiles.tx(key) * size).toFloat(); val oy = (Tiles.ty(key) * size).toFloat()
            GLES30.glUniform2f(commitProg.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
            GLES30.glBindVertexArray(tileVao)
            bindTextures(under, over)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Slab merge rendering failed" }
        } catch (e: Throwable) {
            recycleLayerTex(out)
            throw e
        }
        return out
    }

    /** The operator a stroke that is kept as a slab applies with: its own blend (smudge and tuft strokes are plain paint). */
    private fun strokeSlabOp(): String = when (blend) {
        StrokeBlend.ERASE -> "erase"
        StrokeBlend.MULTIPLY -> "multiply"
        StrokeBlend.SCREEN -> "screen"
        StrokeBlend.NORMAL -> "normal"
    }

    /**
     * The live stroke's own contribution to one tile, committed onto a CLEARED tile with the NORMAL operator (as
     * [prepareRecordedLine] does for a line): premultiplied colour with the stroke's opacity, ready to be applied with
     * its operator in seq order. A smudge's carried paint is kept as it landed: without "paint" it only lands where the
     * layer [under] it had paint (Smudge Decision 4), so the unit is masked by that. The caller owns the returned texture.
     */
    private fun renderStrokeUnit(strokeTex: Int, key: Long, under: Int?): Int {
        val unit = newLayerTile()
        try {
            initializeTile(unit, null, false)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            attach(unit)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glDisable(GLES30.GL_BLEND)
            commitProg.use()
            setCommitUniforms(layerOpacity = 1f, asUnit = true)
            val ox = (Tiles.tx(key) * size).toFloat(); val oy = (Tiles.ty(key) * size).toFloat()
            GLES30.glUniform2f(commitProg.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
            clipTileStroke(key)   // a stroke round a tiled board is kept inside the board, as its paint is
            GLES30.glBindVertexArray(tileVao)
            bindTextures(if (smudge != null && !smudgePaint) under ?: clearTex else clearTex, strokeTex, key)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Stroke slab rendering failed" }
        } catch (e: Throwable) {
            recycleLayerTex(unit)
            throw e
        } finally { GLES30.glDisable(GLES30.GL_SCISSOR_TEST) }
        return unit
    }

    /**
     * Undo ([forward] false) or redo of a step's lines, slabs and bases. The step's tiles are put back by the caller, so
     * nothing is replayed. Removals go first: a baked line's slab takes the seq of the line that goes in the same step.
     */
    private fun applyNativeLineStep(s: UndoLog.Step<Int>, forward: Boolean) = applyItemChanges(s.slabs, s.lines, forward)

    private fun applyItemChanges(slabs: List<UndoLog.SlabChange<Int>>, lines: List<UndoLog.LineChange>, forward: Boolean,
                                 footprints: Map<Pair<LinePlane, String>, Set<Long>> = emptyMap()) =
        LineItems.apply(nativeLines, slabs, lines, forward, footprints, ::changePlane)

    /** Clear on a layer with lines or slabs: its pixels, its items and their bases go together, as ONE step (nothing comes back). */
    private fun clearLayerWithLines(layer: Layer, shown: Set<String>?) {
        settleWatercolourFade()
        val tiles = ArrayList<UndoLog.TileChange<Int>>()
        var items = LineItems.Changes.NONE
        for (plane in nativeLines.itemPlanes().filter { it.layerId == layer.id && (shown == null || it.celId in shown) }) {
            items += LineItems.removal(nativeLines, plane, layer.id, engineCel(layer, plane))
        }
        val planes: Map<String?, HashMap<Long, Int>> =
            if (layer.sharedCel == null) mapOf(null to layer.tiles) else layer.cels.filterKeys { shown == null || it in shown }.mapKeys { it.key }
        for ((cel, map) in planes) for ((key, tex) in map) tiles += UndoLog.TileChange(layer.id, key, tex, null, cel)
        for (c in tiles) put(c.layerId, c.key, null, c.celId)
        applyItemChanges(items.slabs, items.lines, forward = true)
        undo.push(UndoLog.Step(tiles, lines = items.lines, slabs = items.slabs))
    }

    /** DRG-d: said when a smudge turned sections of editable lines into paint (how many sections). GL thread. */
    var onLineSectionsBaked: ((Int) -> Unit)? = null

    /**
     * DRG-d (JB-5.20e K25, the owner's "smudge has the drop feature"): a smudge stroke just committed over editable lines.
     * Each line it touched is cut at the edges of what it touched (the same cut the line erasers make), the touched pieces
     * become paint at their own place in time order (Rasterize Down), and the untouched pieces stay editable lines. All of
     * it joins the smudge's own undo step: one press, one step. The smudge picked its colour up from the picture as it
     * stood, so the picture does not jump; and no copy of a touched piece stays on a line that is moved later. If the cut
     * or the bake is refused (memory, a line that won't redraw), the smudge stays as painted and the lines stay lines.
     */
    private fun takeTouchedLines(layer: Layer, cels: Set<String?>, trail: cc.joycreator.joybrush.androidkit.lines.SmudgeTrail) {
        val path = trail.path() ?: return
        val smudgeStep = undo.peekUndo() ?: return
        val cuts = ArrayList<cc.joycreator.joybrush.androidkit.lines.LineCutPlan.Cut>()
        val bake = LinkedHashSet<cc.joycreator.joybrush.core.stroke.LineAddress>()
        for (cel in cels) {
            val plane = linePlane(layer, cel)
            val planned = cc.joycreator.joybrush.androidkit.lines.SmudgeTake.plan(plane, nativeLines.lines(plane), path) { nativeLines.brush(it.brushId) }
            cuts += planned.cuts; bake += planned.bake
        }
        if (bake.isEmpty()) return
        var pushed = 0
        try {
            if (cuts.isNotEmpty()) { editLines(cc.joycreator.joybrush.androidkit.lines.LineEdit.Split(emptyList(), emptySet(), cuts)); pushed++ }
            bakeLines(bake); pushed++
        } catch (e: Exception) {
            // Each edit is all or nothing, so only the bake can have failed after a cut: the cut pieces stay lines (the picture
            // unchanged) and join the smudge's step, so one undo still takes all of it back and no redo is left dangling.
            android.util.Log.w("JoyBrushLines", "smudge left the lines it touched as lines: ${e.message}")
            if (pushed > 0) undo.mergeNewest(pushed + 1)
            return
        }
        check(undo.peekUndo() !== smudgeStep) { "the smudge's line sections made no step" }
        undo.mergeNewest(pushed + 1)
        onLineSectionsBaked?.invoke(bake.size)
    }

    /**
     * Rasterize Down (editable lines v1.2 H3): each chosen line becomes a pixel slab at its own seq and the record goes, as
     * ONE undo step. The tiles do not change: a slab composes to exactly what its line drew. The units rendered here are
     * taken over by the slabs, so nothing is copied.
     */
    private fun bakeLines(ids: Set<LineAddress>) {
        val byPlane = LinkedHashMap<LinePlane, MutableList<StrokeRecord>>()
        for (a in ids) {
            val layer = layers[a.layerId] ?: throw IllegalArgumentException("That layer is gone")
            require(!layer.isMask) { "Masks hold no lines" }
            val plane = LinePlane(a.layerId, a.celId ?: layer.sharedCel)
            val record = nativeLines.record(plane, a.recordId) ?: throw IllegalArgumentException("That line is gone (undone or deleted)")
            byPlane.getOrPut(plane) { ArrayList() } += record
        }
        if (byPlane.isEmpty()) return
        // H7: each baked line's unit is rendered and kept (it becomes the slab): estimate them before rendering any.
        val unitTiles = byPlane.entries.sumOf { (plane, baked) -> baked.sumOf { nativeLines.footprint(plane, it.id).size.toLong() } }
        LineEditBudget.refusal(LineEditBudget.bytes(unitTiles, 0L) + wcLineCacheReservation())
            ?.let { throw IllegalStateException(it) }
        val units = ArrayList<RecordedLineUnit>()
        var committed = false
        try {
            var items = LineItems.Changes.NONE
            for ((plane, baked) in byPlane) {
                val layer = layers.getValue(plane.layerId)
                val rendered = HashMap<String, LineBake.Unit>()
                for (r in baked) {
                    val brush = nativeLines.brush(r.brushId) ?: throw IllegalArgumentException("This line's brush is missing from the drawing")
                    val unit = prepareRecordedLine(layer.id, r, brush).also { units += it }
                    rendered[r.id] = LineBake.Unit(unit.op, unit.tiles)
                }
                items += LineBake.plan(nativeLines, plane, layer.id, engineCel(layer, plane), baked.sortedBy { it.seq }, rendered)
            }
            applyItemChanges(items.slabs, items.lines, forward = true)
            try {
                undo.push(UndoLog.Step(emptyList(), lines = items.lines, slabs = items.slabs))
            } catch (e: Throwable) {
                applyItemChanges(items.slabs, items.lines, forward = false)
                throw e
            }
            committed = true   // the slabs own the units' textures now
        } finally {
            if (!committed) units.forEach(::discardRecordedLine)
        }
    }

    /** Does the layer hold editable lines or pixel slabs on any plane? (Other strokes there become slabs.) */
    fun layerHasLines(layerId: String): Boolean = nativeLines.hasItemsOnLayer(layerId)

    /** What a save keeps of the lines: each live plane's records, the tiles they cross, and those tiles' bases. */
    class LineSave(val records: Map<LinePlane, List<StrokeRecord>>, val crossed: Map<LinePlane, Set<Long>>,
                   val bases: Map<Pair<LinePlane, Long>, ByteArray>, val brushes: Map<String, BrushPreset>,
                   /** v1.2 H13: each plane's pixel slabs, seq to (operator, bytes per tile). A plane of slabs alone has no records. */
                   val slabs: Map<LinePlane, Map<Long, Pair<String, Map<Long, ByteArray>>>> = emptyMap(),
                   /** Unibrush U4: the kept brushes' tip pictures, by brush id (what their lines are redrawn with). */
                   val assets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap())

    /** GL thread. Whether [lineSave] would have anything, without reading a tile. */
    fun hasLineItems(): Boolean = nativeLines.itemPlanes().any { p ->
        layers[p.layerId]?.let { it.sharedCel == null || p.celId in it.cels } == true }

    /**
     * GL thread. A deleted layer's or frame's lines are history only and are not saved. The bases and slabs read back go
     * past [spillAboveBytes] to a file in [spillDir]: lines all over forty layers are more than the heap holds.
     */
    fun lineSave(spillDir: java.io.File? = null, spillAboveBytes: Long = 64L shl 20): LineSave {
        paintWaitingTileStroke()
        settleWatercolourFade()
        settleLift()
        val records = LinkedHashMap<LinePlane, List<StrokeRecord>>()
        val crossed = LinkedHashMap<LinePlane, Set<Long>>()
        val kept = cc.joycreator.joybrush.androidkit.io.SpillingTiles<Int>(spillDir, spillAboveBytes, reusable = true)
        var next = 0
        val bases = cc.joycreator.joybrush.androidkit.io.Refiled<Pair<LinePlane, Long>>()
        val slabs = LinkedHashMap<LinePlane, Map<Long, Pair<String, Map<Long, ByteArray>>>>()
        for (plane in nativeLines.itemPlanes()) {
            val layer = layers[plane.layerId] ?: continue
            if (layer.sharedCel != null && plane.celId !in layer.cels) continue
            val lines = nativeLines.lines(plane)
            records[plane] = lines
            val keys = nativeLines.crossedKeys(plane)
            crossed[plane] = keys
            for (key in keys) nativeLines.base(plane, key)?.let {
                val bytes = readTexture(it)
                if (!Tiles.isBlank(bytes)) { val id = next++; kept[id] = bytes; bases.takeFrom(plane to key, kept, id) }
            }
            // v1.2 H13: the plane's pixel slabs go to disk with it.
            val planeSlabs = LinkedHashMap<Long, Pair<String, Map<Long, ByteArray>>>()
            for (seq in nativeLines.slabSeqs(plane)) {
                val slab = nativeLines.slab(plane, seq) ?: continue
                val read = cc.joycreator.joybrush.androidkit.io.Refiled<Long>()
                for ((key, tex) in slab.tiles) { val id = next++; kept[id] = readTexture(tex); read.takeFrom(key, kept, id) }
                planeSlabs[seq] = slab.op to read
            }
            if (planeSlabs.isNotEmpty()) slabs[plane] = planeSlabs
        }
        return LineSave(records, crossed, bases, nativeLines.brushes(), slabs, nativeLines.assets())
    }

    /**
     * GL thread, after a drawing's tiles (its looks) are in: its lines, their brushes, the bases under them and its pixel
     * slabs (v1.2 H13). A tile in [compose] kept no look (a cel of slabs alone): its picture is base + slabs, composed here.
     */
    fun loadLines(records: Map<LinePlane, List<StrokeRecord>>, bases: Map<Pair<LinePlane, Long>, ByteArray>,
                  brushes: Map<String, BrushPreset>,
                  slabs: Map<LinePlane, Map<Long, Pair<String, Map<Long, ByteArray>>>> = emptyMap(),
                  compose: Map<LinePlane, Set<Long>> = emptyMap(),
                  brushAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()) {
        nativeLines.addBrushes(brushes, brushAssets.filterKeys { it in brushes })
        for ((plane, list) in records) for (r in list.sortedBy { it.seq }) nativeLines.put(plane, r.id, r)
        for ((at, bytes) in bases) nativeLines.setBase(at.first, at.second, uploadTile(newLayerTile(), bytes))
        for ((plane, bySeq) in slabs) for ((seq, slab) in bySeq) for ((key, bytes) in slab.second) {
            nativeLines.setSlab(plane, seq, key, uploadTile(newLayerTile(), bytes), slab.first)
        }
        for ((plane, keys) in compose) {
            val layer = layers[plane.layerId] ?: continue
            val store = planeTiles(layer, engineCel(layer, plane))
            for (key in keys) {
                val out = composeRecordedTile(tileItems(layer, plane, key, nativeLines.base(plane, key), emptyList()) { null })
                store.remove(key)?.let(::recycleLayerTex)
                if (out != null) store[key] = out
            }
            invalidateProjection(layer)
        }
    }

    /**
     * [work] on the drawing itself while a board is being tiled (12-24): the repeat is how the board is shown and how a stroke
     * is painted, not where its lines are, so lines are redrawn with it set aside, and it is there again afterwards.
     */
    private fun <T> untiled(work: () -> T): T {
        val tiled = tileBoardId
        tileBoardId = null
        try { return work() } finally { tileBoardId = tiled }
    }

    /**
     * One Select edit as ONE undo step: the affected tiles (old and new footprints) are re-rendered as
     * base ∘ every item crossing them (lines from the frozen brushes, slabs as they are), in seq order; bases follow the
     * crossing rule.
     */
    internal fun editLines(edit: LineEdit) {
        requireLocalPaint()
        if (tileBoardId != null) { untiled { editLines(edit) }; return }
        settleLift()
        settleWatercolourFade()
        check(!strokeInProgress && !wcFading && !mediaStrokeInProgress) { "Finish the stroke before editing lines" }
        check(framePreviews.isEmpty()) { "Stop playback before editing lines" }
        if (edit is LineEdit.Bake) { bakeLines(edit.ids); return }
        if (edit is LineEdit.Add && edit.erase != null) { replacePaintWithLines(edit, edit.erase); return }
        val brushes = when (edit) { is LineEdit.Replace -> edit.brushes; is LineEdit.Add -> edit.brushes; else -> emptyMap() }
        for ((id, preset) in brushes) {
            val known = nativeLines.brush(id)
            require(known == null || known == preset) { "Frozen brush \"$id\" already means another brush" }
        }
        fun brushOf(r: StrokeRecord): BrushPreset =
            brushes[r.brushId] ?: nativeLines.brush(r.brushId) ?: throw IllegalArgumentException("This line's brush is missing from the drawing")
        // Unibrush U7: a re-brush or paste to a brush that draws from pictures brings them; the drawing must then hold every
        // picture each written line needs, the same bytes under ids it knows, inside the saved-drawing budget: refused before
        // anything changes, as a new line's pictures are (lineAssetRefusal).
        val assets = when (edit) { is LineEdit.Replace -> edit.assets; is LineEdit.Add -> edit.assets; else -> emptyMap() }
        val written = when (edit) { is LineEdit.Replace -> (edit.after + edit.arrived).map { it.record }; is LineEdit.Add -> edit.records.map { it.record }; is LineEdit.Split -> edit.after.map { it.record } + edit.cuts.flatMap { it.pieces }; else -> emptyList() }
        for ((id, pngs) in assets) {
            require(id in brushes || nativeLines.brush(id) != null) { "Brush pictures name no brush" }
            require(nativeLines.asset(id)?.sameBytes(pngs) != false) { "These brush pictures differ from the ones this drawing keeps" }
        }
        for (r in written) {
            val needs = cc.joycreator.joybrush.core.brush.BrushAssetPaths.required(brushOf(r)).isNotEmpty()
            require(!needs || r.brushId in assets || nativeLines.asset(r.brushId) != null) { "This line's brush pictures are missing" }
        }
        if (assets.isNotEmpty()) {
            val all = assets + nativeLines.assets()
            cc.joycreator.joybrush.androidkit.io.FrozenBrushAssets.prepare((nativeLines.brushes() + brushes).filterKeys { it in all }, all, retainEntries = false)
        }
        // Concepts parity 4a (11-28): lines cut in their middle. Everything above each cut moves up to make room for the
        // later pieces (LineCutPlan) BEFORE the lists are built, so the edit below sees the moved items as they stand and
        // draws only what changed: the cut lines and their pieces. The moves change no pixel; they join the same ONE step.
        val cuts = if (edit is LineEdit.Split) edit.cuts else emptyList()
        val moves = if (cuts.isEmpty()) null else cutMoves(cuts)
        try {
            if (moves != null) LineItems.apply(nativeLines, moves.slabs, moves.lines, forward = true, moves.footprints, ::changePlane)
            editLinesAfterMoves(edit, brushes, assets, moves, ::brushOf)
        } catch (e: Throwable) {
            if (moves != null) {
                try { LineItems.apply(nativeLines, moves.slabs, moves.lines, forward = false, moves.footprints, ::changePlane) }
                catch (secondary: Throwable) { e.addSuppressed(secondary) }
                moves.copies.forEach(::recycleLayerTex)
            }
            throw e
        }
    }

    /**
     * Make editable lines (cloud job 03): the paint under [mask] on the lines' layer is erased exactly as the fill pen
     * erases (its tiles, and on a plane holding items an erase slab at the plane's next seq), THEN [edit]'s lines are
     * added over it, and the two are ONE undo step ([PaintToLines]). The erase is planned (and a too-large shape refused)
     * before anything changes; a refused add takes the erase back.
     */
    private fun replacePaintWithLines(edit: LineEdit.Add, mask: cc.joycreator.joybrush.core.select.SelectionMask) {
        val layerId = edit.records.map { it.address.layerId }.distinct().singleOrNull()
            ?: throw IllegalArgumentException("Traced lines go on one layer")
        require(layers[layerId]?.isMask == false) { "Masks hold no lines" }
        val ownership = boardDocument?.let { cc.joycreator.joybrush.core.doc.RegionDocumentOps.paintPlans(it, emptyMap())[layerId] }
        val erase = cc.joycreator.joybrush.core.fill.MaskPaintMode.ERASE
        val tiles = cc.joycreator.joybrush.androidkit.tools.FillPenRaster.plan(mask, 0, 1f, erase, ownership) { readTile(layerId, it) }
        cc.joycreator.joybrush.androidkit.lines.PaintToLines.oneStep(undo,
            erase = { if (tiles.isNotEmpty()) replaceTiles(layerId, tiles, fill = FillRequest(mask, 0, 1f, erase)) },
            add = { editLines(edit.copy(erase = null)) },
            takeBack = { undoStep() })
    }

    /** What making room for cut pieces moves: net line and slab changes (one per address), and the slab copies it made. */
    private class CutMoves(val lines: List<UndoLog.LineChange>, val slabs: List<UndoLog.SlabChange<Int>>,
                           val footprints: Map<Pair<LinePlane, String>, Set<Long>>, val copies: List<Int>,
                           val plans: Map<LinePlane, cc.joycreator.joybrush.androidkit.lines.LineCutPlan.Plan>)

    private fun cutMoves(cuts: List<cc.joycreator.joybrush.androidkit.lines.LineCutPlan.Cut>): CutMoves {
        val lines = ArrayList<UndoLog.LineChange>()
        val slabs = ArrayList<UndoLog.SlabChange<Int>>()
        val footprints = HashMap<Pair<LinePlane, String>, Set<Long>>()
        val copies = ArrayList<Int>()
        val plans = LinkedHashMap<LinePlane, cc.joycreator.joybrush.androidkit.lines.LineCutPlan.Plan>()
        try {
            for ((plane, ofPlane) in cuts.groupBy { c ->
                val layer = layers[c.address.layerId] ?: throw IllegalArgumentException("That layer is gone")
                LinePlane(c.address.layerId, c.address.celId ?: layer.sharedCel)
            }) {
                val layer = layers.getValue(plane.layerId)
                val cel = engineCel(layer, plane)
                val plan = cc.joycreator.joybrush.androidkit.lines.LineCutPlan.plan(nativeLines.lines(plane), nativeLines.slabSeqs(plane), ofPlane)
                plans[plane] = plan
                val made = LineCutMoves.of(nativeLines, plane, layer.id, cel, plan) { tex -> copyOfTile(tex).also(copies::add) }
                lines += made.lines; slabs += made.slabs; footprints += made.footprints
            }
        } catch (e: Throwable) {
            copies.forEach(::recycleLayerTex)
            throw e
        }
        return CutMoves(lines, slabs, footprints, copies, plans)
    }

    /** DRG-e: the lines that stay as they are and reach [affected] (each with its whole reach and brush). */
    private fun standingOn(plane: LinePlane, affected: Set<Long>, newById: Map<String, StrokeRecord>,
                           brushOf: (StrokeRecord) -> BrushPreset): List<LineTileClip.Standing> {
        val seen = HashSet<String>()
        val out = ArrayList<LineTileClip.Standing>()
        for (key in affected) for (r in nativeLines.linesAt(plane, key)) {
            if (newById[r.id] == r && seen.add(r.id)) out += LineTileClip.Standing(nativeLines.footprint(plane, r.id), brushOf(r))
        }
        return out
    }

    /** The changed lines of [newList] that can be drawn a batch of tiles at a time. */
    private fun freshStanding(plane: LinePlane, newList: List<StrokeRecord>, brushOf: (StrokeRecord) -> BrushPreset): List<LineTileClip.Standing> =
        newList.filter { nativeLines.record(plane, it.id) != it && LineTileClip.clips(brushOf(it)) }
            .map { LineTileClip.Standing(nativeLines.estimate(it, brushOf(it)), brushOf(it)) }

    private fun editLinesAfterMoves(edit: LineEdit, brushes: Map<String, BrushPreset>,
                                    assets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs>, moves: CutMoves?,
                                    brushOf: (StrokeRecord) -> BrushPreset) {
        // The next list of every plane the edit touches.
        val next = LinkedHashMap<LinePlane, MutableList<StrokeRecord>>()
        val nextSeq = HashMap<LinePlane, Long>()
        val taken = HashMap<LinePlane, HashSet<String>>()
        fun list(p: LinePlane) = next.getOrPut(p) { nativeLines.lines(p).toMutableList() }
        fun planeOf(a: cc.joycreator.joybrush.core.stroke.LineAddress): LinePlane {
            val layer = layers[a.layerId] ?: throw IllegalArgumentException("That layer is gone")
            require(!layer.isMask) { "Masks hold no lines" }
            return LinePlane(a.layerId, a.celId ?: layer.sharedCel)
        }
        fun add(records: List<cc.joycreator.joybrush.core.stroke.AddressedStroke>) {
            for (a in records) {
                val p = planeOf(a.address); val l = list(p)
                require(taken.getOrPut(p) { l.mapTo(HashSet()) { it.id } }.add(a.address.recordId)) { "A line with that name is already there" }
                // One past every item of the plane (a slab holds a seq too), and past the lines this edit already added.
                val seq = maxOf(nextSeq[p] ?: 0L, nativeLines.nextSeq(p))
                nextSeq[p] = seq + 1L
                l += a.record.copy(seq = seq)
            }
        }
        when (edit) {
            is LineEdit.Replace -> {
                cc.joycreator.joybrush.androidkit.lines.LineListEdit.replace(edit.after) { list(planeOf(it)) }
                cc.joycreator.joybrush.androidkit.lines.LineListEdit.remove(edit.left) { list(planeOf(it)) }
                add(edit.arrived)
            }
            is LineEdit.Add -> add(edit.records)
            is LineEdit.Delete -> cc.joycreator.joybrush.androidkit.lines.LineListEdit.remove(edit.ids) { list(planeOf(it)) }
            is LineEdit.Bake -> error("Rasterize Down is handled above")
            // 11-27 (orchestrator-approved, the one change here): shortened lines in place, erased lines out, one step.
            is LineEdit.Split -> {
                cc.joycreator.joybrush.androidkit.lines.LineSplitApply.apply(edit) { list(planeOf(it)) }
                for ((plane, plan) in moves?.plans.orEmpty()) {
                    val l = list(plane)
                    for ((id, first) in plan.first) {
                        val i = l.indexOfFirst { it.id == id }
                        require(i >= 0) { cc.joycreator.joybrush.androidkit.lines.LineSplitApply.GONE }
                        l[i] = first.copy(seq = l[i].seq)
                    }
                    l += plan.extra
                }
            }
        }
        if (brushes.isNotEmpty() || assets.isNotEmpty()) nativeLines.addBrushes(brushes, assets)
        val tileChanges = ArrayList<UndoLog.TileChange<Int>>()
        val slabChanges = ArrayList<UndoLog.SlabChange<Int>>()
        val lineChanges = ArrayList<UndoLog.LineChange>()
        val units = ArrayList<RecordedLineUnit>()
        val made = ArrayList<Int>()          // fresh textures, recycled if the edit fails
        val baseUpdates = ArrayList<Triple<LinePlane, Long, Int?>>()
        val newFootprints = HashMap<Pair<LinePlane, String>, Set<Long>>()   // fresh lines: what they may draw on
        // H7: every unit and composed tile this edit holds at once, estimated BEFORE anything is rendered, so a phone is
        // never taken to the edge half way through an edit (footprints are supersets: the estimate errs on the safe side).
        var unitTiles = 0L
        var clippedTiles = 0L   // of these, the ones of lines that can be drawn a batch of tiles at a time
        var composedTiles = 0L
        val plannedAffected = LinkedHashMap<LinePlane, Set<Long>>()
        for ((plane, newList) in next) {
            val oldList = nativeLines.lines(plane)
            val oldById = oldList.associateBy { it.id }
            val newById = newList.associateBy { it.id }
            val gone = oldList.filter { o -> newById[o.id] != o }
            val fresh = newList.filter { n -> oldById[n.id] != n }
            if (gone.isEmpty() && fresh.isEmpty()) continue
            val affected = HashSet<Long>()
            gone.forEach { affected += nativeLines.footprint(plane, it.id) }
            for (r in fresh) nativeLines.estimate(r, brushOf(r)).let { affected += it; unitTiles += it.size; if (LineTileClip.clips(brushOf(r))) clippedTiles += it.size }
            plannedAffected[plane] = affected
            composedTiles += 2L * affected.size   // the composed tile and, at most, a new base
        }
        // DRG-e: the lines standing on the affected tiles are drawn in batches of tiles (LineTileClip.batches), each let go
        // before the next, so they hold one batch's worth in whatever room the fresh lines and composed tiles leave.
        val room = (LineEditBudget.LIMIT_BYTES - wcLineCacheReservation()) / LineEditBudget.TILE_BYTES - unitTiles - composedTiles
        fun fits(room: Long, withFresh: Boolean) = plannedAffected.all { (plane, affected) ->
            val newList = next.getValue(plane)
            val newById = newList.associateBy { it.id }
            val drawn = standingOn(plane, affected, newById) { brushOf(it) }
            LineTileClip.batches(affected, if (withFresh) drawn + freshStanding(plane, newList, brushOf) else drawn, room, size) != null
        }
        // Lines by the hundred (12-23): a page of small lines recoloured was "too big a change", because every changed line
        // was drawn whole and held to the end. When they do not fit so, they are drawn in the same batches as the lines
        // standing beside them, each kept on the batch's tiles alone.
        val freshInBatches = !fits(room, false) && clippedTiles > 0
        val batchRoom = if (freshInBatches) room + clippedTiles else room
        val planFits = !freshInBatches && fits(room, false) || freshInBatches && fits(batchRoom, true)
        (if (!planFits) LineEditBudget.MESSAGE else null)
            ?.let {
                // Said in the log with its numbers: one wide line refused as "too many lines" is a budget to look at, not a person's mistake.
                android.util.Log.w("JoyBrushLines", "edit refused for room: $unitTiles fresh line tiles, $composedTiles composed tiles, $batchRoom tiles left for a batch of standing lines, ${wcLineCacheReservation() shr 20} MB kept for the watercolour line cache, limit ${LineEditBudget.LIMIT_BYTES shr 20} MB")
                throw IllegalStateException(it)
            }
        try {
            pageHandlesInEdit = pageTextureHandles()
            for ((plane, newList) in next) {
                val layer = layers.getValue(plane.layerId)
                val cel = engineCel(layer, plane)
                val oldList = nativeLines.lines(plane)
                newList.sortBy { it.seq }
                val oldById = oldList.associateBy { it.id }
                val newById = newList.associateBy { it.id }
                val gone = oldList.filter { o -> newById[o.id] != o }
                val fresh = newList.filter { n -> oldById[n.id] != n }
                if (gone.isEmpty() && fresh.isEmpty()) continue
                // Render every line of the new list that reaches an affected tile; fresh lines first, they widen it.
                val affected = HashSet<Long>()
                gone.forEach { affected += nativeLines.footprint(plane, it.id) }
                val rendered = HashMap<String, RecordedLineUnit>()
                val freshFootprint = HashMap<String, Set<Long>>()
                // Tile -> the changed lines drawn with that tile's batch (their guessed footprints are never too small).
                val freshAt = HashMap<Long, ArrayList<StrokeRecord>>()
                for (r in fresh) {
                    if (freshInBatches && LineTileClip.clips(brushOf(r))) {
                        val footprint = nativeLines.estimate(r)
                        freshFootprint[r.id] = footprint
                        newFootprints[plane to r.id] = footprint
                        affected += footprint
                        for (key in footprint) freshAt.getOrPut(key) { ArrayList() } += r
                        continue
                    }
                    val unit = prepareRecordedLine(layer.id, r, brushOf(r)).also { units += it }
                    rendered[r.id] = unit
                    val footprint = nativeLines.estimate(r) + unit.tiles.keys
                    freshFootprint[r.id] = footprint
                    newFootprints[plane to r.id] = footprint
                    affected += footprint
                }
                // Tile -> every changed line that reaches it (each tile used to ask all of them).
                val freshOn = HashMap<Long, ArrayList<StrokeRecord>>()
                for (r in fresh) for (key in freshFootprint.getValue(r.id)) freshOn.getOrPut(key) { ArrayList() } += r
                tileCheckpoints.mark { "line edit: ${fresh.size} fresh lines drawn on ${rendered.values.sumOf { it.tiles.size }} tiles (${fresh.size - rendered.size} more with their batches), ${affected.size} tiles affected" }
                val tiles = planeTiles(layer, cel)
                // DRG-e: the standing lines are drawn batch by batch, each line kept only on the batch's tiles, and let go
                // once the batch is composed. The plan is the budget's own; the fresh lines' real tiles may add a batch.
                val inBatches = standingOn(plane, affected, newById) { brushOf(it) }.let { if (freshInBatches) it + freshStanding(plane, newList, brushOf) else it }
                val batches = LineTileClip.batches(affected, inBatches, batchRoom, size)
                    ?: throw IllegalStateException(LineEditBudget.MESSAGE)
                for ((batchIndex, batch) in batches.withIndex()) {
                    val batchUnits = HashMap<String, RecordedLineUnit>()
                    try {
                        fun draw(r: StrokeRecord) {
                            if (r.id in rendered) return
                            rendered[r.id] = prepareRecordedLine(layer.id, r, brushOf(r), batch).also { batchUnits[r.id] = it }
                            // Thousands of lines sent at once held the graphics chip for minutes, and the whole screen waits
                            // for it: it is let finish now and then, so the buttons keep answering.
                            if (batchUnits.size % PACE_LINES == 0) GLES30.glFinish()
                        }
                        for (key in batch) {
                            for (r in nativeLines.linesAt(plane, key)) if (newById[r.id] == r) draw(r)   // else gone or replaced: not drawn any more
                            freshAt[key]?.forEach(::draw)
                        }
                        for (key in batch) {
                            if (batchUnits.size >= PACE_LINES) GLES30.glFinish()
                            val before = nativeLines.linesAt(plane, key)
                            val crossedBefore = nativeLines.isCrossed(plane, key)
                            // The lines that will cross it: the ones standing as they are, and the fresh ones that reach it.
                            val after = (before.filter { newById[it.id] == it } + freshOn[key].orEmpty()).sortedBy { it.seq }
                            val crossedAfter = after.isNotEmpty() || nativeLines.slabsAt(plane, key).isNotEmpty()
                            if (!crossedBefore && !crossedAfter) continue
                            val current = tiles[key]
                            var base = nativeLines.base(plane, key)
                            if (!crossedBefore) {
                                // First crossed now: the tile as it is IS its base.
                                base = current?.let { copyOfTile(it).also(made::add) }
                                if (base != null) {
                                    slabChanges += UndoLog.SlabChange(layer.id, cel, key, 0L, null, UndoLog.SlabValue(base, "normal"))
                                    baseUpdates += Triple(plane, key, base)
                                }
                            }
                            val out: Int? = if (crossedAfter) {
                                composeRecordedTile(tileItems(layer, plane, key, base, after) { rendered[it.id] })?.also(made::add)
                            } else {
                                // No item crosses it any more: the tile is its base again, and the base goes.
                                val kept = base
                                if (kept != null) {
                                    slabChanges += UndoLog.SlabChange(layer.id, cel, key, 0L, UndoLog.SlabValue(kept, "normal"), null)
                                    baseUpdates += Triple(plane, key, null)
                                }
                                kept?.let { copyOfTile(it).also(made::add) }
                            }
                            if (out != current) tileChanges += UndoLog.TileChange(layer.id, key, current, out, cel)
                        }
                    } finally {
                        for ((id, u) in batchUnits) { discardRecordedLine(u); rendered.remove(id) }
                    }
                    tileCheckpoints.mark { "line edit batch ${batchIndex + 1}/${batches.size}: ${batch.size} tiles, ${batchUnits.size} lines drawn" }
                }
                for (o in gone) if (newById[o.id] == null) lineChanges += UndoLog.LineChange(layer.id, cel, o.id, CelComposer.Line(o.seq, o), null)
                for (n in fresh) {
                    val o = oldById[n.id]
                    lineChanges += UndoLog.LineChange(layer.id, cel, n.id, o?.let { CelComposer.Line(it.seq, it) }, CelComposer.Line(n.seq, n))
                }
            }
        } catch (e: Throwable) {
            made.forEach(::recycleLayerTex)
            throw e
        } finally {
            pageHandlesInEdit = null
            units.forEach(::discardRecordedLine)
        }
        if (lineChanges.isEmpty()) { made.forEach(::recycleLayerTex); return }
        // Commit: pixels, bases and lines in the same GL turn, then ONE step.
        for (c in tileChanges) put(c.layerId, c.key, c.after, c.celId)
        for ((plane, key, tex) in baseUpdates) nativeLines.setBase(plane, key, tex)
        for (c in lineChanges) {
            val plane = changePlane(c.layerId, c.celId)
            nativeLines.put(plane, c.id, c.after?.record, newFootprints[plane to c.id])
        }
        if (moves == null) { undo.push(UndoLog.Step(tileChanges, lines = lineChanges, slabs = slabChanges)); return }
        // A moved line that this edit also changed (a cut line above another cut) is one change, from where it was.
        val merged = LinkedHashMap<Triple<String, String?, String>, UndoLog.LineChange>()
        for (c in moves.lines) merged[Triple(c.layerId, c.celId, c.id)] = c
        for (c in lineChanges) {
            val at = Triple(c.layerId, c.celId, c.id)
            val moved = merged[at]
            merged[at] = if (moved == null) c else UndoLog.LineChange(c.layerId, c.celId, c.id, moved.before, c.after)
        }
        undo.push(UndoLog.Step(tileChanges, lines = merged.values.toList(), slabs = moves.slabs + slabChanges))
    }

    // ── lift preview (Select's live drag; NATIVE_LINES_V1 v1.1) ──────────────
    // While lines are lifted, each plane they cross shows base ∘ the OTHER lines on those tiles, and the lifted lines are
    // drawn on top through the selection's homography. Nothing here is history: the plane's own tiles are set aside and
    // put back by [endLift], which every reading or mutating entry calls first ([settleLift]), so a save, an undo or a
    // stroke never sees the preview.
    private class Lift(
        val ids: Set<cc.joycreator.joybrush.core.stroke.LineAddress>,
        val originals: Map<Pair<LinePlane, Long>, Int?>,   // the plane tiles set aside, put back on end
        val rest: List<Int>,                                  // textures shown instead (owned by the lift)
        var lifted: List<Pair<Long, Int>>,                    // (tile key, texture) drawn through the homography
    )
    private var lift: Lift? = null
    private var liftMatrix: FloatArray? = null   // column-major document homography (null = identity)
    private var liftProg: GlProgram? = null
    /** EVD-g: the live Bend preview: per floating tile, where its mesh points land (document px); null = [liftMatrix]. */
    private var liftMesh: Map<Long, FloatArray>? = null
    /** EVD-c: Adjust colour previewed on the lifted paint (hue degrees, saturation, brightness); null = as it is. */
    private var liftHsb: FloatArray? = null
    private var liftHsbProg: GlProgram? = null
    private var liftMeshProg: GlProgram? = null
    private var liftMeshVao = 0
    private var liftMeshVbo = 0
    private var liftMeshIbo = 0

    val lifting: Boolean get() = lift != null
    /** How many lines an edit sends the graphics chip before it waits for them. */
    private val PACE_LINES = 32

    /** Ends any lift before something reads or changes the planes (the preview is never pixel truth). */
    private fun settleLift() { if (lift != null) endLift() }

    /** Lift [ids] (one Select gesture): build the rest-of-plane tiles and the lifted lines' own tiles. GL thread. */
    internal fun beginLift(ids: Set<cc.joycreator.joybrush.core.stroke.LineAddress>) {
        settleLift()
        settleWatercolourFade()
        check(!strokeInProgress && !wcFading && !mediaStrokeInProgress) { "Finish the stroke before moving lines" }
        val selected = ids.singleOrNull()?.let { address ->
            val layer = layers[address.layerId] ?: return@let null
            val plane = LinePlane(address.layerId, address.celId ?: layer.sharedCel)
            val record = nativeLines.record(plane, address.recordId) ?: return@let null
            val brush = nativeLines.brush(record.brushId) ?: return@let null
            if (brush.engine == ENGINE_WATERCOLOUR && nativeLines.footprint(plane, record.id).size <= wcLineCacheTiles)
                address.layerId to address.recordId else null
        }
        // Lift also retains units, a rest-of-plane and the selected preview. Refuse before allocating.
        var liftUnitTiles = 0L
        var liftComposedTiles = 0L
        // A tile with nothing on it but lifted lines IS the lifted lines: it is taken as it stands, and nothing on it is
        // drawn again (12-23: a whole page of lines could not be lifted at all, it was "too many" to draw).
        val alone = HashMap<LinePlane, Set<Long>>()
        for ((plane, addresses) in ids.groupBy { LinePlane(it.layerId, it.celId ?: layers[it.layerId]?.sharedCel) }) {
            val every = addresses.flatMapTo(LinkedHashSet()) { nativeLines.footprint(plane, it.recordId) }
            val wanted = addresses.mapTo(HashSet()) { it.recordId }
            val whole = if (selected != null) emptySet() else every.filterTo(HashSet()) { nativeLines.holdsOnly(plane, it, wanted) }
            alone[plane] = whole
            liftComposedTiles += whole.size
            val keys = every.filterTo(LinkedHashSet()) { it !in whole }
            val records = keys.flatMap { nativeLines.linesAt(plane, it) }.distinctBy { it.id }
            // DRG-e: every line is kept only on the lifted lines' tiles, plus the widest one's drawing scratch.
            var widest = 0L
            for (r in records) {
                val reach = nativeLines.footprint(plane, r.id)
                liftUnitTiles += reach.count { it in keys }
                val brush = nativeLines.brush(r.brushId)
                widest = maxOf(widest, if (brush == null) reach.size.toLong() else LineTileClip.scratchTiles(reach, keys, brush, size).toLong())
            }
            liftUnitTiles += widest
            liftComposedTiles += 2L * keys.size
        }
        val reserve = if (selected == null) 0L else (wcLineCacheTiles + 1L) * size * size * 8L
        LineEditBudget.refusal(LineEditBudget.bytes(liftUnitTiles, liftComposedTiles) + reserve)
            ?.let { throw IllegalStateException(it) }
        if (selected != wcLineSelection) {
            wcLineRenderer?.release(); wcLineRenderer = null; wcLineReplay = null
            wcLineSelection = selected
            collectPaperTextures()
        }
        if (ids.isEmpty()) return
        val originals = LinkedHashMap<Pair<LinePlane, Long>, Int?>()
        val rest = ArrayList<Int>()
        val lifted = ArrayList<Pair<Long, Int>>()
        val units = ArrayList<RecordedLineUnit>()
        val made = ArrayList<Int>()
        try {
            for ((plane, addresses) in ids.groupBy { LinePlane(it.layerId, it.celId ?: layers[it.layerId]?.sharedCel) }) {
                val layer = layers[plane.layerId] ?: continue
                val wanted = addresses.map { it.recordId }.toSet()
                val all = nativeLines.lines(plane)
                val sel = all.filter { it.id in wanted }
                if (sel.isEmpty()) continue
                val keys = sel.flatMapTo(LinkedHashSet()) { nativeLines.footprint(plane, it.id) }
                val whole = alone[plane].orEmpty()
                val rendered = HashMap<String, RecordedLineUnit>()
                for (key in keys) if (key !in whole) for (r in nativeLines.linesAt(plane, key)) if (r.id !in rendered) {
                    val brush = nativeLines.brush(r.brushId) ?: continue
                    // DRG-e: only the lifted lines' tiles are shown from it (the lifted lines lie wholly inside them).
                    rendered[r.id] = prepareRecordedLine(layer.id, r, brush, keys).also { units += it }
                }
                val cel = engineCel(layer, plane)
                val tiles = planeTiles(layer, cel)
                for (key in keys) {
                    if (key in whole) {
                        val tex = tiles[key]
                        if (tex != null) lifted += key to copyOfTile(tex).also(made::add)
                        originals[plane to key] = tex
                        tiles.remove(key)
                        continue
                    }
                    val here = nativeLines.linesAt(plane, key)
                    // What stays: the base, the other lines and every slab. What lifts: the chosen lines alone.
                    val shown = composeRecordedTile(tileItems(layer, plane, key, nativeLines.base(plane, key),
                        here.filter { it.id !in wanted }) { rendered[it.id] })?.also(made::add)
                    composeRecordedTile(tileItems(layer, plane, key, null, here.filter { it.id in wanted },
                        withSlabs = false) { rendered[it.id] })?.also(made::add)?.let { lifted += key to it }
                    originals[plane to key] = tiles[key]
                    shown?.let(rest::add)
                    if (shown == null) tiles.remove(key) else tiles[key] = shown
                }
                invalidateProjection(layer)
            }
        } catch (e: Throwable) {
            // Put back whatever was set aside, then free everything this attempt made.
            for ((at, tex) in originals) layers[at.first.layerId]?.let { l ->
                val t = planeTiles(l, engineCel(l, at.first))
                if (tex == null) t.remove(at.second) else t[at.second] = tex
                invalidateProjection(l)
            }
            made.forEach(::recycleLayerTex)
            throw e
        } finally {
            units.forEach(::discardRecordedLine)
        }
        lift = Lift(ids, originals, rest, lifted)
        liftMatrix = null
        keepPlace.lifted()
    }

    /** The lifted lines' document -> document homography (row-major 3x3), null = identity. GL thread. */
    /** EVD-g: the lifted paint drawn through Select's Bend net (see [Resample.meshPoints]); null = back to the transform. GL thread. */
    internal fun setLiftMesh(mesh: Map<Long, FloatArray>?) { liftMesh = mesh }

    /** EVD-c: the lifted paint drawn with this colour shift (hue degrees, saturation, brightness); null = none. GL thread. */
    internal fun setLiftColour(hsb: FloatArray?) { liftHsb = hsb?.copyOf() }

    internal fun setLiftTransform(rowMajor: DoubleArray?) {
        liftMatrix = rowMajor?.let { m -> floatArrayOf(m[0].toFloat(), m[3].toFloat(), m[6].toFloat(), m[1].toFloat(), m[4].toFloat(),
            m[7].toFloat(), m[2].toFloat(), m[5].toFloat(), m[8].toFloat()) }
        keepPlace.moved(liftMatrix)
    }

    /** Re-render the lifted lines from [records] (a live recolour or re-weight), with no history. GL thread. */
    internal fun previewLift(records: List<cc.joycreator.joybrush.core.stroke.AddressedStroke>) {
        val l = lift ?: return
        require(records.all { it.address in l.ids }) { "Only the lifted lines can be previewed" }
        // Every line is held at once here: more than there is room for keep their old look until the change is made.
        val held = records.sumOf { nativeLines.footprint(LinePlane(it.address.layerId, it.address.celId ?: layers[it.address.layerId]?.sharedCel), it.address.recordId).size.toLong() }
        LineEditBudget.refusal(LineEditBudget.bytes(held, l.lifted.size.toLong()))?.let { return }
        val units = ArrayList<RecordedLineUnit>()
        val made = ArrayList<Int>()
        try {
            val byKey = LinkedHashMap<Long, MutableList<OrderedRecordedUnit>>()
            for (a in records) {
                val layer = layers[a.address.layerId] ?: continue
                val brush = nativeLines.brush(a.record.brushId) ?: continue
                val u = prepareRecordedLine(layer.id, a.record, brush).also { units += it }
                for ((key, tex) in u.tiles) byKey.getOrPut(key) { ArrayList() } += OrderedRecordedUnit(a.record.seq, tex, u.op)
            }
            val fresh = byKey.mapNotNull { (key, items) ->
                composeRecordedTile(items.sortedBy { it.seq })?.also(made::add)?.let { key to it }
            }
            l.lifted.forEach { recycleLayerTex(it.second) }
            l.lifted = fresh
        } catch (e: Throwable) {
            made.forEach(::recycleLayerTex)
            throw e
        } finally {
            units.forEach(::discardRecordedLine)
        }
    }

    /**
     * [ids] alone as they stand, their pixels per tile (a picture of the copied lines for other apps). The lift the Select box
     * already holds is read as it is; without one a lift is made and put back. GL thread.
     */
    internal fun liftedLineTiles(ids: Set<cc.joycreator.joybrush.core.stroke.LineAddress>): Map<Long, ByteArray> {
        val held = lift
        if (held != null && held.ids != ids) return emptyMap()
        if (held == null) beginLift(ids)
        try { return lift?.lifted.orEmpty().associate { (key, tex) -> key to readTexture(tex) } } finally { if (held == null) endLift() }
    }

    /** Put every set-aside tile back and free the preview's textures (no history). GL thread. */
    internal fun endLift() {
        val l = lift ?: return
        lift = null
        liftMatrix = null
        keepPlace.letGo()
        liftMesh = null
        liftHsb = null
        val touched = HashSet<Layer>()
        for ((at, tex) in l.originals) {
            val layer = layers[at.first.layerId] ?: continue
            val tiles = planeTiles(layer, engineCel(layer, at.first))
            if (tex == null) tiles.remove(at.second) else tiles[at.second] = tex
            touched += layer
        }
        touched.forEach(::invalidateProjection)
        l.rest.forEach(::recycleLayerTex)
        l.lifted.forEach { recycleLayerTex(it.second) }
    }

    /** Draws the lifted lines over the finished picture, through view x homography. */
    private fun drawLiftOverlay(docToClip: FloatArray, targetFbo: Int) {
        val l = lift ?: return
        if (l.lifted.isEmpty()) return
        liftMesh?.let { drawLiftMesh(l, it, docToClip, targetFbo); return }
        val h = liftMatrix
        val m = if (h == null) docToClip else FloatArray(9).also { out ->
            for (c in 0 until 3) for (r in 0 until 3) {
                var acc = 0.0
                for (k in 0 until 3) acc += docToClip[k * 3 + r].toDouble() * h[c * 3 + k].toDouble()
                out[c * 3 + r] = acc.toFloat()
            }
        }
        val hsb = liftHsb
        // GOTO-b: the colour preview carries the photo tools too (JB_TONE); a 3-float shift leaves them neutral.
        val prog = if (hsb != null) liftHsbProg ?: GlProgram(shaders.source("jb_lift.vert"), shaders.source("jb_tile.frag", listOf("JB_HSB", "JB_TONE")),
            "lift colour preview").also { liftHsbProg = it }
            else liftProg ?: GlProgram(shaders.source("jb_lift.vert"), shaders.source("jb_tile.frag"), "lift preview").also { liftProg = it }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindVertexArray(tileVao)
        prog.use()
        if (hsb != null) {
            GLES30.glUniform3f(prog.loc("u_hsb"), hsb[0], hsb[1], hsb[2])
            val full = hsb.size >= 9
            GLES30.glUniform3f(prog.loc("u_tone"), if (full) hsb[3] else 1f, if (full) hsb[4] else 0f, if (full) hsb[5] else 0f)
            GLES30.glUniform3f(prog.loc("u_levels"), if (full) hsb[6] else 0f, if (full) hsb[7] else 1f, if (full) hsb[8] else 1f)
        }
        GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
        GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, m, 0)
        GLES30.glUniform1f(prog.loc("u_layerOpacity"), 1f)
        GLES30.glUniform1i(prog.loc("u_layer"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        for ((key, tex) in l.lifted) {
            GLES30.glUniform2f(prog.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES30.glBindVertexArray(0)
    }

    /** EVD-g: each lifted tile as [Resample.MESH_SIDE]^2 cells through [mesh], the same triangles the commit fills. */
    private fun drawLiftMesh(l: Lift, mesh: Map<Long, FloatArray>, docToClip: FloatArray, targetFbo: Int) {
        val n = cc.joycreator.joybrush.core.select.Resample.MESH_SIDE
        val points = (n + 1) * (n + 1)
        if (liftMeshVao == 0) {
            val ids = IntArray(1); GLES30.glGenVertexArrays(1, ids, 0); liftMeshVao = ids[0]
            val bufs = IntArray(2); GLES30.glGenBuffers(2, bufs, 0); liftMeshVbo = bufs[0]; liftMeshIbo = bufs[1]
            val idx = ShortArray(n * n * 6)
            var at = 0
            for (j in 0 until n) for (i in 0 until n) {
                val a = (j * (n + 1) + i).toShort(); val b = (a + 1).toShort()
                val c = (a + n + 2).toShort(); val e = (a + n + 1).toShort()
                idx[at++] = a; idx[at++] = b; idx[at++] = c; idx[at++] = a; idx[at++] = c; idx[at++] = e
            }
            GLES30.glBindVertexArray(liftMeshVao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, liftMeshVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, points * 4 * 4, null, GLES30.GL_DYNAMIC_DRAW)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, liftMeshIbo)
            val ib = java.nio.ByteBuffer.allocateDirect(idx.size * 2).order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
            ib.put(idx).position(0)
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idx.size * 2, ib, GLES30.GL_STATIC_DRAW)
            GLES30.glBindVertexArray(0)
        }
        val prog = liftMeshProg ?: GlProgram(shaders.source("jb_lift_mesh.vert"), shaders.source("jb_tile.frag"), "lift bend preview")
            .also { liftMeshProg = it }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindVertexArray(liftMeshVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, liftMeshVbo)
        prog.use()
        GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, docToClip, 0)
        GLES30.glUniform1f(prog.loc("u_layerOpacity"), 1f)
        GLES30.glUniform1i(prog.loc("u_layer"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        val verts = java.nio.ByteBuffer.allocateDirect(points * 16).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        for ((key, tex) in l.lifted) {
            val pts = mesh[key] ?: continue
            verts.position(0)
            for (j in 0..n) for (i in 0..n) {
                val at = (j * (n + 1) + i) * 2
                verts.put(pts[at]); verts.put(pts[at + 1]); verts.put(i.toFloat() / n); verts.put(j.toFloat() / n)
            }
            verts.position(0)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, points * 16, verts)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, n * n * 6, GLES30.GL_UNSIGNED_SHORT, 0)
        }
        GLES30.glBindVertexArray(0)
    }

    // ── paint lift (Select G9, 12-05: a paint selection moves, copies, deletes) ─────
    // The same display-only set-aside as the line lift above: the layer's own tiles where floating paint sits are put
    // aside and the layer WITHOUT it is shown there; the floating paint draws on top through [liftMatrix]. [endLift] puts
    // everything back, and every reader or writer settles it first, so a save or an undo never sees the preview. The
    // pixels themselves are worked out by `core.select.PaintFloat`; this only shows them and writes them.

    /** Why paint on [keys] of [layerId] can't be moved (in words), or null. GL thread. */
    internal fun paintMoveRefusal(layerId: String, keys: Collection<Long>): String? {
        val layer = storeOf(layerId) ?: return "That layer is gone."
        if (layer.isMask) return "Select can't move a mask's paint yet."
        if (publishedPaint != null) return "This drawing can't move paint yet."
        // SEL-b: on a plain layer the paint moves and the lines stay ([PaintItemsMove]); frames and boards keep the refusal.
        if (itemsPlaneOf(layer) == null && nativeLines.hasItemsOnLayer(layer.id)) for (key in keys) {
            val slices = layer.plan?.tileSlices(key) ?: listOf(RegionTileSlice(RegionPlane(""), RegionTileRect(0, 0, size, size)))
            for (celId in slices.map { it.plane.celId }.toSet()) {
                val plane = linePlane(layer, layer.sharedCel?.let { celId })
                if (nativeLines.hasItems(plane) && nativeLines.isCrossed(plane, key)) return "This paint shares its place with editable lines. Move the lines on their own, or Rasterize them first."
            }
        }
        val held = mediaRoomKeep
        if (held != null) for ((plane, _) in layer.planes()) {
            val kept = held(layer.id, plane).toSet()
            if (keys.any { it in kept }) return "Let the wet paint settle for a moment, then move it."
        }
        return null
    }

    /**
     * Shows [floating] (premultiplied tiles, where they were lifted from) through the lift homography over [layerId], with
     * [shownInstead] in place of the layer's own tiles at those keys (null = nothing there). On a layer with animation
     * frames or boards (SEL-g) each cel that owns part of a key gets a set-aside copy with [shownInstead] over exactly the
     * rectangles it owns there, as [replaceTiles] would write them, so the paint leaves its place while it floats. GL thread.
     */
    internal fun beginPaintLift(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>,
                                items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems? = null, too: Boolean = false) {
        // DAY-8 [too]: this layer's paint joins what other layers have in the hand already, drawn above theirs.
        if (!too) settleLift()
        check(!strokeInProgress && !mediaStrokeInProgress) { "Finish the stroke before moving paint" }
        val layer = storeOf(layerId) ?: throw IllegalArgumentException("That layer is gone")
        require(!layer.isMask) { "Masks can't be moved with Select yet" }
        val originals = LinkedHashMap<Pair<LinePlane, Long>, Int?>()
        val rest = ArrayList<Int>()
        val lifted = ArrayList<Pair<Long, Int>>()
        try {
            for ((key, bytes) in floating) lifted += key to uploadTile(newLayerTile(), bytes)
            // SEL-b: where lines cross, the layer without the float is its items without it, composed with the lines. A still
            // layer with a document cel (every layer of a saved drawing) has one store too: its cel IS layer.tiles.
            val itemPlane = itemsPlaneOf(layer)
            if (itemPlane != null || (layer.sharedCel == null && layer.plan?.frames.isNullOrEmpty())) {
                val plane = itemPlane ?: LinePlane(layer.id, null)
                val crossed = if (itemPlane == null || items == null) emptySet()
                    else shownInstead.keys.filterTo(LinkedHashSet()) { nativeLines.isCrossed(itemPlane, it) }
                val composed = if (crossed.isEmpty()) emptyMap() else {
                    val virtual = paintItemsPlan(layerId, itemPlane!!, items!!, crossed, placed = emptyMap())
                    try { composeWithSlabChanges(layer, itemPlane, crossed, virtual) }
                    finally { releaseMade(virtual) }
                }
                for ((key, bytes) in shownInstead) {
                    originals[plane to key] = layer.tiles[key]
                    if (key in composed) {
                        val t = composed[key]
                        if (t == null) layer.tiles.remove(key) else layer.tiles[key] = t.also(rest::add)
                    } else if (bytes == null) layer.tiles.remove(key)
                    else layer.tiles[key] = uploadTile(newLayerTile(), bytes).also(rest::add)
                }
            } else for ((key, bytes) in shownInstead) setAsideRegionTile(layer, key, bytes, originals, rest)
            invalidateProjection(layer)
        } catch (e: Throwable) {
            for ((at, tex) in originals) {
                val tiles = planeTiles(layer, engineCel(layer, at.first))
                if (tex == null) tiles.remove(at.second) else tiles[at.second] = tex
            }
            invalidateProjection(layer)
            rest.forEach(::recycleLayerTex)
            lifted.forEach { recycleLayerTex(it.second) }
            throw e
        }
        val beside = lift
        lift = if (beside == null) Lift(emptySet(), originals, rest, lifted)
            else Lift(emptySet(), beside.originals + originals, beside.rest + rest, beside.lifted + lifted)
        liftMatrix = null
        keepPlace.lifted()
    }

    /** Debug proof only: the layer's tile as the screen shows it NOW, a lift included (unlike [readTile]). GL thread. */
    internal fun readShownTileForProof(layerId: String, key: Long): ByteArray? =
        storeOf(layerId)?.let { visibleTiles(it)[key] }?.let(::readTexture)

    /**
     * SEL-g: on a region layer, every cel owning part of [key] shows [shown] (the layer's visible tile without the float;
     * null = nothing) over the rectangles it owns there and keeps its own pixels elsewhere. The cel's own tile goes into
     * [originals] for [endLift]; the stand-in into [rest]. Display only: no history, nothing written. GL thread.
     */
    private fun setAsideRegionTile(layer: Layer, key: Long, shown: ByteArray?,
                                   originals: MutableMap<Pair<LinePlane, Long>, Int?>, rest: MutableList<Int>) {
        val source = shown?.let { uploadTile(newLayerTile(), it) }
        try {
            val slices = layer.plan?.tileSlices(key) ?: listOf(RegionTileSlice(RegionPlane(""), RegionTileRect(0, 0, size, size)))
            for ((celId, owned) in slices.groupBy { it.plane.celId }) {
                val plane = LinePlane(layer.id, layer.sharedCel?.let { celId })
                val tiles = planeTiles(layer, engineCel(layer, plane))
                if ((plane to key) in originals) continue
                val before = tiles[key]
                if (before == null && source == null) continue
                val after = newLayerTile().also(rest::add)
                initializeTile(after, before, layer.startsWhite)
                try {
                    for (slice in owned) {
                        if (source != null) copyTextureRect(source, after, slice.rect) else {
                            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(after)
                            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                            val r = slice.rect; GLES30.glScissor(r.x, r.y, r.w, r.h)
                            GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                        }
                    }
                } finally { GLES30.glDisable(GLES30.GL_SCISSOR_TEST); GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0) }
                originals[plane to key] = before
                tiles[key] = after
            }
        } finally { source?.let(::recycleLayerTex) }
    }

    /**
     * Writes a paint move's tiles ([PaintFloat]'s plan; null = an empty tile) as ONE undo step. Where realistic paint
     * (pencil, watercolour, oil) keeps its state beside its look, that state is let go on the tiles written, in the same
     * step, exactly as the paint room sets old paint ([setOldMedia]): the paint stays as it looks and is dry from then on.
     * Refused in words ([paintMoveRefusal]) before anything changes. Returns how many tiles changed. GL thread.
     */
    internal fun writePaintMove(layerId: String, changes: Map<Long, ByteArray?>,
                                items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems? = null): Int {
        settleLift()
        val itemLayer = storeOf(layerId)
        val itemPlane = itemLayer?.let(::itemsPlaneOf)
        if (itemPlane == null || items == null) {
            if (changes.isEmpty()) return 0
            paintMoveRefusal(layerId, changes.keys)?.let { throw IllegalStateException(it) }
            return writePlainPaintMove(layerId, changes)
        }
        // SEL-b: tiles lines cross are written through their paint items; every other tile as plain pixels.
        val touched = changes.keys + items.placed.keys + items.sourceCover.keys + (paintItemsState(items.from, layerId)?.placedKeys ?: emptySet())
        paintMoveRefusal(layerId, touched)?.let { throw IllegalStateException(it) }
        val crossed = touched.filterTo(LinkedHashSet()) { nativeLines.isCrossed(itemPlane, it) }
        val plain = changes.filterKeys { it !in crossed }
        val state = paintItemsState(items.from, layerId)
        val seq = nativeLines.nextSeq(itemPlane)
        val slabs = if (crossed.isEmpty()) emptyList() else paintItemsPlan(layerId, itemPlane, items, crossed, items.placed, seq)
        val keys = slabs.mapTo(LinkedHashSet()) { it.key }
        val composed = try { if (keys.isEmpty()) emptyMap() else composeWithSlabChanges(itemLayer, itemPlane, keys, slabs) }
            catch (e: Throwable) { releaseMade(slabs); throw e }
        var written = 0
        try { if (plain.isNotEmpty()) written = writePlainPaintMove(layerId, plain) }
        catch (e: Throwable) { releaseMade(slabs); composed.values.filterNotNull().forEach(::recycleLayerTex); throw e }
        val pushedPlain = written > 0
        if (slabs.isNotEmpty()) {
            try { applyItemChanges(slabs, emptyList(), forward = true) }
            catch (e: Throwable) { releaseMade(slabs); composed.values.filterNotNull().forEach(::recycleLayerTex); throw e }
            val tileChanges = ArrayList<UndoLog.TileChange<Int>>()
            for ((key, after) in composed) {
                val before = itemLayer.tiles[key]
                if (before == null && after == null) continue
                tileChanges += UndoLog.TileChange(layerId, key, before, after, null)
            }
            for (c in tileChanges) put(c.layerId, c.key, c.after, c.celId)
            undo.push(UndoLog.Step(tileChanges, slabs = slabs))
            if (pushedPlain) undo.mergeNewest(2)
            // K26 follow-up: the tiles lines cross let go of their pencil/oil state too, as the plain tiles did above.
            dropMovedMedia(layerId, keys)
            written += composed.size
        }
        val placedKeys = slabs.filter { it.seq == seq && it.after != null }.mapTo(LinkedHashSet()) { it.key }
        paintItemsSession = items.to?.let { to ->
            if (written == 0 && state != null) PaintItemsSession(to, layerId, state.cleared, state.placedSeq, state.placedKeys, state.step)
            else PaintItemsSession(to, layerId, cleared = written > 0 || state?.cleared == true,
                placedSeq = seq.takeIf { placedKeys.isNotEmpty() },
                placedKeys = placedKeys, step = undo.peekUndo())
        }
        return written
    }

    // ── SEL-b: paint moves on tiles editable lines cross (core: [PaintItemsMove]) ──

    /**
     * The plane a paint move can make through its items: a layer without animation frames (the same test as
     * [beginPaintLift]'s plain branch; a region plan with no frames still has one plane) that holds items.
     */
    private fun itemsPlaneOf(layer: Layer): LinePlane? {
        if (layer.isMask || !layer.plan?.frames.isNullOrEmpty()) return null
        // One physical store: no cels, or only the document's shared cel, which aliases layer.tiles (1192: on the phone every
        // layer of a drawing has one, so requiring none kept the old refusal).
        val shared = layer.sharedCel
        if (layer.cels.any { (cel, tiles) -> cel != shared || tiles !== layer.tiles }) return null
        return LinePlane(layer.id, shared).takeIf { nativeLines.hasItems(it) }
    }

    /**
     * What the layer's float did to its items so far: [cleared] its source, and the slab at [placedSeq] on [placedKeys] is
     * its last placement. Good only while the newest step is still the one that left it so ([step]): an undo, or anything
     * else, ends it (the paint lift sees the same and drops the float).
     */
    private class PaintItemsSession(val token: Any, val layerId: String, val cleared: Boolean, val placedSeq: Long?,
                                    val placedKeys: Set<Long>, val step: Any?)
    private var paintItemsSession: PaintItemsSession? = null

    private fun paintItemsState(token: Any?, layerId: String): PaintItemsSession? =
        paintItemsSession?.takeIf { token != null && it.token === token && it.layerId == layerId && it.step === undo.peekUndo() }

    private fun paintItemsPlan(layerId: String, plane: LinePlane, items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems,
                               crossed: Set<Long>, placed: Map<Long, ByteArray>,
                               seq: Long = nativeLines.nextSeq(plane)): List<UndoLog.SlabChange<Int>> {
        val state = paintItemsState(items.from, layerId)
        return PaintItemsMove.plan(layerId, null, { it in crossed }, { key ->
            buildList {
                nativeLines.base(plane, key)?.let { add(PaintItemsMove.Item(0L, "normal", it)) }
                for (s in nativeLines.slabsAt(plane, key)) add(PaintItemsMove.Item(s.seq, s.op, s.texture))
            }
        }, if (state?.cleared == true) emptyMap() else items.sourceCover, state?.placedSeq, state?.placedKeys.orEmpty(),
            placed, seq, clear = { tex, cover ->
                val bytes = readTexture(tex)
                val left = PaintItemsMove.cleared(bytes, cover)
                when {
                    left == null -> null
                    left.contentEquals(bytes) -> tex
                    else -> uploadTile(newLayerTile(), left)
                }
            }, upload = { uploadTile(newLayerTile(), it) }, release = ::recycleLayerTex)
    }

    /** Frees the textures [slabs] made (their new values that are not an existing texture). */
    private fun releaseMade(slabs: List<UndoLog.SlabChange<Int>>) {
        for (c in slabs) c.after?.texture?.takeIf { it != c.before?.texture }?.let(::recycleLayerTex)
    }

    /**
     * [plane]'s tiles at [keys] composed from its items with [slabs] applied (base = seq 0), the lines redrawn on these tiles
     * only, in time order. Nothing is changed; the caller owns the returned textures (null = an empty tile).
     */
    private fun composeWithSlabChanges(layer: Layer, plane: LinePlane, keys: Set<Long>,
                                       slabs: List<UndoLog.SlabChange<Int>>): Map<Long, Int?> {
        val byKey = slabs.groupBy { it.key }
        val records = keys.flatMap { nativeLines.linesAt(plane, it) }.distinctBy { it.id }
        var unitTiles = 0L
        var widest = 0L
        for (r in records) {
            val reach = nativeLines.footprint(plane, r.id)
            unitTiles += reach.count { it in keys }
            val brush = nativeLines.brush(r.brushId)
            widest = maxOf(widest, if (brush == null) reach.size.toLong() else LineTileClip.scratchTiles(reach, keys, brush, size).toLong())
        }
        LineEditBudget.refusal(LineEditBudget.bytes(unitTiles + widest, 2L * keys.size))?.let { throw IllegalStateException(it) }
        val units = HashMap<String, RecordedLineUnit>()
        val out = LinkedHashMap<Long, Int?>()
        try {
            for (r in records) {
                val brush = nativeLines.brush(r.brushId) ?: continue
                units[r.id] = prepareRecordedLine(layer.id, r, brush, keys)
            }
            for (key in keys) {
                val changed = byKey[key].orEmpty().associateBy { it.seq }
                val list = ArrayList<OrderedRecordedUnit>()
                val clips = lineClips(layer, plane, key)
                val base = changed[0L]?.let { it.after?.texture } ?: nativeLines.base(plane, key).takeIf { 0L !in changed }
                base?.let { list += OrderedRecordedUnit(0L, it, "normal") }
                for (r in nativeLines.linesAt(plane, key)) {
                    val u = units[r.id] ?: continue
                    val tex = u.tiles[key] ?: continue
                    list += OrderedRecordedUnit(r.seq, tex, u.op, clips)
                }
                val seen = HashSet<Long>()
                for (sl in nativeLines.slabsAt(plane, key)) {
                    seen += sl.seq
                    val c = changed[sl.seq]
                    if (c == null) list += OrderedRecordedUnit(sl.seq, sl.texture, sl.op, clips)
                    else c.after?.let { list += OrderedRecordedUnit(sl.seq, it.texture, it.op, clips) }
                }
                for ((sq, c) in changed) if (sq != 0L && sq !in seen) c.after?.let { list += OrderedRecordedUnit(sq, it.texture, it.op, clips) }
                list.sortBy { it.seq }
                out[key] = composeRecordedTile(list)
            }
        } catch (e: Throwable) {
            out.values.filterNotNull().forEach(::recycleLayerTex)
            throw e
        } finally {
            units.values.forEach(::discardRecordedLine)
        }
        return out
    }

    /**
     * SEL-b: the PAINT of [layerId] on [key] as Select picks it up: where editable lines cross the tile, its base and pixel
     * slabs composed without the lines; elsewhere the tile itself ([readTile]). GL thread.
     */
    internal fun readPaintTile(layerId: String, key: Long): ByteArray? {
        val layer = storeOf(layerId) ?: return null
        val plane = itemsPlaneOf(layer)
        if (plane == null || !nativeLines.isCrossed(plane, key)) return readTile(layerId, key)
        paintWaitingTileStroke()
        settleWatercolourFade()
        settleLift()
        val tex = composeRecordedTile(tileItems(layer, plane, key, nativeLines.base(plane, key), emptyList()) { null }) ?: return null
        try { return readTexture(tex) } finally { recycleLayerTex(tex) }
    }

    /** [writePaintMove] for tiles no line crosses: the bytes as they are, realistic paint let go there. */
    private fun writePlainPaintMove(layerId: String, changes: Map<Long, ByteArray?>): Int {
        val written = replaceTiles(layerId, changes)
        if (written == 0) return 0
        dropMovedMedia(layerId, changes.keys)
        return written
    }

    /**
     * A paint move just wrote [keys] (its step is the newest): the realistic paint state kept beside their look (pencil,
     * watercolour, oil) is let go there, in that same step, as the paint room sets old paint: the paint stays as it looks.
     */
    private fun dropMovedMedia(layerId: String, keys: Collection<Long>) {
        val layer = storeOf(layerId) ?: return
        val set = ArrayList<UndoLog.TileChange<Int>>()
        for ((plane, stores) in layer.planes()) for ((store, tiles) in stores) for (key in keys) {
            tiles.remove(key)?.let { set.add(UndoLog.TileChange(MediaStores.id(layer.id, store), key, it, null, plane)) }
            mediaWritten.remove(Triple(layer.id, plane, key))
        }
        if (set.isNotEmpty()) {
            forgetAgreements(layer.id)
            undo.push(UndoLog.Step(set))
            undo.mergeNewest(2)
            reportMediaRestored(set)
        }
    }

    // ── strokes ──────────────────────────────────────────────────────────────

    /** A staged line's premultiplied source unit; its operator is applied by the ordered composer. */
    internal class RecordedLineUnit(val op: String, val tiles: Map<Long, Int>,
                                    internal val physicalEpoch: Long? = null,
                                    /** Tile -> the only part of it the line paints; a tile not named may be painted anywhere. */
                                    val areas: Map<Long, RegionTileRect> = emptyMap())

    /**
     * One actual live source, before any native/history publication. Domains use the engine's
     * null shared address. With no region plan there is no invented document cel identity.
     * This does not certify a raw recipe or frozen preset, or grant a source adoption capability.
     */
    internal class LiveRecordedSourceLease internal constructor(
        val layerId: String,
        val unit: RecordedLineUnit,
        val domains: Map<String?, CapturedPhysicalSource>,
        val capturedDomains: CapturedPaintDomains?,
        val sharedDocumentCelId: String?,
        val allocatedBytes: Long,
        private var retire: (() -> Unit)?,
    ) : AutoCloseable {
        override fun close() {
            val release = retire ?: return
            retire = null
            release()
        }
    }

    /** Closing an unused ticket is CPU-only; neither close nor finish publishes artwork. */
    internal class LiveRecordedSourceTicket internal constructor(
        val layerId: String,
        val domains: Map<String?, CapturedPhysicalSource>,
        val capturedDomains: CapturedPaintDomains?,
        val sharedDocumentCelId: String?,
        private var extract: (() -> LiveRecordedSourceLease)?,
    ) : AutoCloseable {
        fun finish(): LiveRecordedSourceLease {
            val finish = checkNotNull(extract) { "This live source ticket is already finished" }
            // Even a refused finish consumes the ticket. A second ticket needs a new real begin.
            extract = null
            return finish()
        }
        override fun close() { extract = null }
    }

    /**
     * Admit after the real begin and before its first allocated scratch tile. Runtime support
     * is intentionally narrower than native painting; no replay-family claim is inferred here.
     * GL thread only. The caller must explicitly cancel the live stroke after finishing/closing.
     */
    internal fun admitLiveRecordedSource(
        layerId: String, workingTileBudgetBytes: Long = boardSnapshotAllowanceBytes,
    ): LiveRecordedSourceTicket {
        requireLocalPaint()
        check(ready && !forgettingGraphicsContext && recordedScene == null) {
            "Live source admission needs a current local context without a recorded scene"
        }
        require(workingTileBudgetBytes in 0L..boardSnapshotAllowanceBytes) { "Invalid live source tile budget" }
        val identity = checkNotNull(liveStrokeIdentity) { "Begin the actual live stroke before admitting its source" }
        check(!liveSourceAdmissionTaken && strokeTiles.isEmpty()) { "Admit one source ticket before the first live dab" }
        val owner = checkNotNull(strokeLayer)
        require(layers[layerId] === owner && !owner.isMask && owner.mask == null && !owner.clip &&
            !hasMediaState(layerId) && !mediaStrokeInProgress && framePreviews.isEmpty() &&
            tileBoardId == null && strokeTileRect == null && blend == StrokeBlend.NORMAL &&
            opacity.isFinite() && opacity in 0f..1f &&
            smudge == null && tuft == null && !wcFading && !wcPrepared &&
            strokeIsRgba == (wcSpec != null)) { "This live stroke runtime needs its source adapter" }
        val paper = checkNotNull(resolvedPaper) { "Live source capture needs resolved paper" }
        require(paperWarnings.isEmpty() &&
            (paper.look?.file == null || lookTexture?.let { it != 0 } == true) &&
            (paper.surface?.file == null || surfaceTexture?.let { it != 0 } == true) &&
            (paper.surface?.fluid == null || fluidTexture?.let { it != 0 } == true)) {
            "Live source capture needs the actual paper resources"
        }
        val plan = strokePlan
        check(owner.plan === plan) { "The actual live region plan changed" }
        val captured = plan?.let { CapturedPaintDomains.prepare(it) }
        if (plan != null) {
            require(owner.sharedCel == plan.shared.celId && owner.cels[plan.shared.celId] === owner.tiles &&
                plan.frames.all { owner.cels[it.celId] != null && owner.cels[it.celId] !== owner.tiles } &&
                plan.frames.map { owner.cels.getValue(it.celId) }.let { stores ->
                    stores.indices.all { i -> (0 until i).all { j -> stores[i] !== stores[j] } }
                }) { "The live region plan needs its actual physical stores" }
        }
        val domains = java.util.Collections.unmodifiableMap(LinkedHashMap<String?, CapturedPhysicalSource>().also { result ->
            if (captured == null) result[null] = CapturedPhysicalSource(CaptureDomain())
            else captured.planes.forEach { result[it.engineCelId] = it.source }
        })
        val shared = owner.sharedCel
        // Preview can rebuild disposable projection caches during this contact. Pin physical
        // sources/plan/metadata; refresh all current projection bytes at final admission instead.
        val ownerUnchanged = plainPromotionLayerCheck(owner, checkDerived = false)
        val document = boardDocument
        val documentJson = document?.let(DocJson::encode)
        val expectedPaper = documentPaper
        val loaded = loadedPaper
        val resourceNames = listOf(lookTexture, surfaceTexture, fluidTexture)
        val strokeLook = look
        val options = wcSpec
        val pass = wcPass
        val parameters = listOf(colR, colG, colB, opacity, accumulate, blend, strokeIsRgba)
        val cursor = undo.snapshotCursor()
        val physical = physicalContextEpoch
        val graphics = graphicsEpoch
        fun checkCurrent() {
            check(ready && !forgettingGraphicsContext && physicalContextEpoch == physical && graphicsEpoch == graphics &&
                publishedPaint == null && !resettingJointPaint && !preparingPlainPromotion && recordedScene == null &&
                liveStrokeIdentity === identity && strokeLayer === owner && layers[layerId] === owner &&
                strokePlan === plan && ownerUnchanged() && undo.snapshotCursor() === cursor &&
                boardDocument === document && document?.let(DocJson::encode) == documentJson &&
                documentPaper == expectedPaper && resolvedPaper === paper && loadedPaper === loaded &&
                listOf(lookTexture, surfaceTexture, fluidTexture) == resourceNames && paperWarnings.isEmpty() &&
                look === strokeLook && wcSpec === options && wcPass === pass &&
                parameters == listOf(colR, colG, colB, opacity, accumulate, blend, strokeIsRgba) &&
                smudge == null && tuft == null && !wcFading && !mediaStrokeInProgress &&
                framePreviews.isEmpty() && tileBoardId == null && strokeTileRect == null) {
                "The admitted live stroke, owner, paper, history or context changed"
            }
        }
        liveSourceAdmissionTaken = true
        return LiveRecordedSourceTicket(layerId, domains, captured, shared) {
            checkCurrent()
            check(!wcPrepared) { "The live source was already pooled by another writer" }
            val tileBytes = Math.multiplyExact(Math.multiplyExact(size.toLong(), size.toLong()), 4L)
            val extra = Math.multiplyExact(strokeTiles.size.toLong(), tileBytes)
            // WC finishInto allocates no targets. Its existing bands/helper and scratch, pools,
            // native/history owners and previous staged sources are all counted before GL.
            recordedWorkingTiles.admit(physical, recordedWorkingTileBytes(), extra, workingTileBudgetBytes)
            copyLiveRecordedSource(layerId, domains, captured, shared, physical, extra, ::checkCurrent)
        }
    }

    /** Copies the independently rendered scratch, including transparent allocation keys. */
    private fun copyLiveRecordedSource(
        layerId: String, domains: Map<String?, CapturedPhysicalSource>, captured: CapturedPaintDomains?,
        shared: String?, physical: Long, allocatedBytes: Long, checkCurrent: () -> Unit,
    ): LiveRecordedSourceLease {
        val targets = LinkedHashMap<Long, Int>()
        val borrowed = borrowedNow(physical)
        fun current() = ready && !forgettingGraphicsContext && physicalContextEpoch == physical
        var failure: Throwable? = null
        var succeeded = false
        var untrackedOutput = 0
        fun discardOutputs(primary: Throwable) {
            try {
                for (texture in (targets.values + untrackedOutput).filter { it != 0 && it !in borrowed }.distinct()) {
                    if (!current()) return
                    try {
                        GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
                        recordedWorkingTiles.forget(physical, texture)
                    } catch (cleanup: Throwable) {
                        if (cleanup !== primary) try { primary.addSuppressed(cleanup) } catch (_: Throwable) { }
                    }
                }
            } catch (cleanup: Throwable) {
                if (cleanup !== primary) try { primary.addSuppressed(cleanup) } catch (_: Throwable) { }
            }
        }
        try {
            checkCurrent()
            if (strokeTiles.isNotEmpty()) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
                GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
                GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
                GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_ROWS, 0)
                GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_PIXELS, 0)
                if (wcSpec != null) {
                    checkNotNull(wcPass).finishInto(strokeTiles, 1f)
                    check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Live watercolor pooling failed" }
                    checkCurrent()
                    // A later copy failure leaves fully pooled scratch for explicit cancel.
                    wcPrepared = true
                }
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                GLES30.glViewport(0, 0, size, size)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glDisable(GLES30.GL_BLEND)
                commitProg.use()
                setCommitUniforms(layerOpacity = 1f)
                GLES30.glBindVertexArray(tileVao)
                for ((key, source) in strokeTiles) {
                    checkCurrent()
                    val output = newLayerTile()
                    untrackedOutput = output
                    targets[key] = output
                    untrackedOutput = 0
                    require(output != 0 && output !in borrowed && output !in floatNames &&
                        targets.values.count { it == output } == 1) { "Live source allocation aliased an existing owner" }
                    initializeTile(output, null, false)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                    attach(output)
                    check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                        "Live source framebuffer is unavailable"
                    }
                    val ox = Tiles.tx(key).toFloat() * size
                    val oy = Tiles.ty(key).toFloat() * size
                    GLES30.glUniform2f(commitProg.loc("u_tileOrigin"), ox, oy)
                    GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
                    bindTextures(clearTex, source)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                    check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Live source copy failed" }
                }
            }
            checkCurrent()
            val unit = RecordedLineUnit("normal", java.util.Collections.unmodifiableMap(LinkedHashMap(targets)), physical)
            recordedWorkingTiles.register(physical, unit.tiles.values, Math.multiplyExact(size.toLong() * size, 4L))
            val lease = LiveRecordedSourceLease(layerId, unit, domains, captured, shared, allocatedBytes) {
                discardRecordedLine(unit)
            }
            succeeded = true
            return lease
        } catch (primary: Throwable) {
            failure = primary
            throw primary
        } finally {
            if (current()) {
                if (!succeeded) failure?.let(::discardOutputs)
                if (strokeTiles.isNotEmpty()) try {
                    GLES30.glBindVertexArray(0)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                } catch (cleanup: Throwable) {
                    val primary = failure
                    if (primary == null) {
                        discardOutputs(cleanup)
                        throw cleanup
                    }
                    if (cleanup !== primary) try { primary.addSuppressed(cleanup) } catch (_: Throwable) { }
                }
            }
        }
    }

    /**
     * Replay through this context's live stamping and watercolor paths, without publishing pixels or history.
     * The returned RGBA8 units include stroke opacity once and retain the brush's operator separately.
     * Caller owns every returned texture until it is committed or discarded. Final cel clipping is the composer's job.
     */
    /**
     * [onlyTiles] (DRG-e, 12-10): keep the line's pixels on just these tiles. A Select edit or lift re-renders every
     * OTHER line that touches the tiles it recomposes; it needs those lines only there, not across their whole reach,
     * so a page-wide soft wash beside a small edit no longer holds hundreds of tiles. null = every tile it reaches.
     */
    internal fun prepareRecordedLine(layerId: String, record: StrokeRecord, preset: BrushPreset,
                                     onlyTiles: Set<Long>? = null): RecordedLineUnit {
        // Picture and dual tips resolve from the line's frozen pictures (U5); missing ones refuse in the resolver.
        return prepareRecordedLine(layerId, record, preset, null,
            resolveRecordedTips(preset, publishedBrushPngs(record.brushId), record.seed), onlyTiles)
    }

    /** Only the same synchronous admission call may supply its already transcribed recipe. */
    private fun prepareRecordedLine(layerId: String, record: StrokeRecord, preset: BrushPreset,
                                    admittedReplay: InkReplay.Replayed?,
                                    tips: cc.joycreator.joybrush.core.brush.StampTipResources,
                                    onlyTiles: Set<Long>? = null): RecordedLineUnit {
        recordedLinePreparationCalls++
        check(ready) { "The drawing context is not ready for recorded replay" }
        check(!strokeInProgress && !wcFading) { "Finish the current stroke before replaying a line" }
        check(framePreviews.isEmpty() || tweenReplay) { "Stop playback before editing lines" }
        require(tileBoardId == null) { "Recorded line replay on a periodic board is not connected yet" }
        require(storeOf(layerId)?.isMask == false) { "Recorded lines require a paint layer" }
        require(record.brushId == preset.id) { "A line must resolve its own frozen brush" }
        require(BrushValidate.validate(preset).isEmpty()) { "This frozen brush cannot be replayed" }
        if (FillLine.isFill(preset)) return prepareFillLine(record, preset, onlyTiles)
        require(preset.engine == "stamp" || preset.engine == ENGINE_WATERCOLOUR) { "This line engine is not connected to GPU replay yet" }
        require(preset.engine != "stamp" || preset.tip.source == "procedural" ||
            (preset.tip.sampled?.let { tips.sampled?.matches(it) } == true)) {
            "Image replay needs the complete frozen sampled-tip set"
        }
        require(!cc.joycreator.joybrush.core.vector.LineStyle.of(preset.line).isWire) { "Screen-width wires are not connected to GPU replay yet" }
        require(preset.blend in setOf("normal", "erase", "behind", "multiply", "screen")) { "This line operator is not connected to GPU composition yet" }
        require(paperWarnings.isEmpty()) { "Recorded replay needs the document's actual paper resources" }
        require(preset.tip.dual?.let { tips.dual?.matches(it, record.seed) == true } ?: true) {
            "Recorded dual replay needs its exact frozen recipe and stroke seed"
        }
        val cachedReplay = if (wcLineSelection == (layerId to record.id) &&
            wcLineRenderer?.canReuse(record, preset) == true) wcLineReplay else null
        val replay = admittedReplay ?: cachedReplay ?: InkReplay.replay(record, preset, tips.sampled, tips.dual)
        // Older grain brushes used the newest contact of each native event batch as a uniform.
        // Raw samples alone do not retain those batch boundaries, so varying legacy pose cannot
        // be transcribed as one draw without changing the grain. Modern contacts carry it per dab.
        if (preset.version < VERSION_CONTACT &&
            (replay.strokeGrain.tip.enabled || replay.strokeGrain.paper.enabled || !replay.strokeGrain.paperResponse.isDefault)) {
            replay.dabs.firstOrNull()?.let { first ->
                require(replay.dabs.all { dab ->
                    GrainMath.tiltAmount(dab.tilt) == GrainMath.tiltAmount(first.tilt) &&
                        GrainMath.leanX(dab.azimuth) == GrainMath.leanX(first.azimuth) &&
                        GrainMath.leanY(dab.azimuth) == GrainMath.leanY(first.azimuth)
                }) { "This older brush's changing tilt needs its original event batches to replay exactly" }
            }
        }
        val tip = TipShape(aspect = preset.tip.aspect, corner = preset.tip.corner, taper = preset.tip.taper,
            hardness = replay.strokeHardness, minPx = preset.tip.minPx, sampled = replay.dabs.firstOrNull()?.sampled,
            dual = replay.dabs.firstOrNull()?.dual)
        val targets = LinkedHashMap<Long, Int>()
        var areas: Map<Long, RegionTileRect> = emptyMap()
        val pooledTargets = HashSet<Int>()   // the outputs taken from the RGBA8 pool (the rest came from glGenTextures)
        val physical = physicalContextEpoch
        // Free RGBA8 pool entries are intentionally available as fresh replay outputs.
        val borrowed = borrowedNow(physical)
        fun current() = ready && !forgettingGraphicsContext && physicalContextEpoch == physical
        var succeeded = false
        var firstFailure: Throwable? = null
        try {
            // Scratch-render contract: callers do not supply unpack storage or layout.
            // Rendering ends with engine scratch bindings reset, not arbitrary caller-state restoration.
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_ROWS, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_PIXELS, 0)
            val cacheKeys = if (preset.engine == ENGINE_WATERCOLOUR &&
                wcLineSelection == (layerId to record.id))
                (if (cachedReplay != null) wcLineRenderer!!.touchedTiles(record, preset)
                 else Tiles.bucket(replay.dabs, size).keys).takeIf { it.size <= wcLineCacheTiles } else null
            beginStrokeBuffer(layerId, record.colorArgb, replay.strokeOpacity,
                if (preset.accumulate == "buildup") Accumulate.BUILD_UP else Accumulate.WASH,
                StrokeBlend.NORMAL, tip, replay.strokeGrain,
                watercolour = if (preset.engine == ENGINE_WATERCOLOUR) preset.watercolourRuntime() else null,
                watercolourSeed = record.seed, watercolourWashFrame = record.washFrame,
                startWatercolourPass = cacheKeys == null)
            requireRecordedGrainAssets(replay.strokeGrain, look, loadedPaper?.paper)
            if (cacheKeys != null) {
                val renderer = wcLineRenderer ?: GlWatercolourLineRenderer(shaders, size).also { wcLineRenderer = it }
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                for (key in cacheKeys) strokeTiles.getOrPut(key) { newStrokeTile() }
                val frozenLook = look
                val frozenSurface = surfaceTexture ?: grains.placeholder
                val reused = renderer.canReuse(record, preset)
                renderer.render(record, preset, strokeTiles,
                    surfaceTexture != null && loadedPaper?.paper?.surface != null,
                    strokePaperHandles(frozenLook) + frozenSurface) { program ->
                    stamp.setPaperSurfaceUniforms(GlUniformSink, program::loc, frozenLook)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frozenSurface)
                }
                wcLineReplay = replay
                if (reused) watercolourLineFinishOnlyCalls++ else watercolourLineDepositionCalls++
            } else {
                // Large lines and multi-selection retain the exact ordinary replay without unbounded coverage.
                // DRG-e: a stamp line wanted on some tiles draws only the dabs that reach them (same pixels there).
                val drawn = if (onlyTiles != null && LineTileClip.clips(preset))
                    LineTileClip.dabsFor(replay.dabs, onlyTiles, size) else replay.dabs
                addDabs(drawn)
                if (LineTileClip.clips(preset)) areas = LineTileClip.areas(drawn, size)
                paintWaitingTileStroke()
                if (wcSpec != null) wcPass?.finishInto(strokeTiles, 1f)
            }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glDisable(GLES30.GL_BLEND)
            commitProg.use()
            setCommitUniforms(layerOpacity = 1f)
            GLES30.glBindVertexArray(tileVao)
            for ((key, source) in strokeTiles) {
                if (onlyTiles != null && key !in onlyTiles) continue   // DRG-e: not needed by the caller; the scratch tile goes with the stroke
                val pooled = freeLayerTex.isNotEmpty()
                val output = newLayerTile()
                if (pooled) pooledTargets.add(output)
                check(output != 0) { "Could not allocate a recorded line tile" }
                targets[key] = output
                initializeTile(output, null, false)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                attach(output)
                check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                    "Recorded line framebuffer is unavailable"
                }
                val ox = Tiles.tx(key).toFloat() * size
                val oy = Tiles.ty(key).toFloat() * size
                GLES30.glUniform2f(commitProg.loc("u_tileOrigin"), ox, oy)
                GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
                bindTextures(clearTex, source, key)
                // The tile was cleared above and the stroke is clear outside its dabs: a tick is not drawn as a whole tile.
                areas[key]?.let { a -> GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(a.x, a.y, a.w, a.h) }
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Recorded line rendering failed" }
            }
            check(current()) { "Recorded replay lost its physical context" }
            val aliased = targets.values.all { it != 0 && it !in borrowed && it !in floatNames } &&
                targets.values.distinct().size == targets.size
            // DRG-e alias (Note 9 12-10): which name broke which condition, and who holds it now, said before the refusal.
            if (!aliased) cc.joycreator.joybrush.androidkit.diag.TileIncidents.e(recordedAliasReport(targets, borrowed, pooledTargets))
            require(aliased) { "Recorded replay returned borrowed or aliased source names" }
            val unit = RecordedLineUnit(preset.blend, targets.toMap(), physical, areas)
            recordedWorkingTiles.register(physical, unit.tiles.values, size.toLong() * size * 4)
            succeeded = true
            return unit
        } catch (failure: Throwable) {
            firstFailure = failure
            throw failure
        } finally {
            // Never delete, recycle, or restore old names into a replacement GL context.
            if (current()) {
                try {
                    if (!succeeded) {
                        // Failed storage is not suitable for reuse; borrowed names stay untouched.
                        targets.values.filter { it != 0 && it !in borrowed }.distinct().forEach {
                            GLES30.glDeleteTextures(1, intArrayOf(it), 0)
                            recordedWorkingTiles.forget(physical, it)
                        }
                        if (strokeTiles.isNotEmpty()) {
                            GLES30.glDeleteTextures(strokeTiles.size, strokeTiles.values.toIntArray(), 0)
                            strokeTiles.clear()
                        }
                    }
                    cancelStroke()
                    GLES30.glBindVertexArray(0)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                } catch (cleanup: Throwable) {
                    val original = firstFailure
                    if (original == null) {
                        // A return whose final cleanup failed must not leave unreachable outputs.
                        targets.values.filter { it != 0 && it !in borrowed }.distinct().forEach {
                            try {
                                GLES30.glDeleteTextures(1, intArrayOf(it), 0)
                                recordedWorkingTiles.forget(physical, it)
                            } catch (secondary: Throwable) {
                                if (secondary !== cleanup) try { cleanup.addSuppressed(secondary) } catch (_: Throwable) { }
                            }
                        }
                        throw cleanup
                    }
                    if (cleanup !== original) try { original.addSuppressed(cleanup) } catch (_: Throwable) { }
                }
            }
        }
    }

    /**
     * DRG-c: a fill line's unit. Its pixels are [FillLine.sources] (the fill's own coverage x colour x opacity over
     * nothing, what a fill slab keeps), uploaded as they are; its operator is the brush's blend, as for any line.
     * [onlyTiles] keeps just those tiles: any tile of a shape is exact on its own.
     */
    private fun prepareFillLine(record: StrokeRecord, preset: BrushPreset, onlyTiles: Set<Long>?): RecordedLineUnit {
        require(preset.blend in FillLine.OPERATORS) { "This fill operator is not connected to line composition" }
        val sources = FillLine.sources(record, preset, onlyTiles)
        val physical = physicalContextEpoch
        val borrowed = (protectedRecordedTextureHandles() - freeLayerTex.toSet()) +
            recordedWorkingTiles.snapshot(physical).keys
        val targets = LinkedHashMap<Long, Int>()
        try {
            GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_ROWS, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_PIXELS, 0)
            for ((key, bytes) in sources) {
                val output = newLayerTile()
                check(output != 0) { "Could not allocate a recorded line tile" }
                targets[key] = output
                uploadTile(output, bytes)
            }
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Recorded fill line upload failed" }
            require(targets.values.all { it !in borrowed && it !in floatNames } &&
                targets.values.distinct().size == targets.size) { "Recorded replay returned borrowed or aliased source names" }
            val unit = RecordedLineUnit(preset.blend, targets.toMap(), physical)
            recordedWorkingTiles.register(physical, unit.tiles.values, size.toLong() * size * 4)
            return unit
        } catch (failure: Throwable) {
            targets.values.filter { it != 0 && it !in borrowed }.distinct().forEach {
                try { GLES30.glDeleteTextures(1, intArrayOf(it), 0); recordedWorkingTiles.forget(physical, it) }
                catch (cleanup: Throwable) { if (cleanup !== failure) try { failure.addSuppressed(cleanup) } catch (_: Throwable) { } }
            }
            throw failure
        }
    }

    /** A complete unmasked recipe image; only this engine can construct the captured lease. */
    private class CapturedRecipeLease(val record: StrokeRecord, val unit: RecordedLineUnit,
                                      val physical: Long, val graphics: Long, val admittedTileBytes: Long,
                                      val copyPlan: cc.joycreator.joybrush.core.stroke.CapturedSourceCopyPlan)

    private class CapturedCopyMetrics {
        var allocations = 0
        var copies = 0
        var framebufferChecks = 0
        var glChecks = 0
    }

    /** Diagnostic profile only. No Scene, live input, save or recovery capability is granted. */
    private fun capturedRecipeLease(layerId: String, input: StrokeRecord, preset: BrushPreset): CapturedRecipeLease {
        require(preset.tip.sampled == null && preset.tip.dual == null) {
            "Picture and dual capture need the resource-bearing recorded callback"
        }
        return capturedRecipeLease(layerId, input, preset, null, null,
            resolveRecordedTips(preset, publishedBrushPngs(input.brushId), input.seed))
    }

    private fun capturedRecipeLease(layerId: String, input: StrokeRecord, preset: BrushPreset,
                                    residentPlanes: Map<Pair<String, String?>, RecordedCel<Int>>?,
                                    workingTileBudgetBytes: Long?,
                                    tips: cc.joycreator.joybrush.core.brush.StampTipResources): CapturedRecipeLease {
        val record = cc.joycreator.joybrush.core.stroke.CapturedStrokeRules.snapshot(input)
        require(record.capturedPhysicalSource != null &&
            cc.joycreator.joybrush.core.stroke.CapturedStrokeRules.problems(record).isEmpty()) { "Invalid captured recipe" }
        require(record.brushId == preset.id && BrushValidate.validate(preset).isEmpty()) { "Captured diagnostic needs its valid frozen brush" }
        require(preset.engine == "stamp" || preset.engine == ENGINE_WATERCOLOUR) { "Unsupported captured diagnostic engine" }
        require((preset.engine != "stamp" || preset.tip.source == "procedural" ||
            (preset.tip.sampled?.let { tips.sampled?.matches(it) } == true)) && preset.line == null) {
            "Captured diagnostic needs its complete unshaped recipe and frozen image set"
        }
        require(workingTileBudgetBytes != null || (record.samples.size in 1..64 && record.samples.all { kotlin.math.abs(it.x) <= 4096f && kotlin.math.abs(it.y) <= 4096f } &&
            record.widthScale <= 2f && record.screenPerDoc in 0.125f..8f &&
            (preset.engine == ENGINE_WATERCOLOUR || preset.size.base in 1f..64f))) {
            "This diagnostic accepts only its bounded small recipe profile"
        }
        val length = record.samples.zipWithNext().sumOf { (a,b) ->
            kotlin.math.hypot((b.x-a.x).toDouble(), (b.y-a.y).toDouble()) }
        require(workingTileBudgetBytes != null || length <= 2048.0) { "Captured diagnostic path budget exceeded" }
        require(preset.blend == "normal") { "Captured diagnostic supports NORMAL source units" }
        if (workingTileBudgetBytes == null) requireLocalPaint()
        check(ready && (workingTileBudgetBytes != null || recordedScene == null) &&
            !mediaStrokeInProgress && !strokeInProgress && !wcFading) {
            "Captured replay needs an initialized idle engine"
        }
        require(framePreviews.isEmpty() && tileBoardId == null && storeOf(layerId)?.isMask == false) {
            "Captured diagnostic needs a physical paint owner without playback or periodic state"
        }
        require(workingTileBudgetBytes != null || (ownedNativeTextures(layers).isEmpty() && !undo.canUndo && !undo.canRedo &&
            freeLayerTex.isEmpty() && freeStrokeTex.isEmpty() && freeSmudgeTex.isEmpty() && freeFloatTex.isEmpty())) {
            "Captured diagnostic needs a fresh empty engine, history and pixel pools"
        }
        val paper = checkNotNull(resolvedPaper) { "Captured diagnostic needs resolved paper" }
        require(paperWarnings.isEmpty() &&
            (paper.look?.file == null || lookTexture?.let { it != 0 } == true) &&
            (paper.surface?.file == null || surfaceTexture?.let { it != 0 } == true) &&
            (paper.surface?.fluid == null || fluidTexture?.let { it != 0 } == true)) { "Captured diagnostic needs actual paper textures" }
        val physical = physicalContextEpoch
        val graphics = graphicsEpoch
        // Private evaluate-recipe boundary. All recipe/sample bits are retained. The temporary
        // ordinary view never enters source/history/archive or escapes as a captured appearance.
        val recipe = record.copy(capturedPhysicalSource = null)
        require(preset.tip.dual?.let { tips.dual?.matches(it, recipe.seed) == true } ?: true) {
            "Captured dual replay needs its exact frozen recipe and stroke seed"
        }
        // This CPU admission uses the SAME dab generator and tile allocator geometry as replay.
        // It bounds even WC's own size/dynamics/scatter before the first source GPU allocation.
        // Reuse this exact admitted descriptor for GPU replay. Retained CPU history is not bounded here.
        val footprint = workingTileBudgetBytes?.let { RecordedReplayTilePlan.Accumulator(replayTileLimit(it), size) }
        val replay = if (footprint == null) InkReplay.replay(recipe, preset, tips.sampled, tips.dual)
            else InkReplay.replayAdmitted(recipe, preset, tips.sampled, tips.dual, footprint::add)
        val admittedKeys = footprint?.snapshot() ?: capturedDiagnosticSourceKeys(replay.dabs)
        val limits = if (workingTileBudgetBytes == null)
            cc.joycreator.joybrush.core.stroke.CapturedSourceCopyPlan.Limits()
        else cc.joycreator.joybrush.core.stroke.CapturedSourceCopyPlan.Limits(
            maxSourceTiles = replayTileLimit(workingTileBudgetBytes).coerceAtLeast(1),
            maxDestinationTiles = (workingTileBudgetBytes / (size.toLong() * size * 4))
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1))
        val admittedPlan = cc.joycreator.joybrush.core.stroke.CapturedSourceCopyPlan.prepare(
            admittedKeys, checkNotNull(record.capturedPhysicalSource), size, limits)
        // This fresh replay uses band + stroke + RGBA8 canonical targets (<=20 bytes/texel
        // for WC). Reserve32 bytes per source texel, plus every planned4-byte destination.
        // Fixed paper/image resources are independently required above and remain engine-owned.
        val admittedTileBytes = RecordedWorkingTilePlan.replay(admittedKeys.size, admittedPlan.destinationKeys.size, size)
        if (workingTileBudgetBytes == null) {
            require(admittedTileBytes <= boardSnapshotAllowanceBytes) { "Captured diagnostic working tile budget exceeded" }
        } else {
            recordedWorkingTiles.admit(physical, recordedWorkingTileBytes(residentPlanes.orEmpty()),
                admittedTileBytes, workingTileBudgetBytes)
        }
        val priorStaged = recordedWorkingTiles.snapshot(physical).keys
        var cleanupProtected = protectedRecordedTextureHandles() + priorStaged
        val discardName = IntArray(1)
        val unit = prepareRecordedLine(layerId, recipe, preset, replay, tips)
        var handedOff = false
        fun current() = ready && !forgettingGraphicsContext && physicalContextEpoch == physical && graphicsEpoch == graphics
        try {
            check(current()) { "Captured recipe context changed; old names are abandoned" }
            val owners = protectedRecordedTextureHandles() + priorStaged
            cleanupProtected = owners
            require(unit.tiles.keys == admittedKeys && unit.tiles.values.all { it != 0 && it !in owners && it !in floatNames } &&
                unit.tiles.values.distinct().size == unit.tiles.size) { "Captured recipe escaped its admitted fresh tile owners" }
            val lease = CapturedRecipeLease(record, unit, physical, graphics, admittedTileBytes, admittedPlan)
            handedOff = true
            return lease
        } finally {
            if (!handedOff && current()) {
                // Rejected aliases stay borrowed, and failed outputs never enter a pool.
                for (name in unit.tiles.values) if (name != 0 && name !in cleanupProtected) {
                    discardName[0] = name
                    GLES30.glDeleteTextures(1, discardName, 0)
                    recordedWorkingTiles.forget(physical, name)
                }
            }
        }
    }

    /** Exact allocation keys, with range/count checks BEFORE the old unbounded enumerator. */
    internal fun capturedDiagnosticSourceKeys(dabs: List<Dab>): Set<Long> {
        require(dabs.size <= 16384) { "Captured diagnostic dab budget exceeded" }
        val keys = LinkedHashSet<Long>()
        val minTile = -((-Int.MIN_VALUE.toLong()) / size).toDouble()
        val maxTile = ((Int.MAX_VALUE.toLong()+1-size).floorDiv(size.toLong())).toDouble()
        for (dab in dabs) {
            val extent = cc.joycreator.joybrush.core.paint.TipMath.extent(dab.radius, dab.anchor, dab.sampled, dab.aspect)
            require(dab.x.isFinite() && dab.y.isFinite() && extent.isFinite() && extent >= 0f) { "Invalid captured dab extent" }
            // Retain Tiles.touchedBy's Float arithmetic, then check before narrowing/enumeration.
            val x0 = kotlin.math.floor((dab.x-extent)/size).toDouble()
            val x1 = kotlin.math.floor((dab.x+extent)/size).toDouble()
            val y0 = kotlin.math.floor((dab.y-extent)/size).toDouble()
            val y1 = kotlin.math.floor((dab.y+extent)/size).toDouble()
            require(listOf(x0,x1,y0,y1).all { it.isFinite() && it >= minTile && it <= maxTile }) {
                "Captured diagnostic dab exceeds addressable source tiles"
            }
            val width = x1.toLong()-x0.toLong()+1
            val height = y1.toLong()-y0.toLong()+1
            require(width in 1..64 && height in 1..64 && width*height <= 64) { "Captured diagnostic source tile budget exceeded" }
            for (key in Tiles.touchedBy(dab,size)) {
                require(key in keys || keys.size < 64) { "Captured diagnostic source tile budget exceeded" }
                keys.add(key)
            }
        }
        return keys.toSet()
    }

    /** A tile allowance, never a sample/dab-count policy for editable contacts. */
    private fun replayTileLimit(budgetBytes: Long): Int =
        (budgetBytes / (size.toLong() * size * 32)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** Pool completely first; only then intersect the persisted domain and copy exact texels. */
    private fun copyCapturedRecipe(lease: CapturedRecipeLease, metrics: CapturedCopyMetrics): RecordedLineUnit {
        fun physicalAlive() = ready && !forgettingGraphicsContext && physicalContextEpoch == lease.physical
        fun current() = physicalAlive() && graphicsEpoch == lease.graphics
        check(current()) { "Captured copy context changed" }
        val plan = lease.copyPlan
        require(plan.sourceKeys == lease.unit.tiles.keys) { "Captured source changed after copy admission" }
        val otherStaged = recordedWorkingTiles.snapshot(lease.physical).keys - lease.unit.tiles.values.toSet()
        val actualOwners = protectedRecordedTextureHandles() + otherStaged
        val protected = actualOwners + lease.unit.tiles.values
        require(lease.unit.tiles.values.all { it != 0 && it !in floatNames } &&
            lease.unit.tiles.values.distinct().size == lease.unit.tiles.size &&
            lease.unit.tiles.values.none { it in actualOwners }) { "Captured canonical source ownership is invalid" }
        // Primitive rollback ledger exists before glGen/storage or map insertion can fail.
        val names = IntArray(plan.destinationKeys.size)
        val discardName = IntArray(1)
        val outputs = LinkedHashMap<Long, Int>(names.size)
        val drawBuffer = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
        var succeeded = false
        var firstFailure: Throwable? = null
        fun checkedGl() { metrics.glChecks++; check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Captured copy GL error" } }
        fun complete(target: Int) {
            metrics.framebufferChecks++
            check(GLES30.glCheckFramebufferStatus(target) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "Captured copy framebuffer is incomplete" }
        }
        try {
            checkedGl()
            if (names.isNotEmpty()) GLES30.glGenTextures(names.size, names, 0)
            metrics.allocations = names.count { it != 0 }
            check(names.all { it != 0 && it !in protected } && names.distinct().size == names.size) { "Captured output aliases an owner" }
            checkedGl()
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_ROWS, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_PIXELS, 0)
            for ((i,key) in plan.destinationKeys.withIndex()) {
                check(current()) { "Captured allocation context changed" }
                val texture = names[i]
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, size, size, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo)
                attach(texture)
                GLES30.glDrawBuffers(1, drawBuffer, 0)
                complete(GLES30.GL_FRAMEBUFFER)
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glColorMask(true,true,true,true)
                GLES30.glClearColor(0f,0f,0f,0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                checkedGl()
                outputs[key] = texture
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            for (copy in plan.copies) {
                check(current()) { "Captured blit context changed" }
                val from = lease.unit.tiles.getValue(copy.sourceKey)
                val to = outputs.getValue(copy.destinationKey)
                check(from != to && to !in protected) { "Captured copy feedback or borrowed target" }
                GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, readFbo)
                GLES30.glFramebufferTexture2D(GLES30.GL_READ_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, from, 0)
                GLES30.glReadBuffer(GLES30.GL_COLOR_ATTACHMENT0)
                complete(GLES30.GL_READ_FRAMEBUFFER)
                GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, copyFbo)
                GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, to, 0)
                complete(GLES30.GL_DRAW_FRAMEBUFFER)
                copyTextureRectTranslated(from, to,
                    RegionTileRect(copy.from.x,copy.from.y,copy.from.w,copy.from.h),
                    RegionTileRect(copy.to.x,copy.to.y,copy.to.w,copy.to.h))
                metrics.copies++
                checkedGl()
            }
            check(current()) { "Captured handoff context changed" }
            val result = RecordedLineUnit(lease.unit.op, outputs.toMap(), lease.physical)
            succeeded = true
            return result
        } catch (failure: Throwable) {
            firstFailure = failure
            throw failure
        } finally {
            var cleanupFailure: Throwable? = null
            fun cleanup(action: () -> Unit) {
                if (!physicalAlive()) return
                try { action() } catch (failure: Throwable) {
                    val original = firstFailure ?: cleanupFailure
                    if (original == null) cleanupFailure = failure
                    else if (failure !== original) try { original.addSuppressed(failure) } catch (_: Throwable) { }
                }
            }
            cleanup { GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, readFbo) }
            cleanup { GLES30.glFramebufferTexture2D(GLES30.GL_READ_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, 0, 0) }
            cleanup { GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, copyFbo) }
            cleanup { GLES30.glFramebufferTexture2D(GLES30.GL_DRAW_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, 0, 0) }
            cleanup { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0) }
            cleanup { GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0) }
            if (succeeded && !current() && cleanupFailure == null)
                cleanupFailure = IllegalStateException("Captured copy context changed during final cleanup")
            // A failed finally cancels a successful return; those unreturned outputs remain ours.
            if (!succeeded || cleanupFailure != null) for (name in names) if (name != 0 && name !in protected) cleanup {
                discardName[0] = name
                GLES30.glDeleteTextures(1, discardName, 0)
            }
            if (firstFailure == null) {
                cleanupFailure?.let { throw it }
            }
        }
    }

    /** Borrow-free JSON result only: both source and placed leases remain engine-owned throughout. */
    internal fun runCapturedCopyDiagnostic(layerId: String, input: StrokeRecord, preset: BrushPreset): String {
        val root = publishedPaint
        val cursor = undo.snapshotCursor()
        val native = ownedNativeTextures(layers)
        val physical = physicalContextEpoch
        val graphics = graphicsEpoch
        val metrics = CapturedCopyMetrics()
        val deleteName = IntArray(1)
        var canonical: CapturedRecipeLease? = null
        var placed: RecordedLineUnit? = null
        var report = org.json.JSONObject().put("passed", false)
        fun current() = ready && !forgettingGraphicsContext && physicalContextEpoch == physical && graphicsEpoch == graphics
        fun deleteUnit(unit: RecordedLineUnit?) {
            if (unit != null) for (name in unit.tiles.values) {
                deleteName[0] = name
                GLES30.glDeleteTextures(1,deleteName,0)
                recordedWorkingTiles.forget(physical, name)
            }
        }
        try {
            val lease = capturedRecipeLease(layerId, input, preset)
            canonical = lease
            report = RecordedCapturedCopyProbe.compare(lease.unit.tiles, checkNotNull(lease.record.capturedPhysicalSource), ::current) {
                copyCapturedRecipe(lease,metrics).also { placed = it }.tiles
            }
            check(current() && publishedPaint === root && undo.snapshotCursor() === cursor && ownedNativeTextures(layers) == native) {
                "Captured diagnostic changed native ownership or history"
            }
            report.put("nativeOwnershipUnchanged",true).put("historyCursorUnchanged",true).put("publishedRootUnchanged",true)
                .put("admittedWorkingTileBytes",lease.admittedTileBytes)
        } catch (failure: Exception) {
            report.put("passed",false).put("failure",failure.message ?: failure.javaClass.simpleName)
        } finally {
            try {
                check(current()) { "Captured diagnostic context lost; old names abandoned" }
                // The ordinary recipe renderer's main FBO retains its last output attachment.
                // Detach all engine copy/recipe attachments before deleting either private lease.
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo)
                attach(0)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,readFbo)
                attach(0)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,copyFbo)
                attach(0)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,0)
                deleteUnit(placed)
                deleteUnit(canonical?.unit)
                check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Captured lease cleanup failed" }
                report.put("engineLeasesReleased",true)
            } catch (failure: Exception) {
                report.put("passed",false).put("engineLeasesReleased",false).put("cleanupFailure",failure.message)
            }
            report.put("adapterAllocations",metrics.allocations).put("adapterCopyCalls",metrics.copies)
                .put("adapterFramebufferChecks",metrics.framebufferChecks).put("adapterGlChecks",metrics.glChecks)
                .put("adapterScope","Private diagnostic only; no Scene/live/save/recovery activation")
        }
        return report.toString()
    }

    internal fun discardRecordedLine(unit: RecordedLineUnit) {
        if (!ready || forgettingGraphicsContext) return
        if (unit.physicalEpoch != null && unit.physicalEpoch != physicalContextEpoch) return
        unit.tiles.values.forEach(::recycleLayerTex)
    }

    /** Eager source replay, with the same concrete renderer used by saved cold scenes. */
    internal fun createRecordedScene(planes: Map<Pair<String, String?>, RecordedCel<Int>>,
                                     frozen: Map<String, BrushPreset>,
                                     frozenAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()): RecordedScene<Int> {
        requireLocalPaint()
        checkStrokeEnded("Finish the stroke before opening recorded cels")
        val scene = RecordedScene.create(planes, frozen, undo, recordedRenderer(planes), frozenAssets)
        registerRecordedScene(scene)
        return scene
    }

    /**
     * Internal bounded captured-source connection. Paper stays immutable for this scene;
     * View/live recording, archive save/load and paper-history activation remain separate gates.
     * The allowance covers resident/staged mutable tiles plus each callback's complete peak.
     */
    internal fun createCapturedRecordedScene(planes: Map<Pair<String, String?>, RecordedCel<Int>>,
                                             frozen: Map<String, BrushPreset>,
                                             workingTileBudgetBytes: Long = boardSnapshotAllowanceBytes,
                                              frozenAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()): RecordedScene<Int> {
        requireLocalPaint()
        check(ready && !strokeInProgress && !wcFading && !mediaStrokeInProgress) {
            "Finish paint and media before opening captured cels"
        }
        require(workingTileBudgetBytes in 0..boardSnapshotAllowanceBytes) { "Invalid captured working-tile allowance" }
        val scene = RecordedScene.create(planes, frozen, undo,
            recordedRenderer(planes, capturedWorkingTileBudgetBytes = workingTileBudgetBytes), frozenAssets)
        registerRecordedScene(scene)
        recordedWorkingTileBudgetBytes = workingTileBudgetBytes
        return scene
    }

    /**
     * Accept uploaded LINE-CROSSED saved looks without replay, composition, GL allocation or
     * pixel/history mutation. Caller owns all supplied uploads until this function RETURNS;
     * rejection leaves every upload with caller for rollback. Physical slabs stay borrowed.
     * No layer/view/save/load activation is performed, and slab-only display is not composed.
     * Caller must supply valid new RGBA8 tile uploads in this current context, not pooled names.
     * A changed cel's first edit privately materializes and verifies its declared footprint.
     */
    internal fun createSavedRecordedScene(planes: Map<Pair<String, String?>, RecordedCel<Int>>,
                                          frozen: Map<String, BrushPreset>,
                                          savedLookKeys: Map<Pair<String, String?>, Set<Long>>,
                                          uploadedLooks: Map<Pair<String, String?>, Map<Long, Int>>,
                                          frozenAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs> = emptyMap()): RecordedScene<Int> {
        requireLocalPaint()
        // Unlike eager opening, cold acceptance must not finish/publish existing paint on refusal.
        check(!strokeInProgress && !wcFading && !mediaStrokeInProgress) { "Finish paint/media before accepting saved recorded cels" }
        val renderer = recordedRenderer(planes)
        require(uploadedLooks.values.all { tiles -> tiles.values.all { it != 0 } }) { "A saved look needs a nonzero uploaded texture" }
        require(planes.values.all { cel -> cel.slabs.values.all { stack -> stack.all { it.value.texture != 0 } } }) {
            "A physical saved slab needs a nonzero borrowed texture"
        }
        val scene = RecordedScene.createSaved(planes, frozen, undo, renderer,
            savedLookKeys, uploadedLooks, protectedRecordedTextureHandles(), frozenAssets)
        // No throwing operation/reentrant callback between ownership acceptance and publication.
        // recordedRenderer checked registration, and createSaved's actual callbacks only read
        // captured engine state. The GL-thread assignment therefore completes the transfer once.
        recordedScene = scene
        return scene
    }

    /**
     * Diagnostic fresh-engine loader. Never resets an occupied engine to make it qualify, and
     * never changes the View/Open/Working/recovery gates. Uploads are fresh, separately tracked
     * allocations; cold acceptance does not replay lines or compose their saved appearance.
     * First edit still validates the real footprint and all dynamic replay restrictions.
     */
    internal fun loadFreshRecordedArtwork(plan: ColdRecordedLoadPlan.Prepared): ColdRecordedLoadReceipt =
        loadFreshRecordedArtworkImpl(plan,null)

    private class ColdInjectedFailure(val target: ColdUploadFailureTarget) :
        IllegalStateException("Controlled cold upload failure at $target")
    private class ColdInjectedRetirementFailure : IllegalStateException("Controlled failure after cold root retirement")
    private class ColdFailureAttempt(val target: ColdUploadFailureTarget, count: Int) {
        val names=IntArray(count)
        var reached=false
    }

    private fun loadFreshRecordedArtworkImpl(plan: ColdRecordedLoadPlan.Prepared,
                                             attempt: ColdFailureAttempt?): ColdRecordedLoadReceipt {
        requireLocalPaint()
        check(ready && !forgettingGraphicsContext && recordedScene == null && !undo.isCursorBound &&
            layers.isEmpty() && boardDocument == null && !undo.canUndo && !undo.canRedo &&
            !strokeInProgress && !wcFading && !mediaStrokeInProgress && strokeTiles.isEmpty() && stampColors.size == 0 &&
            mediaStrokeHeld.isEmpty() && agreedLook.isEmpty() && framePreviews.isEmpty() &&
            tileBoardId == null && tilePreviewRect == null && onionBoardId == null && strokeTileRect == null) {
            "Cold source loading needs an initialized empty idle engine without playback or periodic state"
        }
        undo.checkCursorBindingAllowed()
        require(plan.recordedPlanes.isNotEmpty()) { "Use the native loader for an entirely native drawing" }
        require(plan.summary.uploadBytes <= boardSnapshotAllowanceBytes) { "Cold source upload budget exceeded" }
        val mediaBytes = plan.uploads.filter { it.store != null }.sumOf { it.byteCount.toLong() }
        require(mediaBytes <= mediaBudgetBytes) { "Cold source media budget exceeded" }
        val doc = plan.metadataCopy()
        require(PaperState.problems(doc.paper, PaperResources.catalogue).isEmpty()) {
            "Cold recorded sources require the document's actual paper resources"
        }
        val stack = LayerStack(doc.layers.map { LayerState(it.id, it.name, it.opacity, it.visible,
            it.blend, it.mask != null, it.clip, it.locked, it.text, it.maskHides) }, doc.activeLayerId ?: doc.layers.last().id)
        val frozen = plan.frozenBrushesCopy()
        val frozenAssets = plan.frozenBrushAssetsCopy()
        val records = plan.recordedPlanes.associate { it.address to plan.recordsCopy(it.address) }
        val receipt = ColdRecordedLoadReceipt(
            plan.uploads.count { it.kind == ColdRecordedLoadPlan.Kind.NATIVE_RGBA8 },
            plan.uploads.count { it.kind == ColdRecordedLoadPlan.Kind.MASK_RGBA8 },
            plan.uploads.count { it.store != null },
            plan.recordedPlanes.sumOf { it.slabs.size }, plan.recordedPlanes.sumOf { it.savedLooks.size },
            plan.recordedPlanes.size, plan.summary.unresolvedLinePlanes)
        val physical = physicalContextEpoch
        val preparationCalls = recordedLinePreparationCalls
        val compositionCalls = recordedCompositionCalls
        val priorPaper = documentPaper
        val priorResolved = resolvedPaper
        val priorLoaded = loadedPaper
        val priorLook = lookTexture; val priorSurface = surfaceTexture; val priorFluid = fluidTexture
        // Indexed primitive ledgers are allocated BEFORE glGen. Every generated name is registered
        // by glGen itself, before storage/upload/map allocation can fail. 1=caller,2=native,3=scene,4=root.
        val names = attempt?.names ?: IntArray(plan.uploads.size)
        val ownership = ByteArray(names.size)
        val glState = ColdUploadGlState.capture()
        var priorOwners: Set<Int> = emptySet()
        fun current() = ready && physicalContextEpoch == physical && !forgettingGraphicsContext
        fun checkedGl() { check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Cold source GL upload failed" } }
        fun faultPoint(phase: ColdUploadFailurePhase, id: Int? = null) {
            val fault=attempt ?: return
            val matched=fault.target == ColdUploadFailureTarget(phase,id) ||
                (phase == ColdUploadFailurePhase.AFTER_ROOT_BIND &&
                    fault.target.phase == ColdUploadFailurePhase.AFTER_ROOT_BIND_WITH_RETIRE_FAILURE)
            if(matched) {
                check(current()) { "Cold context retired before controlled failure" }
                checkedGl()
                fault.reached=true
                throw ColdInjectedFailure(fault.target)
            }
        }
        // setDocumentPaper may collect old paper, but rollback below restores these exact names.
        return withPinnedPaperTextures(listOfNotNull(priorLook, priorSurface, priorFluid), glState.borrowedTextureHandles()) {
        try {
            checkedGl()
            glState.unpackTightly()
            setDocumentPaper(doc.paper)
            require(paperWarnings.isEmpty()) { "Cold recorded sources could not load the actual paper" }
            val actualPaper = checkNotNull(resolvedPaper)
            require((actualPaper.look?.file == null || lookTexture?.let { it != 0 } == true) &&
                (actualPaper.surface?.file == null || surfaceTexture?.let { it != 0 } == true) &&
                (actualPaper.surface?.fluid == null || fluidTexture?.let { it != 0 } == true)) {
                "Cold recorded sources need every requested paper GPU texture, including fluid"
            }
            checkedGl()
            setStack(stack)
            setBoardDocument(doc)
            val protected = protectedRecordedTextureHandles()
            priorOwners = protected
            for (upload in plan.uploads) {
                check(current()) { "Graphics context changed during cold loading" }
                val bytes = plan.copyPayload(upload.id)
                val isFloat = upload.kind == ColdRecordedLoadPlan.Kind.MEDIA_RGBA16F
                val buffer = if (isFloat) {
                    val floats = HalfFloat.decode(bytes)
                    ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder()).also {
                        it.asFloatBuffer().put(floats)
                    }
                } else ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).also { it.put(bytes); it.rewind() }
                GLES30.glGenTextures(1, names, upload.id)
                ownership[upload.id] = 1
                val texture = names[upload.id]
                check(texture != 0 && texture !in protected && (0 until upload.id).none { names[it] == texture }) {
                    "Cold source allocation needs an exclusive fresh texture"
                }
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
                // Instantiate the reserved name before the diagnostic fault so glIsTexture
                // can distinguish an undeleted allocation from an actually released object.
                faultPoint(ColdUploadFailurePhase.AFTER_GENERATE,upload.id)
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, if (isFloat) GLES30.GL_RGBA16F else GLES30.GL_RGBA8,
                    size, size, 0, GLES30.GL_RGBA, if (isFloat) GLES30.GL_HALF_FLOAT else GLES30.GL_UNSIGNED_BYTE, null)
                faultPoint(ColdUploadFailurePhase.AFTER_STORAGE,upload.id)
                // Match ordinary native allocation, including later pool reuse and zoom sampling.
                val filter = if (isFloat) GLES30.GL_NEAREST else GLES30.GL_LINEAR
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, size, size, GLES30.GL_RGBA,
                    if (isFloat) GLES30.GL_FLOAT else GLES30.GL_UNSIGNED_BYTE, buffer)
                faultPoint(ColdUploadFailurePhase.AFTER_UPLOAD,upload.id)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                attach(texture)
                check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                    "Cold source texture is not framebuffer complete"
                }
                checkedGl()
                when (upload.kind) {
                    ColdRecordedLoadPlan.Kind.NATIVE_RGBA8 -> {
                        val at = checkNotNull(upload.address)
                        checkNotNull(if (at.celId == null) layers.getValue(at.layerId).tiles
                            else layers.getValue(at.layerId).cels[at.celId])[upload.key] = texture
                        ownership[upload.id] = 2
                    }
                    ColdRecordedLoadPlan.Kind.MASK_RGBA8 -> {
                        checkNotNull(layers.getValue(upload.layerId).mask).tiles[upload.key] = texture
                        ownership[upload.id] = 2
                    }
                    ColdRecordedLoadPlan.Kind.MEDIA_RGBA16F, ColdRecordedLoadPlan.Kind.GROUND_RGBA8 -> {
                        val at = checkNotNull(upload.address)
                        if (isFloat) floatNames.add(texture)
                        payload(layers.getValue(at.layerId), checkNotNull(upload.store), at.celId)[upload.key] = texture
                        ownership[upload.id] = 2
                    }
                    else -> Unit // Slabs and saved looks stay separately caller-owned until their handoff.
                }
            }
            agreeAllPayloads()
            check(current())
            // Restore fallible GL state BEFORE accepting scene/root ownership. Factory/binding are CPU-only.
            glState.restore()
            checkedGl()
            val planes = plan.recordedPlanes.associate { plane ->
                val at = plane.address
                (at.layerId to at.celId) to RecordedCel(at.layerId, at.celId, records.getValue(at),
                    plane.slabs.groupBy { it.key }.mapValues { (_, uploads) -> uploads.map { upload ->
                        RecordedCel.PixelSlab(checkNotNull(upload.seq), UndoLog.SlabValue(names[upload.id], checkNotNull(upload.op)))
                    } })
            }
            val keys = plan.recordedPlanes.associate { (it.address.layerId to it.address.celId) to it.savedLookKeys.toSet() }
            val looks = plan.recordedPlanes.associate { (it.address.layerId to it.address.celId) to
                it.savedLooks.associate { upload -> upload.key to names[upload.id] } }
            createSavedRecordedScene(planes, frozen, keys, looks, frozenAssets)
            plan.recordedPlanes.forEach { plane -> plane.savedLooks.forEach { ownership[it.id] = 3 } }
            faultPoint(ColdUploadFailurePhase.AFTER_SAVED_SCENE)
            bindRecordedPaintPublication()
            plan.recordedPlanes.forEach { plane -> plane.slabs.forEach { ownership[it.id] = 4 } }
            faultPoint(ColdUploadFailurePhase.AFTER_ROOT_BIND)
            check(current() && hasJointPaintPublication && !undo.canUndo && !undo.canRedo &&
                boardDocument === doc && recordedLinePreparationCalls == preparationCalls &&
                recordedCompositionCalls == compositionCalls) { "Cold loading changed source rendering or publication" }
            receipt
        } catch (failure: Throwable) {
            fun cleanup(action: () -> Unit) { try { action() } catch (secondary: Throwable) { failure.addSuppressed(secondary) } }
            if (current()) {
                val wasBound = publishedPaint != null
                if (!wasBound) cleanup { releaseRecordedScene() }
                if(wasBound && attempt?.target?.phase == ColdUploadFailurePhase.AFTER_ROOT_BIND_WITH_RETIRE_FAILURE)
                    cleanup { resetJointPaint(RecordedScene.ResetMode.SAME_CONTEXT,true) }
                cleanup { resetDocument() }
                if (current()) cleanup {
                    // Partial reset/scene-close failure can orphan caller, native or look uploads.
                    // A float-format registry entry alone is not an owner. Retain actual stores,
                    // caches/pools and every pre-attempt name; delete only this attempt's leftovers.
                    // A reset may retire the root, then throw while releasing caches. Its
                    // unrecycled slabs are then orphans too. If retirement did NOT complete,
                    // retain every slab still referenced by the surviving published root.
                    val rootedSlabs = publishedPaint?.recorded?.planes?.values.orEmpty().flatMap { cel ->
                        cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
                    }
                    val protected = activeTextureOwners() + priorOwners + rootedSlabs
                    for (id in names.indices) if (ownership[id].toInt() in 1..4 &&
                        names[id] != 0 && names[id] !in protected) {
                        floatNames.remove(names[id])
                        GLES30.glDeleteTextures(1, names, id)
                        recordedWorkingTiles.forget(physical, names[id])
                    }
                }
                if (current()) {
                    localDocumentPaper = priorPaper; resolvedPaper = priorResolved; loadedPaper = priorLoaded
                    lookTexture = priorLook; surfaceTexture = priorSurface; fluidTexture = priorFluid
                    cleanup { paperBackground.invalidate() }
                    // reset/retirement cleanup may bind GL objects even if state was restored
                    // before scene binding. Reestablish caller state after the final cleanup.
                    cleanup { glState.restore() }
                }
            }
            // On context retirement no old ledger name may be deleted/restored in the new epoch.
            throw failure
        }
        }
    }

    /** Names remain private to this engine; only independently checked counts leave the probe. */
    internal fun runColdUploadFailureProbe(plan: ColdRecordedLoadPlan.Prepared,
                                          target: ColdUploadFailureTarget): String {
        require(target in ColdUploadFailureMatrix.targets(plan)) { "Use an admitted bounded fault target" }
        val alive=coldUploadProbeContext()
        val beforeGl=ColdUploadGlState.capture()
        val beforePaper=documentPaper; val beforeResolved=resolvedPaper; val beforeLoaded=loadedPaper
        val beforeLook=lookTexture; val beforeSurface=surfaceTexture; val beforeFluid=fluidTexture
        val beforePixels=renderPaper(RectPx(0,0,8,8))
        val preparations=recordedLinePreparationCalls; val compositions=recordedCompositionCalls
        val attempt=ColdFailureAttempt(target,plan.uploads.size)
        var expectedFailure: ColdInjectedFailure? = null
        var unexpected: String? = null
        var glChecks=0; var generated=0; var owned=0; var deleted=0; var orphaned=0; var dangling=0
        var empty=false; var restored=false; var paperRestored=false; var cpuPaperRestored=false
        var paperTexturesValid=false; var priorPaperTextureChecks=0
        try {
            loadFreshRecordedArtworkImpl(plan,attempt)
            unexpected="Controlled failure target was not reached"
        } catch(error: ColdInjectedFailure) {
            expectedFailure=error
        } catch(error: Exception) {
            unexpected="${error.javaClass.simpleName}: ${error.message}"
        }
        val current=alive()
        if(current) try {
            empty=publishedPaint == null && recordedScene == null && layers.isEmpty() &&
                boardDocument == null && !undo.canUndo && !undo.canRedo
            restored=beforeGl.sameValues(ColdUploadGlState.capture())
            paperRestored=documentPaper == beforePaper && resolvedPaper === beforeResolved && loadedPaper === beforeLoaded &&
                lookTexture == beforeLook && surfaceTexture == beforeSurface && fluidTexture == beforeFluid
            cpuPaperRestored=beforePixels.contentEquals(renderPaper(RectPx(0,0,8,8)))
            val protected=activeTextureOwners() + publishedPaint?.recorded?.planes?.values.orEmpty().flatMap { cel ->
                cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
            }
            for(name in attempt.names.filter { it != 0 }.distinct()) {
                check(alive()) { "Context retired during failed-upload inventory" }
                val exists=GLES30.glIsTexture(name)
                check(alive()) { "Context retired after failed-upload query" }
                generated++
                if(name in protected) {
                    if(exists) owned++ else dangling++
                } else if(!exists) deleted++ else orphaned++
                glChecks++; check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Failed-upload texture query GL error" }
            }
            val priorPaperNames=listOfNotNull(beforeLook,beforeSurface,beforeFluid).filter { it != 0 }.distinct()
            paperTexturesValid=priorPaperNames.size == 3
            for(name in priorPaperNames) {
                check(alive())
                if(!GLES30.glIsTexture(name)) paperTexturesValid=false
                check(alive()); glChecks++; priorPaperTextureChecks++
                check(GLES30.glGetError() == GLES30.GL_NO_ERROR)
            }
            check(recordedLinePreparationCalls == preparations && recordedCompositionCalls == compositions)
            glChecks++; check(GLES30.glGetError() == GLES30.GL_NO_ERROR)
        } catch(error: Exception) { unexpected=listOfNotNull(unexpected,error.message).joinToString("; ") }
        val suppressed=expectedFailure?.suppressed.orEmpty()
        val retirementFailures=suppressed.count { it is ColdInjectedRetirementFailure }
        val injectedRetire=retirementFailures == 1
        val retireExpected=target.phase == ColdUploadFailurePhase.AFTER_ROOT_BIND_WITH_RETIRE_FAILURE
        val unexpectedCleanup=suppressed.filterNot { retireExpected && it is ColdInjectedRetirementFailure }
        val passed=unexpected == null && alive() && attempt.reached && expectedFailure?.target == target &&
            empty && restored && paperRestored && cpuPaperRestored && paperTexturesValid && orphaned == 0 && dangling == 0 &&
            generated > 0 && owned+deleted == generated && injectedRetire == retireExpected &&
            unexpectedCleanup.isEmpty() && retirementFailures == if(retireExpected) 1 else 0
        return org.json.JSONObject().put("passed",passed).put("phase",target.phase.name)
            .put("uploadId",target.uploadId ?: org.json.JSONObject.NULL)
            .put("kind",target.uploadId?.let { plan.uploads[it].kind.name } ?: org.json.JSONObject.NULL)
            .put("expectedFaultReached",attempt.reached).put("retirementFailureObserved",injectedRetire)
            .put("candidateEmpty",empty).put("callerGlStateRestored",restored).put("paperFieldsRestored",paperRestored)
            .put("cpuPaperRestored",cpuPaperRestored).put("priorPaperTexturesValid",paperTexturesValid)
            .put("priorPaperTextureChecks",priorPaperTextureChecks)
            .put("generatedTextures",generated).put("ownedAfterRollback",owned).put("deletedAfterRollback",deleted)
            .put("orphanedAfterRollback",orphaned).put("actualTextureGlChecks",glChecks)
            .put("danglingOwnersAfterRollback",dangling).put("unexpectedCleanupFailures",unexpectedCleanup.size)
            .put("cleanupFailures",org.json.JSONArray(suppressed.map { "${it.javaClass.simpleName}: ${it.message}" }))
            .put("linePreparationCalls",recordedLinePreparationCalls-preparations)
            .put("compositionCalls",recordedCompositionCalls-compositions)
            .put("contextCurrent",alive()).put("failure",unexpected ?: org.json.JSONObject.NULL).toString()
    }

    /** Physical context token for a disposable, empty-engine cold-upload diagnostic only. */
    internal fun coldUploadProbeContext(): () -> Boolean {
        check(ready && !forgettingGraphicsContext && !resettingJointPaint && publishedPaint == null &&
            recordedScene == null && layers.isEmpty() && !undo.canUndo && !undo.canRedo &&
            !strokeInProgress && !wcFading && !mediaStrokeInProgress) { "Cold probe needs a fresh empty context" }
        val physical = physicalContextEpoch
        return { ready && !forgettingGraphicsContext && physicalContextEpoch == physical }
    }

    /**
     * Internal cold-probe inventory, from actual stores rather than a caller's upload descriptors.
     * No GL call, replay, composition, ownership transfer or production load permission occurs.
     */
    internal fun inspectColdUploadedOwners(): ColdUploadedOwners {
        check(ready && !forgettingGraphicsContext && !resettingJointPaint &&
            !strokeInProgress && !wcFading && !mediaStrokeInProgress &&
            framePreviews.isEmpty() && tileBoardId == null) { "Cold inspection needs an idle current engine" }
        val root = checkNotNull(publishedPaint) { "Cold inspection needs a bound source root" }
        val state = root.recorded
        check(!undo.canUndo && !undo.canRedo && state.units.isEmpty() &&
            state.planes.all { (at, cel) -> cel.records.isEmpty() || !root.coordinator.isMaterialized(at) }) {
            "Inspect cold uploads before any edit, replay or history"
        }
        val physical = physicalContextEpoch
        val graphics = graphicsEpoch
        fun current() = ready && !forgettingGraphicsContext && !resettingJointPaint &&
            publishedPaint === root && physicalContextEpoch == physical && graphicsEpoch == graphics
        val owners = ArrayList<ColdUploadedOwners.Owner>()
        fun add(kind: ColdRecordedLoadPlan.Kind, layer: String, cel: String?, key: Long,
                texture: Int, store: String? = null, seq: Long? = null, op: String? = null) {
            check(owners.size < 20_000) { "Cold inspection exceeds its diagnostic entry budget" }
            owners.add(ColdUploadedOwners.Owner(ColdUploadedOwners.Address(kind,layer,cel,key,store,seq,op),texture))
        }
        for ((id, layer) in root.nativeLayers) {
            for ((key, texture) in layer.tiles) add(ColdRecordedLoadPlan.Kind.NATIVE_RGBA8,id,null,key,texture)
            for ((cel, tiles) in layer.cels) if (cel != layer.sharedCel) {
                for ((key, texture) in tiles) add(ColdRecordedLoadPlan.Kind.NATIVE_RGBA8,id,cel,key,texture)
            }
            layer.mask?.let { mask ->
                check(mask.cels.values.all { it === mask.tiles || it.isEmpty() } &&
                    mask.planes().all { (_, stores) -> stores.values.all { it.isEmpty() } }) {
                    "Cold mask inspection cannot omit auxiliary paint or media stores"
                }
                mask.tiles.forEach { (key, texture) -> add(ColdRecordedLoadPlan.Kind.MASK_RGBA8,id,null,key,texture) }
            }
            for ((cel, stores) in layer.planes()) for ((store, tiles) in stores) for ((key, texture) in tiles) {
                add(if (store == MediaStores.GROUND) ColdRecordedLoadPlan.Kind.GROUND_RGBA8
                    else ColdRecordedLoadPlan.Kind.MEDIA_RGBA16F,id,cel,key,texture,store)
            }
        }
        for ((at, cel) in state.planes) for ((key, slabs) in cel.slabs) for (slab in slabs) {
            add(ColdRecordedLoadPlan.Kind.SOURCE_SLAB_RGBA8,at.first,at.second,key,
                slab.value.texture,seq=slab.seq,op=slab.value.op)
        }
        for ((at, tiles) in state.looks) for ((key, texture) in tiles) {
            add(ColdRecordedLoadPlan.Kind.SAVED_LINE_LOOK_RGBA8,at.first,at.second,key,texture)
        }
        // Native shared-cel aliases are deliberately enumerated once; distinct physical roles
        // remain distinct entries so the probe can detect accidental texture aliasing.
        check(owners.map { it.address }.toSet().size == owners.size) { "Duplicate cold owner address" }
        val forbidden = buildSet {
            addAll(undo.heldTextures()); addAll(freeLayerTex); addAll(freeStrokeTex)
            addAll(freeSmudgeTex); addAll(freeFloatTex); addAll(strokeTiles.values); addAll(stampColors.heldTextureHandles()); addAll(sampledMasks.heldTextureHandles()); addAll(dualMasks.heldTextureHandles())
            for (layer in layers.values) {
                addAll(layer.projected.values); addAll(layer.visibleProjection?.values.orEmpty())
                layer.mask?.let { addAll(it.projected.values); addAll(it.visibleProjection?.values.orEmpty()) }
            }
            addAll(listOf(clearTex,whiteTex,thumbTex,tuftPaperTex,compositor.target,compositor.backdrop,
                boardCompositor.target,boardCompositor.backdrop,look.tipGrainTex,look.paperGrainTex))
            addAll(listOfNotNull(lookTexture,surfaceTexture,fluidTexture,look.fluidTexture))
            addAll(grains.heldTextureHandles()); addAll(boardPreview.heldTextureHandles())
            addAll(paperBackground.heldTextureHandles()); addAll(wcPass?.heldTextureHandles().orEmpty())
            addAll(wcLineRenderer?.heldTextureHandles().orEmpty())
            remove(0)
        }
        check(current()) { "Cold root changed during inspection" }
        return ColdUploadedOwners(owners,forbidden,floatNames,::current,
            state.planes.count { (at, cel) -> cel.records.isNotEmpty() && !root.coordinator.isMaterialized(at) })
    }

    /** Pixel unpack state belongs to the caller, including a PBO and strided/subimage uploads. */
    private class ColdUploadGlState private constructor(private val unpack: IntArray,
        private val active: Int, private val texture0: Int, private val drawFbo: Int, private val readFbo: Int) {
        // A successful adoption must not delete a paper binding just restored to its caller.
        // The next ordinary engine operation may collect it after establishing its own bindings.
        fun borrowedTextureHandles(): Set<Int> = setOf(texture0) - 0
        fun sameValues(other: ColdUploadGlState): Boolean = unpack.contentEquals(other.unpack) &&
            active == other.active && texture0 == other.texture0 && drawFbo == other.drawFbo && readFbo == other.readFbo
        fun unpackTightly() {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
            for (i in PIXEL_NAMES.indices) GLES30.glPixelStorei(PIXEL_NAMES[i], if (i == 0) 4 else 0)
        }
        fun restore() {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture0)
            GLES30.glActiveTexture(active)
            for (i in PIXEL_NAMES.indices) GLES30.glPixelStorei(PIXEL_NAMES[i], unpack[i])
            GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, unpack.last())
            GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, drawFbo)
            GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, readFbo)
        }
        companion object {
            private val PIXEL_NAMES = intArrayOf(GLES30.GL_UNPACK_ALIGNMENT, GLES30.GL_UNPACK_ROW_LENGTH,
                GLES30.GL_UNPACK_SKIP_PIXELS, GLES30.GL_UNPACK_SKIP_ROWS, GLES30.GL_UNPACK_IMAGE_HEIGHT, GLES30.GL_UNPACK_SKIP_IMAGES)
            fun capture(): ColdUploadGlState {
                fun get(name: Int) = IntArray(1).also { GLES30.glGetIntegerv(name, it, 0) }[0]
                val unpack = IntArray(PIXEL_NAMES.size + 1) { if (it < PIXEL_NAMES.size) get(PIXEL_NAMES[it]) else get(GLES30.GL_PIXEL_UNPACK_BUFFER_BINDING) }
                val active = get(GLES30.GL_ACTIVE_TEXTURE)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                val texture0 = try { get(GLES30.GL_TEXTURE_BINDING_2D) } finally { GLES30.glActiveTexture(active) }
                return ColdUploadGlState(unpack, active, texture0, get(GLES30.GL_DRAW_FRAMEBUFFER_BINDING), get(GLES30.GL_READ_FRAMEBUFFER_BINDING))
            }
        }
    }

    /** Borrowed read-only inventory for adoption checks. Never count FBO/program/buffer ids here. */
    internal fun protectedRecordedTextureHandles(): Set<Int> = HashSet(pageTextureHandles()).apply { addAll(passingTextureHandles()) }

    /** What the page and its history hold: the big part, and nothing in it changes while one line edit is being drawn. */
    private fun pageTextureHandles(): Set<Int> = buildSet {
        layers.values.forEach { layer ->
            addAll(layer.ownedTextures())
            addAll(layer.visibleProjection?.values.orEmpty())
            layer.mask?.let { addAll(it.ownedTextures()); addAll(it.visibleProjection?.values.orEmpty()) }
        }
        addAll(undo.heldTextures())
        remove(0)
    }

    /** [pageTextureHandles] while one edit draws its lines (it was gathered again for each of thousands), else null. */
    private var pageHandlesInEdit: Set<Int>? = null

    /**
     * The names a fresh replay or composition must not return: everything the engine holds but the RGBA8 pool (whose entries
     * may become fresh outputs), the working tiles, and [more]. Taken now; the page's part is only looked into, not copied.
     */
    private fun borrowedNow(physical: Long, more: Collection<Int> = emptyList()): Set<Int> {
        val page = pageHandlesInEdit ?: pageTextureHandles()
        val pool = freeLayerTex.toSet()
        val passing = HashSet(passingTextureHandles()).apply { removeAll(pool); addAll(recordedWorkingTiles.snapshot(physical).keys); addAll(more) }
        return object : AbstractSet<Int>() {
            private val all by lazy { passing + (page - pool) }
            override val size get() = all.size
            override fun iterator() = all.iterator()
            override fun contains(element: Int) = element in passing || element in page && element !in pool
        }
    }

    private fun passingTextureHandles(): Set<Int> = buildSet {
        addAll(strokeTiles.values)
        addAll(stampColors.heldTextureHandles()); addAll(sampledMasks.heldTextureHandles()); addAll(dualMasks.heldTextureHandles())
        mediaStroke?.forEach { change -> change.before?.let(::add); change.after?.let(::add) }
        addAll(recordedScene?.heldCacheTextures().orEmpty())
        addAll(freeLayerTex); addAll(freeStrokeTex); addAll(freeSmudgeTex); addAll(freeFloatTex)
        addAll(floatNames)
        add(clearTex); add(whiteTex); add(thumbTex)
        lookTexture?.let(::add); surfaceTexture?.let(::add); fluidTexture?.let(::add)
        addAll(agreedLook.values)
        add(compositor.target); add(compositor.backdrop)
        add(boardCompositor.target); add(boardCompositor.backdrop)
        addAll(grains.heldTextureHandles())
        addAll(boardPreview.heldTextureHandles())
        addAll(paperBackground.heldTextureHandles())
        addAll(wcPass?.heldTextureHandles().orEmpty())
        addAll(wcLineRenderer?.heldTextureHandles().orEmpty())
        add(look.tipGrainTex); add(look.paperGrainTex); look.fluidTexture?.let(::add)
        remove(0)
    }

    /**
     * DRG-e alias diagnostic: every replay output that broke [prepareRecordedLine]'s ownership check, with the conditions it
     * broke ([borrowed] was taken before the replay's setup), where it came from (the RGBA8 pool or glGenTextures), and every
     * owner list that holds it NOW (none = it was let go after [borrowed] was taken). Reads only; never throws.
     */
    private fun recordedAliasReport(targets: Map<Long, Int>, borrowed: Set<Int>, pooled: Set<Int>): String = try {
        val counts = targets.values.groupingBy { it }.eachCount()
        val bad = targets.entries.filter { (_, t) -> t == 0 || t in borrowed || t in floatNames || (counts[t] ?: 0) > 1 }
        val lines = bad.take(8).map { (key, t) ->
            val broke = buildList {
                if (t == 0) add("zero")
                if (t in borrowed) add("borrowed at start")
                if (t in floatNames) add("float")
                if ((counts[t] ?: 0) > 1) add("twice among outputs")
            }
            "tile $key -> texture $t (${if (t in pooled) "pool" else "glGen"}): broke ${broke.joinToString()}; held now by " +
                (recordedHoldersOf(t).joinToString().ifEmpty { "nobody" }) + "; glIsTexture=${GLES30.glIsTexture(t)}"
        }
        "Recorded replay aliased ${bad.size} of ${targets.size} outputs (${pooled.size} from the pool): " + lines.joinToString(" | ")
    } catch (failure: Throwable) {
        "Recorded replay aliased its outputs; the report failed: ${failure.javaClass.simpleName}: ${failure.message}"
    }

    /** DRG-e: every owner list that holds [t] now, by name (empty = nobody). Reads only. */
    private fun recordedHoldersOf(t: Int): List<String> = buildList {
        for (layer in layers.values) {
            if (t in layer.ownedTextures()) add("layer ${layer.id}")
            if (layer.visibleProjection?.values?.contains(t) == true) add("projection ${layer.id}")
            layer.mask?.let { m -> if (t in m.ownedTextures() || m.visibleProjection?.values?.contains(t) == true) add("mask ${layer.id}") }
        }
        if (t in strokeTiles.values) add("strokeTiles")
        if (t in stampColors.heldTextureHandles()) add("stampColors")
        if (t in sampledMasks.heldTextureHandles() || t in dualMasks.heldTextureHandles()) add("tip masks")
        if (mediaStroke?.any { it.before == t || it.after == t } == true) add("mediaStroke")
        if (t in undo.heldTextures()) add("undo")
        if (t in recordedScene?.heldCacheTextures().orEmpty()) add("recordedScene cache")
        if (t in freeLayerTex) add("freeLayerTex"); if (t in freeStrokeTex) add("freeStrokeTex")
        if (t in freeSmudgeTex) add("freeSmudgeTex"); if (t in freeFloatTex) add("freeFloatTex")
        if (t in floatNames) add("floatNames")
        if (t == clearTex || t == whiteTex || t == thumbTex) add("fixed")
        if (t == lookTexture || t == surfaceTexture || t == fluidTexture || t in agreedLook.values) add("paper look")
        if (t == compositor.target || t == compositor.backdrop || t == boardCompositor.target || t == boardCompositor.backdrop) add("compositor")
        if (t in grains.heldTextureHandles()) add("grains")
        if (t in boardPreview.heldTextureHandles()) add("boardPreview")
        if (t in paperBackground.heldTextureHandles()) add("paperBackground")
        if (t in wcPass?.heldTextureHandles().orEmpty() || t in wcLineRenderer?.heldTextureHandles().orEmpty()) add("watercolour")
        if (t == look.tipGrainTex || t == look.paperGrainTex || t == look.fluidTexture) add("stroke look")
        if (t in recordedWorkingTiles.snapshot(physicalContextEpoch)) add("recordedWorkingTiles")
        if (t in recordedPendingTileBytes) add("recordedPendingTileBytes")
        if (t in nativeLines.textures()) add("line bases/slabs")
        if ((publishedPaint?.recorded?.planes ?: recordedScene?.planes).orEmpty().values.any { cel ->
                cel.slabs.values.any { stack -> stack.any { it.value.texture == t } } }) add("published slabs")
        if (t in deadTextures) add("deadTextures")
    }

    /**
     * DRG-e (Note 9 queue 89, 12-10): what broke [composeRecordedTile]'s scratch or output check, said before the refusal:
     * each [names] entry (role, texture, where it came from) with the condition it broke ([borrowed] was taken before glGen), whether it is
     * one of the composed [items], and every owner list holding it NOW (a list naming a texture that was deleted is the
     * stale owner the driver reissued it past). Reads only; never throws.
     */
    private fun recordedCompositionAliasReport(names: List<Triple<String, Int, String>>, borrowed: Set<Int>,
                                               items: List<OrderedRecordedUnit>): String = try {
        val lines = names.map { (role, t, origin) ->
            val broke = buildList {
                if (t == 0) add("zero")
                if (t in borrowed) add("borrowed at start")
                if (t in floatNames) add("float")
                if (names.count { it.second == t } > 1) add("twice")
            }.ifEmpty { listOf("nothing") }
            val item = items.filter { it.texture == t }.joinToString { "item seq ${it.seq} ${it.op}" }
            "$role texture $t ($origin): broke ${broke.joinToString()}; " + (if (item.isEmpty()) "" else "$item; ") +
                "held now by " + (recordedHoldersOf(t).joinToString().ifEmpty { "nobody" }) + "; glIsTexture=${GLES30.glIsTexture(t)}"
        }
        "Recorded composition of ${items.size} items aliased: " + lines.joinToString(" | ")
    } catch (failure: Throwable) {
        "Recorded composition aliased; the report failed: ${failure.javaClass.simpleName}: ${failure.message}"
    }

    /** Borrowed identities plus detached contents; inspection never transfers or releases names. */
    internal class PlainPromotionInventory internal constructor(
        val physical: Map<Pair<String, String?>, NativeBaseTransferProof.Physical>,
        val contents: Map<Pair<String, String?>, Map<Long, Int>>,
        val occurrences: List<NativeBaseTransferProof.Occurrence>,
        val rgba8Bases: Set<Int>,
        val cursor: UndoLog.Cursor<Int>,
        val context: NativeBaseTransferProof.Context,
    )

    /**
     * GL-thread dry inspection only. Native paint stores have an RGBA8 contract, including
     * caller-produced names accepted by replacement APIs. This checks current native ownership
     * and the float registry under that contract; it does NOT establish complete allocation
     * lineage or prove a driver's texture format from an integer. A future ticket must refresh
     * the inventory around providers and independently validate the complete metadata/history basis.
     */
    internal fun inspectPlainPromotionInventory(ownerId: String): PlainPromotionInventory {
        check(publishedPaint == null && !resettingJointPaint && !forgettingGraphicsContext && ready) {
            "Plain source inspection needs a current local paint context"
        }
        check(!strokeInProgress && !wcFading && !mediaStrokeInProgress && framePreviews.isEmpty() && tileBoardId == null) {
            "Finish paint/media, playback and periodic painting before inspecting plain sources"
        }
        undo.checkCursorBindingAllowed()
        // A local scene may hold other caches/sources. Exclude outstanding untracked local leases
        // without calling its renderer or changing registration; actual first promotion still
        // needs the separate no-prior-scene gate.
        recordedScene?.checkStateBindingAllowed()
        val physical = plainPromotionPhysical(ownerId)
        val cursor = undo.snapshotCursor()
        val occurrences = plainPromotionOwnershipOccurrences(cursor)
        val grouped = occurrences.groupBy { it.texture }
        val rgba8 = LinkedHashSet<Int>()
        for ((plane, value) in physical) for ((key, texture) in value.store) {
            require(texture != 0 && texture !in floatNames) { "A plain base needs a current native RGBA8 source" }
            val owners = grouped[texture].orEmpty()
            require(owners.size == 1 && owners.single().physical == NativeBaseTransferProof.Slot(plane, key)) {
                "A plain base texture has another physical, history, pool, cache or global owner"
            }
            rgba8.add(texture)
        }
        return PlainPromotionInventory(physical.toMap(), physical.mapValues { it.value.store.toMap() },
            occurrences.toList(), rgba8.toSet(), cursor,
            NativeBaseTransferProof.Context(boardDocument, documentPaper, resolvedPaper, graphicsEpoch, physicalContextEpoch))
    }

    /** A single-use metadata ticket. Cancellation never recycles borrowed native bases. */
    internal inner class PlainPromotionTicket internal constructor(
        private var validate: (() -> Boolean)?, private var install: (() -> Unit)?,
    ) : AutoCloseable {
        fun canPublish(): Boolean = validate?.invoke() == true
        fun publish(): Boolean {
            check(install != null) { "This source transfer is already finished" }
            check(!preparingPlainPromotion && !resettingJointPaint)
            preparingPlainPromotion = true
            try {
                if (!canPublish()) return false
                install!!.invoke()
                return true
            } finally {
                close()
                preparingPlainPromotion = false
            }
        }
        override fun close() { validate = null; install = null }
    }

    /**
     * Diagnostic opt-in only. Transfers one native owner and ALL canonical physical cels without
     * copying/rendering pixels or adding/dropping history. The ordinary view does not call this.
     */
    internal fun preparePlainRecordingPromotion(ownerId: String): PlainPromotionTicket {
        requireLocalPaint()
        check(recordedScene == null) { "Existing recorded sources need an extension transaction" }
        val inventory = inspectPlainPromotionInventory(ownerId)
        validatePlainPromotionHistory(inventory)
        val expectedLayers = localLayers
        val expectedOwners = expectedLayers.toMap()
        val ownerOrder = expectedLayers.keys.toList()
        val ownerChecks = expectedLayers.values.map(::plainPromotionLayerCheck)
        val document = checkNotNull(boardDocument)
        require(document.brushes.isEmpty() && document.layers.all { meta -> DocOps.storedCels(meta).all {
            it.strokesFile == null && it.slabs.isEmpty() && it.looks.isEmpty()
        } }) { "Existing recorded archive metadata needs its complete source registry before native activation" }
        val documentJson = DocJson.encode(document)
        val agreements = agreedLook.toMap()
        val expectedAgreements = localAgreedLook
        preparingPlainPromotion = true
        try {
            val source = layers.getValue(ownerId)
            val addresses = inventory.physical.keys
            val replacement = detachedNativeLayer(source, addresses.map { it.second }.toSet(), emptyRecordedStores = true)
            // These derived textures remain the same owned display allocations until an edit.
            replacement.projected.putAll(source.projected)
            replacement.visibleProjection = source.visibleProjection
            val nextLayers = LinkedHashMap(layers).also { it[ownerId] = replacement }
            val nextPhysical = inventory.physical.mapValues { (at, _) ->
                val store = if (at.second == null) replacement.tiles else replacement.cels.getValue(at.second!!)
                NativeBaseTransferProof.Physical(replacement, replacement.ownershipIdentity, replacement.plan,
                    store, if (at.second == null) store else null)
            }
            val proof = NativeBaseTransferProof.capture(inventory.context, inventory.cursor,
                inventory.physical, nextPhysical, inventory.occurrences, inventory.rgba8Bases,
                inventory.cursor.heldTextures())
            val planes = inventory.contents.mapValues { (at, pixels) -> RecordedCel.fromPixels(at.first, at.second, pixels) }
            val scene = RecordedScene.createSaved(planes, emptyMap(), undo, recordedRenderer(planes, proof),
                planes.mapValues { emptySet<Long>() }, planes.mapValues { emptyMap<Long, Int>() },
                protectedRecordedTextureHandles())
            scene.checkStateBindingAllowed()
            scene.checkBindingContext()
            undo.checkCursorBindingAllowed()
            val next = PublishedPaintState(nextLayers, HashMap(agreements), document, documentPaper,
                scene.snapshotState(), inventory.cursor, graphicsEpoch, persistentNativeTextures(nextLayers),
                scene, addresses.toSet(), (inventory.cursor.undoSteps + inventory.cursor.redoSteps).toSet(), proof)
            proof.prepareRoot(next)
            val sceneRead = { checkNotNull(publishedPaint) }
            val cursorRead = { checkNotNull(publishedPaint).cursor }
            val validate = {
                try {
                    if (publishedPaint != null || localRecordedScene != null || localLayers !== expectedLayers ||
                        layers.keys.toList() != ownerOrder || expectedOwners.any { (id, owner) -> layers[id] !== owner } ||
                        ownerChecks.any { !it() } ||
                        boardDocument !== document || DocJson.encode(document) != documentJson ||
                        localAgreedLook !== expectedAgreements || agreedLook != agreements) false
                    else {
                        val fresh = inspectPlainPromotionInventory(ownerId)
                        proof.canPublish(publishedPaint, fresh.context, fresh.cursor, fresh.physical,
                            fresh.occurrences, fresh.rgba8Bases, fresh.cursor.heldTextures())
                    }
                } catch (_: IllegalArgumentException) { false }
                  catch (_: IllegalStateException) { false }
            }
            check(validate()) { "Native source ownership changed while preparing recording" }
            return PlainPromotionTicket(validate) {
                publishedPaint = next // Sole source/history/coordinator ownership publication.
                proof.acknowledgeInstalled(next)
                scene.bindState(sceneRead)
                undo.bindCursor(cursorRead)
            }
        } finally { preparingPlainPromotion = false }
    }

    /** Captures every surviving owner's mutable metadata, map identities and detached contents. */
    private fun plainPromotionLayerCheck(owner: Layer): () -> Boolean = plainPromotionLayerCheck(owner, true)

    private fun plainPromotionLayerCheck(owner: Layer, checkDerived: Boolean): () -> Boolean {
        val tiles = owner.tiles.toMap()
        val cels = owner.cels.toMap(); val celContents = cels.mapValues { it.value.toMap() }
        val floats = owner.floats.toMap(); val floatContents = floats.mapValues { it.value.toMap() }
        val payloads = owner.celFloats.toMap()
        val payloadStores = payloads.mapValues { it.value.toMap() }
        val payloadContents = payloadStores.mapValues { (_, stores) -> stores.mapValues { it.value.toMap() } }
        val projected = owner.projected.toMap()
        val visible = owner.visibleProjection; val visibleContents = visible?.toMap()
        val plan = owner.plan; val shared = owner.sharedCel; val mask = owner.mask
        val planFrames = plan?.frames?.toList()
        val maskCheck = mask?.let(::plainPromotionLayerCheck)
        val metadata = listOf(owner.clip, owner.name, owner.opacity, owner.visible, owner.blend)
        return {
            owner.tiles == tiles && owner.cels.keys == cels.keys &&
                cels.all { (id, map) -> owner.cels[id] === map && map == celContents[id] } &&
                owner.floats.keys == floats.keys && floats.all { (id, map) -> owner.floats[id] === map && map == floatContents[id] } &&
                owner.celFloats.keys == payloads.keys && payloads.all { (cel, stores) ->
                    owner.celFloats[cel] === stores && stores.keys == payloadStores.getValue(cel).keys &&
                        payloadStores.getValue(cel).all { (id, map) -> stores[id] === map && map == payloadContents.getValue(cel)[id] }
                } && (!checkDerived || (owner.projected == projected && owner.visibleProjection === visible && visible == visibleContents)) &&
                owner.plan === plan && plan?.frames == planFrames && owner.sharedCel == shared && owner.mask === mask &&
                (maskCheck?.invoke() != false) &&
                metadata == listOf(owner.clip, owner.name, owner.opacity, owner.visible, owner.blend)
        }
    }

    /** Prove BOTH reachable history branches before a renderer/provider is created. */
    private fun validatePlainPromotionHistory(inventory: PlainPromotionInventory) {
        val promoted = inventory.physical.keys
        val cursor = inventory.cursor
        val allSteps = cursor.undoSteps + cursor.redoSteps
        val current = LinkedHashMap<Triple<String, String?, Long>, Int>()
        for (owner in layers.values) {
            owner.tiles.forEach { (key, tex) -> current[Triple(owner.id, null, key)] = tex }
            owner.cels.filterKeys { it != owner.sharedCel }.forEach { (cel, tiles) ->
                tiles.forEach { (key, tex) -> current[Triple(owner.id, cel, key)] = tex }
            }
            owner.planes().forEach { (cel, stores) -> stores.forEach { (store, tiles) ->
                tiles.forEach { (key, tex) -> current[Triple(MediaStores.id(owner.id, store), cel, key)] = tex }
            } }
        }
        val ownership = inventory.occurrences.groupBy { it.texture }
        val available = current.values.toSet() + cursor.heldTextures()
        require(current.values.distinct().size == current.size) { "Native current sources alias two physical destinations" }
        for (step in allSteps) {
            require(step.stackBefore == null && step.stackAfter == null && step.paperBefore == null && step.paperAfter == null &&
                step.documentBefore == null && step.documentAfter == null && step.lines.isEmpty() && step.slabs.isEmpty() &&
                step.changes.isNotEmpty()) { "Reachable structural or recorded history needs its activation adapter" }
            val targets = HashSet<Triple<String, String?, Long>>()
            for (change in step.changes) {
                val media = MediaStores.parse(change.layerId)
                val id = media?.first ?: change.layerId
                val owner = layers[id] ?: error("A reachable history owner is missing")
                require(!owner.isMask && !id.endsWith(MASK_SUFFIX)) { "Reachable history needs a paint owner" }
                val cel = nativeHistoryCel(owner, change.celId)
                require(targets.add(Triple(change.layerId, cel, change.key))) { "A reachable history Step repeats a target" }
                val bridged = (id to cel) in promoted
                require(!bridged || media == null) { "Selected media history cannot become a plain base" }
                require(change.before != change.after || (bridged && change.before == null)) { "Reachable texture no-ops cannot transfer ownership" }
                for (texture in listOfNotNull(change.before, change.after)) {
                    require(texture != 0 && texture in available && ownership[texture]?.size == 1) {
                        "A reachable endpoint lacks exclusive current/history ownership"
                    }
                    require((texture in floatNames) == (media != null && media.second != MediaStores.GROUND)) {
                        "Reachable history has a mismatched native format contract"
                    }
                }
            }
        }
        fun walk(steps: List<UndoLog.Step<Int>>, forward: Boolean) {
            val state = current.toMutableMap()
            for (step in steps.asReversed()) {
                for (change in step.changes) {
                    val id = MediaStores.parse(change.layerId)?.first ?: change.layerId
                    val at = Triple(change.layerId, nativeHistoryCel(layers.getValue(id), change.celId), change.key)
                    require(state[at] == if (forward) change.before else change.after) { "Reachable history has a stale physical endpoint" }
                    val next = if (forward) change.after else change.before
                    if (next == null) state.remove(at) else state[at] = next
                }
                require(state.values.distinct().size == state.size) { "Reachable history aliases two physical sources" }
            }
        }
        walk(cursor.undoSteps, false); walk(cursor.redoSteps, true)
    }

    /** Existing canonical stores only: never call planeTiles/getOrPut during refusal checks. */
    private fun plainPromotionPhysical(ownerId: String): Map<Pair<String, String?>, NativeBaseTransferProof.Physical> {
        val document = checkNotNull(boardDocument) { "Plain source inspection needs the actual document" }
        require(DocOps.validate(document).isEmpty()) { "The plain source document is not valid" }
        val meta = document.layers.singleOrNull { it.id == ownerId }
            ?: throw IllegalArgumentException("The selected paint owner is missing from the document")
        val owner = layers[ownerId] ?: throw IllegalArgumentException("The selected native owner is missing")
        require(owner.id == ownerId && !owner.isMask && !ownerId.endsWith(MASK_SUFFIX) && meta.kind.hasPixels && meta.animatedIn == null)
        require(owner.mask == null && meta.mask == null && !owner.clip && !meta.clip) {
            "Selected masks and clipping need their source adapter"
        }
        require(owner.planes().all { (_, stores) -> stores.values.all { it.isEmpty() } } &&
            agreedLook.keys.none { it.first == ownerId }) { "Selected media payload/agreement state cannot become plain slabs" }
        require(meta.cels.all { it.strokesFile == null && it.slabs.isEmpty() && it.looks.isEmpty() }) {
            "Selected recorded metadata needs its existing physical sources"
        }
        val shared = meta.sharedCelId ?: meta.cels.singleOrNull()?.id
            ?: throw IllegalArgumentException("The selected document has no canonical shared cel")
        require(owner.sharedCel == shared && owner.cels.keys == meta.cels.map { it.id }.toSet() &&
            owner.cels[shared] === owner.tiles) { "Native shared/frame stores do not match the document" }
        require(owner.celFloats.keys.all { it != shared && it in owner.cels }) {
            "Selected payload metadata names a noncanonical frame cel"
        }
        val plan = checkNotNull(owner.plan) { "The selected paint owner has no physical region plan" }
        val expectedPlan = RegionDocumentOps.paintPlan(document, ownerId)
        require(plan.shared == expectedPlan.shared && plan.frames == expectedPlan.frames) {
            "The selected physical plan does not match saved document frames"
        }
        val physical = LinkedHashMap<Pair<String, String?>, NativeBaseTransferProof.Physical>()
        physical[ownerId to null] = NativeBaseTransferProof.Physical(owner, owner.ownershipIdentity, plan, owner.tiles, owner.cels[shared])
        for (cel in meta.cels) if (cel.id != shared) {
            val store = owner.cels.getValue(cel.id)
            require(physical.values.none { it.store === store }) { "Distinct physical frame cels share a store" }
            physical[ownerId to cel.id] = NativeBaseTransferProof.Physical(owner, owner.ownershipIdentity, plan, store)
        }
        return physical
    }

    /** Allocation occurrences and non-base protections, never subtraction from cold-upload protection. */
    private fun plainPromotionOwnershipOccurrences(cursor: UndoLog.Cursor<Int>): List<NativeBaseTransferProof.Occurrence> {
        val result = ArrayList<NativeBaseTransferProof.Occurrence>()
        val visited = IdentityHashMap<Layer, Boolean>()
        fun nonbase(texture: Int) { if (texture != 0) result.add(NativeBaseTransferProof.Occurrence(texture, null)) }
        fun include(owner: Layer, mask: Boolean = false) {
            require(visited.put(owner, true) == null) { "Native paint/mask ownership contains a repeated owner" }
            fun base(cel: String?, store: Map<Long, Int>) = store.forEach { (key, texture) ->
                if (texture != 0) result.add(NativeBaseTransferProof.Occurrence(texture,
                    if (mask) null else NativeBaseTransferProof.Slot(owner.id to cel, key)))
            }
            base(null, owner.tiles)
            val meta = boardDocument?.layers?.singleOrNull { it.id == owner.id }
            val shared = meta?.let { it.sharedCelId ?: it.cels.singleOrNull()?.id }
            for ((cel, store) in owner.cels) {
                // Deduplicate ONLY the real document shared alias of this same canonical map.
                if (!mask && cel == shared && cel == owner.sharedCel && store === owner.tiles) continue
                base(cel, store)
            }
            owner.projected.values.forEach(::nonbase)
            owner.planes().forEach { (_, stores) -> stores.values.forEach { it.values.forEach(::nonbase) } }
            validatePlainPromotionProjection(owner)
            owner.mask?.let { include(it, true) }
        }
        layers.values.forEach { include(it) }
        // Agreements are borrowed references to exact CURRENT look endpoints, not allocations.
        for ((at, texture) in agreedLook) {
            val owner = layers[at.first] ?: throw IllegalArgumentException("A media agreement has no paint owner")
            require(at.second == null || (at.second != owner.sharedCel && at.second in owner.cels)) {
                "A media agreement needs a canonical physical cel"
            }
            val pixels = if (at.second == null) owner.tiles else owner.cels.getValue(at.second!!)
            val stores = if (at.second == null) owner.floats else owner.celFloats[at.second]
            require(stores?.values?.any { at.third in it } == true && texture == (pixels[at.third] ?: NO_LOOK)) {
                "A media agreement no longer borrows its current physical look"
            }
        }
        strokeTiles.values.forEach(::nonbase)
        stampColors.heldTextureHandles().forEach(::nonbase)
        sampledMasks.heldTextureHandles().forEach(::nonbase)
        dualMasks.heldTextureHandles().forEach(::nonbase)
        mediaStroke?.forEach { change -> change.before?.let(::nonbase); change.after?.let(::nonbase) }
        cursor.undoSteps.forEach { step ->
            step.changes.forEach { it.before?.let(::nonbase) }; step.slabs.forEach { it.before?.texture?.let(::nonbase) }
        }
        cursor.redoSteps.forEach { step ->
            step.changes.forEach { it.after?.let(::nonbase) }; step.slabs.forEach { it.after?.texture?.let(::nonbase) }
        }
        recordedScene?.let { scene ->
            val state = scene.snapshotState()
            state.units.values.forEach { it.unit.tiles.values.forEach(::nonbase) }
            state.looks.values.forEach { it.values.forEach(::nonbase) }
            state.planes.values.forEach { cel -> cel.slabs.values.forEach { stack -> stack.forEach { nonbase(it.value.texture) } } }
        }
        freeLayerTex.forEach(::nonbase); freeStrokeTex.forEach(::nonbase)
        freeSmudgeTex.forEach(::nonbase); freeFloatTex.forEach(::nonbase)
        listOf(clearTex, whiteTex, thumbTex, tuftPaperTex, compositor.target, compositor.backdrop,
            boardCompositor.target, boardCompositor.backdrop).forEach(::nonbase)
        listOfNotNull(lookTexture, surfaceTexture, fluidTexture).forEach(::nonbase)
        // Frozen stamp bindings are additional protected non-base references, not transfer aliases.
        nonbase(look.tipGrainTex); nonbase(look.paperGrainTex); look.fluidTexture?.let(::nonbase)
        grains.heldTextureHandles().forEach(::nonbase)
        boardPreview.heldTextureHandles().forEach(::nonbase)
        paperBackground.heldTextureHandles().forEach(::nonbase)
        wcPass?.heldTextureHandles()?.forEach(::nonbase)
        wcLineRenderer?.heldTextureHandles()?.forEach(::nonbase)
        return result
    }

    /** Validate a borrowed display index without calling visibleTiles/projectedTiles or GL. */
    private fun validatePlainPromotionProjection(owner: Layer) {
        val visible = owner.visibleProjection ?: return
        val plan = owner.plan
        if (plan == null || plan.frames.isEmpty()) {
            require(visible == owner.tiles && visible.values.all { it != 0 }) {
                "A plain display index no longer borrows its nonzero native sources"
            }
            return
        }
        val keys = LinkedHashSet(owner.tiles.keys)
        plan.frames.forEach { keys.addAll(owner.cels[it.celId]?.keys.orEmpty()) }
        val expected = LinkedHashMap<Long, Int>()
        for (key in keys) {
            val slices = plan.tileSlices(key)
            if (slices.size == 1) {
                owner.cels[slices.single().plane.celId]?.get(key)?.let { expected[key] = it }
            } else if (slices.any { owner.cels[it.plane.celId]?.containsKey(key) == true }) {
                expected[key] = owner.projected[key]
                    ?: throw IllegalArgumentException("A sliced display index has no owned projection")
            }
        }
        require(visible == expected && visible.values.all { it != 0 }) {
            "A display index borrows an unproven source/slice or stale projection"
        }
    }

    /** Concrete paper/clipping renderer shared by eager replay and no-replay cold adoption. */
    private fun recordedRenderer(planes: Map<Pair<String, String?>, RecordedCel<Int>>,
                                 transfer: NativeBaseTransferProof? = null,
                                 capturedWorkingTileBudgetBytes: Long? = null): RecordedScene.Renderer<Int> {
        if (capturedWorkingTileBudgetBytes == null)
            planes.values.forEach { cc.joycreator.joybrush.core.stroke.CapturedStrokeRules.requireOrdinary(it.records) }
        check(ready) { "The drawing context is not ready for recorded cels" }
        check(recordedScene == null) { "Release the previous recorded scene before opening another" }
        val capturedDocument = boardDocument
        val capturedPaper = documentPaper
        val capturedResolvedPaper = resolvedPaper
        val capturedPhysicalEpoch = physicalContextEpoch
        val capturedDocumentJson = capturedDocument?.let(DocJson::encode)
        require(planes.keys.all { (id, cel) ->
            layers[id]?.let { layer -> !layer.isMask &&
                (cel == null || (cel in layer.cels && planeOf(layer, cel) == cel)) } == true
        }) { "Recorded cels must address existing canonical physical paint planes" }
        val physicalOwners = planes.keys.associateWith { plane ->
            val layer = layers.getValue(plane.first)
            Triple(layer.ownershipIdentity, layer.plan, planeTiles(layer, plane.second))
        }
        fun clips(plane: Pair<String, String?>, key: Long): List<RegionTileRect>? {
            val layer = layers.getValue(plane.first)
            return layer.plan?.tileSlices(key)?.filter { planeOf(layer, it.plane.celId) == plane.second }?.map { it.rect }
        }
        fun protectedOutputs(extra: Collection<Int> = emptyList()): Set<Int> = activeTextureOwners() + extra +
            (publishedPaint?.recorded?.planes ?: planes).values.flatMap { cel ->
                cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
            }
        fun validateOutputs(outputs: Collection<Int>, extra: Collection<Int> = emptyList()) {
            val owned = protectedOutputs(extra)
            require(outputs.all { it != 0 && it !in floatNames && it !in owned } && outputs.distinct().size == outputs.size) {
                "Recorded rendering must return distinct fresh RGBA8 outputs outside current owners"
            }
            check(physicalContextEpoch == capturedPhysicalEpoch && !forgettingGraphicsContext)
        }
        fun discardFresh(outputs: Collection<Int>, extra: Collection<Int> = emptyList()) {
            val owned = protectedOutputs(extra)
            for (texture in outputs.distinct()) {
                if (physicalContextEpoch != capturedPhysicalEpoch || forgettingGraphicsContext) break
                if (texture != 0 && texture !in owned) recycleLayerTex(texture)
            }
        }
        fun stagedBeforeCallback(): Set<Int> {
            check(ready && physicalContextEpoch == capturedPhysicalEpoch && !forgettingGraphicsContext) {
                "Recorded output accounting needs its current physical context"
            }
            return recordedWorkingTiles.snapshot(capturedPhysicalEpoch).keys
        }
        fun registerReturned(outputs: Collection<Int>) {
            check(ready && physicalContextEpoch == capturedPhysicalEpoch && !forgettingGraphicsContext)
            // prepareRecordedLine tracks direct callers too; ordinary line callbacks adopt
            // that same batch. Fresh look/copy outputs have not yet entered the ledger.
            val tracked = recordedWorkingTiles.snapshot(capturedPhysicalEpoch)
            recordedWorkingTiles.register(capturedPhysicalEpoch, outputs.filter { it !in tracked }, size.toLong() * size * 4)
        }
        fun discardAfterFailure(failure: Throwable, outputs: Collection<Int>, protected: Collection<Int>) {
            try { discardFresh(outputs, protected) }
            catch (secondary: Throwable) {
                if (secondary !== failure) try { failure.addSuppressed(secondary) } catch (_: Throwable) { }
            }
        }
        fun admitPeak(bytes: Long) {
            capturedWorkingTileBudgetBytes?.let { budget ->
                recordedWorkingTiles.admit(capturedPhysicalEpoch, recordedWorkingTileBytes(planes), bytes, budget)
            }
        }
        val renderer = object : RecordedScene.Renderer<Int> {
            override fun contextCurrent(): Boolean = ready && physicalContextEpoch == capturedPhysicalEpoch &&
                !forgettingGraphicsContext && boardDocument === capturedDocument &&
                boardDocument?.let(DocJson::encode) == capturedDocumentJson &&
                documentPaper == capturedPaper && resolvedPaper == capturedResolvedPaper &&
                framePreviews.isEmpty() && tileBoardId == null && if (transfer != null) {
                    try { transfer.contextCurrent(publishedPaint,
                        NativeBaseTransferProof.Context(boardDocument, documentPaper, resolvedPaper, graphicsEpoch, physicalContextEpoch),
                        plainPromotionPhysical(planes.keys.first().first)) }
                    catch (_: IllegalArgumentException) { false }
                    catch (_: IllegalStateException) { false }
                } else physicalOwners.all { (plane, captured) ->
                    val (identity, plan, store) = captured
                    layers[plane.first]?.let { owner -> owner.ownershipIdentity === identity && owner.plan == plan &&
                        (if (plane.second == null) owner.tiles else owner.cels[plane.second]) === store } == true
                }

            override fun line(address: LineAddress, record: StrokeRecord, preset: BrushPreset): RecordedScene.Unit<Int> =
                line(address, record, preset, publishedBrushPngs(record.brushId))

            override fun line(address: LineAddress, record: StrokeRecord, preset: BrushPreset,
                pngs: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?): RecordedScene.Unit<Int> {
                check(contextCurrent()) { "Recorded renderer context changed before line replay" }
                // This callback receives the CANDIDATE scene's immutable resources, including
                // newly frozen images that have not been published into the old root.
                val tips = resolveRecordedTips(preset, pngs, record.seed)
                val priorStaged = stagedBeforeCallback()
                var admittedKeys: Set<Long>? = null
                val rendered = if (record.capturedPhysicalSource == null) {
                    var admittedReplay: InkReplay.Replayed? = null
                    if (capturedWorkingTileBudgetBytes != null && FillLine.isFill(preset)) {
                        // DRG-c: a fill has no dabs to admit; its tiles are its shape's.
                        val keys = FillLine.sources(record, preset).keys
                        admittedKeys = keys
                        admitPeak(RecordedWorkingTilePlan.replay(keys.size, tileSize = size))
                    } else if (capturedWorkingTileBudgetBytes != null) {
                        val footprint = RecordedReplayTilePlan.Accumulator(replayTileLimit(capturedWorkingTileBudgetBytes), size)
                        admittedReplay = InkReplay.replayAdmitted(record, preset, tips.sampled, tips.dual, footprint::add)
                        val keys = footprint.snapshot()
                        admittedKeys = keys
                        admitPeak(RecordedWorkingTilePlan.replay(keys.size, tileSize = size))
                    }
                    prepareRecordedLine(address.layerId, record, preset, admittedReplay, tips)
                } else {
                    checkNotNull(capturedWorkingTileBudgetBytes) { "Captured source replay needs explicit admission" }
                    val lease = capturedRecipeLease(address.layerId, record, preset, planes, capturedWorkingTileBudgetBytes, tips)
                    var placed: RecordedLineUnit? = null
                    try {
                        val result = copyCapturedRecipe(lease, CapturedCopyMetrics())
                        placed = result
                        discardRecordedLine(lease.unit)
                        result
                    } catch (failure: Throwable) {
                        // Includes failure while retiring the canonical replay after a copy.
                        try {
                            placed?.let { discardFresh(it.tiles.values, priorStaged) }
                            discardFresh(lease.unit.tiles.values, priorStaged)
                        } catch (cleanup: Throwable) {
                            if (cleanup !== failure) try { failure.addSuppressed(cleanup) } catch (_: Throwable) { }
                        }
                        throw failure
                    }
                }
                try {
                    admittedKeys?.let { require(rendered.tiles.keys == it) { "Ordinary replay escaped its admitted tile keys" } }
                    validateOutputs(rendered.tiles.values, priorStaged)
                    val plane = address.layerId to address.celId
                    // Captured allocation keys, including transparent keys, are source identity.
                    // Today's physical clipping belongs to look/bake, never this historical unit.
                    val kept = if (record.capturedPhysicalSource != null) rendered.tiles else
                        rendered.tiles.filterKeys { key -> clips(plane, key)?.isNotEmpty() != false }
                    val unit = RecordedScene.Unit(rendered.op, kept)
                    discardFresh(rendered.tiles.filterKeys { it !in kept }.values, priorStaged)
                    // Final registration is atomic and is the last fallible operation before
                    // handoff. Cleanup protects prior staged owners, never this batch itself.
                    registerReturned(unit.tiles.values)
                    return unit
                } catch (failure: Throwable) {
                    discardAfterFailure(failure, rendered.tiles.values, priorStaged)
                    throw failure
                }
            }

            override fun copyForBake(address: LineAddress,
                                     unit: RecordedScene.Unit<Int>): RecordedScene.Unit<Int> {
                check(contextCurrent()) { "Recorded renderer context changed before source copy" }
                val priorStaged = stagedBeforeCallback() + unit.tiles.values
                val copied = linkedMapOf<Long, Int>()
                try {
                    admitPeak(RecordedWorkingTilePlan.compose(unit.tiles.size, size))
                    val plane = address.layerId to address.celId
                    for ((key, texture) in unit.tiles) {
                        // Copy the canonical source after pooling, then clip to its physical cel.
                        // The source already includes opacity; preserve its original operator on
                        // the slab instead of applying it while copying or baking the final look.
                        copied[key] = checkNotNull(composeRecordedTile(listOf(
                            OrderedRecordedUnit(0, texture, "normal", clips(plane, key)))))
                    }
                    validateOutputs(copied.values, priorStaged)
                    val result = RecordedScene.Unit(unit.op, copied)
                    registerReturned(result.tiles.values)
                    return result
                } catch (failure: Throwable) {
                    discardAfterFailure(failure, copied.values, priorStaged)
                    throw failure
                }
            }

            override fun look(plane: Pair<String, String?>, key: Long,
                              sources: List<RecordedScene.Source<Int>>): Int? {
                check(contextCurrent()) { "Recorded renderer context changed before composition" }
                val priorStaged = stagedBeforeCallback() + sources.map { it.texture }
                admitPeak(RecordedWorkingTilePlan.compose(if (sources.isEmpty()) 0 else 1, size))
                val made = composeRecordedTile(sources.map { OrderedRecordedUnit(it.seq, it.texture, it.op, clips(plane, key)) })
                    ?: return null
                try {
                    validateOutputs(listOf(made), priorStaged)
                    registerReturned(listOf(made))
                    return made
                } catch (failure: Throwable) {
                    // Include cleanup-holder allocation in the guard: registration can fail
                    // from allocation pressure, and cleanup must preserve that first failure.
                    try { discardFresh(listOf(made), priorStaged) }
                    catch (secondary: Throwable) {
                        if (secondary !== failure) try { failure.addSuppressed(secondary) } catch (_: Throwable) { }
                    }
                    throw failure
                }
            }

            override fun release(texture: Int) {
                // A retained old Scene/renderer cannot remove a reused replacement-context tag.
                if (ready && physicalContextEpoch == capturedPhysicalEpoch && !forgettingGraphicsContext)
                    recycleLayerTex(texture)
            }
        }
        if (capturedWorkingTileBudgetBytes == null) return renderer
        return object : RecordedScene.CapturedSourceRenderer<Int>, RecordedScene.Renderer<Int> by renderer {
            override fun admitCapturedSource(address: LineAddress, record: StrokeRecord, preset: BrushPreset): Boolean =
                admitCapturedSource(address, record, preset, publishedBrushPngs(record.brushId))

            override fun admitCapturedSource(address: LineAddress, record: StrokeRecord, preset: BrushPreset,
                pngs: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?): Boolean {
                if (!renderer.contextCurrent() || (address.layerId to address.celId) !in planes) return false
                // Resource admission belongs to the actual replay footprint, not a diagnostic
                // sample/path cap. CPU preflight never paints or changes ownership/history.
                return record.capturedPhysicalSource != null &&
                    cc.joycreator.joybrush.core.stroke.CapturedStrokeRules.problems(record).isEmpty() &&
                    record.brushId == preset.id && BrushValidate.validate(preset).isEmpty() &&
                    preset.blend == "normal" && preset.line == null &&
                    (preset.engine == ENGINE_WATERCOLOUR || (preset.engine == "stamp" &&
                        (preset.tip.source == "procedural" || (preset.tip.sampled != null && pngs != null)))) &&
                    (cc.joycreator.joybrush.core.brush.BrushAssetPaths.required(preset).isEmpty() || pngs != null)
            }
        }
    }

    /** Engine-owned lifecycle; also used by no-GL context-loss regression fixtures. */
    internal fun registerRecordedScene(scene: RecordedScene<Int>) {
        requireLocalPaint()
        check(recordedScene == null) { "A recorded scene is already registered" }
        recordedScene = scene
    }

    internal fun releaseRecordedScene() {
        check(publishedPaint == null) { "Reset the complete artwork before releasing its bound recorded scene" }
        val scene = recordedScene ?: return
        recordedScene = null
        scene.close()
    }

    /** One source at its original sequence; null clips means full tile, empty clips means no contribution. */
    internal class OrderedRecordedUnit(val seq: Long, val texture: Int, val op: String,
                                      val clips: List<RegionTileRect>? = null,
                                      /** The only part of the tile [texture] paints (clear everywhere else); null = anywhere. */
                                      val area: RegionTileRect? = null)

    /**
     * Stage a look from already-rendered source units. RGBA32F ping/pong avoids rounding after each item.
     * Source textures are borrowed; the caller owns the returned RGBA8 look. No layer/history mutation occurs.
     */
    internal fun composeRecordedTile(items: List<OrderedRecordedUnit>): Int? {
        recordedCompositionCalls++
        if (items.isEmpty()) return null
        val physical = physicalContextEpoch
        fun current() = ready && !forgettingGraphicsContext && physicalContextEpoch == physical
        check(current()) { "Recorded composition needs its current physical context" }
        check(!strokeInProgress && !wcFading) { "Finish the current stroke before composing recorded content" }
        val operators = mapOf("normal" to 0, "erase" to 1, "behind" to 2, "multiply" to 3, "screen" to 4)
        require(items.all { it.seq >= 0 && it.texture != 0 && it.op in operators }) { "This recorded tile has an unsupported source" }
        require(items.zipWithNext().all { (a, b) -> a.seq < b.seq }) { "Recorded sources must retain strict sequence order" }
        // Pool names may become fresh output, but actual sources and earlier staged outputs stay
        // borrowed. Capture before this attempt registers anything, so it cannot protect itself.
        val borrowed = borrowedNow(physical, items.map { it.texture } + recordedPendingTileBytes.keys +
            (publishedPaint?.recorded?.planes ?: recordedScene?.planes).orEmpty().values.flatMap { cel ->
                cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
            })
        val program = recordedComposeProg ?: GlProgram(shaders.source("jb_tile.vert"),
            shaders.source("jb_recorded_compose.frag"), "recorded composition").also {
                check(current()) { "Recorded composition context changed during program preparation" }
                recordedComposeProg = it
            }
        // glGen writes directly into primitive rollback ledgers before storage can fail.
        val scratch = IntArray(2)
        val outputName = IntArray(1)
        val deleteName = IntArray(1)
        var succeeded = false
        var firstFailure: Throwable? = null
        fun allocate(texture: Int, internal: Int, type: Int, filter: Int) {
            check(current()) { "Recorded composition context changed during allocation" }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, size, size, 0, GLES30.GL_RGBA, type, null)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, filter)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, filter)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Recorded composition texture allocation failed" }
        }
        fun attachChecked(texture: Int) {
            check(current()) { "Recorded composition lost its physical context" }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            attach(texture)
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                "This GPU cannot render recorded content at the required precision"
            }
        }
        fun draw(destination: Int, source: Int, target: Int, op: Int, clips: List<RegionTileRect>?) {
            check(target != destination && target != source) { "Recorded composition cannot sample its render target" }
            attachChecked(target)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, destination)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, source)
            GLES30.glUniform1i(program.loc("u_operator"), op)
            if (clips == null) {
                GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            } else {
                GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                for (rect in clips) {
                    GLES30.glScissor(rect.x, rect.y, rect.w, rect.h)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                }
            }
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Recorded composition failed" }
        }
        try {
            check(current())
            // Engine scratch contract: establish upload state; arbitrary caller restoration is
            // not promised by this kernel. Image storage must never read a caller's unpack PBO.
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ROW_LENGTH, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_ROWS, 0)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_SKIP_PIXELS, 0)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glGenTextures(scratch.size, scratch, 0)
            val scratchClean = scratch.all { it != 0 && it !in borrowed } && scratch[0] != scratch[1]
            // DRG-e alias (Note 9 queue 89): which name, which condition, and who holds it now, said before the refusal.
            if (!scratchClean) cc.joycreator.joybrush.androidkit.diag.TileIncidents.e(recordedCompositionAliasReport(
                scratch.map { Triple("scratch", it, "glGen") }, borrowed, items))
            check(scratchClean) { "Recorded composition scratch aliases a borrowed owner" }
            for (texture in scratch) {
                // Float filtering is optional on ES; every lookup here addresses one exact texel.
                allocate(texture, GLES30.GL_RGBA32F, GLES30.GL_FLOAT, GLES30.GL_NEAREST)
                attachChecked(texture)
                GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            }
            program.use()
            GLES30.glUniform1i(program.loc("u_destination"), 0)
            GLES30.glUniform1i(program.loc("u_source"), 1)
            GLES30.glUniform1f(program.loc("u_tileSize"), size.toFloat())
            GLES30.glUniform2f(program.loc("u_tileOrigin"), 0f, 0f)
            GLES30.glUniformMatrix3fv(program.loc("u_docToClip"), 1, false, tileToClip(0f, 0f), 0)
            GLES30.glBindVertexArray(tileVao)
            var front = scratch[0]
            var back = scratch[1]
            // Small lines that do not touch each other go in one pass, each drawn on its own part of the tile, and that part
            // is copied back. The same pixels (nothing a line does reaches past its part), and a tile crossed by a hundred
            // ticks is not drawn over in full a hundred times (12-23).
            for (step in LineTileClip.passes(items.map { it.area }, size)) {
                val item = items[step[0]]
                if (LineTileClip.small(item.area, size)) {
                    val parts = step.map { i -> items[i] to LineTileClip.within(checkNotNull(items[i].area), items[i].clips) }
                    for ((one, part) in parts) if (part.isNotEmpty()) draw(front, one.texture, back, operators.getValue(one.op), part)
                    val all = parts.flatMap { it.second }
                    if (all.isNotEmpty()) draw(clearTex, back, front, 0, all)
                    continue
                }
                if (item.clips != null) draw(clearTex, front, back, 0, null)
                draw(front, item.texture, back, operators.getValue(item.op), item.clips)
                val previous = front; front = back; back = previous
            }
            val pooled = freeLayerTex.removeLastOrNull()
            if (pooled != null) outputName[0] = pooled else GLES30.glGenTextures(1, outputName, 0)
            val output = outputName[0]
            val outputClean = output != 0 && output !in borrowed && output !in scratch && output !in floatNames
            if (!outputClean) cc.joycreator.joybrush.androidkit.diag.TileIncidents.e(recordedCompositionAliasReport(
                listOf(Triple("output", output, if (pooled != null) "pool" else "glGen")) +
                    scratch.filter { it == output }.map { Triple("scratch", it, "glGen") }, borrowed, items))
            check(outputClean) { "Recorded composition output aliases a borrowed owner or scratch" }
            if (pooled == null) allocate(output, GLES30.GL_RGBA8, GLES30.GL_UNSIGNED_BYTE, GLES30.GL_LINEAR)
            draw(clearTex, front, output, 0, null)
            check(current()) { "Recorded composition context changed before handoff" }
            recordedWorkingTiles.register(physical, listOf(output), size.toLong() * size * 4)
            succeeded = true
            return output
        } catch (failure: Throwable) {
            firstFailure = failure
            throw failure
        } finally {
            var cleanupFailure: Throwable? = null
            fun cleanup(action: () -> Unit) {
                if (!current()) return
                try { action() } catch (failure: Throwable) {
                    val original = firstFailure ?: cleanupFailure
                    if (original == null) cleanupFailure = failure
                    else if (failure !== original) try { original.addSuppressed(failure) } catch (_: Throwable) { }
                }
            }
            for (index in scratch.indices) {
                val texture = scratch[index]
                if (texture != 0 && texture !in borrowed && (index == 0 || texture != scratch[0])) cleanup {
                    deleteName[0] = texture
                    GLES30.glDeleteTextures(1, deleteName, 0)
                }
            }
            cleanup { GLES30.glDisable(GLES30.GL_SCISSOR_TEST) }
            cleanup { GLES30.glBindVertexArray(0) }
            cleanup { GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0) }
            if (succeeded && !current() && cleanupFailure == null)
                cleanupFailure = IllegalStateException("Recorded composition context changed during final cleanup")
            val output = outputName[0]
            if ((!succeeded || cleanupFailure != null) && output != 0 && output !in borrowed && output !in scratch) cleanup {
                deleteName[0] = output
                GLES30.glDeleteTextures(1, deleteName, 0)
                recordedWorkingTiles.forget(physical, output)
            }
            if (firstFailure == null) cleanupFailure?.let { throw it }
        }
    }

    /** Starts a stroke. [argb] is the brush colour (alpha ignored — [opacity] is the stroke's opacity). */
    fun beginStroke(layerId: String, argb: Int, opacity: Float, accumulate: Accumulate,
                    blend: StrokeBlend, tip: TipShape,
                    grain: GrainMath.StrokeGrain = GrainMath.StrokeGrain(GrainMath.GrainUniforms.OFF, GrainMath.GrainUniforms.OFF),
                    smudge: SmudgeParams? = null, tuft: TuftShading? = null,
                    watercolour: WatercolourSpec? = null, watercolourSeed: Long = 0L,
                    liquify: LiquifyParams? = null) {
        settleLift()
        requireLocalPaint()
        beforeLayerWrite?.invoke(layerId)
        beginStrokeBuffer(layerId, argb, opacity, accumulate, blend, tip, grain, smudge, tuft, watercolour, watercolourSeed, liquify = liquify)
        strokeClip = paintClip?.takeUnless { it.isEmpty }
    }

    /**
     * SEL-c (H4, JB-5.20e D12): the paint selection the NEXT brush strokes paint inside (document space), or null. The
     * canvas sets it at pen-down (only when the pen lands inside the selection); [beginStroke] takes it for that stroke,
     * and the commit and the live preview keep the layer as it was outside it (a soft edge is a soft clip). GL thread.
     */
    var paintClip: cc.joycreator.joybrush.core.select.SelectionMask? = null
    private var strokeClip: cc.joycreator.joybrush.core.select.SelectionMask? = null
    private val clipTextures = HashMap<Long, Int>()   // 0 = the tile is outside the selection (clearTex is bound)

    /** True while the stroke being painted is kept inside a selection (benches and the canvas read it). GL thread. */
    val strokeClipped: Boolean get() = strokeClip != null

    /** The selection's coverage on tile [key] as a texture for jb_commit's u_select; white when no clip. GL thread. */
    private fun clipTexFor(key: Long): Int {
        val clip = strokeClip ?: return whiteTex
        clipTextures[key]?.let { return if (it == 0) clearTex else it }
        val bytes = clip.tile(key)
        if (bytes == null) { clipTextures[key] = 0; return clearTex }
        return uploadCoverage(bytes).also { clipTextures[key] = it }
    }

    /** A selection tile's coverage (R8, row 0 = the tile's top row) as a texture. GL thread. */
    private fun uploadCoverage(bytes: ByteArray): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val pixels = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        pixels.put(bytes).rewind()
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, size, size, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, pixels)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return ids[0]
    }

    private fun releaseStrokeClip() {
        val names = clipTextures.values.filter { it != 0 }.toIntArray()
        if (names.isNotEmpty()) GLES30.glDeleteTextures(names.size, names, 0)
        clipTextures.clear()
        strokeClip = null
    }

    // ── SEL-d "Dim the rest" (JB-5.20e D17 / G7) ─────
    // While a selection is up, everything on screen outside it fades toward the paper. Display only (jb_dim.frag): drawn on
    // the screen after the finished picture and before the lift overlay, never into a layer, an export or a thumbnail.
    // A paint selection keeps its own region ([dimKeep], moved with the live drag); lifted lines are drawn on top of it.

    /** How far the rest fades toward the paper (0 = off; the Select tool uses 0.66). GL thread. */
    var dimAlpha: Float = 0f

    /** The paint selection the dim leaves alone (document space), or null (lines, or no selection). GL thread. */
    var dimKeep: cc.joycreator.joybrush.core.select.SelectionMask? = null
        set(value) { if (value !== field) { field = value; dropDimKeepTex(); keepPlace.regionTold() } }
    private val keepPlace = KeepPlace()

    private var dimProg: GlProgram? = null
    private var dimKeepTex = 0
    private var dimKeepRect: RectPx? = null   // what dimKeepTex covers, document px
    private var dimKeepStep = 1               // document px per texel (big selections are sampled)

    private fun dropDimKeepTex() {
        if (dimKeepTex != 0) GLES30.glDeleteTextures(1, intArrayOf(dimKeepTex), 0)
        dimKeepTex = 0; dimKeepRect = null; dimKeepStep = 1
    }

    /** [dimKeep] as one R8 texture over its bounds (at most [DimMath.KEEP_MAX] texels a side). GL thread. */
    private fun dimKeepTexture(): Int {
        if (dimKeepTex != 0) return dimKeepTex
        val keep = dimKeep ?: return 0
        val b = keep.bounds() ?: return 0
        val step = maxOf(1, (maxOf(b.w, b.h) + DimMath.KEEP_MAX - 1) / DimMath.KEEP_MAX)
        val tw = (b.w + step - 1) / step; val th = (b.h + step - 1) / step
        val bytes = ByteArray(tw * th)
        val tiles = HashMap<Long, ByteArray?>()
        for (y in 0 until th) {
            val dy = b.y + y * step
            for (x in 0 until tw) {
                val dx = b.x + x * step
                val key = Tiles.key(Math.floorDiv(dx, size), Math.floorDiv(dy, size))
                val t = tiles.getOrPut(key) { keep.tile(key) } ?: continue
                bytes[y * tw + x] = t[Math.floorMod(dy, size) * size + Math.floorMod(dx, size)]
            }
        }
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val pixels = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        pixels.put(bytes).rewind()
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, tw, th, 0, GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, pixels)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        dimKeepTex = ids[0]; dimKeepRect = b; dimKeepStep = step
        return dimKeepTex
    }

    /**
     * Fades the screen outside the selection toward [paperArgb] (see [dimAlpha]). On the screen only ([targetFbo] 0), and
     * only while there is something to keep: a paint selection ([dimKeep]) or lifted lines (drawn after this, on top).
     */
    private fun drawDim(w: Int, h: Int, docToClip: FloatArray, paperArgb: Int, targetFbo: Int) {
        if (targetFbo != 0 || dimAlpha <= 0f) return
        val keepTex = if (dimKeep != null) dimKeepTexture() else 0
        val linesLifted = lift?.lifted?.isNotEmpty() == true
        if (keepTex == 0 && !linesLifted) return
        val clipToDoc = DimMath.invert3(docToClip) ?: return
        val docRect = DimMath.visibleDoc(clipToDoc)
        val tx0 = Math.floorDiv(kotlin.math.floor(docRect[0]).toInt(), size); val tx1 = Math.floorDiv(kotlin.math.ceil(docRect[2]).toInt(), size)
        val ty0 = Math.floorDiv(kotlin.math.floor(docRect[1]).toInt(), size); val ty1 = Math.floorDiv(kotlin.math.ceil(docRect[3]).toInt(), size)
        if ((tx1 - tx0 + 1).toLong() * (ty1 - ty0 + 1) > DimMath.MAX_TILES) return
        // document -> keep uv, through the inverse of what the paint moved since its region was told (they move together)
        val docToKeep = dimKeepRect?.let { r -> DimMath.docToKeep(r.x, r.y, r.w, r.h, keepPlace.since()) }
        val prog = dimProg ?: GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_dim.frag"), "dim the rest").also { dimProg = it }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindVertexArray(tileVao)
        prog.use()
        GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
        GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, docToClip, 0)
        GLES30.glUniform1f(prog.loc("u_alpha"), dimAlpha.coerceIn(0f, 1f))
        // the drawing's own paper (the argument is only the fallback when no paper is loaded: Fold run 119 faded to black)
        val paper = loadedPaper?.paper?.baseArgb ?: paperArgb
        GLES30.glUniform3f(prog.loc("u_paper"), ((paper shr 16) and 0xFF) / 255f, ((paper shr 8) and 0xFF) / 255f, (paper and 0xFF) / 255f)
        GLES30.glUniform1i(prog.loc("u_hasKeep"), if (keepTex != 0 && docToKeep != null) 1 else 0)
        GLES30.glUniform1i(prog.loc("u_keep"), 0)
        GLES30.glUniformMatrix3fv(prog.loc("u_docToKeep"), 1, false, docToKeep ?: DimMath.IDENTITY, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (keepTex != 0) keepTex else clearTex)
        for (ty in ty0..ty1) for (tx in tx0..tx1) {
            GLES30.glUniform2f(prog.loc("u_tileOrigin"), (tx * size).toFloat(), (ty * size).toFloat())
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        GLES30.glBindVertexArray(0)
    }

    /** Scratch replay shares dab setup, but cannot enter any public pixel/history commit route. */
    private fun beginStrokeBuffer(layerId: String, argb: Int, opacity: Float, accumulate: Accumulate,
                                  blend: StrokeBlend, tip: TipShape,
                                  grain: GrainMath.StrokeGrain,
                                  smudge: SmudgeParams? = null, tuft: TuftShading? = null,
                                  watercolour: WatercolourSpec? = null, watercolourSeed: Long = 0L,
                                  watercolourWashFrame: cc.joycreator.joybrush.core.stroke.StrokeWashFrame? = null,
                                  startWatercolourPass: Boolean = true,
                                  liquify: LiquifyParams? = null) {
        check(!resettingJointPaint && !forgettingGraphicsContext) { "Finish graphics retirement before preparing stroke buffers" }
        require((tip.sampled == null && tip.dual == null) || (smudge == null && tuft == null && watercolour == null)) {
            "Sampled and dual tips require the ordinary stamp path"
        }
        settleWatercolourFade()
        cancelStroke()
        tilePreviewRect=null
        if(clipMovePreview != null) setClipMovePreview(null,null)
        // A tween in-between replays into scratch while the clip plays: it must not stop playback, which frees every kept
        // in-between (TWEEN-LIVE: each new in-between wiped the one before). The stroke plan is only read by a commit,
        // which a tween render never reaches.
        if (framePreviews.isNotEmpty() && !tweenReplay) setFramePreviews(emptyMap())
        strokeTravel.reset()
        strokePass = 0
        strokeLayer = storeOf(layerId) ?: error("no layer $layerId")
        strokePlan = strokeLayer?.plan
        strokeTileRect=tileBoardId?.let { TilePainting.board(requireNotNull(boardDocument),it).rect }
        strokeIsRgba = smudge != null || watercolour != null || liquify != null
        // EVD-h: a liquify stroke reads the layer as it stands at pen-down (as a smudge does) through its own warp fields.
        if (liquify != null) {
            check(canLiquify) { "This phone's graphics cannot liquify (no half-float render targets)" }
            require(strokeTileRect == null && smudge == null && watercolour == null && tuft == null) { "Liquify paints alone, off tile boards" }
            (liquifyPass ?: LiquifyPass(shaders, size).also { liquifyPass = it }).beginStroke()
        }
        this.liquify = liquify
        wcSpec = watercolour; wcPrepared = false; wcFading = false
        colR = ((argb shr 16) and 0xFF) / 255f
        colG = ((argb shr 8) and 0xFF) / 255f
        colB = (argb and 0xFF) / 255f
        this.opacity = opacity.coerceIn(0f, 1f)
        this.accumulate = accumulate
        this.blend = blend
        // A smudge reads the layer as it stands NOW (pen-down): the stroke buffer is not the layer until pen-up, so the
        // pixels it picks up from stay put for the whole stroke. Colours are decided on the GL thread, where a tile can be read.
        smudgeTexturePickup = smudge?.texturePickup?.coerceIn(0f, 1f) ?: 0f
        smudgePaint = smudge?.paint ?: false
        // On a Tile board the smudge reads the repeated picture: sample points wrap into the board (PeriodicTiles).
        smudgeTrail = if (smudge != null && nativeLines.hasItemsOnLayer(layerId)) cc.joycreator.joybrush.androidkit.lines.SmudgeTrail() else null
        this.smudge = if (smudge == null) null else SmudgeStroke(
            TileReader { tx, ty -> strokeRead(layerId, Tiles.key(tx, ty)) },
            SmudgeCarried(colR, colG, colB, 1f, smudge.pickup.coerceIn(0f, 1f), smudge.load.coerceIn(0f, 1f)),
            tip,
            strokeTileRect,
        )
        // Upload before grain bindings; failure/cancel never leaves an active atlas.
        try {
        sampledBinding = tip.sampled?.let { image ->
            sampledMasks.begin(image.set.atlas(sampledMasks.maxTextureSize))
        }
        dualBinding = tip.dual?.let(dualMasks::begin)
        // The stroke's look (tip, grain pictures, paper), resolved once per stroke: StampPass.lookFor.
        val p = loadedPaper?.paper
        val surface = p?.surface
        look = stamp.lookFor(tip, grain, p, tuft?.paperResponse, tuft?.paperPitchPx, strokeTileRect, fluidTexture,
            baseColor = cc.joycreator.joybrush.core.brush.ColorDab(colR, colG, colB),
            sampledSet = tip.sampled?.set, sampledBinding = sampledBinding, dualBinding = dualBinding)
        val tooth = if (tuft == null) null else if (p == null) grains.textureFor(tuft.paperAsset) else surfaceTexture
        tuftPaperTex = tooth ?: grains.placeholder
        this.tuft = tuft?.let {
            if(tooth == null) it.copy(paperPitchPx=0f) else if(p != null && surface != null)
                it.copy(paperAsset=surface.file,paperPitchPx=if(look.paperInfluence>0f)surface.texelPx*p.scale else 0f,tooth=it.tooth)
            else it
        }
        if (watercolour != null) this.accumulate = Accumulate.BUILD_UP
        if (watercolour != null && startWatercolourPass) {
            val frozenLook = look
            val frozenSurface = surfaceTexture ?: grains.placeholder
            val pass = wcPass ?: WatercolourPass(shaders, size).also { wcPass = it }
            wcWithin.clear(); wcWithinKnown = true
            try {
                pass.begin(watercolour, watercolourSeed, floatArrayOf(colR,colG,colB), surfaceTexture != null && surface != null,
                    strokePaperHandles(frozenLook) + frozenSurface) { program ->
                    stamp.setPaperSurfaceUniforms(GlUniformSink,program::loc,frozenLook)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D,frozenSurface)
                }
                pass.setWashFrame(watercolourWashFrame)
            } catch (e: Throwable) { cancelStroke(); throw e }
        }
        } catch (failure: Throwable) {
            try { cancelStroke() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
        liveStrokeIdentity = Any()
        liveSourceAdmissionTaken = false
    }

    /** The cap every dab of the active stroke should carry (see Accumulate). */
    fun capForStroke(): Float = if (accumulate == Accumulate.WASH) opacity else 1f

    /** Renders dabs into the stroke buffer. */
    // Bench only: the stroke's, the commit's and the display's sections are timed (glFinish brackets, MediaPhases) while
    // the bench records a frame, and are Systrace sections otherwise; nothing changes when neither is on.
    fun addDabs(dabs: List<Dab>) = mediaTrace("JB.paint.dabs") { addDabsInner(dabs) }
    private fun addDabsInner(dabs: List<Dab>) {
        if (strokeLayer == null || dabs.isEmpty()) return
        val colored = dabs.first().color != null
        require(dabs.all { (it.color != null) == colored }) { "A stamp batch cannot mix color formats" }
        require(!colored || (wcSpec == null && smudge == null)) { "Color moments require a stamp stroke" }
        stampColors.latch(colored)
        if (wcSpec != null) { addWatercolourDabs(dabs); return }
        liquify?.let { addLiquifyDabs(it, dabs); return }
        smudge?.let { smudgeTrail?.add(dabs); addSmudgeDabs(it, dabs); return }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        // New stroke tiles are made HERE, before the grain pictures are bound: making a texture binds it on
        // the active unit and ends by binding 0, which would silently unbind the tip picture on unit 0 for
        // the rest of the batch (a stroke crossing into a new tile lost its grain: review of JB-1.05c).
        val directed = dabs.map { dab ->
            strokeTravel.update(dab.x,dab.y)
            if (dab.travelKnown) dab else dab.copy(travelX=strokeTravel.x,travelY=strokeTravel.y,travelKnown=true)
        }
        val tile=strokeTileRect
        val buckets = mediaTrace("JB.paint.dabs.wrap") {
            if (tile == null) Tiles.bucket(directed, size) else TilePainting.bucketsOnBoard(tile, directed, size)
        }
        require(tile == null || (strokeTiles.keys + buckets.keys).toSet().size <= TilePainting.MAX_TILES) { "This tile stroke is too large" }
        for (key in buckets.keys) strokeTiles.getOrPut(key) { newStrokeTile() }
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        // Unibrush colour moments: made and cleared now, like the stroke tiles (before any grain is bound), also for a tile
        // stroke whose dabs wait for the frame's paint pass. Nothing for a brush without per-dab colour (not latched on).
        stampColors.prepare(buckets.keys, if (smudgeInternal == GLES30.GL_RGBA16F) 8L else 4L,
            boardSnapshotAllowanceBytes,
            allocate = { newTexture(size, smudgeInternal, GLES30.GL_RGBA, smudgeType) },
            initialize = { color ->
                attach(color)
                GLES30.glClearColor(0f, 0f, 0f, 0f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                // No memory behind it is the graphics-memory refusal (said plainly), not an inside sentence (JBX-41).
                val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
                if (status != GLES30.GL_FRAMEBUFFER_COMPLETE || GLES30.glGetError() != GLES30.GL_NO_ERROR)
                    throw GraphicsMemoryException("The phone has no graphics memory for this stroke (framebuffer status $status)")
            })
        // A stroke's dabs wait for one paint pass a frame (paintWaitingTileStroke). The tiles are made and the size refusal
        // given now, as before; a lean or tip the waiting run does not share paints the run first.
        val lean = TileStrokeBatch.leanOf(dabs)
        val tip = StampPass.batchTip(look, dabs[dabs.size - 1])
        if (!tileDabs.fits(lean, tip)) paintTileDabs()
        tileDabs.add(buckets, lean, dabs[dabs.size - 1], tip)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /**
     * Draws bucketed dabs into their stroke tiles ([fbo] bound, blending set); per-batch uniforms from [newest].
     *
     * DRG-e GPU load (Note 9 queue 345, 12-11): after a stall one pass of a 300 px soft airbrush held 13,646 tile dabs over
     * 32 tiles, sent as one command stream; the next submit failed "IOCTL_KGSL_GPU_COMMAND failed: errno 35" (queue 344:
     * the process was killed). So the queue is flushed after every [SUBMIT_TILE_DABS] tile dabs, cutting inside a tile when
     * one tile alone holds more. Each tile still gets its dabs in the same order with the same uniforms and instance layout
     * (drawInto's whole-batch [of]), and blending is in draw order, so the pixels are the unsplit pass's.
     */
    private fun drawDabBuckets(buckets: Map<Long, List<Dab>>, newest: Dab) {
        dabProg.use()
        stamp.setStrokeUniforms(GlUniformSink, dabProg::loc, look, newest, size, 1f)
        GLES30.glBindVertexArray(dabVao)

        var queued = 0
        for ((key, list) in buckets) {
            val tex = strokeTiles.getValue(key)
            attach(tex)
            clipTileStroke(key)
            stampColors.drawWith(key) {
                var from = 0
                while (from < list.size) {
                    val to = minOf(list.size, from + (SUBMIT_TILE_DABS - queued))
                    stamp.drawInto(GlUniformSink, dabProg::loc, look, instanceVbo, (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat(),
                        if (from == 0 && to == list.size) list else list.subList(from, to), list)
                    queued += to - from
                    from = to
                    if (queued >= SUBMIT_TILE_DABS) { GLES30.glFlush(); queued = 0 }
                }
            }
        }
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /** Bench: the watercolour line's finish redoes whole tiles for every batch of dabs, as it did until 2026-11-16 (before and after on one build). */
    @Volatile var wcFinishWholeTiles = false

    /** Bench: every partial finish is followed by a whole one of the same tiles and the two are compared ([wcFinishChecked], [wcFinishWrong]). */
    @Volatile var wcFinishCheck = false

    /**
     * Where the watercolour stroke in hand lies on each tile (document px, grown by the finish's reach), and whether that
     * is known for all of it (not on a Tile board, not the old way): then the stroke tiles ARE the exact unpooled finish and
     * the lift copies them and finishes the pooled picture only there ([WatercolourPass.prepareFade]).
     */
    private val wcWithin = HashMap<Long, FloatArray>()
    private var wcWithinKnown = false
    @Volatile var wcFinishChecked = 0
    @Volatile var wcFinishWrong = 0
    @Volatile var wcLiftChecked = 0
    @Volatile var wcLiftWrong = 0

    /** The new engine owns only its band/finish targets; existing dab packing and draws stay untouched. */
    private fun addWatercolourDabs(dabs: List<Dab>) {
        val tile = strokeTileRect
        if(tile == null) {
            val buckets = Tiles.bucket(dabs,size)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo)
            for(key in buckets.keys) strokeTiles.getOrPut(key) { newStrokeTile() }
            val pass = requireNotNull(wcPass)
            pass.add(buckets) { null }
            // Only where these dabs can have changed the finish: their bounds (a dab is a turned square of its radius)
            // grown by how far the finish reads. The lift refinishes every tile whole, as before.
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (d in dabs) {
                val r = d.radius * 1.5f + 2f
                if (d.x - r < x0) x0 = d.x - r; if (d.y - r < y0) y0 = d.y - r
                if (d.x + r > x1) x1 = d.x + r; if (d.y + r > y1) y1 = d.y + r
            }
            val reach = pass.reach
            if (wcFinishWholeTiles || !(x1 >= x0 && y1 >= y0)) { wcWithinKnown = false; pass.finishInto(strokeTiles,0f,buckets.keys); return }
            val only = floatArrayOf(x0 - reach, y0 - reach, x1 + reach, y1 + reach)
            // Every tile of the stroke that rectangle touches, not only the ones the dabs fell on: the reach crosses tile
            // edges (redoing only the dabs' own tiles left a neighbour's rim stale until its next dab).
            val touched = ArrayList<Long>()
            for (ty in Math.floorDiv(kotlin.math.floor(only[1]).toInt(), size)..Math.floorDiv(kotlin.math.ceil(only[3]).toInt(), size))
                for (tx in Math.floorDiv(kotlin.math.floor(only[0]).toInt(), size)..Math.floorDiv(kotlin.math.ceil(only[2]).toInt(), size)) {
                    val key = Tiles.key(tx, ty)
                    // Where the stroke lies on each tile it can reach, for the lift (also tiles it has no output on yet).
                    val had = wcWithin[key]
                    if (had == null) wcWithin[key] = only.copyOf()
                    else { had[0] = minOf(had[0], only[0]); had[1] = minOf(had[1], only[1]); had[2] = maxOf(had[2], only[2]); had[3] = maxOf(had[3], only[3]) }
                    if (key in strokeTiles) touched.add(key)
                }
            pass.finishInto(strokeTiles,0f,touched,only)
            if (wcFinishCheck && touched.isNotEmpty()) {
                // Bench: the same tiles finished whole must be the same tiles, texel for texel (fingerprints on the chip).
                if (tileHasherEpoch != physicalContextEpoch) { tileHasher = null; tileHasherEpoch = physicalContextEpoch }
                val hasher = tileHasher ?: TileHasher(size).also { tileHasher = it }
                val texs = IntArray(touched.size) { strokeTiles.getValue(touched[it]) }
                val part = hasher.prints(texs, BooleanArray(texs.size))
                pass.finishInto(strokeTiles,0f,touched)
                val whole = hasher.prints(texs, BooleanArray(texs.size))
                wcFinishChecked += touched.size
                if (part == null || whole == null) wcFinishWrong += touched.size
                else wcFinishWrong += touched.indices.count { part[it] != whole[it] }
            }
            return
        }
        // Tile board: the finish pools by reading coverage up to the edge/gravity widths away. Copies cover that halo round
        // the board and the coverage bands are NOT clipped, so a read across the seam finds the repeat; only tiles on the
        // board get output, and endStroke's commit is clipped to the board as for every tile stroke.
        val halo = wcSpec?.let { minOf(kotlin.math.ceil(maxOf(it.edgeWidth, it.gravityWidth, 0.0)) + 2.0, size.toDouble()) } ?: 0.0
        wcWithinKnown = false   // the lift on a Tile board still finishes whole tiles
        val copies = dabs.flatMap { TilePainting.dabs(tile,it,halo) }
        val bands = Tiles.bucket(copies,size)
        val outputs = bands.keys.filter { TilePainting.clip(tile,it) != null }
        require((strokeTiles.keys+outputs).toSet().size <= TilePainting.MAX_TILES) { "This tile stroke is too large" }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo)
        for(key in outputs) strokeTiles.getOrPut(key) { newStrokeTile() }
        val pass = requireNotNull(wcPass)
        pass.add(bands) { null }
        if (wcFinishWholeTiles) { pass.finishInto(strokeTiles,0f,outputs); return }
        // As off a Tile board (2026-11-17): only where these dabs and their copies round the board can have changed the
        // finish, each copy's own bounds grown by the finish's reach, on every stroke tile that touches (a copy near
        // another tile's rim changes that tile too). The copies lie far apart, so each tile gets its own rectangle.
        val reach = pass.reach
        val within = HashMap<Long, FloatArray>()
        for (d in copies) {
            val r = maxOf(d.radius * 1.5f + 2f, cc.joycreator.joybrush.core.paint.TipMath.extent(d.radius, d.anchor, d.sampled, d.aspect)) + reach
            val x0 = d.x - r; val y0 = d.y - r; val x1 = d.x + r; val y1 = d.y + r
            for (ty in Math.floorDiv(kotlin.math.floor(y0).toInt(), size)..Math.floorDiv(kotlin.math.ceil(y1).toInt(), size))
                for (tx in Math.floorDiv(kotlin.math.floor(x0).toInt(), size)..Math.floorDiv(kotlin.math.ceil(x1).toInt(), size)) {
                    val key = Tiles.key(tx, ty)
                    if (key !in strokeTiles) continue
                    val had = within[key]
                    if (had == null) within[key] = floatArrayOf(x0, y0, x1, y1)
                    else { had[0] = minOf(had[0], x0); had[1] = minOf(had[1], y0); had[2] = maxOf(had[2], x1); had[3] = maxOf(had[3], y1) }
                }
        }
        pass.finishWithin(strokeTiles, 0f, within)
        if (wcFinishCheck && within.isNotEmpty()) {
            if (tileHasherEpoch != physicalContextEpoch) { tileHasher = null; tileHasherEpoch = physicalContextEpoch }
            val hasher = tileHasher ?: TileHasher(size).also { tileHasher = it }
            val touched = within.keys.toList()
            val texs = IntArray(touched.size) { strokeTiles.getValue(touched[it]) }
            val part = hasher.prints(texs, BooleanArray(texs.size))
            pass.finishInto(strokeTiles,0f,touched)
            val whole = hasher.prints(texs, BooleanArray(texs.size))
            wcFinishChecked += touched.size
            if (part == null || whole == null) wcFinishWrong += touched.size
            else wcFinishWrong += touched.indices.count { part[it] != whole[it] }
        }
    }

    /**
     * WC-COMPLETE: one piece of the Watercolour line's warm-up (see [WatercolourPass.prewarmStep]); null = busy now (a
     * stroke or its fade), true = more pieces to come, false = all done. Never clears or settles an active stroke.
     */
    fun warmWatercolourStep(options: WatercolourSpec): Boolean? {
        if (!ready || strokeInProgress || wcFading) return null
        val existing = wcPass
        val pass = existing ?: WatercolourPass(shaders, size).also { wcPass = it }
        try { return pass.prewarmStep(options) }
        catch (e: Throwable) {
            if (existing == null) { pass.release(); wcPass = null }
            throw e
        }
    }

    /** Cosmetic cached-image fade. Return true only when its final commit changes undo/history. */
    fun watercolourFrame(nowMs: Long): Boolean {
        val options = wcSpec ?: return false
        if(!wcFading) return false
        val t=((nowMs-wcFadeStart).toFloat()/options.poolingFadeMilliseconds.coerceAtLeast(1)).coerceIn(0f,1f)
        wcPass?.fadeInto(strokeTiles,t*t*(3f-2f*t))
        if(t < 1f) return false
        wcFading=false
        return endStroke()>0
    }
    /** Finish immediately for replay/preview/history operations; physical pen-up still animates. */
    fun settleWatercolourFade(): Boolean {
        if(!wcFading) return false
        wcPass?.fadeInto(strokeTiles,1f)
        wcFading=false
        return endStroke()>0
    }
    /** A cosmetic tail cannot block the next board/layer transaction or reverse its Undo order. */
    private fun checkStrokeEnded(why: String) {
        settleWatercolourFade()
        check(!strokeInProgress) { why }
    }

    /**
     * A tuft stroke's footprints (R9 §3B), into the same single-channel stroke buffer with the same blending as
     * [addDabs] — so commit, preview and undo are the stamp engine's own. Needs a stroke begun with a [TuftShading].
     */
    fun addTuftStamps(stamps: List<TuftStamp>) = mediaTrace("JB.paint.tuft") { addTuftStampsInner(stamps) }
    private fun addTuftStampsInner(stamps: List<TuftStamp>) {
        val shading = tuft
        if (strokeLayer == null || stamps.isEmpty() || shading == null) return
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        // Stroke tiles first, for the reason addDabs gives: making one binds texture 0 on the active unit.
        val tile=strokeTileRect
        val wrapped=if(tile == null) stamps else stamps.flatMap { TilePainting.stamps(tile,it) }
        val buckets = TuftMath.bucket(wrapped, size).filterKeys { tile == null || TilePainting.clip(tile,it) != null }
        require(tile == null || (strokeTiles.keys + buckets.keys).toSet().size <= TilePainting.MAX_TILES) { "This tile stroke is too large" }
        for (key in buckets.keys) strokeTiles.getOrPut(key) { newStrokeTile() }
        if (tile != null) {
            // As addDabs: a tile stroke's stamps wait for one paint pass a frame. Tuft uniforms are the stroke's own.
            tileTufts.add(buckets)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            return
        }
        drawTuftBuckets(shading, buckets)
    }

    /** Draws bucketed tuft stamps into their stroke tiles ([fbo] bound, blending set). */
    private fun drawTuftBuckets(shading: TuftShading, buckets: Map<Long, List<TuftStamp>>) {
        tuftProg.use()
        GLES30.glUniform1f(tuftProg.loc("u_tileSize"), size.toFloat())
        GLES30.glUniform1f(tuftProg.loc("u_bristles"), shading.bristles)
        GLES30.glUniform1f(tuftProg.loc("u_streakPx"), shading.streakPx)
        GLES30.glUniform1f(tuftProg.loc("u_tooth"), shading.tooth)
        GLES30.glUniform1f(tuftProg.loc("u_seed"), shading.seed)
        GLES30.glUniform1f(tuftProg.loc("u_action"), shading.action)
        // Both samplers get a real picture every batch: an unset sampler reads unit 0, which may be the tile being drawn.
        GLES30.glUniform1i(tuftProg.loc("u_tipGrain"), 0)
        stamp.setPaperSurfaceUniforms(GlUniformSink, tuftProg::loc, look)
        stamp.setPaperResponseUniforms(GlUniformSink, tuftProg::loc, look)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, grains.placeholder)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tuftPaperTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1f(tuftProg.loc("u_tipGrainPitchPx"), 0f)
        GLES30.glUniform1f(tuftProg.loc("u_paperGrainPitchPx"), shading.paperPitchPx)
        GLES30.glBindVertexArray(tuftVao)
        for ((key, list) in buckets) {
            attach(strokeTiles.getValue(key))
            clipTileStroke(key)
            GLES30.glUniform2f(tuftProg.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
            val need = list.size * TuftStamp.FLOATS
            if (tuftInstanceData.capacity() < need) tuftInstanceData = newFloats(need * 2)
            tuftInstanceData.clear()
            for (t in list) {
                tuftInstanceData.put(t.ax).put(t.ay).put(t.bx).put(t.by)
                    .put(t.ra).put(t.rb).put(t.flow).put(t.cap)
                    .put(t.dry).put(t.bias).put(t.splay).put(t.arc)
                    .put(t.kind.toFloat()).put(t.graze).put(t.travelX).put(t.travelY)
            }
            tuftInstanceData.flip()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, need * 4, tuftInstanceData, GLES30.GL_STREAM_DRAW)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, list.size)
        }
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /**
     * A smudge stroke's dabs (JB-1.06): the same stroke buffer and the same fixed-function blending as a stamp, but each dab
     * carries the colour it paints with (decided by [SmudgeStroke] before anything is bound, because reading a tile binds the
     * framebuffer) and the buffer is RGBA. Nothing here reads the canvas.
     */
    /** EVD-h: a liquify stroke's dabs compose into its warp fields; the touched stroke tiles are read through them again. */
    private fun addLiquifyDabs(params: LiquifyParams, dabs: List<Dab>) {
        val layer = strokeLayer ?: return
        val pass = requireNotNull(liquifyPass)
        val penDown = visibleTiles(layer)
        val host = object : LiquifyPass.Host {
            override val fbo: Int get() = this@GlPaintEngine.fbo
            override fun newField(): Int = newTexture(size, GLES30.GL_RGBA16F, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT)
            override val zeroTex: Int get() = clearTex
            override fun penDown(key: Long): Int = penDown[key] ?: emptyTexOf(layer)
            override fun tileToClip(ox: Float, oy: Float): FloatArray = this@GlPaintEngine.tileToClip(ox, oy)
            override val tileVao: Int get() = this@GlPaintEngine.tileVao
        }
        val changed = pass.dabs(host, params, dabs)
        if (changed.isEmpty()) return
        for (key in changed) strokeTiles.getOrPut(key) { newStrokeTile() }
        pass.resample(host, changed) { strokeTiles.getValue(it) }
    }

    private fun addSmudgeDabs(sm: SmudgeStroke, dabs: List<Dab>) {
        val colours = sm.colours(dabs)
        val at = IdentityHashMap<Dab, Int>(dabs.size * 2)
        val tile = strokeTileRect
        // A wrapped copy paints with ITS dab's carried colour: the copies are new objects, so each is indexed here.
        val drawn = if (tile == null) { for ((i, d) in dabs.withIndex()) at[d] = i; dabs }
            else buildList { for ((i, d) in dabs.withIndex()) for (c in TilePainting.dabs(tile, d)) { at[c] = i; add(c) } }
        if (drawn.isEmpty()) return
        val buckets = Tiles.bucket(drawn, size).let { b -> if (tile == null) b else b.filterKeys { TilePainting.clip(tile, it) != null } }
        require(tile == null || (strokeTiles.keys + buckets.keys).toSet().size <= TilePainting.MAX_TILES) { "This tile stroke is too large" }
        // Read-backs and uploads bind framebuffers and textures, so the repeated pickup cells are made before any draw state.
        if (tile != null && smudgeTexturePickup > 0f) for (key in buckets.keys) preparePeriodicPickup(tile, key)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        for (key in buckets.keys) strokeTiles.getOrPut(key) { newStrokeTile() }
        smudgeProg.use()
        GLES30.glUniform1f(smudgeProg.loc("u_tileSize"), size.toFloat())
        GLES30.glUniform1f(smudgeProg.loc("u_aspect"), look.tip.aspect)
        GLES30.glUniform1f(smudgeProg.loc("u_corner"), look.tip.corner)
        GLES30.glUniform1f(smudgeProg.loc("u_taper"), look.tip.taper)
        GLES30.glUniform1f(smudgeProg.loc("u_hardness"), look.tip.hardness)
        GLES30.glUniform1f(smudgeProg.loc("u_minPx"), look.tip.minPx)
        stamp.setGrainUniforms(GlUniformSink, smudgeProg::loc, look, dabs.last())
        GLES30.glUniform1f(smudgeProg.loc("u_texturePickup"), smudgeTexturePickup)
        GLES30.glBindVertexArray(smudgeVao)
        for ((key, list) in buckets) {
            attach(strokeTiles.getValue(key))
            clipTileStroke(key)
            GLES30.glUniform2f(smudgeProg.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
            if (smudgeTexturePickup > 0f) bindPickupTiles(key)
            val need = list.size * 21
            if (smudgeInstanceData.capacity() < need) smudgeInstanceData = newFloats(need * 2)
            smudgeInstanceData.clear()
            for (d in list) {
                val c = (at[d] ?: 0) * 4
                smudgeInstanceData.put(d.x).put(d.y).put(d.radius).put(d.angle).put(d.flow).put(d.cap)
                    .put(colours[c]).put(colours[c + 1]).put(colours[c + 2]).put(colours[c + 3])
                smudgeInstanceData.put(d.travelX).put(d.travelY)
                stamp.putContact(smudgeInstanceData, d, look)
            }
            smudgeInstanceData.flip()
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, instanceVbo)
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, list.size * 84, smudgeInstanceData, GLES30.GL_STREAM_DRAW)
            GLES30.glDrawArraysInstanced(GLES30.GL_TRIANGLE_STRIP, 0, 4, list.size)
        }
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /**
     * Paints what a stroke has waiting (TileStrokeBatch): one pass, one framebuffer switch per tile, the same
     * dabs in the same order per tile as painting each pen event. Called before anything draws, reads, ends or changes
     * around the stroke; costs one emptiness check otherwise.
     */
    private fun paintWaitingTileStroke() {
        if (!tileDabs.isEmpty()) mediaTrace("JB.paint.dabs") { paintTileDabs() }
        if (!tileTufts.isEmpty()) mediaTrace("JB.paint.tuft") {
            val shading = requireNotNull(tuft)
            bindStrokeTarget()
            drawTuftBuckets(shading, tileTufts.take())
        }
    }

    /** The waiting dabs' run (already inside addDabs' trace when a new lean ends it there). */
    private fun paintTileDabs() {
        if (tileDabs.isEmpty()) return
        val newest = requireNotNull(tileDabs.uniformsFrom)
        bindStrokeTarget()
        val buckets = tileDabs.take()
        if (stampCheck && newest.color == null) stampRuns.add(buckets to newest)
        drawDabBuckets(buckets, newest)
        tileCheckpoints.mark { "stroke pass ${++strokePass}: ${buckets.size} tiles drawn, ${buckets.values.sumOf { it.size }} tile dabs, ${strokeTiles.size} stroke tiles" }
    }

    /** Bench: how the stroke's dabs are drawn (`jb_stamp_skip`): false = every pixel of a dab's square, as before (L6-b). */
    fun benchStampSkip(on: Boolean) { stamp.skipEmpty = on }

    /** Bench (`jb_stamp_check`): every stroke's dabs are drawn once more the other way at the lift and the tiles compared. */
    @Volatile var stampCheck = false
    @Volatile var stampChecked = 0
    @Volatile var stampWrong = 0
    private val stampRuns = ArrayList<Pair<Map<Long, List<Dab>>, Dab>>()

    /** The stroke in hand against the same runs drawn into fresh tiles the other way; the fingerprints are exact. */
    private fun checkStampStroke() {
        val runs = stampRuns.toList(); stampRuns.clear()
        if (!stampCheck || runs.isEmpty()) return
        if (tileHasherEpoch != physicalContextEpoch) { tileHasher = null; tileHasherEpoch = physicalContextEpoch }
        val hasher = tileHasher ?: TileHasher(size).also { tileHasher = it }
        val keys = strokeTiles.keys.toList()
        val drawn = IntArray(keys.size) { strokeTiles.getValue(keys[it]) }
        val live = hasher.prints(drawn, BooleanArray(keys.size))
        val was = stamp.skipEmpty
        val made = ArrayList<Int>()
        val other = try {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            for (k in keys) { val t = newStrokeTile(); made.add(t); strokeTiles[k] = t }
            stamp.skipEmpty = !was
            for ((buckets, newest) in runs) { bindStrokeTarget(); drawDabBuckets(buckets, newest) }
            hasher.prints(made.toIntArray(), BooleanArray(keys.size))
        } finally {
            stamp.skipEmpty = was
            for (i in keys.indices) strokeTiles[keys[i]] = drawn[i]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            if (made.isNotEmpty()) GLES30.glDeleteTextures(made.size, made.toIntArray(), 0)
        }
        val wrong = if (live == null || other == null) keys.size else keys.indices.count { live[it] != other[it] }
        stampChecked += keys.size; stampWrong += wrong
        android.util.Log.i("JoyBrushPerf", "stampcheck: ${keys.size} tiles, ${runs.sumOf { r -> r.first.values.sumOf { it.size } }} tile dabs, " +
            "$wrong differ; in all $stampChecked tiles, $stampWrong differ")
    }

    /** The stroke buffer as addDabs / addTuftStamps bind it: [fbo], tile viewport, premultiplied blending. */
    private fun bindStrokeTarget() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFuncSeparate(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA, GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** Commits the active stroke into its layer as one undoable step. Returns tiles changed. */
    fun endStroke(): Int {
        val checked = wcFinishCheck && wcSpec != null
        val n = mediaTrace("JB.paint.commit") {
            // L6: the commit is all-or-nothing (a throw puts its new tiles back and leaves the stroke as it was), so a driver
            // short of memory gets the pools' spare textures back and the commit runs once more before the stroke is dropped.
            try { endStrokeInner() } catch (x: GraphicsMemoryException) {
                if (strokeLayer == null) throw x
                val freed = freeSpareTextures()
                cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("a stroke's commit found no graphics memory; $freed spare textures given back, committing once more", x)
                // Still short: the first refusal is the one said; the retry's rides along.
                try { endStrokeInner() } catch (again: GraphicsMemoryException) { x.addSuppressed(again); throw x }
            }
        }
        // Bench (jb_wc_finish_check): said at every lift too, for runs that have no step to ask (the matrix).
        if (checked) android.util.Log.i("JoyBrushPerf", "wccheck at the lift: $wcFinishChecked tile finishes checked against a whole-tile finish, $wcFinishWrong differ; $wcLiftChecked lift pictures checked, $wcLiftWrong differ")
        return n
    }
    private fun endStrokeInner(): Int {
        requireLocalPaint()
        paintWaitingTileStroke()
        if (stampCheck) checkStampStroke()
        liveStrokeIdentity = null
        val layer = strokeLayer ?: return 0
        val options = wcSpec
        if(options != null && !wcPrepared) {
            wcPrepared=true
            if(options.poolingFadeMilliseconds>0 && strokeTiles.isNotEmpty() &&
                (options.edgePool>0.0 || options.edgeAlpha>0.0 || options.gravityPool>0.0)) {
                val pass = wcPass
                val within = if (wcWithinKnown && !wcFinishWholeTiles && strokeTiles.keys.all { it in wcWithin }) wcWithin else null
                pass?.prepareFade(strokeTiles, within)
                if (wcFinishCheck && pass != null && within != null) {
                    // Bench: the fade's two pictures made the short way against the same two made whole.
                    if (tileHasherEpoch != physicalContextEpoch) { tileHasher = null; tileHasherEpoch = physicalContextEpoch }
                    val hasher = tileHasher ?: TileHasher(size).also { tileHasher = it }
                    val texs = pass.fadeTextures()
                    val short = hasher.prints(texs, BooleanArray(texs.size))
                    pass.prepareFade(strokeTiles)
                    val whole = hasher.prints(texs, BooleanArray(texs.size))
                    wcLiftChecked += texs.size
                    if (short == null || whole == null) wcLiftWrong += texs.size else wcLiftWrong += texs.indices.count { short[it] != whole[it] }
                }
                wcFadeStart=SystemClock.uptimeMillis(); wcFading=true
                return 0
            }
            wcPass?.finishInto(strokeTiles,1f)
        }
        val beforeDoc=boardDocument
        val wrappedId=tileBoardId?.takeIf { strokeTileRect != null }
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glDisable(GLES30.GL_BLEND)
        commitProg.use()
        setCommitUniforms(layerOpacity = 1f)
        GLES30.glBindVertexArray(tileVao)
        // The stroke owns one frozen region plan; every physical plane joins this one history step.
        val pending = ArrayList<UndoLog.TileChange<Int>>()
        var items = PendingItems.NONE
        try {
            mediaTrace("JB.paint.commit.tiles") { for ((key, strokeTex) in strokeTiles) {
                val allSlices = strokePlan?.tileSlices(key) ?: listOf(RegionTileSlice(
                    RegionPlane(layer.sharedCel ?: ""), RegionTileRect(0,0,size,size)))
                val clip=strokeTileRect?.let { TilePainting.clip(it,key) }
                val slices=if(strokeTileRect == null) allSlices else allSlices.mapNotNull { s ->
                    clip?.let { TilePainting.intersect(s.rect,it) }?.let { s.copy(rect=it) }
                }
                for ((planeId, ownedSlices) in slices.groupBy { it.plane.celId }) {
                    val celId = layer.sharedCel?.let { planeId }
                    val store = planeTiles(layer, celId)
                    val before = store[key]
                    if (before == null && blend == StrokeBlend.ERASE && !layer.isMask) continue
                    if (benchFailCommitTile) { benchFailCommitTile = false; throw GraphicsMemoryException("bench: no graphics memory for the commit's layer tile") }
                    val after = newLayerTile()
                    pending.add(UndoLog.TileChange(layer.id,key,before,after,celId))
                    initializeTile(after,before,layer.startsWhite)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER,fbo); attach(after)
                    GLES30.glViewport(0,0,size,size)
                    GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
                    val ox=(Tiles.tx(key)*size).toFloat(); val oy=(Tiles.ty(key)*size).toFloat()
                    for(slice in ownedSlices) {
                    val r=slice.rect; GLES30.glScissor(r.x,r.y,r.w,r.h)
                    GLES30.glUniform2f(commitProg.loc("u_tileOrigin"),ox,oy)
                    GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"),1,false,tileToClip(ox,oy),0)
                    bindTextures(before ?: emptyTexOf(layer),strokeTex,key,clipTexFor(key))
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP,0,4)
                    }
                    GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
                }
            } }
            tileCheckpoints.mark { "stroke commit: ${pending.size} tiles after $strokePass passes" }
            // The items are made, then applied all-or-nothing, BEFORE any tile is installed (H5): a throw here leaves the
            // layer and its lines exactly as they were. Installing the tiles below cannot fail.
            items = mediaTrace("JB.paint.commit.line") { commitPendingLine(layer, pending) }
            try { mediaTrace("JB.paint.commit.install") { installPendingItems(items) } }
            catch (e: Throwable) { items.slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }; throw e }
        } catch (e: Throwable) {
            pending.forEach { it.after?.let(::recycleLayerTex) }
            throw e
        } finally { GLES30.glDisable(GLES30.GL_SCISSOR_TEST) }
        for (c in pending) { planeTiles(layer,c.celId)[c.key]=c.after!! }
        changes.addAll(pending)
        invalidateProjection(layer)
        GLES30.glBindVertexArray(0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        wcPass?.clearStroke(); wcSpec=null; wcPrepared=false; wcFading=false
        releaseStrokeClip()
        strokeLayer = null
        strokePlan = null
        strokeTileRect = null
        smudge = null
        tuft = null
        val trail = smudgeTrail; smudgeTrail = null
        if (changes.isNotEmpty()) {
            val afterDoc=if(wrappedId != null && beforeDoc != null) BoardDocumentOps.markWrappedStroke(beforeDoc,wrappedId) else beforeDoc
            if(afterDoc != beforeDoc && afterDoc != null) setBoardDocument(afterDoc)
            mediaTrace("JB.paint.commit.undo") { undo.push(UndoLog.Step(changes + settlePlainWrites(changes),documentBefore=beforeDoc?.takeIf { it != afterDoc },documentAfter=afterDoc?.takeIf { it != beforeDoc },
                lines = items.lines, slabs = items.slabs)) }
            if (trail != null) takeTouchedLines(layer, pending.mapTo(LinkedHashSet()) { it.celId }, trail)
        }
        pendingLine = null
        // After the history: the paint is in, so a failed cleanup must not read as a failed stroke, or the next undo takes
        // the action before it.
        try { mediaTrace("JB.paint.commit.free") { releaseStrokeTiles() } } catch (e: RuntimeException) { cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("a stroke's tiles were not all let go", e) }
        mediaTrace("JB.paint.commit.papers") { collectPaperTextures() }
        return changes.size
    }

    fun cancelStroke() {
        pendingLine = null
        smudgeTrail = null
        liveStrokeIdentity = null
        wcPass?.clearStroke(); wcSpec=null; wcPrepared=false; wcFading=false
        releaseStrokeTiles()
        releaseStrokeClip()
        strokeLayer = null
        strokePlan = null
        strokeTileRect = null
        smudge = null
        tuft = null
        collectPaperTextures()
    }

    fun undoStep(): Boolean {
        paintWaitingTileStroke()
        settleLift()
        if (publishedPaint != null) {
            val step = undo.peekUndo() ?: return false
            return publishJointPaintStep(step, RecordedScene.Direction.UNDO)
        }
        settleWatercolourFade()
        val pending = undo.peekUndo() ?: return false
        // The wet sheet let go of what this step needs to go back (its memory cap): history ends here, as after a trim.
        pending.sheet?.let { if (sheetUndoBlocked?.invoke(it) == true) return false }
        if ((pending.lines.isNotEmpty() || pending.slabs.isNotEmpty()) && recordedScene != null) return recordedHistory(pending, false)
        check(recordedScene?.hasContent != true) { "Recorded artwork needs the joint pixel/media/structural history publisher" }
        val s = undo.undo() ?: return false
        applyNativeLineStep(s, forward = false)
        val restored = s.documentBefore?.let { target ->
            val opposite = s.documentAfter
            val live = boardDocument
            if (opposite != null && live != null) BoardHistory.restore(target, opposite, live) else target
        }
        if(clipMovePreview != null) setClipMovePreview(null,null)
        if (framePreviews.isNotEmpty()) setFramePreviews(emptyMap())
        s.changes.forEach { put(it.layerId, it.key, it.before, it.celId) }
        reconcileAgreements(s.changes, forward = false)
        reportMediaRestored(s.changes)
        s.stackBefore?.let { restoreStack(it) }
        s.paperBefore?.let { setDocumentPaper(it) }
        restored?.let { setBoardDocument(it) }
        s.sheet?.let { mark ->
            onSheetHistory?.invoke(mark, false)
            // A print is not something the person did: it goes back together with the step under it (one press, one step).
            if (WetSheetMath.isPrintMark(mark)) undoStep()
        }
        return true
    }

    /**
     * Takes the newest step off the picture as a step of its OWN, so the history still holds the picture with it (JB-2.11b:
     * a hand-drawn stroke gives way to its shape, and Undo brings it back). The caller joins what it paints next to this
     * step ([UndoLog.mergeNewest]). False: that step cannot go back this way (it also changed the layers, the paper or the
     * document) or there was no memory for the copies, and it was simply undone.
     */
    fun takeBackNewest(): Boolean {
        paintWaitingTileStroke()
        settleLift()
        settleWatercolourFade()
        val s = undo.peekUndo() ?: return false
        val plain = localHistory && recordedScene == null && s.stackBefore == null && s.stackAfter == null && s.paperBefore == null &&
            s.paperAfter == null && s.documentBefore == null && s.documentAfter == null
        if (!plain) { undoStep(); return false }
        // Copies: the step itself keeps the pictures it goes back to.
        val made = ArrayList<Int>()
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        val slabs = ArrayList<UndoLog.SlabChange<Int>>()
        var mark: Long? = null
        try {
            for (c in s.changes) {
                val store = MediaStores.parse(c.layerId)?.second
                val copy = c.before?.let { from ->
                    (if (store == null) newLayerTile() else newPayloadTile(store)).also { made += it; initializeTile(it, from, false) }
                }
                changes += UndoLog.TileChange(c.layerId, c.key, c.after, copy, c.celId)
            }
            for (c in s.slabs) slabs += UndoLog.SlabChange(c.layerId, c.celId, c.key, c.seq, c.after,
                c.before?.let { v -> UndoLog.SlabValue(copyOfTile(v.texture).also { made += it }, v.op) })
            s.sheet?.let { mark = sheetTakeBack?.invoke(it) ?: throw GraphicsMemoryException("the wet sheet kept nothing to go back to") }
        } catch (e: RuntimeException) {
            android.util.Log.w("JoyBrushShape", "the hand-drawn stroke could not be kept beside its shape: ${e.message}")
            made.forEach(::recycleLayerTex)
            undoStep()
            return false
        }
        val step = UndoLog.Step(changes, lines = s.lines.map { UndoLog.LineChange(it.layerId, it.celId, it.id, it.after, it.before) }, slabs = slabs, sheet = mark)
        applyNativeLineStep(step, forward = true)
        changes.forEach { put(it.layerId, it.key, it.after, it.celId) }
        reconcileAgreements(changes, forward = true, takesBack = true)
        reportMediaRestored(changes)
        undo.push(step)
        return true
    }

    fun redoStep(): Boolean {
        paintWaitingTileStroke()
        settleLift()
        if (publishedPaint != null) {
            val step = undo.peekRedo() ?: return false
            return publishJointPaintStep(step, RecordedScene.Direction.REDO)
        }
        settleWatercolourFade()
        val pending = undo.peekRedo() ?: return false
        // The wet sheet cannot take the state this step brings back (no graphics memory): nothing moves.
        pending.sheet?.let { if (sheetRedoBlocked?.invoke(it) == true) return false }
        if ((pending.lines.isNotEmpty() || pending.slabs.isNotEmpty()) && recordedScene != null) return recordedHistory(pending, true)
        check(recordedScene?.hasContent != true) { "Recorded artwork needs the joint pixel/media/structural history publisher" }
        val s = undo.redo() ?: return false
        applyNativeLineStep(s, forward = true)
        val restored = s.documentAfter?.let { target ->
            val opposite = s.documentBefore
            val live = boardDocument
            if (opposite != null && live != null) BoardHistory.restore(target, opposite, live) else target
        }
        if(clipMovePreview != null) setClipMovePreview(null,null)
        if (framePreviews.isNotEmpty()) setFramePreviews(emptyMap())
        s.changes.forEach { put(it.layerId, it.key, it.after, it.celId) }
        reconcileAgreements(s.changes, forward = true)
        reportMediaRestored(s.changes)
        s.stackAfter?.let { restoreStack(it) }
        s.paperAfter?.let { setDocumentPaper(it) }
        restored?.let { setBoardDocument(it) }
        s.sheet?.let { onSheetHistory?.invoke(it, true) }
        // The print that followed this step comes back with it (see [undoStep]).
        if (undo.peekRedo()?.sheet?.let(WetSheetMath::isPrintMark) == true) redoStep()
        return true
    }

    /** Actual engine history route: render/validate before moving its one shared undo stack. */
    private fun recordedHistory(step: UndoLog.Step<Int>, forward: Boolean): Boolean {
        val scene = checkNotNull(recordedScene) { "Recorded history has no physical source scene" }
        val edit = RecordedEdits.prepare(scene.planes, step, forward)
        return scene.stage(edit, if (forward) RecordedScene.Direction.REDO else RecordedScene.Direction.UNDO)
            .use { it.commit() }
    }

    /** Opt-in engine connection. The view/loader must not activate it before their own gates pass. */
    internal fun bindRecordedPaintPublication() {
        requireLocalPaint()
        check(ready && !strokeInProgress && !wcFading && !mediaStrokeInProgress) {
            "Finish paint and media before binding recorded artwork"
        }
        val scene = checkNotNull(recordedScene) { "A joint publication needs its recorded source scene" }
        check(!scene.isStateBound && !undo.isCursorBound)
        scene.checkStateBindingAllowed()
        undo.checkCursorBindingAllowed()
        scene.checkBindingContext()
        undo.checkCursorBindingAllowed()
        val sourceState = scene.snapshotState()
        validateRecordedPhysicalDisplay(sourceState)
        require(sourceState.planes.keys.all { (owner, cel) ->
            layers[owner]?.let { layer ->
                val pixels = if (cel == null) layer.tiles else layer.cels[cel]
                val payload = if (cel == null) layer.floats else layer.celFloats[cel]
                pixels != null && pixels.isEmpty() && payload.orEmpty().values.all { it.isEmpty() }
            } == true
        }) { "Plain pixels and media on recorded planes must transfer to physical sources before binding" }
        val slabs = sourceState.planes.values.flatMap { cel ->
            cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
        }
        val alreadyOwned = activeTextureOwners()
        require(slabs.distinct().size == slabs.size && slabs.none { it == 0 || it in alreadyOwned }) {
            "Recorded physical slabs need distinct caller-owned sources before engine adoption"
        }
        val root = PublishedPaintState(LinkedHashMap(layers), HashMap(agreedLook), boardDocument, documentPaper,
            sourceState, undo.snapshotCursor(), graphicsEpoch, persistentNativeTextures(layers), scene)
        val stateRead: () -> RecordedScene.Publication<Int> = { checkNotNull(publishedPaint) }
        val cursorRead: () -> UndoLog.Cursor<Int> = { checkNotNull(publishedPaint).cursor }
        // These accessors are engine-owned readonly field lookups. All identities were prepared
        // before binding, so there is no external callback or fallible native work between them.
        publishedPaint = root
        scene.bindState(stateRead)
        undo.bindCursor(cursorRead)
    }

    private fun persistentNativeTextures(source: Map<String, Layer>): Set<Int> = buildSet {
        fun include(layer: Layer) {
            addAll(layer.tiles.values)
            layer.cels.values.forEach { addAll(it.values) }
            layer.planes().forEach { (_, stores) -> stores.values.forEach { addAll(it.values) } }
            layer.mask?.let(::include)
        }
        source.values.forEach(::include)
        remove(0)
        // Free pools, floating-name registries and disposable viewport/projection caches are
        // not persistent owners. Free RGBA8 names can legitimately become fresh renderer output.
    }

    /** One empty artwork publication, followed by handoff of those exact empty values. */
    private fun resetJointPaint(mode: RecordedScene.ResetMode) = resetJointPaint(mode,false)

    private fun resetJointPaint(mode: RecordedScene.ResetMode, failAfterRetirement: Boolean) {
        val expected = publishedPaint ?: return
        check(mode == RecordedScene.ResetMode.CONTEXT_LOST || !resettingJointPaint) {
            "Finish joint retirement before another live reset"
        }
        val scene = checkNotNull(recordedScene)
        val alreadyResetting = resettingJointPaint
        resettingJointPaint = true
        try {
            val physical = physicalContextEpoch
            val physicalAlive = { physicalContextEpoch == physical && !forgettingGraphicsContext }
            val next = PublishedPaintState(LinkedHashMap(), HashMap(), null, expected.paper,
                scene.emptyState(), undo.emptyCursor(), Math.addExact(expected.graphicsEpoch, 1L), emptySet(), scene)
            val ticket = scene.prepareResetHandoff(expected, next, mode)
            val physicalSources = ownedNativeTextures(expected.nativeLayers) + expected.recorded.planes.values.flatMap { cel ->
                cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
            }
            val retiredSources = (physicalSources + ticket.retiredHistoryTextures).toList()
            check(ticket.isCurrent() && publishedPaint === expected && physicalContextEpoch == physical) {
                "Artwork or graphics context changed before joint reset"
            }
            publishedPaint = next // Only artwork publication; every source and history slice is empty together.
            ticket.acknowledgeAfterResetPublication(next)
            localLayers = next.nativeLayers
            localAgreedLook = next.agreements
            localGraphicsEpoch = next.graphicsEpoch
            localBoardDocument = next.document
            localDocumentPaper = next.paper
            recordedScene = null
            // Storage handoff preserves the exact empty values; it does not publish another edit.
            publishedPaint = null
            if(failAfterRetirement) throw ColdInjectedRetirementFailure()
            if (mode == RecordedScene.ResetMode.SAME_CONTEXT) {
                ticket.releaseRetiredCachesAfterPublication(physicalAlive)
                for (texture in retiredSources) {
                    if (!physicalAlive()) break
                    recycleLayerTex(texture)
                }
            }
            // CONTEXT_LOST abandons all old current/history/pending names; no old GL deletion.
        } finally {
            resettingJointPaint = alreadyResetting
        }
    }

    /** Current adoption inventory: a format registry alone does not own a newly staged float tile. */
    private fun activeTextureOwners(): Set<Int> {
        val ownedFloats = persistentNativeTextures(layers) + undo.heldTextures() + freeFloatTex +
            mediaStroke.orEmpty().flatMap { listOfNotNull(it.before, it.after) }
        return protectedRecordedTextureHandles() - (floatNames - ownedFloats)
    }

    /**
     * Resident mutable tile allocations only. Screen targets, paper/grain images, mipmaps,
     * buffers and programs are separate fixed resources, not a whole-engine memory claim.
     * A format registry alone never makes an otherwise unowned name resident.
     */
    internal fun recordedWorkingTileBytes(
        sourcePlanes: Map<Pair<String, String?>, RecordedCel<Int>> = emptyMap(),
    ): Map<Int, Long> {
        val result = LinkedHashMap<Int, Long>()
        val area = Math.multiplyExact(size.toLong(), size.toLong())
        fun include(names: Collection<Int>, bytesPerTexel: Long) {
            val bytes = Math.multiplyExact(area, bytesPerTexel)
            for (name in names) if (name != 0) result[name] = maxOf(result[name] ?: 0L, bytes)
        }
        fun rgba(names: Collection<Int>) {
            include(names.filter { it !in floatNames }, 4L)
            include(names.filter { it in floatNames }, MediaStores.BYTES_PER_TEXEL.toLong())
        }
        rgba(ownedNativeTextures(layers))
        layers.values.forEach { layer ->
            rgba(layer.visibleProjection?.values.orEmpty())
            layer.mask?.let { rgba(it.visibleProjection?.values.orEmpty()) }
        }
        rgba(undo.heldTextures())
        rgba(mediaStroke.orEmpty().flatMap { listOfNotNull(it.before, it.after) })
        include(agreedLook.values, 4L)
        include(recordedScene?.heldCacheTextures().orEmpty(), 4L)
        include((publishedPaint?.recorded?.planes ?: recordedScene?.planes ?: sourcePlanes).values.flatMap { cel ->
            cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
        }, 4L)
        include(freeLayerTex, 4L)
        include(freeFloatTex, MediaStores.BYTES_PER_TEXEL.toLong())
        val strokeBytes = if (strokeInternal == GLES30.GL_R16F) 2L else 1L
        val rgbaStrokeBytes = if (smudgeInternal == GLES30.GL_RGBA16F) 8L else 4L
        include(freeStrokeTex, strokeBytes)
        include(freeSmudgeTex, rgbaStrokeBytes)
        include(strokeTiles.values, if (strokeIsRgba) rgbaStrokeBytes else strokeBytes)
        stampColors.heldWorkingTileBytes().forEach { (name, bytes) ->
            result[name] = maxOf(result[name] ?: 0L, bytes)
        }
        wcPass?.heldWorkingTileBytes()?.forEach { (name, bytes) ->
            result[name] = maxOf(result[name] ?: 0L, bytes)
        }
        wcLineRenderer?.heldWorkingTileBytes()?.forEach { (name, bytes) ->
            result[name] = maxOf(result[name] ?: 0L, bytes)
        }
        recordedPendingTileBytes.forEach { (name, bytes) ->
            result[name] = maxOf(result[name] ?: 0L, bytes)
        }
        return java.util.Collections.unmodifiableMap(result)
    }

    private fun ownedNativeTextures(source: Map<String, Layer>): Set<Int> = buildSet {
        fun include(owner: Layer) { addAll(owner.ownedTextures()); owner.mask?.let(::include) }
        source.values.forEach(::include)
        remove(0)
    }

    private fun detachedNativeLayer(source: Layer, recordedCels: Set<String?>, emptyRecordedStores: Boolean = false): Layer =
        Layer(source.id, source.isMask, if (null in recordedCels && !emptyRecordedStores) source.tiles
            else if (null in recordedCels) HashMap() else HashMap(source.tiles),
            source.ownershipIdentity).also { copy ->
        source.cels.forEach { (id, tiles) ->
            copy.cels[id] = if (tiles === source.tiles) copy.tiles
                else if (id in recordedCels && !emptyRecordedStores) tiles
                else if (id in recordedCels) HashMap() else HashMap(tiles)
        }
        copy.sharedCel = source.sharedCel
        copy.plan = source.plan
        source.floats.forEach { (store, tiles) -> copy.floats[store] = HashMap(tiles) }
        source.celFloats.forEach { (cel, stores) ->
            copy.celFloats[cel] = HashMap<String, HashMap<Long, Int>>().also { detached ->
                stores.forEach { (store, tiles) -> detached[store] = HashMap(tiles) }
            }
        }
        copy.mask = source.mask; copy.hides = source.hides
        copy.clip = source.clip; copy.name = source.name; copy.opacity = source.opacity
        copy.visible = source.visible; copy.blend = source.blend
        // Disposable projections are rebuilt against these new physical stores after publication.
    }

    /** Native paint history uses both null and the document shared ID for the same real map. */
    private fun nativeHistoryCel(layer: Layer, cel: String?): String? {
        if (cel == null) return null
        require(cel in layer.cels) { "Native history names a missing physical cel" }
        if (cel == layer.sharedCel) {
            require(layer.cels[cel] === layer.tiles) { "The native shared alias lost its physical store" }
            return null
        }
        require(layer.cels[cel] !== layer.tiles) { "An unrelated cel aliases the shared native store" }
        return cel
    }

    private fun nativeStepOwner(change: UndoLog.TileChange<Int>, root: PublishedPaintState,
                                allowLegacySharedAlias: Boolean): Layer {
        val ownerId = MediaStores.parse(change.layerId)?.first ?: change.layerId
        require(!ownerId.endsWith(MASK_SUFFIX)) { "Recorded clipping masks need the joint clipping adapter" }
        val layer = root.nativeLayers[ownerId] ?: error("No native owner $ownerId")
        require(change.celId == null || change.celId != layer.sharedCel || allowLegacySharedAlias) {
            "New native writes must use their canonical physical address"
        }
        val cel = nativeHistoryCel(layer, change.celId)
        require((ownerId to cel) !in root.recorded.planes) {
            "Native writes on recorded planes need the physical slab adapter"
        }
        require(change.before != change.after) { "A native no-op cannot publish artwork history" }
        require(change.before != 0 && change.after != 0) { "Native source textures must be nonzero" }
        return layer
    }

    private fun nativeStepTiles(layer: Layer, change: UndoLog.TileChange<Int>): Map<Long, Int> {
        val cel = nativeHistoryCel(layer, change.celId)
        return MediaStores.parse(change.layerId)?.let { (_, store) ->
            (if (cel == null) layer.floats else layer.celFloats[cel])?.get(store).orEmpty()
        } ?: (if (cel == null) layer.tiles else layer.cels.getValue(cel))
    }

    /** Complete native projection is validated and copied before any source replay or publication. */
    internal fun publishJointPaintStep(step: UndoLog.Step<Int>,
                                       direction: RecordedScene.Direction = RecordedScene.Direction.NEW,
                                       frozen: Map<String, BrushPreset>? = null,
                                       frozenAssets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs>? = null): Boolean {
        require(step.stackBefore == null && step.stackAfter == null && step.paperBefore == null &&
            step.paperAfter == null && step.documentBefore == null && step.documentAfter == null) {
            "Structural and paper changes need their joint renderer adapter"
        }
        check(!resettingJointPaint) { "Cannot publish paint during joint retirement" }
        val expected = checkNotNull(publishedPaint) { "Joint artwork is not bound" }
        val scene = checkNotNull(recordedScene)
        check(!strokeInProgress && !wcFading && !mediaStrokeInProgress && framePreviews.isEmpty() && tileBoardId == null) {
            "A joint edit requires settled stable paint context"
        }
        require(step.slabs.all { (it.layerId to it.celId) in expected.recorded.planes }) {
            "Native slab changes need a physical slab owner adapter"
        }
        val projection = expected.baseTransferProof?.let {
            PromotedBaseProjection.prepare(expected.recorded.planes, step, direction, expected.cursor,
                expected.legacyBaseSteps, expected.promotedBases, expected.promotedSharedCels)
        }
        val nativeChanges = step.changes.filter { change -> projection?.bridgedChanges?.none { it === change } != false }
        val nextLayers = LinkedHashMap(expected.nativeLayers)
        val changedOwners = LinkedHashSet<String>()
        val targets = HashSet<Triple<String, String?, Long>>()
        val retiredProjection = LinkedHashSet<Int>()
        val currentOwners = activeTextureOwners() + expected.recorded.planes.values.flatMap { cel ->
            cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
        }
        if (direction == RecordedScene.Direction.NEW) require(step.slabs.all { change ->
            change.after?.texture?.let { it != 0 && it !in currentOwners } ?: true
        }) { "A new physical slab must be a fresh caller-owned source" }
        fun detachOwner(owner: Layer): Layer = if (changedOwners.add(owner.id)) {
            retiredProjection.addAll(owner.projected.values)
            detachedNativeLayer(owner, expected.recorded.planes.keys.filter { it.first == owner.id }
                .map { it.second }.toSet()).also { nextLayers[owner.id] = it }
        } else nextLayers.getValue(owner.id)
        // Raw/slab/base edits invalidate derived region projections, preserving physical placeholders.
        val recordedOwners = (step.lines.map { it.layerId } + step.slabs.map { it.layerId } +
            projection?.bridgedChanges.orEmpty().map { it.layerId }).toSet()
        recordedOwners.forEach { detachOwner(expected.nativeLayers[it] ?: error("Missing recorded paint owner")) }
        val allowLegacySharedAlias = projection != null && direction != RecordedScene.Direction.NEW &&
            expected.legacyBaseSteps.any { it === step }
        for (change in nativeChanges) {
            val owner = nativeStepOwner(change, expected, allowLegacySharedAlias)
            val cel = nativeHistoryCel(owner, change.celId)
            require(targets.add(Triple(change.layerId, cel, change.key))) {
                "A joint native batch cannot repeat a physical target"
            }
            val before = if (direction == RecordedScene.Direction.UNDO) change.after else change.before
            require(nativeStepTiles(owner, change)[change.key] == before) {
                "Native history no longer matches its physical source endpoint"
            }
            if (direction == RecordedScene.Direction.NEW) {
                require(change.after == null || change.after !in currentOwners) {
                    "A new native endpoint must be a fresh caller-owned source"
                }
            }
            val target = detachOwner(owner)
            val store = MediaStores.parse(change.layerId)?.let { (_, name) -> payload(target, name, cel) }
                ?: planeTiles(target, cel)
            val after = if (direction == RecordedScene.Direction.UNDO) change.before else change.after
            if (after == null) store.remove(change.key) else store[change.key] = after
        }
        val nextAgreements = HashMap(expected.agreements)
        val payloadTargets = nativeChanges.mapNotNull { change ->
            MediaStores.parse(change.layerId)?.let { Triple(it.first,
                nativeHistoryCel(expected.nativeLayers.getValue(it.first), change.celId), change.key) }
        }.toSet()
        for (change in nativeChanges) {
            val ownerId = MediaStores.parse(change.layerId)?.first ?: change.layerId
            val target = nextLayers.getValue(ownerId)
            val cel = nativeHistoryCel(target, change.celId)
            val at = Triple(ownerId, cel, change.key)
            val stores = if (cel == null) target.floats else target.celFloats[cel]
            val replaced = (if (direction == RecordedScene.Direction.UNDO) change.after else change.before) ?: NO_LOOK
            if (MediaAgreement.agrees(stores?.values?.any { change.key in it } == true, at in payloadTargets, replaced, expected.agreements[at])) {
                nextAgreements[at] = (if (cel == null) target.tiles else target.cels[cel])?.get(change.key) ?: NO_LOOK
            } else nextAgreements.remove(at)
        }
        val protected = persistentNativeTextures(nextLayers)
        val residentMedia = nextLayers.values.sumOf { layer -> layer.planes().sumOf { (_, stores) ->
            stores.entries.sumOf { (name, tiles) -> tiles.size.toLong() * MediaStores.tileBytes(size, name) }
        } }
        if (direction == RecordedScene.Direction.NEW && residentMedia > mediaBudgetBytes)
            throw MediaRoomException("There is no room for these media tiles")
        val previousPending = recordedPendingTileBytes
        val pendingPhysical = physicalContextEpoch
        val pending = LinkedHashMap(previousPending)
        fun pendingEndpoint(texture: Int?, bytesPerTexel: Long) {
            if (texture == null) return
            require(texture != 0) { "A pending paint endpoint must be a real texture" }
            val bytes = Math.multiplyExact(Math.multiplyExact(size.toLong(), size.toLong()), bytesPerTexel)
            pending[texture] = maxOf(pending[texture] ?: 0L, bytes)
        }
        step.changes.forEach { change ->
            val store = MediaStores.parse(change.layerId)?.second
            val bytes = if (store != null && store != MediaStores.GROUND) MediaStores.BYTES_PER_TEXEL.toLong() else 4L
            pendingEndpoint(change.before, bytes)
            pendingEndpoint(change.after, bytes)
        }
        step.slabs.forEach { change ->
            pendingEndpoint(change.before?.texture, 4L)
            pendingEndpoint(change.after?.texture, 4L)
        }
        recordedPendingTileBytes = pending
        try {
        // Native-only steps also need admission; they can invoke no renderer callbacks.
        recordedWorkingTileBudgetBytes?.let { budget ->
            recordedWorkingTiles.admit(pendingPhysical, recordedWorkingTileBytes(), 0L, budget)
        }
        val staged = if (projection == null) scene.stageJoint(step, direction, frozen, frozenAssets)
            else scene.stageJointProjected(expected, step, direction, frozen, frozenAssets)
        staged.use { proposal ->
            validateRecordedPhysicalDisplay(proposal.candidateState)
            val remainingSteps = proposal.historyProposal.cursor.undoSteps + proposal.historyProposal.cursor.redoSteps
            val next = PublishedPaintState(nextLayers, nextAgreements, expected.document, expected.paper, proposal.candidateState,
                proposal.historyProposal.cursor, expected.graphicsEpoch, protected, scene, expected.promotedBases,
                expected.legacyBaseSteps.filter { old -> remainingSteps.any { it === old } }.toSet(), expected.baseTransferProof)
            val retiredNative = (retiredProjection + proposal.historyProposal.retirements).toList()
            if (!proposal.canPublish() || publishedPaint !== expected || graphicsEpoch != expected.graphicsEpoch ||
                (direction == RecordedScene.Direction.NEW && residentMedia > mediaBudgetBytes)) return false
            publishedPaint = next // One publication for native sources, records, agreements and the complete cursor.
            proposal.adoptAfterPublication()
            proposal.releaseRetiredAfterPublication()
            for (texture in retiredNative) {
                if (graphicsEpoch != expected.graphicsEpoch) break
                recycleLayerTex(texture)
            }
            return true
        }
        } finally {
            recordedPendingTileBytes = if (physicalContextEpoch == pendingPhysical) previousPending else emptyMap()
        }
    }

    /** Source-unit copies and their history publish together; no native endStroke or look flattening. */
    internal fun bakeRecordedLines(addresses: Set<LineAddress>): Boolean {
        val expected = checkNotNull(publishedPaint) { "Recorded bake needs the bound artwork" }
        val physical = physicalContextEpoch
        check(ready && !resettingJointPaint && !forgettingGraphicsContext && !strokeInProgress &&
            !wcFading && !mediaStrokeInProgress && framePreviews.isEmpty() && tileBoardId == null) {
            "Finish paint and playback before baking recorded sources"
        }
        val scene = expected.coordinator
        scene.stageJointBake(expected, addresses).use { proposal ->
            validateRecordedPhysicalDisplay(proposal.candidateState)
            val remainingSteps = proposal.historyProposal.cursor.undoSteps + proposal.historyProposal.cursor.redoSteps
            val next = PublishedPaintState(expected.nativeLayers, expected.agreements, expected.document,
                expected.paper, proposal.candidateState, proposal.historyProposal.cursor, expected.graphicsEpoch,
                expected.protectedTextures, scene, expected.promotedBases,
                expected.legacyBaseSteps.filter { old -> remainingSteps.any { it === old } }.toSet(), expected.baseTransferProof)
            val retiredHistory = proposal.historyProposal.retirements.toList()
            if (!proposal.canPublish() || publishedPaint !== expected || physicalContextEpoch != physical ||
                graphicsEpoch != expected.graphicsEpoch) return false
            publishedPaint = next
            proposal.adoptAfterPublication()
            proposal.releaseRetiredAfterPublication()
            for (texture in retiredHistory) {
                if (!ready || forgettingGraphicsContext || physicalContextEpoch != physical || graphicsEpoch != expected.graphicsEpoch) break
                recycleLayerTex(texture)
            }
            return true
        }
    }

    /**
     * Internal GL-thread source snapshot, not the raster View save route. Reads physical native
     * stores/slabs and authoritative line-only looks from ONE actual root; never a viewport
     * projection as paint. Cold unmeasured line indexes refuse without replay or root mutation.
     */
    internal fun snapshotJointRecordedArtwork(): JbContents {
        val expected = checkNotNull(publishedPaint) { "A recorded source snapshot needs the actual bound artwork" }
        val physical = physicalContextEpoch
        val scene = expected.coordinator
        check(ready && !forgettingGraphicsContext && !resettingJointPaint && !preparingPlainPromotion &&
            !strokeInProgress && !wcFading && !mediaStrokeInProgress && framePreviews.isEmpty() && tileBoardId == null) {
            "Finish painting and playback before a recorded source snapshot"
        }
        scene.checkSnapshotPublication(expected)
        require(expected.recorded.planes.all { (at, cel) -> cel.records.isEmpty() ||
            expected.nativeLayers[at.first]?.plan?.frames.isNullOrEmpty() }) {
            "Regional recorded lines need their captured physical clipping contract before a new source save"
        }
        val document = checkNotNull(expected.document) { "Recorded sources need complete document identities before saving" }
        require(DocOps.validate(document).isEmpty() && document.layers.map { it.id }.toSet() == expected.nativeLayers.keys &&
            document.layers.all { it.kind.hasPixels && it.animatedIn == null } &&
            document.brushes.all { it in expected.recorded.brushes }) { "The document does not describe every native paint owner and frozen definition" }
        for (meta in document.layers) {
            val owner = expected.nativeLayers.getValue(meta.id)
            val shared = meta.sharedCelId ?: meta.cels.singleOrNull()?.id
            require(owner.id == meta.id && !owner.isMask && shared != null && owner.sharedCel == shared && owner.cels[shared] === owner.tiles &&
                owner.cels.keys == meta.cels.map { it.id }.toSet() && ((owner.mask != null) == (meta.mask != null)) &&
                owner.celFloats.keys.all { it != shared && it in owner.cels } &&
                owner.planes().all { (_, stores) -> stores.keys.all { it in MediaStores.PAYLOAD } } &&
                owner.mask?.let { mask -> mask.planes().all { (_, stores) -> stores.values.all { it.isEmpty() } } &&
                    mask.cels.values.all { it === mask.tiles || it.isEmpty() } } != false) {
                "Snapshot physical cels or masks do not match document identities"
            }
            for (cel in meta.cels) {
                val at = meta.id to cel.id.takeUnless { it == shared }
                if (at in expected.recorded.planes) {
                    val pixels = if (at.second == null) owner.tiles else owner.cels.getValue(cel.id)
                    val payload = if (at.second == null) owner.floats else owner.celFloats[cel.id]
                    require(pixels.isEmpty() && payload.orEmpty().values.all { it.isEmpty() }) {
                        "Recorded source snapshots cannot omit native paint or media on their planes"
                    }
                }
            }
        }
        val slabNames = expected.recorded.planes.values.flatMap { cel ->
            cel.slabs.values.flatMap { stack -> stack.map { it.value.texture } }
        }
        val forbidden = ownedNativeTextures(expected.nativeLayers) + expected.cursor.heldTextures() +
            expected.recorded.cacheTextures() + freeLayerTex + freeStrokeTex + freeSmudgeTex + freeFloatTex +
            listOfNotNull(clearTex, whiteTex, thumbTex, tuftPaperTex, lookTexture, surfaceTexture, fluidTexture,
                look.tipGrainTex, look.paperGrainTex, look.fluidTexture, compositor.target, compositor.backdrop,
                boardCompositor.target, boardCompositor.backdrop) + grains.heldTextureHandles() + sampledMasks.heldTextureHandles() + dualMasks.heldTextureHandles() +
            boardPreview.heldTextureHandles() + paperBackground.heldTextureHandles() + wcPass?.heldTextureHandles().orEmpty() +
            wcLineRenderer?.heldTextureHandles().orEmpty()
        require(slabNames.distinct().size == slabNames.size && slabNames.none { it == 0 || it in floatNames || it in forbidden }) {
            "Snapshot slabs must retain exclusive physical RGBA8 source ownership"
        }
        validateRecordedPhysicalDisplay(expected.recorded)
        val metadata = document.copy(layers = document.layers.map { meta ->
            val owner = expected.nativeLayers.getValue(meta.id)
            meta.copy(name = owner.name, visible = owner.visible, opacity = owner.opacity, blend = owner.blend, clip = owner.clip, locked = owner.locked, text = owner.text)
        })
        fun current() {
            check(publishedPaint === expected && physicalContextEpoch == physical && !forgettingGraphicsContext && ready) {
                "Artwork or graphics changed during physical source snapshot"
            }
        }
        fun nativeStore(id: String, cel: String): Map<Long, Int> {
            val meta = document.layers.single { it.id == id }
            val owner = expected.nativeLayers.getValue(id)
            if (meta.mask?.id == cel) return checkNotNull(owner.mask).tiles
            val shared = meta.sharedCelId ?: meta.cels.singleOrNull()?.id
            return if (cel == shared) owner.tiles else owner.cels.getValue(cel)
        }
        fun rgba(texture: Int): ByteArray? {
            current(); require(texture != 0 && texture !in floatNames) { "Physical paint needs its native RGBA8 source" }
            val bytes = readTextureTile(texture); current(); return bytes
        }
        current()
        val snapshot = RecordedSnapshot.capture(metadata, expected.recorded.planes, scene.brushes,
            readTexture = ::rgba,
            keys = { id, cel -> current(); nativeStore(id, cel).keys.toList() },
            read = { id, cel, key -> nativeStore(id, cel)[key]?.let(::rgba) },
            expectedLookKeys = expected.recorded.savedKeys.mapValues { it.value.toList() },
            lookRead = { id, cel, key -> expected.recorded.looks[id to cel]?.get(key)?.let(::rgba) },
            paper = expected.paper,
            mediaKeys = { id, cel ->
                current(); val owner = expected.nativeLayers.getValue(id)
                val stores = if (cel == owner.sharedCel) owner.floats else owner.celFloats[cel].orEmpty()
                stores.mapValues { it.value.keys.toList() }
            },
            mediaRead = { id, cel, store, key ->
                current(); val owner = expected.nativeLayers.getValue(id)
                val bytes = readMediaTile(id, store, key, cel.takeUnless { it == owner.sharedCel })
                current(); bytes
            }, brushAssets = expected.recorded.brushAssets)
        current(); scene.checkSnapshotPublication(expected); current()
        return snapshot
    }

    /** Undo's half of a stack step: back to [target], every layer that survives keeping how it is shown or hidden. */
    private fun restoreStack(target: LayerStack) {
        applyStack(stack(null).restoring(target))
        activeHint = target.activeId
    }


    // ── media payloads (MEDIA_ENGINE_PLAN §4, M5.3c; R51 and JB-2.40) ────────
    //
    // Pencil, watercolour and oil are a payload on the tiles of an ordinary layer they touched, beside its RGBA8 look:
    // `<id>#p0 #p1 #paper #w0 #w1` ([MediaStores]), RGBA16F tiles from their own pool, and `<id>#g`, the ground (RGBA8,
    // the look's own pool), owned and released exactly like look tiles (UndoLog sizes and recycles each by its kind).
    // Until JB-2.40 slice 3 a payload is per layer, never per cel ([payload] is the one place that changes).
    //
    // Copy-on-write, as endStroke does for paint: [writableMediaTiles] swaps a fresh copy in before the first write to a
    // tile, and the old texture IS the undo snapshot. During a stroke the copies join the stroke's step ([endMediaStroke]);
    // after pen-up (running water) they join whatever media step is on top, or a fresh water step (the Lead's rule).

    /** The look tiles keep the layer's own id; [writableMediaTiles] calls them this. */
    val mediaLook: String get() = MEDIA_LOOK

    /** Called after undo or redo put media tiles back, with each media layer's restored tile keys: stop its simulation and reload. */
    var onMediaRestored: ((layerId: String, plane: String?, keys: Set<Long>) -> Unit)? = null

    /**
     * The ceiling on resident media state (the Lead's rule, [LayerBudget.mediaBudgetBytes]); the app sets it from the phone's
     * memory. A write that would pass it is refused in words ([MediaRoomException]) before anything is swapped.
     */
    var mediaBudgetBytes: Long = Long.MAX_VALUE

    /** What the engine holds, in a line, for the record of a tile failure (diag/TileIncidents.context). GL thread. */
    fun incidentContext(): String = "layers ${layers.size}, look tiles about ${layers.values.sumOf { l -> l.tiles.size + l.cels.values.sumOf { c -> if (c === l.tiles) 0 else c.size } }}, " +
        "paint room ${mediaResidentBytes() shr 20} of ${mediaBudgetBytes shr 20} MB, free pools ${freeLayerTex.size}/${freeFloatTex.size}/${freeStrokeTex.size}, undo steps ${undo.undoDepth}"

    /**
     * ATL-j: the sentence to say instead of starting a stroke when the drawing is already as big as the phone can open again
     * ([LayerBudget.reopenPictureLimit]), else null. Counts picture tiles; cheap below 600 tiles. GL thread.
     */
    fun reopenRoomRefusal(): String? {
        val pictures = layers.values.sumOf { l -> l.tiles.size + l.cels.values.sumOf { c -> if (c === l.tiles) 0 else c.size } }
        if (pictures < 600 || !LayerBudget.reopenLineOn) return null
        return if (pictures > LayerBudget.reopenPictureLimit(Runtime.getRuntime().maxMemory())) LayerBudget.reopenFullMessage() else null
    }

    /** Bytes of media payload the layers hold now, every plane (undo snapshots are the undo budget's business). */
    fun mediaResidentBytes(): Long = layers.values.sumOf { l ->
        l.planes().sumOf { (_, p) -> p.entries.sumOf { (store, tiles) -> tiles.size.toLong() * MediaStores.tileBytes(size, store) } }
    }

    /**
     * JB-2.40 slice 3, the PLANE a media write lands on: null for the layer's shared plane (its [Layer.tiles], which is also
     * the shared cel), else the frame cel's id. Undo changes carry a cel id the same way ([UndoLog.TileChange.celId]).
     */
    private fun planeOf(layer: Layer, celId: String?): String? = if (celId == null || celId == layer.sharedCel) null else celId

    /**
     * The plane a document cel of [layerId] is: null for its shared cel, else the cel id (saving and loading address cels).
     *
     * From 2026-10-11 to 11-15 this read `layers[layerId]?.let { planeOf(it, celId) } ?: celId`: the shared plane's null was
     * taken for "no such layer" and the cel id handed back, so a save listed the paint stores of a frame plane that does not
     * exist and wrote none for any ordinary layer. Drawings saved in that time open as pictures with their paint set.
     */
    fun mediaPlaneOfCel(layerId: String, celId: String): String? {
        val layer = layers[layerId] ?: return celId
        return planeOf(layer, celId)
    }

    private fun floatsOf(layer: Layer, plane: String?): HashMap<String, HashMap<Long, Int>> =
        if (plane == null) layer.floats else layer.celFloats.getOrPut(plane) { HashMap() }

    /** The look tiles of [plane]: the layer's tiles for the shared plane, the frame cel's own store otherwise. */
    private fun looksOf(layer: Layer, plane: String?): HashMap<Long, Int> = if (plane == null) layer.tiles else layer.cels.getOrPut(plane) { HashMap() }

    /**
     * The plane a media stroke starting at document ([docX], [docY]) on [layerId] paints: the frame cel the layer's board
     * plan puts there (pixel-exact, as a stamp stroke's slices), else the shared plane. A media stroke stays on that one
     * plane, so on an animation board it paints the current frame and stops at the board's edge (R50: a frame is the
     * board's rectangle only).
     */
    fun mediaPlaneAt(layerId: String, docX: Double, docY: Double): String? {
        val layer = layers[layerId] ?: return null
        val plan = layer.plan ?: return null
        if (plan.frames.isEmpty()) return null
        val tx = kotlin.math.floor(docX / size).toInt(); val ty = kotlin.math.floor(docY / size).toInt()
        val lx = (docX - tx * size).toInt().coerceIn(0, size - 1); val ly = (docY - ty * size).toInt().coerceIn(0, size - 1)
        val slice = plan.tileSlices(Tiles.key(tx, ty)).firstOrNull { s -> lx >= s.rect.x && lx < s.rect.x + s.rect.w && ly >= s.rect.y && ly < s.rect.y + s.rect.h }
        return planeOf(layer, slice?.plane?.celId)
    }

    /** The one place a payload store is addressed (the Lead, for JB-5.20's slabs): [layer]'s [store] on [plane], by tile. */
    private fun payload(layer: Layer, store: String, plane: String? = null): HashMap<Long, Int> = floatsOf(layer, plane).getOrPut(store) { HashMap() }

    /** True where [layerId] has a payload on tile [key] of [plane]: some store of it holds that tile. */
    fun hasPayload(layerId: String, key: Long, plane: String? = null): Boolean =
        layers[layerId]?.let { l -> (if (plane == null) l.floats else l.celFloats[plane])?.values?.any { key in it } } == true

    /** A fresh tile for [store]: the ground is RGBA8 from the look's pool, the rest RGBA16F. */
    private fun newPayloadTile(store: String): Int = if (store == MediaStores.GROUND) newLayerTile() else newFloatTile()

    /** Told when the requirement 5 net catches something (the view logs it): a write that bypassed the funnel. */
    var onMediaWarning: ((String) -> Unit)? = null

    /** Called with the tiles a plain write changed (a stroke, a fill, a board edit), by layer: the media window reloads them. */
    var onLookWritten: ((layerId: String, plane: String?, keys: Set<Long>) -> Unit)? = null

    /**
     * JB-2.40 slice 1, the floor of requirement 4: a plain write that changed the look of a tile with a payload drops that
     * tile's whole payload, ground included, in the same undo step, so nothing renders the old paint over the new pixels.
     * Lossy, never wrong: a tile without a payload has its look as its ground, so the next media touch starts from
     * exactly what the write left. Every plain writer reaches here (endStroke, replaceTiles, applyBoardChange); slice 2
     * puts the per-pixel bake in its place. Returns the changes to add to the write's step.
     */
    internal fun settlePlainWrites(changes: Collection<UndoLog.TileChange<Int>>): List<UndoLog.TileChange<Int>> {
        requireLocalPaint()
        val out = ArrayList<UndoLog.TileChange<Int>>()
        val written = LinkedHashMap<Pair<String, String?>, HashSet<Long>>()
        for (c in changes) {
            if (c.before == c.after || MediaStores.isMediaStore(c.layerId)) continue
            val layer = layers[c.layerId] ?: continue   // a mask's store is not a layer, and has no payload
            val plane = planeOf(layer, c.celId)
            written.getOrPut(c.layerId to plane) { HashSet() }.add(c.key)
            for ((store, tiles) in (if (plane == null) layer.floats else layer.celFloats[plane]).orEmpty()) {
                val tex = tiles.remove(c.key) ?: continue
                out.add(UndoLog.TileChange(MediaStores.id(c.layerId, store), c.key, tex, null, plane))
            }
            agreedLook.remove(Triple(c.layerId, plane, c.key))
        }
        // The window holds a copy of these looks as the ground of tiles with no payload, so it hears of every one.
        onLookWritten?.let { listener -> for ((at, keys) in written) listener(at.first, at.second, keys) }
        return out
    }

    // Requirement 5, the net under the funnel: the look texture each payload tile last agreed with, per plane. Media and
    // look written together agree (a media write, a load, a step that carries both); a look that changed any other way did
    // not, and its payload goes at the next window load ([dropStalePayload]) rather than render over the new pixels.
    private var localAgreedLook = HashMap<Triple<String, String?, Long>, Int>()
    private val agreedLook: HashMap<Triple<String, String?, Long>, Int>
        get() = publishedPaint?.agreements ?: localAgreedLook

    private fun agree(layerId: String, key: Long, plane: String? = null) {
        val layer = layers[layerId]
        agreedLook[Triple(layerId, plane, key)] = (if (plane == null) layer?.tiles else layer?.cels?.get(plane))?.get(key) ?: NO_LOOK
    }

    private fun forgetAgreements(layerId: String) { agreedLook.keys.removeAll { it.first == layerId } }

    /**
     * The tiles (layer, plane, key) whose pencil, watercolour and oil state a save should keep, when all of it is more than
     * [budgetBytes]: the most recently painted first, until the budget is spent. Null = all of it fits. The others are saved
     * as their picture alone and open as set paint, as paint the room has set does ([setOldMedia]): what a save reads back
     * and writes has to stay small enough to finish (a full room took 2 s of readback and 19 s of writing on the Note 9,
     * 2026-11-15). Tiles painted before this drawing was opened carry no time and count as oldest.
     */
    fun mediaTilesToSave(budgetBytes: Long): Set<Triple<String, String?, Long>>? {
        val all = ArrayList<MediaRoom.Tile>()
        for (l in layers.values) for ((plane, stores) in l.planes()) {
            val bytes = HashMap<Long, Long>()
            for ((store, tiles) in stores) for (k in tiles.keys) bytes[k] = (bytes[k] ?: 0L) + MediaStores.tileBytes(size, store)
            for ((k, b) in bytes) all += MediaRoom.Tile(l.id, plane, k, b, mediaWritten[Triple(l.id, plane, k)] ?: 0L)
        }
        return MediaRoom.newestWithin(all, budgetBytes)
    }

    /** After a load: every payload agrees with the look the file put beside it. */
    fun agreeAllPayloads() {
        requireLocalPaint()
        agreedLook.clear()
        mediaWritten.clear()
        for (l in layers.values) for ((plane, p) in l.planes()) for (key in p.values.flatMap { it.keys }.toSet()) agree(l.id, key, plane)
    }

    /**
     * Undo or redo put [changes] back. A look restored together with its tile's payload agrees with it; a look restored
     * alone over a payload does not (it came from a write that bypassed the funnel), and that payload is stale. A payload
     * restored alone: [MediaAgreement.agreesAlone]. [takesBack]: [changes] go forward but undo a step ([takeBackNewest]).
     */
    private fun reconcileAgreements(changes: List<UndoLog.TileChange<Int>>, forward: Boolean, takesBack: Boolean = !forward) {
        val withPayload = changes.mapNotNull { c -> MediaStores.parse(c.layerId)?.let { Triple(it.first, c.celId, c.key) } }.toSet()
        for (c in changes) {
            if (MediaStores.isMediaStore(c.layerId)) continue
            val layer = layers[c.layerId] ?: continue
            val plane = planeOf(layer, c.celId)
            val at = Triple(c.layerId, plane, c.key)
            val replaced = (if (forward) c.before else c.after) ?: NO_LOOK
            if (MediaAgreement.agrees(hasPayload(c.layerId, c.key, plane), at in withPayload, replaced, agreedLook[at])) {
                agree(c.layerId, c.key, plane)
            } else agreedLook.remove(at)
        }
        val withLook = changes.filterNot { MediaStores.isMediaStore(it.layerId) }.mapTo(HashSet()) { Triple(it.layerId, it.celId, it.key) }
        val alone = LinkedHashMap<Triple<String, String?, Long>, HashMap<String, Boolean>>()   // store -> it held a tile before this move
        for (c in changes) {
            val (owner, store) = MediaStores.parse(c.layerId) ?: continue
            if (Triple(owner, c.celId, c.key) in withLook) continue
            alone.getOrPut(Triple(owner, c.celId, c.key)) { HashMap() }[store] = (if (forward) c.before else c.after) != null
        }
        for ((tile, stores) in alone) {
            val (owner, cel, key) = tile
            val layer = layers[owner] ?: continue
            val plane = planeOf(layer, cel)
            if (Triple(owner, plane, key) in agreedLook) continue
            val had = stores.values.any { it } || floatsOf(layer, plane).any { (store, tiles) -> store !in stores && key in tiles }
            if (MediaAgreement.agreesAlone(hasPayload(owner, key, plane), !takesBack, had)) agree(owner, key, plane)
        }
    }

    /** The stores of [keys] may not hold what their looks show: the next load drops them (requirement 5) and the looks stand. */
    fun distrustLooks(layerId: String, keys: Collection<Long>, plane: String? = null) {
        for (k in keys) agreedLook.remove(Triple(layerId, plane, k))
    }

    /**
     * Requirement 5: of [keys], the tiles of [layerId]'s [plane] whose payload no longer agrees with their look lose the
     * payload (lossy, never wrong; logged, because only a write that bypassed the funnel gets here). Inside a media stroke
     * the drop joins its step; otherwise it is a step of its own. Returns the keys dropped.
     */
    fun dropStalePayload(layerId: String, keys: Collection<Long>, plane: String? = null): Set<Long> {
        requireLocalPaint()
        val layer = layers[layerId] ?: return emptySet()
        val looks = if (plane == null) layer.tiles else layer.cels[plane].orEmpty()
        val stale = keys.filter { k -> hasPayload(layerId, k, plane) && agreedLook[Triple(layerId, plane, k)] != (looks[k] ?: NO_LOOK) }
        if (stale.isEmpty()) return emptySet()
        val never = stale.count { agreedLook[Triple(layerId, plane, it)] == null }
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        for (k in stale) {
            for ((store, tiles) in floatsOf(layer, plane)) tiles.remove(k)?.let { changes.add(UndoLog.TileChange(MediaStores.id(layerId, store), k, it, null, plane)) }
            agreedLook.remove(Triple(layerId, plane, k))
        }
        onMediaWarning?.invoke("dropped the media of ${stale.size} tile(s) of $layerId: their pixels changed outside the media funnel" +
            " (never agreed $never, look moved ${stale.size - never}; ${stale.joinToString(" ") { "${it shr 32},${it.toInt()}" }})")
        val stroke = mediaStroke
        // One change per tile in a stroke (MediaStrokeChanges): a texture this stroke made is ended, not dropped again.
        if (stroke != null) MediaStrokeChanges.addDrops(stroke, changes).forEach(::recycleLayerTex) else undo.push(UndoLog.Step(changes))
        return stale.toSet()
    }

    private var mediaStroke: ArrayList<UndoLog.TileChange<Int>>? = null
    private val mediaStrokeHeld = HashSet<Triple<String, String?, Long>>()

    val mediaStrokeInProgress: Boolean get() = mediaStroke != null

    /**
     * SEL-i: the paint selection realistic paint is kept inside, taken from [paintClip] when a media stroke begins and held
     * while that stroke's water still runs (MediaClipProbe). Null: the media paints freely. GL thread.
     */
    @Volatile var mediaClip: cc.joycreator.joybrush.core.select.SelectionMask? = null
        private set
    val mediaClipped: Boolean get() = mediaClip != null

    /** Told (GL thread) when realistic paint lets go of a paint selection: its stroke and its water are done with it. */
    var onMediaClipReleased: (() -> Unit)? = null

    /** The media canvas: [mask] is what realistic paint keeps to now (null: let go, once its water has stopped). */
    fun holdMediaClip(mask: cc.joycreator.joybrush.core.select.SelectionMask?) {
        val was = mediaClip
        mediaClip = mask
        if (was != null && mask == null) onMediaClipReleased?.invoke()
    }

    fun beginMediaStroke() {
        requireLocalPaint()
        if(clipMovePreview != null) setClipMovePreview(null,null)
        settleWatercolourFade()
        check(mediaStroke == null && !strokeInProgress) { "a media stroke inside another stroke would be undone out of order" }
        mediaStroke = ArrayList()
        mediaStrokeHeld.clear()
    }

    /**
     * A media stroke given up (a second finger, a cancelled gesture): every tile it changed goes back to before it, the
     * textures it made are let go, and NO step is pushed, so redo survives, as a cancelled plain stroke. The media canvas
     * reloads from the restored tiles ([onMediaRestored]). Returns how many tiles it put back.
     */
    fun cancelMediaStroke(): Int {
        requireLocalPaint()
        val changes = mediaStroke ?: return 0
        mediaStroke = null
        mediaStrokeHeld.clear()
        if (changes.isEmpty()) return 0
        for (c in changes.asReversed()) {
            put(c.layerId, c.key, c.before, c.celId)
            c.after?.let { if (it != c.before) recycleLayerTex(it) }
        }
        reconcileAgreements(changes, forward = false)
        reportMediaRestored(changes)
        return changes.size
    }

    /** Pushes the stroke's step (one press, one step). Returns how many tiles it changed. */
    fun endMediaStroke(): Int {
        requireLocalPaint()
        val changes = mediaStroke ?: return 0
        mediaStroke = null
        mediaStrokeHeld.clear()
        if (changes.isEmpty()) return 0
        // K26: on a plane holding editable lines, the paint the stroke left on crossed tiles goes in as slabs, in this step.
        var slabs = try { mediaLineSlabs(changes) } catch (e: Throwable) {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("pencil/oil among lines: the slab could not be made, the paint stays as pixels", e)
            emptyList()
        }
        if (slabs.isNotEmpty()) try { applyItemChanges(slabs, emptyList(), forward = true) } catch (e: Throwable) {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("pencil/oil among lines: the slab could not be kept, the paint stays as pixels", e)
            slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            slabs = emptyList()
        }
        undo.push(UndoLog.Step(changes, slabs = slabs))
        if (slabs.isNotEmpty()) mediaSlabsMade++
        return changes.size
    }

    /**
     * K26: draws the media paint of the given tiles over the bare paper (its ground left out) into the textures `target(key)`
     * hands out, and returns the paper colour (sRGB), or null when it drew nothing (then the slab is the least coverage
     * alone). Set by the media canvas; its atlas still holds the stroke's paint when [endMediaStroke] asks.
     */
    var mediaPaintOnPaper: ((layerId: String, plane: String?, keys: Collection<Long>, target: (Long) -> Int) -> FloatArray?)? = null

    /** How many media strokes have ended by keeping their paint as slabs among lines (K26): the canvas republishes the lines. */
    var mediaSlabsMade = 0L
        private set

    /**
     * K26: the slabs that keep a finished pencil or oil stroke among a plane's editable lines ([MediaLineSlabs] decides which
     * tiles, and new or replaced). Each is the stroke's paint ALONE: [unmixTile] of the look tile it wrote and the ground
     * its paint lies on. The tile textures are not touched, so nothing on screen moves; the slab composes back to them
     * within half a byte. Nothing is applied to NativeLines here; the caller owns the new textures until it applies them.
     */
    private fun mediaLineSlabs(changes: List<UndoLog.TileChange<Int>>): List<UndoLog.SlabChange<Int>> {
        val looks = changes.filter { !MediaStores.isMediaStore(it.layerId) && it.after != null }
        if (looks.isEmpty()) return emptyList()
        val out = ArrayList<UndoLog.SlabChange<Int>>()
        try {
            for ((at, written) in looks.groupBy { it.layerId to it.celId }) {
                val layer = layers[at.first]?.takeIf { !it.isMask } ?: continue
                val plane = planeOf(layer, at.second)
                val lp = linePlane(layer, plane)
                if (!linesTakeMedia || !nativeLines.hasItems(lp)) continue
                val groundId = MediaStores.id(layer.id, MediaStores.GROUND)
                val grounds = payload(layer, MediaStores.GROUND, plane)
                val keys = written.map { it.key }
                val bornNow = changes.filter { it.layerId == groundId && it.celId == at.second && it.before == null }.mapTo(HashSet()) { it.key }
                keys.filterTo(bornNow) { grounds[it] == null }
                val plan = MediaLineSlabs.plan(keys, bornNow, { nativeLines.isCrossed(lp, it) }) { key ->
                    val top = nativeLines.seqsAt(lp, key).maxOrNull()
                    nativeLines.slabsAt(lp, key).firstOrNull { it.seq == top && it.op == "normal" }?.seq
                }
                var seq = -1L
                // The paint over the bare paper, so that where it covers a line its slab keeps the paint's own coverage
                // (deleting the line used to leave a pale gap through opaque oil, Note 9 12-17). Missing: least coverage.
                val onPaper = HashMap<Long, Int>()
                val paperRgb = try {
                    mediaPaintOnPaper?.invoke(layer.id, plane, plan.keys) { k -> newLayerTile().also { initializeTile(it, null, false); onPaper[k] = it } }
                } catch (e: Throwable) {
                    cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("pencil/oil among lines: the paint over the paper could not be drawn, least coverage kept", e)
                    null
                }
                try { for ((key, replace) in plan) {
                    val look = looksOf(layer, plane)[key] ?: continue
                    val unit = unmixTile(look, grounds[key] ?: clearTex, key, onPaper[key]?.takeIf { paperRgb != null }, paperRgb)
                    out += if (replace != null) {
                        val was = nativeLines.slabsAt(lp, key).first { it.seq == replace }
                        UndoLog.SlabChange(layer.id, at.second, key, replace, UndoLog.SlabValue(was.texture, "normal"), UndoLog.SlabValue(unit, "normal"))
                    } else {
                        if (seq < 0) seq = nativeLines.nextSeq(lp)
                        UndoLog.SlabChange(layer.id, at.second, key, seq, null, UndoLog.SlabValue(unit, "normal"))
                    }
                } } finally { onPaper.values.forEach(::recycleLayerTex) }
            }
        } catch (e: Throwable) {
            out.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        return out
    }

    private var unmixProg: GlProgram? = null

    /**
     * K26: the paint alone ([look] over [ground] undone, `jb_media_unmix.frag`), as a new tile the caller owns. With [onPaper]
     * (the paint over the bare paper) and [paper] (its colour), opaque paint over a line keeps its own coverage.
     */
    private fun unmixTile(look: Int, ground: Int, key: Long, onPaper: Int? = null, paper: FloatArray? = null): Int {
        val prog = unmixProg ?: GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_media_unmix.frag"), "media unmix").also { unmixProg = it }
        val out = newLayerTile()
        try {
            initializeTile(out, null, false)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
            attach(out)
            GLES30.glViewport(0, 0, size, size)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glDisable(GLES30.GL_BLEND)
            prog.use()
            val ox = (Tiles.tx(key) * size).toFloat(); val oy = (Tiles.ty(key) * size).toFloat()
            GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
            GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
            GLES30.glUniform2f(prog.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniform1i(prog.loc("u_look"), 0)
            GLES30.glUniform1i(prog.loc("u_ground"), 1)
            GLES30.glUniform1i(prog.loc("u_onPaper"), 2)
            val hasPaper = onPaper != null && paper != null
            GLES30.glUniform1f(prog.loc("u_hasPaper"), if (hasPaper) 1f else 0f)
            GLES30.glUniform3f(prog.loc("u_paper"), paper?.getOrNull(0) ?: 1f, paper?.getOrNull(1) ?: 1f, paper?.getOrNull(2) ?: 1f)
            GLES30.glBindVertexArray(tileVao)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, if (hasPaper) onPaper!! else clearTex)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ground)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0); GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, look)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glBindVertexArray(0)
            check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "Keeping the paint among the lines failed on the graphics card" }
        } catch (e: Throwable) {
            recycleLayerTex(out)
            throw e
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        return out
    }

    /**
     * The textures to write for [keys] of [layerId]'s [stores] ([MediaStores.ALL] names, or [mediaLook] for the look), each
     * copied-on-write the first time this step touches it. A missing tile starts empty: no paint, no crush, no water,
     * transparent look. Returns store → key → texture; write only these.
     */
    fun writableMediaTiles(layerId: String, keys: Collection<Long>, stores: Collection<String>, plane: String? = null): Map<String, Map<Long, Int>> {
        requireLocalPaint()
        val layer = layers[layerId] ?: error("no layer $layerId")
        // K26: realistic paint may write where editable lines or pixel slabs cross. Its look goes into the composed tile as on
        // a plain layer, and the stroke's end keeps its paint alone as a slab among the items ([mediaLineSlabs]). Recorded
        // artwork keeps the old guard (its history goes through its own publisher; the canvas freezes the lines first there).
        if (!linesTakeMedia) {
            val itemPlane = linePlane(layer, plane)
            check(!nativeLines.hasItems(itemPlane) || keys.none { nativeLines.isCrossed(itemPlane, it) }) {
                "Realistic paint can't go where editable lines are yet"
            }
        }
        val stroke = mediaStroke
        // Outside a stroke, the newest media step's changes by tile: a tile it holds is written in place, and one it
        // dropped (dried water, [dropMediaTiles]) is revived in that same change rather than snapshotted twice.
        val topHeld: Map<Triple<String, String?, Long>, UndoLog.TileChange<Int>> = if (stroke != null) emptyMap() else
            undo.newestExtendable()?.takeIf { MediaStores.isMediaStep(it) }?.changes?.associateBy { Triple(it.layerId, it.celId, it.key) } ?: emptyMap()
        val held: Set<Triple<String, String?, Long>> = stroke?.let { mediaStrokeHeld } ?: topHeld.keys
        val revived = ArrayList<UndoLog.TileChange<Int>>()
        val strokeRevived = HashMap<Int, UndoLog.TileChange<Int>>()
        // Refused before anything is swapped: past the ceiling the layer stops growing, it does not crash.
        val newBytes = stores.filter { it != MEDIA_LOOK }.sumOf { st ->
            keys.count { floatsOf(layer, plane)[st]?.containsKey(it) != true }.toLong() * MediaStores.tileBytes(size, st)
        }
        // Full: the oldest paint far from the pen sets (keeps its picture, lets its payload go) to make the room
        // ([MediaRoom]). Only when even that cannot is the write refused, as it always was.
        val set = if (newBytes > 0 && mediaResidentBytes() + newBytes > mediaBudgetBytes) {
            setOldMedia(layerId, plane, keys, mediaResidentBytes() + newBytes - mediaBudgetBytes, topHeld.keys)
                ?: throw MediaRoomException(LayerBudget.mediaFullMessage(mediaBudgetBytes))
        } else emptyList()
        // In a stroke the set tiles are part of its one step already; outside one they join the step this write joins.
        if (stroke != null && set.isNotEmpty()) {
            MediaStrokeChanges.addDrops(stroke, set).forEach(::recycleLayerTex)
            for (c in set) mediaStrokeHeld.remove(Triple(c.layerId, c.celId, c.key))
        }
        mediaClock++
        for (key in keys) mediaWritten[Triple(layerId, plane, key)] = mediaClock
        val fresh = ArrayList<UndoLog.TileChange<Int>>()
        val out = LinkedHashMap<String, Map<Long, Int>>()
        try {
            for (store in stores) {
                val look = store == MEDIA_LOOK
                require(look || store in MediaStores.PAYLOAD) { "unknown media store $store" }
                val storeId = if (look) layerId else MediaStores.id(layerId, store)
                val tiles = if (look) looksOf(layer, plane) else payload(layer, store, plane)
                val texes = LinkedHashMap<Long, Int>()
                for (key in keys) {
                    val now = tiles[key]
                    val tile = Triple(storeId, plane, key)
                    if (now != null && tile in held) { texes[key] = now; continue }
                    val after = if (look) newLayerTile() else newPayloadTile(store)
                    // A tile whose memory went ([repairLostTiles]) starts blank: one square, not the whole stroke.
                    val readable = now != null && tileReadable(now)
                    if (now != null && !readable) cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("$storeId tile ${key shr 32},${key.toInt()}: texture $now lost, started blank")
                    initializeTile(after, now.takeIf { readable }, false)
                    val dropped = topHeld[tile]
                    // A tile this stroke itself dropped (a stale payload, [dropStalePayload]) comes back in that same change.
                    val droppedHere = if (now == null && stroke != null) stroke.indexOfFirst { it.after == null && Triple(it.layerId, it.celId, it.key) == tile } else -1
                    if (droppedHere >= 0) strokeRevived[droppedHere] = UndoLog.TileChange(storeId, key, stroke!![droppedHere].before, after, plane)
                    else if (now == null && dropped != null) revived.add(UndoLog.TileChange(storeId, key, dropped.before, after, plane))
                    else fresh.add(UndoLog.TileChange(storeId, key, now, after, plane))
                    tiles[key] = after
                    texes[key] = after
                }
                out[store] = texes
            }
        } catch (e: Throwable) {
            // Put back what was swapped and free the copies: nothing half-done reaches the history.
            for (c in fresh.asReversed()) { put(c.layerId, c.key, c.before, c.celId); c.after?.let(::recycleLayerTex) }
            for (c in revived + strokeRevived.values) { put(c.layerId, c.key, null, c.celId); c.after?.let(::recycleLayerTex) }
            // Outside a stroke the set tiles are in no step yet: back where they were.
            if (stroke == null) for (c in set.asReversed()) put(c.layerId, c.key, c.before, c.celId)
            throw e
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        invalidateProjection(layer)
        // The media wrote these tiles' look and payload together: they agree. A payload the media writes to a tile that has
        // no agreement yet (a tile its reach touched but whose look it never redrew: still blank, or the pixels it took its
        // ground from) agrees with the look it was made over. Left unagreed, the next load took it for a write that bypassed
        // the funnel and dropped it: the owner's oil tiles that behaved differently from their neighbours (Note 9, 10-27).
        if (MEDIA_LOOK in stores) for (key in keys) agree(layerId, key, plane)
        else for (key in keys) if (Triple(layerId, plane, key) !in agreedLook) agree(layerId, key, plane)
        if (stroke != null) {
            for ((i, c) in strokeRevived) { stroke[i] = c; mediaStrokeHeld.add(Triple(c.layerId, c.celId, c.key)) }
            stroke.addAll(fresh)
            fresh.forEach { mediaStrokeHeld.add(Triple(it.layerId, it.celId, it.key)) }
        } else {
            if (revived.isNotEmpty()) check(undo.replaceInNewest(revived)) { "the step that dropped this water is no longer the newest" }
            MediaStores.recordWater(undo, set + fresh)
        }
        return out
    }

    /** When each payload tile was last written by the media, as a count of writes (not a clock): [MediaRoom] sets the oldest. */
    private val mediaWritten = HashMap<Triple<String, String?, Long>, Long>()
    private var mediaClock = 0L

    /**
     * The tiles of a layer's plane the media tool holds right now (its atlas or window), asked when room must be made: their
     * payload is never set under the tool, which would write it back without its ground. Set by the media canvas.
     */
    var mediaRoomKeep: ((layerId: String, plane: String?) -> Collection<Long>)? = null

    /**
     * True when the next few new media tiles would not fit the drawing's room without old paint setting: the media tool then
     * hands back what it only caches, so there is old paint to set (MediaAtlas.yieldForRoom).
     */
    fun mediaRoomTight(extraBytes: Long = 0L): Boolean =
        mediaBudgetBytes != Long.MAX_VALUE && mediaResidentBytes() + extraBytes + MediaRoom.slack(mediaBudgetBytes) > mediaBudgetBytes

    /** The room [MediaRoom.slack] keeps free: a write needing more than this at once is worth making room for ahead of it. */
    fun mediaRoomSlack(): Long = MediaRoom.slack(mediaBudgetBytes)

    /** The payload bytes a write of [stores] to [keys] of [layerId]'s [plane] would add: the tiles those stores do not have yet. */
    fun mediaNewBytes(layerId: String, keys: Collection<Long>, stores: Collection<String>, plane: String? = null): Long {
        val layer = layers[layerId] ?: return 0L
        val have = if (plane == null) layer.floats else layer.celFloats[plane]
        return stores.filter { it != MEDIA_LOOK }.sumOf { st -> keys.count { have?.get(st)?.containsKey(it) != true }.toLong() * MediaStores.tileBytes(size, st) }
    }

    /** Tiles whose paint has set to make room since this engine was made (bench, and the log). */
    var mediaTilesSet = 0
        private set

    /**
     * Makes [overBytes] of media room for a write to [keys] of [layerId]'s [plane] by setting old paint ([MediaRoom]): the
     * chosen tiles lose their payload, every store of it, and keep their look. Returns the changes (each `before` = the
     * texture, `after` = null) for the caller to put in its step, already applied to the layers; null when no choice of
     * tiles frees enough, and then nothing was touched.
     *
     * Not offered: tiles the tool holds (its atlas, its park), wet tiles unless nothing dry is left ([mediaRoomKeep]), the
     * tiles being written, and outside a stroke the tiles of the newest step ([held]), which later writes change in place.
     */
    private fun setOldMedia(layerId: String, plane: String?, keys: Collection<Long>, overBytes: Long,
                            held: Set<Triple<String, String?, Long>>): List<UndoLog.TileChange<Int>>? {
        val asked = keys.toSet()
        val offered = ArrayList<MediaRoom.Tile>()
        // Wet paint nobody is simulating (asleep in the stores: another layer's, or far behind the pen) is the last resort:
        // set, it stops where it is, looking exactly as it does now. Water that runs or waits in the tool's park is kept.
        val offeredWet = ArrayList<MediaRoom.Tile>()
        for (l in layers.values) for ((p, stores) in l.planes()) {
            if (stores.values.all { it.isEmpty() }) continue
            val kept = mediaRoomKeep?.invoke(l.id, p)?.toSet().orEmpty()
            val wet = HashSet<Long>()
            for (w in MediaStores.WATER) stores[w]?.let { wet.addAll(it.keys) }
            val bytes = HashMap<Long, Long>()
            for ((store, tiles) in stores) for (k in tiles.keys) bytes[k] = (bytes[k] ?: 0L) + MediaStores.tileBytes(size, store)
            for ((k, b) in bytes) {
                if (k in kept || (l.id == layerId && p == plane && k in asked)) continue
                if (held.isNotEmpty() && stores.keys.any { Triple(MediaStores.id(l.id, it), p, k) in held }) continue
                (if (k in wet) offeredWet else offered) += MediaRoom.Tile(l.id, p, k, b, mediaWritten[Triple(l.id, p, k)] ?: 0L)
            }
        }
        val chosen = MediaRoom.choose(offered, asked, overBytes, MediaRoom.slack(mediaBudgetBytes))
            ?: run {
            // Said through the view's hook, not the Android log: this path is also walked by the JVM tests.
            onMediaWarning?.invoke("media room full and nothing left to set: ${offered.size} dry and ${offeredWet.size} wet tiles offered, ${overBytes shr 10} KB short")
            return null
        }
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        for (t in chosen) {
            val stores = floatsOf(layers.getValue(t.layerId), t.plane)
            for ((store, tiles) in stores) tiles.remove(t.key)?.let { changes.add(UndoLog.TileChange(MediaStores.id(t.layerId, store), t.key, it, null, t.plane)) }
            mediaWritten.remove(Triple(t.layerId, t.plane, t.key))
        }
        mediaTilesSet += chosen.size
        // The Android log is not there in the JVM tests, which walk this path too.
        try { android.util.Log.i("JoyBrushMedia", "media room: ${chosen.size} old tiles set to make room (${chosen.sumOf { it.bytes } shr 20} MB); ${mediaTilesSet} so far") } catch (_: LinkageError) { }
        return changes
    }

    /**
     * Forgets [keys] of a water store where the water has dried (the Lead's rule: water stores exist only where wet), as
     * part of the newest media step, or a fresh water step. A tile that step made is simply gone from it; one that was
     * there before comes back on undo. Never during a media stroke: water dries between strokes, and the window waits.
     */
    fun dropMediaTiles(layerId: String, store: String, keys: Collection<Long>, plane: String? = null) {
        requireLocalPaint()
        require(store in MediaStores.WATER) { "only water dries away; $store stays" }
        check(mediaStroke == null) { "water is dropped between strokes, not during one" }
        val tiles = layers[layerId]?.let { (if (plane == null) it.floats else it.celFloats[plane])?.get(store) } ?: return
        val id = MediaStores.id(layerId, store)
        val topHeld = undo.newestExtendable()?.takeIf { MediaStores.isMediaStep(it) }?.changes?.associateBy { Triple(it.layerId, it.celId, it.key) }.orEmpty()
        val replaced = ArrayList<UndoLog.TileChange<Int>>()
        val fresh = ArrayList<UndoLog.TileChange<Int>>()
        for (key in keys) {
            val now = tiles.remove(key) ?: continue
            val held = topHeld[Triple(id, plane, key)]
            if (held != null) { replaced.add(UndoLog.TileChange(id, key, held.before, null, plane)); recycleLayerTex(now) }
            else fresh.add(UndoLog.TileChange(id, key, now, null, plane))
        }
        if (replaced.isNotEmpty()) check(undo.replaceInNewest(replaced)) { "the newest media step changed under a drop" }
        MediaStores.recordWater(undo, fresh)
    }

    /** The texture of one media tile as it stands (read only), or null where the store has none. */
    fun mediaTile(layerId: String, store: String, key: Long, plane: String? = null): Int? =
        layers[layerId]?.let { l -> if (store == MEDIA_LOOK) (if (plane == null) l.tiles else l.cels[plane])?.get(key) else (if (plane == null) l.floats else l.celFloats[plane])?.get(store)?.get(key) }

    /** Keys of every tile a media store has (sparse): for saving, and for the window to know what exists. */
    fun mediaTileKeys(layerId: String, store: String, plane: String? = null): List<Long> =
        layers[layerId]?.let { l -> (if (plane == null) l.floats else l.celFloats[plane])?.get(store)?.keys?.toList() } ?: emptyList()

    /** The frame planes of [layerId] that hold a payload (the shared plane is null and is not listed). */
    fun mediaFramePlanes(layerId: String): List<String> = layers[layerId]?.celFloats?.filterValues { p -> p.values.any { it.isNotEmpty() } }?.keys?.toList().orEmpty()

    /** True when [layerId] holds any float state: a media layer that has been painted. */
    fun hasMediaState(layerId: String): Boolean = layers[layerId]?.planes()?.any { (_, p) -> p.values.any { it.isNotEmpty() } } == true

    /**
     * One store tile for saving: [MediaStores.tileBytes] bytes of little-endian half floats ([HalfFloat]), RGBA, row 0 = the
     * tile's TOP document row (as [readTile]). Read back as full floats (the one readback ES 3 guarantees for a float
     * colour buffer) and rounded on the CPU. Read at a frame boundary (the Lead's rule: never mid-simulation). Null where
     * the store has no tile.
     */
    fun readMediaTile(layerId: String, store: String, key: Long, plane: String? = null): ByteArray? {
        require(store in MediaStores.PAYLOAD) { "unknown media store $store" }
        val tex = mediaTile(layerId, store, key, plane) ?: return null
        // The ground is RGBA8 like a look tile, and is read like one.
        if (store == MediaStores.GROUND) return readTextureTile(tex)
        return readStoreTexture(tex)
    }

    /** One RGBA16F store texture read back as [readMediaTile] gives it (little-endian half floats). GL thread. */
    private fun readStoreTexture(tex: Int): ByteArray {
        val buf = if (reuseMediaStaging) mediaStaging.also { it.clear() } else ByteBuffer.allocateDirect(size * size * 4 * 4).order(ByteOrder.nativeOrder())
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        attach(tex)
        try {
            check(GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE) { "media tile framebuffer is unavailable" }
            // The store is half floats and the file wants half floats. Where the driver hands a half-float buffer back as
            // half floats (its own readback format for this attachment says so), they are read as they lie: the same
            // bytes the float readback rounds to, without a megabyte of floats and 262,144 conversions a tile.
            if (readMediaAsHalves && halfReadbackOffered()) {
                buf.limit(size * size * 4 * 2)
                GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, buf)
                if (GLES30.glGetError() == GLES30.GL_NO_ERROR) {
                    val out = ByteArray(size * size * 4 * 2)
                    buf.rewind()
                    buf.get(out)
                    return out
                }
                // Refused after all: never asked again on this context, and this tile is read the old way.
                halfReadback = false
                buf.clear()
            }
            GLES30.glReadPixels(0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_FLOAT, buf)
            val error = GLES30.glGetError()
            check(error == GLES30.GL_NO_ERROR) { "media tile readback failed (GL $error)" }
        } finally {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        val floats = if (reuseMediaStaging) mediaFloats else FloatArray(size * size * 4)
        buf.rewind()
        buf.asFloatBuffer().get(floats)
        return HalfFloat.encode(floats)
    }

    /** Bench only: false reads every store tile back as full floats, as before 2026-11-15, to compare the bytes and the time. */
    var readMediaAsHalves = true
    /** Whether this context reads a half-float attachment back as half floats: asked once ([halfReadbackOffered]), null until then. */
    private var halfReadback: Boolean? = null

    /**
     * True when the framebuffer now bound (a half-float store tile attached) offers RGBA / HALF_FLOAT as its own readback
     * format (GL_IMPLEMENTATION_COLOR_READ_FORMAT / TYPE: the one pair besides RGBA / FLOAT that ES 3 lets a driver name).
     * Little-endian only: the file's half floats are, and the buffer is read in the machine's order.
     */
    private fun halfReadbackOffered(): Boolean {
        halfReadback?.let { return it }
        val v = IntArray(2)
        GLES30.glGetIntegerv(GLES30.GL_IMPLEMENTATION_COLOR_READ_FORMAT, v, 0)
        GLES30.glGetIntegerv(GLES30.GL_IMPLEMENTATION_COLOR_READ_TYPE, v, 1)
        val offered = GLES30.glGetError() == GLES30.GL_NO_ERROR && v[0] == GLES30.GL_RGBA && v[1] == GLES30.GL_HALF_FLOAT &&
            ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
        android.util.Log.i("JoyBrushSave", "paint store readback: the driver's own format is ${v[0]} / ${v[1]}; " + if (offered) "read as half floats" else "read as floats and rounded")
        halfReadback = offered
        return offered
    }

    /** Sets a float tile (same layout as [readMediaTile]). For loading a document: NOT undoable. Creates what is missing. */
    fun writeMediaTile(layerId: String, store: String, key: Long, bytes: ByteArray, plane: String? = null) {
        requireLocalPaint()
        require(store in MediaStores.PAYLOAD) { "unknown media store $store" }
        require(bytes.size == MediaStores.tileBytes(size, store)) { "media tile must be ${MediaStores.tileBytes(size, store)} bytes, got ${bytes.size}" }
        val layer = storeOrCreate(layerId)
        val tex = payload(layer, store, planeOf(layer, plane)).getOrPut(key) { newPayloadTile(store) }
        if (store == MediaStores.GROUND) { uploadOpened(tex, bytes); return }
        // Uploaded as full floats (ES 3 takes FLOAT data for an RGBA16F texture) so the rounding is the one [HalfFloat] did.
        // A store tile is always size x size x 4 values (the require above), which is what the reused pair holds.
        val floats = if (reuseMediaStaging) mediaFloats.also { HalfFloat.decodeInto(bytes, it) } else HalfFloat.decode(bytes)
        val buf = if (reuseMediaStaging) mediaStaging.also { it.clear() } else ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder())
        buf.asFloatBuffer().put(floats)
        buf.rewind()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 4)
        refusingShortUpload { GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, size, size, GLES30.GL_RGBA, GLES30.GL_FLOAT, buf) }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
    }

    /** Media tiles a step put back, by media layer: what [onMediaRestored] is told. */
    private fun reportMediaRestored(changes: List<UndoLog.TileChange<Int>>) {
        val listener = onMediaRestored ?: return
        val byPlane = LinkedHashMap<Pair<String, String?>, HashSet<Long>>()
        for (c in changes) {
            val media = MediaStores.parse(c.layerId)
            val owner = media?.first ?: c.layerId.takeIf { layers[it]?.planes()?.any { (_, p) -> p.isNotEmpty() } == true } ?: continue
            val plane = layers[owner]?.let { planeOf(it, c.celId) } ?: c.celId
            byPlane.getOrPut(owner to plane) { HashSet() }.add(c.key)
        }
        for ((at, keys) in byPlane) listener(at.first, at.second, keys)
    }

    /** A cleared RGBA16F tile, NEAREST like the window's full floats (the media shaders filter by hand). */
    private fun newFloatTile(): Int {
        val tex = freeFloatTex.removeLastOrNull() ?: run {
            val t = IntArray(1)
            GLES30.glGenTextures(1, t, 0)
            deadTextures.remove(t[0])
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
            while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit   // what an earlier pass left is not this allocation's
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, size, size, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
            refuseFailedStorage(t, "float tile")
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            floatNames.add(t[0])
            t[0]
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(tex)
        refuseUnusableTile(tex, "float tile")
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return tex
    }

    /**
     * [tex] is attached to the bound framebuffer: if the driver cannot draw into it, it has no memory behind its name (storage
     * is often only promised when a texture is made, and found missing at first use). Such a tile drew black and could not be
     * read or saved (the owner's four oil tiles, 2026-10-31). Refused here, where the caller can still put things back.
     */
    private fun refuseUnusableTile(tex: Int, what: String) {
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) return
        val error = GLES30.glGetError()
        cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("texture $tex $what unusable at birth: framebuffer status $status, GL error $error")
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        floatNames.remove(tex)
        GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        throw GraphicsMemoryException("The phone has no graphics memory for this stroke (framebuffer status $status)")
    }

    // ── display ──────────────────────────────────────────────────────────────
    private fun clipTileStroke(key: Long) {
        val tile=strokeTileRect ?: return
        val clip=TilePainting.clip(tile,key) ?: return
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST); GLES30.glScissor(clip.x,clip.y,clip.w,clip.h)
    }

    /** JB-maskaids: what the screen shows of a mask while the brush is on it. GL thread; set before each frame. */
    var maskAid: MaskAid? = null
    /** [maskAid] while [drawDisplay] draws the page, else null: every other drawing of the stack is without it. */
    private var aidShown: MaskAid? = null
    private var outlineProg: GlProgram? = null
    private var outlineRefused = false

    /** Preview modes affect the screen only. Archives, thumbnails and exports always call draw. */
    fun drawDisplay(w: Int,h: Int,m: FloatArray,paper: Int) {
        paintWaitingTileStroke()
        val doc=boardDocument
        val tile=tileBoardId?.let { id -> doc?.boards?.firstOrNull { it.id == id } }
        if(tile != null) {
            // A stroke always paints into the saved rectangle, so the drag preview yields the moment one begins.
            val rect=tilePreviewRect?.takeUnless { strokeInProgress } ?: tile.rect
            mediaTrace("JB.paint.tile.crop") { cropPreview(rect,paper,false) }
            mediaTrace("JB.paint.tile.show") { boardPreview.show(w,h,m,rect,tileVao,true,floatArrayOf(1f,1f,1f,1f)) }
            return
        }
        aidShown = maskAid
        try { mediaTrace("JB.paint.draw") { draw(w,h,m,paper) } } finally { aidShown = null }
        if(strokeInProgress || framePreviews.isNotEmpty()) return
        val onion=onionBoardId?.let { id -> doc?.boards?.firstOrNull { it.id == id } } ?: return
        val index=onion.frames.indexOfFirst { it.id == onion.currentFrameId }
        if(index < 0) return
        val restore=framePreviews
        try {
            // Held layers remain available as clipping alpha, but never draw their own ghost.
            ghostBoardId=onion.id
            for((offset,tint) in listOf(-1 to floatArrayOf(0.95f,0.3f,0.4f,0.22f),1 to floatArrayOf(0.2f,0.65f,1f,0.22f))) {
                val frame=onion.frames.getOrNull(index+offset) ?: continue
                setFramePreviews(mapOf(onion.id to frame.id))
                cropPreview(onion.rect,paper,true)
                setFramePreviews(restore)
                boardPreview.show(w,h,m,onion.rect,tileVao,false,tint)
            }
        } finally { boardArtOnly=false; ghostBoardId=null; setFramePreviews(restore) }
    }
    private fun cropPreview(rect: RectPx,paper: Int,artOnly: Boolean) {
        require(rect.w.toLong()*rect.h <= MAX_REGION_PX) { "This board is too large to preview on this phone" }
        boardPreview.prepare(rect.w,rect.h)
        val matrix=floatArrayOf(2f/rect.w,0f,0f,0f,2f/rect.h,0f,-1f-2f*rect.x/rect.w,-1f-2f*rect.y/rect.h,1f)
        boardArtOnly=artOnly
        boardCropRendering=true
        try { draw(rect.w,rect.h,matrix,paper,boardPreview.target) } finally { boardArtOnly=false; boardCropRendering=false }
    }

    /**
     * Draws paper and every visible layer (with the live stroke previewed) into the CURRENT
     * framebuffer. [docToClip] is a column-major 3×3 matrix from document px to clip space.
     */
    fun draw(viewportW: Int, viewportH: Int, docToClip: FloatArray, paperArgb: Int, targetFbo: Int = 0) {
        shownPaperArgb = paperArgb
        paintWaitingTileStroke()
        if (needsComposite()) { drawComposited(viewportW, viewportH, docToClip, paperArgb, targetFbo); return }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, viewportW, viewportH)
        drawPaper(viewportW,viewportH,docToClip,paperArgb,targetFbo)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindVertexArray(tileVao)

        for (layer in layers.values) {
            if (!drawsBoardLayer(layer)) continue
            val previewing = layer === strokeLayer && strokeTiles.isNotEmpty()

            tileProg.use()
            GLES30.glUniform1f(tileProg.loc("u_tileSize"), size.toFloat())
            GLES30.glUniformMatrix3fv(tileProg.loc("u_docToClip"), 1, false, docToClip, 0)
            GLES30.glUniform1f(tileProg.loc("u_layerOpacity"), layer.opacity)
            GLES30.glUniform1i(tileProg.loc("u_layer"), 0)
            for ((key, tex) in visibleTiles(layer)) {
                if (previewing && strokeTiles.containsKey(key)) continue
                if (!tileOnScreen(key, docToClip)) continue
                GLES30.glUniform2f(tileProg.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }

            if (previewing) {
                commitProg.use()
                setCommitUniforms(layerOpacity = layer.opacity)
                GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"), 1, false, docToClip, 0)
                for ((key, strokeTex) in strokeTiles) {
                    val base = visibleTiles(layer)[key]
                    if (base == null && blend == StrokeBlend.ERASE) continue
                    GLES30.glUniform2f(commitProg.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
                    bindTextures(base ?: clearTex, strokeTex, key, clipTexFor(key))
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                }
            }
            drawLayerOverlays(layer, docToClip)
        }
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        drawDim(viewportW, viewportH, docToClip, paperArgb, targetFbo)
        drawLiftOverlay(docToClip, targetFbo)
    }


    /**
     * A picture drawn over one layer's tiles as part of that layer, every time the stack is drawn: the wet sheet's look
     * (WetSheet: watercolour while it is wet, not yet printed into the layer's tiles). [texture] is premultiplied RGBA laid
     * like a tile, covering the square of [size] document px at ([x], [y]). GL thread.
     */
    class LayerOverlay(val layerId: String, val texture: Int, val x: Float, val y: Float, val w: Float, val h: Float,
                       /**
                        * Above 0: the picture is the wet sheet's look on cells [cell] document px wide, and it is drawn with the
                        * paper's fine grain worked into it at that strength (jb_overlay_grain.frag): "sharp when dry".
                        */
                       val grain: Float = 0f, val cell: Float = 1f,
                       /** The layer's plane the picture belongs to: null the shared one, else an animation frame's cel. It is drawn only while that frame shows. */
                       val plane: String? = null,
                       /** The parts of the rectangle that plane owns ((x, y, w, h) document px each; [planeRegion]); null = all of it. */
                       val pieces: List<FloatArray>? = null,
                       /** SEL-i: the paint selection the picture is kept inside (shown and printed only where it covers); null = all. */
                       val clip: cc.joycreator.joybrush.core.select.SelectionMask? = null)

    /**
     * What a plane of a layer with animation frames owns of the document (RegionPaintPlan): a frame's plane its board's
     * rectangles ([inside] true), the shared plane everything but the boards' ([inside] false: [rects] are holes).
     */
    class PlaneRegion(val inside: Boolean, val rects: List<DoubleArray>)

    /** [plane] of [layerId]'s share of the document as the layer's plan stands now; null when the layer has no frames (all of it). */
    fun planeRegion(layerId: String, plane: String?): PlaneRegion? {
        val layer = layers[layerId] ?: return null
        val plan = layer.plan ?: return null
        if (plan.frames.isEmpty()) return null
        fun r(f: RegionFrame) = doubleArrayOf(f.rect.x.toDouble(), f.rect.y.toDouble(), f.rect.w.toDouble(), f.rect.h.toDouble())
        return if (plane == null) PlaneRegion(false, plan.frames.map(::r))
        else PlaneRegion(true, plan.frames.filter { planeOf(layer, it.celId) == plane }.map(::r))
    }

    /** True while [plane] of [layer] is what the screen shows of it: the shared plane always, a frame's while it is its board's current frame. */
    private fun planeShown(layer: Layer, plane: String?): Boolean =
        plane == null || layer.plan?.frames?.any { !it.blank && planeOf(layer, it.celId) == plane } == true

    /** True when the frame under document ([docX], [docY]) of [layerId] is a blank one (nothing is painted on it as a plane of its own). */
    fun mediaPlaneBlankAt(layerId: String, docX: Double, docY: Double): Boolean {
        val layer = layers[layerId] ?: return false
        val plan = layer.plan ?: return false
        return plan.frames.any { it.blank && docX >= it.rect.x && docX < it.rect.x.toLong() + it.rect.w && docY >= it.rect.y && docY < it.rect.y.toLong() + it.rect.h }
    }

    /** The overlays to draw, set by their owner each frame (GL thread). */
    var layerOverlays: List<LayerOverlay> = emptyList()

    private var overlayProg: GlProgram? = null
    private var overlayGrainProg: GlProgram? = null
    /** SEL-i: the overlay programs' JB_CLIP builds, made when a wash is first kept inside a selection. */
    private var overlayClipProg: GlProgram? = null
    private var overlayGrainClipProg: GlProgram? = null
    /** SEL-i: the selection an overlay keeps to, tile by tile as R8 textures (0 = not covered); rebuilt when it changes. */
    private var overlayClipMask: cc.joycreator.joybrush.core.select.SelectionMask? = null
    private val overlayClipTextures = HashMap<Long, Int>()
    private fun overlayClipTex(mask: cc.joycreator.joybrush.core.select.SelectionMask, key: Long): Int {
        if (mask !== overlayClipMask) { releaseOverlayClip(); overlayClipMask = mask }
        overlayClipTextures[key]?.let { return it }
        val t = mask.tile(key)?.let(::uploadCoverage) ?: 0
        overlayClipTextures[key] = t
        return t
    }
    private fun releaseOverlayClip() {
        val names = overlayClipTextures.values.filter { it != 0 }.toIntArray()
        if (names.isNotEmpty()) GLES30.glDeleteTextures(names.size, names, 0)
        overlayClipTextures.clear()
        overlayClipMask = null
    }
    /** The grain shader would not build on this phone: overlays are drawn plain from then on (never a lost wash). */
    private var overlayGrainBroken = false

    /** [layer]'s overlays, each one quad over its rectangle of the document (the caller has blending on and [tileVao] bound). */
    private fun drawLayerOverlays(layer: Layer, docToClip: FloatArray) {
        if (layerOverlays.isEmpty()) return
        for (o in layerOverlays) if (o.layerId == layer.id && o.texture != 0 && planeShown(layer, o.plane)) drawOverlay(o, docToClip, layer.opacity)
    }

    /** One overlay through [docToClip] into whatever is bound: on screen, or into a layer tile ([printOverlay]). */
    private fun drawOverlay(o: LayerOverlay, docToClip: FloatArray, opacity: Float) {
        // With the paper's grain when the overlay asks for it and the document has a paper map to read.
        val paper = if ((o.grain > 0f || o.cell > 1.05f) && !overlayGrainBroken) mediaPaper().takeIf { it.surface.id != 0 && it.texelPx > 0f } else null
        val clip = o.clip
        val grainProg = if (paper == null) null else (if (clip != null) overlayGrainClipProg else overlayGrainProg) ?: try {
            if (clip != null) GlProgram(shaders.source("jb_overlay.vert", listOf("JB_CLIP")), shaders.source("jb_overlay_grain.frag", listOf("JB_CLIP")), "overlay grain (clip)").also { overlayGrainClipProg = it }
            else GlProgram(shaders.source("jb_overlay.vert"), shaders.source("jb_overlay_grain.frag"), "overlay grain").also { overlayGrainProg = it }
        } catch (e: RuntimeException) {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("the overlay's grain shader did not build: overlays are drawn plain", e)
            overlayGrainBroken = true
            null
        }
        val prog = grainProg ?: (if (clip != null) overlayClipProg ?: GlProgram(shaders.source("jb_overlay.vert", listOf("JB_CLIP")), shaders.source("jb_tile.frag", listOf("JB_CLIP")), "overlay (clip)").also { overlayClipProg = it }
            else overlayProg ?: GlProgram(shaders.source("jb_overlay.vert"), shaders.source("jb_tile.frag"), "overlay").also { overlayProg = it })
        prog.use()
        if (grainProg != null && paper != null) {
            GLES30.glUniform1f(prog.loc("u_grain"), o.grain)
            GLES30.glUniform1f(prog.loc("u_cellPx"), o.cell)
            GLES30.glUniform1f(prog.loc("u_paperTexelPx"), paper.texelPx)
            GLES30.glUniform1f(prog.loc("u_paperSize"), paper.size)
            GLES30.glUniform1f(prog.loc("u_paperHexTexels"), paper.hexTexels)
            GLES30.glUniform1f(prog.loc("u_paperSlopeRange"), paper.slopeRange)
            GLES30.glUniform1i(prog.loc("u_paperRotatable"), if (paper.rotatable) 1 else 0)
            GLES30.glUniform1f(prog.loc("u_paperHeightMean"), paper.stats.heightMean.toFloat())
            GLES30.glUniform1f(prog.loc("u_paperHBot"), paper.stats.heightBot.toFloat())
            GLES30.glUniform1f(prog.loc("u_paperHTop"), paper.stats.heightTop.toFloat())
            GLES30.glUniform1i(prog.loc("u_paperSurface"), 1)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, paper.surface.id)
        }
        GLES30.glUniform4f(prog.loc("u_rect"), o.x, o.y, o.w, o.h)
        GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, docToClip, 0)
        GLES30.glUniform1f(prog.loc("u_layerOpacity"), opacity)
        GLES30.glUniform1i(prog.loc("u_layer"), 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, o.texture)
        val pieces = o.pieces
        if (clip != null) {
            // SEL-i: each piece once per selection tile it crosses, cut to that tile, with that tile's coverage: every pixel
            // drawn once, and where no tile of the selection lies, not at all.
            GLES30.glUniform1i(prog.loc("u_select"), 2)
            for (p in pieces ?: listOf(floatArrayOf(o.x, o.y, o.w, o.h))) for (key in clip.tileKeys) {
                val tx0 = (Tiles.tx(key) * size).toFloat(); val ty0 = (Tiles.ty(key) * size).toFloat()
                val x0 = maxOf(p[0], tx0); val y0 = maxOf(p[1], ty0)
                val x1 = minOf(p[0] + p[2], tx0 + size); val y1 = minOf(p[1] + p[3], ty0 + size)
                if (x1 <= x0 || y1 <= y0) continue
                val tex = overlayClipTex(clip, key).takeIf { it != 0 } ?: continue
                GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glUniform2f(prog.loc("u_selOrigin"), tx0, ty0)
                GLES30.glUniform4f(prog.loc("u_piece"), x0, y0, x1 - x0, y1 - y0)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
        } else if (pieces == null) {
            GLES30.glUniform4f(prog.loc("u_piece"), o.x, o.y, o.w, o.h)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        } else for (p in pieces) {
            GLES30.glUniform4f(prog.loc("u_piece"), p[0], p[1], p[2], p[3])
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
    }

    // ---- the wet sheet's side of the layers and the history (gl/media/WetSheet.kt) ----

    /** Told before something other than the wet sheet writes [layerId]'s pixels (null: any layer's): the sheet prints first. */
    var beforeLayerWrite: ((layerId: String?) -> Unit)? = null

    /** Told after a step carrying a sheet mark was undone (forward false) or redone: the sheet puts its own state back. */
    var onSheetHistory: ((mark: Long, forward: Boolean) -> Unit)? = null

    /** The wet sheet goes back to before the step carrying this mark, and answers with the mark of a new step that did it. */
    var sheetTakeBack: ((mark: Long) -> Long?)? = null

    /** Asked before a step carrying a sheet mark is undone: true when the sheet no longer has what going back needs. */
    var sheetUndoBlocked: ((mark: Long) -> Boolean)? = null

    /** Asked before a step carrying a sheet mark is redone: true when the sheet cannot take the state it brings back. */
    var sheetRedoBlocked: ((mark: Long) -> Boolean)? = null

    /**
     * Only looks (never makes a copy or an engine, as [sheetUndoBlocked] may): true when the sheet let go of what the step
     * carrying [mark] needs to go back ([forward] false) or forward. For the history buttons ([canUndoNow], [canRedoNow]).
     */
    var sheetStepLost: ((mark: Long, forward: Boolean) -> Boolean)? = null

    /**
     * What the Undo button shows (LEDGER C2): [UndoLog.canUndo], and not when the next step is a wet-sheet step whose copy
     * was let go (after very many big wet strokes the sheet's copies pass their cap and the history ends there; the button
     * still looked live and a press did nothing).
     */
    val canUndoNow: Boolean get() {
        if (!undo.canUndo) return false
        if (publishedPaint != null) return true
        val mark = undo.peekUndo()?.sheet ?: return true
        return sheetStepLost?.invoke(mark, false) != true
    }

    /** What the Redo button shows: [UndoLog.canRedo], and not when the sheet cannot bring back the step to redo. */
    val canRedoNow: Boolean get() {
        if (!undo.canRedo) return false
        if (publishedPaint != null) return true
        val mark = undo.peekRedo()?.sheet ?: return true
        return sheetStepLost?.invoke(mark, true) != true
    }

    /** A watercolour stroke that stays on the wet sheet: its step changes no tile yet, the sheet keeps what undoing it needs. */
    fun pushSheetStep(mark: Long) {
        requireLocalPaint()
        undo.push(UndoLog.Step(emptyList(), sheet = mark))
    }

    /** Every sheet mark the history still holds, undo and redo. */
    fun sheetMarks(): Set<Long> = undo.snapshotCursor().let { c -> (c.undoSteps + c.redoSteps).mapNotNullTo(HashSet()) { it.sheet } }

    /** The newest undo step's sheet mark, or null. */
    fun newestSheetMark(): Long? = undo.peekUndo()?.sheet

    /** True while this engine's own history may be written (not the joint recorded-artwork publisher's). */
    val localHistory: Boolean get() = publishedPaint == null && !resettingJointPaint && !preparingPlainPromotion && !undo.isCursorBound

    /**
     * [layerId]'s pixels as the screen shows them (its tiles, opacity 1, nothing else), drawn into [targetFbo] ([w] x [h]) so
     * that the document rectangle at ([docX], [docY]) of [docW] x [docH] px fills it: the ground the wet sheet's paint is
     * lit over. False when the layer is gone (the target is cleared).
     */
    fun layerLookInto(layerId: String, targetFbo: Int, w: Int, h: Int, docX: Float, docY: Float, docW: Float, docH: Float,
                      plane: String? = null): Boolean {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val layer = layers[layerId]
        if (layer != null && !layer.isMask) {
            val sx = 2f / docW; val sy = 2f / docH
            val m = floatArrayOf(sx, 0f, 0f, 0f, sy, 0f, -docX * sx - 1f, -docY * sy - 1f, 1f)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindVertexArray(tileVao)
            // ATL-g C3: a sheet cell wider than GROUND_BOX_FROM document px averages its footprint (jb_tile.frag JB_BOX);
            // narrower, the plain tile program as always.
            val span = docW / w
            val box = if (span > GROUND_BOX_FROM) groundBoxProgram() else null
            val prog = box ?: tileProg
            prog.use()
            if (box != null) GLES30.glUniform1f(prog.loc("u_boxTexels"), span)
            GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
            GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, m, 0)
            GLES30.glUniform1f(prog.loc("u_layerOpacity"), 1f)
            GLES30.glUniform1i(prog.loc("u_layer"), 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            // A frame's plane: that frame's own pixels, whichever frame its board shows now (the sheet may hold a wash on a
            // frame the painter has stepped away from). The shared plane: the layer as shown.
            for ((key, tex) in (if (plane == null) visibleTiles(layer) else physicalDisplayTiles(layer, plane))) {
                if (!tileOnScreen(key, m)) continue
                GLES30.glUniform2f(prog.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            }
            GLES30.glBindVertexArray(0)
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return layer != null
    }

    private var groundBoxProg: GlProgram? = null
    private var groundBoxBroken = false
    /** jb_tile.frag's JB_BOX build (ATL-g C3), made when first wanted; null (the plain ground) if this phone will not build it. */
    private fun groundBoxProgram(): GlProgram? {
        if (groundBoxBroken) return null
        return groundBoxProg ?: try {
            GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_tile.frag", listOf("JB_BOX")), "tile (box)").also { groundBoxProg = it }
        } catch (e: RuntimeException) {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("the wet sheet's averaged ground did not build: one tap a cell from now", e)
            groundBoxBroken = true
            null
        }
    }

    /**
     * Prints [o] into its layer's tiles [keys], exactly as the screen shows it over them (the same quad, the same program,
     * source-over), as ONE undo step carrying [mark]: dried watercolour leaving the wet sheet. A plain write, so a tile's
     * realistic-paint payload goes in the same step and its new pixels are the ground of whatever is painted next
     * ([settlePlainWrites]). The step is pushed even when the layer is gone or nothing was printed: the sheet's history
     * hangs on the mark. Returns how many tiles it wrote.
     */
    fun printOverlay(o: LayerOverlay, keys: Collection<Long>, mark: Long): Int {
        requireLocalPaint()
        check(!strokeInProgress && mediaStroke == null) { "printing the wet sheet inside a stroke would be undone out of order" }
        val layer = layers[o.layerId]?.takeIf { !it.isMask }
        val changes = ArrayList<UndoLog.TileChange<Int>>()
        var slabs: List<UndoLog.SlabChange<Int>> = emptyList()
        if (layer != null && o.texture != 0) {
            // The plane's own tiles: the layer's, or the frame cel's (the picture is drawn in the pieces that plane owns).
            val store = planeTiles(layer, o.plane)
            // SEL-i: a tile the wash's selection does not reach is not printed (it stays exactly as it was, in no step).
            val clipKeys = o.clip?.tileKeys
            try {
                for (key in keys) {
                    if (clipKeys != null && key !in clipKeys) continue
                    val before = store[key]
                    val after = newLayerTile()
                    changes.add(UndoLog.TileChange(layer.id, key, before, after, o.plane))
                    initializeTile(after, before, false)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(after)
                    GLES30.glViewport(0, 0, size, size)
                    GLES30.glEnable(GLES30.GL_BLEND)
                    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                    GLES30.glBindVertexArray(tileVao)
                    drawOverlay(o, tileToClip((Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat()), 1f)
                }
                slabs = overlaySlabs(layer, o, changes.map { it.key to it.before })
            } catch (e: Throwable) {
                changes.forEach { it.after?.let(::recycleLayerTex) }
                throw e
            } finally {
                GLES30.glBindVertexArray(0)
                GLES30.glDisable(GLES30.GL_BLEND)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            }
            // The wash's slabs go in first (all or nothing), then the tiles, which cannot fail (H5, as a fill's do).
            if (slabs.isNotEmpty()) try { applyItemChanges(slabs, emptyList(), forward = true) } catch (e: Throwable) {
                changes.forEach { it.after?.let(::recycleLayerTex) }
                slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
                throw e
            }
            changes.forEach { put(it.layerId, it.key, it.after, it.celId) }
        }
        undo.push(UndoLog.Step(changes + settlePlainWrites(changes), slabs = slabs, sheet = mark))
        return changes.size
    }

    /** The wet sheet may paint on a layer that holds editable lines: its wash is kept among them as a slab ([overlaySlabs]). */
    val linesTakeSheet: Boolean get() = recordedScene == null

    /** K26: pencil and oil may paint on a layer that holds editable lines: each stroke is kept among them as a slab ([mediaLineSlabs]). */
    val linesTakeMedia: Boolean get() = recordedScene == null

    /**
     * The wet sheet's wash on a plane that holds editable lines or slabs (ATLAS-SOLID ledger C6, 2026-11-16): each printed
     * tile ([tiles]: key to the tile's texture before the print) also keeps the wash ALONE as a pixel slab, on top of the
     * plane's items in time order, the way a fill is kept ([fillSlabs]). So a line under the wash can still be moved,
     * recoloured or deleted and the tile is redrawn with the wash over it. A tile no item crossed yet gets its pixels as
     * the base under the slab. Empty when the plane holds no items: the print is plain pixels as before. Nothing is
     * applied to NativeLines here; the caller owns the textures in the result until it applies them.
     */
    private fun overlaySlabs(layer: Layer, o: LayerOverlay, tiles: List<Pair<Long, Int?>>): List<UndoLog.SlabChange<Int>> {
        val plane = linePlane(layer, o.plane)
        if (!nativeLines.hasItems(plane) || tiles.isEmpty()) return emptyList()
        val out = ArrayList<UndoLog.SlabChange<Int>>()
        val seq = nativeLines.nextSeq(plane)
        try {
            for ((key, before) in tiles) {
                if (!nativeLines.isCrossed(plane, key)) {
                    before?.let(::copyOfTile)?.let { copy ->
                        out += UndoLog.SlabChange(layer.id, o.plane, key, 0L, null, UndoLog.SlabValue(copy, "normal"))
                    }
                }
                val unit = newLayerTile()
                try {
                    initializeTile(unit, null, false)
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(unit)
                    GLES30.glViewport(0, 0, size, size)
                    GLES30.glEnable(GLES30.GL_BLEND)
                    GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                    GLES30.glBindVertexArray(tileVao)
                    drawOverlay(o, tileToClip((Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat()), 1f)
                    GLES30.glBindVertexArray(0)
                    GLES30.glDisable(GLES30.GL_BLEND)
                } catch (e: Throwable) {
                    recycleLayerTex(unit)
                    throw e
                }
                out += slabTile(layer, o.plane, plane, key, unit, "normal", seq)
            }
        } catch (e: Throwable) {
            out.forEach { it.after?.texture?.let(::recycleLayerTex) }
            throw e
        }
        return out
    }

    /**
     * Runs [body] with [o] stamped into [keys] of its layer exactly as [printOverlay] would leave them (the look written,
     * those tiles' payload gone), then puts the layer back as it was: no undo step, nothing redone lost, nothing redrawn.
     * For a save that must hold a wash that is still wet without drying it (WetSheet.stamped). GL thread, between frames.
     */
    fun <T> withOverlayStamped(o: LayerOverlay, keys: Collection<Long>, body: () -> T): T {
        val layer = layers[o.layerId]?.takeIf { !it.isMask }
        if (layer == null || o.texture == 0 || keys.isEmpty() || !localHistory) return body()
        val stamped = LinkedHashMap<Long, Int>()
        val store = planeTiles(layer, o.plane)
        // On a plane with editable lines the wash is among its items for the length of [body] too, as a print leaves it:
        // a save keeps such a plane as its items, so the stand-in tiles alone would lose the wash where a line crosses.
        var slabs: List<UndoLog.SlabChange<Int>> = emptyList()
        try {
            for (key in keys) {
                val after = newLayerTile()
                stamped[key] = after
                initializeTile(after, store[key], false)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(after)
                GLES30.glViewport(0, 0, size, size)
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                GLES30.glBindVertexArray(tileVao)
                drawOverlay(o, tileToClip((Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat()), 1f)
            }
            slabs = overlaySlabs(layer, o, stamped.keys.map { it to store[it] })
        } catch (e: Throwable) {
            stamped.values.forEach(::recycleLayerTex)
            throw e
        } finally {
            GLES30.glBindVertexArray(0)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }
        // The stand-ins take the tiles' places, and the payload under them steps aside, for the length of [body] only.
        val had = HashMap<Long, Int?>()
        val aside = ArrayList<Triple<HashMap<Long, Int>, Long, Int>>()
        var slabsIn = false
        try {
            if (slabs.isNotEmpty()) { applyItemChanges(slabs, emptyList(), forward = true); slabsIn = true }
            for ((key, tex) in stamped) { had[key] = store[key]; store[key] = tex }
            for (tiles in floatsOf(layer, o.plane).values) for (key in stamped.keys) tiles.remove(key)?.let { aside.add(Triple(tiles, key, it)) }
            invalidateProjection(layer)
            return body()
        } finally {
            for ((key, old) in had) if (old == null) store.remove(key) else store[key] = old
            for ((tiles, key, tex) in aside) tiles[key] = tex
            if (slabsIn) applyItemChanges(slabs, emptyList(), forward = false)
            slabs.forEach { it.after?.texture?.let(::recycleLayerTex) }
            invalidateProjection(layer)
            stamped.values.forEach(::recycleLayerTex)
        }
    }

    /** True when any visible layer composites with something other than plain source-over. */
    private fun drawsBoardLayer(layer: Layer): Boolean = layer.visible &&
        (!boardArtOnly || layer.plan?.frames?.any { it.boardId == ghostBoardId } == true)

    private fun needsComposite(): Boolean =
        compositeError == null && layers.values.any { drawsBoardLayer(it) && (it.blend != BlendMode.NORMAL || it.mask != null || it.clip) }

    /**
     * The whole stack, one layer at a time, into an offscreen target that a shader can read (JB-2.20b).
     *
     * For each visible layer: work out the screen rectangle its tiles can touch, copy that rectangle of
     * the stack-so-far into a backdrop texture, then draw the layer's tiles INTO the stack with
     * `jb_composite.frag`, which reads the backdrop and applies the layer's blend mode and opacity.
     * The stroke being drawn is previewed the same way [draw] previews it: its tiles are committed into
     * temporary textures first and those stand in for the layer's own. Finally the stack is copied to
     * the screen. The Blend check on the phone compares this path with [draw]'s for NORMAL layers as well as
     * checking all 27 modes against the export; up to a few 1/255 apart is rounding (RGBA8 per layer), not a bug.
     */
    private fun drawComposited(w: Int, h: Int, docToClip: FloatArray, paperArgb: Int, targetFbo: Int) {
        val compositor = if(boardCropRendering) boardCompositor else compositor
        val aid = aidShown
        val prog = compositeProg ?: try {
            GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_composite.frag"), "composite").also { compositeProg = it }
        } catch (e: RuntimeException) {
            // The 27-branch blend shader is the biggest one we compile. If a driver refuses it, the rest of the
            // engine must keep working: remember why, and draw this and every later frame the plain way.
            compositeError = e.message ?: e.javaClass.simpleName
            draw(w, h, docToClip, paperArgb, targetFbo)
            return
        }
        compositor.ensure(w, h)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, compositor.targetFbo)
        GLES30.glViewport(0, 0, w, h)
        drawPaper(w,h,docToClip,paperArgb,compositor.targetFbo)

        // The live stroke, rendered once as the tiles it will leave — into a layer or into a mask (JB-2.23). Anything
        // that reads that store this frame (the layer itself, a layer clipped to it, its own mask) sees the preview.
        val live = strokeLayer
        val previews = if (live != null && strokeTiles.isNotEmpty()) renderStrokePreviews(live) else emptyMap()
        // ATL-g C4: the wet sheet's wash stamped into stand-in copies of its layer's tiles (over the stroke preview), so it
        // goes through the layer's blend mode, mask and clip as the print will, not plain over the stack until it dries.
        val list = layers.values.toList()
        val stamps = stampOverlays(list, previews, docToClip)
        fun texOf(store: Layer?, key: Long): Int? =
            if (store == null) null else stamps[store]?.get(key)
                ?: if (store === live) previews[key] ?: visibleTiles(store)[key] else visibleTiles(store)[key]

        for ((index, layer) in list.withIndex()) {
            if (!drawsBoardLayer(layer)) continue
            // Clipping by core's LayerMask rules, the same function RegionRenderer asks. A hidden base hides the clip.
            val base = LayerMask.clipBase(index) { list[it].clip }?.let { list[it] }
            if (base != null && !base.visible) continue
            val keys = LinkedHashSet<Long>(visibleTiles(layer).keys)
            if (layer === live) keys.addAll(previews.keys)
            stamps[layer]?.keys?.let(keys::addAll)
            keys.retainAll { tileOnScreen(it, docToClip) }
            val rect = if (keys.isEmpty()) null else screenRect(keys, docToClip, w, h)
            if (rect != null) {
                compositor.copyToBackdrop(rect[0], rect[1], rect[2], rect[3])
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, compositor.targetFbo)
                GLES30.glViewport(0, 0, w, h)
                prog.use()
                GLES30.glUniform1f(prog.loc("u_tileSize"), size.toFloat())
                GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false, docToClip, 0)
                GLES30.glUniform1f(prog.loc("u_layerOpacity"), layer.opacity)
                GLES30.glUniform1f(prog.loc("u_maskFaint"), aid?.least(layer.id) ?: 0f)
                GLES30.glUniform1f(prog.loc("u_mode"), BlendCodes.codeOf(layer.blend))
                GLES30.glUniform1i(prog.loc("u_layer"), 0)
                GLES30.glUniform1i(prog.loc("u_backdrop"), 1)
                GLES30.glUniform1i(prog.loc("u_mask"), 2)
                GLES30.glUniform1i(prog.loc("u_clipBase"), 3)
                GLES30.glUniform1i(prog.loc("u_clipMask"), 4)
                GLES30.glUniform1f(prog.loc("u_clipped"), if (base != null) 1f else 0f)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, compositor.backdrop)
                GLES30.glBindVertexArray(tileVao)
                for (key in keys) {
                    val tex = texOf(layer, key) ?: continue
                    // Where the clip base has no tile, a clipped layer shows nothing (LayerMask.clipAlpha: 0).
                    val baseTex = if (base != null) (texOf(base, key) ?: continue) else whiteTex
                    val maskTex = texOf(layer.mask, key) ?: maskTexAt(layer, key) ?: whiteTex
                    val baseMaskTex = if (base != null) texOf(base.mask, key) ?: maskTexAt(base, key) ?: whiteTex else whiteTex
                    GLES30.glUniform2f(prog.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, maskTex)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, baseTex)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, baseMaskTex)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                }
            }
        }
        compositor.blitToScreen(targetFbo)
        // The picture is on the screen, so the compositor's own target is free for the mask as it lies there.
        val outlined = aid?.takeIf { it.outline }?.let { a -> list.firstOrNull { it.id == a.layerId && drawsBoardLayer(it) }?.mask }
        if (outlined != null) {
            val keys = visibleTiles(outlined).keys + (if (outlined === live) previews.keys else emptySet())
            drawMaskOutline(keys.filter { tileOnScreen(it, docToClip) }, { texOf(outlined, it) }, compositor, w, h, docToClip, targetFbo, aid?.linePx ?: 1f, outlined.startsWhite)
        }
        stamps.values.forEach { it.values.forEach(::recycleLayerTex) }
        previews.values.forEach(::recycleLayerTex)
        GLES30.glBindVertexArray(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        drawDim(w, h, docToClip, paperArgb, targetFbo)
        drawLiftOverlay(docToClip, targetFbo)
    }

    /**
     * JB-maskaids: the hairline along a mask's edge, over the picture on the screen. Where the mask has no tile it shows
     * everything ([white]) or nothing, so the whole of it is laid out first, as it lies on the screen, and the edge is looked for there.
     */
    private fun drawMaskOutline(keys: List<Long>, tex: (Long) -> Int?, over: LayerCompositor, w: Int, h: Int, docToClip: FloatArray,
                                targetFbo: Int, linePx: Float, white: Boolean) {
        val rect = (if (keys.isEmpty()) null else screenRect(keys, docToClip, w, h)) ?: return
        if (outlineRefused) return
        val prog = outlineProg ?: try {
            GlProgram(shaders.source("jb_tile.vert"), shaders.source("jb_mask_outline.frag"), "mask outline").also { outlineProg = it }
        } catch (e: RuntimeException) {
            android.util.Log.e("JoyBrushGl", "no mask outline on this phone", e)   // the picture is drawn without it
            outlineRefused = true
            return
        }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, over.targetFbo)
        GLES30.glViewport(0, 0, w, h)
        GLES30.glDisable(GLES30.GL_BLEND)
        val bg = if (white) 1f else 0f
        GLES30.glClearColor(bg, bg, bg, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glBindVertexArray(tileVao)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        tileProg.use()
        GLES30.glUniform1f(tileProg.loc("u_tileSize"), size.toFloat())
        GLES30.glUniformMatrix3fv(tileProg.loc("u_docToClip"), 1, false, docToClip, 0)
        GLES30.glUniform1f(tileProg.loc("u_layerOpacity"), 1f)
        GLES30.glUniform1i(tileProg.loc("u_layer"), 0)
        for (key in keys) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex(key) ?: continue)
            GLES30.glUniform2f(tileProg.loc("u_tileOrigin"), (Tiles.tx(key) * size).toFloat(), (Tiles.ty(key) * size).toFloat())
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }
        // the line reaches a little past the mask's last tile
        val by = kotlin.math.ceil(linePx * 1.5f).toInt() + 1
        val x0 = (rect[0] - by).coerceAtLeast(0); val y0 = (rect[1] - by).coerceAtLeast(0)
        val x1 = (rect[0] + rect[2] + by).coerceAtMost(w); val y1 = (rect[1] + rect[3] + by).coerceAtMost(h)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, targetFbo)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        prog.use()
        GLES30.glUniform2f(prog.loc("u_tileOrigin"), 0f, 0f)
        GLES30.glUniform1f(prog.loc("u_tileSize"), 1f)
        GLES30.glUniformMatrix3fv(prog.loc("u_docToClip"), 1, false,
            floatArrayOf(2f * (x1 - x0) / w, 0f, 0f, 0f, 2f * (y1 - y0) / h, 0f, 2f * x0 / w - 1f, 2f * y0 / h - 1f, 1f), 0)
        GLES30.glUniform1i(prog.loc("u_cover"), 0)
        GLES30.glUniform2f(prog.loc("u_last"), (w - 1).toFloat(), (h - 1).toFloat())
        GLES30.glUniform1f(prog.loc("u_line"), linePx)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, over.target)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /**
     * ATL-g C4: every on-screen tile a layer's wet-sheet overlay covers, as a temporary copy of the tile the composite would
     * draw ([previews] for the live stroke's layer, else its own; clear where it has none) with the overlay drawn into it
     * exactly as [withOverlayStamped] and a print draw it (opacity 1: the composite applies the layer's). Recycled by the
     * caller. Masks are never stamped (a wash never sits on a mask: [withOverlayStamped] refuses them too).
     */
    private fun stampOverlays(list: List<Layer>, previews: Map<Long, Int>, docToClip: FloatArray): Map<Layer, Map<Long, Int>> {
        if (layerOverlays.isEmpty()) return emptyMap()
        val out = HashMap<Layer, HashMap<Long, Int>>()
        try {
            for (layer in list) {
                if (!drawsBoardLayer(layer) || layer.isMask) continue
                for (o in layerOverlays) {
                    if (o.layerId != layer.id || o.texture == 0 || !planeShown(layer, o.plane) || o.w <= 0f || o.h <= 0f) continue
                    val mine = out.getOrPut(layer) { HashMap() }
                    val tx0 = kotlin.math.floor(o.x / size).toInt(); val tx1 = kotlin.math.floor((o.x + o.w - 0.001f) / size).toInt()
                    val ty0 = kotlin.math.floor(o.y / size).toInt(); val ty1 = kotlin.math.floor((o.y + o.h - 0.001f) / size).toInt()
                    for (ty in ty0..ty1) for (tx in tx0..tx1) {
                        val key = Tiles.key(tx, ty)
                        if (!tileOnScreen(key, docToClip)) continue
                        val ox = (tx * size).toFloat(); val oy = (ty * size).toFloat()
                        val fresh = mine[key] == null
                        val after = mine[key] ?: newLayerTile().also { mine[key] = it }
                        if (fresh) {
                            val base = (if (layer === strokeLayer) previews[key] else null) ?: visibleTiles(layer)[key]
                            initializeTile(after, base, false)
                        }
                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, copyFbo); attach(after)
                        GLES30.glViewport(0, 0, size, size)
                        GLES30.glEnable(GLES30.GL_BLEND)
                        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                        GLES30.glBindVertexArray(tileVao)
                        drawOverlay(o, tileToClip(ox, oy), 1f)
                    }
                }
            }
        } catch (e: Throwable) {
            out.values.forEach { it.values.forEach(::recycleLayerTex) }
            throw e
        } finally {
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindVertexArray(0)
        }
        return out
    }

    /**
     * The tiles of [layer] as they will look once the live stroke is committed, rendered into temporary
     * textures (recycled by the caller). Same commit maths as [endStroke], at layer opacity 1: the
     * composite pass applies the layer's opacity.
     */
    private fun renderStrokePreviews(layer: Layer): Map<Long, Int> {
        val out = HashMap<Long, Int>()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, size, size)
        GLES30.glDisable(GLES30.GL_BLEND)
        commitProg.use()
        setCommitUniforms(layerOpacity = 1f)
        GLES30.glBindVertexArray(tileVao)
        for ((key, strokeTex) in strokeTiles) {
            val base = visibleTiles(layer)[key]
            if (base == null && blend == StrokeBlend.ERASE && !layer.isMask) continue
            val after = newLayerTile()
            attach(after)
            val ox = (Tiles.tx(key) * size).toFloat()
            val oy = (Tiles.ty(key) * size).toFloat()
            GLES30.glUniform2f(commitProg.loc("u_tileOrigin"), ox, oy)
            GLES30.glUniformMatrix3fv(commitProg.loc("u_docToClip"), 1, false, tileToClip(ox, oy), 0)
            bindTextures(base ?: emptyTexOf(layer), strokeTex, key, clipTexFor(key))
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            out[key] = after
        }
        GLES30.glBindVertexArray(0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        return out
    }

    /**
     * The screen rectangle (x, y, w, h in pixels, clamped to the [w] x [h] target, one pixel of margin) that
     * the tiles [keys] can touch under [m] (the document-to-clip matrix); null if none of it is on screen.
     * Uses all four corners of every tile, so a rotated view is covered.
     */
    /**
     * Whether tile [key] can show through [m] (document px → clip): false only when all four corners lie beyond one edge
     * of clip space. Tiles off screen are skipped before any uniform, bind or draw (H8, 2026-10-10): on a large drawing
     * zoomed in, most tiles of every layer are off screen, and each cost CPU work every frame for no pixels.
     */
    private fun tileOnScreen(key: Long, m: FloatArray): Boolean {
        val ox = (Tiles.tx(key) * size).toFloat()
        val oy = (Tiles.ty(key) * size).toFloat()
        var left = 0; var right = 0; var below = 0; var above = 0
        for (corner in 0 until 4) {
            val dx = ox + (corner and 1) * size
            val dy = oy + (corner shr 1) * size
            val cw = m[2] * dx + m[5] * dy + m[8]
            if (cw <= 0f) return true   // a projective view behind the eye: never cull on a guess
            val cx = (m[0] * dx + m[3] * dy + m[6]) / cw
            val cy = (m[1] * dx + m[4] * dy + m[7]) / cw
            if (cx < -1f) left++ else if (cx > 1f) right++
            if (cy < -1f) below++ else if (cy > 1f) above++
        }
        return left < 4 && right < 4 && below < 4 && above < 4
    }

    private fun screenRect(keys: Collection<Long>, m: FloatArray, w: Int, h: Int): IntArray? {
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (key in keys) {
            val ox = (Tiles.tx(key) * size).toFloat()
            val oy = (Tiles.ty(key) * size).toFloat()
            for (corner in 0 until 4) {
                val dx = ox + (corner and 1) * size
                val dy = oy + (corner shr 1) * size
                val cw = m[2] * dx + m[5] * dy + m[8]
                val inv = if (cw != 0f) 1f / cw else 1f
                val px = ((m[0] * dx + m[3] * dy + m[6]) * inv * 0.5f + 0.5f) * w
                val py = ((m[1] * dx + m[4] * dy + m[7]) * inv * 0.5f + 0.5f) * h
                x0 = minOf(x0, px); x1 = maxOf(x1, px)
                y0 = minOf(y0, py); y1 = maxOf(y1, py)
            }
        }
        val ix0 = (kotlin.math.floor(x0).toInt() - 1).coerceIn(0, w)
        val iy0 = (kotlin.math.floor(y0).toInt() - 1).coerceIn(0, h)
        val ix1 = (kotlin.math.ceil(x1).toInt() + 1).coerceIn(0, w)
        val iy1 = (kotlin.math.ceil(y1).toInt() + 1).coerceIn(0, h)
        if (ix1 <= ix0 || iy1 <= iy0) return null
        return intArrayOf(ix0, iy0, ix1 - ix0, iy1 - iy0)
    }

    // ── internals ────────────────────────────────────────────────────────────

    /**
     * The commit program's uniforms for the live stroke. [asUnit] renders the stroke's OWN contribution instead (a pixel
     * slab's unit, editable lines v1.2): no erase and no glaze, because the slab's operator applies those later, and a
     * smudge's carried paint is taken whole.
     */
    private fun setCommitUniforms(layerOpacity: Float, asUnit: Boolean = false) {
        GLES30.glUniform1i(commitProg.loc("u_rgbaStroke"),if(wcSpec != null)1 else 0)
        GLES30.glUniform1f(commitProg.loc("u_tileSize"), size.toFloat())
        GLES30.glUniform1i(commitProg.loc("u_layer"), 0)
        GLES30.glUniform1i(commitProg.loc("u_stroke"), 1)
        GLES30.glUniform3f(commitProg.loc("u_color"), colR, colG, colB)
        GLES30.glUniform1f(commitProg.loc("u_strokeScale"), if (accumulate == Accumulate.BUILD_UP) opacity else 1f)
        GLES30.glUniform1i(commitProg.loc("u_erase"), if (!asUnit && blend == StrokeBlend.ERASE) 1 else 0)
        // Brush version 9 glazes (VECTOR_RENDER_DESIGN H6); 0 is the unchanged normal path.
        GLES30.glUniform1i(commitProg.loc("u_blend"), if (asUnit) 0 else when (blend) { StrokeBlend.MULTIPLY -> 1; StrokeBlend.SCREEN -> 2; else -> 0 })
        // A unit's smudge: 2 = carried paint whole (smudge with paint), 3 = carried paint only where the layer had paint.
        GLES30.glUniform1i(commitProg.loc("u_smudge"), if (liquify != null) 4 else if (smudge == null) 0 else if (smudgePaint) 2 else if (asUnit) 3 else 1)
        GLES30.glUniform1f(commitProg.loc("u_layerOpacity"), layerOpacity)
    }

    private fun bindTextures(layerTex: Int, strokeTex: Int, colorKey: Long? = null, select: Int = whiteTex) {
        // SEL-c: unit 3 is the selection the stroke paints inside; white (no clip) for every other caller.
        GLES30.glUniform1i(commitProg.loc("u_select"), 3)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, select)
        val moment = colorKey?.let(stampColors::textureFor)
        GLES30.glUniform1i(commitProg.loc("u_coloredStroke"), if (moment != null) 1 else 0)
        GLES30.glUniform1i(commitProg.loc("u_colorMoments"), 2)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, moment ?: clearTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, layerTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, strokeTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    /** Maps a tile's own square onto the whole render target (column-major). */
    private fun tileToClip(ox: Float, oy: Float): FloatArray {
        val s = 2f / size
        return floatArrayOf(s, 0f, 0f, 0f, s, 0f, -ox * s - 1f, -oy * s - 1f, 1f)
    }

    private fun put(layerId: String, key: Long, tex: Int?, celId: String? = null) {
        MediaStores.parse(layerId)?.let { (owner, store) ->
            val o = storeOrCreate(owner)
            val tiles = payload(o, store, planeOf(o, celId))
            if (tex == null) tiles.remove(key) else tiles[key] = tex
            return
        }
        val layer = storeOrCreate(layerId)
        val store = planeTiles(layer,celId)
        if (tex == null) store.remove(key) else store[key] = tex
        invalidateProjection(layer)
    }

    private fun attach(tex: Int) {
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
    }

    /** True while [tex] still has memory the driver can read. A name that is gone is asked first: its attach is refused and
     *  would leave the tile read before it on the framebuffer, which reads as healthy (JBX-35). */
    private fun tileReadable(tex: Int): Boolean {
        if (!GLES30.glIsTexture(tex)) return false
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, readFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_READ_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, tex, 0)
        return GLES30.glCheckFramebufferStatus(GLES30.GL_READ_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
    }

    /** Debug bench only (DuplicateFailureBench, R2-JB-01): the layer tile that cannot be made, counted down from here; -1 in the app. */
    internal var benchFailLayerTileIn = -1
    /** Debug bench only: how many tiles in a row fail from that one on. */
    internal var benchFailLayerTiles = 1
    /** Debug bench only (L6): the next stroke commit's first new layer tile fails as if the driver were short; once. */
    internal var benchFailCommitTile = false

    private fun newLayerTile(): Int {
        if (benchFailLayerTileIn >= 0 && benchFailLayerTileIn-- == 0) {
            if (--benchFailLayerTiles > 0) benchFailLayerTileIn = 0
            throw GraphicsMemoryException("bench: no graphics memory for a layer tile")
        }
        return freeLayerTex.removeLastOrNull() ?: newTexture(size, GLES30.GL_RGBA8, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE)
    }

    private fun newStrokeTile(): Int {
        val tex = if (strokeIsRgba) {
            freeSmudgeTex.removeLastOrNull() ?: newTexture(size, smudgeInternal, GLES30.GL_RGBA, smudgeType)
        } else {
            freeStrokeTex.removeLastOrNull() ?: newTexture(size, strokeInternal, GLES30.GL_RED, strokeType)
        }
        attach(tex)
        // JBX-41: a tile with no memory behind it drew nothing, and its refused attach left the tile before it bound, so its
        // clear and its dabs landed on another tile of the stroke. Refused (and let go, never pooled) before anything draws.
        refuseUnusableTile(tex, "stroke tile")
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        return tex
    }

    private fun releaseStrokeTiles() {
        tileDabs.clear(); tileTufts.clear(); stampRuns.clear()
        var tipFailure: Throwable? = null
        try { endStampTipMasks() } catch (error: Throwable) { tipFailure = error }
        try {
        stampColors.clear()
        // Back into the pool it came from: a smudge's RGBA tiles and a stamp's single-channel tiles are not interchangeable.
        liquifyPass?.endStroke(); liquify = null
        if (strokeIsRgba) { freeSmudgeTex.addAll(strokeTiles.values); trimPool(freeSmudgeTex, 16) }
        else { freeStrokeTex.addAll(strokeTiles.values); trimPool(freeStrokeTex, 32) }
        strokeTiles.clear()
        periodicPickup.values.forEach { if (it != 0) recycleLayerTex(it) }
        periodicPickup.clear(); strokeReads.clear()
        } catch (error: Throwable) {
            val first = tipFailure
            if (first == null) throw error else if (first !== error) first.addSuppressed(error)
        }
        tipFailure?.let { throw it }
    }

    /** Names deleted because the driver had no memory behind them ([initializeTile]): never pooled when a caller lets them go. */
    private val deadTextures = HashSet<Int>()

    private fun recycleLayerTex(tex: Int) {
        if (forgettingGraphicsContext || tex == 0) return
        if (deadTextures.remove(tex)) return
        // Twice in a pool, the next two tiles would share it, and freeing one would take the other's memory.
        if (tex in freeFloatTex || tex in freeLayerTex) {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("texture $tex retired twice", Throwable())
            return
        }
        // Scene caches, baked slabs and UndoLog endpoints all retire through this hook.
        // The pool still owns a recycled allocation; future budgets count that actual owner.
        recordedWorkingTiles.forget(physicalContextEpoch, tex)
        if (tex in floatNames) {
            freeFloatTex.addLast(tex)
            while (freeFloatTex.size > 16) freeFloatTex.removeFirst().let {
                floatNames.remove(it)
                GLES30.glDeleteTextures(1, intArrayOf(it), 0)
                if (it != 0) recordedWorkingTiles.forget(physicalContextEpoch, it)
            }
            return
        }
        freeLayerTex.addLast(tex)
        trimPool(freeLayerTex, 64)
    }

    /**
     * The driver ran short ([GraphicsMemoryException]): every pooled spare texture is given back to it. The pools refill as
     * tiles are let go. Returns how many went.
     */
    fun freeSpareTextures(): Int {
        val n = freeFloatTex.size + freeLayerTex.size + freeStrokeTex.size + freeSmudgeTex.size
        while (freeFloatTex.isNotEmpty()) freeFloatTex.removeFirst().let {
            floatNames.remove(it)
            GLES30.glDeleteTextures(1, intArrayOf(it), 0)
            recordedWorkingTiles.forget(physicalContextEpoch, it)
        }
        trimPool(freeLayerTex, 0); trimPool(freeStrokeTex, 0); trimPool(freeSmudgeTex, 0)
        return n
    }

    private fun trimPool(pool: ArrayDeque<Int>, keep: Int) {
        while (pool.size > keep) {
            val texture = pool.removeFirst()
            GLES30.glDeleteTextures(1, intArrayOf(texture), 0)
            if (texture != 0) recordedWorkingTiles.forget(physicalContextEpoch, texture)
        }
    }

    /** A texture whose storage failed never becomes a tile: it would draw black and could not be read. */
    private fun refuseFailedStorage(name: IntArray, what: String) {
        val error = GLES30.glGetError()
        if (error == GLES30.GL_NO_ERROR) return
        cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("texture ${name[0]} $what: GL error $error")
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glDeleteTextures(1, name, 0)
        throw GraphicsMemoryException("The phone has no graphics memory for this stroke (GL error $error)")
    }

    private fun newTexture(dim: Int, internal: Int, format: Int, type: Int): Int = newTexture(dim, dim, internal, format, type)

    private fun newTexture(w: Int, h: Int, internal: Int, format: Int, type: Int): Int {
        val dim = if (w == h) w else 0
        val t = IntArray(1)
        GLES30.glGenTextures(1, t, 0)
        deadTextures.remove(t[0])
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit   // what an earlier pass left is not this allocation's
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, null)
        refuseFailedStorage(t, "${w}x$h")
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        if (dim == 1) {
            // The "no tile yet" texture: one transparent texel.
            val zero = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
            GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, 1, 1, format, type, zero)
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return t[0]
    }

    // The destination's 3x3 pen-down neighbourhood. Pixel pickup is capped at half a tile,
    // so every displaced source lies here, including negative coordinates and tile crossings.
    /** A pen-down tile of the stroke's layer, read back once per stroke. */
    private fun strokeRead(layerId: String, key: Long): ByteArray? =
        if (strokeReads.containsKey(key)) strokeReads[key] else readTile(layerId, key).also { strokeReads[key] = it }

    /**
     * Tile board: every pickup cell around [key] that is not wholly on the board gets the REPEATED picture (PeriodicTiles.compose
     * of the pen-down read-backs), so the texture pickup behind the pen reads across the seam. Cells wholly on the board keep
     * the layer's own tile. Made once per stroke; recycled with the stroke tiles.
     */
    private fun preparePeriodicPickup(tile: RectPx, key: Long) {
        val layer = strokeLayer ?: return
        val reader = TileReader { tx, ty -> strokeRead(layer.id, Tiles.key(tx, ty)) }
        for (dy in -1..1) for (dx in -1..1) {
            val cell = Tiles.key(Tiles.tx(key) + dx, Tiles.ty(key) + dy)
            if (cell in periodicPickup || PeriodicTiles.inside(tile, cell)) continue
            periodicPickup[cell] = PeriodicTiles.compose(tile, cell, reader)?.let { uploadTile(newLayerTile(), it) } ?: 0
        }
    }

    private fun bindPickupTiles(key: Long) {
        val layer = strokeLayer ?: return
        for (dy in -1..1) for (dx in -1..1) {
            val slot = (dy + 1) * 3 + dx + 1
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + 2 + slot)
            val cell = Tiles.key(Tiles.tx(key) + dx, Tiles.ty(key) + dy)
            val repeated = periodicPickup[cell]
            val source = if (repeated != null) repeated.takeIf { it != 0 } ?: emptyTexOf(layer)
                else visibleTiles(layer)[cell] ?: emptyTexOf(layer)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, source)
            GLES30.glUniform1i(smudgeProg.loc("u_pickup${dx + 1}${dy + 1}"), 2 + slot)
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
    }

    private fun enableContactAttributes(stride: Int, offset: Int) {
        for (i in 0..1) {
            GLES30.glEnableVertexAttribArray(5 + i)
            GLES30.glVertexAttribPointer(5 + i, 4, GLES30.GL_FLOAT, false, stride, offset + i * 16)
            GLES30.glVertexAttribDivisor(5 + i, 1)
        }
        GLES30.glEnableVertexAttribArray(7)
        GLES30.glVertexAttribPointer(7, 1, GLES30.GL_FLOAT, false, stride, offset + 32)
        GLES30.glVertexAttribDivisor(7, 1)
    }

    private fun upload(vbo: Int, data: FloatArray) {
        val b = newFloats(data.size).put(data)
        b.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, b, GLES30.GL_STATIC_DRAW)
    }

    private fun newFloats(n: Int): FloatBuffer =
        ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
}

/** SEL-c's sentence: a line-making stroke painted inside a selection stays paint (a record is redrawn unclipped). */
internal const val CLIPPED_AS_PAINT = "Painted inside the selection, so this stroke stays paint, not an editable line."

/** H12's sentence: once per stroke that was meant as a line but is kept as pixels. */
internal const val KEPT_AS_PIXELS = "This stroke was kept as pixels: its brush can't be redrawn later."
