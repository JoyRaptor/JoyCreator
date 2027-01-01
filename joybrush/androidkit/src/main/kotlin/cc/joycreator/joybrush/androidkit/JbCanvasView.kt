package cc.joycreator.joybrush.androidkit

import cc.joycreator.joybrush.core.doc.AnimationBoardOps
import cc.joycreator.joybrush.core.brush.toMaskGray

import android.content.Context
import cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas
import cc.joycreator.joybrush.core.brush.BLEND_MULTIPLY
import cc.joycreator.joybrush.core.brush.BLEND_SCREEN
import cc.joycreator.joybrush.core.brush.BrushRules
import cc.joycreator.joybrush.core.brush.ENGINE_MEDIA
import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.media.MediaBelly
import android.opengl.GLES30
import cc.joycreator.joybrush.androidkit.io.PaperResources
import cc.joycreator.joybrush.core.paper.ResolvedPaper
import cc.joycreator.joybrush.core.paper.PaperState
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Looper
import android.os.Handler
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.diag.BlendSelfCheck
import cc.joycreator.joybrush.androidkit.gl.FillRequest
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.SpritePreviewRequest
import cc.joycreator.joybrush.androidkit.gl.MASK_SUFFIX
import cc.joycreator.joybrush.androidkit.gl.maskStoreId
import cc.joycreator.joybrush.androidkit.gl.SmudgeParams
import cc.joycreator.joybrush.androidkit.input.MotionEventSamples
import cc.joycreator.joybrush.androidkit.input.RestingHand
import cc.joycreator.joybrush.androidkit.io.JbArchiveException
import cc.joycreator.joybrush.androidkit.tools.EyedropState
import cc.joycreator.joybrush.androidkit.tools.Eyedropper
import cc.joycreator.joybrush.androidkit.tools.FillPenRaster
import cc.joycreator.joybrush.androidkit.gl.lines.FillLine
import cc.joycreator.joybrush.androidkit.tools.TapFillRaster
import cc.joycreator.joybrush.core.select.foldInto
import cc.joycreator.joybrush.androidkit.tools.FillPenPreviewState
import cc.joycreator.joybrush.core.brush.ENGINE_FILL
import cc.joycreator.joybrush.core.fill.MaskPaintMode
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.input.PenAction
import cc.joycreator.joybrush.core.input.PenButton
import cc.joycreator.joybrush.core.input.PenButtonMap
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.MediaTileKey
import cc.joycreator.joybrush.androidkit.io.BoardSnapshot
import cc.joycreator.joybrush.androidkit.io.CanvasSnapshot
import cc.joycreator.joybrush.androidkit.io.LineOpenPlan
import cc.joycreator.joybrush.androidkit.io.LineSaveMapping
import cc.joycreator.joybrush.androidkit.io.PlaneItems
import cc.joycreator.joybrush.androidkit.io.SlabBytes
import cc.joycreator.joybrush.androidkit.io.TILE_BYTES
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LineAdmission
import cc.joycreator.joybrush.androidkit.lines.FrozenBrushCache
import cc.joycreator.joybrush.androidkit.lines.LineEditGate
import cc.joycreator.joybrush.androidkit.lines.LineEditResult
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.androidkit.lines.LineSnapshot
import cc.joycreator.joybrush.core.brush.BrushDabber
import cc.joycreator.joybrush.core.brush.WatercolourDabber
import cc.joycreator.joybrush.core.brush.ENGINE_WATERCOLOUR
import cc.joycreator.joybrush.core.brush.watercolourRuntime
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.mediaScale
import cc.joycreator.joybrush.core.brush.scaled
import cc.joycreator.joybrush.core.brush.FrozenBrushRegistry
import cc.joycreator.joybrush.core.brush.FrozenBrushResult
import cc.joycreator.joybrush.core.brush.ENGINE_SMUDGE
import cc.joycreator.joybrush.core.brush.ENGINE_TUFT
import cc.joycreator.joybrush.core.brush.TuftStroke
import cc.joycreator.joybrush.core.brush.DabInputs
import cc.joycreator.joybrush.core.brush.Scatter
import cc.joycreator.joybrush.core.brush.SplitMix
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.hasPixels
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.grain.GrainMath
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.GuideSnapper
import cc.joycreator.joybrush.core.guide.SymmetryMath
import cc.joycreator.joybrush.core.media.MediaSafety
import cc.joycreator.joybrush.core.symmetry.HardcodedTip
import cc.joycreator.joybrush.core.symmetry.LaneBrush
import cc.joycreator.joybrush.core.symmetry.SymmetryFamily
import cc.joycreator.joybrush.core.symmetry.SymmetryLane
import cc.joycreator.joybrush.core.symmetry.SymmetryLanes
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.layers.LayerBudget
import cc.joycreator.joybrush.core.layers.LayerStack
import cc.joycreator.joybrush.core.layers.LayerState
import cc.joycreator.joybrush.core.render.LayerMask
import cc.joycreator.joybrush.core.input.DirectionTracker
import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerMove
import cc.joycreator.joybrush.core.input.FingerSettings
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.input.StrokeSmoother
import cc.joycreator.joybrush.core.input.Tool
import cc.joycreator.joybrush.core.stroke.StrokeCapture
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.paint.Accumulate
import cc.joycreator.joybrush.core.paint.UndoLog
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.DabPlacer
import cc.joycreator.joybrush.core.paint.StrokeBlend
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.paint.TipShape
import cc.joycreator.joybrush.core.paint.tipShape
import cc.joycreator.joybrush.core.view.ViewTransform
import java.util.Locale
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * The Joy Brush drawing surface (JB-0.07): pen in, GPU paint out. Drop it into any Activity.
 *
 * UI thread: reads the pen, smooths ([StrokeSmoother]), turns the tip ([DirectionTracker]) and places
 * dabs ([DabPlacer]). GL thread: [GlPaintEngine] paints them. Dabs cross threads through queueEvent,
 * so the pen path is never blocked by rendering.
 *
 * A stroke is laid down in one of two ways. With [preset] null it is the hard-coded round [Brush]
 * below. With a brush FILE set, the dab itself is the file's answer ([BrushDabber], one call per
 * dab), its scatter is [Scatter]'s, and the engine's whole-stroke numbers -- opacity, accumulate,
 * blend and the tip -- are read off the same file. The file is read once per stroke, not per dab.
 *
 * Pen vs finger (owner's ruling): until a pen has been seen, ONE finger draws. The moment a pen is
 * seen a finger never draws here again — it navigates instead (JB-2.02), through [CanvasGestures]:
 * two fingers pan, zoom and turn the page, and a tap of two, three or four fingers is undo, redo
 * and hide-the-UI. A finger landing while the pen HOVERS, or within [PALM_GRACE_MS] of the pen
 * lifting, is ignored outright (palm rejection — a resting palm must never drag the page), and a
 * second finger landing during a finger stroke cancels that stroke and hands the stream to the
 * gestures. A cancelled touch discards the stroke.
 *
 * The view transform is [view]: a pen sample is recorded in DOCUMENT pixels, so every sample goes
 * through `view.screenToDoc` and the smoother is told the zoom, and the GL draw is handed
 * `view.docToClip` instead of a plain view matrix.
 */
class JbCanvasView(context: Context) : GLSurfaceView(context), UnibrushCanvasPort {

    /** The brush in use. Change it between strokes. */
    data class Brush(
        val argb: Int = 0xFF1B1B22.toInt(),
        val sizePx: Float = 12f,
        val minSizeFraction: Float = 0.15f,
        val opacity: Float = 1f,
        val flow: Float = 1f,
        val spacing: Float = 0.04f,
        val accumulate: Accumulate = Accumulate.WASH,
        val erase: Boolean = false,
        val followDirection: Boolean = false,
        val tip: TipShape = TipShape(),
    )

    var brush = Brush()
    var smoothing = 0.35f
    /** Actual settings resolve once for each Unibrush stamp contact, then travel with its raw record. */
    @Volatile override var stabilizerPreference = cc.joycreator.joybrush.core.input.StabilizerPreference()

    /**
     * The brush FILE in use (JB-1.05b), or null for the hard-coded round [Brush] above. Change it
     * between strokes: a stroke in progress keeps the preset it started with, so every dab of one
     * stroke comes from one file and one seed.
     *
     * Setting it re-reads the symmetry's safe zone: the zone is the brush's reach around the
     * symmetry centre, so it changes with the brush.
     */
    @Volatile var preset: BrushPreset? = null
        set(value) {
            field = value
            if (value?.engine == ENGINE_WATERCOLOUR) requestWatercolourPrewarm()
            if (value?.engine == ENGINE_MEDIA) requestMediaPrepare()
            refreshSafeZone()
        }

    /** Stable immutable bundle per library brush; called once at contact on the UI thread. */
    override var brushPngs: ((BrushPreset) -> cc.joycreator.joybrush.core.brush.FrozenBrushPngs?)? = null
    private val stampTips = cc.joycreator.joybrush.androidkit.gl.StampTipResolver()
    private var strokeTips: cc.joycreator.joybrush.core.brush.StampTipResources? = null

    /**
     * True once the person has moved the smoothing slider, and only then does the slider beat the
     * brush file's own `smoothing` -- so Ink keeps its 0.35 and Pencil its 0.2 without either of
     * those numbers being written down here.
     */
    @Volatile var smoothingFromUser = false

    @Volatile private var documentPaperState = Paper()
    @Volatile var paper: ResolvedPaper = PaperState.resolve(documentPaperState, PaperResources.catalogue)
        set(v) {
            val backdropChanged = field != v
            field = v
            documentPaperState = documentPaperState.copy(textureId=v.surface?.id,lookId=v.look?.id,
                textureScale=v.scale,color=paperHex(v.baseArgb),tint=if(v.tintSet)paperHex(v.baseArgb) else null,
                show=v.show,bite=v.bite,light=v.light,screenTransparent=v.screenTransparent)
            if (Looper.myLooper() == Looper.getMainLooper()) {
                val next = documentPaperState
                onGl { engine.setDocumentPaper(next) }
            }
            requestRender()
            // Runtime fixtures and resolved-paper changes also change icon contrast, without a paper history visit.
            if (backdropChanged) {
                if (Looper.myLooper() == Looper.getMainLooper()) onPaperBackdropChanged?.invoke()
                else post { onPaperBackdropChanged?.invoke() }
            }
        }
    val documentPaper: Paper get() = documentPaperState
    /** Display invalidation only; observers sample after the next rendered frame. Always delivered on the UI thread. */
    var onPaperBackdropChanged: (() -> Unit)? = null
    var onPaperChanged: ((Paper) -> Unit)? = null
    var onBeforeHistoryChange: (() -> Unit)? = null
    @Volatile private var paperRevision = 0L
    @Volatile private var paperHistoryRevision = 0L
    private val pendingPaperVisits = ArrayDeque<Pair<Paper,Paper>>()

    /** Keep exact nullable defaults/export flags rather than round-tripping through resolved values. */
    fun applyDocumentPaper(value: Paper) {
        paperRevision++
        paper = PaperState.resolve(value, PaperResources.catalogue)
        documentPaperState = value
        onGl { engine.setDocumentPaper(value) }
        onPaperChanged?.invoke(value)
    }

    fun commitPaperVisit(before: Paper) {
        val after = documentPaperState
        if (before == after) return
        pendingPaperVisits.addLast(before to after)
        if (!drawing) flushPaperVisits()
    }

    private fun flushPaperVisits() {
        while (pendingPaperVisits.isNotEmpty()) {
            val (before,after) = pendingPaperVisits.removeFirst()
            onGl { engine.recordPaperChange(before,after); reportHistory() }
        }
    }

    var paperArgb: Int
        get() = paper.baseArgb
        set(v) { paper = paper.copy(baseArgb=v or 0xFF000000.toInt(),tintSet=true) }

    /** A missing catalogue id is reported but never prevents opening the drawing. */
    @Volatile var paperWarnings: List<String> = emptyList()
        private set

    /**
     * Zoom, rotation and pan (JB-2.02) — the one place that says where the document is on the
     * screen. Public so the screen can fit the board or put it back where it was; the gesture
     * machine writes to it, nothing else does.
     *
     * UI thread only. The GL thread never reads it: [requestRender] (called on the UI thread after
     * every change) copies the four numbers into [drawView] in one go, so a frame can never pair
     * one gesture step's zoom with another's pan.
     */
    val view = ViewTransform()

    /** GL thread's copy of [view], replaced whole — never mutated — so it cannot be half-updated. */
    @Volatile private var viewSnapshot = floatArrayOf(1f, 0f, 0f, 0f)
    private val drawView = ViewTransform()

    /**
     * Called when four fingers tap: JB-2.01's chrome hides or comes back.
     */
    var onToggleUi: (() -> Unit)? = null

    /** Called on the UI thread whenever a pan, zoom or turn moves the page (JB-2.01: the top icons re-read what is behind them). */
    var onViewMoved: (() -> Unit)? = null

    // ── guides (JB-2.12) ─────────────────────────────────────────────────────

    /**
     * The guides strokes are pulled onto (JB-2.12a's GuideSnapper), or empty for none. The screen sets it from its guide
     * settings — empty when snapping is off, even with the lines showing. Read at pen-down.
     */
    @Volatile var snapTo: List<Guide> = emptyList()

    /**
     * The symmetry line, when the brush is to be copied across it. The screen sets it from its guide settings and null
     * turns it off. Read at pen-down: a stroke is never copied onto a line that moved halfway through it.
     *
     * Setting it re-reads the safe zone: the zone is the brush's reach around the symmetry centre,
     * so it moves with the line.
     */
    @Volatile var symmetryGuide: Guide.Symmetry? = null
        set(value) {
            field = value
            refreshSafeZone()
        }

    /**
     * The safe zone of the media symmetry, in document px: the radius about the symmetry centre the
     * pen may paint in, or 0 when there is none. The overlay draws it (the dotted circle and the
     * darkening outside it).
     *
     * It is the zone for the CURRENT guide and brush, so it changes when either does; the view says
     * so through [onSafeZoneChanged].
     */
    @Volatile var safeZoneRadiusDocPx: Float = 0f
        private set

    /** True while the brush in hand is a media brush (the pencil, the watercolour or the oil). */
    @Volatile var mediaBrushInHand: Boolean = false
        private set

    /** Called on the UI thread when the safe zone changed (the guide moved, or the brush changed). */
    var onSafeZoneChanged: (() -> Unit)? = null

    /**
     * Re-reads the safe zone: the radius the media brushes may paint in under the current guide.
     *
     * The radius is the one the media engine will use for the stroke (the pin's own placement of the
     * window, and the brush's own reach): see [MediaSafety.safeRadiusFor]. It is zero when there is
     * no media brush in hand, no symmetry, or no safe zone at all — a brush that reaches further than
     * the window can hold is refused in words when the stroke begins.
     */
    private fun refreshSafeZone() {
        val p = preset
        val spec = p?.media
        mediaBrushInHand = spec != null
        val guide = symmetryGuide?.takeIf { it.count >= 2 }
        val centre = guide?.let { SymmetryMath.centre(it) }
        // JBX-01: the atlas has no reach limit and pins nothing for symmetry (since 11-11), so the circle and the dimming
        // would mean nothing there; only the old Window engine keeps its safe zone.
        val radius = if (centre != null && spec != null && p != null && !mediaAtlasEnabled) {
            MediaSafety.safeRadiusFor(centre.x, centre.y, spec.scaled(p.mediaScale()).reachDocPx())
        } else 0.0
        safeZoneRadiusDocPx = if (radius > 0.0) radius.toFloat() else 0f
        onSafeZoneChanged?.invoke()
    }

    /** Called on the UI thread when the stroke in progress locks onto a guide (true) and when it ends (false). */
    var onGuideLock: ((Boolean) -> Unit)? = null

    private var snapper: GuideSnapper? = null
    private var lockShown = false

    /** Outstanding [sampleScreen] requests: view px as x,y pairs, and who wants the answer. All answered after the next frame. */
    private val screenSamples = java.util.concurrent.ConcurrentLinkedQueue<SampleRequest>()

    /** One waiting [sampleScreen]; [latestWins] ones (the eyedropper's moves) are replaced by a newer one before they are read. */
    private class SampleRequest(val points: FloatArray, val latestWins: Boolean, val answer: (IntArray) -> Unit)

    /** One 4-byte readback buffer, reused (GL thread only). */
    private var readPixel: java.nio.ByteBuffer? = null

    /**
     * The colours actually SHOWN at [points] (view px, x,y pairs), read from the screen right after the next frame is drawn
     * and handed to [onColors] on the UI thread as opaque ARGB, one per point. This is what is on the glass — every layer,
     * the paper, and the grey outside the page — which is exactly what an icon over the picture has to be legible against.
     * Every request is answered (the top icons and the eyedropper both ask, and neither may starve the other).
     */
    fun sampleScreen(points: FloatArray, onColors: (IntArray) -> Unit) {
        screenSamples.add(SampleRequest(points.copyOf(), false, onColors))
        requestRender()
    }

    /**
     * Like [sampleAt], for a stream of moves where only the newest answer matters (the eyedropper dragging): a still-waiting
     * earlier move is dropped before the GL readback and its callback is never called (eyedropMove's callback already ignores
     * anything but the newest). Plain [sampleScreen] requests and the final lift pick are never dropped.
     */
    fun sampleAtLatest(screenX: Float, screenY: Float, onColor: (Int) -> Unit) {
        screenSamples.removeIf { it.latestWins }
        screenSamples.add(SampleRequest(floatArrayOf(screenX, screenY), true) { c -> onColor(c[0]) })
        requestRender()
    }

    /**
     * FLD-f: the canvas floats over another app, with nothing behind the paint: no paper, and a surface that lets what is under
     * the window through. The paper itself is unchanged (paint still feels its grain). Set before the view is put in a window.
     */
    var seeThrough: Boolean
        get() = engine.seeThrough
        set(on) {
            engine.seeThrough = on
            holder.setFormat(if (on) android.graphics.PixelFormat.TRANSLUCENT else android.graphics.PixelFormat.OPAQUE)
            requestRender()
        }

    /** The colour a frame without the engine starts from: the paper, or nothing at all when [seeThrough]. */
    private fun clearToPaper(argb: Int) =
        if (engine.seeThrough) GLES30.glClearColor(0f, 0f, 0f, 0f)
        else GLES30.glClearColor(((argb shr 16) and 0xFF) / 255f, ((argb shr 8) and 0xFF) / 255f, (argb and 0xFF) / 255f, 1f)

    /** GL thread, after the frame: answers every waiting [sampleScreen]. A point off the surface reads as black. */
    private fun answerScreenSample() {
        while (true) answerOne(screenSamples.poll() ?: return)
    }

    private fun answerOne(req: SampleRequest) {
        val pts = req.points
        val out = IntArray(pts.size / 2)
        val px = readPixel ?: java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder()).also { readPixel = it }
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        for (i in out.indices) {
            val x = pts[2 * i].toInt()
            val y = viewH - 1 - pts[2 * i + 1].toInt()
            if (x < 0 || y < 0 || x >= viewW || y >= viewH) { out[i] = OPAQUE_BLACK; continue }
            px.clear()
            GLES30.glReadPixels(x, y, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
            val r = px.get(0).toInt() and 0xFF
            val g = px.get(1).toInt() and 0xFF
            val b = px.get(2).toInt() and 0xFF
            out[i] = OPAQUE_BLACK or (r shl 16) or (g shl 8) or b
        }
        val answer = req.answer
        post { answer(out) }
    }

    /** Called on the UI thread after each committed stroke / undo / redo (e.g. to enable buttons). */
    var onHistoryChanged: ((canUndo: Boolean, canRedo: Boolean) -> Unit)? = null

    /**
     * Every touch and hover event, before any of this view's own handling (JB-0.06). The hidden
     * pen diagnostics overlay listens here and nothing else uses it, so drawing is unaffected.
     */
    var onRawEvent: ((MotionEvent) -> Unit)? = null

    /**
     * Called on the UI thread when a snapshot cannot be taken (JB-0.08b), with the reason in words.
     * The screen shows it: a save that failed has to say so, or the drawing is simply gone.
     */
    var onSnapshotFailed: ((String) -> Unit)? = null
    /** A save found tiles the graphics driver had lost; they are blank now and the rest was saved. */
    var onTilesLost: ((Int) -> Unit)? = null

    /**
     * Whether the pen is mid-stroke right now (R11). A snapshot taken in that state captures the
     * tiles as they were BEFORE this stroke, so a save that ran then would write a drawing missing
     * the mark the person is making at that instant — and the autosave is precisely where that
     * matters. The screen asks before it saves and never ends or cancels a stroke to make the
     * question easier.
     *
     * This is the UI thread's own [drawing] flag and not the engine's, on purpose (JB-0.08b review
     * finding 4): the engine's `strokeLayer` is written on the GL thread and read here with no
     * synchronisation. And the UI flag is the exact one: [finishStroke] and [cancelStroke] clear it
     * only AFTER they have queued the stroke's end on the GL thread, and a snapshot is queued behind
     * that, so a snapshot asked for while this reads false always sees the finished stroke.
     */
    val strokeInProgress: Boolean get() = drawing

    /**
     * Called on the UI thread when a stroke has ended OR been cancelled, after its end is queued on
     * the GL thread. This is the one signal a save that was waiting for the pen is released by; an
     * undo, redo or clear is a history event and is NOT it (JB-0.08b review finding 2).
     */
    var onStrokeEnded: (() -> Unit)? = null
    /**
     * SEL-i: realistic paint let go of the paint selection (its stroke ended and its water stopped, or dried where it lay).
     * Main thread. Until then [mediaClipHeld]: the selection's paint must not be lifted while the water still writes it.
     */
    var onMediaClipReleased: (() -> Unit)? = null
    val mediaClipHeld: Boolean get() = engine.mediaClipped

    /**
     * Opt-in UI-thread diagnostic source, never a document/history/save transaction. The observer
     * present at contact receives that contact's result. Null avoids freezing and raw buffering.
     * A refusal concerns capture only: the existing drawing tool continues normally.
     * Completion follows queuing endStroke, before any GPU commit confirmation: it is not save truth.
     */
    var onDiagnosticStrokeCapture: ((DiagnosticStrokeCaptureResult) -> Unit)? = null

    /** The values actually handed to beginStroke, after the live dabber evaluates its first dab. */
    data class DiagnosticStrokeStart(val colorArgb: Int, val opacity: Float, val hardness: Float)

    sealed class DiagnosticStrokeCaptureResult {
        /**
         * [physicalCelId] is the known document Cel.id, unknown on a fresh canvas. It is not the
         * engine's null-for-shared-plane address; no engine mapping, cel or sequence is allocated.
         */
        data class Captured(val layerId: String, val physicalCelId: String?, val blend: StrokeBlend,
                            val brush: FrozenBrushResult, val record: StrokeRecord,
                            val start: DiagnosticStrokeStart) : DiagnosticStrokeCaptureResult()
        data class Refused(val reason: String) : DiagnosticStrokeCaptureResult()
    }

    private class DiagnosticContact(val observer: (DiagnosticStrokeCaptureResult) -> Unit,
                                    val layerId: String, val physicalCelId: String?, val blend: StrokeBlend,
                                    val brush: FrozenBrushResult, val capture: StrokeCapture) {
        var sampleCount = 0
        var start: DiagnosticStrokeStart? = null
    }
    private var diagnosticContact: DiagnosticContact? = null
    private var diagnosticSerial = 0L

    private fun refuseDiagnosticCapture(reason: String) {
        val contact = diagnosticContact ?: return
        diagnosticContact = null
        contact.capture.cancel()
        contact.observer(DiagnosticStrokeCaptureResult.Refused(reason))
    }

    private fun finishDiagnosticCapture(): Pair<(DiagnosticStrokeCaptureResult) -> Unit, DiagnosticStrokeCaptureResult>? {
        val contact = diagnosticContact ?: return null
        diagnosticContact = null
        if (strokeWatercolour?.capped == true) {
            contact.capture.cancel()
            return contact.observer to DiagnosticStrokeCaptureResult.Refused("Diagnostic capture cannot replay a capped watercolor stroke")
        }
        val record = contact.capture.finish() ?: return null
        val start = contact.start ?: return contact.observer to DiagnosticStrokeCaptureResult.Refused(
            "Diagnostic contact did not produce live dabs")
        return contact.observer to DiagnosticStrokeCaptureResult.Captured(contact.layerId, contact.physicalCelId,
            contact.blend, contact.brush, record.copy(colorArgb=start.colorArgb), start)
    }

    private fun diagnosticCaptureRefusal(p: BrushPreset?, erase: Boolean, amount: Float): String? {
        val layer = boardDocument?.layers?.firstOrNull { it.id == activeLayer }
        return when {
            p == null -> "Diagnostic capture needs a brush preset; the built-in round brush is unsupported"
            editingMask -> "Diagnostic capture does not support masks"
            p.engine !in setOf("stamp", ENGINE_WATERCOLOUR) -> "Diagnostic capture does not support the ${p.engine} engine"
            p.line != null -> "Diagnostic capture does not support line shaping"
            p.engine == ENGINE_WATERCOLOUR && (erase || p.blend == "erase") -> "Diagnostic capture does not support watercolor erasers"
            p.blend !in setOf("normal", "erase", BLEND_MULTIPLY, BLEND_SCREEN) -> "Diagnostic capture does not support the ${p.blend} blend"
            p.tip.sampled != null || p.tip.dual != null || p.tip.source != "procedural" || (p.tipTexture.enabled && p.tipTexture.source == "image") ||
                (p.paperGrain.enabled && p.paperGrain.source == "image") -> "Diagnostic capture does not carry image or dual-tip resources"
            tileBoardId != null -> "Diagnostic capture does not support tiling"
            layer != null && layer.kind != LayerKind.PAINT -> "Diagnostic capture needs a paint layer"
            layer?.animatedIn != null || layer?.regions?.isNotEmpty() == true -> "Diagnostic capture does not resolve region or animated cel ownership"
            layer?.cels?.any { it.floatTiles.isNotEmpty() } == true -> "Diagnostic capture does not support a layer with media payload"
            layer != null && (layer.cels.singleOrNull() == null ||
                layer.cels.singleOrNull()?.id != (layer.sharedCelId ?: layer.cels.singleOrNull()?.id)) ->
                "Diagnostic capture cannot resolve the physical shared cel"
            !amount.isFinite() || amount !in 0f..1f || !view.zoom.isFinite() || view.zoom <= 0f ->
                "Diagnostic capture needs valid live smoothing and zoom"
            else -> null
        }
    }

    /** The fill pen's transient shape. Screen owns its transparent overlay; never saved. */
    var onFillPreview: ((FillPenPreviewState?) -> Unit)? = null
    private val fillSamples = ArrayList<PenSample>()
    private val fillPoints = AppendOnlyPts()

    /**
     * The fill pen's outline so far, for the preview. Only ever appended to by the input thread; [snapshot] is an O(1) view of
     * the first n points: its backing array is never changed below n, and growing makes a NEW array (the old one stays with
     * whoever holds a snapshot), so the UI thread never reads the list the input thread is still adding to.
     */
    private class AppendOnlyPts : AbstractList<Pt>() {
        private var data = arrayOfNulls<Pt>(256)
        private var n = 0

        override val size: Int get() = n
        override fun get(index: Int): Pt {
            if (index < 0 || index >= n) throw IndexOutOfBoundsException()
            return data[index]!!
        }

        fun addPoints(items: List<Pt>) {
            if (n + items.size > data.size) data = data.copyOf(maxOf(data.size * 2, n + items.size))
            for (p in items) data[n++] = p
        }

        fun clear() { data = arrayOfNulls(256); n = 0 }

        fun snapshot(): List<Pt> {
            val d = data
            val count = n
            return object : AbstractList<Pt>() {
                override val size: Int get() = count
                override fun get(index: Int): Pt {
                    if (index < 0 || index >= count) throw IndexOutOfBoundsException()
                    return d[index]!!
                }
            }
        }
    }
    private var fillSerial = 0L
    private var fillSmoothing = 0f
    private var fillZoom = 1f
    /** JBX-22: the symmetry line the fill stroke in progress is copied across, frozen at pen-down; null = none. */
    private var fillSymmetry: Guide.Symmetry? = null
    private var fillArgb = 0
    private var fillOpacity = 1f
    private var fillPath = 0.0

    // ── colour (JB-2.03a) ────────────────────────────────────────────────────

    /** The colour strokes are drawn in, or null for the brush's own. UI thread. Read when a stroke begins. */
    /** Always solid: how see-through paint is belongs to the brush's opacity (paint ignores a colour's alpha; lines and fills would not). */
    @Volatile var colorArgb: Int? = null
        set(value) { field = value?.let { it or OPAQUE_BLACK } }
    /** Secondary palette color; absent palette information explicitly falls back to white. */
    @Volatile override var secondaryColorArgb: Int? = null
    private var contactColors: cc.joycreator.joybrush.core.brush.StrokeColors? = null

    /** Called on the UI thread after an eyedropper result has been taken ([colorArgb] is already set). */
    var onColorPicked: ((Int) -> Unit)? = null

    /** The eyedropper's ring to draw, or null to hide it. The screen owns the overlay that draws it. */
    var onEyedrop: ((EyedropState?) -> Unit)? = null

    /** Long-press on the canvas picks a colour (default on; a setting can turn it off). */
    var longPressEyedropper = true

    /** What the pen's buttons do (R42). The screen loads the person's own map; until it does, the defaults. */
    var penButtons: PenButtonMap = PenButtonMap.DEFAULT

    /** The colour a new stroke starts with: the override if there is one, else the brush's. */
    val strokeColor: Int get() = colorArgb ?: brush.argb

    private val engine = GlPaintEngine().also {
        // Undo letting its oldest steps go over the memory budget is said once per drawing, never done silently.
        it.undo.onFirstTrim = { kept -> post { onNotice?.invoke(UndoLog.trimmedSentence(kept)) } }
        // A stroke meant as an editable line that had to stay pixels (v1.2 H12), said once for that stroke.
        it.onLineNotice = { said -> post { onNotice?.invoke(said) } }
    }

    /**
     * Pencil, watercolour and oil (MEDIA_ENGINE_PLAN step 4c), on the GL thread beside [engine]. It asks the phone how much
     * memory is free before it makes its window (the Lead's rule: refuse in words, never fail mid-stroke).
     */
    private val mediaCanvas = MediaCanvas(engine, memory = {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        info.availMem to info.threshold
    })

    /** The brush drawer's previews, drawn on a throwaway engine of this GL context ([renderBrushPreview]). GL thread only. */
    private val brushPreviews = cc.joycreator.joybrush.androidkit.preview.BrushPreviewRenderer.forContext(context)

    /** The watercolour brush's water now while a stroke is going on, else null (the tilt pad's water gauge, UI-JBRAND). */
    val mediaLiveWater: Double? get() = mediaCanvas.liveWater

    /** P035 "Keeps its water" for the brush in hand (off by default): the next watercolour stroke starts with what the last left. */
    var mediaKeepsWater: Boolean
        get() = mediaCanvas.keepsWater
        set(v) { mediaCanvas.keepsWater = v }

    /** With [mediaKeepsWater] on: the water the brush holds between strokes (the gauge at rest), or null when it starts full. */
    val mediaRestingWater: Double? get() = mediaCanvas.restingWater

    /** P034: oil picks up the colour of the layer's own pixels it crosses (on by default; off = as before 12-09). */
    var oilPicksUpUnderneath: Boolean
        get() = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.groundPick > 0f
        set(v) { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.groundPick = if (v) 1f else 0f }

    /** The jar: a brush that keeps its water starts its next stroke full. */
    fun mediaRefillWater() = onGl { mediaCanvas.refillWater() }

    /** Debug A/B only: the media window's pre-2026-10-10 placement and write-back (see MediaCanvas.legacyWindow). */
    var mediaLegacyWindow: Boolean
        get() = mediaCanvas.legacyWindow
        set(v) { mediaCanvas.legacyWindow = v }

    /** Debug comparison only: the water's coarser time step (see MediaCanvas.wetQuality); null = shipped. */
    var mediaWetQuality: cc.joycreator.joybrush.core.media.WetConstants?
        get() = mediaCanvas.wetQuality
        set(v) { mediaCanvas.wetQuality = v }

    /** Debug A/B only: new media engines draw through the media atlas (MediaAtlasGl.enabled; off until it ships). */
    var mediaAtlasEnabled: Boolean
        get() = cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasGl.enabled
        set(v) { cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasGl.enabled = v }

    /**
     * The owner's paint-engine switch (the ⋯ menu): realistic paint through the media atlas (the whole layer, no window
     * edge) or the old 1024 px window. Takes effect at once: the engine in use writes back and is let go.
     */
    fun setMediaAtlas(on: Boolean) {
        if (mediaAtlasEnabled == on) return
        mediaAtlasEnabled = on
        onGl { mediaCanvas.releaseEngine() }
        refreshSafeZone()   // JBX-01: the dotted zone belongs to the Window engine only
    }

    /**
     * The owner's water-detail switch (the ⋯ menu, 2026-11-10): the water on cells of 2 x 2 pixels (paint, paper and look stay
     * full resolution; tasks/joybrush/specs/COARSE_WATER_20261021.md) runs about twice the steps a second, and each step
     * carries running water twice as far, so drips run about four times as fast; the paper's fine tooth beads less. Off =
     * the full-resolution water. Takes effect at once: the engine in use writes back and is let go (water stores keep one
     * format, so wet paint carries over).
     */
    fun setMediaFastWater(on: Boolean) {
        val e = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine
        // The wet sheet's grid: fewer, wider cells for Fast (the next sheet laid takes it).
        // The owner, 2026-11-11: "I'd rather have it flow just a little bit slower and be less pixelated": the sheet always
        // takes the finer grid now; Fast only speeds the old in-the-layer water.
        cc.joycreator.joybrush.androidkit.gl.media.WetSheet.longCells = cc.joycreator.joybrush.core.media.WetSheetMath.LONG_DETAILED
        if (e.coarseWaterDefault == on) return
        e.coarseWaterDefault = on
        onGl { mediaCanvas.releaseEngine() }
    }

    /**
     * The owner's paint-detail switch (the ⋯ menu, MED-b 2026-12-18, a trial): realistic paint's working planes in 16-bit
     * floats, about a quarter faster for big oil and knives; the look may differ slightly. Off = the 32-bit planes. Takes
     * effect at once: the engine in use writes back and is let go (the stores keep their format, so wet paint carries over).
     */
    fun setMediaFastPaint(on: Boolean) {
        val e = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine
        if (e.fastPaintDefault == on) return
        e.fastPaintDefault = on
        onGl { mediaCanvas.releaseEngine() }
    }

    /**
     * The owner's running-water switch (the ⋯ menu, ATL-e step 1 2026-12-19, a trial): on a tilted paper the bead's slope is
     * taken with its blur and read in one tap (MediaLayerEngine.quickTilt), about a tenth faster a frame on the Note 9; the
     * drips may fall a little differently. Takes hold at the next stroke on an empty wet sheet (WetSheet remakes its engine
     * then, as for the paper-fibres switch), so a wash still wet is never dried early. Watercolour in the tiles (the sheet off)
     * takes it when its engine is next made.
     */
    fun setMediaQuickTilt(on: Boolean) {
        val e = cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine
        if (e.quickTiltDefault == on) return
        e.quickTiltDefault = on   // nothing let go here: releasing would dry a wash still wet
    }

    /**
     * The owner's drip-detail switch (the ⋯ menu, W1-MEDa 2026-12-22, a trial): while a wash's water runs down a tilted page it
     * moves onto 2 x 2 cells (paint stays full detail), back to full detail when it settles or the brush paints (WetSheet,
     * CoarseRun). The sheet reads it every frame.
     */
    fun setMediaCoarseRun(on: Boolean) { cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine.coarseRunDefault = on }

    /**
     * The owner's watercolour switch (the ⋯ menu, 2026-11-10): wet watercolour on the wet sheet (WetSheet,
     * tasks/joybrush/specs/WET_SHEET_20261110.md) or in the layer's tiles as before. Turning it off prints what the sheet
     * holds into its layer first.
     */
    fun setWetSheet(on: Boolean) {
        val s = cc.joycreator.joybrush.androidkit.gl.media.WetSheet
        if (s.enabled == on) return
        s.enabled = on
        if (!on) onGl { if (mediaCanvas.settleSheet()) reportHistory() }
    }

    /**
     * The owner's two tastes for a wet-sheet wash (the ⋯ menu, 2026-11-11). [wave]: how uneven a quick wash is laid
     * (WetSheet.wave: 0 even, WAVE_LITTLE, WAVE_MORE). [grain]: how strongly the paper's fine grain shows in it
     * (WetSheet.grainPrint: 0 none, 0.5, 1). Both take effect on the next stroke and the next frame.
     */
    fun setWashTaste(wave: Double, grain: Double) {
        val s = cc.joycreator.joybrush.androidkit.gl.media.WetSheet
        s.wave = wave.coerceIn(0.0, 2.0); s.grainPrint = grain.coerceIn(0.0, 2.0)
        requestRender()
    }

    /** The next frame of a wet sheet that only dries ([MediaCanvas.frameDelayMs]). */
    private val restingRender = Runnable { requestRender() }

    /** True while watercolour is still wet on the wet sheet (the more menu then offers "Dry the wash now"). Any thread; a frame may be behind. */
    val washIsWet: Boolean get() = mediaCanvas.sheetHolding

    /**
     * The hair dryer (the more menu, 2026-11-11): the wet sheet's wash dries where it lies and goes into its layer now,
     * instead of in the few minutes it takes by itself. Undo brings the last stroke back wet, as after any print.
     */
    fun dryWashNow() { onGl { if (mediaCanvas.settleSheet()) reportHistory() }; requestRender() }

    private val benchHog = ArrayList<Int>()

    /**
     * Bench only (the lost-tile hunt): takes about [mb] MB of graphics memory in 32 MB textures and holds it, each one
     * filled with noise so the driver really backs it and the phone cannot squeeze it (cleared to one colour, 3 GB cost
     * the Note 9 nothing: 2026-11-13), stopping at the first the driver cannot give. [done] hears what it got. The drawing
     * then paints with that much less room, as on a phone whose graphics memory is nearly gone.
     */
    fun benchHogGpu(mb: Int, done: (String) -> Unit) {
        onGl(allowLost = true) {
            val side = 2048
            val each = side * side * 8 / (1 shl 20)
            val fbo = IntArray(1); GLES30.glGenFramebuffers(1, fbo, 0)
            val noise = java.nio.ByteBuffer.allocateDirect(side * side * 8)
            ByteArray(1 shl 20).let { chunk -> val r = java.util.Random(20261113L); while (noise.hasRemaining()) { r.nextBytes(chunk); noise.put(chunk, 0, minOf(chunk.size, noise.remaining())) } }
            var got = 0
            var why = "all of it"
            while (got + each <= mb) {
                while (GLES30.glGetError() != GLES30.GL_NO_ERROR) Unit
                val t = IntArray(1); GLES30.glGenTextures(1, t, 0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, side, side, 0, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
                GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, t[0], 0)
                val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
                if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) {
                    noise.position((got / each * 4096) % (side * 8)).limit(noise.capacity())   // a different start each time
                    noise.rewind()
                    GLES30.glBindBuffer(GLES30.GL_PIXEL_UNPACK_BUFFER, 0)
                    GLES30.glTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, side, side, GLES30.GL_RGBA, GLES30.GL_HALF_FLOAT, noise)
                    GLES30.glFinish()
                }
                val err = GLES30.glGetError()
                if (status != GLES30.GL_FRAMEBUFFER_COMPLETE || err != GLES30.GL_NO_ERROR) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                    GLES30.glDeleteTextures(1, t, 0)
                    why = "the driver stopped: framebuffer status $status, GL error $err"
                    break
                }
                benchHog.add(t[0]); got += each
            }
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            GLES30.glDeleteFramebuffers(1, fbo, 0)
            val said = "graphics memory held: $got MB of $mb asked, in ${benchHog.size} textures ($why)"
            post { done(said) }
        }
        requestRender()
    }

    /** Bench only: paint store tiles read back and uploaded with the reused buffers ([GlPaintEngine.reuseMediaStaging]) or with new ones a tile. */
    fun benchReuseMediaStaging(on: Boolean) { onGl(allowLost = true) { engine.reuseMediaStaging = on; engine.readMediaAsHalves = on } }

    /**
     * How much pencil, watercolour and oil state (bytes of store tiles, uncompressed) a save keeps as workable paint; past
     * it the oldest paint is saved as its picture ([GlPaintEngine.mediaTilesToSave]). The screen sets it for the phone.
     */
    @Volatile var savePaintBudgetBytes: Long = cc.joycreator.joybrush.core.layers.LayerBudget.SAVE_PAINT_MAX_BYTES

    /** Bench only: lets go of what [benchHogGpu] took. */
    /** Bench: the watercolour line's finish as it was until 2026-11-16 (whole tiles for every batch of dabs), for a before and after on one build. */
    fun benchWcWholeTiles(on: Boolean) = onGl { engine.wcFinishWholeTiles = on }

    /** Bench: check every partial finish of the watercolour line against a whole one ([on]); [benchWcFinishReport] says how it went. */
    /** Bench (L6-b): stamps skip their empty pixels ([skip]), and each stroke is compared with the other way of drawing ([check]). */
    fun benchStamp(skip: Boolean, check: Boolean) = onGl {
        engine.benchStampSkip(skip); engine.stampCheck = check; engine.stampChecked = 0; engine.stampWrong = 0
    }
    /** Bench (L6-c): a line is checked at the pen's lift the old way, by laying its dabs once more. */
    fun benchLiftOld(on: Boolean) = onGl { engine.benchWholeLiftCheck = on }
    fun benchWcFinishCheck(on: Boolean) = onGl { engine.wcFinishCheck = on; engine.wcFinishChecked = 0; engine.wcFinishWrong = 0; engine.wcLiftChecked = 0; engine.wcLiftWrong = 0 }
    fun benchWcFinishReport(ready: (String) -> Unit) = onGl {
        val line = "${engine.wcFinishChecked} tile finishes checked against a whole-tile finish, ${engine.wcFinishWrong} differ; " +
            "${engine.wcLiftChecked} lift pictures checked against whole ones, ${engine.wcLiftWrong} differ"
        mainThread.post { ready(line) }
    }

    fun benchUnhogGpu() {
        onGl(allowLost = true) {
            if (benchHog.isNotEmpty()) GLES30.glDeleteTextures(benchHog.size, benchHog.toIntArray(), 0)
            benchHog.clear()
        }
    }

    /** Bench only: the wet sheet's water dries where it lies (nothing is printed by this). */
    fun debugDryWetSheet() { onGl { mediaCanvas.drySheet() }; requestRender() }

    /** Water jobs in the atlas (MediaCanvas.waterJobs; on): the bench's A/B. Any thread. */
    var mediaWaterJobs: Boolean
        get() = mediaCanvas.waterJobs
        set(v) { mediaCanvas.waterJobs = v }

    /** The owner's watercolour comparison (core WaterAB; the default is today's water). Any thread. */
    var mediaWaterAB: cc.joycreator.joybrush.core.media.WaterAB
        get() = mediaCanvas.waterAB
        set(v) { mediaCanvas.waterAB = v }

    /** The paper's downhill slope for pencil, watercolour and oil, document space ([0, 0] = flat). Main thread. */
    fun setMediaSlope(x: Float, y: Float) {
        onGl { mediaCanvas.slope = floatArrayOf(x, y) }
    }

    /** Frame timings for the debug stroke replay (bench/StrokeReplay); records nothing until started. */
    val frameStats = cc.joycreator.joybrush.androidkit.bench.FrameStats().also { s -> mediaCanvas.stats = s; engine.phaseTimer = { name, ms -> s.phase(name, ms) } }

    // Metadata belongs to the opened document, not the GPU's layer projection. Written on GL;
    // the UI reads the immutable document to respect locks before starting a stroke.
    // Metadata only after upload: GPU tiles own the live pixels.
    @Volatile private var retainedContents: JbContents? = null
    @Volatile private var contentLost = false
    @Volatile private var graphicsEpoch = 0

    /** UI-thread callback after GPU pixels are lost. The host restores a durable archive. */
    var onGraphicsLost: ((documentId: String) -> Unit)? = null
    val needsRecovery: Boolean get() = contentLost
    @Volatile var tileBoardId: String? = null
        private set
    var onTileBoardChanged: ((String?) -> Unit)? = null
    fun setTileBoard(id: String?,ready: (String?) -> Unit = {}) {
        if(drawing) finishStroke()
        eyedropEnd(take=false)
        onGl {
            try { engine.setTileBoard(id) }
            catch(e: Exception) { post { onRefused?.invoke(e.message ?: "Tiling could not be started") } }
            val actual=engine.tileBoardId
            post { tileBoardId=actual; onTileBoardChanged?.invoke(actual); ready(actual) }
        }
    }
    /** The rectangle that repeats while a board is tiled; null when none is. */
    val tiledRect: RectPx? get() = tileBoardId?.let { id -> retainedContents?.doc?.boards?.firstOrNull { it.id == id }?.rect }

    /**
     * Live resize of the armed tile board: [rect] is shown as the repeating tile until null clears it. Queued on
     * the GL thread behind any edit already queued, so clearing right after a commit lands after it and the
     * screen goes straight from the dragged rectangle to the committed one with no frame of the old size.
     */
    fun setTilePreviewRect(id: String,rect: RectPx?) {
        onGl { engine.setTilePreviewRect(id,rect) }
    }
    fun setOnionBoard(id: String?) {
        onGl { try { engine.setOnionBoard(id) } catch(e: Exception) { post { onRefused?.invoke(e.message ?: "Onion preview could not be started") } } }
    }
    /**
     * A tool that cannot wrap round an armed tile board (pencil, watercolour, oil) used to be refused, every stroke
     * ("Turn tiling off to use ..."; LEAD_PLAN F6 before that). JBX-05/ledger A9, the toddler bar: tiling is turned off
     * and the stroke paints, with one sentence naming the way back. The switch is not an undo step. Tiling goes off on
     * the GL queue AHEAD of this stroke's media begin (same queue, in order), so the stroke never starts half on the
     * tile-board path. Returns false: the caller paints. (Name kept for the call site's history.)
     */
    private fun refuseTileTool(tool: String): Boolean {
        if(tileBoardId == null) return false
        tileBoardId = null
        onGl {
            try { engine.setTileBoard(null) } catch (e: Exception) { noteBenchError("tiling off for media", e) }
            val actual = engine.tileBoardId
            post { tileBoardId = actual; onTileBoardChanged?.invoke(actual) }
        }
        onNotice?.invoke("Tiling is off so $tool can paint. Tap Tile to repeat again.")
        return false
    }
    private fun boardStrokeWork(block: () -> Unit) {
        onGl {
            try { block() }
            catch(e: Exception) {
                noteBenchError("stroke", e)
                engine.cancelStroke()
                post { if(drawing) cancelStroke(); onRefused?.invoke(e.message ?: "That stroke could not be painted") }
            }
        }
    }

    /**
     * Tap fill (the paint bucket, JB-2.06b): fill the closed shape at the document point ([docX], [docY]) with the current
     * colour, on the active layer, as ONE undo step. The shape is bounded by every visible layer (line art on another layer
     * stops it); [TapFillRaster] decides the region and the fill pen's own plan and `replaceTiles` paint it, so an armed Tile
     * board, a locked layer, editable-line layers and undo behave exactly as for a fill pen stroke. A shape that is open or
     * too large says so in words ([onRefused]); nothing partial is painted. A second tap while one is working is ignored.
     * Main thread.
     */
    fun tapFill(docX: Float, docY: Float, shade: ((RectPx) -> cc.joycreator.joybrush.core.fill.PixelColour)? = null) {
        if (drawing || tapFilling) return
        val target = activeLayer
        if (layerLocked(target)) { onRefused?.invoke(lockedSentence(target)); return }
        val argb = strokeColor   // JBO-13: the colour the strip shows, picked or the brush's own (it refused until one was picked)
        val stack = stackUi
        val window = TapFillRaster.windowFor(docX, docY)
        tapFilling = true
        onGl {
            try {
                mediaCanvas.settleSheet()   // a wash still wet is part of the picture the fill reads and writes over
                val sources = stack.layers.filter { it.visible }.map { l ->
                    TapFillRaster.Source(l.opacity) { key -> engine.readTile(l.id, key) }
                }
                val found = TapFillRaster.region(window, TapFillRaster.reference(window, sources), docX, docY)
                val mask = found.mask
                if (mask == null) { post { onRefused?.invoke(found.message ?: TapFillRaster.NOTHING) } }
                else {
                    val ownership = engine.boardDocument?.let { RegionDocumentOps.paintPlans(it, emptyMap())[target] }
                    val tileBoard = engine.tileBoardId?.let { id -> engine.boardDocument?.boards?.firstOrNull { it.id == id } }
                    val shape = if (tileBoard == null) mask else mask.foldInto(tileBoard.rect)
                    val mode = MaskPaintMode.FILL
                    // GOTO-a: a gradient is laid over the shape found (its bounds before any tile fold), never the window.
                    val colours = shade?.let { s -> mask.bounds()?.let(s) }
                    val changes = FillPenRaster.plan(shape, argb, 1f, mode, ownership, colours) { engine.readTile(target, it) }
                    engine.replaceTiles(target, changes, wrappedBoardId = tileBoard?.id, fill = FillRequest(shape, argb, 1f, mode, colours))
                    if (changes.isNotEmpty()) reportHistory() else post { onRefused?.invoke(TapFillRaster.NOTHING) }
                }
            } catch (_: OutOfMemoryError) {   // JBO-16: the shape is worked out on a 16 MB picture; it closed JoyBrush
                post { onRefused?.invoke(NO_ROOM) }
            } catch (e: Exception) {
                post { onRefused?.invoke(e.message ?: "That fill could not be painted") }
            } finally {
                post { tapFilling = false }
            }
        }
    }
    private var tapFilling = false
    /** JBO-16: said when a bucket tap or a clone or heal stroke finds no memory left; nothing was painted. */
    private val NO_ROOM = "There isn't enough memory for that right now, so nothing was changed. Close the drawing, open it again and try once more."

    /**
     * GOTO-a: fill the whole page of the active layer with [shade] (a gradient laid over the page's bounds), ONE undo step,
     * as a tap fill is. A page past [FillPenRaster.PAGE_TILES] tiles, a locked layer or a phone without the memory says so
     * in words; nothing partial is painted. Main thread.
     */
    fun fillPage(shade: (RectPx) -> cc.joycreator.joybrush.core.fill.PixelColour) {
        if (drawing || tapFilling) return
        val target = activeLayer
        if (layerLocked(target)) { onRefused?.invoke(lockedSentence(target)); return }
        val argb = strokeColor
        val page = RectPx(pageX, pageY, if (pageW > 0) pageW else width, if (pageH > 0) pageH else height)
        tapFilling = true
        onGl {
            try {
                val tileBoard = engine.tileBoardId?.let { id -> engine.boardDocument?.boards?.firstOrNull { it.id == id } }
                val area = tileBoard?.rect ?: page
                val mask = cc.joycreator.joybrush.core.select.SelectionMask.rect(area)
                val colours = shade(area)
                val ownership = engine.boardDocument?.let { RegionDocumentOps.paintPlans(it, emptyMap())[target] }
                val mode = MaskPaintMode.FILL
                mediaCanvas.settleSheet(target)
                val changes = FillPenRaster.plan(mask, argb, 1f, mode, ownership, colours, FillPenRaster.PAGE_TILES) { engine.readTile(target, it) }
                engine.replaceTiles(target, changes, wrappedBoardId = tileBoard?.id, fill = FillRequest(mask, argb, 1f, mode, colours))
                if (changes.isNotEmpty()) reportHistory() else post { onRefused?.invoke(TapFillRaster.NOTHING) }
            } catch (e: OutOfMemoryError) {
                post { onRefused?.invoke("There isn't room on this phone to fill the whole page at once. Select part of it and fill that.") }
            } catch (e: Exception) {
                post { onRefused?.invoke(e.message ?: "That fill could not be painted") }
            } finally {
                post { tapFilling = false }
            }
        }
    }

    /** Stop the interrupted pen gesture without ever committing it to the replacement context. */
    fun cancelInterruptedStroke() { if (drawing) cancelStroke() }

    /** The screen is going away (a call, the lock button, another app): what is drawn so far stays, as if the pen lifted. */
    fun liftInterruptedStroke() { if (drawing) finishStroke() }

    // ── layers (JB-2.04) ─────────────────────────────────────────────────────

    /** The layer the brush paints on. Written on the UI thread; read by the GL work a stroke queues. */
    @Volatile private var activeLayer = FIRST_LAYER

    /** The stack as the UI last heard it from the engine (UI thread only). Every change goes through [commitStack]. */
    private var stackUi = LayerStack.single(FIRST_LAYER, FIRST_LAYER_NAME)

    /** The page, in document px: the board a new drawing gets (the screen, the first time) or the one a file brings. */
    @Volatile private var pageW = 0
    @Volatile private var pageH = 0
    @Volatile private var pageX = 0
    @Volatile private var pageY = 0

    /** How many layers this device may hold ([LayerBudget]); the screen sets it from the phone's RAM. */
    var maxLayers = LayerBudget.MIN

    /** Called on the UI thread whenever the stack changes: a layer added, removed, moved, renamed, shown or hidden, an undo. */
    var onLayersChanged: ((LayerStack) -> Unit)? = null

    /** Called on the UI thread when something the person tried is refused, with the reason in words. */
    var onRefused: ((String) -> Unit)? = null
    var onCombineClipsRequired: ((String,String) -> Unit)? = null

    /** Called on the UI thread with a calm sentence about something the app did on its own, which is not a refusal. */
    var onNotice: ((String) -> Unit)? = null

    /** A notice about something the app did on its own, with a way to take it back. Unset: the words go to [onNotice]. */
    var onNoticeUndo: ((String, () -> Unit) -> Unit)? = null

    /**
     * Asked when a merge ([flatten] false) or a flatten can't keep the picture as it is: the reason in words, and what goes
     * on with it anyway. Doing nothing keeps the layers. Unset: it is refused with the reason.
     */
    var onMergeWouldChange: ((String, Boolean, () -> Unit) -> Unit)? = null
    private fun askBeforeChange(why: String, flatten: Boolean, anyway: () -> Unit) = post {
        onMergeWouldChange?.invoke(why, flatten, anyway) ?: onRefused?.invoke(why)
    }

    /** Whether the page has nothing on it as the engine has it now, answered on the UI thread. */
    fun askBlankPage(answer: (Boolean) -> Unit) = onGl {
        val there = engine.whatIsOnThePage()
        if (there != onPageBefore) { onPageBefore = there; android.util.Log.i("JoyBrushPage", "on the page: ${there ?: "nothing"}") }
        post { answer(there == null) }
    }
    private var onPageBefore: String? = ""

    val layers: LayerStack get() = stackUi
    val activeLayerId: String get() = activeLayer
    val pageWidth: Int get() = pageW
    val pageHeight: Int get() = pageH
    /** DAY-4: where the page is: not at 0, 0 once its left or top edge has been cropped or pulled out. */
    val pageRect: RectPx get() = RectPx(pageX, pageY, pageW, pageH)
    /** The board that is the page (a drawing's first one), for cropping it. */
    var pageBoardId: String = BOARD_ID
        private set

    /** The page follows its board through a crop, an Undo or typed numbers. UI thread. */
    private fun boardsChanged(doc: JbDocument) {
        // The page's own board deleted (another Image board left): the page is that one now, or nothing could crop it.
        val page = doc.boards.firstOrNull { it.id == pageBoardId }
            ?: doc.boards.firstOrNull { it.kind == cc.joycreator.joybrush.core.doc.BoardKind.CANVAS }?.also { pageBoardId = it.id }
        page?.rect?.let { pageX = it.x; pageY = it.y; pageW = it.w; pageH = it.h }
        onBoardsChanged?.invoke(doc)
    }

    // ── editable lines (tasks/joybrush/specs/NATIVE_LINES_V1_20261016.md) ────

    /**
     * The "Editable lines" switch (the app keeps it). On: a stroke whose brush the engine can replay is kept as an
     * editable line. A plane that already holds lines keeps every replayable stroke as a line whatever this says, and
     * refuses the others in words: its pixels must stay what its lines draw.
     */
    @Volatile var editableLines: Boolean = false

    /** The engine's lines as of its last change (UI thread). */
    var lineSnapshot: LineSnapshot = LineSnapshot.EMPTY
        private set

    /** UI thread, after [lineSnapshot] changed: a line drawn, an edit, an undo or redo, a drawing opened. */
    var onLinesChanged: (() -> Unit)? = null

    /** The planes a selection on the active layer covers: its shared cel and each board's current frame. */
    fun activeLinePlanes(): List<LinePlane> = if (layerLocked(activeLayer)) emptyList() else linePlanesOf(activeLayer)

    /** Every visible, unlocked layer's planes, bottom to top (the All layers chip). A locked layer's lines still show. */
    fun visibleLinePlanes(): List<LinePlane> = stackUi.layers.filter { stackUi.shows(it.id) && !layerLocked(it.id) }.flatMap { linePlanesOf(it.id) }

    /** Why the active layer's lines can't be selected, in words; null = they can. */
    fun activeLinesRefusal(): String? = when {
        layerLocked(activeLayer) -> lockedSentence(activeLayer)
        !stackUi.shows(stackUi.activeId) -> hiddenSentence(stackUi.activeId, "lines")
        else -> null
    }

    /** Is [id] locked in the drawing (v1.2 H9: Select neither picks nor changes its lines)? */
    private fun layerLocked(id: String): Boolean = stackUi[id]?.locked == true

    /**
     * Lock or unlock [id] (LAYER_OPS L1), ONE undo step, saved with the drawing. A locked layer's pixels, lines and mask
     * can't change (each attempt is refused in words); its opacity, blend and visibility still can.
     */
    fun setLayerLocked(id: String, locked: Boolean) {
        if (penIsDown()) return
        val before = stackUi
        val after = before.withLocked(id, locked)
        if (after != before) commitStack(before, after)
    }

    /** The sentence for a change a locked layer refuses. */
    private fun lockedSentence(id: String): String = "\"${stackUi[id]?.name ?: "This layer"}\" is locked. Unlock it from its menu to change it."

    /**
     * Bumped by every open (v1.2 H10): an edit handed in before a load is about another drawing, and is answered
     * "The drawing changed" rather than applied. Select clears its in-flight edits when this moves. No two drawings share
     * one, on this canvas or on the next screen's: the clipboard outlives both and remembers what it copied from where.
     */
    @Volatile var lineEditEpoch = DRAWINGS.incrementAndGet()
        private set

    // Cached per board document (immutable, replaced whenever it changes): hover asks for these on every move.
    private var linePlanesDoc: JbDocument? = null
    private val linePlanesCache = HashMap<String, List<LinePlane>>()

    private fun linePlanesOf(layerId: String): List<LinePlane> {
        val doc = boardDocument ?: return listOf(LinePlane(layerId, null))
        if (doc !== linePlanesDoc) { linePlanesCache.clear(); linePlanesDoc = doc }
        return linePlanesCache.getOrPut(layerId) { computeLinePlanes(doc, layerId) }
    }

    private fun computeLinePlanes(doc: JbDocument, layerId: String): List<LinePlane> {
        val meta = doc.layers.firstOrNull { it.id == layerId } ?: return emptyList()
        val shared = meta.sharedCelId ?: meta.cels.singleOrNull()?.id ?: return emptyList()
        val frames = try { RegionDocumentOps.paintPlans(doc, emptyMap())[layerId]?.frames.orEmpty() } catch (e: Exception) { emptyList() }
        return listOf(LinePlane(layerId, shared)) + frames.map { LinePlane(layerId, it.celId) }
    }

    /**
     * [then] when the drawing's record holds the layer in hand: at once, or for a layer made this moment as soon as the GL
     * thread has filed it. A paste in between found no place for lines and was refused. Main thread; dropped if another
     * drawing was opened meanwhile.
     */
    fun whenLayerFiled(then: () -> Unit) {
        val doc = boardDocument
        if (doc == null || doc.layers.any { it.id == activeLayer }) { then(); return }
        val epoch = lineEditEpoch
        onGl(allowLost = true) { post { if (epoch == lineEditEpoch) then() } }
    }

    private var pendingLineCopy: cc.joycreator.joybrush.androidkit.lines.LineCopyReply? = null // UI thread only

    /** Main thread. Copies only engine-proved source metadata and always resolves exactly one callback. */
    fun requestLineCopy(snapshot: cc.joycreator.joybrush.androidkit.lines.LineSnapshot,
                        expected: List<cc.joycreator.joybrush.core.stroke.AddressedStroke>,
                        done: (cc.joycreator.joybrush.androidkit.lines.LineCopyResult) -> Unit) {
        val epoch = lineEditEpoch
        val graphics = graphicsEpoch
        if (pendingLineCopy?.isFinished == false) {
            done(cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused("Copy is still running. Wait a moment."))
            return
        }
        lateinit var reply: cc.joycreator.joybrush.androidkit.lines.LineCopyReply
        reply = cc.joycreator.joybrush.androidkit.lines.LineCopyReply(
            { epoch == lineEditEpoch && graphics == graphicsEpoch && !contentLost }) { result ->
            if (pendingLineCopy === reply) pendingLineCopy = null
            done(result)
        }
        pendingLineCopy = reply
        fun availableHeap(): Long = Runtime.getRuntime().let { it.maxMemory() - (it.totalMemory() - it.freeMemory()) }
        val request = try {
            cc.joycreator.joybrush.androidkit.lines.LineCopyRequest.capture(snapshot, expected, availableHeap())
        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
        if (request == null) {
            reply.finish(cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused(
                "That is too much to copy at once. Try fewer lines."))
            return
        }
        val pending = java.util.concurrent.atomic.AtomicReference<cc.joycreator.joybrush.androidkit.lines.LineCopyRequest?>(request)
        val ui = Handler(Looper.getMainLooper())
        val timeout = Runnable {
            pending.set(null) // A stopped renderer must not retain cloned samples until another frame eventually runs.
            reply.finish(cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused("Copy didn't finish. Tap Copy again."))
        }
        fun postResult(result: cc.joycreator.joybrush.androidkit.lines.LineCopyResult) {
            if (reply.isFinished) { pending.set(null); return }
            ui.post {
                try { reply.finish(result) }
                finally { pending.set(null); if (reply.isFinished) ui.removeCallbacks(timeout) }
            }
        }
        // Use the main Handler rather than View.postDelayed: detached surfaces must still resolve the request.
        ui.postDelayed(timeout, 5_000L)
        try {
            // Ordinary onGl silently drops old-context blocks. Metadata admission must instead report refusal.
            onGl(allowLost = true) {
                val admitted = pending.getAndSet(null) ?: return@onGl
                if (reply.isFinished) return@onGl
                val result = if (epoch != lineEditEpoch || graphics != graphicsEpoch || contentLost) {
                    cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused("That drawing changed before Copy finished.")
                } else try {
                    engine.prepareLineCopy(admitted, availableHeap())
                } catch (_: OutOfMemoryError) {
                    cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused("Copy fewer lines at once.")
                } catch (_: Exception) {
                    cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused("Those lines couldn't be copied.")
                }
                postResult(result)
            }
        } catch (_: Exception) {
            postResult(cc.joycreator.joybrush.androidkit.lines.LineCopyResult.Refused("Those lines couldn't be copied."))
        }
    }

    /** Runs [edit] on the GL thread as ONE undo step; [done] runs on the UI thread with what happened. */
    fun submitLineEdit(edit: LineEdit, done: (LineEditResult) -> Unit) {
        if (drawing) { done(LineEditResult(false, "Lift the pen before editing lines")); return }
        // H9: a locked or hidden layer's lines can't be changed (they may still show), said in words.
        for (layerId in edit.layerIds()) {
            val layer = stackUi.layers.firstOrNull { it.id == layerId } ?: continue
            LineEditGate.layerRefusal(layer.name, layerLocked(layerId), layer.visible)?.let { done(LineEditResult(false, it)); return }
        }
        // H10: every edit is answered. GL work that would be dropped (the graphics restarted, the drawing was reloaded)
        // runs anyway and says so instead of leaving Select waiting.
        val epoch = lineEditEpoch
        val graphics = graphicsEpoch
        onGl(allowLost = true) {
            val stale = LineEditGate.stale(epoch, lineEditEpoch, graphics, graphicsEpoch, contentLost)
            val result = if (stale != null) LineEditResult(false, stale) else try {
                engine.editLines(edit)
                LineEditResult(true)
            } catch (e: Exception) {
                LineEditResult(false, e.message ?: "Those lines could not be changed")
            } catch (e: OutOfMemoryError) {
                LineEditResult(false, cc.joycreator.joybrush.androidkit.gl.lines.LineEditBudget.MESSAGE)
            }
            if (result.ok) reportHistory()
            if (stale == null) publishLines()
            post { done(result) }
        }
    }

    /** A pen contact being kept as an editable line: its raw recording and any brush copies frozen for it. */
    private class LineContact(val capture: StrokeCapture, val brushes: Map<String, BrushPreset>,
                              val assets: Map<String, cc.joycreator.joybrush.core.brush.FrozenBrushPngs>) {
        var samples = 0
        var startArgb: Int? = null
    }
    /**
     * The contacts being kept as editable lines: ONE for an ordinary stroke, and ONE PER LANE for a
     * symmetry stroke. A lane records the samples IT heard - the copy's own samples - so a later
     * replay of that record draws the copy that was painted.
     */
    private var lineContacts: List<LineContact> = emptyList()

    /** Unibrush U6: this stroke is redrawn shaped at the lift; [shapeCapture] records it when no line is being made. */
    private var shapeAtLift = false
    private var shapeCapture: StrokeCapture? = null
    /** JBX-22: a symmetry stroke's per-lane recordings for the lift's shaped redraw, when no line is being made. */
    private var laneShapeCaptures: List<StrokeCapture> = emptyList()

    /** How the stroke in progress was begun ([beginStrokeNow]): what the lift's shaped redraw begins with again. */
    private class StrokeBegin(val target: String, val argb: Int, val accumulate: Accumulate, val blend: StrokeBlend, val tip: TipShape)
    private var strokeBegin: StrokeBegin? = null

    /**
     * The id of the document this canvas makes when it has none from a file: unique per drawing (a new library drawing,
     * a fresh bench canvas), kept for every later snapshot of it. Audit 2026-10-18 P1: a shared constant let separate
     * drawings overwrite one folder copy.
     */
    private var freshDocId: String = newDocumentId()

    private fun newDocumentId(): String = "jb-" + java.util.UUID.randomUUID()

    /** H8: pen-down freezes the brush against the drawing's kept brushes once per (brush set, brush), not every stroke. */
    private val frozenBrushes = FrozenBrushCache()

    private fun newLineName(prefix: String): String =
        prefix + "-" + java.lang.Long.toHexString(java.util.UUID.randomUUID().mostSignificantBits and 0xFFFFFFFFFFFFL)

    /** Why this stroke can't be kept as an editable line, as the end of a sentence; null = it can. */
    private fun lineRefusal(p: BrushPreset?, erase: Boolean, amount: Float): String? {
        // Picture and dual tips are lines too (Unibrush U3-U5): their frozen pictures travel with the line, its save and its
        // redraw; the engine keeps the stroke as pixels if they cannot.
        val layer = boardDocument?.layers?.firstOrNull { it.id == activeLayer }
        return LineAdmission.lineRefusal(p, erase, amount, view.zoom, tileBoardId != null,
            layer?.cels?.any { it.floatTiles.isNotEmpty() } == true)
    }

    // Select's live drag (NATIVE_LINES_V1 v1.1): the lifted lines leave their plane's tiles and follow the box through a
    // homography until put back. Never history; the engine puts the tiles back before anything reads or edits them.
    /** Lift [ids] for a live preview; false when nothing could be lifted (the box then drags without one). UI thread. */
    fun beginLineLift(ids: Set<cc.joycreator.joybrush.core.stroke.LineAddress>): Boolean {
        if (drawing || ids.isEmpty()) return false
        onGl {
            try { engine.beginLift(ids) }
            catch (e: Exception) { android.util.Log.w("JoyBrushLines", "lift refused: ${e.message}") }
        }
        return true
    }
    /** The lifted lines' document → document homography (row-major 3×3), null = where they were. UI thread. */
    fun setLineLiftTransform(rowMajor: DoubleArray?) { val m = rowMajor?.copyOf(); onGl { engine.setLiftTransform(m) } }
    /** Re-draw the lifted lines from [records] (a live recolour or weight scrub), no history. UI thread. */
    fun previewLineLift(records: List<cc.joycreator.joybrush.core.stroke.AddressedStroke>) {
        val looks = liftLooks
        if (looks.offer(records)) onGl { looks.take()?.let { try { engine.previewLift(it) } catch (e: Exception) { android.util.Log.w("JoyBrushLines", "lift preview: ${e.message}") } } }
    }
    /** The looks of this lift still to be drawn; the next lift has its own, so none is ever drawn on other lines. */
    private var liftLooks = NewestOnly<List<cc.joycreator.joybrush.core.stroke.AddressedStroke>>()
    /** Put the lifted lines back where they were (no history). UI thread. */
    fun endLineLift() { liftLooks.drop(); liftLooks = NewestOnly(); onGl { engine.endLift() } }

    /** GL thread: hands the UI a fresh copy of the engine's lines when they changed. */
    private fun publishLines() {
        val snapshot = engine.lineSnapshot()
        if (snapshot.revision == publishedLineRevision) return
        publishedLineRevision = snapshot.revision
        post { lineSnapshot = snapshot; onLinesChanged?.invoke() }
    }
    private var publishedLineRevision = 0L
    /** DRG-d: the smudge's "That line became pixels" said once a session; how many line sections smudges took (benches). */
    @Volatile private var toldSmudgeTakesLines = false
    /** L6: the graphics start, said once in words and tried again when it throws. GL thread. */
    private val graphicsStart = GraphicsStart(tries = 3, gapMs = GRAPHICS_RETRY_MS) { text -> post { onRefused?.invoke(text) } }
    @Volatile var linesBakedBySmudge = 0
        private set

    /** Every layer id this drawing has had on the screen: a new layer never takes the id of one an Undo may bring back. */
    private val usedLayerIds = HashSet<String>()
    private fun newLayerId(): String {
        usedLayerIds += stackUi.layers.map { it.id }
        var n = stackUi.size + 1
        while ("layer-$n" in usedLayerIds) n++
        return "layer-$n".also { usedLayerIds += it }
    }

    fun selectLayer(id: String) {
        val next = stackUi.select(id)
        if (next === stackUi) return
        editingMask = false
        emptyLayerTold = null
        stackUi = next
        activeLayer = next.activeId
        layerPicked()
        onLayersChanged?.invoke(next)
    }

    /** A new empty layer above the active one. False (and [onRefused]) when the device has no room for another. */
    fun addLayer(): Boolean {
        if (penIsDown() || !roomForAnother()) return false
        val before = stackUi
        commitStack(before, before.add(newLayerId()))
        return true
    }

    fun duplicateLayer(id: String): Boolean {
        if (penIsDown() || !roomForAnother()) return false
        val before = stackUi
        val newId = newLayerId()
        val after = before.duplicate(id, newId) ?: return false
        adopt(after); numberStackEdit()
        onGl {
            try {
                engine.duplicateLayerStep(id, newId, before, after)
            } catch (e: IllegalStateException) {
                // No memory for the copy (R2-JB-01): the engine put its own stack back; the list shown follows it, in words.
                android.util.Log.w("JoyBrushCanvas", "a layer could not be duplicated", e)
                noteBenchError("duplicate layer", e)
                post {
                    if (stackUi === after) adopt(before)
                    onRefused?.invoke("There was not enough memory to copy that layer. Nothing was changed.")
                }
            }
            reportHistory()
        }
        return true
    }

    /** False for the last layer: a drawing always has somewhere to paint. */
    fun deleteLayer(id: String): Boolean {
        if (penIsDown()) return false
        if (layerLocked(id)) { onRefused?.invoke(lockedSentence(id)); return false }
        val before = stackUi
        val after = before.delete(id)
        if (after == null) {
            onRefused?.invoke("A drawing needs at least one layer, so the last one stays.")
            return false
        }
        adopt(after); numberStackEdit()
        onGl { engine.deleteLayerStep(id, before, after); reportHistory() }
        tellAboutClips(before, after)
        return true
    }

    /**
     * Merge Down (LAYER_OPS L2): [id] into the layer right under it, ONE undo step. The plan decides on the GL thread
     * (what is there, what can stay editable); a refusal or the one sentence about lines that became paint is said.
     */
    fun mergeDown(id: String, animationBoardId: String? = null, anyway: Boolean = false) {
        if (penIsDown()) return
        val before = stackUi
        val upper = before[id] ?: return
        val lower = before.layers.getOrNull(before.indexOf(id) - 1)
        val doc=boardDocument
        if(doc != null && lower != null) {
            val up=doc.layers.firstOrNull { it.id == id }?.regions.orEmpty().filterNot { it.held }
            val down=doc.layers.firstOrNull { it.id == lower.id }?.regions.orEmpty().filterNot { it.held }
            for(a in up) for(b in down) if(a.boardId != b.boardId) {
                val ab=doc.boards.first { it.id == a.boardId }; val bb=doc.boards.first { it.id == b.boardId }
                if(AnimationBoardOps.overlaps(ab.rect,bb.rect)) {
                    onRefused?.invoke("Combine these clips first: ${ab.name} and ${bb.name}")
                    onCombineClipsRequired?.invoke(ab.id,bb.id); return
                }
            }
        }
        val asked = stackEditSeq
        // On an animation board, only the frame being worked on merges (owner, 2026-10-18).
        val frameBoard = animationBoardId?.takeIf { b -> boardDocument?.boards?.any { it.id == b && it.kind == BoardKind.ANIMATION } == true }
        onBeforeHistoryChange?.invoke()
        onGl {
            // The realistic-paint window writes its live state back and lets go first, so the merge reads current paint
            // and nothing stale can flush into the merged layer later (audit 2026-10-18).
            mediaCanvas.releaseWindow()
            val plan = try {
                check(engine.stack(before.activeId).layers.map { it.id } == before.layers.map { it.id }) { LAYERS_CHANGED }
                cc.joycreator.joybrush.androidkit.layers.MergeDownPlan.decide(engine.mergeSide(upper, frameBoard), lower?.let { engine.mergeSide(it, frameBoard) })
            } catch (e: Exception) { cc.joycreator.joybrush.androidkit.layers.MergeDownPlan.Result.Refused(e.message ?: "Those layers could not be merged") }
            when (plan) {
                is cc.joycreator.joybrush.androidkit.layers.MergeDownPlan.Result.Refused -> post { onRefused?.invoke(plan.sentence) }
                is cc.joycreator.joybrush.androidkit.layers.MergeDownPlan.Result.Merge -> try {
                    if (!anyway) engine.mergeWouldChange(id, lower!!.id, frameBoard)?.let { why -> askBeforeChange(why, false) { mergeDown(id, animationBoardId, true) }; return@onGl }
                    // GOTO-d: the merged layer is plain paint; its words (if it kept any) are forgotten in the same step.
                    val after = if (frameBoard != null) before.withText(lower!!.id, null) else before.delete(id)!!.let { it.copy(activeId = lower!!.id) }.withText(lower!!.id, null)
                    val media = engine.mergeDownStep(id, lower!!.id, plan.way, plan.sheetOp, plan.flattenLower, before, after, frameBoard)
                    reportHistory(); publishLines()
                    post {
                        if ((frameBoard == null || after != before) && stackEditSeq == asked) adopt(after)
                        listOfNotNull(plan.said ?: if (frameBoard != null) "This frame of \"${upper.name}\" merged down; its other frames stay." else null, media)
                            .joinToString(" ").ifEmpty { null }?.let { onNotice?.invoke(it) }
                    }
                } catch (e: Exception) {
                    post { onRefused?.invoke(e.message ?: "Those layers could not be merged") }
                }
            }
        }
    }

    /** Freeze layer (LAYER_OPS §3): [id]'s editable lines and realistic paint become plain pixels, ONE undo step. */
    fun freezeLayer(id: String) {
        if (penIsDown()) return
        if (layerLocked(id)) { onRefused?.invoke(lockedSentence(id)); return }
        val name = stackUi[id]?.name ?: "This layer"
        onBeforeHistoryChange?.invoke()
        onGl {
            mediaCanvas.releaseWindow()   // its live state written back first; nothing stale flushes into the frozen layer later
            val done = try { engine.freezeLayerStep(id) } catch (e: Exception) { post { onRefused?.invoke(e.message ?: "\"$name\" could not be frozen") }; return@onGl }
            if (done) { reportHistory(); publishLines(); post { onNotice?.invoke("\"$name\" is plain pixels now. Undo brings its lines and paint back.") } }
            else post { onNotice?.invoke("\"$name\" is already plain pixels.") }
        }
    }

    /** Are any layers hidden? Flatten asks what to do with them (keep, or discard), unless the person chose to be remembered. */
    val hasHiddenLayers: Boolean get() = stackUi.layers.any { !it.visible }

    /** D21: this layer and everything below become plain pixels, as ONE existing flatten transaction. */
    fun flattenLower(id: String, anyway: Boolean = false) {
        if (penIsDown()) return
        val before = stackUi
        val asked = stackEditSeq
        onBeforeHistoryChange?.invoke()
        onGl {
            try {
                check(engine.stack(before.activeId) == before) { LAYERS_CHANGED }
                when (val plan = cc.joycreator.joybrush.core.select.SelectionLayerActions.flattenLower(before, id) {
                    engine.mergeSide(before[it]!!).hasFrames
                }) {
                    is cc.joycreator.joybrush.core.select.SelectionLayerActions.Lower.Refused -> post { onRefused?.invoke(plan.sentence) }
                    is cc.joycreator.joybrush.core.select.SelectionLayerActions.Lower.Plan -> {
                        if (!anyway) engine.flattenWouldChange(plan.merged)?.let { why -> askBeforeChange(why, true) { flattenLower(id, true) }; return@onGl }
                        mediaCanvas.releaseWindow()
                        val after = plan.after.withText(plan.targetId, null)   // GOTO-d: flattened paint keeps no words
                        engine.flattenStep(plan.targetId, plan.merged, plan.discarded, before, after)
                        reportHistory(); publishLines()
                        post { if (stackEditSeq == asked) adopt(after); onNotice?.invoke("Flattened this layer and the layers below. Undo brings them back.") }
                    }
                }
            } catch (e: Exception) { post { onRefused?.invoke(e.message ?: "Those layers could not be flattened.") } }
        }
    }

    /**
     * Flatten (LAYER_OPS L6): every visible layer frozen into one layer of plain pixels, the picture unchanged, ONE undo
     * step; [discardHidden] drops hidden layers in the same step. Lines, slabs and pencil/watercolour/oil state are baked.
     */
    fun flatten(discardHidden: Boolean, anyway: Boolean = false) {
        if (penIsDown()) return
        val before = stackUi
        val asked = stackEditSeq
        onBeforeHistoryChange?.invoke()
        onGl {
            mediaCanvas.releaseWindow()   // its live state written back first; nothing stale flushes into the result later
            val plan = try {
                check(engine.stack(before.activeId).layers.map { it.id } == before.layers.map { it.id }) { LAYERS_CHANGED }
                cc.joycreator.joybrush.androidkit.layers.FlattenPlan.decide(before, discardHidden) { id ->
                    cc.joycreator.joybrush.androidkit.layers.FlattenPlan.Facts(hasFrames = before[id]?.let { engine.mergeSide(it).hasFrames } == true)
                }
            } catch (e: Exception) { cc.joycreator.joybrush.androidkit.layers.FlattenPlan.Result.Refused(e.message ?: "The layers could not be flattened") }
            when (plan) {
                is cc.joycreator.joybrush.androidkit.layers.FlattenPlan.Result.Refused -> post { onRefused?.invoke(plan.sentence) }
                is cc.joycreator.joybrush.androidkit.layers.FlattenPlan.Result.Flatten -> try {
                    if (!anyway) engine.flattenWouldChange(plan.merged)?.let { why -> askBeforeChange(why, true) { flatten(discardHidden, true) }; return@onGl }
                    val after = plan.after.withText(plan.targetId, null)   // GOTO-d: flattened paint keeps no words
                    val combined=engine.flattenStep(plan.targetId, plan.merged, plan.discarded, before, after)
                    reportHistory(); publishLines()
                    val name = before[plan.targetId]?.name ?: "one layer"
                    post { if (stackEditSeq == asked) adopt(after); combined?.let { onNotice?.invoke(it) }; onNotice?.invoke("Flattened into \"$name\". Undo brings the layers back.") }
                } catch (e: Exception) {
                    post { onRefused?.invoke(e.message ?: "The layers could not be flattened") }
                }
            }
        }
    }

    fun moveLayer(id: String, toIndex: Int) {
        val before = stackUi
        val after = before.move(id, toIndex)
        if (after != before) { commitStack(before, after); if (!drawing) tellAboutClips(before, after, id) }
    }

    fun renameLayer(id: String, name: String) {
        if (name.isBlank()) { onRefused?.invoke("A layer needs a name."); return }
        val before = stackUi
        val after = before.rename(id, name)
        if (after != before) commitStack(before, after)
    }

    /** GOTO-d: keeps [text] as [id]'s words (a text layer), or forgets them (null: Flatten text). ONE undo step. */
    fun setLayerText(id: String, text: cc.joycreator.joybrush.core.text.TextRecipe?) {
        val before = stackUi
        val after = before.withText(id, text)
        if (after != before) commitStack(before, after)
    }

    /** GOTO-d: [id]'s words, or null for plain paint. */
    fun layerText(id: String): cc.joycreator.joybrush.core.text.TextRecipe? = stackUi[id]?.text

    /**
     * GOTO-d: the exact box of [layerId]'s paint (every pixel with any alpha), or null when it has none. Read on the
     * drawing's thread; [done] hears it on the main thread.
     */
    fun paintBox(layerId: String, done: (RectPx?) -> Unit) {
        onGl {
            val size = cc.joycreator.joybrush.core.paint.Tiles.SIZE
            var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
            for (key in engine.tileKeys(layerId)) {
                val rgba = engine.readTile(layerId, key) ?: continue
                val ox = cc.joycreator.joybrush.core.paint.Tiles.tx(key) * size
                val oy = cc.joycreator.joybrush.core.paint.Tiles.ty(key) * size
                for (i in 0 until size * size) if (rgba[i * 4 + 3].toInt() != 0) {
                    val x = ox + i % size; val y = oy + i / size
                    if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
                }
            }
            val r = if (x1 < x0) null else RectPx(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
            post { done(r) }
        }
    }

    /**
     * GOTO-d: [layerId]'s paint becomes [tiles] (every tile it had is cleared) and its words [text], as ONE undo press.
     * Refused in words when the layer is locked or holds editable lines (the words would wipe them). [name]: the layer's
     * new name, in the same press.
     */
    fun replaceTextLayer(layerId: String, tiles: Map<Long, ByteArray>, text: cc.joycreator.joybrush.core.text.TextRecipe, name: String? = null) {
        if (penIsDown()) return
        if (layerLocked(layerId)) { onRefused?.invoke(lockedSentence(layerId)); return }
        onBeforeHistoryChange?.invoke()
        beginUndoGroup()
        onGl {
            try {
                val change = HashMap<Long, ByteArray?>()
                for (key in engine.tileKeys(layerId)) change[key] = null
                change.putAll(tiles)
                engine.replaceTiles(layerId, change)
                reportHistory()
                // The words follow the paint into the same group, so one Undo takes both back.
                post { setLayerText(layerId, text); if (name != null) renameLayer(layerId, name); endUndoGroup("text-edit-${System.nanoTime()}") }
            } catch (e: Exception) {
                post {
                    endUndoGroup(null)
                    onRefused?.invoke("The words couldn't be changed on this layer: it has editable lines on it. Draw lines on another layer, or use Flatten text.")
                }
            }
        }
    }

    /**
     * GOTO-e: a clone or heal stroke on the active layer as ONE undo step: [dabs] (document points), each copying a soft
     * disc of [radiusPx] from ([dx], [dy]) away; [heal] takes the tone around; [spot] finds the source by itself (dx, dy
     * are then ignored). The layer is read on the drawing's thread, worked out on a helper thread (a phone stays smooth),
     * and written back only if nothing else changed the drawing meanwhile. [done] hears true when it changed something.
     */
    fun cloneStroke(dabs: List<Pair<Double, Double>>, radiusPx: Double, dx: Double, dy: Double, hardness: Double,
                    heal: Boolean, spot: Boolean, done: (Boolean) -> Unit = {}) {
        if (penIsDown() || dabs.isEmpty()) { done(false); return }
        val target = activeLayer
        if (layerLocked(target)) { onRefused?.invoke(lockedSentence(target)); done(false); return }
        // what is copied is the picture as it shows through the active layer: it and the visible layers under it, so a
        // clone on an empty layer above a photo copies the photo onto that layer and leaves the photo itself untouched
        val stack = stackUi
        val seenIds = stack.layers.take(stack.indexOf(target) + 1).filter { it.visible || it.id == target }.map { it.id to it.opacity }
        onBeforeHistoryChange?.invoke()
        onGl {
            val top = engine.undo.peekUndo()
            val reach = radiusPx + kotlin.math.abs(dx) + kotlin.math.abs(dy) + radiusPx * 4
            val x0 = dabs.minOf { it.first } - reach; val x1 = dabs.maxOf { it.first } + reach
            val y0 = dabs.minOf { it.second } - reach; val y1 = dabs.maxOf { it.second } + reach
            val size = cc.joycreator.joybrush.core.paint.Tiles.SIZE
            fun copiesOf(id: String): HashMap<Long, ByteArray> {
                val copies = HashMap<Long, ByteArray>()
                for (key in engine.tileKeys(id)) {
                    val tx = cc.joycreator.joybrush.core.paint.Tiles.tx(key) * size.toDouble()
                    val ty = cc.joycreator.joybrush.core.paint.Tiles.ty(key) * size.toDouble()
                    if (tx + size < x0 || tx > x1 || ty + size < y0 || ty > y1) continue
                    engine.readTile(id, key)?.let { copies[key] = it }
                }
                return copies
            }
            val (own, layers) = try {
                val own = copiesOf(target)
                own to seenIds.map { (id, opacity) -> opacity to (if (id == target) own else copiesOf(id)) }
            } catch (_: OutOfMemoryError) {   // JBO-16: nothing has changed yet, so it is said and the drawing stands
                post { onRefused?.invoke(NO_ROOM); done(false) }
                return@onGl
            }
            Thread({
                val read: (Long) -> ByteArray? = { own[it] }
                val seen = cc.joycreator.joybrush.core.heal.CloneHeal.over(layers.map { (o, c) -> o to { k: Long -> c[k] } })
                val result = try {
                    val src = if (spot) cc.joycreator.joybrush.core.heal.CloneHeal.autoSource(seen, dabs, radiusPx) else dx to dy
                    if (src == null) cc.joycreator.joybrush.core.heal.CloneHeal.Result.Refused("There is no paint around that spot to heal it from.")
                    else cc.joycreator.joybrush.core.heal.CloneHeal.stroke(read, dabs, radiusPx, src.first, src.second, hardness, heal || spot, sample = seen)
                } catch (_: OutOfMemoryError) { cc.joycreator.joybrush.core.heal.CloneHeal.Result.Refused(NO_ROOM) }
                onGl {
                    when (result) {
                        is cc.joycreator.joybrush.core.heal.CloneHeal.Result.Refused -> post { onRefused?.invoke(result.sentence); done(false) }
                        is cc.joycreator.joybrush.core.heal.CloneHeal.Result.Changed -> try {
                            check(engine.undo.peekUndo() === top && activeLayer == target) { "The drawing changed while that was worked out. Brush it again." }
                            if (result.tiles.isEmpty()) { post { done(false) }; return@onGl }
                            engine.replaceTiles(target, result.tiles)
                            reportHistory()
                            post { done(true) }
                        } catch (e: Exception) {
                            post { onRefused?.invoke(e.message ?: "That could not be copied here."); done(false) }
                        }
                    }
                }
            }, "jb-clone").start()
        }
    }

    fun setLayerBlend(id: String, mode: BlendMode) {
        val before = stackUi
        val after = before.withBlend(id, mode)
        if (after != before) commitStack(before, after)
    }

    /**
     * Opacity while a finger is on the slider: shown at once, NOT an undo step. [commitLayerOpacity] with the stack as it
     * was when the finger went down makes the whole drag ONE step.
     */
    fun previewLayerOpacity(id: String, opacity: Float) {
        if (drawing) return // nothing is shown that the release could not keep: it says "Lift the pen first." once, at commit
        stackUi = stackUi.withOpacity(id, opacity); numberStackEdit()
        val v = stackUi[id]?.opacity ?: return
        onGl { engine.setLayerOpacity(id, v) }
    }

    fun commitLayerOpacity(before: LayerStack, id: String, opacity: Float) {
        val after = before.withOpacity(id, opacity)
        if (after != before) commitStack(before, after) else onGl { engine.setLayerOpacity(id, opacity); reportHistory() }
    }

    // ── masks and clipping (JB-2.23) ─────────────────────────────────────────

    /**
     * The brush paints the ACTIVE layer's mask instead of its pixels. A state the person sets on purpose, by tapping the
     * mask (JB-2.23 Decision 9), never guessed from where the pen lands. Choosing another layer turns it off.
     */
    var editingMask = false
        private set

    fun setEditingMask(on: Boolean) {
        if (on && !stackUi.active.hasMask) { onRefused?.invoke("This layer has no mask yet. Add one from its menu."); return }
        val next = on && stackUi.active.hasMask
        if (next == editingMask) return
        editingMask = next
        onLayersChanged?.invoke(stackUi)
    }

    /** An empty mask (it shows everything) on [id], as ONE undo step; the brush goes to it, ready to hide. */
    fun addMask(id: String) {
        if (penIsDown()) return
        if (layerLocked(id)) { onRefused?.invoke(lockedSentence(id)); return }
        val before = stackUi
        val layer = before[id] ?: return
        if (layer.hasMask) { onRefused?.invoke("This layer already has a mask."); return }
        editingMask = id == before.activeId
        commitStack(before, before.withMask(id, true))
    }

    /** Throws the mask away as ONE undo step (its pixels go into the step: Undo brings it back). */
    fun deleteMask(id: String) {
        if (penIsDown()) return
        if (layerLocked(id)) { onRefused?.invoke(lockedSentence(id)); return }
        val before = stackUi
        if (before[id]?.hasMask != true) return
        val after = before.withMask(id, false)
        if (id == before.activeId) editingMask = false
        adopt(after); numberStackEdit()
        onGl { engine.deleteMaskStep(id, before, after); reportHistory() }
    }

    /** Clipped to the layer below, or not, as ONE undo step. The bottom layer cannot be clipped, and says so. */
    fun setClip(id: String, on: Boolean) {
        val before = stackUi
        if (on && before.indexOf(id) == 0) {
            onRefused?.invoke("The bottom layer has nothing below it to clip to.")
            return
        }
        val after = before.withClip(id, on)
        if (after != before) commitStack(before, after)
    }

    /** Shown or hidden. Not an undo step: it changes no pixel (JB-2.04 Decision 7). It IS saved. */
    fun setLayerVisible(id: String, visible: Boolean) {
        stackUi = stackUi.withVisible(id, visible); numberStackEdit()
        onGl { engine.setLayerVisible(id, visible); reportHistory() }
    }

    /**
     * Small pictures of [ids], each [w] x [h] px of the whole page (ARGB, not premultiplied), rendered on the GL thread
     * and handed over on the UI thread. A layer that has gone by then is simply missing from the map.
     */
    fun layerThumbnails(ids: List<String>, w: Int, h: Int, bounds: RectPx? = null,
                        onReady: (Map<String, IntArray>) -> Unit) {
        val pw = pageW
        val ph = pageH
        val px = pageX
        val py = pageY
        if (pw <= 0 || ph <= 0) return
        onGl {
            val out = HashMap<String, IntArray>()
            val scope = bounds ?: RectPx(px, py, pw, ph)
            for (id in ids) engine.renderThumbnail(id, scope, w, h)?.let { out[id] = it }
            post { onReady(out) }
        }
    }

    /** Which of [ids] hold editable lines now (the layer column's "lines" tag, Concepts parity item 5), on the UI thread. */
    fun layersWithLines(ids: List<String>, onReady: (Set<String>) -> Unit) {
        onGl {
            val out = ids.filterTo(HashSet()) { engine.layerHasLines(it) }
            post { onReady(out) }
        }
    }

    /** True board/frame pictures for the visible strip only, never an archive or saved navigation. */
    fun boardFrameThumbnails(boardId: String, frameIds: List<String>, w: Int, h: Int,
                             onReady: (Map<String, IntArray>) -> Unit) {
        require(frameIds.size <= 16) { "Request only the visible filmstrip frames" }
        val captured = frameIds.distinct().toList()
        onGl {
            if (engine.strokeInProgress) { post { onReady(emptyMap()) }; return@onGl }
            val board = engine.boardDocument?.boards?.firstOrNull { it.id == boardId }
            if (board == null) { post { onReady(emptyMap()) }; return@onGl }
            val out = HashMap<String, IntArray>()
            try {
                for (frameId in captured) {
                    if (board.frames.any { it.id == frameId }) {
                        out[frameId] = engine.renderBoardThumbnail(boardId, frameId, w, h, paperArgb)
                    }
                }
                post { onReady(out) }
            } catch (e: Exception) {
                post { onReady(emptyMap()); onRefused?.invoke(e.message ?: "The frame previews could not be drawn") }
            }
        }
    }

    /** At most sixteen visible cell pictures; stale results are discarded rather than retried. */
    fun boardSpriteThumbnails(boardId: String, cells: List<Int>, w: Int, h: Int,
                              onReady: (Map<Int, IntArray>) -> Unit) {
        val document = boardDocument ?: run { onReady(emptyMap()); return }
        val request = try { SpritePreviewRequest(document, boardId, cells.toList(), w, h, boardContentRevision) }
            catch (_: IllegalArgumentException) { onReady(emptyMap()); return }
        onGl {
            if (engine.strokeInProgress || !request.matches(engine.boardDocument, boardContentRevision)) {
                post { onReady(emptyMap()) }; return@onGl
            }
            val out = LinkedHashMap<Int, IntArray>()
            try {
                for (cell in request.bounds.keys) {
                    out[cell] = engine.renderSpriteCellThumbnail(boardId, cell, w, h, paperArgb)
                }
                post {
                    onReady(if (!drawing && request.matches(boardDocument, boardContentRevision)) out else emptyMap())
                }
            } catch (e: Exception) {
                post { onReady(emptyMap()); onRefused?.invoke(e.message ?: "The cell previews could not be drawn") }
            } catch (e: OutOfMemoryError) {
                out.clear()
                post { onReady(emptyMap()); onRefused?.invoke("This phone could not allocate the cell previews") }
            }
        }
    }

    /**
     * The ceiling on resident pencil, watercolour and oil state, from the phone's memory ([LayerBudget.mediaBudgetBytes]).
     * Set from the first moment: the screen used to set it only when the layer stack changed, so a drawing shaded with the
     * Layers column shut had no ceiling and its media room grew to 1116 MB without letting anything go (Note 20, 11-28).
     * A plain number, so a change is never dropped for a graphics restart ([onGl] allowLost).
     */
    var mediaBudgetBytes: Long = LayerBudget.mediaBudgetBytes(phoneMemoryBytes(context))
        set(v) { if (mediaBudgetHeld) return; field = v; onGl(allowLost = true) { engine.mediaBudgetBytes = v } }

    // Before the GL thread exists (setRenderer comes later in construction), so the engine is set directly.
    init { engine.mediaBudgetBytes = mediaBudgetBytes }
    /**
     * Debug bench only (`jb_media_budget_mb`): the room the bench set stays until the bench lets go. The screen sets the room
     * from the phone's memory whenever it counts layers, which undid the bench's small room after its first stroke.
     */
    var mediaBudgetHeld = false

    /** Every layer counts as one (R51): pencil, watercolour and oil are paid for by [mediaBudgetBytes], not by layers. */
    private fun roomForAnother(): Boolean {
        if (stackUi.size < maxLayers) return true
        onRefused?.invoke("On this phone a page this size has room for $maxLayers layers. Merge two of them, or delete one, to add another.")
        return false
    }

    /**
     * A move or a delete changed what a layer is clipped to: it joined a clip, follows another shape now, or had nothing left
     * to clip to and is whole again. Said with an Undo on it, not silent. [moved]: the layer the person moved.
     */
    private fun tellAboutClips(before: LayerStack, after: LayerStack, moved: String? = null) {
        val news = (if (before.lostClipIn(after)) LayerStack.UNCLIPPED else before.clipNews(after, moved)) ?: return
        val withUndo = onNoticeUndo
        if (withUndo == null) { onNotice?.invoke(news); return }
        // Undo takes back this change and no other: once anything else was done after it, the button does nothing.
        var step: Any? = null
        onGl { step = engine.undo.peekUndo() }
        withUndo(news) { onGl { if (step != null && engine.undo.peekUndo() === step) post { undo() } } }
    }

    /** A layer change asked for with the pen down is said no to in words; the stroke is never ended to make room for it (R26). */
    private fun penIsDown(): Boolean {
        if (shapeHold.lifted) shapeHold.finish()
        if (!drawing) return false
        onRefused?.invoke("Lift the pen first.")
        return true
    }

    private fun adopt(next: LayerStack) {
        // The wet sheet's wash stays on its own layer to dry: only the old engine's window follows the layer painted.
        if (next.activeId != activeLayer) onGl { mediaCanvas.releaseWindow(printSheet = false) }
        stackUi = next
        activeLayer = next.activeId
        layerPicked()
        if (!next.active.hasMask) editingMask = false
        onLayersChanged?.invoke(next)
    }

    /** A stack-only change as ONE undo step. Shown at once; the engine confirms through [reportHistory]. */
    private fun commitStack(before: LayerStack, after: LayerStack) {
        if (penIsDown()) return
        adopt(after); numberStackEdit()
        onGl { engine.pushStackStep(before, after); reportHistory() }
    }

    /**
     * EVD-n: the UI's own stack changes, numbered (UI thread), and the last of them the GL thread has taken in. Every
     * history answer notes how far the GL thread had got; one sent before the UI's latest stack change reached it (as
     * several pictures brought in at once do: a new layer, a rename and a placement each) does not put that older stack
     * back. It briefly made another layer active and ended the last picture's selection.
     */
    private var stackEditSeq = 0
    /** Right after the screen changed its own stack, and before the change itself is queued. */
    private fun numberStackEdit() {
        val seq = ++stackEditSeq
        // The number is taken in even when a lost GL context drops the step itself, or the UI would never take the
        // engine's stack again; the step's own block follows it in the same queue.
        onGl(allowLost = true) { glStackSeq = seq }
    }
    @Volatile private var glStackSeq = 0
    @Volatile private var viewW = 1
    @Volatile private var viewH = 1

    /** The document's own name, so a file that is opened and saved again keeps the name it had. */
    @Volatile private var documentName = "Joy Brush"

    /**
     * JBX-14: the drawing's name as the Library shows it, so a rename there reaches the file (and exports, Studio
     * hand-offs) with the next save. Blank names are ignored.
     */
    fun setDocumentName(name: String) {
        if (name.isBlank()) return
        documentName = name
        // A drawing with boards saves from the engine's board document, which keeps the name it was opened with.
        // A stroke already under way refuses a board change: then the name waits for the next open, nothing breaks.
        onGl(allowLost = true) {
            try { engine.boardDocument?.let { if (it.name != name) engine.setBoardDocument(it.copy(name = name)) } }
            catch (e: Exception) { android.util.Log.w("JoyBrushName", "name not given to the boards yet", e) }
        }
    }
    private val whitePaper = 0xFFFFFFFF.toInt()

    /** Every touch that is not drawing (JB-2.02). Owns pan, zoom, rotate and the tap gestures. */
    private val gestures = CanvasGestures(
        view,
        onViewChanged = {
            requestRender()
            onViewMoved?.invoke()
        },
        onUndo = { undo() },
        onRedo = { redo() },
        onToggleUi = { onToggleUi?.invoke() },
    ).also { g ->
        g.density = resources.displayMetrics.density
        g.later = { ms, run -> val r = Runnable { run() }; postDelayed(r, ms); { removeCallbacks(r) } }
        g.onJob = { job, x, y -> if (job == FingerJob.PICK_COLOUR) sampleAt(x, y) { take(it) } else onFingerJob?.invoke(job) }
        g.onDragJob = { job, phase, travel -> onFingerDragJob?.invoke(job, phase, travel) }
        g.onLocked = { turning -> onPageLocked?.invoke(turning) }
    }

    /**
     * JB-FINGERS: what fingers and the pen's ends do, from the mode the person is in. A change waits for the next touch: the
     * gesture or stroke under way ends as it began. Main thread.
     */
    var fingerSettings: FingerSettings = FingerSettings().with(FingerMove.ONE_DRAG, FingerJob.MOVE_PAGE)   // a bare canvas: as before there were modes
        set(v) { field = v; gestures.settings = v }
    /** A finger's tap or hold asks for something only the screen can do (next mode, last colour). */
    var onFingerJob: ((FingerJob) -> Unit)? = null
    /** A drag job (brush size, history…): travel in screen px since it began, up or right counting as more. */
    var onFingerDragJob: ((FingerJob, CanvasGestures.Phase, Float) -> Unit)? = null
    /** Someone twists (true) or pinches a page this mode keeps still. */
    var onPageLocked: ((turning: Boolean) -> Unit)? = null
    /** A one-finger touch here (view px) belongs to the page whatever the finger's job: a document that scrolls, a hidden interface. */
    var fingerKeepsPage: ((Float, Float) -> Boolean)? = null
    /** A tool that a finger works is in the hand (Select, the bucket, clone…): the finger is its, not the mode's. */
    var fingerToolInHand: () -> Boolean = { false }
    /** …and that tool has a use for a finger held still (clone's source), so a hold stays its own. */
    var toolTakesHold: () -> Boolean = { false }

    /**
     * A pen has touched or hovered this canvas: from then on one finger navigates, it never paints. Remembered across restarts
     * (2026-10-21: after a crash it started false, and the owner's fingers, moving the canvas, left daubs of watercolour).
     */
    private var penSeen: Boolean
        get() = penSeenNow ?: context.getSharedPreferences(PEN_PREFS, android.content.Context.MODE_PRIVATE)
            .getBoolean(PREF_PEN_SEEN, false).also { penSeenNow = it }
        set(v) {
            if (v == penSeen) return
            penSeenNow = v
            if (v) context.getSharedPreferences(PEN_PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(PREF_PEN_SEEN, true).apply()
        }
    private var penSeenNow: Boolean? = null

    /** One finger draws (no pen has been seen yet, or that is its job), so a canvas tool that draws, the whole-line eraser, takes it too. */
    val fingersDraw: Boolean get() = fingerSettings.oneFingerPaints(penSeen)
    private var penHovering = false
    /** The pen hovering over the canvas: this view's px, tilt from upright and Android's orientation (rad); false when it leaves or lands. UI thread. */
    var onPenHover: ((x: Float, y: Float, tilt: Float, orientation: Float, hovering: Boolean) -> Unit)? = null
    private var penUpAt = 0L
    private var drawing = false
    private var pointerId = -1

    private var smoother: cc.joycreator.joybrush.core.input.StrokeStabilizer? = null
    private var tracker: DirectionTracker? = null
    private var placer: DabPlacer? = null

    // JB-1.05b: the file-driven stroke's own state, all of it one stroke long.
    private var strokePreset: BrushPreset? = null
    private var strokeDabber: BrushDabber? = null
    private var strokeWatercolour: WatercolourDabber? = null
    private var scatterRng: SplitMix? = null
    private var strokeErase = false
    private var glBegan = false

    /** R9: a tuft brush's stroke — the sable brush's own state, one stroke long. Null for every other engine. */
    private var strokeTuft: cc.joycreator.joybrush.androidkit.symmetry.SymmetryTuft? = null
    private var strokeSeed = 0L
    /** How this stroke is smoothed, for a finger that joins it (Kids mode). */
    private var strokeSmoothing = 0f
    private var strokeStabilizer: cc.joycreator.joybrush.core.input.StabilizerSpec? = null

    /**
     * The lanes of the stroke in progress, when the symmetry line is on (JB-2.12a's Phase B).
     *
     * Empty for every ordinary stroke, and the ordinary stroke's own path is then untouched. A
     * lane is ONE copy of the stroke: it holds its own smoother, its own dabber or placer, and
     * its own scatter stream, and it is fed the pen's samples transformed into its own frame.
     *
     * The set is FROZEN at pen-down: a stroke is never copied onto a line that moved halfway
     * through it.
     */
    private var symmetryLanes: List<SymmetryLane> = emptyList()

    /**
     * The points each lane has released and not yet placed, one list per lane.
     *
     * One list, not one shared: every lane has its own smoother, so every lane releases its OWN
     * points, and those points are the copy's - not the original's. A shared list would hand the
     * original's points to the copy's placer.
     */
    private var symmetryPending: List<MutableList<PenSample>> = emptyList()

    /**
     * SET-b mirror: whether this symmetry stroke's copies share a pixel, while it is kept as one line per copy. Live the
     * copies merge in one stroke; as lines a line edit would lay the shared pixels twice, so copies that cross stay pixels
     * (as the fill pen's do). Null when the stroke is not kept as two or more lines.
     */
    private var laneCrossing: cc.joycreator.joybrush.core.symmetry.LaneCrossing? = null

    /**
     * The symmetry's cap note, and the memory of having said it (JB-2.12a's Phase B).
     *
     * The owner asked for "a small note when the cap hits": ONE note, not one per stroke. The
     * memory is here, on the view's side of the line, because the core's lane code is a pure
     * function of its inputs - it reports WHICH cap applied, and this decides whether to speak.
     */
    private val capNote = SymmetryCapNote()

    // queueEvent can run before EGL is current, both at startup and after a file picker.
    // Only renderer callbacks guarantee a current context AND surface. GL-thread only.
    private val frameWork = ArrayDeque<() -> Unit>()
    private val afterFrameWork = ArrayDeque<() -> Unit>()

    init {
        // Tile failures are kept in a small file as well as logcat (diag/TileIncidents: the 10-31 lost tiles left no trace).
        cc.joycreator.joybrush.androidkit.diag.TileIncidents.file = java.io.File(context.filesDir, cc.joycreator.joybrush.androidkit.diag.TileIncidents.FILE_NAME)
        // MED-d (12-11): compiled shader programs survive app updates here (the phone's own shader cache does not).
        if (cc.joycreator.joybrush.androidkit.gl.GlProgramBinaries.store == null) cc.joycreator.joybrush.androidkit.gl.GlProgramBinaries.store =
            cc.joycreator.joybrush.androidkit.gl.FileProgramBinaryStore(java.io.File(context.noBackupFilesDir, "gl-program-binaries"))
        cc.joycreator.joybrush.androidkit.diag.TileIncidents.context = {
            val mem = android.app.ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.getMemoryInfo(mem)
            engine.incidentContext() + ", phone free RAM ${mem.availMem shr 20} MB (low at ${mem.threshold shr 20})"
        }
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                quietHistory = false; roughStep = null   // a shape under way when the graphics went is gone with them
                if (engine.ready) graphicsEpoch += 1
                // L6: a start that throws (no graphics memory, a refused program) must not end the GL thread, and the app.
                graphicsStart.newContext()
                graphicsStart.start(android.os.SystemClock.uptimeMillis(), ::startGraphics)
            }
            /** The engine and everything that hangs off it, for a new graphics context ([graphicsStart] runs it). */
            private fun startGraphics() {
                engine.init()
                mediaCanvas.forget()
                brushPreviews.forget()
                engine.onMediaRestored = { layer, plane, keys -> mediaCanvas.restored(layer, plane, keys) }
                engine.onLookWritten = { layer, plane, keys -> mediaCanvas.lookWritten(layer, plane, keys) }
                engine.onMediaWarning = { android.util.Log.w("JoyBrushMedia", it) }
                // DRG-d: a smudge took sections of editable lines (JB-5.20e K25); said the first time in a session, as D23 asks.
                engine.onLineSectionsBaked = { n ->
                    linesBakedBySmudge += n
                    if (!toldSmudgeTakesLines) { toldSmudgeTakesLines = true; post { onNotice?.invoke(SMUDGE_TAKES_LINES_NOTICE) } }
                }
                engine.onMediaClipReleased = { post { onMediaClipReleased?.invoke() } }
                engine.setDocumentPaper(documentPaperState)
                // Never let a context-loss placeholder overwrite the person's last good file.
                contentLost = contentLost || engine.lostContent || retainedContents != null
                engine.addLayer(FIRST_LAYER)
                engine.setLayerName(FIRST_LAYER, FIRST_LAYER_NAME)
                post {
                    fillSerial++; onFillPreview?.invoke(null)
                    surfaceReady = true
                    // A new drawing and a graphics restart compile the media programs before the first stroke too,
                    // not only a drawing opened from a file (the first stroke after an install paid for all of them).
                    postDelayed({ pumpMediaPrewarm() }, 400)
                    if (contentLost) {
                        val recover = onGraphicsLost
                        if (recover != null) recover(retainedContents?.doc?.id ?: freshDocId)
                        else onRefused?.invoke("The graphics restarted. Reopen your saved drawing before continuing; the empty canvas will not be saved.")
                    }
                    onReady?.invoke()
                }
            }
            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                // The view is NOT touched here: a new ViewTransform is already identity (the page
                // starts on its own top-left corner, unzoomed and upright), and later layouts —
                // rotation, a keyboard, a resumed Activity — must not make the page jump.
                viewW = width; viewH = height
                // A new drawing's page is the screen it was started on, once; a rotation must not resize it.
                if (pageW <= 0 || pageH <= 0) { pageW = width; pageH = height }
            }
            override fun onDrawFrame(gl: GL10?) {
                // Bench only: the first command on the window surface waits for the compositor to hand a buffer back (vsync).
                // That is idle time, not frame work, so it is timed on its own and kept out of the frame's busy figure.
                if (frameStats.recording) {
                    val waited = System.nanoTime()
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0); GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT); GLES30.glFlush()
                    frameStats.phase("view:windowBufferWait", (System.nanoTime() - waited) / 1e6)
                }
                frameStats.frameBegin()
                // Bench only: while the bench records, the paint engine's and the media's sections of this frame are timed
                // (MediaPhases, glFinish brackets) into its phases. Off (the app): nothing set, nothing timed.
                val timing = frameStats.recording
                if (timing) cc.joycreator.joybrush.androidkit.gl.media.MediaPhases.timer = { name, ms -> frameStats.phase(name, ms) }
                try { drawFrame() } finally {
                    if (timing) cc.joycreator.joybrush.androidkit.gl.media.MediaPhases.timer = null
                    frameStats.frameEnd()
                }
            }
            private fun drawFrame() {
                drawDue = false
                if (!engine.ready) {
                    // L6: the graphics did not start ([graphicsStart]): the paper alone, tried again a little later.
                    if (graphicsStart.retryDue(android.os.SystemClock.uptimeMillis()))
                        graphicsStart.start(android.os.SystemClock.uptimeMillis(), ::startGraphics)
                    if (!engine.ready) {
                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                        GLES30.glViewport(0, 0, viewW, viewH)
                        val pa = paperArgb
                        clearToPaper(pa)
                        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                        if (graphicsStart.willRetry) postDelayed({ requestRender() }, GRAPHICS_RETRY_MS)
                        return
                    }
                }
                while (frameWork.isNotEmpty()) {
                    val work = frameWork.removeFirst()
                    // A queued command that fails must not end the GL thread, which ends the app (R2-JB-01); the commands
                    // behind it still run. Errors (out of Java memory) keep their own handling.
                    try { work() } catch (e: RuntimeException) {
                        android.util.Log.e("JoyBrushCanvas", "a queued canvas command failed", e)
                        noteBenchError("queued command", e)
                    }
                }
                frameStats.afterWork()
                if (loadingSteps) {
                    // A drawing being put back a task at a time (load): the paper alone until its last task, never half of it.
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
                    GLES30.glViewport(0, 0, viewW, viewH)
                    val pa = paperArgb
                    clearToPaper(pa)
                    GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
                    frameStats.afterDisplay()
                    while (afterFrameWork.isNotEmpty()) afterFrameWork.removeFirst()()
                    return
                }
                // Media strokes and running water advance once per drawn frame, and keep frames coming while they run.
                try {
                    if (mediaCanvas.frame(SystemClock.uptimeMillis())) {
                        reportMediaHistory()
                        // Only dampness left on the wet sheet: the next frame can wait (MediaCanvas.frameDelayMs).
                        val wait = mediaCanvas.frameDelayMs
                        if (wait <= 0L) this@JbCanvasView.requestRender()
                        else { removeCallbacks(restingRender); postDelayed(restingRender, wait) }
                    }
                } catch (e: Exception) {
                    noteBenchError("media frame", e)
                    val refused = e is cc.joycreator.joybrush.androidkit.gl.MediaRoomException
                    if (!refused) {
                        android.util.Log.e("JoyBrushMedia", "a media frame failed", e)
                        cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("a media frame failed", e)
                    }
                    // What the stroke already painted stays, as its one undo step; a step left open made the NEXT media
                    // stroke crash ("a media stroke inside another stroke", Note 9 2026-10-20, after a refused atlas frame).
                    mediaCanvas.dropStroke()
                    if (engine.mediaStrokeInProgress) { engine.endMediaStroke(); reportMediaHistory() }
                    if (!refused) mediaLetGo(e)   // a refused frame leaves the engine and its water as they are
                    // A refusal is written for the artist; any other failure's message is for the log only (it read
                    // "resident tiles spread over too large a table" on screen). What was painted is kept either way.
                    val say = if (refused) e.message ?: MEDIA_STROKE_STOPPED else MEDIA_STROKE_STOPPED
                    post { if (drawing && (mediaStroke || mediaErase)) cancelStroke(); onRefused?.invoke(say) }
                }
                // A frame that would not fit the pinned window is REFUSED, in words: the sentence waits here
                // and is said once, on the UI thread.
                mediaCanvas.takeRefusal()?.let { why -> post { onRefused?.invoke(why) } }
                frameStats.afterMedia()
                if(engine.watercolourFrame(SystemClock.uptimeMillis())) reportHistory()
                if(engine.watercolourAnimating) this@JbCanvasView.requestRender()
                val s = viewSnapshot
                drawView.zoom = s[0]; drawView.rotation = s[1]; drawView.panX = s[2]; drawView.panY = s[3]
                paperWarnings = (PaperState.problems(documentPaperState,PaperResources.catalogue) + engine.paperWarnings).distinct()
                try { engine.drawDisplay(viewW, viewH, drawView.docToClip(viewW, viewH), paperArgb) }
                catch(e: Exception) {
                    noteBenchError("display", e)
                    engine.cancelStroke(); engine.setTileBoard(null)
                    engine.setOnionBoard(null)
                    post { tileBoardId=null; onTileBoardChanged?.invoke(null); onRefused?.invoke(e.message ?: "Board preview could not be drawn") }
                    engine.draw(viewW,viewH,drawView.docToClip(viewW,viewH),paperArgb)
                }
                frameStats.afterDisplay()
                answerScreenSample()
                while (afterFrameWork.isNotEmpty()) afterFrameWork.removeFirst()()
            }
        })
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    // ── one request = one undo (Joybot): steps made for one request token undo and redo together ──
    private class UndoGroup(val top: Any, val size: Int, val token: String)
    private var groupStartDepth = -1
    private var groupStartTop: Any? = null
    private val undoGroups = ArrayList<UndoGroup>()
    private val redoGroups = ArrayList<UndoGroup>()

    /** Queued behind earlier work, in order: remembers where the history stands before one action of a request. */
    fun beginUndoGroup() { onGl { groupStartDepth = engine.undo.undoDepth; groupStartTop = engine.undo.peekUndo() } }

    /**
     * After that action's work: every step it made joins [token]'s group when the group is the newest thing in the history
     * (a step made since, by anyone, closes the group), else starts one. A null token leaves the steps ordinary.
     */
    fun endUndoGroup(token: String?) {
        onGl {
            val start = groupStartDepth; val startTop = groupStartTop; groupStartDepth = -1; groupStartTop = null
            val made = engine.undo.undoDepth - start
            val top = engine.undo.peekUndo()
            if (token != null && start >= 0 && made > 0 && top != null) {
                val last = undoGroups.lastOrNull()
                if (last != null && last.token == token && last.top === startTop) {
                    undoGroups.removeAt(undoGroups.lastIndex); undoGroups.add(UndoGroup(top, last.size + made, token))
                } else undoGroups.add(UndoGroup(top, made, token))
                redoGroups.clear()
                if (undoGroups.size > 40) undoGroups.removeAt(0)
            }
        }
    }

    /** GL thread. A grouped step is matched by identity, so any step made since (or trimmed away) simply makes it ordinary. */
    private fun undoOneOrGroup() {
        val g = undoGroups.lastOrNull()?.takeIf { it.top === engine.undo.peekUndo() }
        repeat(g?.size ?: 1) { engine.undoStep() }
        if (g != null) { undoGroups.remove(g); engine.undo.peekRedo()?.let { redoGroups.add(UndoGroup(it, g.size, g.token)) } }
    }

    private fun redoOneOrGroup() {
        val g = redoGroups.lastOrNull()?.takeIf { it.top === engine.undo.peekRedo() }
        repeat(g?.size ?: 1) { engine.redoStep() }
        if (g != null) { redoGroups.remove(g); engine.undo.peekUndo()?.let { undoGroups.add(UndoGroup(it, g.size, g.token)) } }
    }

    /**
     * What one press of [undo] (or [redo]) is about, in a few words ([cc.joycreator.joybrush.core.paint.StepWords]); null:
     * nothing there, or no plain name. With them the token of the request that made it ([endUndoGroup]), if one did. A read
     * only. Answers on the GL thread, and not at all while the drawing is lost.
     */
    fun nextStepWords(redo: Boolean, done: (words: String?, token: String?) -> Unit) = onGl {
        val cursor = engine.undo.snapshotCursor()
        val steps = if (redo) cursor.redoSteps else cursor.undoSteps
        val group = (if (redo) redoGroups else undoGroups).lastOrNull()
        var n = group?.takeIf { it.top === steps.lastOrNull() }?.size ?: 1
        // the print of a wet sheet goes back with the step under it (see GlPaintEngine.undoStep)
        while (!redo && steps.getOrNull(steps.size - n)?.sheet?.let(cc.joycreator.joybrush.core.media.WetSheetMath::isPrintMark) == true) n++
        val press = steps.takeLast(n).let { if (redo) it.asReversed() else it }
        val stack = engine.stack(null)
        val made = group?.token?.takeIf { press.any { s -> s === group.top } }
        done(cc.joycreator.joybrush.core.paint.StepWords.of(press) { stack[it]?.name }, made)
    }

    /**
     * Asked first by [undo] / [redo] (the buttons and the finger taps both land there): true means the host took the step
     * itself (a guide edit, which the drawing's history does not hold), so the drawing's history stays where it is.
     */
    var undoInterceptor: (() -> Boolean)? = null
    var redoInterceptor: (() -> Boolean)? = null

    fun undo() {
        if (undoInterceptor?.invoke() == true) return
        onBeforeHistoryChange?.invoke()
        if (drawing) finishStroke()
        val editRevision = paperRevision; val historyRevision = ++paperHistoryRevision
        onGl { mediaCanvas.settleOwed(); undoOneOrGroup(); reportHistory(editRevision,historyRevision) }
    }
    fun redo() {
        if (redoInterceptor?.invoke() == true) return
        onBeforeHistoryChange?.invoke()
        if (drawing) finishStroke()
        val editRevision = paperRevision; val historyRevision = ++paperHistoryRevision
        onGl { mediaCanvas.settleOwed(); redoOneOrGroup(); reportHistory(editRevision,historyRevision) }
    }
    /** Clear drawing: every layer that is not locked, as ONE undo step; a locked one stays and is named. */
    fun clearDrawing() {
        if (penIsDown()) return
        if (contentLost) { onRefused?.invoke("This drawing cannot be cleared while it is awaiting recovery."); return }
        val kept = stackUi.layers.filter { it.locked }
        val ids = stackUi.layers.filterNot { it.locked }.map { it.id }
        if (ids.isEmpty()) { onRefused?.invoke("Every layer is locked. Unlock a layer from its menu to clear it."); return }
        onBeforeHistoryChange?.invoke()
        onGl {
            mediaCanvas.releaseWindow()
            engine.clearLayers(ids); reportHistory(); publishLines()
            if (kept.isNotEmpty()) post { onNotice?.invoke("${kept.joinToString(", ") { "\"${it.name}\"" }} ${if (kept.size == 1) "is locked, so it" else "are locked, so they"} stayed.") }
        }
    }

    /** Empties the layer being painted on, as one undo step. */
    fun clearCanvas() {
        val id = activeLayer
        if (contentLost) {
            onRefused?.invoke("This drawing cannot be cleared while it is awaiting recovery.")
            return
        }
        if (layerLocked(id)) { onRefused?.invoke(lockedSentence(id)); return }
        onGl { engine.clearLayer(id); reportHistory() }
    }

    // ── input ────────────────────────────────────────────────────────────────

    /** How the pen was held at its last contact (tilt from upright, Android's orientation): what a hover that reports no lean is shown with. */
    private var heldTilt = 0f
    private var heldOrientation = 0f

    private fun notePenHold(ev: MotionEvent) {
        if (ev.actionMasked != MotionEvent.ACTION_MOVE && ev.actionMasked != MotionEvent.ACTION_DOWN) return
        for (i in 0 until ev.pointerCount) {
            val tool = MotionEventSamples.tool(ev, i)
            if (tool != Tool.STYLUS && tool != Tool.ERASER) continue
            heldTilt = ev.getAxisValue(MotionEvent.AXIS_TILT, i)
            heldOrientation = ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, i)
            return
        }
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        onRawEvent?.invoke(event)
        reportPen(event)
        tool?.hover(event, view)
        if (MotionEventSamples.tool(event, 0).let { it == Tool.STYLUS || it == Tool.ERASER }) {
            penSeen = true
            penHovering = event.actionMasked != MotionEvent.ACTION_HOVER_EXIT
            // A digitiser that reports no lean while the pen hovers (both axes exactly 0: the Note 9's S Pen has no
            // orientation of its own, Android derives it from tilt x and y, and those may come only in contact) is given
            // the hold of the pen's last contact instead, so the outline does not point one way whatever the hand does.
            val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, 0)
            val orientation = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, 0)
            val unreported = tilt == 0f && orientation == 0f
            onPenHover?.invoke(event.x, event.y, if (unreported) heldTilt else tilt, if (unreported) heldOrientation else orientation, penHovering)
        }
        return super.onHoverEvent(event)
    }

    /**
     * The non-brush tool in use (Select, lasso, nudge: the UI lane's [CanvasTool]), or null when the brushes draw. A tool
     * swapped mid-gesture has that gesture cancelled. Main thread.
     */
    var tool: cc.joycreator.joybrush.androidkit.tools.CanvasTool? = null
        set(v) {
            if (toolOwnsGesture) { field?.cancel(); toolOwnsGesture = false }
            field = v
        }
    private var toolOwnsGesture = false

    /** Routes a contact to [tool] (see [cc.joycreator.joybrush.androidkit.tools.CanvasTool]'s contract). True = consumed. */
    private fun toolTouch(ev: MotionEvent): Boolean {
        val t = tool ?: return false
        val action = ev.actionMasked
        if (toolOwnsGesture) {
            val keep = t.event(ev, view)
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) toolOwnsGesture = false
            else if (!keep) {
                toolOwnsGesture = false
                if (!fingerSettings.everyFingerPaints) { gestures.handOver(); gestures.onEvent(ev) }   // the rest navigates
            }
            return true
        }
        if (action == MotionEvent.ACTION_DOWN && !drawing) {
            val pen = isPenAt(ev, 0)
            // A palm (a contact while the pen hovers or just after it lifted) is offered to nobody, as with a brush (H2).
            if (!pen && (penHovering || SystemClock.uptimeMillis() - penUpAt < PALM_GRACE_MS)) return false
            if (!pen && fingerIsPages) return false
            if (t.down(ev, 0, view)) {
                if (pen) penSeen = true
                toolOwnsGesture = true
                return true
            }
        }
        // A pen landing while fingers navigate is offered too (H8): as with a brush, the pen wins the gesture.
        if (action == MotionEvent.ACTION_POINTER_DOWN && !drawing && isPenAt(ev, ev.actionIndex) && t.down(ev, ev.actionIndex, view)) {
            penSeen = true
            gestures.reset()
            toolOwnsGesture = true
            return true
        }
        return false
    }

    private var exactStroke = false

    // ── hold still and the stroke becomes a clean shape (JB-2.11b) ──

    /** One stroke's own chances, so the same stroke drawn again has the same grain and the same belly colour. */
    private class StrokeLuck(val seed: Long, val clip: Pair<Float, Float>?) { var mediaAt = 0L; var mediaLast: Int? = null }
    private var luck: StrokeLuck? = null
    /** Set while a shape is drawn in place of the hand's stroke: that stroke's luck; nobody is told of a stroke. */
    private var redrawn: StrokeLuck? = null
    private var roughStep: cc.joycreator.joybrush.core.paint.UndoLog.Step<Int>? = null   // GL thread
    private var quietHistory = false   // GL thread
    /** The stroke being started is a held shape's quick line ([ShapeDraft]): the plain round [brush], never a line item. */
    private var draftStroke = false

    private val shapePage = object : cc.joycreator.joybrush.androidkit.input.ShapeHold.Page {
        override fun later(ms: Long, run: Runnable) { postDelayed(run, ms) }
        override fun callOff(run: Runnable) { removeCallbacks(run) }
        override fun asOne(work: () -> Unit) = glTogether(work)
        override fun tick() { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
        override fun keepRough() = asShape {
            onGl { quietHistory = true }
            finishStroke()
            // A watercolour line still drying is in the history only once it has dried.
            onGl { engine.settleWatercolourFade(); roughStep = engine.undo.peekUndo(); if (!engine.takeBackNewest()) roughStep = null }
        }
        // On a mask the plain line would paint the mask, which realistic paint never does.
        override val heavy get() = !editingMask && cc.joycreator.joybrush.androidkit.input.ShapeDraft.heavy(preset)
        override fun drawDraft(samples: List<PenSample>, drawn: () -> Unit) {
            val own = brush
            val plain = preset?.let { cc.joycreator.joybrush.androidkit.input.ShapeDraft.of(it, samples, colorArgb ?: own.argb, engine.mediaPaperStats, engine.paperArgb) }
                ?: return draw(samples, drawn)
            brush = plain.brush; draftStroke = true
            try { draw(plain.samples, drawn) } finally { brush = own; draftStroke = false }
        }
        override fun draw(samples: List<PenSample>, drawn: () -> Unit) {
            asShape {
                if (drawing) cancelStroke()
                startStroke(eraser = false)
                if (drawing && mediaStroke) feedMediaSamples(samples)
                else if (drawing) {
                    val released = ArrayList<PenSample>()
                    val sm = smoother
                    if (sm != null || symmetryLanes.isNotEmpty()) for (s in samples) feedOne(sm, s, released)
                    paint(released)
                }
            }
            onGl { afterFrameWork.addLast { post { drawn() } } }
        }
        override fun keepShape() {
            asShape {
                if (drawing) finishStroke()
                onGl {
                    engine.settleWatercolourFade()
                    val after = roughStep?.let { engine.undo.stepsAfter(it) } ?: 0
                    // Nothing was painted after all: the hand's stroke comes back rather than an empty place.
                    if (after == 1) engine.undoStep() else if (after > 1) engine.undo.mergeNewest(after)
                    roughStep = null; quietHistory = false
                    reportHistory()
                }
            }
            onStrokeEnded?.invoke()
        }
    }
    private val shapeHold = cc.joycreator.joybrush.androidkit.input.ShapeHold(shapePage)

    /**
     * Bench (JB-2.11c): a shape kept after it went through [moves], drawn on the way as [quick] says, with [seed] for its
     * chances: the page then holds the same stroke however it got there, or the quick line changed what stays.
     */
    fun benchShape(moves: List<List<PenSample>>, last: List<PenSample>, quick: Boolean, seed: Long, done: () -> Unit) {
        val had = luck
        luck = StrokeLuck(seed, null).apply { mediaAt = 1_000_000L }
        fun step(i: Int) {
            if (i < moves.size) { if (quick) shapePage.drawDraft(moves[i]) { step(i + 1) } else shapePage.draw(moves[i]) { step(i + 1) } }
            else shapePage.draw(last) { shapePage.keepShape(); luck = had; onGl { post(done) } }
        }
        step(0)
    }

    private fun asShape(work: () -> Unit) {
        val was = redrawn; val exact = exactStroke; val clip = clipDownDoc
        redrawn = was ?: luck; clipDownDoc = redrawn?.clip
        exactStroke = true
        try { glTogether(work) } finally { redrawn = was; exactStroke = exact; clipDownDoc = clip }
    }

    /** The stroke just begun may become a shape: ink, paint and lines do; what fills, smudges, warps or erases does not. */
    private fun shapeMayCome() {
        val p = preset
        val lays = !brush.erase && !mediaErase && !strokeErase && p?.blend != "erase" &&
            p?.engine != ENGINE_FILL && p?.engine != ENGINE_SMUDGE && p?.engine != cc.joycreator.joybrush.core.brush.ENGINE_PUSH
        // A guide has already made it clean, and a brush's preview is not a drawing.
        val ms = if (drawing && lays && snapTo.isEmpty() && !keepDrawnStrokes && !smallMediaPreview) fingerSettings.shapeHold else 0
        shapeHold.begin(view.zoom, resources.displayMetrics.density, ms.toLong())
    }

    /** The smoothing the next stroke with [p] is drawn with: the person's own, else the brush's; none for a drawn shape. */
    private fun smoothingFor(p: BrushPreset?): Float = if (exactStroke) 0f else if (p != null && !smoothingFromUser) p.smoothing else smoothing

    /**
     * Joybot's hand: one stroke through [docPoints] (document px), made as a pen would make it (same brush, same history step,
     * same refusals), so a drawn shape is a real stroke the person can undo. UI thread. The pen it plays does not count as a pen
     * the person used: fingers keep drawing for someone who has only ever used fingers. False when the stroke did not start.
     * [exact]: a worked-out shape, so no smoothing: it is for a shaky hand and rounded a star's points and shrank a small circle.
     */
    fun drawStrokeAsPen(docPoints: List<Pair<Float, Float>>, pressure: Float = 0.7f, exact: Boolean = false): Boolean {
        if (docPoints.size < 2 || drawing || toolOwnsGesture || contentLost) return false
        exactStroke = exact
        // A tool in the hand (Select, the paint bucket) would take the stroke for itself; it is back in the hand after.
        val held = tool
        tool = null
        val savedSeen = penSeen; val savedUp = penUpAt
        val t0 = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        fun event(i: Int, action: Int): MotionEvent {
            val (sx, sy) = view.docToScreen(docPoints[i].first, docPoints[i].second)
            val coords = arrayOf(MotionEvent.PointerCoords().apply { x = sx; y = sy; this.pressure = pressure; size = 0.05f })
            return MotionEvent.obtain(t0, t0 + i * 6L, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        }
        try {
            var ok = false
            for (i in docPoints.indices) {
                val action = if (i == 0) MotionEvent.ACTION_DOWN else if (i == docPoints.lastIndex) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
                val e = event(i, action)
                try { touched(e) } finally { e.recycle() }
                if (i == 0) { ok = drawing; if (!ok) return false }
            }
            return ok
        } finally {
            if (drawing) cancelStroke()
            exactStroke = false
            tool = held
            penUpAt = savedUp
            if (!savedSeen) {   // the setter only ever writes true: put the remembered pen back as it was
                penSeenNow = false
                context.getSharedPreferences(PEN_PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean(PREF_PEN_SEEN, false).apply()
            }
        }
    }

    /**
     * SEL-c (H4, JB-5.20e D12): the paint selection on this canvas, document space (the Select host sets it); null = none.
     * Read at pen-down: a brush stroke that lands inside it paints only inside it. Main thread.
     */
    var paintClip: cc.joycreator.joybrush.core.select.SelectionMask? = null
        set(value) { field = value; onGl { engine.dimKeep = value }; requestRender() }
    private var clipDownDoc: Pair<Float, Float>? = null

    /**
     * SEL-d "Dim the rest" (JB-5.20e D17 / G7): how far the screen outside the selection fades toward the paper (0 = off).
     * Display only: never in a layer, an export or a thumbnail. The paint selection it leaves alone is [paintClip].
     */
    fun setDimRest(alpha: Float) {
        onGl { engine.dimAlpha = alpha }
        requestRender()
    }

    /** True once a pen has touched or hovered this canvas: from then on fingers navigate or use the tool finger (H1). */
    val penHasBeenSeen: Boolean get() = penSeen

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        lastTouchAt = android.os.SystemClock.uptimeMillis()
        notePenHold(ev)
        onRawEvent?.invoke(ev)
        reportPen(ev)
        return hand.filter(ev, ::touched)
    }

    /** The hand resting on the glass, which nothing below ever sees: not the tools, not the page's gestures, not the brush. */
    val hand = RestingHand(resources.displayMetrics.xdpi / 25.4f, page = true, penHovers = { penHovering }, width = { width }).also { it.onHand = ::handWas }

    /** What a hand had begun before the pen came is put back: the page where it was, and no blot under a palm. */
    private fun handWas(maybeMeant: Boolean) {
        gestures.putBack()
        // Kids: what little fingers have painted for a while stays when it is only the phone that took the touch.
        if (drawing && !strokeByPen && !(maybeMeant && fingersStroke)) { fingersStroke = false; fingerPens.clear(); strokePens.clear(); cancelStroke() }
    }

    private fun touched(ev: MotionEvent): Boolean {
        // A new touch while the last shape is still settling: it is finished first.
        if (shapeHold.lifted && ev.actionMasked == MotionEvent.ACTION_DOWN) shapeHold.finish()
        if (eyedropTouch(ev)) return true
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) fingerLands(ev)
        if (toolTouch(ev)) return true
        if (fingerSettings.everyFingerPaints && everyFinger(ev)) return true
        val action = ev.actionMasked
        // SEL-c: where a stroke lands decides whether it is kept inside the paint selection (read in startStroke).
        if (action == MotionEvent.ACTION_DOWN) clipDownDoc = view.screenToDoc(ev.getX(0), ev.getY(0))
        else if (action == MotionEvent.ACTION_POINTER_DOWN) clipDownDoc = view.screenToDoc(ev.getX(ev.actionIndex), ev.getY(ev.actionIndex))
        if (action == MotionEvent.ACTION_DOWN) {
            if (isPenAt(ev, 0) && (ev.buttonState and PenButton.BIT_STYLUS_PRIMARY) != 0) {
                // The pen button held at touch-down is a BUTTON gesture, never a stroke (R42): a quick tap runs the button's
                // tap action (the eyedropper by default). A drag with it held is the hold action (lasso), which is not wired to
                // this screen yet, so it does nothing rather than paint.
                buttonDown = true
                buttonDownAt = SystemClock.uptimeMillis()
                buttonDownX = ev.x; buttonDownY = ev.y
                buttonMoved = false
                penSeen = true
                return true
            }
            if (isPenAt(ev, 0)) {
                penSeen = true
                requestUnbufferedDispatch(ev)   // the MotionEvent form exists since API 21 (the Note 9 is 29: it was skipped)
                if (eraserEndRests(ev, 0)) return true
                pointerId = ev.getPointerId(0)
                strokeLands(ev, 0)
                startStroke(eraser = erases(ev, 0))
                shapeMayCome()
                feed(ev)
                watchForHold(ev, 0)
            } else if (penHovering || SystemClock.uptimeMillis() - penUpAt < PALM_GRACE_MS) {
                return true // a palm, not a finger: it must not draw and it must not navigate
            } else {
                // After the first pen a finger has the job its mode gives it; before it, one finger draws.
                if (fingersDraw) {
                    pointerId = ev.getPointerId(0)
                    strokeLands(ev, 0)
                    startStroke(eraser = false)
                    shapeMayCome()
                    feed(ev)
                    watchForHold(ev, 0)
                }
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (drawing) { strokeGoes(ev); feed(ev) }
        } else if (action == MotionEvent.ACTION_UP) {
            if (drawing) {
                feed(ev)
                if (!shapeHold.lift()) finishStroke()
            }
            if (MotionEventSamples.tool(ev, 0) != Tool.FINGER) penUpAt = SystemClock.uptimeMillis()
        } else if (action == MotionEvent.ACTION_CANCEL) {
            if (drawing) strokeTaken()
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            val i = ev.actionIndex
            if (isPenAt(ev, i)) {
                // A pen always draws, even when it lands while a finger is already down.
                penSeen = true
                gestures.reset()
                if (drawing) strokeTaken()
                stopHoldWatch()
                if (eraserEndRests(ev, i)) return true
                pointerId = ev.getPointerId(i)
                strokeLands(ev, i)
                startStroke(eraser = erases(ev, i))
                shapeMayCome()
                feed(ev)
            } else if (drawing && strokeByPen) {
                return true   // a palm or a resting finger beside the pen: the line goes on
            } else if (drawing) {
                strokeTaken() // a second finger during a finger stroke: that is a view gesture
                gestures.handOver() // …which the gesture machine never saw start (JB-2.02 review)
            }
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            val i = ev.actionIndex
            if (drawing && ev.getPointerId(i) == pointerId) {
                // Android 13 on: a finger the phone found to be a palm lifts "cancelled", and what it painted was no stroke.
                if (Build.VERSION.SDK_INT >= 33 && !strokeByPen && (ev.flags and MotionEvent.FLAG_CANCELED) != 0) cancelStroke()
                else { feed(ev); if (!shapeHold.lift()) finishStroke() }
                if (isPenAt(ev, i)) penUpAt = SystemClock.uptimeMillis()
            }
        }
        if (!drawing && fingerSettings.everyFingerPaints) return true   // no finger moves the page while they all paint
        if (!drawing) gestures.onEvent(ev)
        return true
    }

    // ── a stroke cut short (12-23) ──

    private var strokeByPen = false
    private var strokeLandedAt = 0L
    private var strokeX0 = 0f
    private var strokeY0 = 0f
    private var strokeWent = false

    private fun strokeLands(ev: MotionEvent, i: Int) {
        strokeByPen = isPenAt(ev, i)
        strokeLandedAt = SystemClock.uptimeMillis()
        strokeX0 = ev.getX(i); strokeY0 = ev.getY(i)
        strokeWent = false
    }

    private fun strokeGoes(ev: MotionEvent) {
        val i = ev.findPointerIndex(pointerId)
        if (strokeWent || i < 0) return
        strokeWent = kotlin.math.hypot(ev.getX(i) - strokeX0, ev.getY(i) - strokeY0) > CanvasGestures.TAP_SLOP_PX
    }

    /**
     * The touch was taken from the stroke under way: by the phone (a swipe from the edge, the notification shade) or by a
     * second finger. A pen's line is always work and stays, as if the pen had lifted. A finger's is work once it has gone
     * somewhere for a while; before that it was the start of a pinch or of the phone's own swipe, and leaves no mark.
     */
    private fun strokeTaken() {
        if (strokeByPen || strokeWent && SystemClock.uptimeMillis() - strokeLandedAt > WORK_MS) finishStroke() else cancelStroke()
    }

    // ── fingers with jobs (JB-FINGERS) ──

    private fun erases(ev: MotionEvent, i: Int) = MotionEventSamples.tool(ev, i) == Tool.ERASER && fingerSettings.eraserEnd == FingerJob.ERASE
    private fun eraserEndRests(ev: MotionEvent, i: Int) = MotionEventSamples.tool(ev, i) == Tool.ERASER && fingerSettings.eraserEnd == FingerJob.NOTHING

    private fun isPalm() = penHovering || SystemClock.uptimeMillis() - penUpAt < PALM_GRACE_MS

    /** The finger down is on something that scrolls by itself, or the interface is hidden: no tool is offered it. */
    private var fingerIsPages = false

    /** One finger lands and does not paint: what it may move, and its hold. */
    private fun fingerLands(ev: MotionEvent) {
        val held = fingerToolInHand()
        val paints = fingersDraw && !held
        gestures.fingersNavigate = !fingersDraw || held
        fingerIsPages = false
        if (isPenAt(ev, 0) || paints || fingerSettings.everyFingerPaints) return
        val hosts = fingerKeepsPage?.invoke(ev.x, ev.y) == true
        fingerIsPages = hosts && !held
        gestures.oneIsHosts = hosts || held
        // A tool in the hand that lets a drag go (the bucket: "drag to move the page") lets it move the page.
        gestures.onePans = hosts || held || fingerSettings.job(FingerMove.ONE_DRAG) == FingerJob.MOVE_PAGE
        val hold = fingerSettings.job(FingerMove.ONE_HOLD)
        // Not at the very edge, where the thumb that holds the tablet lies.
        if (!hosts && !isPalm() && !hand.atEdge(ev.x) && (!held && hold == FingerJob.PICK_COLOUR || hold == FingerJob.LAST_TOOL && !toolTakesHold())) {
            watchForHold(ev, 0)
            holdOverPage = holdPointer >= 0
        }
    }

    private fun samplesOf(ev: MotionEvent, idx: Int, toDoc: (Float, Float) -> Pair<Float, Float>): List<PenSample> {
        val raw = MotionEventSamples.from(ev, idx, toDoc, view.rotation)
        val s = fingerSettings
        if (!isPenAt(ev, idx) || (s.pressLow <= 0f && s.pressHigh >= 1f)) return raw
        return raw.map { it.copy(pressure = s.press(it.pressure)) }
    }

    /** Kids mode: the fingers painting beside the first, by pointer id. */
    private val fingerPens = LinkedHashMap<Int, FingerPen>()
    /** Every pen of this stroke, lifted ones too. */
    private val strokePens = ArrayList<FingerPen>()
    /** Fingers' strokes still to lay ([FingerPen.after]) that found another stroke under way. */
    private val waiting = ArrayList<List<PenSample>>()
    private var fingersStroke = false
    private var fingersStrokeAt = 0L
    private var fingerMark = 0   // GL thread
    private var fingerSerial = 0

    /** Every finger paints. True: handled here; false: a pen, which paints as it always has. */
    private fun everyFinger(ev: MotionEvent): Boolean {
        val i = ev.actionIndex
        val action = ev.actionMasked
        // The stroke was given up under the fingers (it could not be painted): the ones still down wait for a new one.
        if (fingersStroke && !drawing) { fingersStroke = false; fingerPens.clear(); strokePens.clear() }
        if (drawing && !fingersStroke) return !isPenAt(ev, i) && action != MotionEvent.ACTION_MOVE && action != MotionEvent.ACTION_CANCEL // beside a pen: a palm
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (isPenAt(ev, i)) { if (fingersStroke) endFingers(); return false }   // the pen's turn; the fingers' paint stays
                if (isPalm()) return true
                if (drawing && SystemClock.uptimeMillis() - fingersStrokeAt > FINGERS_STROKE_MS) {
                    // A hand that never quite leaves the glass would make one endless stroke: an Undo of everything, and no
                    // save in between. What is painted is kept, and the fingers go on in a stroke of their own.
                    endFingers()
                    startFingers(ev, i)
                    if (drawing) for (k in 0 until ev.pointerCount) if (k != i && !isPenAt(ev, k)) addFinger(ev, k)
                } else if (drawing) addFinger(ev, i) else startFingers(ev, i)
            }
            MotionEvent.ACTION_MOVE -> if (fingersStroke) {
                feed(ev)
                for ((id, pen) in fingerPens) ev.findPointerIndex(id).takeIf { it >= 0 }?.let { feedFinger(pen, ev, it) }
            }
            MotionEvent.ACTION_POINTER_UP -> if (fingersStroke) liftFinger(ev, i)
            MotionEvent.ACTION_UP -> if (fingersStroke) { liftFinger(ev, i); endFingers() }
            // The phone took the touch (a swipe from the edge, a screenshot gesture): what the fingers painted stays.
            MotionEvent.ACTION_CANCEL -> if (fingersStroke) endFingers()
        }
        return true
    }

    private fun startFingers(ev: MotionEvent, i: Int) {
        clipDownDoc = view.screenToDoc(ev.getX(i), ev.getY(i))
        pointerId = ev.getPointerId(i)
        strokeByPen = false
        onGl { fingerMark = engine.undo.undoDepth }
        startStroke(eraser = false)
        if (!drawing) return
        fingersStroke = true
        fingersStrokeAt = SystemClock.uptimeMillis()
        feed(ev)
    }

    private fun addFinger(ev: MotionEvent, i: Int) {
        val pen = penForFinger() ?: return
        fingerPens[ev.getPointerId(i)] = pen
        strokePens += pen
        feedFinger(pen, ev, i)
    }

    private fun feedFinger(pen: FingerPen, ev: MotionEvent, i: Int) {
        pen.after?.addAll(MotionEventSamples.from(ev, i, { x, y -> x to y }, view.rotation).filter { it.isPlaceable && !it.predicted })
        pen.move(MotionEventSamples.from(ev, i, { x, y -> view.screenToDoc(x, y) }, view.rotation))
    }

    private fun liftFinger(ev: MotionEvent, i: Int) {
        val id = ev.getPointerId(i)
        if (id == pointerId) {
            feed(ev)
            pointerId = -1   // its stroke stays open for the other fingers; its end is laid with theirs
            return
        }
        fingerPens.remove(id)?.let { feedFinger(it, ev, i); it.lift() }
    }

    /** What a further finger paints with: the brush of the stroke under way. */
    private fun penForFinger(): FingerPen? {
        val p = strokePreset
        val n = strokePens.size + 1
        val seed = strokeSeed + n * 7919L
        val snap = snapTo.takeIf { it.isNotEmpty() }?.let { GuideSnapper(it, view.zoom) }
        if (mediaStroke) return MediaFingerPen(p ?: return null, snap,
            begin = { pen, _ -> onGl { pen.painted = mediaCanvas.addFinger(n) } },
            add = { s -> onGl { mediaCanvas.add(s, n) } }, end = { onGl { mediaCanvas.endFinger(n) } })
        if (p != null && (p.engine == ENGINE_FILL || p.engine == ENGINE_WATERCOLOUR || p.engine == ENGINE_SMUDGE ||
                p.engine == cc.joycreator.joybrush.core.brush.ENGINE_PUSH)) return LaterFingerPen()
        // Two fingers in one stroke are not one line that can be edited, nor one shape with two ends: it stays paint.
        for (c in lineContacts) c.capture.cancel()
        lineContacts = emptyList(); laneCrossing = null
        shapeCapture?.cancel(); shapeCapture = null; shapeAtLift = false
        for (c in laneShapeCaptures) c.cancel()
        laneShapeCaptures = emptyList()
        val symmetry = symmetryGuide?.takeIf { it.count >= 2 }
        if (p != null && p.engine == ENGINE_TUFT) return TuftFingerPen(p,
            cc.joycreator.joybrush.core.input.StrokeStabilizer(strokeStabilizer, strokeSmoothing, view.zoom),
            cc.joycreator.joybrush.androidkit.symmetry.SymmetryTuft(p, seed, view.zoom, symmetry), snap, ::paintTuft)
        val brushNow = if (p != null) LaneBrush.File(p, contactColors, strokeTips?.sampled, strokeTips?.dual) else brush.let { b ->
            LaneBrush.Hardcoded(HardcodedTip(b.sizePx, b.minSizeFraction, b.flow, b.spacing,
                if (b.accumulate == Accumulate.WASH) b.opacity else 1f, b.followDirection)) }
        return DabFingerPen(SymmetryLanes.fingerLanes(symmetry, brushNow, SymmetryLanes.familyFor(p?.engine, p?.media?.medium, strokeErase),
            seed, strokeSmoothing, view.zoom, strokeStabilizer), snap, ::layFingerDabs)
    }

    private fun layFingerDabs(laid: List<Dab>) {
        if (laid.isEmpty()) return
        val dabs = if (strokeOnMask) laid.map { d -> d.color?.let { d.copy(color = it.toMaskGray()) } ?: d } else laid
        if (!glBegan) beginStrokeNow(dabs.first())
        boardStrokeWork { engine.addDabs(dabs) }
    }

    /** The last finger is up (or the pen's turn has come): one stroke, one Undo, with what had to wait laid into it. */
    private fun endFingers() {
        for (pen in fingerPens.values) pen.lift()
        fingerPens.clear()
        fingersStroke = false
        val rest = strokePens.filter { it.after != null }
        strokePens.clear()
        if (!drawing) return
        finishStroke()
        val serial = ++fingerSerial
        if (rest.isEmpty() && waiting.isEmpty()) return
        // Realistic paint is told on the GL thread whether each finger found room.
        onGl { post {
            waiting += rest.filter { !it.painted }.map { it.after!! as List<PenSample> }.filter { it.isNotEmpty() }
            if (drawing || waiting.isEmpty()) return@post   // laid after the stroke now under way
            val lay = waiting.toList(); waiting.clear()
            val together = serial == fingerSerial
            drawStrokes(lay)
            if (together) onGl { engine.undo.mergeNewest(engine.undo.undoDepth - fingerMark); reportHistory() }
        } }
    }

    // ── the eyedropper (JB-2.03a) ────────────────────────────────────────────

    private var buttonDown = false
    private var buttonDownAt = 0L
    private var buttonDownX = 0f
    private var buttonDownY = 0f
    private var buttonMoved = false

    /** The stroke's first touch, for the long-press: where and when it began and whether it has wandered. */
    private var holdX = 0f
    private var holdY = 0f
    private var holdSlop = 0f
    private var holdPointer = -1

    /** The eyedropper is up (after a long-press, or dragged off the colour pill). */
    private var eyedropping = false
    private var eyedropOld = 0
    private var eyedropNew = 0
    private var eyedropX = 0f
    private var eyedropY = 0f
    private var cancelX = 0f
    private var cancelY = 0f
    private var cancelR = 0f
    private var cancelArmed = false
    private var sampleSeq = 0

    /** The eyedropper is being driven by a finger: big ring, lifted off the fingertip (owner, 2026-09-30). */
    private var eyedropFinger = false
    private var fingerX = 0f
    private var fingerY = 0f

    /** The long-press being watched is a finger's, not a pen's. */
    private var holdIsFinger = false

    /** The long-press being watched is a finger's that does not paint: nothing of a stroke to throw away. */
    private var holdOverPage = false

    private val holdFired = Runnable {
        val lastTool = holdIsFinger && fingerSettings.job(FingerMove.ONE_HOLD) == FingerJob.LAST_TOOL
        if (!(longPressEyedropper || lastTool) || !(drawing || holdOverPage)) return@Runnable
        // A hold that stayed still: the dot the pen made is thrown away (nothing is committed) and the ring comes up.
        if (drawing) cancelStroke()
        else {
            if (toolOwnsGesture) { tool?.cancel(); toolOwnsGesture = false }
            gestures.reset()
        }
        holdPointer = -1; holdOverPage = false
        if (lastTool) { onFingerJob?.invoke(FingerJob.LAST_TOOL); return@Runnable }   // the rest of this touch does nothing
        startEyedrop(holdX, holdY, withCancelCircle = true, finger = holdIsFinger)
    }

    /** The pen button's tap, the long-press, and a live eyedropper own the touch. True = handled here. */
    private fun eyedropTouch(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (buttonDown) {
            val slop = Eyedropper.PEN_SLOP_PX
            if (Math.hypot((ev.x - buttonDownX).toDouble(), (ev.y - buttonDownY).toDouble()) > slop) buttonMoved = true
            if (action == MotionEvent.ACTION_UP) {
                buttonDown = false
                penUpAt = SystemClock.uptimeMillis()
                val quick = SystemClock.uptimeMillis() - buttonDownAt <= Eyedropper.PEN_BUTTON_TAP_MS
                if (quick && !buttonMoved &&
                    penButtons.tapActionFor(PenButton.bit(PenButton.BIT_STYLUS_PRIMARY)) == PenAction.EYEDROPPER) {
                    sampleAt(ev.x, ev.y) { argb -> take(argb) }
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                buttonDown = false
            }
            return true
        }
        if (eyedropping) {
            when (action) {
                MotionEvent.ACTION_MOVE -> eyedropMove(ev.x, ev.y)
                MotionEvent.ACTION_UP -> eyedropEnd(take = true)
                // A second finger is the other way out.
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> eyedropEnd(take = false)
            }
            return true
        }
        // The long-press watch, while a stroke is being drawn by its first touch.
        if ((drawing || holdOverPage) && holdPointer >= 0) {
            val i = ev.findPointerIndex(holdPointer)
            if (action == MotionEvent.ACTION_MOVE && i >= 0 &&
                Math.hypot((ev.getX(i) - holdX).toDouble(), (ev.getY(i) - holdY).toDouble()) > holdSlop) {
                stopHoldWatch()
            } else if (action != MotionEvent.ACTION_MOVE) {
                stopHoldWatch()
            }
        }
        return false
    }

    private fun watchForHold(ev: MotionEvent, index: Int) {
        stopHoldWatch()
        val job = if (isPenAt(ev, index)) FingerJob.PICK_COLOUR else fingerSettings.job(FingerMove.ONE_HOLD)
        if (job != FingerJob.LAST_TOOL && (job != FingerJob.PICK_COLOUR || !longPressEyedropper)) return
        holdPointer = ev.getPointerId(index)
        holdX = ev.getX(index)
        holdY = ev.getY(index)
        holdSlop = if (isPenAt(ev, index)) Eyedropper.PEN_SLOP_PX else Eyedropper.FINGER_SLOP_PX
        holdIsFinger = MotionEventSamples.tool(ev, index) == Tool.FINGER
        postDelayed(holdFired, fingerSettings.holdMs.toLong())
    }

    private fun stopHoldWatch() {
        removeCallbacks(holdFired)
        holdPointer = -1; holdOverPage = false
    }

    private fun startEyedrop(x: Float, y: Float, withCancelCircle: Boolean, finger: Boolean = false) {
        eyedropping = true
        eyedropFinger = finger
        eyedropOld = strokeColor
        eyedropNew = eyedropOld
        cancelX = x; cancelY = y
        cancelArmed = false
        cancelR = if (withCancelCircle) Eyedropper.CANCEL_CIRCLE_DP * resources.displayMetrics.density / 2f else 0f
        eyedropMove(x, y)
    }

    /** The touch is at ([x], [y]); the eyedropper samples there (a pen) or off the fingertip (a finger). */
    private fun eyedropMove(x: Float, y: Float) {
        fingerX = x; fingerY = y
        cancelArmed = Eyedropper.armsCancel(x, y, cancelX, cancelY, cancelR, cancelArmed)
        val (sx, sy) = Eyedropper.samplePoint(x, y, eyedropFinger, resources.displayMetrics.density)
        eyedropX = sx; eyedropY = sy
        publishEyedrop()
        val seq = ++sampleSeq
        sampleAtLatest(sx, sy) { argb -> if (seq == sampleSeq && eyedropping) { eyedropNew = argb; publishEyedrop() } }
    }

    /** Cancel is where the TOUCH went back to, not where the lifted ring is. */
    private fun overCancel(): Boolean =
        Eyedropper.overCancel(fingerX, fingerY, cancelX, cancelY, cancelR, cancelArmed)

    private fun publishEyedrop() {
        onEyedrop?.invoke(EyedropState(eyedropX, eyedropY, eyedropNew, eyedropOld, cancelX, cancelY, cancelR, overCancel(),
            eyedropFinger, fingerX, fingerY))
    }

    private fun eyedropEnd(take: Boolean) {
        val took = take && !overCancel()
        val x = eyedropX
        val y = eyedropY
        eyedropping = false
        sampleSeq++
        onEyedrop?.invoke(null)
        // Sample once more exactly where the pen left, so a fast lift still takes the colour under it.
        if (took) sampleAt(x, y) { argb -> take(argb) }
    }

    private fun take(argb: Int) {
        colorArgb = argb
        onColorPicked?.invoke(argb)
    }

    /**
     * The colour a person SEES at a screen point (view-local px): read from the screen itself after the next frame, so it is
     * every visible layer at its opacity and blend over the paper (JB-2.04: one layer's pixel stopped being "what you see"
     * the day there were two). [onColor] arrives on the UI thread, opaque.
     */
    fun sampleAt(screenX: Float, screenY: Float, onColor: (Int) -> Unit) {
        // On an armed Tile board the screen shows the repeat, so the colour under the pen is the wrapped pixel.
        sampleScreen(floatArrayOf(screenX, screenY)) { c -> onColor(c[0]) }
    }

    /**
     * The drag-off-the-colour-pill eyedropper (JB-2.03a Decision 2), driven by the screen that owns the pill. Points are VIEW-LOCAL px of
     * this canvas. [dragEyedropEnd] with `take = false` (lifted back on the pill) changes nothing.
     */
    fun dragEyedropMove(x: Float, y: Float, finger: Boolean = false) {
        if (!eyedropping) startEyedrop(x, y, withCancelCircle = false, finger = finger) else eyedropMove(x, y)
    }

    fun dragEyedropEnd(take: Boolean) {
        if (eyedropping) eyedropEnd(take)
    }

    /** True for the pen's two ends — a stylus and an eraser barrel, never a finger or a mouse. */
    private fun isPenAt(ev: MotionEvent, pointerIndex: Int): Boolean {
        val tool = MotionEventSamples.tool(ev, pointerIndex)
        return tool == Tool.STYLUS || tool == Tool.ERASER
    }

    /** The layer the stroke in progress paints on, fixed at pen-down: choosing another layer mid-stroke must not split it. */
    private var strokeLayerId = FIRST_LAYER

    /** The stroke in progress paints a mask, so its colour is a grey (JB-2.23). */
    private var strokeOnMask = false

    /** A colour as the grey a mask stores: its luminance (Rec. 709), so dark paint hides and light paint shows. */
    private fun maskGrey(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val y = (0.2126f * r + 0.7152f * g + 0.0722f * b + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (y shl 16) or (y shl 8) or y
    }

    // ── media strokes (step 4c) ──────────────────────────────────────────────

    /** The stroke in progress is a media brush's, fed to [mediaCanvas] without the smoother (the Lead's step-4 check 2). */
    private var mediaStroke = false
    /**
     * The stroke in progress is the media eraser: its dabs take paint and water away instead of pixels. Never set in
     * JB-2.40 slice 1, where every eraser is the plain one and a plain write over media goes through the engine's bake;
     * slice 2 decides whether an eraser over media comes back here.
     */
    private var mediaErase = false
    /** The media stroke has been begun on the GL thread (at its first sample, where the window is placed). */
    private var mediaBegun = false
    /** Making the board document for this media stroke failed, and the reason was already said. */
    @Volatile private var mediaDocRefused = false
    /** The colour of the last media stroke: the "last colour" belly mode. */
    private var lastMediaArgb: Int? = null
    /** GL thread: what the history buttons last heard, so running water reports only when the undo stack changes. */
    private var mediaHistorySeen = Pair(-1, false)
    /**
     * The symmetry guide of the media stroke in progress, read ONCE at pen-down and frozen for the
     * whole stroke (null: the ordinary stroke, and the window follows the pen).
     */
    private var mediaSymmetry: Guide.Symmetry? = null

    /** The active layer's kind, from the document; a layer the document has not seen yet is paint. */
    private fun activeLayerKind(): LayerKind = boardDocument?.layers?.firstOrNull { it.id == activeLayer }?.kind ?: LayerKind.PAINT

    private fun startMediaStroke(given: BrushPreset) {
        // A settings preview lays thinned (wet) oil WITH its thinner (BUI-c, 12-10; it was dropped since 11-16): a stroke's start
        // no longer asks for room it does not need beside running water (MediaAtlas.place), and the preview's water is sized for
        // its few slots (MediaPreviewAtlas).
        val p = given
        // JBX-31: a mask is a grey, not a paint, so a media brush with a mask selected paints the layer itself for this
        // one stroke (the mask stays selected), said in words. It used to be refused.
        BrushRules.maskRedirectNote(p.engine, editingMask, stackUi.active.hasMask)?.let { post { onNotice?.invoke(it) } }
        // The symmetry line, read ONCE at pen-down and frozen for the whole stroke: a stroke is
        // never copied onto a line that moved halfway through it. Under a guide the media window
        // is PINNED on the symmetry centre, so that every copy's wet paint lives in one water field.
        val symmetry = symmetryGuide?.takeIf { it.count >= 2 }
        mediaSymmetry = symmetry
        if (symmetry != null) {
            // The cap that bit is said out loud, ONCE: the owner asked for "a small note when the
            // cap hits", and a person painting ten strokes must hear it once, not ten times.
            val family = SymmetryLanes.familyFor(p.engine, p.media?.medium)
            val note = capNote.sentenceFor(SymmetryLanes.capFor(symmetry, family))
            if (note != null) post { onRefused?.invoke(note) }
        }
        // The common refusals come BEFORE any layer is made (the Lead, 4c review): a GPU that cannot, a phone without the
        // free memory for the window. Said in words; nothing changes.
        mediaCanvas.unsupported?.let { drawing = false; onRefused?.invoke(it); return }
        val wet =p.media?.let { m -> m.medium == MEDIUM_WET || (m.thinner > 0 && m.paste?.let { it.shape < 2 && !it.clean } == true) } == true
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val heldMediaBytes = mediaCanvas.heldBytes
        if (!cc.joycreator.joybrush.androidkit.gl.media.PaintRoom.find {
                am.getMemoryInfo(info); LayerBudget.windowFits(info.availMem, info.threshold, wet, haveBytes = heldMediaBytes) }) {
            android.util.Log.w("JoyBrushMediaMemory",
                "refused stage=ui wet=$wet available=${info.availMem} threshold=${info.threshold} held=$heldMediaBytes")
            drawing = false
            onRefused?.invoke(LayerBudget.windowRefusal(wet))
            return
        }
        // R51: the media brush paints on the active layer itself; only a layer without pixels refuses it.
        BrushRules.refusalFor(p.engine, activeLayerKind())?.let { drawing = false; onRefused?.invoke(it); return }
        // JB-2.40 requirement 11: the media window paints where the pen really is and cannot wrap round a tile board yet,
        // which the repeat preview could not show; refused in words like smudge and fill.
        if (refuseTileTool("pencil, watercolour and oil")) { drawing = false; return }
        // JB-2.40 slice 3: on a layer with animation frames the stroke paints the plane under its first touch (the current
        // frame inside a board, the shared plane outside), chosen on the GL thread by GlPaintEngine.mediaPlaneAt.
        resetSnapper(fresh = true)
        strokeOnMask = false
        val stack = stackUi
        val w = viewW; val h = viewH
        // The Lead's check 8: a fresh drawing has no board document until its first save. Make it first, so the first
        // autosave after this stroke takes the path that keeps media state.
        mediaDocRefused = false
        onGl {
            try {
                if (engine.boardDocument == null) engine.setBoardDocument(syncBoardLayersFor(readContents(w, h).doc, stack))
            } catch (e: Exception) {
                mediaDocRefused = true
                post { onRefused?.invoke(e.message ?: "This drawing could not take pencil, watercolour or oil") }
            }
        }
        strokeLayerId = activeLayer
        drawing = true
        mediaStroke = true
        mediaBegun = false
        strokePreset = p
        smoother = null; placer = null; tracker = null; strokeTuft = null; strokeDabber = null
    }

    private fun feedMedia(ev: MotionEvent, idx: Int) {
        if (strokePreset == null) return
        feedMediaSamples(samplesOf(ev, idx) { x, y -> view.screenToDoc(x, y) })
    }

    /** The media stroke's samples in DOCUMENT coordinates: from the pen ([feedMedia]) or laid by [drawStrokes]. */
    private fun feedMediaSamples(samples: List<PenSample>) {
        val p = strokePreset ?: return
        val snap = snapper
        val out = ArrayList<PenSample>(samples.size)
        for (s in samples) {
            // A predicted point is drawn for latency elsewhere; paint and water cannot be taken back, so media never uses one.
            if (s.predicted) continue
            val placed = snap?.map(s) ?: s
            // The brush hears the pen (its response curves); the media engine reads the sample after
            // it has been transformed into each copy's own frame (MediaCanvas.add).
            out += p.response.apply(placed)
        }
        if (snap != null && snap.locked && !lockShown) { lockShown = true; onGuideLock?.invoke(true) }
        if (out.isEmpty()) return
        val target = strokeLayerId
        if (!mediaBegun) {
            mediaBegun = true
            val first = out[0]
            val argb = colorArgb ?: brush.argb
            val again = redrawn
            val now = again?.mediaAt ?: SystemClock.uptimeMillis()
            if (again != null) lastMediaArgb = again.mediaLast else luck?.let { it.mediaAt = now; it.mediaLast = lastMediaArgb }
            val belly = p.media?.let { m ->
                MediaBelly.colorFor(m.belly, rgbOf(argb), now.toInt(), last = lastMediaArgb?.let(::rgbOf))?.let(::argbOf)
            }
            lastMediaArgb = argb
            // What the painter sees now: an empty wet sheet is laid over it (WetSheet).
            val middle = view.screenToDoc(width / 2f, height / 2f)
            val sheetView = cc.joycreator.joybrush.androidkit.gl.media.WetSheet.View(view.zoom, middle.first.toDouble(), middle.second.toDouble(),
                width.coerceAtLeast(1), height.coerceAtLeast(1), view.rotation)
            val guide = mediaSymmetry
            onGl {
                // Without the board document a save would drop the media state, so nothing is painted - and that is always
                // said: the reason when making the document failed (above), else a sentence here. Never a silent stroke.
                if (engine.boardDocument != null) {
                    mediaCanvas.sheetView = sheetView
                    // The guide read on this thread just above, never the field: a quick tap's pen-up clears the field before this runs (ENG-03).
                    mediaCanvas.begin(target, p, argb, belly, first.x.toDouble(), first.y.toDouble(), now, guide)
                        ?.let { why -> post { onRefused?.invoke(why) } }
                } else if (!mediaDocRefused) post { onRefused?.invoke("This drawing could not take pencil, watercolour or oil") }
            }
        }
        // A stroke that leaves the safe zone is REFUSED, in words, once: the sentence is returned
        // (never thrown - this runs on the GL thread, outside the draw frame's try/catch).
        onGl { mediaCanvas.add(out)?.let { why -> post { onRefused?.invoke(why) } } }
    }

    private fun finishMediaStroke() {
        resetSnapper(fresh = false)
        drawing = false
        mediaStroke = false; mediaErase = false; mediaBegun = false
        mediaSymmetry = null
        smoother = null; placer = null; tracker = null
        strokePreset = null; strokeDabber = null; strokeTips = null; contactColors = null; strokeWatercolour = null; scatterRng = null; strokeErase = false; strokeTuft = null
        onGl {
            // Said in words, never a crash: what the stroke painted stays (its look), it just could not all be kept.
            try { mediaCanvas.end() } catch (e: cc.joycreator.joybrush.androidkit.gl.MediaRoomException) {
                noteBenchError("media end", e)
                post { onRefused?.invoke(e.message ?: "This pencil, watercolour or oil stroke could not all be kept") }
            } catch (e: RuntimeException) {
                // The stroke's last frame failed: as a frame that fails in the middle of one (drawFrame), and said the same way.
                noteBenchError("media end", e)
                android.util.Log.e("JoyBrushMedia", "a media stroke's last frame failed", e)
                cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("a media stroke's last frame failed", e)
                mediaLetGo(e)
                post { onRefused?.invoke(MEDIA_STROKE_STOPPED) }
            }
            reportHistory()
        }
        flushPaperVisits()
        if (redrawn == null) onStrokeEnded?.invoke()
    }

    /** GL thread: the driver ran short of graphics memory; every spare texture goes back to it. */
    private fun giveSpareTexturesBack(whenWords: String) {
        val freed = engine.freeSpareTextures()
        android.util.Log.w("JoyBrushMediaMemory", "graphics memory ran short $whenWords: $freed spare textures given back")
    }

    /** GL thread, after a media frame failed and its stroke is closed: the media engine goes, and a driver that ran short gets room. */
    private fun mediaLetGo(e: Exception) {
        mediaCanvas.releaseAfterFailure()
        // The driver ran short: give back every spare texture, and paint in a smaller atlas from now on.
        if (e is cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException) {
            val freed = engine.freeSpareTextures()
            mediaCanvas.graphicsFull()
            android.util.Log.w("JoyBrushMediaMemory", "graphics memory ran short in a stroke: $freed spare textures given back")
        }
    }

    private fun cancelMediaStroke() {
        resetSnapper(fresh = false)
        drawing = false
        mediaStroke = false; mediaErase = false; mediaBegun = false
        smoother = null; placer = null; tracker = null
        strokePreset = null; strokeDabber = null; strokeWatercolour = null; scatterRng = null; strokeErase = false; strokeTuft = null
        onGl {
            mediaCanvas.cancel()
            reportHistory()
        }
        flushPaperVisits()
        if (redrawn == null) onStrokeEnded?.invoke()
    }

    /** GL thread: running water changed the undo stack (a step joined or popped): tell the history buttons. */
    private fun reportMediaHistory() {
        val now = engine.undo.undoDepth to engine.undo.canRedo
        if (now == mediaHistorySeen) return
        // A plain stroke is being drawn (ink while a wash dries and prints itself): the board cannot be republished under it.
        // reportHistory's setBoardDocument refused ("A board cannot change during a stroke"), the refusal was caught as a
        // failed media frame, and the wash's engine was let go (Note 9 incident log, 2026-11-14 00:52). It is told at the
        // first water frame after the stroke instead; the stroke's own end reports the history meanwhile.
        if (engine.strokeInProgress) return
        mediaHistorySeen = now
        washesDried++
        reportHistory()
    }

    /** [syncBoardLayers] against an explicit stack, for a document made before the stack changes. */
    private fun syncBoardLayersFor(doc: JbDocument, stack: LayerStack): JbDocument =
        CanvasSnapshot.withStack(doc, stack, documentPaperState)

    private fun rgbOf(argb: Int) = doubleArrayOf(((argb shr 16) and 0xFF) / 255.0, ((argb shr 8) and 0xFF) / 255.0, (argb and 0xFF) / 255.0)
    private fun argbOf(c: DoubleArray): Int {
        fun b(v: Double) = (v.coerceIn(0.0, 1.0) * 255 + 0.5).toInt()
        return (0xFF shl 24) or (b(c[0]) shl 16) or (b(c[1]) shl 8) or b(c[2])
    }

    private fun startStroke(eraser: Boolean, watercolourPreviewSeed: Long? = null) {
        if (contentLost) {
            drawing = false
            onRefused?.invoke("Reopen your saved drawing before continuing.")
            return
        }
        if (layerLocked(activeLayer)) {
            drawing = false
            onRefused?.invoke(lockedSentence(activeLayer))
            return
        }
        // SEL-c (H4, JB-5.20e D12): a stroke landing inside the paint selection paints only inside it; one landing outside
        // paints as usual. Realistic paint writes its tiles as it goes, so inside a selection it is refused in words. Decided
        // before anything changes (onBeforeStroke puts the selection's lifted paint down for the stroke).
        val down = clipDownDoc
        val clipChoice = if (watercolourPreviewSeed != null || down == null) cc.joycreator.joybrush.androidkit.select.PaintClipRule.Choice.Free
            else cc.joycreator.joybrush.androidkit.select.PaintClipRule.forStroke(paintClip, down.first, down.second, realisticPaint = preset?.engine == ENGINE_MEDIA)
        if (clipChoice is cc.joycreator.joybrush.androidkit.select.PaintClipRule.Choice.Refused) {
            drawing = false
            onRefused?.invoke(clipChoice.words)
            return
        }
        val clipMask = (clipChoice as? cc.joycreator.joybrush.androidkit.select.PaintClipRule.Choice.Inside)?.mask
        // Painting where the paint cannot be seen is how work gets lost (JB-2.04), but a refusal turned the toddler away
        // (JBX-05, ledger A3): the hidden layer is shown and the stroke paints. The way back is the layer's Hide, as
        // before; showing is still not an undo step (JB-2.04 Decision 7), so Undo takes the stroke and leaves it shown.
        showForPaint()
        if (redrawn == null) onBeforeStroke?.invoke()
        val b = brush
        var p = if (draftStroke) null else preset
        // New whole-stroke contracts need the recorded lift owner. Historical unmarked
        // recipes keep their existing native dispatch; a line section/version alone is not opt-in.
        val modernStamp = p?.let { brush ->
            brush.engine == "stamp" && (brush.extensions["unibrush.family"] in setOf("builtin", "user") ||
                brush.tip.angleSource != null || brush.tip.profile != null || brush.tip.fade != null ||
                brush.tip.quad != null || brush.color.dynamics?.isActive == true ||
                brush.tip.sampled != null || brush.tip.dual != null)
        } == true
        val wholeStroke = cc.joycreator.joybrush.core.vector.LineStyle.of(p?.line)
        // Unibrush U6: a modern stamp that shapes the whole stroke (Taper, dashes) draws plainly while the pen is down and
        // is redrawn shaped at the lift from its own recording ([shapeCapture], LiftShape). A screen-width wire is not.
        // The drawer no longer offers these (BrushShelf.paintsToday, JBX-06); this is the net for one still in hand.
        if (modernStamp && wholeStroke.isWire) {
            drawing = false
            onRefused?.invoke("This wire brush can't paint yet. Pick another brush from the drawer.")
            return
        }
        shapeAtLift = modernStamp && cc.joycreator.joybrush.core.vector.LiftShape.wanted(p)
        val actualStabilizer = try {
            p?.takeIf { it.engine == "stamp" && it.extensions["unibrush.family"] in setOf("builtin", "user") }?.let {
                (if (exactStroke) cc.joycreator.joybrush.core.input.StabilizerSpec(strength = 0f)
                    else stabilizerPreference.resolve(it.stabilizer, if (smoothingFromUser) smoothing else it.smoothing))
                    .also { actual -> require(actual.problems().isEmpty()) { actual.problems().joinToString("; ") } }
            }
        } catch (e: Exception) {
            drawing = false; onRefused?.invoke(e.message ?: "The stabilizer settings are unavailable"); return
        }
        // The resolver's dual bake and the dabber/record must share this one contact seed.
        val contactSeed = watercolourPreviewSeed ?: redrawn?.seed ?: SystemClock.uptimeMillis()
        if (redrawn == null) luck = StrokeLuck(contactSeed, clipDownDoc)
        val contactPngs = try {
            p?.takeIf { cc.joycreator.joybrush.core.brush.BrushAssetPaths.required(it).isNotEmpty() }?.let { brushPngs?.invoke(it) }
        } catch (e: Exception) {
            drawing = false; onRefused?.invoke(e.message ?: "The brush image could not be read"); return
        }
        strokeTips = try {
            p?.let {
                require(it.tip.source == "procedural" || it.tip.sampled != null) {
                    "This image brush needs a materialized sampled tip"
                }
                stampTips.resolve(it, contactPngs, contactSeed)
            }
        } catch (e: Exception) {
            drawing = false; onRefused?.invoke(e.message ?: "The brush image could not be read"); return
        }
        val erase = b.erase || eraser
        // JBX-05 (ledger A5, A6): the fill pen, and a multiply or screen glaze, cannot paint a mask's grey (a glaze would
        // grey out the white it should keep). They used to be refused; now this ONE stroke paints the layer's own pixels
        // and the mask stays selected, so the next ordinary brush still goes to the mask. Said in words each time.
        val offMask = editingMask && stackUi.active.hasMask && p?.engine != ENGINE_MEDIA &&
            (p?.engine == ENGINE_FILL || ((p?.blend == BLEND_MULTIPLY || p?.blend == BLEND_SCREEN) && !erase))
        val maskStroke = editingMask && !offMask
        onGl { engine.paintClip = clipMask }
        val diagnosticObserver = onDiagnosticStrokeCapture
        val amount = smoothingFor(p)
        var frozen: FrozenBrushResult? = null
        if (diagnosticObserver != null) {
            val reason = diagnosticCaptureRefusal(p, erase, amount)
            if (reason != null) diagnosticObserver(DiagnosticStrokeCaptureResult.Refused(reason))
            else try {
                // Stamp dab evaluation never reads blend. Freeze the runtime eraser override too,
                // so a record replayed from this definition uses the actual live stroke operator.
                val effective = if (erase) p!!.copy(blend="erase") else p!!
                frozen = FrozenBrushRegistry.freeze(emptyMap(), effective) { "diagnostic-brush-${++diagnosticSerial}" }
                // Use the same detached definition for the live dabber and its diagnostic record.
                p = frozen.preset
            } catch (e: Exception) {
                frozen = null
                diagnosticObserver(DiagnosticStrokeCaptureResult.Refused("Diagnostic brush could not be frozen: ${e.message}"))
            }
        }
        // Editable lines (NATIVE_LINES_V1, v1.2): a layer that holds items (lines or pixel slabs) keeps every stroke it can
        // replay as a line; any other stroke is still painted, and the engine keeps it as a pixel slab in time order with
        // the lines. Only realistic media (and smudge round a tiled board) stay refused in words. With the switch on, a replayable
        // stroke starts a line.
        // R51, any brush works on any layer (owner, 2026-10-21: his daughter and his wife found the pen did nothing with a brush
        // picked): a realistic brush on a layer that holds editable lines first turns them into paint (Freeze: the picture
        // unchanged, its own undo step, said once), then paints. It used to be refused.
        // Watercolour needs no freeze (2026-11-16): the wet sheet prints its wash among the lines and they stay editable.
        // K26, pencil and oil neither (2026-12-17): each stroke's paint is kept among the lines as a slab when the pen lifts
        // (GlPaintEngine.endMediaStroke), in the order drawn. Only a stroke that leaves water (watercolour without the wet
        // sheet, thinned oil: the water keeps changing the look after the pen lifts) and recorded artwork still freeze first.
        val washAmongLines = p?.media?.medium == cc.joycreator.joybrush.core.brush.MEDIUM_WET &&
            cc.joycreator.joybrush.androidkit.gl.media.WetSheet.enabled
        val mediaAmongLines = washAmongLines || (engine.linesTakeMedia &&
            p?.media?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas.prepareNeedsWater(it) } == false)
        if (p?.engine == ENGINE_MEDIA && !eraser && watercolourPreviewSeed == null && tileBoardId == null &&
            !mediaAmongLines && lineSnapshot.holdsItemsOnLayer(activeLayer)) {
            val id = activeLayer; val name = stackUi.active.name
            onBeforeHistoryChange?.invoke()
            onGl {
                mediaCanvas.releaseWindow()
                val done = try { engine.freezeLayerStep(id) } catch (e: Exception) { noteBenchError("freeze for media", e); false }
                if (done) {
                    reportHistory(); publishLines()
                    post { onNotice?.invoke("Lines on \"$name\" became paint so pencil, watercolour and oil fit. Undo brings them back.") }
                }
            }
            startMediaStroke(p)
            return
        }
        // The wash, pencil and oil themselves: straight to the realistic-paint stroke, past the line layer's own admission
        // (which refuses media).
        if (mediaAmongLines && p?.engine == ENGINE_MEDIA && !eraser && watercolourPreviewSeed == null &&
            tileBoardId == null && lineSnapshot.holdsItemsOnLayer(activeLayer)) {
            startMediaStroke(p)
            return
        }
        // EVD-h, as R51 for realistic brushes: liquify on a layer holding editable lines first turns them into paint (Freeze:
        // the picture unchanged, its own undo step, said once), then warps it. The warp moves pixels; lines would stay put.
        var frozeForLiquify = false
        if (p?.engine == cc.joycreator.joybrush.core.brush.ENGINE_PUSH && !erase && !maskStroke && tileBoardId == null &&
            watercolourPreviewSeed == null && lineSnapshot.holdsItemsOnLayer(activeLayer)) {
            val id = activeLayer; val name = stackUi.active.name
            onBeforeHistoryChange?.invoke()
            onGl {
                val done = try { engine.freezeLayerStep(id) } catch (e: Exception) { noteBenchError("freeze for liquify", e); false }
                if (done) {
                    reportHistory(); publishLines()
                    post { onNotice?.invoke("Lines on \"$name\" became paint so liquify can warp them. Undo brings them back.") }
                }
            }
            frozeForLiquify = true
        }
        var lineFrozen: FrozenBrushResult? = null
        if (!maskStroke && watercolourPreviewSeed == null && !frozeForLiquify && !draftStroke) {
            val holdsItems = lineSnapshot.holdsItemsOnLayer(activeLayer)
            if (editableLines || holdsItems) {
                if (holdsItems) LineAdmission.slabRefusal(p, tileBoardId != null)?.let { why ->
                    drawing = false
                    onRefused?.invoke(LineAdmission.refusalSentence(stackUi.active.name, why))
                    return
                }
                val refusal = lineRefusal(p, erase, amount)
                // Not a line, on a layer with items: it will be kept as a slab, within the slab budget.
                if (holdsItems && refusal != null) LineAdmission.slabBudgetRefusal(lineSnapshot.slabTiles)?.let { why ->
                    drawing = false
                    onRefused?.invoke(LineAdmission.refusalSentence(stackUi.active.name, why))
                    return
                }
                if (refusal == null) try {
                    val effective = cc.joycreator.joybrush.core.brush.BrushBehaviors.forLine(if (erase) p!!.copy(blend = "erase") else p!!)
                    lineFrozen = frozenBrushes.freeze(lineSnapshot.brushRevision, lineSnapshot.brushes,
                        lineSnapshot.brushAssets, effective,
                        contactPngs ?: cc.joycreator.joybrush.core.brush.FrozenBrushPngs.empty()) { newLineName("lb") }
                    p = lineFrozen.preset   // the live dabber and the record use the same detached definition
                } catch (e: Exception) {
                    lineFrozen = null       // a brush that can't be frozen is a plain stroke (a slab on a layer with items)
                }
            }
        }
        // JB-2.12a's Phase B: the symmetry line, read ONCE at pen-down and frozen for the whole
        // stroke. A stroke is never copied onto a line that moved halfway through it.
        val symmetry = symmetryGuide?.takeIf { it.count >= 2 }
        // EVD-h: liquify warps the layer as it stood at pen-down; refused in words where it can't.
        if (p?.engine == cc.joycreator.joybrush.core.brush.ENGINE_PUSH && !erase)
            cc.joycreator.joybrush.core.brush.Liquify.refusal(engine.canLiquify, tileBoardId != null, symmetry != null)?.let { why ->
                drawing = false
                onRefused?.invoke(why)
                return
            }
        val symmetryFamily = SymmetryLanes.familyFor(p?.engine, p?.media?.medium, erase)
        if (symmetry != null) {
            // A family that is not a stroke of dabs cannot be copied by running a brush again:
            // it is refused IN WORDS, not half-drawn and not silently drawn once.
            val refusal = SymmetryLanes.refusalFor(symmetryFamily)
            if (refusal != null) {
                drawing = false
                onRefused?.invoke(refusal)
                return
            }
        }
        // A media brush paints through the media engine (step 4c) on the active layer (R51).
        if (p?.engine == ENGINE_MEDIA && !eraser) { startMediaStroke(p); return }
        if (offMask) onNotice?.invoke(
            if (p?.engine == ENGINE_FILL) "The fill pen fills the layer itself. The mask stays selected for your other brushes."
            else "Multiply and screen paint the layer itself. The mask stays selected for your other brushes.")
        // Every other brush, the eraser included, writes pixels; over media the engine's bake keeps the two agreeing.
        mediaErase = false
        mediaBegun = false
        // JB-2.23: on the mask, the stroke goes to the mask's store and paints GREY — white shows, black hides.
        strokeOnMask = maskStroke && stackUi.active.hasMask
        val primary = (colorArgb ?: b.argb).let { if (strokeOnMask) maskGrey(it) else it }
        val secondary = (secondaryColorArgb ?: 0xFFFFFFFF.toInt()).let { if (strokeOnMask) maskGrey(it) else it }
        contactColors = cc.joycreator.joybrush.core.brush.StrokeColors(primary, secondary)
        strokeLayerId = if (strokeOnMask) maskStoreId(activeLayer) else activeLayer
        resetSnapper(fresh = true)
        drawing = true
        glBegan = false
        strokePreset = p
        strokeDabber = null
        strokeWatercolour = null
        scatterRng = null
        strokeTuft = null
        strokeErase = erase
        // Smoothing is measured in SCREEN px, so it is told the zoom: the slider then means the
        // same thing at every zoom, and the samples stay in document px either way.
        strokeSmoothing = amount; strokeStabilizer = actualStabilizer
        smoother = cc.joycreator.joybrush.core.input.StrokeStabilizer(actualStabilizer, amount, screenPerDoc = view.zoom)
        val tr = DirectionTracker().also { tracker = it }
        if (p?.engine == ENGINE_FILL && !mediaErase) {
            fillSerial++; fillSamples.clear(); fillPoints.clear(); fillPath=0.0
            fillSmoothing=amount; fillZoom=view.zoom
            fillArgb=colorArgb ?: b.argb; fillOpacity=p.opacity.base
            fillSymmetry = symmetry // JBX-22: the shape and every copy of it, filled as one at the lift
            placer=null
        } else if (p == null) {
            val cap = if (b.accumulate == Accumulate.WASH) b.opacity else 1f
            if (symmetry != null) {
                // The symmetry's lanes. Lane 0 is the ORIGINAL and it uses the SAME core lane
                // class as the copies: one brush pipeline, not two that could drift apart.
                startSymmetryLanes(
                    symmetry,
                    LaneBrush.Hardcoded(HardcodedTip(
                        sizePx = b.sizePx,
                        minSizeFraction = b.minSizeFraction,
                        flow = b.flow,
                        spacing = b.spacing,
                        cap = cap,
                        followDirection = b.followDirection,
                    )),
                    symmetryFamily,
                    amount,
                    SystemClock.uptimeMillis(),
                )
            } else {
                placer = DabPlacer(
                    spacing = b.spacing,
                    radiusOf = { s -> 0.5f * b.sizePx * (b.minSizeFraction + (1f - b.minSizeFraction) * s.pressure) },
                    angleOf = if (b.followDirection) { s -> tr.update(s) } else { _ -> 0f },
                    flowOf = { b.flow },
                    cap = cap,
                )
                glBegan = true
                val target = strokeLayerId
                if (!mediaErase) boardStrokeWork {
                    engine.beginStroke(target, primary, b.opacity, b.accumulate,
                        if (erase) StrokeBlend.ERASE else StrokeBlend.NORMAL, b.tip)
                }
            }
        } else if (p.engine == ENGINE_WATERCOLOUR && !erase) {
            strokeSeed=contactSeed
            strokeWatercolour=WatercolourDabber(p.watercolourRuntime(),strokeSeed)
            placer=null
        } else if (p.engine == ENGINE_TUFT) {
            // R9: the tuft brush lays footprints, not dabs. Its speed is judged in screen px, so it is told the zoom.
            // Begun on the GL thread with its first footprints, like a file brush.
            strokeSeed = contactSeed
            strokeTuft = cc.joycreator.joybrush.androidkit.symmetry.SymmetryTuft(p, strokeSeed, view.zoom, symmetry) // JBX-22: one tuft stroke per copy
            placer = null
        } else {
            // One dabber per stroke: it holds the random stream, the speed filter and the tip
            // direction, and the placer asks it exactly once per dab. The placer's own cap stays 1
            // -- a WASH dab carries its own opacity as its cap, and a BUILD_UP dab wants 1.
            val seed = contactSeed
            strokeSeed = seed
            if (symmetry != null) {
                // The symmetry's lanes: lane 0 is the ORIGINAL and it uses the SAME core lane
                // class as the copies. A dual tip (Unibrush Dry) draws every copy through the stroke's one mask (P029).
                startSymmetryLanes(symmetry, LaneBrush.File(p, contactColors, strokeTips?.sampled, strokeTips?.dual), symmetryFamily, amount, seed, actualStabilizer)
            } else {
                val d = BrushDabber(p, seed, colors = contactColors, sampledTips = strokeTips?.sampled, dualMask = strokeTips?.dual)
                strokeDabber = d
                scatterRng = SplitMix(seed xor SCATTER_SALT)
                placer = d.placer()
            }
            // glBegan stays false here on purpose: the stroke is begun on the GL thread only once a
            // first dab exists, so the tip's hardness and the stroke's opacity are the ones the
            // file evaluated AT that dab rather than the base values the file happens to carry.
        }
        // The recording(s) of this stroke. An ordinary stroke records ONE contact; a symmetry stroke
        // records ONE PER LANE, each with the lane's OWN seed (R13: the seed must be the exact seed
        // the dabber used, or the replay is not the stroke that was drawn) and its own id.
        // A tapered or dashed symmetry stroke is shaped at the lift in every copy, each from its own lane's recording (JBX-22),
        // so its lines are kept like any other.
        lineContacts = lineFrozen?.let { f ->
            try {
                val lanes = symmetryLanes
                if (lanes.isEmpty()) listOf(
                    LineContact(StrokeCapture(newLineName("ln"), f.id, strokeSeed, amount, view.zoom, primary, secondaryColorArgb = secondary, stabilizer = actualStabilizer), f.newEntries, f.assets.filterKeys { it in f.newEntries })
                ) else lanes.map { lane ->
                    // The lane makes its own recording: the seed in it is the lane's own seed.
                    LineContact(lane.capture(newLineName("ln"), f.id, amount, view.zoom, primary, secondary, actualStabilizer), f.newEntries, f.assets.filterKeys { it in f.newEntries })
                }
            } catch (e: Exception) { emptyList() }
        } ?: emptyList()
        laneCrossing = if (lineContacts.size >= 2) cc.joycreator.joybrush.core.symmetry.LaneCrossing() else null
        // A shaped stroke that is not becoming a line still needs its recording to be redrawn shaped at the lift: one, or one
        // per symmetry lane (each lane records its own copy, JBX-22).
        shapeCapture = if (shapeAtLift && lineContacts.isEmpty() && p != null && symmetryLanes.isEmpty()) try {
            StrokeCapture("shape-stroke", p.id, strokeSeed, amount, view.zoom, primary, secondaryColorArgb = secondary, stabilizer = actualStabilizer)
        } catch (e: Exception) { null } else null
        laneShapeCaptures = if (shapeAtLift && lineContacts.isEmpty() && p != null && symmetryLanes.isNotEmpty()) try {
            symmetryLanes.map { it.capture("shape-stroke", p.id, amount, view.zoom, primary, secondary, actualStabilizer) }
        } catch (e: Exception) { emptyList() } else emptyList()
        // Lines live under document cels and are saved by the board path: a fresh drawing gets its board document first
        // (queued before this stroke's own GL work, as the media path does).
        if (lineContacts.isNotEmpty() && boardDocument == null) {
            val stack = stackUi
            val w = viewW; val h = viewH
            onGl {
                try {
                    if (engine.boardDocument == null) engine.setBoardDocument(syncBoardLayersFor(readContents(w, h).doc, stack))
                } catch (e: Exception) {
                    post { onRefused?.invoke(e.message ?: "This drawing could not keep editable lines") }
                }
            }
        }
        if (frozen != null && diagnosticObserver != null) {
            val layer = boardDocument?.layers?.firstOrNull { it.id == strokeLayerId }
            val argb = primary
            diagnosticContact = DiagnosticContact(diagnosticObserver, strokeLayerId,
                layer?.let { it.sharedCelId ?: it.cels.singleOrNull()?.id }, strokeBlend(p, erase), frozen,
                StrokeCapture("diagnostic-stroke-$diagnosticSerial", frozen.id, strokeSeed, amount, view.zoom, argb, secondaryColorArgb = secondary, stabilizer = actualStabilizer))
        }
    }

    /**
     * Builds the lanes of the stroke in progress and freezes them for the whole stroke.
     *
     * A lane is ONE copy of the stroke: it holds its own smoother, its own dabber or placer and
     * its own scatter stream, and it is fed the pen's samples transformed into its own frame. The
     * transform is applied to the SAMPLE, once, inside the lane - there is no transform of the
     * finished dab anywhere.
     *
     * Lane 0 is the ORIGINAL, and it uses the SAME core lane class as the copies: two brush
     * pipelines would drift, and the original's stroke must not change because the symmetry is on.
     */
    private fun startSymmetryLanes(
        guide: Guide.Symmetry,
        brush: LaneBrush,
        family: SymmetryFamily,
        amount: Float,
        seed: Long,
        stabilizer: cc.joycreator.joybrush.core.input.StabilizerSpec? = null,
    ) {
        val set = SymmetryLanes.build(guide, brush, family, seed, amount, view.zoom, stabilizer)
        symmetryLanes = set.lanes
        symmetryPending = set.lanes.map { ArrayList<PenSample>() }
        // The lanes have their own smoothers, so the view's is not used: it is dropped rather than
        // left lying about. Every stroke WITHOUT the symmetry keeps it, untouched.
        smoother = null
        strokeSeed = seed
        // The stroke's own numbers come from LANE 0 - the original - because the engine has ONE
        // set of uniforms and the lanes' first-dab values can differ from each other.
        strokeDabber = set.original.dabber
        // A cap that bit is said out loud, ONCE: the owner asked for "a small note when the cap
        // hits", and a person painting ten strokes must hear it once, not ten times. The note is
        // said again when the brush family or the cap changes. The number in it is the COPY
        // count - the cap's - and not the lane count.
        val note = capNote.sentenceFor(set.cap)
        if (note != null) post { onRefused?.invoke(note) }
    }

    private fun strokeBlend(p: BrushPreset?, erase: Boolean): StrokeBlend = when {
        erase || p?.blend == "erase" -> StrokeBlend.ERASE
        p?.blend == BLEND_MULTIPLY -> StrokeBlend.MULTIPLY
        p?.blend == BLEND_SCREEN -> StrokeBlend.SCREEN
        else -> StrokeBlend.NORMAL
    }

    /**
     * Posts [GlPaintEngine.beginStroke] for the stroke in progress, from [paint] on its first real
     * dabs. The hard-coded [Brush] branch of [startStroke] has already done this, which is what
     * [glBegan] remembers.
     */
    private fun beginStrokeNow(first: Dab? = null) {
        val b = brush
        val p = strokePreset
        // With the symmetry on, this is LANE 0's dabber - the ORIGINAL - because the engine has
        // ONE set of stroke-wide uniforms (opacity, hardness, grain) and the lanes' first-dab
        // values can differ from each other.
        val d = strokeDabber
        val accumulate = if (p == null) b.accumulate
        else if (p.accumulate == "buildup") Accumulate.BUILD_UP
        else Accumulate.WASH
        val eraseBlend = strokeErase || (p != null && p.blend == "erase")
        val opacity = strokeWatercolour?.strokeOpacity ?: if (p == null) b.opacity else if (d == null) p.opacity.base else d.strokeOpacity
        val tip = if (p == null) b.tip else TipShape(
            aspect = p.tip.aspect,
            corner = p.tip.corner,
            taper = p.tip.taper,
            hardness = if (d == null) p.tip.hardness.base else d.strokeHardness,
            minPx = p.tip.minPx,
            sampled = first?.sampled,
            dual = first?.dual,
        ).let { base -> first?.tipShape(base) ?: base }
        glBegan = true
        // The grain the file asked for, with its depth as evaluated at the first dab (JB-1.05c). The
        // hard-coded Brush has none.
        val grain = d?.strokeGrain ?: GrainMath.StrokeGrain(GrainMath.GrainUniforms.OFF, GrainMath.GrainUniforms.OFF)
        // JB-1.06: a smudge brush carries ONE colour from the layer under the tip (R47); how hard it presses is the
        // dab's own flow. Stamp brushes pass nothing.
        val smudge = if (p != null && p.engine == ENGINE_SMUDGE) SmudgeParams(p.smudge.pickup, p.smudge.load, p.smudge.texturePickup, p.smudge.paint) else null
        // EVD-h: a liquify brush warps the pen-down layer (push along the stroke, pinch, bloat); an eraser stroke stays an eraser.
        val liquify = if (p != null && p.engine == cc.joycreator.joybrush.core.brush.ENGINE_PUSH && !strokeErase)
            cc.joycreator.joybrush.androidkit.gl.LiquifyParams(cc.joycreator.joybrush.core.brush.Liquify.modeCode(p.push.mode), p.push.amount) else null
        // R9: a tuft stroke's whole-stroke shader numbers (streaks, tooth), from the file and this stroke's seed.
        val tuft = if (p != null && strokeTuft != null) TuftStroke.shading(p, strokeSeed) else null
        // Only active colour dynamics need the contact palette. Historical brushes take their
        // primary on the first real dab, as before the optional colour-dynamics adapter.
        val argb = if (p?.color?.dynamics?.isActive == true)
            checkNotNull(contactColors) { "The stroke palette was not frozen at contact" }.primaryArgb
        else (if (draftStroke) b.argb else colorArgb ?: b.argb).let { if (strokeOnMask) maskGrey(it) else it }
        diagnosticContact?.let { it.start = DiagnosticStrokeStart(argb, opacity, tip.hardness) }
        for (c in lineContacts) c.startArgb = argb
        strokeBegin = StrokeBegin(strokeLayerId, argb, accumulate, strokeBlend(p, eraseBlend), tip)
        val target = strokeLayerId
        val watercolorOptions=strokeWatercolour?.spec
        val watercolorSeed=strokeSeed
        noteEmptyLayer(target, when {
            strokeOnMask -> null
            eraseBlend -> cc.joycreator.joybrush.core.chrome.EmptyLayerHint.Does.ERASE
            liquify != null -> cc.joycreator.joybrush.core.chrome.EmptyLayerHint.Does.WARP
            smudge != null && !smudge.paint -> cc.joycreator.joybrush.core.chrome.EmptyLayerHint.Does.SMUDGE
            else -> null
        })
        boardStrokeWork { if (!eraseBlend) engine.reopenRoomRefusal()?.let { throw IllegalStateException(it) }   // ATL-j
            engine.beginStroke(target, argb, opacity, accumulate,
            strokeBlend(p, eraseBlend), tip, grain, smudge, tuft, watercolorOptions, watercolorSeed, liquify = liquify) }
    }

    /** JBO-10: a smudge, warp or eraser on an empty layer changes nothing; say where the paint is, once each time a layer is picked. */
    private fun noteEmptyLayer(target: String, does: cc.joycreator.joybrush.core.chrome.EmptyLayerHint.Does?) {
        if (does == null || emptyLayerTold == target) return
        val others = stackUi.layers.filter { it.visible && it.id != target }.map { it.id }
        onGl {
            val said = cc.joycreator.joybrush.core.chrome.EmptyLayerHint.sentence(does, engine.hasTiles(target), others.any { engine.hasTiles(it) })
            if (said != null) post { emptyLayerTold = target; onNotice?.invoke(said) }
        }
    }
    private var emptyLayerTold: String? = null

    /**
     * A brush's live preview only (owner, 2026-10-27): the strokes the person draws on this canvas, in SCREEN px of it, kept
     * so the preview can lay them again with the brush as the sliders change it. UI thread. Off for the drawing.
     */
    var keepDrawnStrokes = false

    /**
     * A brush's settings preview only: pencil and oil go in an atlas of [PREVIEW_SLOTS], never one sized by the phone's
     * memory, let go whenever the stage leaves the screen ([onPause], [surfaceDestroyed]). Watercolour goes on the wet sheet as in a drawing, a small one ([PREVIEW_SHEET_LONG_CELLS]) laid
     * over THIS view (the small stage), not the screen (11-15: in the atlas a big watercolour's test curve did not fit even at 6 x 4). Set before its
     * first stroke. Off for the drawing.
     */
    var smallMediaPreview = false
        set(v) {
            field = v
            mediaCanvas.slotGrid = if (v) PREVIEW_SLOTS else null
            // Its water sized for its few slots (coarse, one park chunk) and a stroke's start never refused for room (BUI-c).
            mediaCanvas.stagePreview = v
            mediaCanvas.sheetLongCells = if (v) PREVIEW_SHEET_LONG_CELLS else null
        }

    val drawnStrokes = ArrayList<List<PenSample>>()
    private var drawnNow: ArrayList<PenSample>? = null

    private fun feed(ev: MotionEvent) {
        val idx = ev.findPointerIndex(pointerId)
        if (idx < 0) return
        shapeHold.goes(if (shapeHold.shaping) emptyList() else samplesOf(ev, idx) { x, y -> view.screenToDoc(x, y) }, ev.getX(idx), ev.getY(idx))
        if (shapeHold.shaping) return
        if (keepDrawnStrokes) {
            val now = drawnNow ?: ArrayList<PenSample>().also { drawnNow = it }
            samplesOf(ev, idx) { x, y -> x to y }.filterTo(now) { it.isPlaceable && !it.predicted }
        }
        if (mediaStroke) { feedMedia(ev, idx); return }
        // With the symmetry on, every lane has its OWN smoother and the view has none.
        val sm = smoother
        if (sm == null && symmetryLanes.isEmpty()) return
        val released = ArrayList<PenSample>()
        // The pen reports SCREEN px; a stroke is recorded in DOCUMENT px, and the page's own turn
        // is what the lean direction is read against.
        val samples = samplesOf(ev, idx) { x, y -> view.screenToDoc(x, y) }
        // JB-2.12: onto the guides first (position only; pressure and tilt pass through), then the brush's own response.
        val snap = snapper
        for (s in samples) {
            if(!drawing) break
            feedOne(sm, snap?.map(s) ?: s, released)
        }
        if (snap != null && snap.locked && !lockShown) {
            lockShown = true
            onGuideLock?.invoke(true)
        }
        paint(released)
    }

    /** A new stroke gets a new snapper (it remembers one stroke's start and lock); the old one's highlight goes. */
    private fun resetSnapper(fresh: Boolean) {
        val guides = snapTo
        snapper = if (fresh && guides.isNotEmpty()) GuideSnapper(guides, view.zoom) else null
        if (lockShown) {
            lockShown = false
            onGuideLock?.invoke(false)
        }
    }

    private fun finishStroke() {
        if (redrawn == null) {
            if (shapeHold.shaping) { shapeHold.finish(); return }
            shapeHold.forget()
        }
        drawnNow?.let { if (it.size >= 2) drawnStrokes += it }
        drawnNow = null
        if (mediaStroke || mediaErase) {
            // The eraser's last dabs, as for any eraser: every lane's catch-up tail.
            if (mediaErase) {
                if (symmetryLanes.isNotEmpty()) paintLaneDabs(finishLanes())
                else smoother?.let { paint(it.finish()) }
            }
            finishMediaStroke()
            return
        }
        if (symmetryLanes.isNotEmpty()) {
            // Every lane's catch-up tail, and then the ONE endStroke below: the fan-out is one
            // stroke and therefore one undo step.
            paintLaneDabs(finishLanes())
        }
        else if(strokeWatercolour == null) smoother?.let { paint(it.finish()) }
        else paintWatercolourDabs(strokeWatercolour!!.finish())
        resetSnapper(fresh = false)
        if (strokePreset?.engine == ENGINE_FILL) {
            val samples=fillSamples.toList(); val target=strokeLayerId
            val argb=fillArgb; val opacity=fillOpacity; val amount=fillSmoothing; val zoom=fillZoom
            val mode=when {
                strokeErase || strokePreset?.blend == "erase" -> MaskPaintMode.ERASE
                strokePreset?.blend == "behind" -> MaskPaintMode.BEHIND
                else -> MaskPaintMode.FILL
            }
            val serial=fillSerial
            val guide=fillSymmetry; fillSymmetry=null
            // DRG-c: with editable lines on, the fill is kept as a line: its pen's own recording (the same samples, smoothing
            // and zoom the shape below is made from), one record per symmetry copy, in ONE step with the fill's pixels.
            val fillRecord=lineContacts.firstOrNull()?.let { c -> try { c.capture.finish() } catch (e: Exception) { null } }
            val fillBrushes=lineContacts.firstOrNull()?.brushes.orEmpty(); val fillAssets=lineContacts.firstOrNull()?.assets.orEmpty()
            lineContacts=emptyList()
            drawing=false; smoother=null; placer=null; tracker=null
            strokePreset=null; strokeDabber=null; contactColors=null; strokeWatercolour=null; scatterRng=null; strokeErase=false; strokeTuft=null
            boardStrokeWork {
                try {
                    // JBX-22: every copy, one shape
                    val copies=cc.joycreator.joybrush.androidkit.symmetry.SymmetryFill.copies(samples,guide)
                    val shapes=copies.map { FillPenRaster.prepare(it,amount,zoom) }
                    val mask=cc.joycreator.joybrush.androidkit.symmetry.SymmetryFill.join(shapes)
                    if(FillPenRaster.fillsEnough(mask,zoom)) {
                        val ownership=engine.boardDocument?.let { RegionDocumentOps.paintPlans(it,emptyMap())[target] }
                        // An armed Tile board fills the repeat: the shape is folded back into the board rectangle (R50).
                        val tileBoard=engine.tileBoardId?.let { id -> engine.boardDocument?.boards?.firstOrNull { it.id == id } }
                        val shape=if(tileBoard == null) mask else mask.foldInto(tileBoard.rect)
                        mediaCanvas.settleSheet(target)
                        val changes=FillPenRaster.plan(shape,argb,opacity,mode,ownership) { engine.readTile(target,it) }
                        // A tile board never gets here with a line (LineAdmission); copies that overlap stay pixels, since
                        // separate lines would paint their shared pixels twice (the pixel fill paints them once).
                        val overlap=fillRecord != null && FillLine.overlap(shapes)
                        if(overlap) post { onNotice?.invoke("These fill copies overlap, so they were kept as pixels, not editable lines.") }
                        val lines=if(fillRecord == null || tileBoard != null || overlap) emptyList()
                            else FillLine.records(fillRecord,copies) { newLineName("ln") }
                        // A line its brush pictures cannot keep is not worth losing the fill over: it stays pixels.
                        try { engine.setPendingLines(lines,fillBrushes,fillAssets) } catch (e: Exception) { noteBenchError("fill line", e); engine.setPendingLines(emptyList()) }
                        engine.replaceTiles(target,changes,wrappedBoardId=tileBoard?.id,fill=FillRequest(shape,argb,opacity,mode))
                        if(changes.isNotEmpty()) reportHistory() else post { onRefused?.invoke(FillPenRaster.NOTHING_TO_FILL) }
                    } else post { onRefused?.invoke(FillPenRaster.TOO_SMALL) }
                } finally {
                    afterFrameWork.addLast { post { if(fillSerial == serial) onFillPreview?.invoke(null) } }
                }
            }
            fillSamples.clear(); fillPoints.clear()
            flushPaperVisits(); if (redrawn == null) onStrokeEnded?.invoke(); return
        }
        // R9: the lift — a fast one carries on as the bristles leave the paper — and any spatter it throws.
        strokeTuft?.let { t -> paintTuft(t.finish()) }
        val diagnosticResult = finishDiagnosticCapture()
        // The line's records carry the colour the stroke actually began with (as the first dab evaluated it).
        // A symmetry stroke has ONE record per lane: each is the copy's OWN recording, and the engine
        // makes them ONE group, so Select takes the whole set and ONE undo takes them all back.
        val lines = lineContacts.mapNotNull { c -> c.capture.finish()?.let { r -> c.startArgb?.let { r.copy(colorArgb = it) } } }
        // SET-b mirror: copies that cross merged in this one stroke; as separate lines an edit would paint them twice.
        val copiesCross = lines.size >= 2 && laneCrossing?.crossed == true
        laneCrossing = null
        if (copiesCross) onNotice?.invoke(COPIES_CROSS_NOTICE)
        val lineBrushes = lineContacts.firstOrNull()?.brushes.orEmpty()
        val lineAssets = lineContacts.firstOrNull()?.assets.orEmpty()
        lineContacts = emptyList()
        // Unibrush U6: the record the shaped redraw replays (the line's own, else this stroke's shape recording), with what
        // the stroke was drawn with, taken before the stroke's state is let go below.
        // JBX-22: a symmetry stroke is redrawn lane by lane, each copy from its own recording in its own frame.
        val shapeRecord = if (!shapeAtLift) null
            else if (symmetryLanes.isNotEmpty()) cc.joycreator.joybrush.androidkit.symmetry.SymmetryLiftShape.lanes(lines.ifEmpty {
                laneShapeCaptures.mapNotNull { c -> c.finish()?.let { r -> strokeBegin?.let { r.copy(colorArgb = it.argb) } ?: r } } }, symmetryLanes)
            else cc.joycreator.joybrush.androidkit.symmetry.SymmetryLiftShape.single(lines.singleOrNull() ?: shapeCapture?.finish()?.let { r -> strokeBegin?.let { r.copy(colorArgb = it.argb) } ?: r })
        val shapePreset = strokePreset; val shapeTips = strokeTips; val begin = strokeBegin
        shapeCapture = null; laneShapeCaptures = emptyList(); shapeAtLift = false; strokeBegin = null
        drawing = false
        smoother = null; placer = null; tracker = null
        strokePreset = null; strokeDabber = null; strokeTips = null; contactColors = null; strokeWatercolour = null; scatterRng = null; strokeErase = false; strokeTuft = null
        symmetryLanes = emptyList(); symmetryPending = emptyList()
        boardStrokeWork {
            var keptLines = if (copiesCross) emptyList() else lines
            if (shapeRecord != null && shapePreset != null && begin != null) {
                val shaped = shapeRecord.shaped(shapePreset, shapeTips?.sampled, shapeTips?.dual)
                if (shaped != null && shaped.dabs.isNotEmpty()) {
                    // The plain stroke goes and the shaped one takes its place in the same step: one undo, never two.
                    fun redraw(r: cc.joycreator.joybrush.core.vector.InkReplay.Replayed, fail: Boolean) {
                        engine.cancelStroke()
                        check(!fail) { "bench: shaped redraw refused" }
                        val first = r.dabs.first()
                        val tip = first.tipShape(begin.tip.copy(hardness = r.strokeHardness, sampled = first.sampled, dual = first.dual))
                        engine.beginStroke(begin.target, begin.argb, r.strokeOpacity, begin.accumulate, begin.blend, tip,
                            r.strokeGrain, null, null, null, 0L)
                        engine.addDabs(r.dabs)
                    }
                    try { redraw(shaped, benchFailLiftRedraw) }
                    catch (e: Exception) {
                        // Letting go of the plain stroke is not undone by a failure: it is drawn back from its recording, as
                        // pixels (a line would redraw shaped and differ). Only a second failure loses it, and that says so.
                        noteBenchError("lift redraw", e)
                        redraw(shapeRecord.plain(shapePreset, shapeTips?.sampled, shapeTips?.dual) ?: throw e, false)
                        keptLines = emptyList()
                        post { onRefused?.invoke("This stroke's ends could not be shaped; it is kept as drawn.") }
                    }
                } else {
                    // Too long to shape within its allowances: kept as drawn, as pixels (a line would redraw shaped and differ).
                    keptLines = emptyList()
                    post { onRefused?.invoke("This stroke was too long to shape its ends; it is kept as drawn.") }
                }
            }
            engine.setPendingLines(keptLines, lineBrushes, lineAssets); engine.endStroke(); reportHistory()
        }
        flushPaperVisits()
        if (redrawn == null) onStrokeEnded?.invoke()
        diagnosticResult?.let { (observer, result) -> observer(result) }
    }

    private fun cancelStroke() {
        if (redrawn == null) {
            // The hand's stroke is in the history already: its shape stays with it.
            if (shapeHold.shaping) { shapeHold.finish(); return }
            shapeHold.forget()
        }
        drawnNow = null
        diagnosticContact?.capture?.cancel()
        diagnosticContact = null
        for (c in lineContacts) c.capture.cancel()
        lineContacts = emptyList(); laneCrossing = null
        shapeCapture?.cancel(); shapeCapture = null; shapeAtLift = false; strokeBegin = null
        for (c in laneShapeCaptures) c.cancel()
        laneShapeCaptures = emptyList(); fillSymmetry = null
        // A media stroke given up (a second finger, a cancelled gesture) goes back to before it, as a plain stroke does: no step,
        // redo kept, and its water gone with it. It used to stay as a step: the owner's finger daubs, 2026-10-21, which a
        // two-finger-tap undo could not reach (each tap's first finger made and removed a daub of its own).
        if (mediaStroke || mediaErase) { cancelMediaStroke(); return }
        resetSnapper(fresh = false)
        fillSerial++; fillSamples.clear(); fillPoints.clear(); onFillPreview?.invoke(null)
        drawing = false
        smoother = null; placer = null; tracker = null
        strokePreset = null; strokeDabber = null; strokeTips = null; contactColors = null; strokeWatercolour = null; scatterRng = null; strokeErase = false; strokeTuft = null
        // Every lane is dropped: a cancelled stroke draws nothing more of itself.
        for (lane in symmetryLanes) lane.cancel()
        symmetryLanes = emptyList(); symmetryPending = emptyList()
        onGl { engine.cancelStroke() }
        flushPaperVisits()
        if (redrawn == null) onStrokeEnded?.invoke()
    }

    private fun paint(points: List<PenSample>) {
        // The symmetry's lanes own the stroke: their dabs are the stroke's dabs, and they are
        // gathered per lane (each lane released its OWN points) rather than from [points].
        if (symmetryLanes.isNotEmpty()) { paintLanes(); return }
        if (points.isEmpty()) return
        strokeWatercolour?.let { wc ->
            val dabs=points.flatMap { wc.add(it) }
            paintWatercolourDabs(dabs)
            return
        }
        if (strokePreset?.engine == ENGINE_FILL && !mediaErase) {
            fillPoints.addPoints(points.map { Pt(it.x.toDouble(),it.y.toDouble()) })
            onFillPreview?.invoke(FillPenPreviewState(fillPoints.snapshot(),fillArgb,fillOpacity))
            return
        }
        strokeTuft?.let { t -> paintTuft(t.add(points)); return }
        val placed = placer?.add(points) ?: return
        if (placed.isEmpty()) return
        if (mediaErase) {
            val target = strokeLayerId
            if (!mediaBegun) {
                mediaBegun = true
                val first = placed[0]
                onGl { mediaCanvas.beginErase(target, first.x.toDouble(), first.y.toDouble(), SystemClock.uptimeMillis())?.let { why -> post { onRefused?.invoke(why) } } }
            }
            onGl { mediaCanvas.addErase(placed) }
            return
        }
        val p = strokePreset
        val expanded = if (p == null) placed else scattered(p, placed)
        val dabs = if (strokeOnMask) expanded.map { dab ->
            dab.color?.let { dab.copy(color = it.toMaskGray()) } ?: dab
        } else expanded
        if (!glBegan) beginStrokeNow(dabs.firstOrNull())
        boardStrokeWork { engine.addDabs(dabs) }
    }

    /**
     * The lanes' dabs, gathered and handed over as ONE list.
     *
     * Every lane's dabs are CONCATENATED and go into ONE `addDabs`, so the whole fan-out is ONE
     * engine stroke and therefore ONE undo step: the copies crossing the line merge into one
     * stroke instead of darkening it twice.
     */
    private fun paintLanes() {
        val dabs = ArrayList<Dab>()
        for (i in symmetryLanes.indices) {
            val pending = symmetryPending[i]
            if (pending.isEmpty()) continue
            val laid = symmetryLanes[i].dabs(pending)
            laneCrossing?.add(i, laid)
            dabs.addAll(laid)
            pending.clear()
        }
        paintLaneDabs(dabs)
    }

    /** ONE `addDabs` for the whole fan-out, or the media canvas's own erase when that is the sink. */
    private fun paintLaneDabs(dabs: List<Dab>) {
        if (dabs.isEmpty()) return
        if (mediaErase) {
            val target = strokeLayerId
            if (!mediaBegun) {
                mediaBegun = true
                val first = dabs[0]
                onGl { mediaCanvas.beginErase(target, first.x.toDouble(), first.y.toDouble(), SystemClock.uptimeMillis())?.let { why -> post { onRefused?.invoke(why) } } }
            }
            onGl { mediaCanvas.addErase(dabs) }
            return
        }
        // A dual or picture tip's mask rides on its dabs and the stroke binds it at its start (P029: Unibrush Dry under
        // symmetry was refused on the Note 9, "Dual stamps need the matching prepared frozen mask"). Other brushes begin as before.
        if (!glBegan) beginStrokeNow(dabs.firstOrNull()?.takeIf { it.dual != null || it.sampled != null })
        boardStrokeWork { engine.addDabs(dabs) }
    }

    /**
     * Every lane's catch-up tail, as ONE list of dabs.
     *
     * A lane that is never finished LOSES its last dabs: the smoother holds them back until
     * nothing that arrives later can change them, and the tail only comes out at the end.
     */
    private fun finishLanes(): List<Dab> {
        val tail = ArrayList<Dab>()
        for ((i, lane) in symmetryLanes.withIndex()) lane.finish().also { laneCrossing?.add(i, it); tail.addAll(it) }
        return tail
    }

    private fun paintWatercolourDabs(dabs: List<Dab>) {
        if(dabs.isEmpty()) return
        if(!glBegan) beginStrokeNow()
        boardStrokeWork { engine.addDabs(dabs) }
        if(strokeWatercolour?.capped == true) onRefused?.invoke("Watercolor stroke reached its dab budget; lift the pen and continue")
    }

    /**
     * Lays [strokes] with the brush in hand, as if drawn, and makes them ONE undo step (R9: the tuning sheet's "Test"). The
     * samples are SCREEN px of this view; they are put on the page where they appear. Ignored while a stroke is drawn.
     */
    fun drawStrokes(strokes: List<List<PenSample>>, colours: List<Int?> = emptyList()) {
        if (strokes.isEmpty() || penIsDown()) return
        var mark = 0
        onGl { mark = engine.undo.undoDepth }
        val inHand = colorArgb
        for ((index, samples) in strokes.withIndex()) {
            // A stroke of its own colour (the preview's crossing stroke): the brush's colour is read as the stroke starts.
            colorArgb = colours.getOrNull(index) ?: inHand
            // Automated previews keep the same dabs while controls change. Freehand starts
            // still use the clock; a new test stroke can have its own random pattern.
            val seeds = preset?.takeIf { it.engine == ENGINE_WATERCOLOUR }?.watercolour?.sampleSeeds
            val previewSeed = seeds?.getOrNull(index) ?: seeds?.firstOrNull()?.plus(index.toLong())
            startStroke(eraser = false, watercolourPreviewSeed = previewSeed)
            // A pencil, watercolour or oil stroke goes to the media engine as the pen's would (the brush settings preview).
            if (mediaStroke) {
                feedMediaSamples(samples.map { s -> val (dx, dy) = view.screenToDoc(s.x, s.y); s.copy(x = dx, y = dy) })
                finishStroke()
                continue
            }
            // With the symmetry on, the lanes have their own smoothers and the view has none.
            val sm = smoother
            if (sm == null && symmetryLanes.isEmpty()) continue
            val released = ArrayList<PenSample>()
            for (s in samples) {
                val (dx, dy) = view.screenToDoc(s.x, s.y)
                feedOne(sm, s.copy(x = dx, y = dy), released)
            }
            paint(released)
            finishStroke()
        }
        colorArgb = inHand
        onGl { engine.settleWatercolourFade(); engine.undo.mergeNewest(engine.undo.undoDepth - mark); reportHistory() }
    }

    /** Called on the UI thread once the GL surface exists and strokes can be laid (and again after a context loss). */
    var onReady: (() -> Unit)? = null

    /** True once [onReady] has fired: before that, a stroke queued for the GL thread would find no engine. */
    @Volatile var surfaceReady = false
        private set

    /**
     * A brush's live preview (owner, 2026-09-30): empties this canvas WITHOUT an undo step and lays [strokes] afresh. For a
     * small canvas used as a preview, never for the person's drawing. Does nothing before [onReady] or mid-stroke.
     */
    fun replaceWithStrokes(strokes: List<List<PenSample>>, colours: List<Int?> = emptyList(), checker: Boolean = false,
                           ground: cc.joycreator.joybrush.androidkit.preview.UnderpaintPatterns.Pattern? = null) {
        if (!surfaceReady || drawing) return
        // One fresh layer, and the brush on it (JB-2.04: strokes go to the active layer, so it must be the one re-added).
        val fresh = LayerStack.single(FIRST_LAYER, FIRST_LAYER_NAME)
        stackUi = fresh; usedLayerIds.clear()
        activeLayer = FIRST_LAYER
        // [ground] (a brush settings stage, owner 11-16 and 11-18): a pattern over everything this view shows, in the layer
        // itself, where a smudge or an eraser reads and changes it, counted from the view's top left. [checker]: the fine
        // grey checkerboard the owner picked (UnderpaintPatterns.STAGE).
        val pattern = ground ?: if (checker) cc.joycreator.joybrush.androidkit.preview.UnderpaintPatterns.STAGE else null
        val groundTiles = if (pattern == null) null else {
            val (ax, ay) = view.screenToDoc(0f, 0f)
            val (bx, by) = view.screenToDoc(width.toFloat(), height.toFloat())
            val x0 = kotlin.math.floor(minOf(ax, bx)).toInt(); val y0 = kotlin.math.floor(minOf(ay, by)).toInt()
            val x1 = kotlin.math.ceil(maxOf(ax, bx)).toInt(); val y1 = kotlin.math.ceil(maxOf(ay, by)).toInt()
            HashMap<Long, ByteArray>().also {
                cc.joycreator.joybrush.androidkit.preview.UnderpaintPatterns.paint(pattern, it, x0, y0, x1, y1,
                    resources.displayMetrics.density / view.zoom)
            }
        }
        onGl {
            engine.resetDocument()
            engine.setStack(fresh)
            groundTiles?.forEach { (key, bytes) -> engine.writeTile(FIRST_LAYER, key, bytes) }
        }
        drawStrokes(strokes, colours)
    }

    /**
     * One pen sample into the stroke: through the brush's response curves (how it hears the pen), then the smoother. A
     * pen that pressed or turned WITHOUT moving releases nothing from the smoother, so a tuft brush is told directly
     * ([TuftStroke.dwell]): pressing grows the blot, and turning the pen swings the belly round its point.
     */
    private fun feedOne(sm: cc.joycreator.joybrush.core.input.StrokeStabilizer?, raw: PenSample, released: MutableList<PenSample>) {
        // Feed supplies post-guide coordinates; capture before response and smoothing alter them.
        if (raw.isPlaceable && !raw.predicted) diagnosticContact?.let { contact ->
            if (contact.sampleCount >= 32768) refuseDiagnosticCapture("Diagnostic capture reached its 32768 raw sample budget")
            else { contact.capture.add(raw); contact.sampleCount++ }
        }
        // The symmetry's lanes: every lane has its OWN smoother, so every lane releases its OWN
        // points, and those points are the COPY's - not the original's. The transform is applied
        // to the sample, once, inside the lane, and the lane records THAT sample: the recording is
        // the copy's own, so a later replay of it draws the copy that was painted.
        if (symmetryLanes.isNotEmpty()) {
            for (i in symmetryLanes.indices) {
                val contact = lineContacts.getOrNull(i)
                symmetryPending[i].addAll(symmetryLanes[i].feed(raw, contact?.capture ?: laneShapeCaptures.getOrNull(i)))
                if (contact != null) contact.samples++
            }
            return
        }
        if (raw.isPlaceable && !raw.predicted) lineContacts.firstOrNull()?.let { it.capture.add(raw); it.samples++ }
        if (raw.isPlaceable && !raw.predicted) shapeCapture?.add(raw)
        // The watercolor dabber owns the POC's pressure/tilt/path filters. Never smooth or curve it twice.
        if(strokeWatercolour != null) { if(raw.isPlaceable && !raw.predicted) released.add(raw); return }
        if (strokePreset?.engine == ENGINE_FILL && !mediaErase) {
            if(!raw.isPlaceable || raw.predicted) return
            fillSamples.lastOrNull()?.let { previous ->
                fillPath+=kotlin.math.hypot(raw.x.toDouble()-previous.x,raw.y.toDouble()-previous.y)*fillZoom
            }
            if(fillSamples.size >= 32768 || !fillPath.isFinite() || fillPath > 32768.0) {
                cancelStroke(); onRefused?.invoke("Fill stroke is too long; draw a smaller shape"); return
            }
            fillSamples.add(raw)
            sm?.let { released.addAll(it.add(raw)) }; return
        }
        val smoother = sm ?: return
        val s = strokePreset?.response?.apply(raw) ?: raw
        val before = released.size
        released.addAll(smoother.add(s))
        val t = strokeTuft
        if (t != null && released.size == before && !s.predicted) {
            paint(released)
            released.clear()
            paintTuft(t.dwell(s))
        }
    }

    /**
     * What the pen reads right now, for the brush settings' pen dot (owner, 2026-09-30): pressure 0..1, tilt in radians
     * from upright, and the direction it leans on the SCREEN (radians, 0 = up, as Android's AXIS_ORIENTATION). Hovering
     * reports pressure 0. UI thread.
     */
    var onPenReading: ((pressure: Float, tilt: Float, orientation: Float) -> Unit)? = null

    private fun reportPen(ev: MotionEvent) {
        val l = onPenReading ?: return
        if (!isPenAt(ev, 0)) return
        val hovering = ev.actionMasked == MotionEvent.ACTION_HOVER_MOVE || ev.actionMasked == MotionEvent.ACTION_HOVER_ENTER
        val up = ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_HOVER_EXIT
        l(if (hovering || up) 0f else ev.getPressure(0), ev.getAxisValue(MotionEvent.AXIS_TILT, 0),
            ev.getAxisValue(MotionEvent.AXIS_ORIENTATION, 0))
    }

    /** R9: a tuft stroke's footprints to the GL thread, beginning the stroke there with the first of them. */
    private fun paintTuft(stamps: List<cc.joycreator.joybrush.core.paint.TuftStamp>) {
        if (stamps.isEmpty()) return
        if (!glBegan) beginStrokeNow()
        boardStrokeWork { engine.addTuftStamps(stamps) }
    }

    /**
     * The file's own scatter, over the dabs the placer has just built. [Scatter] asks once per input
     * dab, and every draw a scatter makes is in the same order whatever the batches were, so
     * feeding it batch by batch gives the same leaves as feeding it the whole stroke at once.
     */
    private fun scattered(p: BrushPreset, placed: List<Dab>): List<Dab> {
        val rng = scatterRng ?: return placed
        return Scatter.expand(placed, p.scatter, rng) { dab -> dabInputsOf(dab) }
    }

    /**
     * What [Scatter] gets to ask about one dab: its pressure and its tilt. A [Dab] does not carry
     * speed or distance, so those are NaN — which the curves read as "not available" and skip,
     * leaving a scatter curve on speed to contribute its base rather than a number invented here.
     * The tilt is NaN for a finger, and read the same way.
     */
    private fun dabInputsOf(dab: Dab) = DabInputs(
        pressure = dab.pressure,
        tilt = dab.tilt,
        speedPxPerS = Float.NaN,
        direction = Float.NaN,
        lean = Float.NaN,
        distancePx = Float.NaN,
        random = Float.NaN,
        strokeRandom = Float.NaN,
        barrel = Float.NaN,
    )

    // ── save and open (JB-0.08b) ─────────────────────────────────────────────

    /**
     * The whole canvas as a [JbContents], ready for `JbArchive.write`.
     *
     * The GL thread reads the tiles — a GPU texture cannot be read from any other thread — and
     * [onReady] arrives on the UI thread, so the caller may hand the result to a background writer
     * without touching the GL context again.
     *
     * It is one canvas board with static paint layers. The layer's id is the engine's own, because that is where
     * the tiles live and where the next stroke will be laid down. Anything that cannot be written is
     * refused with a [JbArchiveException] on [onSnapshotFailed] — never skipped.
     */
    fun snapshot(onReady: (JbContents) -> Unit) = snapshot(onReady, { why -> onSnapshotFailed?.invoke(why) })

    /**
     * Failure belongs to this request, including a late response after a caller's timeout.
     *
     * [keepWet]: watercolour still wet on the wet sheet is saved as it stands and STAYS wet on the screen (the autosave
     * while the person paints: a wash that takes minutes to dry must not be set by a save 30 s after the stroke). Without
     * it the wash dries where it lies and goes into its layer first (leaving the screen, opening another drawing).
     */
    fun snapshot(onReady: (JbContents) -> Unit, onFailure: (String) -> Unit, keepWet: Boolean = false) =
        snapshotOf(0, { onReady(it.contents) }, onFailure, keepWet)

    /**
     * The drawing's PICTURE alone, for an export (a PNG, a board, a hand-off to Studio): every picture tile as [snapshot]
     * gives it, and none of the pencil, watercolour and oil state under it, which an export never reads. On a full page
     * that state is 128 MB read back from the graphics chip and held in memory beside the picture for nothing (second
     * review E4; the handoff of 2026-11-17, item 4). The document it comes with lists no paint state, so it is NOT a
     * drawing to save: never hand it to a save or a copy.
     */
    fun snapshotPicture(onReady: (JbContents) -> Unit, onFailure: (String) -> Unit, keepWet: Boolean = false) =
        snapshotOf(3, { onReady(it.contents) }, onFailure, keepWet)

    /**
     * [snapshot] for the save that rewrites only what changed (JBX-36): a tile whose content is what it was when this
     * canvas last read it for such a save is NOT read back; it comes as its length and checksum
     * ([cc.joycreator.joybrush.androidkit.io.SparseContents]), for [JbArchive.saveCarrying] to take from the file.
     * Whether a tile changed is asked of the tile itself ([GlPaintEngine.tilePrints]), not of any record of writes.
     * Everything is read when that cannot be asked, when the drawing holds editable lines, and the first time.
     */
    fun snapshotSparse(onReady: (cc.joycreator.joybrush.androidkit.io.SparseContents) -> Unit, onFailure: (String) -> Unit, keepWet: Boolean = false,
                       readAll: Boolean = false, mayStream: Boolean = true) =
        snapshotOf(if (readAll) 2 else 1, onReady, onFailure, keepWet, mayStream)

    /** [sparse]: 0 a plain readback; 1 only the tiles that changed; 2 every tile, with its fingerprint (after [JbArchiveNeedsBytes]); 3 the picture alone ([snapshotPicture]). */
    private fun snapshotOf(sparse: Int, onReady: (cc.joycreator.joybrush.androidkit.io.SparseContents) -> Unit, onFailure: (String) -> Unit, keepWet: Boolean,
                           mayStream: Boolean = true) {
        // The view no longer draws (paused, its surface gone, or the screen closing): no frame will run this request. The picture
        // read when the screen left answers it ([keepPausePicture]); a closing screen without one says so at once
        // instead of leaving the save to its watchdog.
        if (closing || viewPaused || surfaceGone) {
            val kept = synchronized(pauseLock) { pausePicture }
            // The picture kept at a pause is a whole drawing; an export wants it without its paint state, as asked.
            if (kept != null) {
                val given = if (sparse == 3) kept.copy(mediaTiles = emptyMap(), doc = kept.doc.copy(layers = kept.doc.layers.map { l ->
                    l.copy(cels = l.cels.map { it.copy(floatTiles = emptyList()) }) })) else kept
                mainThread.post { onReady(cc.joycreator.joybrush.androidkit.io.SparseContents(given)) }; return
            }
            if (closing) { mainThread.post { onFailure("the screen closed before the drawing could be read") }; return }
        }
        val w = viewW
        val h = viewH
        val epoch = graphicsEpoch
        // Answers go to the main thread itself, not through the view: a view taken off its window never runs what was
        // posted to it, and a save's picture read just before the screen closed was dropped that way.
        onGl(allowLost = true) {
            val made: cc.joycreator.joybrush.androidkit.io.SparseContents? = try {
                if (contentLost || epoch != graphicsEpoch) throw JbArchiveException("the graphics restarted; wait for drawing recovery")
                // Watercolour still on the wet sheet is not in any tile yet. The save holds what the screen shows either
                // way (WET_SHEET_20261110.md rule 9): stamped into stand-in tiles for the readback alone, or really set.
                // A wash stamped into its tiles for this readback alone is gone from them right after: such a tile's
                // fingerprint would be remembered for bytes the tile no longer holds only until the next save asks, which
                // is harmless (it reads as changed), and its fingerprint in the file is that of what was saved.
                settleWetForSave(keepWet)
                mediaCanvas.withSheetStamped { noteOwedRead(); readContentsSparse(w, h, sparse, mayStream) }
            } catch (e: OutOfMemoryError) {
                mainThread.post { onFailure("there is not enough memory to save this drawing; your previous save is kept") }
                null
            } catch (e: Exception) {
                mainThread.post { onFailure(e.message ?: e.javaClass.simpleName) }
                null
            }
            if (made != null) {
                val contents = made
                mainThread.post { onReady(contents) }
            }
        }
    }

    // ── A picture for the saves that start after this view stopped drawing (JBX-37, 2026-11-15) ──
    //
    // A save reads the drawing in a frame. A view that is paused, or whose screen is closing, draws no more frames: a save
    // that starts then (it waited behind another save being written, or Android built the screen again while the
    // graphics were busy) got no answer, failed after its watchdog, and the marks since the save before it were not in
    // the file. So the host asks for the picture while frames still run, and it answers those saves.
    private val mainThread = android.os.Handler(android.os.Looper.getMainLooper())
    private val pauseLock = Any()
    private var pausePicture: JbContents? = null
    private var pauseAsk = 0
    @Volatile private var pausePictureOwed: java.util.concurrent.CountDownLatch? = null
    @Volatile private var viewPaused = false
    @Volatile private var surfaceGone = false
    @Volatile private var closing = false

    /**
     * Reads the drawing now, as the autosave reads it (the wash stays wet), and keeps it for [snapshot] requests made
     * once this view no longer draws. UI thread; does not wait. Dropped when the view resumes ([onResume]) or the host
     * says no save needs it ([dropPausePicture]): it is as large as a save.
     */
    fun keepPausePicture() {
        if (closing || viewPaused || pausePictureOwed != null) return
        val done = java.util.concurrent.CountDownLatch(1)
        val ask = synchronized(pauseLock) { pausePictureOwed = done; pauseAsk }
        val w = viewW
        val h = viewH
        val epoch = graphicsEpoch
        onGl(allowLost = true) {
            try {
                if (!contentLost && epoch == graphicsEpoch) {
                    settleWetForSave(keepWet = true)
                    val made = mediaCanvas.withSheetStamped { noteOwedRead(); readContents(w, h) }
                    synchronized(pauseLock) { if (ask == pauseAsk) pausePicture = made }
                }
            } catch (e: OutOfMemoryError) {
                android.util.Log.w("JoyBrushSave", "no room to keep the picture for a later save")
            } catch (e: Exception) {
                android.util.Log.w("JoyBrushSave", "the picture for a later save could not be read: ${e.message}")
            } finally { done.countDown() }
        }
    }

    /** No save is waiting for the kept picture any more (or the person is back and it is out of date). */
    fun dropPausePicture() {
        synchronized(pauseLock) { pauseAsk++; pausePicture = null; pausePictureOwed = null }
    }

    /** Waits, at most [timeoutMs], for the GL work already asked for to run. UI thread. False when it did not. */
    private fun awaitQueuedGl(timeoutMs: Long): Boolean {
        if (viewPaused || surfaceGone) return false
        val done = java.util.concurrent.CountDownLatch(1)
        onGl(allowLost = true) { done.countDown() }
        return try { done.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { false }
    }

    /**
     * The screen is closing for good. Lets the reads already asked for (a save's, the kept picture's) finish while the
     * graphics still exist, for at most [timeoutMs] on the UI thread; after it, [snapshot] answers from the kept picture
     * or refuses at once.
     */
    fun settleForClosing(timeoutMs: Long = 3000L) {
        if (closing) return
        awaitQueuedGl(timeoutMs)
        closing = true
    }

    override fun onPause() {
        // A settings preview's atlas goes while the frames still run (it is made again by the next stroke there).
        if (smallMediaPreview && !viewPaused && !surfaceGone) { onGl { mediaCanvas.releaseAtlas() }; awaitQueuedGl(1500L) }
        // A kept picture still being read must be read before the frames stop.
        if (pausePictureOwed?.count == 1L) awaitQueuedGl(1500L)
        viewPaused = true
        super.onPause()
    }

    /** The context stands but does nothing ([GlPaintEngine.graphicsAnswers]); renewed, then restored from the last save. */
    @Volatile private var graphicsSilent = false

    private fun refuseIfGraphicsGone() {
        if (engine.graphicsAnswers()) return
        graphicsWentAway()
        throw JbArchiveException("the graphics chip stopped answering; your previous save is kept")
    }

    private fun graphicsWentAway() {
        if (graphicsSilent) return
        graphicsSilent = true
        contentLost = true
        android.util.Log.e("JoyBrushSave", "the graphics chip stopped answering: nothing read from it is saved")
        post { if (!viewPaused && !surfaceGone && !closing) renewGraphics() }
    }

    /** A new graphics context: the one road that already restores the drawing ([onGraphicsLost]). */
    private fun renewGraphics() {
        if (!graphicsSilent) return
        graphicsSilent = false
        val keep = preserveEGLContextOnPause
        preserveEGLContextOnPause = false
        super.onPause()
        super.onResume()
        preserveEGLContextOnPause = keep
    }

    override fun onResume() {
        viewPaused = false
        dropPausePicture()
        super.onResume()
        renewGraphics()
    }

    override fun surfaceCreated(holder: android.view.SurfaceHolder) { surfaceGone = false; super.surfaceCreated(holder) }
    override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
        // The window stopped and its surface goes NOW, on the UI thread, in the same breath as the pause (seen on the
        // Note 9 when Android built the screen again: pause, stop, surface destroyed within 15 ms). A save asked for in
        // that pause has its read queued and no frame has run it yet; after this no frame will. So the frames already
        // owed run first, while there is still a surface to make the graphics current on.
        // A settings preview's atlas is let go in the same breath: the stage is leaving the screen (settings closed, app paused).
        if (smallMediaPreview && !viewPaused) onGl { mediaCanvas.releaseAtlas() }
        awaitQueuedGl(3000L)
        surfaceGone = true
        super.surfaceDestroyed(holder)
    }

    /**
     * Puts [contents] on the canvas, replacing what is there, then calls [onDone] on the UI thread.
     *
     * REFUSES — by throwing [JbArchiveException] HERE, on the caller's thread, BEFORE any GL work is
     * queued, so a refused file leaves the drawing that was on screen exactly as it was. What is
     * refused is any file this engine cannot show in full: ink, an animated layer, a layer with several
     * cels, several boards, a board that is not a canvas, or a tile that is not a tile.
     * Several PAINT layers are shown in full (JB-2.04). Opening the half that can be shown and dropping
     * the rest is the one thing this must never do.
     */
    fun load(opened: JbContents, onDone: () -> Unit) = load(opened, null, onDone)

    /**
     * As [load]; [onFailed] hears, in place of [onDone], when a tile that passed every check could not be read from the
     * file again while the drawing was being put on the canvas (its tiles are read one at a time: JbArchive
     * .openDeferringMedia). The canvas is then an empty drawing, never part of one, and the caller must not save it over
     * the file that failed. Without [onFailed], [onDone] is called on the empty drawing.
     */
    fun load(opened: JbContents, onFailed: ((String) -> Unit)?, onDone: () -> Unit) {
        lineEditEpoch = DRAWINGS.incrementAndGet()   // edits handed in before this are about the old drawing (H10)
        frozenBrushes.clear()
        // A drawing that still carries the once-shared id gets its own now; the next save writes it (audit 2026-10-18).
        val contents = if (opened.doc.id == LEGACY_SHARED_DOC_ID) opened.copy(doc = opened.doc.copy(id = newDocumentId())) else opened
        freshDocId = contents.doc.id
        val doc = withoutLineDeclarations(contents.doc)
        val retained = validatedLoadMetadata(contents).let { it.copy(doc = withoutLineDeclarations(it.doc)) }

        val states = doc.layers.map { LayerState(it.id, it.name, it.opacity, it.visible, it.blend, it.mask != null, it.clip, it.locked, it.text) }
        val active = doc.activeLayerId?.takeIf { id -> doc.layers.any { it.id == id } } ?: doc.layers.last().id
        val stack = LayerStack(states, active)
        // Each tile's address and how to get its bytes: a tile still in the file is read in the GL task, one at a time.
        val wanted = ArrayList<Pair<Triple<String,String,Long>, () -> ByteArray>>(contents.tiles.size)
        // Editable lines (NATIVE_LINES_V1): where a cel keeps a look, the screen shows the look and the tile file is the
        // base under its lines; no line is replayed to open.
        // v1.2 H13: a tile under items (a look, or a slab stack) is a base, never the picture; a stack with no look is
        // composed from its base and slabs by the engine.
        val linePlan = LineOpenPlan.of(contents)
        for (key in contents.looks.keys) wanted.add(Triple(key.first, key.second, tileKeyOf(key.third)) to { contents.looks.getValue(key) })
        val lineRecords = linePlan.records.mapKeys { (k, _) -> LinePlane(k.first, k.second) }
        val lineBases = cc.joycreator.joybrush.androidkit.io.Refiled<Pair<LinePlane, Long>>().also { r ->
            for (at in linePlan.bases.keys) r.takeFrom(LinePlane(at.first, at.second) to tileKeyOf(at.third), linePlan.bases, at) }
        val lineSlabs = LinkedHashMap<LinePlane, MutableMap<Long, Pair<String, cc.joycreator.joybrush.androidkit.io.Refiled<Long>>>>()
        for (k in linePlan.slabs.keys) {
            val op = linePlan.slabOp(k)
            val bySeq = lineSlabs.getOrPut(LinePlane(k.layerId, k.celId)) { LinkedHashMap() }
            bySeq.getOrPut(k.seq) { op to cc.joycreator.joybrush.androidkit.io.Refiled<Long>() }.second.takeFrom(tileKeyOf(k.key), contents.slabs, k)
        }
        val lineCompose = linePlan.composeKeys.groupBy({ LinePlane(it.first, it.second) }, { tileKeyOf(it.third) }).mapValues { it.value.toSet() }
        // Fingerprints of the tiles as they go on from the file ([loadedPrints]): only for a drawing of plain tiles and
        // paint (editable lines re-file tiles on the way in and out, and such a drawing is saved whole anyway).
        val printing = contents.strokes.values.all { it.isEmpty() } && contents.looks.isEmpty() && contents.slabs.isEmpty()
        class Loaded(val name: Any, val id: Any, val ask: GlPaintEngine.TileAsk, var size: Int, var blank: Boolean)
        val loaded = ArrayList<Loaded>()
        // A picture tile's size and blankness are filled in when its bytes are read, in the GL task: the tile may still
        // be in the file (JbArchive.openDeferringMedia), and reading it here would inflate the whole drawing.
        val loadedAt = HashMap<Int, Loaded>()   // index in [wanted] to its entry
        for (at in contents.tiles.keys) {
            if (at in linePlan.itemTiles) continue
            // The key is (layer, cel, "tx_ty").
            // A mask's tiles go to the mask's store (JB-2.23); every other tile to its layer.
            val layer = doc.layers.first { it.id == at.first }
            val mask = layer.mask?.id == at.second
            val store = if (mask) maskStoreId(layer.id) else layer.id
            val key = tileKeyOf(at.third)
            if (printing) Loaded(at, Triple(layer.id, at.second, key),
                if (mask) GlPaintEngine.TileAsk.store(store, key) else GlPaintEngine.TileAsk.cel(layer.id, at.second, key),
                0, false).also { loaded.add(it); loadedAt[wanted.size] = it }
            wanted.add(Triple(store, at.second, key) to { contents.tiles.getValue(at) })
        }
        val resolved = PaperState.resolve(doc.paper,PaperResources.catalogue)
        val name = doc.name
        val board = doc.boards[0].rect

        // The UI's own picture of the stack changes now, so nothing drawn after this lands on a layer the file does not have.
        paperRevision++
        pendingPaperVisits.clear()
        stackUi = stack; usedLayerIds.clear()
        activeLayer = active
        editingMask = false
        // ATLAS-SOLID item 2, the load split: the tiles go on in a chain of short graphics tasks ([LoadSteps]), not one
        // task that grew with the drawing; each finished task tells the host the load is moving ([onLoadProgress]), so its
        // watchdogs wait on progress. The screen shows the paper until the last task (a half-put-back drawing is never
        // drawn: [loadingSteps]). A load begun later ends this chain where it is ([loadGeneration]).
        val generation = ++loadGeneration
        onGl(allowLost = true) {
            if (generation != loadGeneration) { cc.joycreator.joybrush.androidkit.io.DeferredMedia.release(contents); return@onGl }
            // The previous drawing's realistic paint (its media window and any moving water) is discarded first, never
            // flushed into the new drawing's layers (audit 2026-10-18 P1: a wet wash could paint into the next drawing).
            if (contentLost) mediaCanvas.forget() else mediaCanvas.release()
            seenTiles.clear(); loadedPrints = null
            // resetDocument() empties EVERY layer; the file's stack is put back whole, then its pixels.
            engine.resetDocument()
            engine.setStack(stack)
            engine.setBoardDocument(doc)
            loadingSteps = true
            val units = ArrayList<() -> Unit>(wanted.size + contents.mediaTiles.size / 4 + 1)
            // A PICTURE tile that cannot be read again (the disk failed since it was checked) ends the load: a drawing
            // with a hole in it must never be shown, let alone saved. The canvas becomes an empty drawing and the caller
            // is told ([onFailed]); the file is untouched.
            for ((index, want) in wanted.withIndex()) units.add {
                val (address, read) = want
                val rgba = read()
                loadedAt[index]?.let { it.size = rgba.size; it.blank = Tiles.isBlank(rgba) }
                if(address.first.endsWith(MASK_SUFFIX))engine.writeTile(address.first,address.third,rgba)
                else engine.writeCelTile(address.first,address.second,address.third,rgba)
            }
            // Media payloads (DocModel v8, v9): their stores and grounds, beside the look the tiles already put back, which
            // they agree with.
            // One tile's stores at a time: the contents may hold them on disk (JbArchive.openDeferringMedia), so opening
            // holds a tile and not the drawing. A tile whose state cannot be read again (the disk failed since it was
            // checked) keeps its picture and gets no paint state at all, never half of it: the look is its ground.
            var unread = 0
            for ((_, stores) in contents.mediaTiles.keys.groupBy { Triple(it.layerId, it.celId, it.key) }) units.add unit@{
                val bytes = try { stores.map { k -> k to contents.mediaTiles.getValue(k) } } catch (e: JbArchiveException) {
                    if (unread++ == 0) android.util.Log.w("JoyBrushCanvas", "paint state could not be read again; those tiles open as their picture", e)
                    return@unit
                }
                for ((k, b) in bytes) {
                    val key = tileKeyOf(k.key)
                    engine.writeMediaTile(k.layerId, k.store, key, b, k.celId)
                    if (printing) loaded.add(Loaded(k, MediaTileKey(k.layerId, k.celId, key.toString(), k.store),
                        GlPaintEngine.TileAsk.media(k.layerId, k.store, key, engine.mediaPlaneOfCel(k.layerId, k.celId)), b.size, Tiles.isBlank(b)))
                }
            }
            val began = SystemClock.elapsedRealtime()
            val chain = arrayOfNulls<LoadSteps>(1)
            chain[0] = LoadSteps(units, LoadSteps.BUDGET_NANOS,
                schedule = { task -> onGl(allowLost = true) { task() } },
                alive = { (generation == loadGeneration).also { if (!it) cc.joycreator.joybrush.androidkit.io.DeferredMedia.release(contents) } },
                onProgress = { _, _ -> post { onLoadProgress?.invoke() } },
                onFailed = { e ->
                    // Whatever ends the load (a failed upload, the graphics going), the file is let go: a retry opens its own.
                    // And whatever ended it, the part that went on goes: the canvas is empty and the person hears why. (A failure
                    // that was not the file's used to leave half a drawing on the canvas, in silence, for a save to find.)
                    cc.joycreator.joybrush.androidkit.io.DeferredMedia.release(contents)
                    loadingSteps = false
                    cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("a drawing could not be opened: " +
                        if (e is JbArchiveException) "a picture tile could not be read again" else "it could not be put on the canvas", e)
                    noteBenchError("open", e)
                    engine.resetDocument()
                    val why = when (e) {
                        is JbArchiveException -> "This drawing could not be read from the phone's storage just now. Your saved drawing was kept."
                        is cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException ->
                            "There is not enough graphics memory to open this drawing just now. Your saved drawing was kept. Close other apps and open it again."
                        else -> "This drawing could not be put on the canvas just now. Your saved drawing was kept."
                    }
                    // Another drawing asked for meanwhile (a restore after lost graphics too) has the canvas now.
                    post { if (generation == loadGeneration) loadEmptyAfterFailure(why, onFailed, onDone) }
                },
                relieve = { e -> (e is cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException).also { if (it) giveSpareTexturesBack("while a drawing opened") } },
                onFinish = finish@{
                    cc.joycreator.joybrush.androidkit.io.DeferredMedia.release(contents)
                    loadingSteps = false
                    android.util.Log.i("JoyBrushCanvas", "drawing put on the canvas: ${units.size} parts in ${chain[0]?.tasks} graphics tasks, " +
                        "${SystemClock.elapsedRealtime() - began} ms")
            if (unread > 0) {
                // Paint that became a flat picture after every check had passed is said, not only logged.
                val n = unread
                cc.joycreator.joybrush.androidkit.diag.TileIncidents.e("$n tiles opened as their picture: their paint state could not be read again", Throwable())
                noteBenchError("open", JbArchiveException("$n tiles opened without their paint state"))
                post { onNotice?.invoke("Part of this drawing's paint could not be read back, so it opened as a flat picture there. Nothing else was lost.") }
            }
            // Each tile's fingerprint NOW, straight after its bytes went on and before anything redraws it: that is the
            // fingerprint of the file's bytes. A tile still wearing it at the first save is the file's tile, and is not
            // read back (snapshotSparse); the host ties the fingerprints to the file ([takeLoadedPrints], JbArchive.memoOf).
            if (printing && unread == 0 && loaded.isNotEmpty()) {
                val got = try { engine.tilePrints(loaded.map { it.ask }) } catch (e: RuntimeException) { null }
                if (got != null && got.none { it == null }) {
                    val tiles = HashMap<Triple<String, String, String>, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>()
                    val media = HashMap<MediaTileKey, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>()
                    for ((i, l) in loaded.withIndex()) {
                        val print = got[i]!!
                        seenTiles[l.id] = SeenTile(print, l.size, l.blank)
                        @Suppress("UNCHECKED_CAST")
                        if (l.name is MediaTileKey) media[l.name] = print else tiles[l.name as Triple<String, String, String>] = print
                    }
                    loadedPrints = cc.joycreator.joybrush.androidkit.io.SparseContents(JbContents(doc, emptyMap(), emptyMap()), tilePrints = tiles, mediaPrints = media)
                }
            }
            engine.agreeAllPayloads()
            engine.loadLines(lineRecords, lineBases, contents.brushes, lineSlabs, lineCompose, contents.brushAssets)
            post { postDelayed({ pumpMediaPrewarm() }, 400) }
            retainedContents = retained
            contentLost = false
            paper = resolved
            documentPaperState = doc.paper
            engine.setDocumentPaper(doc.paper)
            paperWarnings = PaperState.problems(doc.paper,PaperResources.catalogue) + engine.paperWarnings
            paperWarnings.forEach { android.util.Log.w("JoyBrushPaper",it) }
            reportHistory()
            post { onPaperChanged?.invoke(doc.paper); onDone() }
                })
            chain[0]!!.start()
        }
        pageBoardId = doc.boards[0].id
        pageX = board.x
        pageY = board.y
        pageW = board.w
        pageH = board.h
        documentName = name
    }

    /** Loads begun; a load's chain of tasks stops when this moves past its own ([LoadSteps.alive]). UI thread writes, GL thread reads. */
    @Volatile private var loadGeneration = 0
    /** GL thread: a load is between its first and last task; frames show the paper, not a half-put-back drawing. */
    private var loadingSteps = false
    /** UI thread: a load finished another of its graphics tasks and is still going (the host's watchdogs wait on this). */
    var onLoadProgress: (() -> Unit)? = null

    /**
     * Why this file cannot be shown in full, in the person's words — or null, which means EVERY
     * check passed and not just the ones that happened to run.
     */
    private fun refusalFor(contents: JbContents): String? {
        val doc = contents.doc
        if (contents.strokes.values.any { lines -> lines.any { it.capturedPhysicalSource != null } }) {
            return "this drawing has exact-copy lines in it, and this screen cannot show them yet"
        }
        LineOpenPlan.refusal(contents)?.let { return it }
        // Editable lines (NATIVE_LINES_V1): what the drawing lists and what it carries must agree exactly; a drawing
        // half-written in either direction is refused before anything on screen changes.
        val declaredLooks = doc.layers.flatMap { l -> DocOps.storedCels(l).flatMap { c -> c.looks.map { Triple(l.id, c.id, it) } } }.toSet()
        if (declaredLooks != contents.looks.keys) return "this drawing's saved line pictures do not match what it lists"
        if (contents.looks.keys.any { cc.joycreator.joybrush.androidkit.io.DeferredMedia.sizeIn(contents.looks, it) != TILE_BYTES }) return "a saved line picture in this drawing has the wrong size"
        val declaredLines = doc.layers.flatMap { l -> DocOps.storedCels(l).filter { it.strokesFile != null }.map { l.id to it.id } }.toSet()
        if (declaredLines != contents.strokes.filterValues { it.isNotEmpty() }.keys) return "this drawing's editable lines do not match what it lists"
        if (doc.brushes.toSet() != contents.brushes.keys) return "this drawing's kept brushes do not match what it lists"
        if (contents.strokes.values.any { lines -> lines.any { it.brushId !in contents.brushes } })
            return "a line in this drawing names a brush the drawing does not keep"
        // Unibrush U4: every kept brush that draws from pictures has all of them, or its lines could not be redrawn.
        try { cc.joycreator.joybrush.androidkit.io.FrozenBrushAssets.prepare(contents.brushes, contents.brushAssets, retainEntries = false) }
        catch (e: Exception) { return "this drawing's brush pictures are incomplete: ${e.message}" }
        if (doc.layers.isEmpty()) return "this drawing has no layers"
        // DOC-1h: a document board's page is drawn by the host (BoardUnderlays), so the canvas opens it like a canvas board.
        if(doc.boards.any{it.kind !in listOf(BoardKind.CANVAS,BoardKind.ANIMATION,BoardKind.SPRITE,BoardKind.DOCUMENT)})
            return "This renderer does not show puppet or character boards yet"
        for (layer in doc.layers) {
            if (layer.id.endsWith(MASK_SUFFIX)) {
                return "layer \"${layer.name}\" uses a reserved mask identifier; this screen cannot open it safely"
            }
            if (!layer.kind.hasPixels) {
                return "layer \"${layer.name}\" is ${layer.kind}, and this screen only paints pixels"
            }
            if(layer.animatedIn!=null)return "Whole-layer animation is an obsolete test format"
            if(layer.regions.isEmpty() && layer.cels.size!=1)return "A layer has no shared paint address"
        }
        for (key in contents.tiles.keys) {
            val owner = doc.layers.firstOrNull { it.id == key.first }
            // JB-2.23: a tile of the layer's own cel, or of its mask.
            val stored = owner?.let { DocOps.storedCels(it) }?.firstOrNull { it.id == key.second }
            if (owner == null || stored == null) {
                return "a tile is in cel \"${key.second}\" of layer \"${key.first}\", which this drawing does not have"
            }
            val listed = stored.tiles
            if (key.third !in listed) {
                return "the drawing lists tile \"${key.third}\", and this file does not have it"
            }
            // The length as it was read and checked; a tile still in its file is not read again for this.
            val length = cc.joycreator.joybrush.androidkit.io.DeferredMedia.sizeIn(contents.tiles, key)
            if (length != TILE_BYTES) {
                return "tile \"${key.third}\" is $length bytes, and a paint tile is $TILE_BYTES"
            }
        }
        for (layer in doc.layers) for (cel in DocOps.storedCels(layer)) {
            for (tile in cel.tiles) {
                if (Triple(layer.id, cel.id, tile) !in contents.tiles) {
                    return "the drawing lists tile \"$tile\", and this file does not have it"
                }
            }
        }
        return null
    }

    /** Check a proposed Open before preservation starts, without changing the current drawing. */
    fun checkContents(contents: JbContents) {
        validatedLoadMetadata(contents)
    }

    /** Prepare every format/payload refusal on the caller thread, before UI or GL replacement. */
    private fun validatedLoadMetadata(contents: JbContents): JbContents {
        refusalFor(contents)?.let { throw JbArchiveException(it) }
        return try {
            CanvasSnapshot.metadataOf(contents)
        } catch (error: IllegalArgumentException) {
            throw JbArchiveException(error.message ?: "This drawing cannot be retained safely")
        }
    }

    /**
     * Editable lines into a board snapshot (NATIVE_LINES_V1, Codex's v11 layout): a tile some line crosses is saved as
     * its look (what the screen shows) with its base as the tile file under it; the records go to the cel's strokes and
     * the frozen brushes with the drawing. GL thread.
     */
    private fun withLines(c: JbContents): JbContents {
        val save = engine.lineSave(context.cacheDir.takeIf { benchSpillAboveBytes >= 0 }, benchSpillAboveBytes)
        if (save.records.isEmpty()) return c
        fun name(key: Long) = DocOps.key(Tiles.tx(key), Tiles.ty(key))
        // Editable lines v1 + v1.2 (H13: pixel slabs): the engine's items, as the document's names; the mapping is pure.
        val planes = save.records.mapNotNull { (plane, records) ->
            val cel = plane.celId ?: return@mapNotNull null
            PlaneItems(plane.layerId, cel, records,
                crossed = save.crossed[plane].orEmpty().mapTo(LinkedHashSet(), ::name),
                bases = cc.joycreator.joybrush.androidkit.io.Refiled<String>().also { r ->
                    for (k in save.crossed[plane].orEmpty()) if (plane to k in save.bases) r.takeFrom(name(k), save.bases, plane to k) },
                slabs = save.slabs[plane].orEmpty().mapValues { (_, s) -> SlabBytes(s.first,
                    cc.joycreator.joybrush.androidkit.io.Refiled<String>().also { r -> for (k in s.second.keys) r.takeFrom(name(k), s.second, k) }) })
        }
        return LineSaveMapping.apply(c, planes, save.brushes, save.assets)
    }

    /**
     * The document as the engine holds it after an open: a cel that kept looks lists them among its tiles (the screen
     * shows them there), and no cel names line storage and the drawing names no frozen brushes. Those live in the
     * engine's NativeLines, and [withLines] declares them again on every save.
     */
    private fun withoutLineDeclarations(doc: JbDocument): JbDocument {
        if (doc.brushes.isEmpty() && doc.layers.none { l -> l.cels.any { it.strokesFile != null || it.looks.isNotEmpty() || it.slabs.isNotEmpty() } }) return doc
        return doc.copy(brushes = emptyList(), layers = doc.layers.map { l ->
            l.copy(cels = l.cels.map { c -> c.copy(tiles = (c.tiles + c.looks).distinct().sorted(), looks = emptyList(), strokesFile = null,
                slabs = emptyList()) })
        })
    }

    /** The GL-thread half of [snapshot]: every layer, every tile, read back, under one document. */
    private fun readContents(w: Int, h: Int): JbContents = readContentsSparse(w, h, 0).contents

    /** What this canvas remembers of a tile it read for a save that rewrites only what changed: see [snapshotSparse]. GL thread. */
    private class SeenTile(val print: cc.joycreator.joybrush.core.paint.TileFingerprint.Print, val size: Int, val blank: Boolean)
    private val seenTiles = HashMap<Any, SeenTile>()

    /**
     * The fingerprints of the tiles the last [load] put on from its file, until taken (its `tilePrints` and `mediaPrints`;
     * the rest of the object is empty). Null when there are none: a drawing with editable lines, a phone that cannot
     * fingerprint, a tile that could not be read. GL thread writes, the host takes it after `onDone`.
     */
    @Volatile private var loadedPrints: cc.joycreator.joybrush.androidkit.io.SparseContents? = null
    fun takeLoadedPrints(): cc.joycreator.joybrush.androidkit.io.SparseContents? = loadedPrints.also { loadedPrints = null }

    /** Bench: how the last [snapshotSparse] went: tiles asked, tiles read back, ms spent on the fingerprints. */
    @Volatile var lastSparseReport: String = ""
        private set

    /**
     * Bench: every tile of the drawing fingerprinted on the graphics chip AND read back and fingerprinted on the CPU with
     * the same arithmetic ([cc.joycreator.joybrush.core.paint.TileFingerprint]). They must agree tile for tile: that is
     * the chip reading every texel of every tile. Answers one line.
     */
    fun benchFingerprintCheck(ready: (String) -> Unit) {
        onGl {
            val line = try {
                val doc = engine.boardDocument ?: throw IllegalStateException("no board document")
                val asks = ArrayList<GlPaintEngine.TileAsk>(); val reads = ArrayList<() -> ByteArray?>(); val halves = ArrayList<Boolean>()
                for (layer in doc.layers) for (cel in layer.cels) {
                    for (key in engine.celTileKeys(layer.id, cel.id)) {
                        asks.add(GlPaintEngine.TileAsk.cel(layer.id, cel.id, key)); reads.add { engine.readCelTile(layer.id, cel.id, key) }; halves.add(false)
                    }
                    val plane = engine.mediaPlaneOfCel(layer.id, cel.id)
                    for (store in MediaStores.PAYLOAD) for (key in engine.mediaTileKeys(layer.id, store, plane)) {
                        asks.add(GlPaintEngine.TileAsk.media(layer.id, store, key, plane)); reads.add { engine.readMediaTile(layer.id, store, key, plane) }
                        halves.add(store != MediaStores.GROUND)
                    }
                }
                val t0 = android.os.SystemClock.elapsedRealtime()
                val prints = engine.tilePrints(asks)
                val t1 = android.os.SystemClock.elapsedRealtime()
                if (prints == null) "fingerprints are NOT AVAILABLE on this phone" else {
                    var pictures = 0; var stores = 0; var wrongPictures = 0; var wrongStores = 0; var same = 0
                    val distinct = HashSet<String>(); val distinctBytes = HashSet<Long>()
                    for (i in asks.indices) {
                        val bytes = reads[i]() ?: continue
                        val cpu = if (halves[i]) cc.joycreator.joybrush.core.paint.TileFingerprint.ofHalves(bytes) else cc.joycreator.joybrush.core.paint.TileFingerprint.ofBytes(bytes)
                        if (halves[i]) { stores++; if (cpu != prints[i]) wrongStores++ } else { pictures++; if (cpu != prints[i]) wrongPictures++ }
                        distinct.add(prints[i].toString()); distinctBytes.add(JbArchive.sumOf(bytes))
                    }
                    val t2 = android.os.SystemClock.elapsedRealtime()
                    "chip against CPU: $wrongPictures of $pictures picture tiles and $wrongStores of $stores paint store tiles DIFFER; " +
                        "${distinct.size} different fingerprints for ${distinctBytes.size} different tiles; chip ${t1 - t0} ms for ${asks.size} tiles, reading them back ${t2 - t1} ms"
                }
            } catch (e: Throwable) { "fingerprint check failed: $e" }
            mainThread.post { ready(line) }
        }
    }

    /** Bench: forget what the canvas remembers of its tiles (the next [snapshotSparse] reads everything). */
    fun benchForgetSeenTiles() = onGl { seenTiles.clear() }

    // ── JBX-36 S2: the changed-tiles autosave, streamed ──
    private val streamZeros = HashMap<Int, ByteArray>()
    private val streamMarks = HashMap<Int, ByteArray>()
    /** A tile of [n] bytes that is all zero (blank), and one that is not: what the snapshot is given for a frozen tile. */
    private fun zeroStandIn(n: Int) = streamZeros.getOrPut(n) { ByteArray(n) }
    private fun markStandIn(n: Int) = streamMarks.getOrPut(n) { ByteArray(n).also { it[0] = 1 } }
    private val blankPicturePrint by lazy { cc.joycreator.joybrush.core.paint.TileFingerprint.ofBytes(ByteArray(TILE_BYTES)) }
    private val blankStorePrints = HashMap<Int, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>()
    private fun blankStorePrint(n: Int) = blankStorePrints.getOrPut(n) { cc.joycreator.joybrush.core.paint.TileFingerprint.ofHalves(ByteArray(n)) }

    /** ATL-j: how many bytes of tiles a whole read keeps in memory before spilling the rest to a file (bench: set by `savespill`; negative = never spill). */
    @Volatile var benchSpillAboveBytes: Long = 64L shl 20

    /** Bench: the batch size of a streamed save (about this many bytes of tiles read back per GL task). */
    @Volatile var streamBatchBytes: Long = 16L shl 20

    private fun readContentsSparse(w: Int, h: Int, sparse: Int, mayStream: Boolean = true): cc.joycreator.joybrush.androidkit.io.SparseContents {
        if (engine.hasJointPaintPublication) throw JbArchiveException(
            "This recorded drawing needs its physical-source save connection; your previous save is kept")
        val readBegan = android.os.SystemClock.elapsedRealtime()
        // Before the lost-tile repair: on a silent chip every tile reads as lost and would be "repaired" blank into the file.
        refuseIfGraphicsGone()
        val lost = engine.repairLostTiles()
        val repairMs = android.os.SystemClock.elapsedRealtime() - readBegan
        if (lost > 0) post { onTilesLost?.invoke(lost); requestRender() }
        // Pen-up already released UI drawing state; the cosmetic fade must finish before
        // capturing metadata or enumerating keys, otherwise newly painted tiles are absent.
        if(engine.settleWatercolourFade()) reportHistory()
        engine.boardDocument?.let { doc ->
            val current=syncBoardLayers(doc)
            engine.setBoardDocument(current)
            // More paint than a save can carry in good time: the newest stays paint in the file, the rest its picture.
            val keepPaint=engine.mediaTilesToSave(savePaintBudgetBytes)
            val mediaKeys={layer: String,cel: String->if(sparse == 3) emptyMap() else { val p=engine.mediaPlaneOfCel(layer,cel); MediaStores.PAYLOAD.associateWith{store->
                engine.mediaTileKeys(layer,store,p).let{keys->if(keepPaint==null)keys else keys.filter{Triple(layer,p,it) in keepPaint}}} }}
            val keys={layer: String,cel: String->
                val mask=current.layers.first{it.id==layer}.mask
                if(mask?.id==cel)engine.tileKeys(maskStoreId(layer)) else engine.celTileKeys(layer,cel)
            }
            // Only what changed is read back (snapshotSparse): each tile is asked for a fingerprint of what it holds now.
            // Editable lines re-file tiles as looks and slabs on the way out (withLines): such a drawing is read whole.
            val prints=HashMap<Any,cc.joycreator.joybrush.core.paint.TileFingerprint.Print>()
            var printMs=0L
            if((sparse == 1 || sparse == 2) && !engine.hasLineItems()) {
                val began=android.os.SystemClock.elapsedRealtime()
                val ids=ArrayList<Any>(); val asks=ArrayList<GlPaintEngine.TileAsk>()
                for(layer in current.layers) {
                    for(cel in layer.cels) {
                        for(key in keys(layer.id,cel.id)) { ids.add(Triple(layer.id,cel.id,key)); asks.add(GlPaintEngine.TileAsk.cel(layer.id,cel.id,key)) }
                        val plane=engine.mediaPlaneOfCel(layer.id,cel.id)
                        for((store,storeKeys) in mediaKeys(layer.id,cel.id)) for(key in storeKeys) {
                            ids.add(MediaTileKey(layer.id,cel.id,key.toString(),store)); asks.add(GlPaintEngine.TileAsk.media(layer.id,store,key,plane))
                        }
                    }
                    layer.mask?.let { mask -> for(key in keys(layer.id,mask.id)) { ids.add(Triple(layer.id,mask.id,key)); asks.add(GlPaintEngine.TileAsk.store(maskStoreId(layer.id),key)) } }
                }
                val got=try { engine.tilePrints(asks) } catch(e: RuntimeException) { android.util.Log.w("JoyBrushSave","tile fingerprints failed: ${e.message}"); null }
                if(got!=null) for(i in ids.indices) got[i]?.let { prints[ids[i]]=it }
                seenTiles.keys.retainAll(prints.keys)
                printMs=android.os.SystemClock.elapsedRealtime()-began
            }
            // JBX-36 S2: the changed-tiles autosave, with the switch on, copies the tiles it must read on the graphics chip
            // and reads the copies back a batch at a time while the save writes them; blank or not is told by the tile's
            // fingerprint (a blank tile's is the fingerprint of zeros), so the document is settled here without the bytes.
            val stream=mayStream && sparse == 1 && cc.joycreator.joybrush.androidkit.io.ArchiveCarrying.streamTiles && prints.isNotEmpty()
            val freezeAsks=ArrayList<GlPaintEngine.TileAsk>()
            val freezeKeys=ArrayList<Any>()
            var frozenCount=0
            fun name(key: Long)=DocOps.key(Tiles.tx(key),Tiles.ty(key))
            var readBack=0
            fun note(id: Any,bytes: ByteArray?): ByteArray? {
                readBack++
                val print=prints[id]
                if(bytes!=null && print!=null) seenTiles[id]=SeenTile(print,bytes.size,Tiles.isBlank(bytes))
                return bytes
            }
            fun known(id: Any): BoardSnapshot.Seen? {
                if(sparse != 1) return null
                val print=prints[id] ?: return null
                val was=seenTiles[id] ?: return null
                return if(was.print==print) BoardSnapshot.Seen(was.blank,cc.joycreator.joybrush.androidkit.io.Unread(was.size,print)) else null
            }
            /** A tile the streamed save will freeze: its stand-in now, its bytes later. Null print: read now, as before. */
            fun frozen(id: Any,final: Any,size: Int,blank: cc.joycreator.joybrush.core.paint.TileFingerprint.Print,alwaysListed: Boolean,
                       ask: ()->GlPaintEngine.TileAsk,readNow: ()->ByteArray?): ByteArray? {
                val print=prints[id] ?: return note(id,readNow())
                val isBlank=print==blank
                seenTiles[id]=SeenTile(print,size,isBlank)
                if(isBlank && !alwaysListed) return zeroStandIn(size)
                freezeAsks.add(ask()); freezeKeys.add(final); frozenCount++
                return if(isBlank) zeroStandIn(size) else markStandIn(size)
            }
            val made=BoardSnapshot.captureSparse(current,
                mediaKeys=mediaKeys,
                mediaRead={layer,cel,store,key->
                    val plane=engine.mediaPlaneOfCel(layer,cel)
                    val id=MediaTileKey(layer,cel,key.toString(),store)
                    if(!stream) note(id,engine.readMediaTile(layer,store,key,plane)) else {
                        val n=MediaStores.tileBytes(cc.joycreator.joybrush.core.doc.TILE_SIZE,store)
                        frozen(id,MediaTileKey(layer,cel,name(key),store),n,if(store==MediaStores.GROUND) blankPicturePrint else blankStorePrint(n),false,
                            { GlPaintEngine.TileAsk.media(layer,store,key,plane) }) { engine.readMediaTile(layer,store,key,plane) }
                    }
                },
                keys=keys, read={layer,cel,key->
                    val mask=current.layers.first{it.id==layer}.mask
                    val isMask=mask?.id==cel
                    val id=Triple(layer,cel,key)
                    if(!stream) note(id,if(isMask)engine.readTile(maskStoreId(layer),key) else engine.readCelTile(layer,cel,key))
                    // A mask tile is listed blank or not (a zero mask hides its area), so it is always frozen.
                    else frozen(id,Triple(layer,cel,name(key)),TILE_BYTES,blankPicturePrint,isMask,
                        { if(isMask) GlPaintEngine.TileAsk.store(maskStoreId(layer),key) else GlPaintEngine.TileAsk.cel(layer,cel,key) }) {
                        if(isMask)engine.readTile(maskStoreId(layer),key) else engine.readCelTile(layer,cel,key) }
                },paper=documentPaperState,
                seen={layer,cel,key->known(Triple(layer,cel,key))},
                mediaSeen={layer,cel,store,key->known(MediaTileKey(layer,cel,key.toString(),store))},
                print={layer,cel,key->prints[Triple(layer,cel,key)]},
                mediaPrint={layer,cel,store,key->prints[MediaTileKey(layer,cel,key.toString(),store)]},
                // ATL-j: every read that holds bytes spills: Save a copy, Open, export and the picture kept at a pause ran a
                // 40-layer drawing out of memory. The working save's writer takes each tile once; the others may come back.
                spillDir=if(!stream && benchSpillAboveBytes >= 0) context.cacheDir else null, spillAboveBytes=benchSpillAboveBytes,
                reusable=sparse != 1 && sparse != 2)
            refuseIfGraphicsGone()   // it can go silent part way through a read
            if(stream && freezeAsks.isNotEmpty()) {
                val freezeBegan=android.os.SystemClock.elapsedRealtime()
                // No graphics memory for the copies: read the old way, in this same task.
                val ice=engine.freezeTiles(freezeAsks) ?: return readContentsSparse(w,h,sparse,mayStream=false)
                val index=HashMap<Any,Int>(freezeKeys.size*2).apply { freezeKeys.forEachIndexed { i,k -> put(k,i) } }
                val held=HashMap<Any,ByteArray>()
                val sizes=HashMap<Any,Int>(freezeKeys.size*2)
                for((k,v) in made.contents.tiles) if(k in index) sizes[k]=v.size else held[k]=v
                for((k,v) in made.contents.mediaTiles) if(k in index) sizes[k]=v.size else held[k]=v
                val order=ArrayList<Any>(made.contents.tiles.size+made.contents.mediaTiles.size)
                order.addAll(made.contents.tiles.keys); order.addAll(made.contents.mediaTiles.keys)
                val source=cc.joycreator.joybrush.androidkit.io.BatchedTileSource(order,sizes,held,streamBatchBytes,
                    post={ work -> onGl(allowLost=true){ work() } },
                    read={ k -> ice.take(index.getValue(k)).also { if (!engine.graphicsAnswers()) { graphicsWentAway(); error("the graphics chip stopped answering") } } },
                    drop={ ice.dropAll() },
                    alive={ !closing && !viewPaused && !surfaceGone })
                lastSparseReport="${prints.size} tiles asked, $readBack read back now, $frozenCount frozen for a streamed save in ${android.os.SystemClock.elapsedRealtime()-freezeBegan} ms, " +
                    "${made.tiles.size+made.mediaTiles.size} taken as they were, fingerprints $printMs ms, the lost-tile check $repairMs ms, " +
                    "${android.os.SystemClock.elapsedRealtime()-readBegan} ms in all on the graphics thread"
                return cc.joycreator.joybrush.androidkit.io.SparseContents(withLines(made.contents.copy(tiles=source.pictures,mediaTiles=source.media)),
                    made.tiles,made.mediaTiles,made.tilePrints,made.mediaPrints,streamed=true)
            }
            if(sparse == 1 || sparse == 2) lastSparseReport="${prints.size} tiles asked, $readBack read back, ${made.tiles.size+made.mediaTiles.size} taken as they were, fingerprints $printMs ms, " +
                "the lost-tile check $repairMs ms, ${android.os.SystemClock.elapsedRealtime()-readBegan} ms in all on the graphics thread"
            return cc.joycreator.joybrush.androidkit.io.SparseContents(withLines(made.contents),made.tiles,made.mediaTiles,made.tilePrints,made.mediaPrints)
        }
        // Read back, not guessed at: the tiles are the drawing, so the archive carries exactly the
        // bytes the engine is holding and nothing has to be rebuilt from stroke records to save.
        val stack = engine.stack(activeLayer)
        // This older path writes paint layers only: a media layer's state must never be dropped by a save.
        stack.layers.firstOrNull { engine.hasMediaState(it.id) }?.let {
            throw JbArchiveException("\"${it.name}\" is a pencil, watercolour or oil layer, and this save path cannot keep it; your previous save is kept")
        }
        val tiles = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        val listed = HashMap<String, List<String>>()
        val maskListed = HashMap<String, List<String>>()
        for (s in stack.layers) {
            val names = ArrayList<String>()
            for (key in engine.tileKeys(s.id)) {
                val bytes = engine.readTile(s.id, key)
                if (bytes == null || bytes.size != TILE_BYTES) {
                    throw JbArchiveException("a tile of layer \"${s.name}\" could not be read back from the GPU")
                }
                // A tile the engine allocated but nothing ever painted is not part of the drawing.
                // Saving one costs ~271 bytes in the archive (it deflates to almost nothing) but a
                // FULL 262144-byte array on every open, because readBounded inflates each entry into
                // its own buffer. That asymmetry is why a two-layer scratch drawing reached 28.5 MB
                // and then raised OutOfMemoryError on a 512 MB heap: tiles accumulated far past the
                // visible page from scribbling while zoomed out, and the untouched ones were kept.
                //
                // Not listing it is the whole fix. The archive already forbids a cel from listing a
                // tile it has no payload for (JbArchive validates both directions), so skipping the
                // name here keeps the file self-consistent rather than inventing an "exists but empty"
                // state the format cannot express.
                if (Tiles.isBlank(bytes)) continue
                val name = DocOps.key(Tiles.tx(key), Tiles.ty(key))
                names.add(name)
                tiles[Triple(s.id, CEL_ID, name)] = bytes
            }
            names.sort()
            listed[s.id] = names
            // JB-2.23: the mask's tiles, under the mask's own cel.
            if (s.hasMask) {
                val maskNames = ArrayList<String>()
                val store = maskStoreId(s.id)
                for (key in engine.tileKeys(store)) {
                    val bytes = engine.readTile(store, key)
                    if (bytes == null || bytes.size != TILE_BYTES) {
                        throw JbArchiveException("a tile of the mask of layer \"${s.name}\" could not be read back from the GPU")
                    }
                    // Kept even when all zero: a mask tile erased to nothing HIDES its area, while a missing one shows
                    // everything (audit 2026-10-18 P1; BoardSnapshot already keeps them).
                    val name = DocOps.key(Tiles.tx(key), Tiles.ty(key))
                    maskNames.add(name)
                    tiles[Triple(s.id, LayerMask.MASK_CEL, name)] = bytes
                }
                maskNames.sort()
                maskListed[s.id] = maskNames
            }
        }

        // The factory makes the board, and a one-layer template every layer is written from. Each layer keeps the
        // engine's own id, because that is where its tiles are; a cel id only has to be unique within its layer.
        val pw = if (pageW > 0) pageW else w
        val ph = if (pageH > 0) pageH else h
        val ids = ArrayDeque(listOf(BOARD_ID, stack.layers[0].id, CEL_ID))
        val base = DocOps.newDocument(freshDocId, documentName, pw, ph) { ids.removeFirst() }
        val template = base.layers[0]
        val templateCel = template.cels[0]
        val docLayers = stack.layers.map { s ->
            template.copy(
                id = s.id,
                name = s.name,
                visible = s.visible,
                opacity = s.opacity,
                blend = s.blend,
                cels = listOf(templateCel.copy(tiles = listed[s.id] ?: emptyList())),
                mask = if (s.hasMask) Cel(LayerMask.MASK_CEL, maskListed[s.id] ?: emptyList()) else null,
                clip = s.clip,
                locked = s.locked,
                text = s.text,
            )
        }
        val doc = base.copy(
            paper = documentPaperState,
            layers = docLayers,
            activeLayerId = stack.activeId,
        )
        return cc.joycreator.joybrush.androidkit.io.SparseContents(CanvasSnapshot.merge(retainedContents, JbContents(doc = doc, tiles = tiles, strokes = emptyMap(), thumbnailPng = null), documentPaperState))
    }

    private fun syncBoardLayers(doc: JbDocument): JbDocument = syncBoardLayersFor(doc, engine.stack(activeLayer))

    val boardDocument: JbDocument? get() = retainedContents?.doc
    /** Physical/content edits invalidate strip pictures; saved frame navigation does not. */
    @Volatile var boardContentRevision: Long = 0L
        private set
    var onBoardsChanged: ((JbDocument)->Unit)? = null
    /** Stop hover/playback before a real stroke freezes its saved content addresses. UI thread. */
    var onBeforeStroke: (() -> Unit)? = null

    /** Materialize initial board metadata once, without making a paint or undo operation. */
    fun ensureBoardDocument(onReady: (JbDocument) -> Unit) {
        onGl {
            try {
                val current = engine.boardDocument ?: readContents(viewW, viewH).doc.also(engine::setBoardDocument)
                val synced = syncBoardLayers(current)
                engine.setBoardDocument(synced)
                retainedContents = JbContents(synced, emptyMap(), emptyMap(), null)
                post { boardsChanged(synced); onReady(synced) }
            } catch (e: Exception) { post { onRefused?.invoke(e.message ?: "The boards could not be opened") } }
        }
    }

    /**
     * DOC-1h: [picture] drawn over board [id]'s rectangle on the paper, under every layer (a document board's page); null
     * takes it away. Uploaded on the GL thread before [uploaded] runs on the UI thread: keep [picture] untouched until then.
     */
    fun setBoardUnderlay(id: String, rect: cc.joycreator.joybrush.core.doc.RectPx?, picture: android.graphics.Bitmap?, uploaded: () -> Unit = {}) {
        onGl {
            try { engine.boardUnderlays.set(id, rect, picture) } finally { post(uploaded) }
        }
    }

    /** DOC-1h: drops every board page but those of [keep] (boards removed or no longer documents). */
    fun retainBoardUnderlays(keep: Set<String>) { val ids = keep.toSet(); onGl { engine.boardUnderlays.retain(ids) } }

    /** DOC-1h: a one-finger drag scrolls this first (a document board), then the page pans (CanvasGestures.FingerScroll). */
    var fingerScroll: CanvasGestures.FingerScroll?
        get() = gestures.fingerScroll
        set(value) { gestures.fingerScroll = value }

    /** DOC-1i: a one-finger tap once a pen has been seen (screen px); the host decides what it does (hidden-UI taps). */
    var onFingerTap: ((Float, Float) -> Unit)?
        get() = gestures.onFingerTap
        set(value) { gestures.onFingerTap = value }

    /** DOC-1i: one finger down and that gesture's end, once a pen has been seen (play-while-held boards). */
    fun onFingerHold(press: ((Float, Float) -> Unit)?, release: (() -> Unit)?) {
        gestures.onFingerPress = press; gestures.onFingerRelease = release
    }

    /** DOC-1h: a saved change to the boards that is not an undo step (a document board's scroll or collapse), as frame choice. */
    fun viewBoards(change: (JbDocument) -> JbDocument) {
        onBeforeHistoryChange?.invoke()
        if (drawing) finishStroke()
        onGl {
            try {
                val current = engine.boardDocument ?: error("The boards are not ready")
                val next = change(syncBoardLayers(current))
                engine.setBoardDocument(next)
                if (next != current) reportHistory(contentChanged = false)
            } catch (e: Exception) { post { onRefused?.invoke(e.message ?: "That board could not be changed") } }
        }
    }

    /** Saved navigation, deliberately absent from Undo. Playback uses [previewBoardFrames] instead. */
    fun selectBoardFrame(boardId: String, frameId: String) {
        onBeforeHistoryChange?.invoke()
        if (drawing) finishStroke()
        onGl {
            try {
                val current = engine.boardDocument ?: error("The boards are not ready")
                val next = RegionDocumentOps.selectFrame(syncBoardLayers(current), boardId, frameId)
                engine.setFramePreviews(emptyMap())
                engine.setBoardDocument(next)
                if (next != current) reportHistory(contentChanged = false)
            } catch (e: Exception) { post { onRefused?.invoke(e.message ?: "That frame could not be selected") } }
        }
    }

    /**
     * Ephemeral display planes. No metadata publication, undo step, or save callback. [tweens] (TWEEN-LIVE): the boards
     * showing an in-between right now, each on its sample's source frame; drawn in the same GL turn as the frames, so a
     * plain frame never flashes between two in-betweens. A tween the replay cannot draw is said once and plays plain.
     */
    fun previewBoardFrames(frames: Map<String, String>,
                           tweens: Map<String, cc.joycreator.joybrush.core.anim.TweenFrameSample> = emptyMap()) {
        val captured = frames.toMap()
        val samples = tweens.toMap()
        onGl {
            if (!engine.strokeInProgress) {
                try {
                    engine.setFramePreviews(captured)
                    val said = engine.setTweenPreviews(samples)
                    if (said.isNotEmpty()) post { said.forEach { onNotice?.invoke(it) } }
                }
                catch (e: Exception) { post { onRefused?.invoke(e.message ?: "That preview could not be shown") } }
            }
        }
    }

    /**
     * TWEEN-LIVE export: the tiles one in-between redraws, drawn on the GL thread by the same replay the screen uses, for
     * the export running on the save thread (which waits here; never call it from the UI or GL thread). Keys are the saved
     * tile names (layer, cel, "tx_ty").
     */
    fun tweenExportTiles(boardId: String, frames: List<cc.joycreator.joybrush.core.doc.Frame>,
                         sample: cc.joycreator.joybrush.core.anim.TweenFrameSample): Map<Triple<String, String, String>, ByteArray?> {
        check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { "Tween export tiles are read off the UI thread" }
        val done = java.util.concurrent.CountDownLatch(1)
        var tiles: Map<Triple<String, String, String>, ByteArray?>? = null
        var failure: Throwable? = null
        onGl {
            try {
                tiles = engine.tweenExportTiles(boardId, frames, sample).entries.associate { (k, v) ->
                    Triple(k.first, k.second, cc.joycreator.joybrush.core.doc.DocOps.key(cc.joycreator.joybrush.core.paint.Tiles.tx(k.third),
                        cc.joycreator.joybrush.core.paint.Tiles.ty(k.third))) to v
                }
            } catch (e: Throwable) { failure = e } finally { done.countDown() }
        }
        if (!done.await(30, java.util.concurrent.TimeUnit.SECONDS)) {
            throw cc.joycreator.joybrush.androidkit.io.JbArchiveException("the tween could not be drawn in time; export it again")
        }
        // A slide the replay cannot draw stays a refusal: the export shows its frame, as playback does (TweenRefusals).
        failure?.let { throw it as? cc.joycreator.joybrush.core.doc.DocException
            ?: cc.joycreator.joybrush.androidkit.io.JbArchiveException(it.message ?: "the tween could not be drawn") }
        return checkNotNull(tiles)
    }

    fun previewClipMove(boardId: String?, rect: cc.joycreator.joybrush.core.doc.RectPx?) {
        onGl {
            if(!engine.strokeInProgress) try { engine.setClipMovePreview(boardId,rect) }
            catch(e:Exception) { post { onRefused?.invoke(e.message ?: "This clip could not be previewed") } }
        }
    }

    /** One serialized metadata/pixel transaction; no board changes while a brush owns its frame plan. */
    fun editBoards(edit: (JbDocument)->cc.joycreator.joybrush.core.doc.RegionChange) {
        onBeforeHistoryChange?.invoke()
        if(drawing)finishStroke()
        onGl {
            try {
                val current=engine.boardDocument ?: readContents(viewW,viewH).doc.also{engine.setBoardDocument(it)}
                val synced=syncBoardLayers(current); engine.setBoardDocument(synced)
                engine.setFramePreviews(emptyMap())
                // The newest realistic paint lives in the media window or the atlas until it is written back: a board
                // edit that moves pixels takes their paint state with it (R2-JB-03) and must read the newest, not the
                // tiles as they were. The wet sheet is not printed for this: BoardChangePaint decides that.
                // Only for an edit that moves, copies or clears pixels: a rename or a lock leaves the atlas where it is,
                // so the next pencil or oil stroke does not pay a reload for it.
                val change = edit(synced)
                if (change.transfers.isNotEmpty() || change.clears.isNotEmpty() || change.copies.isNotEmpty() ||
                    change.drops.isNotEmpty() || change.frameDuplicate != null) mediaCanvas.releaseWindow(printSheet = false)
                // A sentence when editable lines became pixels for this change (v1.2 H4), shown like any other notice.
                // A change that found no graphics memory put everything back: once more with the spare textures and the paint
                // window (written back, so nothing of it is lost) given to the driver.
                val said = try { engine.applyBoardChange(change) } catch (e: cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException) {
                    giveSpareTexturesBack("in a board or frame change")
                    mediaCanvas.releaseWindow(printSheet = false)
                    engine.applyBoardChange(change)
                }
                said?.let { post { onNotice?.invoke(it) } }; reportHistory()
            } catch (e: cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException) {
                noteBenchError("board change", e)
                android.util.Log.w("JoyBrushCanvas", "a board or frame change found no graphics memory", e)
                post { onRefused?.invoke("There was not enough graphics memory for that. Nothing was changed.") }
            } catch(e:Exception) { post{onRefused?.invoke(e.message ?: "That board change could not be applied")} }
        }
    }

    /** `"3_-2"` → the engine's packed tile key. Signed, because the canvas has no edge. */
    private fun tileKeyOf(name: String): Long {
        val parts = name.split('_')
        val tx = if (parts.size == 2) parts[0].toIntOrNull() else null
        val ty = if (parts.size == 2) parts[1].toIntOrNull() else null
        if (tx == null || ty == null) throw JbArchiveException("\"$name\" is not a \"tx_ty\" tile key")
        return Tiles.key(tx, ty)
    }

    /** The paper setting as a document states it: `#RRGGBB`, the paper colour's own format. */
    private fun paperHex(argb: Int): String = String.format(Locale.US, "#%06X", 0xFFFFFF and argb)

    /**
     * A `#RRGGBB` paper colour as this view's ARGB. A malformed one is white rather than a crash:
     * `JbArchive.read` has already refused anything malformed by the time a file arrives here.
     */
    private fun paperArgbOf(hex: String): Int {
        val digits = hex.removePrefix("#")
        val value = if (digits.length == 6) digits.toLongOrNull(16) else null
        if (value == null) return whitePaper
        return (0xFF000000L or value).toInt()
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** A picture of the page was asked for and is not begun yet. */
    @Volatile private var drawDue = true

    /** Also publishes [view] to the GL thread when called on the UI thread (see [viewSnapshot]). */
    override fun requestRender() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            viewSnapshot = floatArrayOf(view.zoom, view.rotation, view.panX, view.panY)
        }
        drawDue = true
        super.requestRender()
    }

    /** Debug replay: start recording on the GL thread, then run [then] on the UI thread. */
    fun startFrameStats(then: () -> Unit) {
        queueEvent { frameStats.start(); post { then() } }
        requestRender()
    }

    /** Debug replay: stop recording, wait for the GPU, collect its timings, and hand the summary to the UI thread. */
    fun finishFrameStats(ready: (cc.joycreator.joybrush.androidkit.bench.FrameStats.Summary) -> Unit) {
        queueEvent {
            frameStats.stop()
            val s = frameStats.snapshot()
            post { ready(s) }
        }
    }

    // ── device matrix probes (debug bench only: bench/MatrixBench) ────────────────────────────────────────────────

    /**
     * What the matrix reads back. [planes]: "visible" is the active layer as the screen shows it; on a layer with animation
     * regions also "shared:<cel>" (the canvas under the boards) and "frame:<cel>" for each frame. Tiles are premultiplied
     * RGBA8, [TILE_BYTES] each, by engine tile key. [idle]: no stroke, media stroke, running water or watercolour fade.
     */
    class BenchState(val planes: Map<String, Map<Long, ByteArray>>, val undoDepth: Int, val canUndo: Boolean,
                     val doc: JbDocument?, val tileBoardId: String?, val idle: Boolean)

    /** Bench only: the shaped redraw at the lift fails after the plain stroke is let go (U6's worst moment). */
    @Volatile var benchFailLiftRedraw = false

    /**
     * Debug bench only (DRG-e GPU fault): a flush, a GL error read and a JoyBrushTiles line at every paint pass of a stroke,
     * its commit and each tile batch of a line edit, so the last line before a GPU death says how far the work got
     * (TileCheckpoints). Never on in a build that is not debuggable.
     */
    var benchTileCheckpoints: Boolean
        get() = engine.tileCheckpoints.on
        set(value) {
            engine.tileCheckpoints.on = value &&
                context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        }

    /** Why the last stroke meant as a line stayed pixels, in the engine's words; the bench reports it. */
    val lastLineRefusal: String? get() = engine.lastLineRefusal

    /** Exceptions the GL thread turned into a refusal sentence, collected only while [benchWatch] is on. */
    val benchErrors = java.util.concurrent.ConcurrentLinkedQueue<String>()
    @Volatile var benchWatch = false
    private fun noteBenchError(where: String, e: Throwable) {
        if (benchWatch && benchErrors.size < 50) benchErrors.add("$where: ${e.javaClass.simpleName}: ${e.message}")
    }

    /**
     * Debug bench only (R2-JB-01): the [n]th layer tile made from now on fails as if the phone had no graphics memory; -1
     * switches it off. Queued like any canvas command, so it takes effect between the commands around it. [was] hears the
     * count it replaced (below zero after a fault was reached). [inARow] of them fail, one after another.
     */
    fun benchFailLayerTile(n: Int, inARow: Int = 1, was: ((Int) -> Unit)? = null) {
        val debug = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        onGl(allowLost = true) {
            val old = engine.benchFailLayerTileIn
            engine.benchFailLayerTileIn = if (debug) n else -1
            engine.benchFailLayerTiles = inARow
            if (was != null) post { was(old) }
        }
    }

    /** Debug bench only (L6): the next stroke commit's first new layer tile fails once; [was] hears whether one was still armed. */
    fun benchFailCommitTile(on: Boolean, was: ((Boolean) -> Unit)? = null) {
        val debug = context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        onGl(allowLost = true) {
            val old = engine.benchFailCommitTile
            engine.benchFailCommitTile = on && debug
            if (was != null) post { was(old) }
        }
    }

    /** Debug bench only: whether the tile under the document point holds realistic-paint state, on the plane that owns that point (the layer's, or the frame's shown there). */
    fun benchPayloadAt(docX: Int, docY: Int, ready: (Boolean) -> Unit) {
        onGl(allowLost = true) {
            val has = try {
                engine.hasPayload(activeLayer, Tiles.key(Math.floorDiv(docX, Tiles.SIZE), Math.floorDiv(docY, Tiles.SIZE)),
                    engine.mediaPlaneAt(activeLayer, docX.toDouble(), docY.toDouble()))
            } catch (e: Exception) { false }
            post { ready(has) }
        }
    }

    /**
     * Before any save reads the drawing (GL thread; SAFE-b, work-loss J6): wet paint owed to the drawing goes in first.
     *  - The last stroke's dabs the old engine's water had not taken in yet are taken in and written into its paint state
     *    ([MediaCanvas.settleOwed], as undo does): read before that, the file showed them but its paint lacked them, and
     *    they vanished once the water ran again after the reopen.
     *  - A watercolour line's fade at the lift is finished: while it runs it counts as an open stroke, and the wet sheet
     *    refuses to print, so a save on leaving within a second of a line read the layer without a wash still on the sheet
     *    (and Open another drawing then threw that sheet away).
     *  - Not [keepWet] (leaving, opening another drawing): the wash is set into its layer. Should the sheet still refuse,
     *    the caller reads through [MediaCanvas.withSheetStamped], so the wash is in the file either way.
     */
    private fun settleWetForSave(keepWet: Boolean) {
        // A water room too tight to take the input in just now refuses (MediaRoomException): the save still goes ahead as it
        // did before this step, with the paint state as it stands; the input stays owed for a later frame. A save never
        // fails for it (seen on the tablet's 62-area room, wetSaveProbe 12-17).
        try { mediaCanvas.settleOwed() }
        catch (e: RuntimeException) { android.util.Log.w("JoyBrushSave", "the last stroke's paint could not be taken in before this save: ${e.message}") }
        if (engine.settleWatercolourFade()) reportHistory()
        if (!keepWet && mediaCanvas.settleSheet()) reportHistory()
    }

    /**
     * Bench only (SAFE-b `wetSaveProbe`): how many save reads found the last stroke's paint state still owed brush input
     * the water had not taken in. Every such read put a file on disk without that stroke's last dabs in its paint.
     */
    @Volatile var benchOwedReads = 0; private set
    private fun noteOwedRead() { if (mediaCanvas.storesOwed) benchOwedReads++ }

    /** Bench only: a wash is on the wet sheet (in no tile yet). */
    val benchSheetHolding: Boolean get() = mediaCanvas.sheetHolding

    /** Reads the active layer back on the GL thread, behind everything already queued (so it is also a fence). */
    fun benchState(readPixels: Boolean = true, ready: (BenchState?, String?) -> Unit) {
        onGl(allowLost = true) {
            var state: BenchState? = null
            var failure: String? = null
            try {
                val layerId = activeLayer
                val doc = engine.boardDocument
                val planes = LinkedHashMap<String, Map<Long, ByteArray>>()
                // Watercolour still wet on the wet sheet is in no tile yet: the pixels are read as a save made now would hold
                // them (the wash stamped into stand-in tiles for the read alone, MediaCanvas.withSheetStamped), which is what
                // the screen shows. Without this the matrix saw every wet-sheet stroke as "changed nothing".
                if (readPixels) mediaCanvas.withSheetStamped {
                    // As drawn: a frame's tiles too (tileKeys lists the shared plane's alone, so every realistic-paint stroke on
                    // an animation board read as "changed nothing": matrix runs of 2026-11-13, oil, pencil and watercolour).
                    planes["visible"] = engine.visibleTileKeys(layerId).associateWith { k -> engine.readTile(layerId, k) ?: ByteArray(TILE_BYTES) }
                    val meta = doc?.layers?.firstOrNull { it.id == layerId }
                    if (meta != null && meta.regions.isNotEmpty()) {
                        fun cel(id: String) = engine.celTileKeys(layerId, id).associateWith { k -> engine.readCelTile(layerId, id, k) ?: ByteArray(TILE_BYTES) }
                        meta.sharedCelId?.let { planes["shared:$it"] = cel(it) }
                        for (r in meta.regions) for (id in r.frameCel.values) planes["frame:$id"] = cel(id)
                    }
                }
                state = BenchState(planes, engine.undo.undoDepth, engine.undo.canUndo, doc, engine.tileBoardId,
                    idle = !mediaCanvas.inStroke && !mediaCanvas.running && !engine.strokeInProgress && !engine.watercolourAnimating)
            } catch (e: Exception) { failure = "${e.javaClass.simpleName}: ${e.message}" }
            post { ready(state, failure) }
        }
    }

    /** After a load that could not read its file: an empty drawing in its place, then the caller is told. */
    private fun loadEmptyAfterFailure(why: String, onFailed: ((String) -> Unit)?, onDone: () -> Unit) {
        val ids = ArrayDeque(listOf(BOARD_ID, FIRST_LAYER, CEL_ID))
        freshDocId = newDocumentId()
        val fresh = DocOps.newDocument(freshDocId, documentName, viewW, viewH) { ids.removeFirst() }.copy(paper = documentPaperState)
        load(JbContents(fresh, emptyMap(), emptyMap(), null)) { if (onFailed != null) onFailed(why) else onDone() }
    }

    /**
     * A brand-new empty drawing on this screen's page, through the same [load] a file open uses: no boards, no history, no
     * media window, nothing armed. The matrix starts every cell from it.
     */
    /** A fresh drawing for a bench, the screen's size or ([pageW] x [pageH]) (SelectPaintBench EVD-o: a photo page). */
    fun benchFreshDrawing(onDone: () -> Unit) = benchFreshDrawing(viewW, viewH, onDone)

    fun benchFreshDrawing(pageW: Int, pageH: Int, onDone: () -> Unit) {
        if (drawing) cancelStroke()
        val ids = ArrayDeque(listOf(BOARD_ID, FIRST_LAYER, CEL_ID))
        freshDocId = newDocumentId()
        val fresh = DocOps.newDocument(freshDocId, documentName, pageW, pageH) { ids.removeFirst() }.copy(paper = documentPaperState)
        onGl(allowLost = true) { mediaCanvas.releaseWindow() }
        load(JbContents(fresh, emptyMap(), emptyMap(), null), onDone)
    }

    /** Merging and flattening keep the picture, for every blend mode; lines under blends, masks and clips (a throwaway engine). */
    fun runMergeLookProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"error\":\"Merge look probe is debug only\"}")
            return
        }
        onGl {
            val report = try { cc.joycreator.joybrush.androidkit.gl.MergeLookProbe.run().toString() }
                catch (e: Throwable) { org.json.JSONObject().put("passed", false).put("error", e.toString()).toString() }
            post { ready(report) }
        }
    }

    /** Lines copied, pasted, changed and painted over on a tiled board (a throwaway engine). */
    fun runTiledLinesProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"error\":\"Tiled lines probe is debug only\"}")
            return
        }
        onGl {
            val report = try { cc.joycreator.joybrush.androidkit.gl.TiledLinesProbe.run().toString() }
                catch (e: Throwable) { org.json.JSONObject().put("passed", false).put("error", e.toString()).toString() }
            post { ready(report) }
        }
    }

    /** Debug adapter arithmetic check on a throwaway engine; it never reads/writes the drawing. */
    fun runAnimationClipsProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"error\":\"Animation clips probe is debug only\"}")
            return
        }
        val directory=java.io.File(context.cacheDir,"animation-clips-proof-${java.util.UUID.randomUUID()}")
        onGl {
            val report=try {
                org.json.JSONObject(cc.joycreator.joybrush.androidkit.gl.AnimationClipsProbe.run(directory))
                    .put("directory",directory.absolutePath).toString()
            } catch(e:Throwable) { org.json.JSONObject().put("passed",false).put("error",e.toString()).toString() }
            post { ready(report) }
        }
    }

    /** Media Atlas v2 B1's device proof (debug bench only): window and atlas media engines through the same frames. */
    /** ATLAS_ROOM P2's device proof (debug only): water run block by block through a small atlas == the window's, bit for bit. */
    fun runMediaAtlasBlockedProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media atlas probe is debug only\"}")
            return
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasBlockedProbe.probe(cc.joycreator.joybrush.androidkit.gl.ShaderLibrary(), engine.mediaPaper())
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** Atlas A2 (debug bench only): [preset]'s strokes in a roomy atlas and in [tight] slots with the park on (MediaAtlasLedgerProbe). */
    fun runMediaAtlasLedgerProbe(preset: BrushPreset, tight: Pair<Int, Int>, parkUnits: Int, ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media atlas ledger probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        val memory = {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem to info.threshold
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasLedgerProbe.probe(paper, listOf(preset), memory, tight, parkUnits)
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** Lost tiles (debug bench only): a tile loses its memory, the save's repair blanks it, its neighbour is untouched (LostTileProbe). */
    fun runLostTileProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Lost tile probe is debug only\"}")
            return
        }
        onGl {
            val report = try { cc.joycreator.joybrush.androidkit.gl.LostTileProbe.probe() }
                catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** SEL-i (debug bench only): realistic paint across a soft selection's edge changes nothing outside it, one undo (MediaClipProbe). */
    fun runMediaClipProbe(preset: BrushPreset, ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media clip probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        val memory = {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem to info.threshold
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.MediaClipProbe.probe(paper, preset, memory, 6 to 4)
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** The owner's oil seams (debug bench only): A, B, undo, redo, undo, C in the atlas, looks exact, no payload dropped (MediaUndoProbe). */
    fun runMediaUndoProbe(preset: BrushPreset, ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media undo probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        val memory = {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem to info.threshold
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.MediaUndoProbe.probe(paper, preset, memory, 6 to 4)
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** The owner's pink knife lines (debug bench only): a failed frame keeps what the stroke laid (MediaFailureProbe). */
    fun runMediaFailureProbe(preset: BrushPreset, ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media failure probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        val memory = {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem to info.threshold
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.MediaFailureProbe.probe(paper, preset, memory)
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** A wash when the phone has no graphics memory for a cancel's copy or for an undo's sheet (debug bench only; WetSheetFailureProbe). */
    fun runWetSheetFailureProbe(preset: BrushPreset, ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Wet sheet failure probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        val memory = {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem to info.threshold
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.WetSheetFailureProbe.probe(paper, preset, memory)
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** The owner's oil hairlines (debug bench only): seams at tile boundaries, atlas vs window (MediaSeamProbe). */
    fun runMediaSeamProbe(preset: BrushPreset, ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media seam probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        val memory = {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.availMem to info.threshold
        }
        onGl {
            val report = try {
                // Holding a brush: its drawer previews draw on this GL context (a throwaway engine), between the strokes.
                val renderer = cc.joycreator.joybrush.androidkit.preview.BrushPreviewRenderer.forContext(context)
                val previews = {
                    for (p in listOf(preset) + BrushLibrary.builtIn().filter { it.media != null }.take(3)) {
                        val req = cc.joycreator.joybrush.androidkit.preview.BrushPreviewRenderer.Request(p, 640, 200,
                            cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle(), cc.joycreator.joybrush.androidkit.preview.BrushPreviewTicket()) { }
                        renderer.submit(req)
                    }
                    var guard = 0
                    while (renderer.pump(android.os.SystemClock.uptimeMillis()) && guard++ < 2000) { }
                }
                try { cc.joycreator.joybrush.androidkit.gl.media.MediaSeamProbe.probe(paper, preset, memory, previews) }
                finally { renderer.releaseIfIdle(Long.MAX_VALUE) }
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    /** JB-5.20d LIVE-SOURCE (debug bench only): a live source lease against the native end of the same stroke (LiveSourceLeaseProbe). */
    fun runLiveSourceLeaseProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Live source lease probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.LiveSourceLeaseProbe.probe(paper)
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    fun runMediaAtlasProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"pass\":false,\"error\":\"Media atlas probe is debug only\"}")
            return
        }
        onGl {
            val report = try {
                cc.joycreator.joybrush.androidkit.gl.media.MediaAtlasProbe.probe(cc.joycreator.joybrush.androidkit.gl.ShaderLibrary(), engine.mediaPaper())
            } catch (e: Throwable) { "{\"pass\":false,\"error\":" + org.json.JSONObject.quote(e.toString()) + "}" }
            post { ready(report) }
        }
    }

    fun runRecordedReplayProbe(preset: BrushPreset, record: cc.joycreator.joybrush.core.stroke.StrokeRecord,
                               bake: Boolean = false,
                               openCold: Boolean = false,
                               joint: Boolean = false,
                               promotion: Boolean = false,
                               coldLoad: Boolean = false,
                               regional: Boolean = false,
                               capturedCopy: Boolean = false,
                               coldPayload: Boolean = false,
                               coldFailures: Boolean = false,
                               capturedJoint: Boolean = false,
                               watercolourEdits: Boolean = false,
                               ready: (String) -> Unit) {
        runRecordedReplayProbe(preset, record, bake, openCold, joint, promotion, coldLoad,
            regional, capturedCopy, coldPayload, coldFailures, capturedJoint, watercolourEdits,
            watercolourOrdinary = false, ready = ready)
    }

    /** Explicit opt-in overload; the original positional/callback signature remains available. */
    fun runRecordedReplayProbe(preset: BrushPreset, record: cc.joycreator.joybrush.core.stroke.StrokeRecord,
                               bake: Boolean = false,
                               openCold: Boolean = false,
                               joint: Boolean = false,
                               promotion: Boolean = false,
                               coldLoad: Boolean = false,
                               regional: Boolean = false,
                               capturedCopy: Boolean = false,
                               coldPayload: Boolean = false,
                               coldFailures: Boolean = false,
                               capturedJoint: Boolean = false,
                               watercolourEdits: Boolean = false,
                               watercolourOrdinary: Boolean,
                               ready: (String) -> Unit) {
        require(!watercolourOrdinary || (!bake && !openCold && !joint && !promotion && !coldLoad && !regional &&
            !capturedCopy && !coldPayload && !coldFailures && !capturedJoint && !watercolourEdits)) {
            "Ordinary watercolor testing requires its independent disposable engine"
        }
        require(!watercolourEdits || (!bake && !openCold && !joint && !promotion && !coldLoad && !regional &&
            !capturedCopy && !coldPayload && !coldFailures && !capturedJoint)) {
            "Watercolor edit testing requires its independent disposable engine"
        }
        require(!capturedJoint || (!bake && !openCold && !joint && !promotion && !coldLoad && !regional && !capturedCopy && !coldPayload && !coldFailures)) {
            "Captured joint testing requires its independent disposable engine"
        }
        require(!capturedCopy || (!bake && !openCold && !joint && !promotion && !coldLoad && !regional && !coldPayload && !coldFailures)) {
            "Captured copy requires its independent disposable diagnostic"
        }
        require(!coldLoad || (promotion && !regional && !joint && !bake)) {
            "Cold root loading requires the flat promotion diagnostic"
        }
        require(!coldPayload || (promotion && !regional && !joint && !bake && !coldLoad && !openCold && !coldFailures)) {
            "Cold payload loading requires its independent flat promotion diagnostic"
        }
        require(!coldFailures || (promotion && !regional && !joint && !bake && !coldLoad && !openCold && !coldPayload)) {
            "Cold failure testing requires its independent flat promotion diagnostic"
        }
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"failure\":\"Recorded replay probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val probe = GlPaintEngine()
            var result: org.json.JSONObject? = null
            try {
                result = try {
                    probe.init()
                    probe.setDocumentPaper(paper)
                    probe.addLayer("recorded-probe")
                    val ordinary = if (watercolourOrdinary)
                        cc.joycreator.joybrush.androidkit.gl.WatercolourOrdinaryFixture.prepare(preset) else null
                    val frozen = ordinary?.frozen ?:
                        cc.joycreator.joybrush.core.brush.FrozenBrushRegistry.freeze(emptyMap(), preset) { "probe-frozen" }
                    val value = if (ordinary != null) cc.joycreator.joybrush.androidkit.gl.WatercolourOrdinaryProbe.run(
                        probe, "recorded-probe", frozen.preset, ordinary.record())
                    else if (watercolourEdits) cc.joycreator.joybrush.androidkit.gl.WatercolourEditProbe.run(
                        probe, "recorded-probe", frozen.preset, record.copy(brushId = frozen.id))
                    else if (capturedJoint) cc.joycreator.joybrush.androidkit.gl.RecordedCapturedJointProbe.run(
                        probe, "recorded-probe", frozen.preset, record.copy(brushId = frozen.id))
                    else if (capturedCopy) org.json.JSONObject(probe.runCapturedCopyDiagnostic(
                        "recorded-probe", record.copy(brushId = frozen.id), frozen.preset))
                    else if (promotion) cc.joycreator.joybrush.androidkit.gl.RecordedPromotionProbe.run(
                        probe, "recorded-probe", frozen.preset, record.copy(brushId = frozen.id), regional, coldLoad, coldPayload, coldFailures)
                    else if (joint) cc.joycreator.joybrush.androidkit.gl.RecordedJointProbe.json(
                        cc.joycreator.joybrush.androidkit.gl.RecordedJointProbe.run(probe, "recorded-probe",
                            frozen.preset, record.copy(brushId = frozen.id), openCold = openCold))
                    else if (bake) cc.joycreator.joybrush.androidkit.gl.RecordedBakeProbe.json(
                        cc.joycreator.joybrush.androidkit.gl.RecordedBakeProbe.run(probe, "recorded-probe",
                            frozen.preset, record.copy(brushId = frozen.id), openCold = openCold))
                    else cc.joycreator.joybrush.androidkit.gl.RecordedReplayProbe.json(
                        cc.joycreator.joybrush.androidkit.gl.RecordedReplayProbe.run(probe, "recorded-probe",
                            frozen.preset, record.copy(brushId = frozen.id)))
                    if (ordinary != null) {
                        value.put("fixture", org.json.JSONObject(ordinary.metadata()))
                            .put("fixtureFrozenBrushJson", frozen.bytes.decodeToString())
                            .put("fixtureFrozenBrushSha256", java.security.MessageDigest.getInstance("SHA-256")
                                .digest(frozen.bytes).joinToString("") { "%02x".format(it.toInt() and 255) })
                    }
                    value
                } catch (error: Exception) {
                    org.json.JSONObject().put("passed", false)
                        .put("failure", error.message ?: error.javaClass.simpleName)
                }
            } finally {
                // A cleanup failure is a failed diagnostic, not a lost callback/bench continuation.
                try {
                    probe.release()
                    val error = android.opengl.GLES30.glGetError()
                    result?.put("engineReleaseGlError", error)
                    if (error != android.opengl.GLES30.GL_NO_ERROR) result?.put("passed", false)
                } catch (error: Exception) {
                    result?.put("passed", false)?.put("releaseFailure", error.message ?: error.javaClass.simpleName)
                }
            }
            val report = checkNotNull(result).toString()
            post { ready(report) }
        }
    }

    /** Debug only (R2-JB-03): moved cells and a dragged board keep their realistic-paint state. Fresh engines, never this View's artwork. */
    fun runCellPayloadProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"failure\":\"Cell payload probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val value = try {
                cc.joycreator.joybrush.androidkit.gl.CellPayloadProbe.run({
                    GlPaintEngine().also { it.init(); it.setDocumentPaper(paper); it.addLayer("cell-payload-probe") }
                }, "cell-payload-probe")
            } catch (error: Exception) {
                org.json.JSONObject().put("passed", false).put("failure", error.message ?: error.javaClass.simpleName)
            }
            val report = value.toString()
            post { ready(report) }
        }
    }

    /** Debug only (R2-JB-03): a duplicated frame keeps its realistic-paint state. A fresh engine, never this View's artwork. */
    fun runFramePayloadProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"failure\":\"Frame payload probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val probe = GlPaintEngine()
            val value = try {
                probe.init()
                probe.setDocumentPaper(paper)
                probe.addLayer("frame-payload-probe")
                cc.joycreator.joybrush.androidkit.gl.FramePayloadProbe.run(probe, "frame-payload-probe")
            } catch (error: Exception) {
                org.json.JSONObject().put("passed", false).put("failure", error.message ?: error.javaClass.simpleName)
            } finally {
                try { probe.release() } catch (error: Exception) { android.util.Log.w("JoyBrushCanvas", "frame payload probe release", error) }
            }
            val report = value.toString()
            post { ready(report) }
        }
    }

    /** TWEEN-LIVE phone proof (debug only): an in-between on screen and in export vs a real edit, on a fresh engine. */
    fun runTweenProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"failure\":\"Tween probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val probe = GlPaintEngine()
            var value: org.json.JSONObject? = null
            try {
                value = try {
                    probe.init()
                    probe.setDocumentPaper(paper)
                    probe.addLayer("tween-probe")
                    cc.joycreator.joybrush.androidkit.gl.TweenProbe.run(context, probe, "tween-probe")
                } catch (error: Exception) {
                    org.json.JSONObject().put("passed", false).put("failure", error.message ?: error.javaClass.simpleName)
                }
            } finally {
                try {
                    probe.release()
                    val error = android.opengl.GLES30.glGetError()
                    value?.put("engineReleaseGlError", error)
                    if (error != android.opengl.GLES30.GL_NO_ERROR) value?.put("passed", false)
                } catch (error: Exception) {
                    value?.put("passed", false)?.put("releaseFailure", error.message ?: error.javaClass.simpleName)
                }
            }
            val report = checkNotNull(value).toString()
            post { ready(report) }
        }
    }

    /** SEL-g phone proof (debug only): a paint lift on a frame/board layer leaves its place while it floats; fresh engine. */
    fun runPaintLiftRegionProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"failure\":\"Paint lift probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val probe = GlPaintEngine()
            val value = try {
                probe.init()
                probe.setDocumentPaper(paper)
                probe.addLayer("lift-probe")
                cc.joycreator.joybrush.androidkit.gl.PaintLiftRegionProbe.run(context, probe, "lift-probe")
            } catch (error: Exception) {
                org.json.JSONObject().put("passed", false).put("failure", error.message ?: error.javaClass.simpleName)
            } finally {
                try { probe.release() } catch (_: Exception) { }
            }
            val error = android.opengl.GLES30.glGetError()
            value.put("engineReleaseGlError", error)
            if (error != android.opengl.GLES30.GL_NO_ERROR) value.put("passed", false)
            val report = value.toString()
            post { ready(report) }
        }
    }

    /** Debug-only ordinary frame oracle; it owns a fresh engine, never this View's artwork. */
    fun runNativeFrameDuplicateProbe(ready: (String) -> Unit) {
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            ready("{\"passed\":false,\"failure\":\"Frame duplicate probe is debug only\"}")
            return
        }
        val paper = documentPaperState
        onGl {
            val probe = GlPaintEngine()
            var value: org.json.JSONObject? = null
            try {
                value = try {
                    probe.init()
                    probe.setDocumentPaper(paper)
                    probe.addLayer("frame-duplicate-probe")
                    cc.joycreator.joybrush.androidkit.gl.FrameDuplicateProbe.run(context, probe, "frame-duplicate-probe")
                } catch (error: Exception) {
                    org.json.JSONObject().put("passed", false)
                        .put("failure", error.message ?: error.javaClass.simpleName)
                }
            } finally {
                try {
                    probe.release()
                    val error = android.opengl.GLES30.glGetError()
                    value?.put("engineReleaseGlError", error)
                    if (error != android.opengl.GLES30.GL_NO_ERROR) value?.put("passed", false)
                } catch (error: Exception) {
                    value?.put("passed", false)?.put("releaseFailure", error.message ?: error.javaClass.simpleName)
                }
            }
            val report = checkNotNull(value).toString()
            post { ready(report) }
        }
    }

    class RecordedCaptureAdmission internal constructor()

    private class RecordedCaptureAdmissionState(
        val ticket: RecordedCaptureAdmission,
        val epoch: Int,
        val layerId: String,
        val physicalDocumentCelId: String?,
        val nextSerial: Long,
        val engineDoc: cc.joycreator.joybrush.core.doc.JbDocument?,
        val uiDoc: cc.joycreator.joybrush.core.doc.JbDocument?,
        val paper: cc.joycreator.joybrush.core.doc.Paper,
        val effectivePresetJson: String,
        val stack: cc.joycreator.joybrush.core.layers.LayerStack,
        val contentRevision: Long,
        val paperRevision: Long,
        val paperHistoryRevision: Long,
        val undoHead: cc.joycreator.joybrush.core.paint.UndoLog.Step<Int>?,
        val undoDepth: Int,
        val heldTextures: Set<Int>,
        val heldBytes: Long,
        val otherLayerKeys: Map<String, Set<Long>>,
    )

    // GL-queue owned. A subsequent admission invalidates its predecessor; run consumes it once.
    private var recordedCaptureAdmissionState: RecordedCaptureAdmissionState? = null

    /** UI entry: returns only after an actual GL empty-plane check BEFORE MotionEvent DOWN. */
    fun prepareRecordedCaptureProbe(ready: (RecordedCaptureAdmission?, String?) -> Unit) {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val terminal = java.util.concurrent.atomic.AtomicBoolean(false)
        val timeout = Runnable {
            if (terminal.compareAndSet(false, true)) ready(null, "Inconclusive: GL admission callback timed out")
        }
        fun answer(ticket: RecordedCaptureAdmission?, reason: String?) {
            handler.post {
                if (terminal.compareAndSet(false, true)) {
                    handler.removeCallbacks(timeout)
                    ready(ticket, reason)
                }
            }
        }
        handler.postDelayed(timeout, 10_000L)
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            answer(null, "Recorded capture parity admission is debug only")
            return
        }
        val epoch = graphicsEpoch
        val target = activeLayer
        val serial = diagnosticSerial
        val uiDocument = boardDocument
        val uiPaper = documentPaperState
        val admittedPreset = preset
        val admittedErase = brush.erase
        val admittedAmount = smoothingFor(admittedPreset)
        // allowLost prevents onGl's epoch filter silently dropping the result. The body explicitly
        // refuses loss/epoch change, and timeout still resolves a missing/paused frame-work drain.
        onGl(allowLost = true) {
            if (terminal.get()) return@onGl
            try {
                recordedCaptureAdmissionState = null
                check(engine.ready && !contentLost && graphicsEpoch == epoch) { "Graphics are unavailable/restarted" }
                check(!drawing && !engine.strokeInProgress && !mediaStroke && !mediaErase && !editingMask) { "Finish the stroke/media/mask operation first" }
                check(activeLayer == target && diagnosticSerial == serial && diagnosticContact == null) { "Diagnostic contact/layer changed before admission" }
                check(tileBoardId == null && engine.tileBoardId == null) { "Periodic target cannot be admitted" }
                val doc = engine.boardDocument
                check(doc == uiDocument && boardDocument == uiDocument && documentPaperState == uiPaper && engine.documentPaper == uiPaper) { "Document/paper changed before admission" }
                val layer = doc?.layers?.firstOrNull { it.id == target }
                check(doc == null || layer != null) { "No physical target in current document" }
                check(layer == null || (layer.kind == cc.joycreator.joybrush.core.doc.LayerKind.PAINT &&
                    layer.animatedIn == null && layer.regions.isEmpty() && layer.cels.size == 1 &&
                    (layer.sharedCelId == null || layer.sharedCelId == layer.cels.single().id))) { "Admission requires a static continuous shared paint plane" }
                check(!engine.hasMediaState(target)) { "Admission requires a target without media payload" }
                check(preset == admittedPreset && brush.erase == admittedErase) { "Brush changed before admission" }
                check(diagnosticCaptureRefusal(admittedPreset, admittedErase, admittedAmount) == null) { "Current brush/contact cannot be captured by this diagnostic" }
                val effective = checkNotNull(admittedPreset).let { if (admittedErase) it.copy(blend = "erase") else it }
                val effectiveJson = cc.joycreator.joybrush.core.brush.BrushJson.encode(effective)
                check(target in engine.layerIds() && engine.tileKeys(target).isEmpty()) { "Actual pre-stroke physical target is not empty" }
                check(!engine.undo.canRedo) { "Admission requires no detached redo branch" }
                check(serial < Long.MAX_VALUE) { "Diagnostic serial is exhausted" }
                val ticket = RecordedCaptureAdmission()
                recordedCaptureAdmissionState = RecordedCaptureAdmissionState(ticket, epoch, target,
                    layer?.cels?.single()?.id, serial + 1L, doc, uiDocument, uiPaper, effectiveJson, engine.stack(target),
                    boardContentRevision, paperRevision, paperHistoryRevision, engine.undo.peekUndo(),
                    engine.undo.undoDepth, engine.undo.heldTextures(), engine.undo.heldBytes,
                    engine.layerIds().filter { it != target }.associateWith { engine.tileKeys(it).toSet() })
                answer(ticket, null)
            } catch (e: Exception) {
                answer(null, "Inconclusive admission: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    /** UI entry AFTER UP's endStroke is queued. Captured means raw UI completion, not GPU commit. */
    fun runRecordedCaptureProbe(ticket: RecordedCaptureAdmission,
                                captured: DiagnosticStrokeCaptureResult.Captured,
                                ready: (String) -> Unit) {
        check(android.os.Looper.myLooper() == android.os.Looper.getMainLooper())
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val terminal = java.util.concurrent.atomic.AtomicBoolean(false)
        fun refusal(reason: String) = org.json.JSONObject().put("probe", "recordedCaptureParity")
            .put("passed", false).put("inconclusive", true).put("failure", reason)
            .put("originalEngineReleased", false).toString()
        val timeout = Runnable {
            if (terminal.compareAndSet(false, true)) ready(org.json.JSONObject(refusal(
                "GL captured parity callback timed out; no activation claimed")).put("callbackTimeout", true).toString())
        }
        fun answer(result: String) {
            handler.post {
                if (terminal.compareAndSet(false, true)) { handler.removeCallbacks(timeout); ready(result) }
            }
        }
        handler.postDelayed(timeout, 15_000L)
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            answer(refusal("Recorded capture parity is debug only")); return
        }
        val callbackEpoch = graphicsEpoch
        val callbackSerial = diagnosticSerial
        onGl(allowLost = true) {
            if (terminal.get()) return@onGl
            try {
                val admission = checkNotNull(recordedCaptureAdmissionState) { "No current capture admission" }
                check(admission.ticket === ticket) { "This capture admission was superseded" }
                recordedCaptureAdmissionState = null // One use, including refusal.
                check(engine.ready && !contentLost && callbackEpoch == admission.epoch && graphicsEpoch == admission.epoch) { "Graphics epoch changed" }
                check(!drawing && !mediaStroke && !mediaErase && !editingMask && diagnosticContact == null) { "Another contact/tool is active" }
                check(activeLayer == admission.layerId && captured.layerId == admission.layerId) { "Captured physical layer changed" }
                check(callbackSerial == admission.nextSerial && diagnosticSerial == admission.nextSerial &&
                    captured.record.id == "diagnostic-stroke-${admission.nextSerial}" &&
                    captured.brush.id == "diagnostic-brush-${admission.nextSerial}" && captured.record.brushId == captured.brush.id) {
                    "Captured header/serial does not match the admitted next contact"
                }
                // Document Cel.id in the capture header is NOT engine celId=null for the shared plane.
                check(captured.physicalCelId == admission.physicalDocumentCelId) { "Captured document cel ownership changed" }
                check(captured.record.seq == 0L && !captured.record.locked && captured.record.samples.isNotEmpty()) { "Unexpected captured raw record header" }
                val admittedDefinition = cc.joycreator.joybrush.core.brush.BrushJson.decodeChecked(admission.effectivePresetJson)
                val frozenDefinition = captured.brush.preset
                check(cc.joycreator.joybrush.core.brush.BrushJson.encode(frozenDefinition.copy(id = admittedDefinition.id)) == admission.effectivePresetJson &&
                    captured.record.colorArgb == captured.start.colorArgb && captured.record.samples.none { it.predicted }) {
                    "Captured frozen definition/start colour/raw prediction header disagrees with admission"
                }
                val expectedBlend = when (frozenDefinition.blend) {
                    "normal" -> StrokeBlend.NORMAL
                    "erase" -> StrokeBlend.ERASE
                    "multiply" -> StrokeBlend.MULTIPLY
                    "screen" -> StrokeBlend.SCREEN
                    else -> error("Unsupported captured operator")
                }
                check(captured.blend == expectedBlend) { "Captured live engine blend disagrees with frozen definition" }
                check(engine.boardDocument == admission.engineDoc && boardDocument == admission.uiDoc &&
                    engine.documentPaper == admission.paper && documentPaperState == admission.paper &&
                    paperRevision == admission.paperRevision && paperHistoryRevision == admission.paperHistoryRevision &&
                    engine.stack(admission.layerId) == admission.stack && tileBoardId == null && engine.tileBoardId == null) {
                    "Document/paper/shared-plane/stack scope changed since admission"
                }
                val revisionsBeforeSettle = boardContentRevision - admission.contentRevision
                val capturedIsWc = captured.brush.preset.engine == ENGINE_WATERCOLOUR
                check(revisionsBeforeSettle == 1L || (capturedIsWc && revisionsBeforeSettle == 2L)) {
                    "Expected one ordinary UP request and at most its already-completed WC fade"
                }
                // May legitimately finish a WC fade started by that queued UP. Its report is additional
                // completion of this SAME stroke, not a new source capture or permission to paint.
                val settledWc = engine.settleWatercolourFade()
                if (settledWc) reportHistory()
                check(!engine.strokeInProgress) { "Legacy stroke still active after settlement" }
                check(!settledWc || revisionsBeforeSettle == 1L) { "WC fade was counted twice before host settlement" }
                check(boardContentRevision == admission.contentRevision + revisionsBeforeSettle + (if (settledWc) 1L else 0L)) { "Unexpected content publication count" }
                check(engine.boardDocument == admission.engineDoc && boardDocument == admission.uiDoc &&
                    engine.documentPaper == admission.paper && documentPaperState == admission.paper &&
                    engine.stack(admission.layerId) == admission.stack) { "Settlement changed the admitted document/paper/stack scope" }
                check(!engine.hasMediaState(admission.layerId)) { "Target acquired an unsupported media payload" }
                check(engine.undo.undoDepth == admission.undoDepth + 1 && !engine.undo.canRedo) { "Legacy history did not commit exactly one stroke" }
                val step = checkNotNull(engine.undo.peekUndo()) { "Captured legacy stroke produced no history" }
                check(step !== admission.undoHead && step.changes.isNotEmpty() && step.lines.isEmpty() && step.slabs.isEmpty() &&
                    step.stackBefore == null && step.stackAfter == null && step.paperBefore == null && step.paperAfter == null &&
                    step.documentBefore == null && step.documentAfter == null) { "Unexpected mixed/structural captured history step" }
                val keys = engine.tileKeys(admission.layerId).toSet()
                check(step.changes.all { it.layerId == admission.layerId && it.celId == null && it.before == null && it.after != null } &&
                    step.changes.map { it.key }.toSet() == keys && step.changes.size == keys.size) {
                    "Legacy history is not precisely one admitted empty-target/shared-plane stroke"
                }
                check(engine.undo.heldTextures() == admission.heldTextures && engine.undo.heldBytes == admission.heldBytes) { "Earlier history ownership changed" }
                check(engine.layerIds().filter { it != admission.layerId }.associateWith { engine.tileKeys(it).toSet() } == admission.otherLayerKeys) { "Other physical layer tile scope changed" }
                val frozen = captured.brush.preset
                val result = cc.joycreator.joybrush.androidkit.gl.RecordedCaptureProbe.json(
                    cc.joycreator.joybrush.androidkit.gl.RecordedCaptureProbe.run(engine, admission.layerId,
                        frozen, captured.record.copy(seq = 1L)))
                    .put("preStrokeEmptyPlaneVerifiedOnGl", true).put("admittedDiagnosticSerial", admission.nextSerial)
                    .put("admittedGraphicsEpoch", admission.epoch).put("capturedDocumentCelId", captured.physicalCelId ?: org.json.JSONObject.NULL)
                    .put("enginePhysicalCelAddress", org.json.JSONObject.NULL).put("hostCapturePublicationTokenVerified", true)
                    .put("exactOneScopedLegacyStrokeVerified", true).put("hostSettledCapturedWc", settledWc)
                    .put("originalEngineReleased", false)
                answer(result.toString())
            } catch (e: Exception) {
                answer(refusal("Capture admission guard ${e.javaClass.simpleName}: ${e.message}"))
            }
        }
    }


    /**
     * Trace to lines (Concepts parity 4c): the ACTIVE layer's pixels under [mask], straight ARGB, weighted by the mask's
     * coverage and cropped to its bounds, handed back on the UI thread with the box's document corner (null: nothing
     * selected or nothing could be read). Read only: it changes nothing in the drawing or its history.
     */
    fun readSelectedPixels(mask: cc.joycreator.joybrush.core.select.SelectionMask,
                           done: (cc.joycreator.joybrush.core.trace.TraceImage?, Int, Int) -> Unit) {
        val box = mask.bounds()
        if (box == null || box.w <= 0 || box.h <= 0) { post { done(null, 0, 0) }; return }
        val layerId = activeLayer
        onGl {
            val image = try {
                val argb = IntArray(box.w * box.h)
                val size = cc.joycreator.joybrush.core.paint.Tiles.SIZE
                for (key in mask.tileKeys) {
                    val cover = mask.tile(key) ?: continue
                    val px = engine.readTile(layerId, key) ?: continue
                    val ox = cc.joycreator.joybrush.core.paint.Tiles.tx(key) * size
                    val oy = cc.joycreator.joybrush.core.paint.Tiles.ty(key) * size
                    for (iy in 0 until size) {
                        val y = oy + iy - box.y
                        if (y < 0 || y >= box.h) continue
                        for (ix in 0 until size) {
                            val x = ox + ix - box.x
                            if (x < 0 || x >= box.w) continue
                            val i = iy * size + ix
                            val c = cover[i].toInt() and 0xFF
                            if (c == 0) continue
                            val a = px[i * 4 + 3].toInt() and 0xFF
                            if (a == 0) continue
                            // premultiplied in the tile: back to straight colour, then the selection's own edge
                            val r = ((px[i * 4].toInt() and 0xFF) * 255 / a).coerceAtMost(255)
                            val g = ((px[i * 4 + 1].toInt() and 0xFF) * 255 / a).coerceAtMost(255)
                            val b = ((px[i * 4 + 2].toInt() and 0xFF) * 255 / a).coerceAtMost(255)
                            val alpha = a * c / 255
                            argb[y * box.w + x] = (alpha shl 24) or (r shl 16) or (g shl 8) or b
                        }
                    }
                }
                cc.joycreator.joybrush.core.trace.TraceImage(box.w, box.h, argb)
            } catch (e: Throwable) {
                android.util.Log.w("JoyBrushTrace", "could not read the selection", e)
                null
            }
            post { done(image, box.x, box.y) }
        }
    }

    /**
     * Select G9 (owner report 12-04): the ACTIVE layer's paint under [mask], lifted so the Select box can move, flip,
     * scale, rotate, duplicate, delete and fill it, each as ONE undo step ([cc.joycreator.joybrush.androidkit.select.PaintLift]).
     * Kept in place when [keepSource] (Duplicate). Answers at once; when the paint can't be lifted, [refused] hears why in
     * words on the main thread. Null (and [refused] told) when it can't even start: a locked layer, a mask being edited,
     * a stroke under way. Main thread.
     */
    /** EVD-c: the active layer's painted tiles as one rectangle (document px), answered on the UI thread; null = none. */
    /** DAY-1: the picture seen at a point of the page: its layer, and the edges of all its paint. UI thread. */
    fun paintAt(docX: Float, docY: Float, done: (cc.joycreator.joybrush.core.select.PaintHit?) -> Unit) {
        if (editingMask || paintLiftRefusal() != null || !docX.isFinite() || !docY.isFinite()) { done(null); return }
        val stack = stackUi
        val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
        val px = kotlin.math.floor(docX).toInt(); val py = kotlin.math.floor(docY).toInt()
        val key = cc.joycreator.joybrush.core.paint.Tiles.key(Math.floorDiv(px, s), Math.floorDiv(py, s))
        val at = (Math.floorMod(py, s) * s + Math.floorMod(px, s)) * 4
        onGl {
            val hit = try {
                cc.joycreator.joybrush.core.select.PaintExtent.tappable(stack).firstOrNull { id ->
                    val t = engine.readPaintTile(id, key)
                    t != null && (t[at + 3].toInt() and 255) > cc.joycreator.joybrush.core.select.PaintExtent.SEEN &&
                        (stack[id]?.hasMask != true || engine.readTile(maskStoreId(id), key)?.let { it[at].toInt() != 0 } != false)
                }?.let { id -> cc.joycreator.joybrush.core.select.PaintExtent.of(engine.tileKeys(id)) { engine.readPaintTile(id, it) }
                    ?.let { cc.joycreator.joybrush.core.select.PaintHit(id, it) } }
            } catch (e: Exception) { android.util.Log.w("JoyBrushSelect", "paint under a tap: ${e.message}"); null } catch (e: OutOfMemoryError) { null }
            post { done(hit) }
        }
    }

    /** How often water told the history by itself ([reportMediaHistory]); each time is one [boardContentRevision] too. Written on the GL thread. */
    @Volatile private var washesDried = 0L

    /** The newest [paintLike]: an older one is given up. */
    @Volatile private var paintLooks = 0

    /**
     * DAY-9: the paint of the layer in the hand round a point, in close to its colour, as an outline. UI thread.
     *
     * DAY-13: on a large layer the looking takes most of a second, so it has a thread of its own
     * ([cc.joycreator.joybrush.androidkit.select.PaintLook]) and the canvas takes the pen meanwhile. A stroke, an Undo, another
     * layer or drawing, the app left, or another tap: the answer is then [cc.joycreator.joybrush.androidkit.select.SelectionHost.DROPPED].
     */
    fun paintLike(docX: Float, docY: Float, reach: Float, done: (List<cc.joycreator.joybrush.core.shape.Pt>?, String?) -> Unit) {
        val mine = ++paintLooks
        paintLiftRefusal()?.let { done(null, it); return }
        if (!docX.isFinite() || !docY.isFinite()) { done(null, null); return }
        val layer = activeLayer
        // a tap just beside a line means the line: on a large page it is thinner on the screen than the pen's own aim
        val beside = (5 * resources.displayMetrics.density / view.zoom).toInt().coerceIn(0, 24)
        val drawingNo = lineEditEpoch; val graphics = graphicsEpoch
        fun otherwise() = mine != paintLooks || layer != activeLayer || drawingNo != lineEditEpoch || graphics != graphicsEpoch ||
            contentLost || viewPaused || surfaceGone || closing
        val dropped = cc.joycreator.joybrush.androidkit.select.SelectionHost.DROPPED
        fun find(keys: List<Long>, read: (Long) -> ByteArray?): List<cc.joycreator.joybrush.core.shape.Pt>? {
            val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
            val x0 = keys.minOf { cc.joycreator.joybrush.core.paint.Tiles.tx(it) }; val x1 = keys.maxOf { cc.joycreator.joybrush.core.paint.Tiles.tx(it) }
            val y0 = keys.minOf { cc.joycreator.joybrush.core.paint.Tiles.ty(it) }; val y1 = keys.maxOf { cc.joycreator.joybrush.core.paint.Tiles.ty(it) }
            return cc.joycreator.joybrush.core.select.ColourPick.near(RectPx(x0 * s, y0 * s, (x1 - x0 + 1) * s, (y1 - y0 + 1) * s), docX, docY, reach, beside,
                read = read)
        }
        // [again]: a wash that dried meanwhile is not the person's doing, so the look begins once more, one time.
        fun look(keys: List<Long>, content: Long, dried: Long, again: Boolean) {
            val stroke = java.util.concurrent.atomic.AtomicBoolean()   // pencil and oil are in the tiles before their stroke ends and is told
            fun gone() = otherwise() || strokeInProgress || stroke.get() || content != boardContentRevision
            fun onlyDried() = !otherwise() && !strokeInProgress && boardContentRevision - content == washesDried - dried
            val paint = cc.joycreator.joybrush.androidkit.select.PaintLook(keys, ::gone, ::besideFrames, { key ->
                if (engine.strokeInProgress || engine.mediaStrokeInProgress) { stroke.set(true); null } else engine.readPaintTile(layer, key)
            }, ::drawDue)
            cc.joycreator.joybrush.androidkit.select.PaintLook.looking.execute {
                var why: String? = null
                val from = android.os.SystemClock.uptimeMillis()
                val loop = try {
                    find(keys, paint::tile)
                } catch (_: cc.joycreator.joybrush.androidkit.select.PaintLook.Dropped) { why = dropped; null }
                catch (_: OutOfMemoryError) { why = NO_ROOM; null } catch (e: Exception) {
                    android.util.Log.w("JoyBrushSelect", "paint by colour: ${e.message}"); null
                }
                android.util.Log.i("JoyBrushSelect", "paint by colour took ${android.os.SystemClock.uptimeMillis() - from} ms: ${paint.cost()}")
                if (!again && gone() && onlyDried()) onGl(allowLost = true) {
                    if (gone() && onlyDried()) look(engine.tileKeys(layer), boardContentRevision, washesDried, again = true)
                    else post { done(null, dropped) }
                } else post { if (gone()) done(null, dropped) else done(loop, why) }
            }
        }
        onGl(allowLost = true) {
            if (otherwise()) { post { done(null, dropped) }; return@onGl }
            engine.tileKeys(layer)   // ends a lift, and a wash still fading; what that tells the history is told before the next turn
            onGl(allowLost = true) {
                if (otherwise()) { post { done(null, dropped) }; return@onGl }
                val keys = engine.tileKeys(layer)
                if (keys.isEmpty()) post { done(null, null) }
                else if (mediaCanvas.runsInPaint) {
                    // Water still running in the paint changes the tiles from frame to frame: all of it is looked at in this one.
                    var why: String? = null
                    val loop = try { find(keys) { engine.readPaintTile(layer, it) } } catch (_: OutOfMemoryError) { why = NO_ROOM; null } catch (e: Exception) {
                        android.util.Log.w("JoyBrushSelect", "paint by colour: ${e.message}"); null
                    }
                    post { if (otherwise()) done(null, dropped) else done(loop, why) }
                } else look(keys, boardContentRevision, washesDried, again = false)
            }
        }
    }

    /** DAY-9: the paint of the layer in the hand round a point, in close to its colour, as an outline. UI thread. */
    fun paintLikeOld(docX: Float, docY: Float, reach: Float, done: (List<cc.joycreator.joybrush.core.shape.Pt>?, String?) -> Unit) {
        paintLiftRefusal()?.let { done(null, it); return }
        if (!docX.isFinite() || !docY.isFinite()) { done(null, null); return }
        val layer = activeLayer
        onGl {
            var why: String? = null
            val loop = try {
                val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
                val keys = engine.tileKeys(layer)
                if (keys.isEmpty()) null else {
                    val x0 = keys.minOf { cc.joycreator.joybrush.core.paint.Tiles.tx(it) }; val x1 = keys.maxOf { cc.joycreator.joybrush.core.paint.Tiles.tx(it) }
                    val y0 = keys.minOf { cc.joycreator.joybrush.core.paint.Tiles.ty(it) }; val y1 = keys.maxOf { cc.joycreator.joybrush.core.paint.Tiles.ty(it) }
                    cc.joycreator.joybrush.core.select.ColourPickOld.loop(RectPx(x0 * s, y0 * s, (x1 - x0 + 1) * s, (y1 - y0 + 1) * s), docX, docY, reach) {
                        engine.readPaintTile(layer, it)
                    }
                }
            } catch (_: OutOfMemoryError) { why = NO_ROOM; null } catch (e: Exception) {
                android.util.Log.w("JoyBrushSelect", "paint by colour: ${e.message}"); null
            }
            post { done(loop, why) }
        }
    }

    /** EVD-m, DAY-1: [to] into the hand because its paint was picked; the screen keeps the selection through it. */
    fun pickPaintLayer(to: String) {
        if (to == activeLayer || stackUi[to] == null) return
        pickingPaintLayer = true
        try { selectLayer(to) } finally { pickingPaintLayer = false }
    }

    fun activePaintBounds(done: (RectPx?) -> Unit) {
        val layer = activeLayer
        onGl {
            val keys = engine.tileKeys(layer)
            val r = if (keys.isEmpty()) null else {
                val size = cc.joycreator.joybrush.core.paint.Tiles.SIZE
                val tx0 = keys.minOf { cc.joycreator.joybrush.core.paint.Tiles.tx(it) }; val tx1 = keys.maxOf { cc.joycreator.joybrush.core.paint.Tiles.tx(it) }
                val ty0 = keys.minOf { cc.joycreator.joybrush.core.paint.Tiles.ty(it) }; val ty1 = keys.maxOf { cc.joycreator.joybrush.core.paint.Tiles.ty(it) }
                RectPx(tx0 * size, ty0 * size, (tx1 - tx0 + 1) * size, (ty1 - ty0 + 1) * size)
            }
            post { done(r) }
        }
    }

    fun liftPaint(mask: cc.joycreator.joybrush.core.select.SelectionMask, keepSource: Boolean,
                  picked: ((from: String, to: String) -> Unit)? = null,
                  refused: (String) -> Unit): cc.joycreator.joybrush.androidkit.select.PaintLift? {
        paintLiftRefusal()?.let { refused(it); return null }
        // EVD-m: no paint here, but a layer above or below has some inside the loop: that layer is picked and comes into
        // the hand (the selection stays up through the switch); [picked] hears it, to say so with a way back.
        val layers = if (editingMask) listOf(activeLayer) else cc.joycreator.joybrush.core.select.PaintLayerPick.candidates(stackUi)
        if (layers.isEmpty()) { refused(hiddenSentence(activeLayer, "paint")); return null }
        return cc.joycreator.joybrush.androidkit.select.PaintLift.lift(paintLiftGl, layers, mask, keepSource, { to ->
            val from = activeLayer
            if (to != from && stackUi[to] != null) {
                pickPaintLayer(to)
                picked?.invoke(from, to)
            }
        }, refused)
    }

    /** DAY-8: [mask]'s paint on every layer that can be seen and is not locked, in one hand; null = refused, said in words. */
    fun liftPaintEverywhere(mask: cc.joycreator.joybrush.core.select.SelectionMask, keepSource: Boolean,
                            refused: (String) -> Unit): cc.joycreator.joybrush.androidkit.select.HeldPaint? {
        val layers = cc.joycreator.joybrush.core.select.PaintLayerPick.everywhere(stackUi)
        val no = when {
            drawing || editingMask -> paintLiftRefusal()
            layers.isEmpty() -> "Every layer is hidden or locked."
            else -> null
        }
        if (no != null) { refused(no); return null }
        return cc.joycreator.joybrush.androidkit.select.PaintLifts.lift(paintLiftGl, layers, activeLayer, mask, keepSource, refused)
    }

    /** EVD-m: true while a paint selection brings the layer its paint is on into the hand (the screen keeps the selection). */
    var pickingPaintLayer = false
        private set

    /** Why the [what] ("paint", "lines") of layer [id] cannot be selected unseen; null = it can be seen. */
    fun unseenSentence(id: String, what: String): String? = if (stackUi.shows(id)) null else hiddenSentence(id, what)

    private fun hiddenSentence(id: String, what: String): String {
        val name = stackUi[id]?.name ?: "This layer"
        val base = stackUi.clipBaseOf(id)?.takeIf { stackUi[id]?.visible == true && !it.visible }
            ?: return "\"$name\" is hidden. Show it to select its $what."
        return "\"$name\" is clipped to \"${base.name}\", which is hidden. Show that to select its $what."
    }

    /**
     * Before a paste of [clip], looking at [onLayer]: which of [moves] to use ([cc.joycreator.joybrush.androidkit.select.PasteLook.step],
     * [from] the step of the newest copy put there, [ours] whether one was) and what would keep it out of sight. [done] on the main thread.
     */
    fun pasteLook(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, moves: List<cc.joycreator.joybrush.core.select.Homography>, from: Int,
                  ours: Boolean, onLayer: String, done: (cc.joycreator.joybrush.androidkit.select.PasteLook.Answer) -> Unit) {
        val layer = stackUi[onLayer] ?: run { done(cc.joycreator.joybrush.androidkit.select.PasteLook.Answer(0, null)); return }
        val base = stackUi.clipBaseOf(layer.id)
        val veils = ArrayList<cc.joycreator.joybrush.androidkit.select.PasteLook.Veil>()
        // a mask with nothing on it yet shows everything (white); what a clipped layer is clipped to shows where it has paint
        if (layer.hasMask) veils += cc.joycreator.joybrush.androidkit.select.PasteLook.Veil("The mask on \"${layer.name}\" hides it here.") { k ->
            val t = engine.readTile(maskStoreId(layer.id), k)
            fun(p: Int) = t == null || t[p * 4].toInt() != 0
        }
        if (base != null) veils += cc.joycreator.joybrush.androidkit.select.PasteLook.Veil(
            "\"${layer.name}\" is clipped to \"${base.name}\", which has no paint here, so it can't be seen.") { k ->
            val t = engine.readTile(base.id, k)
            fun(p: Int) = t != null && t[p * 4 + 3].toInt() != 0
        }
        onGl {
            val answer = try {
                val at = cc.joycreator.joybrush.androidkit.select.PasteLook.step(clip, moves, from, ours) { engine.readPaintTile(layer.id, it) }
                cc.joycreator.joybrush.androidkit.select.PasteLook.Answer(at, when {
                    layer.opacity <= 0f -> "\"${layer.name}\" is at 0% opacity, so it can't be seen."
                    base != null && !base.visible -> "\"${layer.name}\" is clipped to \"${base.name}\", which is hidden, so it can't be seen."
                    else -> cc.joycreator.joybrush.androidkit.select.PasteLook.hidden(clip, moves[at], veils)
                }, bare = clip.words != null && engine.tileKeys(layer.id).none { k -> engine.readTile(layer.id, k)?.any { it.toInt() != 0 } == true })
            } catch (e: Exception) {
                android.util.Log.w("JoyBrushSelect", "paste look: ${e.message}")
                cc.joycreator.joybrush.androidkit.select.PasteLook.Answer(0, null)
            } catch (e: OutOfMemoryError) { cc.joycreator.joybrush.androidkit.select.PasteLook.Answer(0, null) }
            post { done(answer) }
        }
    }

    /** Is there paint (not editable lines) of the ACTIVE layer inside [mask]? [done] on the main thread. */
    fun paintInside(mask: cc.joycreator.joybrush.core.select.SelectionMask, done: (Boolean) -> Unit) {
        val layer = activeLayer
        onGl {
            val s = cc.joycreator.joybrush.core.paint.Tiles.SIZE
            val any = try {
                mask.tileKeys.any { key ->
                    val t = engine.readPaintTile(layer, key)
                    val ox = cc.joycreator.joybrush.core.paint.Tiles.tx(key) * s; val oy = cc.joycreator.joybrush.core.paint.Tiles.ty(key) * s
                    t != null && (0 until s * s).any { p -> t[p * 4 + 3].toInt() != 0 && mask.coverage(ox + p % s, oy + p / s) > 127 }
                }
            } catch (e: Exception) { false } catch (e: OutOfMemoryError) { false }
            post { done(any) }
        }
    }

    /** The lines [ids] alone, as paint tiles (for other apps' clipboards); null = can't be had. [done] on the main thread. */
    fun linePicture(ids: Set<cc.joycreator.joybrush.core.stroke.LineAddress>, done: (Map<Long, ByteArray>?) -> Unit) {
        onGl {
            val tiles = try { engine.liftedLineTiles(ids) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
            post { done(tiles) }
        }
    }

    /** Shows the active layer again, and the layer it is clipped to, when paint about to land there could not be seen; and says so. */
    private fun showForPaint() {
        for (layer in stackUi.hiding(activeLayer)) {
            setLayerVisible(layer.id, true)
            onNotice?.invoke("\"${layer.name}\" was hidden, so it is shown again for your paint.")
        }
    }

    /** Paste a [clip] of paint onto the ACTIVE layer through [h], as ONE undo step, floating there for the box. Main thread. */
    fun pastePaint(clip: cc.joycreator.joybrush.androidkit.select.PaintClip, h: cc.joycreator.joybrush.core.select.Homography,
                   refused: (String) -> Unit): cc.joycreator.joybrush.androidkit.select.PaintLift? {
        paintLiftRefusal()?.let { refused(it); return null }
        // As a stroke on a hidden layer does: shown again, and said.
        showForPaint()
        return cc.joycreator.joybrush.androidkit.select.PaintLift.paste(paintLiftGl, activeLayer, clip, h, refused)
    }

    private fun paintLiftRefusal(): String? = when {
        drawing -> "Lift the pen first."
        editingMask -> "Select can't move a mask's paint yet. Leave the mask first."
        layerLocked(activeLayer) -> lockedSentence(activeLayer)
        else -> null
    }

    private val paintLiftGl = object : cc.joycreator.joybrush.androidkit.select.PaintLiftGl {
        override fun onGl(block: () -> Unit) = this@JbCanvasView.onGl {
            mediaCanvas.settleOwed()
            // Realistic paint (pencil, oil) the media tool still holds on this layer: written back and let go first, as a
            // layer switch does, so Select reads it as it looks and the tool never writes its older copy over the move.
            if (engine.mediaRoomKeep?.invoke(activeLayer, null)?.isNotEmpty() == true) mediaCanvas.releaseWindow(printSheet = false)
            block()
        }
        override fun post(block: () -> Unit) { this@JbCanvasView.post { block() } }
        override fun readTile(layerId: String, key: Long): ByteArray? = engine.readPaintTile(layerId, key)
        override fun refusal(layerId: String, keys: Collection<Long>): String? = engine.paintMoveRefusal(layerId, keys)
        // EVD-o: the app's own heap (largeHeap) has room for [bytes] more; garbage is collected once before a no.
        override fun roomFor(bytes: Long): Boolean {
            fun free(): Long { val rt = Runtime.getRuntime(); return rt.maxMemory() - (rt.totalMemory() - rt.freeMemory()) }
            if (bytes <= free() - PAINT_LIFT_HEADROOM) return true
            System.gc()
            val room = free() - PAINT_LIFT_HEADROOM
            android.util.Log.i("JoyBrushSelect", "paint lift memory: need ${bytes shr 20} MB, free ${room shr 20} MB")
            return bytes <= room
        }
        override fun beginLift(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>,
                               items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems?) =
            engine.beginPaintLift(layerId, shownInstead, floating, items)
        override fun beginLiftToo(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>,
                                  items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems?) =
            engine.beginPaintLift(layerId, shownInstead, floating, items, too = true)
        override fun mergeNewest(count: Int) = engine.undo.mergeNewest(count)
        override fun setLiftTransform(rowMajor: DoubleArray?) = engine.setLiftTransform(rowMajor)
        override fun setLiftMesh(mesh: Map<Long, FloatArray>?) { engine.setLiftMesh(mesh); requestRender() }
        override fun setLiftColour(hsb: FloatArray?) { engine.setLiftColour(hsb); requestRender() }
        override fun endLift() = engine.endLift()
        override fun writeMove(layerId: String, changes: Map<Long, ByteArray?>,
                               items: cc.joycreator.joybrush.androidkit.select.PaintMoveItems?): Int =
            engine.writePaintMove(layerId, changes, items)
        override fun writeFill(layerId: String, mask: cc.joycreator.joybrush.core.select.SelectionMask, argb: Int,
                               mode: MaskPaintMode): Boolean {
            val ownership = engine.boardDocument?.let { RegionDocumentOps.paintPlans(it, emptyMap())[layerId] }
            mediaCanvas.settleSheet(layerId)
            val changes = FillPenRaster.plan(mask, argb, 1f, mode, ownership) { engine.readTile(layerId, it) }
            if (changes.isEmpty()) return false
            engine.replaceTiles(layerId, changes, fill = FillRequest(mask, argb, 1f, mode))
            return true
        }
        override fun writeShadedFill(layerId: String, mask: cc.joycreator.joybrush.core.select.SelectionMask, argb: Int,
                                     mode: MaskPaintMode, shade: cc.joycreator.joybrush.core.fill.PixelColour): Boolean {
            val ownership = engine.boardDocument?.let { RegionDocumentOps.paintPlans(it, emptyMap())[layerId] }
            val changes = FillPenRaster.plan(mask, argb, 1f, mode, ownership, shade, FillPenRaster.PAGE_TILES) { engine.readTile(layerId, it) }
            if (changes.isEmpty()) return false
            engine.replaceTiles(layerId, changes, fill = FillRequest(mask, argb, 1f, mode, shade))
            return true
        }
        override fun words(layerId: String) = engine.wordsThatFollow(layerId)
        override fun tileKeys(layerId: String): Collection<Long> = engine.tileKeys(layerId)
        override fun keepWords(layerId: String, words: cc.joycreator.joybrush.core.text.TextRecipe) = engine.keepWords(layerId, words)
        override fun historyTop(): Any? = engine.undo.peekUndo()
        override fun historyChanged() = reportHistory()
    }

    /** Main thread: GL work gathered to run as ONE piece, so no frame shows the half of it. */
    private var together: ArrayList<() -> Unit>? = null

    private fun glTogether(work: () -> Unit) {
        if (together != null) { work(); return }
        val all = ArrayList<() -> Unit>()
        together = all
        try { work() } finally { together = null }
        onGl {
            for (b in all) try { b() } catch (e: RuntimeException) {
                android.util.Log.e("JoyBrushCanvas", "a queued canvas command failed", e)
                noteBenchError("queued command", e)
            }
        }
    }

    private fun onGl(allowLost: Boolean = false, block: () -> Unit) {
        if (!allowLost && together != null && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { together?.add(block); return }
        val epoch = graphicsEpoch
        queueEvent {
            frameWork.addLast { if (allowLost || (!contentLost && epoch == graphicsEpoch)) block() }
            // Wake from inside the event too: an earlier render request may already be consumed.
            this@JbCanvasView.requestRender()
        }
        requestRender()
    }

    /**
     * [block] on the GL thread without a new picture of the page, which [onGl] always asks for (DAY-13: on a large page that was
     * most of the wait). A picture that is due already goes first and takes the block with it, so the pen is never kept waiting.
     */
    private fun besideFrames(block: (inFrame: Boolean) -> Unit) = queueEvent {
        val surface = android.opengl.EGL14.eglGetCurrentSurface(android.opengl.EGL14.EGL_DRAW)
        if (drawDue || surface == null || surface == android.opengl.EGL14.EGL_NO_SURFACE) {
            frameWork.addLast { block(true) }
            requestRender()
        } else block(false)
    }

    /**
     * One brush's preview for the drawer ([cc.joycreator.joybrush.androidkit.preview.BrushPreviewRenderer]): a canned stroke
     * drawn by the brush's own engine on a throwaway engine of this GL context, [widthPx] x [heightPx], handed back on the UI
     * thread (null when none could be made). Never touches the drawing or its history. Metered a few per frame on the GL thread;
     * the returned ticket calls a queued one off (the drawer closed).
     */
    fun renderBrushPreview(preset: BrushPreset, widthPx: Int, heightPx: Int, onBitmap: (android.graphics.Bitmap?) -> Unit) =
        renderBrushPreview(preset, widthPx, heightPx, cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle(), onBitmap)

    fun renderBrushPreview(preset: BrushPreset, widthPx: Int, heightPx: Int,
                           style: cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle,
                           onBitmap: (android.graphics.Bitmap?) -> Unit): cc.joycreator.joybrush.androidkit.preview.BrushPreviewTicket {
        // UI thread: capture the provider and actual policy before onGl can defer this work.
        val actual = cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest.defaultActualStabilizer(
            preset, stabilizerPreference, if (smoothingFromUser) smoothing else preset.smoothing)
        val pngs = if (cc.joycreator.joybrush.core.brush.BrushAssetPaths.required(preset).isNotEmpty())
            brushPngs?.invoke(preset) else null
        return renderBrushPreview(cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest.snapshot(
            preset, widthPx, heightPx, style, pngs, actual), onBitmap)
    }

    /** Already frozen on the UI thread: no provider or preference lookup is allowed in the queued job. */
    fun renderBrushPreview(snapshot: cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest,
                           onBitmap: (android.graphics.Bitmap?) -> Unit): cc.joycreator.joybrush.androidkit.preview.BrushPreviewTicket =
        renderBrushPreview(snapshot, null, onBitmap)

    /** Retirement is separate from delivery; cancelled legacy callers still receive no bitmap callback. */
    override fun renderBrushPreview(snapshot: cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest,
                           onRetired: (() -> Unit)?,
                           onBitmap: (android.graphics.Bitmap?) -> Unit): cc.joycreator.joybrush.androidkit.preview.BrushPreviewTicket {
        val ticket = cc.joycreator.joybrush.androidkit.preview.BrushPreviewTicket()
        onGl(allowLost = true) {
            val request = cc.joycreator.joybrush.androidkit.preview.BrushPreviewRenderer.Request(snapshot, ticket,
                onRetired = { android.os.Handler(android.os.Looper.getMainLooper()).post { onRetired?.invoke() } }) { bmp -> android.os.Handler(android.os.Looper.getMainLooper()).post { onBitmap(bmp) } }
            if (brushPreviews.submit(request)) pumpBrushPreviews()
        }
        return ticket
    }

    /** GL thread: a few previews now, and the rest on the next frames; once quiet, free the throwaway engines after a while. */
    /**
     * After a drawing opens, the pencil, watercolour and oil programs compile one per idle moment (GL thread), so the first
     * realistic stroke starts at once instead of stalling about a second on a Note 9. Never during a stroke.
     */
    /** One prewarm chain at a time: a surface and a load straight after it ask for it together. Main thread. */
    private var prewarmPumping = false

    /** Coalesced selected-brush warmup, owned by the UI thread; GL names remain engine/context owned. */
    private var watercolourPrewarmQueued = false

    private fun requestWatercolourPrewarm() {
        post {
            if (watercolourPrewarmQueued) return@post
            watercolourPrewarmQueued = true
            pumpWatercolourPrewarm()
        }
    }

    /** The last touch on the canvas (uptime ms): the Watercolour warm-up for a brush not in hand waits for a quiet pen. */
    private var lastTouchAt = 0L

    /**
     * WC-COMPLETE: the Watercolour line is warmed in every drawing that opens, whatever brush is in hand (the shipped one
     * when another is chosen), one piece per idle moment, so picking it and drawing at once no longer waits for the phone
     * to compile it (1.37 s for the first frame after an install, Note 9 11-16). A piece cannot be interrupted (after an
     * install one program takes up to about 1.2 s to compile on the Note 9), so while another brush is in hand a piece
     * starts only when the pen has been still for [QUIET_BEFORE_WARM_MS]: drawing with that brush is never held up by it.
     */
    private fun pumpWatercolourPrewarm() {
        val selected = preset
        val spec = cc.joycreator.joybrush.core.brush.WatercolourWarmup.specFor(selected, BrushLibrary.builtIn())
        if (!surfaceReady || contentLost || spec == null) {
            watercolourPrewarmQueued = false
            return
        }
        if (drawing) { postDelayed({ pumpWatercolourPrewarm() }, 60); return }
        val quietFor = android.os.SystemClock.uptimeMillis() - lastTouchAt
        if (selected?.engine != ENGINE_WATERCOLOUR && lastTouchAt != 0L && quietFor < QUIET_BEFORE_WARM_MS) {
            postDelayed({ pumpWatercolourPrewarm() }, QUIET_BEFORE_WARM_MS - quietFor); return
        }
        val epoch = graphicsEpoch
        onGl(allowLost = true) {
            var again = false
            try {
                if (!contentLost && epoch == graphicsEpoch && engine.ready) {
                    val started = android.os.SystemClock.uptimeMillis()
                    val step = engine.warmWatercolourStep(spec)
                    again = step != false // null: busy with a stroke; true: more pieces
                    if (step != null) android.util.Log.i("JoyBrushWatercolour",
                        "warm piece ${android.os.SystemClock.uptimeMillis() - started} ms${if (step) "" else ", ready"}")
                }
            } catch (e: Exception) {
                // Warmup is optional; an actual stroke still uses the ordinary refusal/recovery path.
                android.util.Log.w("JoyBrushWatercolour", "Brush preparation failed", e)
            } finally {
                post {
                    watercolourPrewarmQueued = false
                    if (!contentLost && (again || epoch != graphicsEpoch || preset !== selected))
                        postDelayed({ requestWatercolourPrewarm() }, 60)
                }
            }
        }
    }

    private fun pumpMediaPrewarm() {
        requestWatercolourPrewarm()
        if (prewarmPumping) return
        prewarmPumping = true
        pumpMediaPrewarmStep()
    }

    private fun pumpMediaPrewarmStep() {
        onGl {
            if (drawing || engine.strokeInProgress) { post { postDelayed({ pumpMediaPrewarmStep() }, 500) }; return@onGl }
            if (mediaCanvas.prewarmStep()) post { postDelayed({ pumpMediaPrewarmStep() }, 60) }
            else post { prewarmPumping = false; requestMediaPrepare() }
        }
    }

    private val layerWarm = Runnable { requestMediaPrepare() }

    /**
     * EVD-l3: another layer is in hand: a moment later, so flicking through layers moves nothing, the realistic brush's paint
     * room moves to it between strokes (MediaCanvas.warm) and its first stroke no longer waits for that. Main thread.
     */
    private fun layerPicked() { removeCallbacks(layerWarm); postDelayed(layerWarm, 80) }

    /**
     * EVD-l: a pencil or oil brush in hand gets its atlas made between strokes (MediaCanvas.prepare), at the pick and when a
     * drawing opens with it, so its first stroke no longer pays for it (Note 9 queue 1196: worst frame 256 ms). Main thread;
     * waits for a stroke in progress to end. A brush changed meanwhile asks for itself.
     */
    private fun requestMediaPrepare() {
        post {
            val p = preset?.takeIf { it.engine == ENGINE_MEDIA } ?: return@post
            if (!surfaceReady || contentLost) return@post
            if (drawing) { postDelayed({ requestMediaPrepare() }, 200); return@post }
            onGl {
                if (preset !== p || contentLost) return@onGl
                if (engine.strokeInProgress) { post { postDelayed({ requestMediaPrepare() }, 200) }; return@onGl }
                try { mediaCanvas.prepare(p) } catch (e: RuntimeException) {
                    // Optional: the stroke makes it as before and says why if it cannot.
                    android.util.Log.w("JoyBrushMedia", "prepare stopped: ${e.message}")
                }
                post { pumpMediaWarm(p, 0) }
            }
        }
    }

    /**
     * EVD-l2: after the pick, the visible tiles of the layer in hand are loaded into the atlas a few a frame (middle first), so
     * the first touch on fresh paper no longer loads and bakes its whole neighbourhood in its own frame. Main thread; stops at
     * a stroke, a brush change, or when MediaCanvas.warm says there is nothing more.
     */
    private fun pumpMediaWarm(p: BrushPreset, total: Int) {
        if (preset !== p || !surfaceReady || contentLost || drawing) return
        // Watercolour paints on the wet sheet, not the atlas: nothing to load ahead for it.
        if (p.media?.let { cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas.prepareNeedsWater(it) } == null) return
        val rect = visibleDocRect()
        val layer = activeLayer
        // A layer of editable lines is turned into paint at the first touch, and that rewrites every tile the atlas holds
        // (MediaAtlas.lookWritten): tiles loaded ahead would be loaded twice (Note 9 queue jbpaint-evdl2: work 213 vs 86 ms).
        if (lineSnapshot.holdsItemsOnLayer(layer)) return
        onGl {
            if (preset !== p || contentLost || engine.strokeInProgress) return@onGl
            val n = try {
                mediaCanvas.warm(layer, rect, cc.joycreator.joybrush.androidkit.gl.media.MediaCanvas.WARM_PER_FRAME, SystemClock.uptimeMillis())
            } catch (e: RuntimeException) { android.util.Log.w("JoyBrushMedia", "warm stopped: ${e.message}"); -1 }
            if (n > 0) post { pumpMediaWarm(p, total + n) }
            else if (total > 0) android.util.Log.i("JoyBrushMedia", "warmed $total tiles for ${p.id}")
        }
    }

    /** The doc rectangle the view shows (x0, y0, x1, y1), its four corners' bounds (the view may be turned). */
    private fun visibleDocRect(): DoubleArray {
        val c = listOf(view.screenToDoc(0f, 0f), view.screenToDoc(width.toFloat(), 0f),
            view.screenToDoc(0f, height.toFloat()), view.screenToDoc(width.toFloat(), height.toFloat()))
        return doubleArrayOf(c.minOf { it.first.toDouble() }, c.minOf { it.second.toDouble() },
            c.maxOf { it.first.toDouble() }, c.maxOf { it.second.toDouble() })
    }

    private fun pumpBrushPreviews() {
        if (brushPreviews.pump(SystemClock.uptimeMillis())) onGl(allowLost = true) { pumpBrushPreviews() }
        else postDelayed({ onGl(allowLost = true) { brushPreviews.releaseIfIdle(SystemClock.uptimeMillis()) } },
            cc.joycreator.joybrush.androidkit.preview.BrushPreviewRenderer.IDLE_MS)
    }

    /**
     * The JB-2.20b owner check, one tap (the hidden diagnostics panel has the button): draws a fixed
     * 27-layer test drawing (one blend mode per layer, over opaque and half-transparent backdrops)
     * through a SECOND, throwaway engine on this same GL context, reads the pixels back, and compares
     * them with the export renderer's picture of the same drawing ([BlendSelfCheck]). It never touches
     * the person's own drawing: that lives in [engine], which this does not use. [onResult] arrives on
     * the UI thread with one sentence.
     */
    fun runBlendCheck(onResult: (String) -> Unit) {
        onGl {
            val sentence = try {
                blendCheckOnGl()
            } catch (e: Exception) {
                "The blend check could not run: ${e.message ?: e.javaClass.simpleName}."
            }
            post { onResult(sentence) }
        }
    }

    private fun blendCheckOnGl(): String {
        val w = viewW
        val h = viewH
        if (w < BlendSelfCheck.WIDTH || h < BlendSelfCheck.HEIGHT) {
            return "The screen is too small for the blend check (it needs ${BlendSelfCheck.WIDTH} x ${BlendSelfCheck.HEIGHT})."
        }
        val scene = BlendSelfCheck.build()
        val modes = drawCheckScene(scene, w, h, forceComposite = false)
        modes.error?.let { return it }
        val report = BlendSelfCheck.compare(BlendSelfCheck.expected(scene), modes.pixels!!)

        // The second question: does the composite path give the same picture as the plain fast path when every
        // layer is NORMAL? The same drawing with every mode set to NORMAL, drawn once the plain way, and once
        // with an empty MULTIPLY layer on top (which sends the stack down the composite path and changes
        // nothing about the picture).
        val flat = BlendSelfCheck.Scene(
            scene.doc,
            scene.layers.map { BlendSelfCheck.CheckLayer(it.id, cc.joycreator.joybrush.core.doc.BlendMode.NORMAL, it.opacity, it.tiles) },
        )
        val plain = drawCheckScene(flat, w, h, forceComposite = false)
        val composited = drawCheckScene(flat, w, h, forceComposite = true)
        plain.error?.let { return it }
        composited.error?.let { return it }
        val pathDifference = BlendSelfCheck.worstDifference(plain.pixels!!, composited.pixels!!)
        val pathsAgree = pathDifference <= BlendSelfCheck.TOLERANCE

        return report.sentence() +
            if (pathsAgree) " The two drawing paths agree (worst difference $pathDifference out of 255)."
            else " BUT the fast path and the blend path draw ordinary layers differently (worst difference $pathDifference out of 255)."
    }

    private class CheckPicture(val pixels: ByteArray?, val error: String?)

    /**
     * Draws [scene] on a throwaway engine on this GL context and reads the top-left corner of the surface back,
     * PREMULTIPLIED, top row first. With [forceComposite] an empty MULTIPLY layer goes on top, which changes no
     * pixel but makes the engine composite the stack the shader way.
     */
    private fun drawCheckScene(scene: BlendSelfCheck.Scene, w: Int, h: Int, forceComposite: Boolean): CheckPicture {
        val check = GlPaintEngine()
        try {
            check.init()
            for (l in scene.layers) {
                check.addLayer(l.id)
                check.setLayerOpacity(l.id, l.opacity)
                check.setLayerBlend(l.id, l.blend)
                for ((key, bytes) in l.tiles) check.writeTile(l.id, key, bytes)
            }
            if (forceComposite) {
                check.addLayer("force-composite")
                check.setLayerBlend("force-composite", cc.joycreator.joybrush.core.doc.BlendMode.MULTIPLY)
            }
            // Document pixels land 1:1 in the top-left corner of the surface.
            val m = floatArrayOf(2f / w, 0f, 0f, 0f, -2f / h, 0f, -1f, 1f, 1f)
            check.draw(w, h, m, 0xFF808080.toInt())
            check.compositeError?.let {
                return CheckPicture(null, "This GPU would not build the blend shader, so blend modes are drawn as normal here: $it")
            }
            val buf = java.nio.ByteBuffer.allocateDirect(BlendSelfCheck.WIDTH * BlendSelfCheck.HEIGHT * 4)
                .order(java.nio.ByteOrder.nativeOrder())
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glReadPixels(0, h - BlendSelfCheck.HEIGHT, BlendSelfCheck.WIDTH, BlendSelfCheck.HEIGHT,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
            val raw = ByteArray(buf.capacity())
            buf.rewind(); buf.get(raw)
            // glReadPixels gives the bottom row first; the export's picture has the top row first.
            val rowBytes = BlendSelfCheck.WIDTH * 4
            val out = ByteArray(raw.size)
            for (row in 0 until BlendSelfCheck.HEIGHT) {
                System.arraycopy(raw, (BlendSelfCheck.HEIGHT - 1 - row) * rowBytes, out, row * rowBytes, rowBytes)
            }
            return CheckPicture(out, null)
        } finally {
            check.release()
        }
    }

    private fun reportHistory(restorePaperRevision: Long? = null, historyRevision: Long? = null,
                              contentChanged: Boolean = true) {
        if (quietHistory) return
        val actualTile=engine.tileBoardId
        if(actualTile != tileBoardId) post { tileBoardId=actualTile; onTileBoardChanged?.invoke(actualTile) }
        if (contentChanged) boardContentRevision++
        // The fade will publish its one completed history step from watercolourFrame.
        // setBoardDocument below is a transaction fence and would otherwise settle it immediately.
        if (engine.watercolourAnimating) return
        engine.boardDocument?.let{doc->
            val current=syncBoardLayers(doc)
            engine.setBoardDocument(current)
            retainedContents=JbContents(current,emptyMap(),emptyMap(),null)
            post{boardsChanged(current)}
        }
        publishLines()
        // Not the log alone: a wet-sheet step whose copy was let go cannot move, so its button reads as off (LEDGER C2).
        val u = engine.canUndoNow
        val r = engine.canRedoNow
        val stack = engine.stack(activeLayer)
        val stackSeen = glStackSeq
        val restoredPaper = engine.documentPaper
        val paperChanged = restorePaperRevision != null && paperRevision == restorePaperRevision && documentPaperState != restoredPaper
        if (paperChanged) {
            // Save/readback queued after undo must see the restored setting before the UI post runs.
            paper = PaperState.resolve(restoredPaper,PaperResources.catalogue)
            documentPaperState = restoredPaper
        }
        post {
            if (restorePaperRevision != null && paperRevision == restorePaperRevision && paperHistoryRevision == historyRevision)
                onPaperChanged?.invoke(restoredPaper)
            // The engine is the truth after an undo or a redo: the UI takes its stack, and keeps its own brush layer if
            // that layer is still there. An answer sent before the UI's latest stack change reached the GL thread is skipped.
            if (stackSeen == stackEditSeq) {
                // A layer tapped while the answer was on its way stays the one in hand.
                val taken = stack.select(activeLayer)
                stackUi = taken
                activeLayer = taken.activeId
                onLayersChanged?.invoke(taken)
            }
            onHistoryChanged?.invoke(u, r)
        }
    }

    companion object {
        /** SET-b mirror: said when a symmetry stroke's copies cross, so it is kept as pixels (the fill pen's own words). */
        const val COPIES_CROSS_NOTICE = "These copies overlap, so they were kept as pixels, not editable lines."
        /** A merge or flatten asked for from a layer list that had changed by the time it ran. */
        const val LAYERS_CHANGED = "Those layers changed. Open the layer menu again."
        /** DRG-d, JB-5.20e D23's words (the smudge drops the piece of a line it touched). */
        const val SMUDGE_TAKES_LINES_NOTICE = "That line became pixels where the smudge touched it. Undo brings it back."
        /** L6: how long a failed graphics start waits before its next try. */
        const val GRAPHICS_RETRY_MS = 1000L

        /** WC-COMPLETE: how long the pen must be still before a warm-up piece for a Watercolour line not in hand starts. */
        private const val QUIET_BEFORE_WARM_MS = 1500L

        /** EVD-o: heap a paint lift leaves for everything else (the UI, a stroke's working tiles). */
        private const val PAINT_LIFT_HEADROOM = 48L * 1024 * 1024

        /**
         * A settings preview's pencil and oil atlas: 4 x 3 slots of 256 px (the engine's ask, 11-15: small by construction;
         * 6 x 4 was about 600 MB on the Fold). 3 x 2 held 4 areas and one pencil dab with its look's ring needs 9 (Note 9,
         * 11-15), so nothing drew; 12 slots hold 10. Bigger frames are split in time down to one dab, as in a drawing.
         * Watercolour is not in it (the wet sheet). Its memory, by its own count: "settings preview atlas memory" in the log.
         */
        val PREVIEW_SLOTS = 4 to 3

        /**
         * A settings preview's wet sheet: 512 cells along its long side, not a drawing's 1280. The sheet's grid follows the
         * Water detail switch, not the view, so the small stage got a full-screen sheet (257 MB, Fold 4, 11-15); at 512 it
         * is about 43 MB, cells of about 1.6 stage px.
         */
        const val PREVIEW_SHEET_LONG_CELLS =512
        /** Fingers are ignored for this long after the pen lifts (palm rejection). */
        const val PALM_GRACE_MS = 400L
        /** A finger on the page this long, and moving, is drawing. */
        private const val WORK_MS = 400L
        /** Kids mode: a finger landing on a stroke older than this starts the next one, ms. */
        const val FINGERS_STROKE_MS = 8000L
        private const val PEN_PREFS = "joybrush.canvas"
        private const val PREF_PEN_SEEN = "penSeen"

        /** Opaque black, the alpha a screen sample is given (the screen has no transparency). */
        private const val OPAQUE_BLACK = -0x1000000

        /**
         * The scatter generator's salt, so its stream is not the dabber's own. A second generator
         * rather than a second stream out of one, because [BrushDabber]'s draws per dab are fixed
         * by its own contract and must not be walked differently.
         */
        const val SCATTER_SALT = 0x5CA7L

        /** This screen holds exactly one drawing, so its document id is a constant. */
        /**
         * The id every drawing used to share (audit 2026-10-18, P1: two drawings with one id could overwrite each other's
         * folder copy). Never given to a new document any more; a drawing that still carries it gets its own on open.
         */
        const val LEGACY_SHARED_DOC_ID = "joy-brush"
        private const val BOARD_ID = "board-1"
        private const val CEL_ID = "cel-1"

        /** A new drawing's one layer. */
        private const val FIRST_LAYER = "layer-1"
        /** The number [lineEditEpoch] gives the next drawing opened anywhere in the app. */
        private val DRAWINGS = java.util.concurrent.atomic.AtomicInteger()
        private const val FIRST_LAYER_NAME = "Layer 1"
        /** Said when a pencil, watercolour or oil stroke ends early for a reason that is not the artist's to fix. */
        private const val MEDIA_STROKE_STOPPED = "That stroke stopped early. What it painted is kept: carry on from there."
    }
}

/** The phone's whole memory (0 when it can't say: [LayerBudget] then takes its smallest room). */
private fun phoneMemoryBytes(context: Context): Long {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return 0L
    return android.app.ActivityManager.MemoryInfo().also(am::getMemoryInfo).totalMem
}
